package de.myfirstfitness.training

import android.content.Context
import androidx.room.withTransaction
import androidx.core.content.edit
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.*
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal val driveRequest get()=AuthorizationRequest.builder()
    .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
internal val Context.drivePrefs get()=getSharedPreferences("planDrive",Context.MODE_PRIVATE)
internal fun Context.driveEnabled()=drivePrefs.getBoolean("enabled",false)
private const val WORK="training-drive"
private val syncing=Mutex()
internal fun Context.queueDrive() {
    if(!driveEnabled()) return
    val job=OneTimeWorkRequestBuilder<DriveWorker>().setConstraints(
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
    drivePrefs.edit {
        putString("latest",job.id.toString())
        putString("status","Wartet auf Verbindung")
    }
    WorkManager.getInstance(this).enqueueUniqueWork(WORK,ExistingWorkPolicy.APPEND_OR_REPLACE,job)
}
internal fun Context.stopDrive() {
    drivePrefs.edit { putBoolean("enabled",false);putString("status","Abgleich aus") }
    WorkManager.getInstance(this).cancelUniqueWork(WORK)
}

internal fun JSONObject.safeFields(keys:String)=JSONObject().also { out ->
    keys.split(" ").forEach { k ->
        when(val v=opt(k)) {
            is Boolean, is String, is Number -> out.put(k,v)
        }
    }
}

internal fun Data.driveSummary(today:LocalDate,status:String):JSONObject {
    val context=trainingContext(today)
    val exercises=library()
    val scores=recentPerformances(exercises,12)
    val catalog=exercises.map { e ->
        e.definition().put("leistungen",JSONArray(scores[e.str("exercise")].orEmpty()))
    }
    return context.put("basis",plan().revision()).put("status",status)
        .put("hfMax",plan().optInt("hfMax").takeIf { it in hfRange } ?: JSONObject.NULL)
        .put("packlisten",JSONArray(plan().packingTemplates()))
        .put("uebungen",JSONArray(catalog)).put("version",2)
}
internal fun documentText(doc:JSONObject):String {
    val content=doc.getJSONObject("body").items("content")
    return buildString {
        for(item in content) {
            if(item.has("sectionBreak")) continue
            for(e in item.getJSONObject("paragraph").items("elements")) {
                append(e.getJSONObject("textRun").getString("content"))
            }
        }
    }.removeSuffix("\n")
}
internal fun replacement(doc:JSONObject,text:String):JSONObject {
    val operations=JSONArray()
    val end=doc.getJSONObject("body").items("content").last().getInt("endIndex")-1
    if(end>1) operations.put(JSONObject().put("deleteContentRange",JSONObject().put("range",
        JSONObject().put("startIndex",1).put("endIndex",end))))
    if(text.isNotEmpty()) operations.put(JSONObject().put("insertText",JSONObject().put("location",JSONObject().put("index",1)).put("text",text)))
    return JSONObject().put("requests",operations).put("writeControl",JSONObject().put("requiredRevisionId",doc.getString("revisionId")))
}

internal fun privateDocument(meta:JSONObject)=meta.optBoolean("ownedByMe") && !meta.optBoolean("shared",true) &&
    !meta.optBoolean("trashed",true) && meta.str("mimeType")=="application/vnd.google-apps.document"

private class SyncProblem(message:String):Exception(message)
private class Docs(private val token:String) {
    fun checkPrivate(id:String) {
        require(id.matches(Regex("[a-zA-Z0-9_-]+")))
        val meta=call("/$id?fields=ownedByMe,shared,trashed,mimeType",drive=true)
        if(!privateDocument(meta)) throw SyncProblem("Abgleich gestoppt · Beide Dokumente müssen privat und in deinem Besitz sein.")
    }
    fun call(path:String,body:JSONObject?=null,drive:Boolean=false):JSONObject {
        val root=if(drive) "https://www.googleapis.com/drive/v3/files" else "https://docs.googleapis.com/v1/documents"
        val conn=URL(root+path).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=15000
            conn.readTimeout=25000
            conn.setRequestProperty("Authorization","Bearer $token")
            if(body!=null) {
                conn.requestMethod="POST"
                conn.doOutput=true
                conn.setRequestProperty("Content-Type","application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code=conn.responseCode
            if(code==429 || code>=500) throw IOException()
            if(code !in 200..299) throw SyncProblem("Google ($code) · Zugang, aktivierte APIs und Dokumente prüfen")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }
}

internal suspend fun TrainingApp.saveHeart(maximum:Int,percent:Boolean,revision:String)=db.withTransaction {
    val data=snapshot()
    require("active" !in data && TrainingService.live.value==null) { "Bitte zuerst das Training beenden." }
    require(data.plan().revision()==revision) { "Plan geändert. Bitte erneut prüfen." }
    require(maximum in hfRange)
    if(data.plan().optInt("hfMax")!=maximum) {
        val delta=JSONObject().put("hfMax",maximum).put("upsert",JSONArray()).put("remove",JSONArray())
        val plan=requireNotNull(data.applyPlanDelta(delta,LocalDate.now()))
        saveChange(data,PlanChange(plan,emptyList()))
    }
    val settings=data["pulseSettings"]?.copyJson() ?: JSONObject().put("delay",data.pulseDelay())
    journal.save(Entry("pulseSettings",settings.put("percent",percent).toString()))
}

private suspend fun TrainingApp.snapshot()=journal.all().associate { it.key to JSONObject(it.data) }
private fun String.digest()=MessageDigest.getInstance("SHA-256").digest(toByteArray()).joinToString("") { "%02x".format(it) }

internal data class DriveDecision(val message:String,val change:PlanChange?=null,val receipt:JSONObject?=null)

internal fun Data.evaluateDrive(raw:String,today:LocalDate):DriveDecision {
    if("active" in this) return DriveDecision("Nach Trainingsende erneut prüfen")
    if(raw.isBlank()) return DriveDecision("Bereit")
    val hash=raw.digest()
    if(get("driveReceipt")?.str("hash")==hash) {
        return DriveDecision(if(get("driveReceipt")?.str("id")==plan().revision()) "Plan aktuell" else "Änderung bereits verarbeitet")
    }
    val change=try { parseChange(raw,today) }
    catch(e:Exception) {
        val reason=(e as? IllegalArgumentException)?.message?.takeUnless { it.startsWith("Failed requirement") }
        return DriveDecision("Plan abgelehnt · "+(reason?.take(140) ?: "JSON, Felder, Datum und Ziele prüfen"))
    }
    val receipt=JSONObject().put("hash",hash).put("id",change.plan.revision())
        .put("stamp",System.currentTimeMillis()).put("count",change.plan.items("sessions").size)
    receipt.put("catalogUndo",JSONArray(change.library.map {
        val key="exercise:"+it.str("exercise")
        JSONObject().put("key",key).put("previous",get(key))
    }))
    return DriveDecision("Plan übernommen",change,receipt)
}

internal suspend fun TrainingApp.saveChange(data:Data,result:PlanChange) {
    val plan=result.plan
    val current=data.plan()
    if(current.has("proposalId")) journal.save(Entry("version:"+current.revision(),current.toString()))
    for(e in result.library) journal.save(Entry("exercise:"+e.str("exercise"),e.toString()))
    journal.save(Entry("version:"+plan.revision(),plan.toString()))
    journal.save(Entry("plan",plan.toString()))
}

internal suspend fun TrainingApp.receiveChange(raw:String):DriveDecision=db.withTransaction {
    if(TrainingService.live.value!=null) return@withTransaction DriveDecision("Nach Trainingsende erneut prüfen")
    val data=snapshot()
    val decision=data.evaluateDrive(raw,LocalDate.now())
    val change=decision.change ?: return@withTransaction decision
    check(driveEnabled() && TrainingService.live.value==null)
    saveChange(data,change)
    journal.save(Entry("driveReceipt",requireNotNull(decision.receipt).toString()))
    decision
}

internal fun Data.previousDrivePlan(today:LocalDate):JSONObject? {
    val plan=plan()
    if(get("driveReceipt")?.str("id")!=plan.revision() || "active" in this) return null
    val previous=get("version:"+plan.str("basePlanId")) ?: if(plan.str("basePlanId")=="initial")
        JSONObject().put("schemaVersion",1).put("sessions",JSONArray()) else return null
    val locked=logs().map { it.str("planId") }.toSet()
    fun protected(p:JSONObject)=p.items("sessions").filter {
        it.str("date")<today.toString() || it.str("id") in locked || containsKey("skip:"+it.str("id"))
    }.associate { it.str("id") to it.toString() }
    if(protected(previous)!=protected(plan)) return null
    return previous.copyJson().put("proposalId",java.util.UUID.randomUUID().toString()).put("basePlanId",plan.revision())
}

internal suspend fun TrainingApp.undoDrive():Boolean=db.withTransaction {
    if(TrainingService.live.value!=null) return@withTransaction false
    val data=snapshot()
    val restored=data.previousDrivePlan(LocalDate.now()) ?: return@withTransaction false
    for(row in data["driveReceipt"]?.items("catalogUndo").orEmpty()) {
        val key=row.getString("key")
        require(key.startsWith("exercise:"))
        val previous=row.optJSONObject("previous")
        if(previous==null) journal.remove(key) else {
            require(key=="exercise:"+previous.getString("exercise") && previous.kind()!=null)
            journal.save(Entry(key,previous.toString()))
        }
    }
    journal.save(Entry("version:"+restored.revision(),restored.toString()))
    journal.save(Entry("plan",restored.toString()))
    true
}

// Serialize against both plan import and summary export. Never queue a delayed
// delete: a subsequent proposal may already belong to the new training history.
internal suspend fun TrainingApp.resetTraining(includeDrive:Boolean)=withContext(Dispatchers.IO) {
    syncing.withLock {
        ensureIdle()
        check(includeDrive==driveEnabled())
        if(includeDrive) {
            val input=requireNotNull(drivePrefs.getString("input",null))
            val output=requireNotNull(drivePrefs.getString("output",null))
            check(input!=output)
            val auth=Tasks.await(Identity.getAuthorizationClient(this@resetTraining).authorize(driveRequest),30,TimeUnit.SECONDS)
            val docs=Docs(requireNotNull(auth.accessToken))
            docs.checkPrivate(input)
            docs.checkPrivate(output)
            val source=docs.call("/$input")
            ensureActive()
            check(driveEnabled())
            if(documentText(source).isNotBlank()) docs.call("/$input:batchUpdate",replacement(source,""))
        }
        db.withTransaction {
            ensureIdle()
            check(includeDrive==driveEnabled())
            if(garminPrefs().contains("secret")) garminAuto(false)
            val records=journal.all().freshTraining()
            journal.clearPoints()
            journal.clearPulses()
            journal.clearEntries()
            for(record in records) journal.save(record)
            ensureIdle()
        }
        // The journal observer also schedules export on a plan change.
        if(includeDrive) queueDrive()
    }
}

class DriveWorker(private val ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params) {
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        syncing.withLock {
            val app=ctx.training()
            val prefs=ctx.drivePrefs
            fun status(message:String) {
                if(ctx.driveEnabled()) prefs.edit { putString("status",message) }
            }
            if(!ctx.driveEnabled() || prefs.getString("latest",null)!=id.toString()) return@withLock Result.success()
            try {
                status("Abgleich läuft …")
                val auth=Tasks.await(Identity.getAuthorizationClient(ctx).authorize(driveRequest),30,TimeUnit.SECONDS)
                val docs=Docs(auth.accessToken ?: throw SyncProblem("Bitte Google-Zugang erneut bestätigen"))
                fun document(key:String,title:String):String {
                    prefs.getString(key,null)?.let { return it }
                    check(ctx.driveEnabled())
                    val id=docs.call("",JSONObject().put("title","My TrAIner · $title")).getString("documentId")
                    check(prefs.edit().putString(key,id).commit())
                    return id
                }
                val input=document("input","Trainingsplan")
                val output=document("output","Trainingsdaten")
                docs.checkPrivate(input)
                docs.checkPrivate(output)
                val source=docs.call("/$input?suggestionsViewMode=PREVIEW_WITHOUT_SUGGESTIONS")
                val raw=try { documentText(source).trim() } catch(_:JSONException) { "Ungültiges Dokumentformat" }
                ensureActive()
                check(ctx.driveEnabled())
                val result=app.receiveChange(raw)
                val message=result.message
                if(result.change!=null) {
                    val snapshot=app.snapshot()
                    schedule(ctx,snapshot.plan(),snapshot["reminders"] ?: JSONObject())
                }
                val text=app.snapshot().withEndurance(LocalDate.now(),message,app.journal::route,app.journal::pulses).toString()
                if(text.length>=950000) throw SyncProblem("Trainingsdaten zu groß für ein Dokument")
                val target=docs.call("/$output")
                docs.checkPrivate(output)
                ensureActive()
                check(ctx.driveEnabled())
                if(documentText(target)!=text) docs.call("/$output:batchUpdate",replacement(target,text))
                if(ctx.driveEnabled()) prefs.edit { putLong("last",System.currentTimeMillis()) }
                status(message)
                Result.success()
            } catch(e:CancellationException) { throw e }
            catch(_:IOException) {
                status("Verbindung unterbrochen · neuer Versuch folgt")
                if(prefs.getString("latest",null)==id.toString()) Result.retry() else Result.success()
            } catch(e:Exception) {
                status(if(e is SyncProblem) e.message!!
                    else "Abgleich fehlgeschlagen · Google-Zugang und Dokumentformat prüfen")
                Result.success() // A permanent error must not cancel newer requests in the queue.
            }
        }
    }
}
