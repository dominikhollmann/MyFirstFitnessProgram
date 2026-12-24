package de.myfirstfitness.training

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.URI
import java.security.KeyStore
import java.time.LocalDate
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

internal class CoachFailure(val reason:String):Exception()
private const val alias="my-trainer-coach"

private fun deviceKey():SecretKey {
    val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    return store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        generateKey()
    }
}
private fun seal(origin:String,token:String):String {
    val c=Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE,deviceKey())
    c.updateAAD(origin.toByteArray())
    return Base64.encodeToString(c.iv+c.doFinal(token.toByteArray()),Base64.NO_WRAP)
}
private fun unseal(origin:String,value:String):String {
    val data=Base64.decode(value,Base64.NO_WRAP)
    val c=Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.DECRYPT_MODE,deviceKey(),GCMParameterSpec(128,data,0,12))
    c.updateAAD(origin.toByteArray())
    return String(c.doFinal(data,12,data.size-12),Charsets.UTF_8)
}

internal fun coachOrigin(input:String):String {
    val uri=URI(input.trim().trimEnd('/'))
    require(uri.scheme=="https" && uri.host!=null && uri.userInfo==null && uri.query==null &&
        uri.fragment==null && uri.path.isEmpty() && uri.port==-1)
    return "https://"+uri.host
}

internal class CoachApi(private val app:TrainingApp) {
    private val prefs=app.getSharedPreferences("coach-access",Context.MODE_PRIVATE)
    val paired=MutableStateFlow(prefs.contains("key"))
    val busy=MutableStateFlow(false)
    val error=MutableStateFlow("")
    private val lock=Mutex()

    suspend fun <T> whileIdle(block:suspend ()->T):T {
        check(lock.tryLock()) { "Coach beschäftigt" }
        try { return block() } finally { lock.unlock() }
    }

    private suspend fun call(path:String,payload:JSONObject,origin:String=prefs.getString("origin","").orEmpty(),
                             auth:String=unseal(origin,prefs.getString("key","").orEmpty())):JSONObject {
        val bytes=payload.toString().toByteArray()
        if(bytes.size>196608) throw CoachFailure("Zu viele Daten. Bitte kürze deine Anfrage oder deine Notizen.")
        val conn=URI(coachOrigin(origin)+path).toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects=false
            conn.connectTimeout=15000
            conn.readTimeout=195000
            conn.requestMethod="POST"
            conn.doOutput=true
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.setRequestProperty("Content-Type","application/json")
            conn.setRequestProperty("Authorization","Bearer $auth")
            conn.outputStream.use { it.write(bytes) }
            val code=conn.responseCode
            val stream=if(code==200) conn.inputStream else conn.errorStream
            val body=stream?.bufferedReader()?.use { reader ->
                val out=StringBuilder()
                val buf=CharArray(4096)
                while(true) {
                    val n=reader.read(buf)
                    if(n<0) break
                    out.append(buf,0,n)
                    require(out.length<=256000)
                }
                runCatching { JSONObject(out.toString()) }.getOrNull()
            } ?: JSONObject()
            body.optJSONObject("budget")?.let { app.journal.save(Entry("coachBudget",it.toString())) }
            if(code!=200) throw CoachFailure(when(code) {
                401,403 -> "Zugang nicht gültig. Bitte die Verbindung prüfen."
                402 -> "Das Restbudget reicht für diese Anfrage nicht aus."
                409 -> if(path=="/pair") "Einrichtungscode bereits verwendet." else "Bereits angefragt. Keine erneute Berechnung."
                413 -> "Der Trainingskontext ist zu groß."
                503 -> "Der Coach-Dienst ist noch nicht vollständig eingerichtet."
                else -> "Keine verwertbare Antwort. Eine Reservierung kann bestehen bleiben."
            })
            return body
        } finally { conn.disconnect() }
    }

    private suspend fun runRequest(block:suspend ()->Unit):Boolean=withContext(Dispatchers.IO) {
        lock.withLock {
            busy.value=true
            error.value=""
            try {
                block()
                true
            } catch(e:CancellationException) { throw e }
            catch(e:CoachFailure) { error.value=e.reason; false }
            catch(e:Exception) {
                error.value="Verbindung oder Antwort ungültig. Dein Plan bleibt unverändert."
                false
            } finally { busy.value=false }
        }
    }

    suspend fun pair(address:String,code:String)=runRequest {
        val origin=coachOrigin(address)
        require(code.matches(Regex("[A-Za-z0-9_-]{32,128}")))
        deviceKey()
        val key=call("/pair",JSONObject(),origin,code).getString("token")
        require(key.matches(Regex("[A-Za-z0-9_-]{64}")))
        check(prefs.edit().putString("origin",origin).putString("key",seal(origin,key)).commit())
        paired.value=true
    }
    suspend fun disconnect()=runRequest {
        prefs.edit().clear().apply()
        paired.value=false
        app.journal.remove("coachSettings")
    }
    suspend fun refresh()=runRequest { call("/budget",JSONObject()) }

    suspend fun send(message:String,kind:String,id:String=UUID.randomUUID().toString())=runRequest {
        val db=app.journal.all().associate { it.key to JSONObject(it.data) }
        if(db.containsKey("coachMsg:$id")) return@runRequest
        val today=LocalDate.now()
        if(kind!="week" && message.contains("Wiedereinstieg",true) && db.unconfirmed(today).isNotEmpty())
            throw CoachFailure("Bitte kläre zuerst die fehlenden Aufzeichnungen im Morgenbericht.")
        val old=db["coachDraft"] ?: db["coachWeekDraft"]
        val delta=old?.takeIf { it.str("base")==db.plan().optString("proposalId","initial") && kind!="week" }
        val payload=JSONObject().put("id",id).put("kind",kind).put("message",message)
            .put("context",db.coachContext(today,delta?.optJSONObject("answer")))
        val answer=call("/coach",payload).getJSONObject("answer")
        require(answer.getString("message").isNotBlank())
        val proposal=runCatching { db.coachProposal(answer,today) }.getOrElse {
            throw CoachFailure("Ungültiger Planvorschlag. Bitte frage nach einer überarbeiteten Planung. Dein Plan bleibt unverändert.")
        }
        val entry=JSONObject().put("question",message).put("message",answer.getString("message"))
            .put("stamp",System.currentTimeMillis()).put("kind",kind)
        app.db.withTransaction {
            val current=JSONObject(app.journal.get("plan") ?: "{}")
            if(proposal!=null) {
                val draft=JSONObject().put("base",proposal.str("basePlanId")).put("answer",answer)
                    .put("raw",proposal.toString()).put("id",id)
                if(current.optString("proposalId","initial")!=draft.str("base"))
                    throw CoachFailure("Der Plan wurde inzwischen geändert. Bitte neu anfragen.")
                if(kind=="week" && app.journal.get("coachDraft")!=null) {
                    app.journal.save(Entry("coachWeekDraft",draft.toString()))
                    entry.put("waiting",true)
                } else {
                    if(!db.containsKey("coachDraft")) app.journal.remove("coachWeekDraft")
                    app.journal.save(Entry("coachDraft",draft.toString()))
                }
            }
            app.journal.save(Entry("coachMsg:$id",entry.toString()))
        }
    }
}
