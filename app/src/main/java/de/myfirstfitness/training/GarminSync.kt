package de.myfirstfitness.training

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.withTransaction
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import org.json.*
import java.io.*
import java.net.*
import java.security.KeyStore
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

private const val alias="garmin-personal"
private const val periodic="garmin-periodic"
private const val immediate="garmin-sync"
private val lock=Mutex()
internal fun Context.garminPrefs()=getSharedPreferences(alias,Context.MODE_PRIVATE)

private fun vault()=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
private fun garminKey():SecretKey=(vault().getKey(alias,null) as? SecretKey) ?:
    KeyGenerator.getInstance("AES","AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        generateKey()
    }

private fun seal(input:String):String {
    val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE,garminKey())
    return Base64.encodeToString(cipher.iv+cipher.doFinal(input.toByteArray()),Base64.NO_WRAP)
}

private fun unseal(encoded:String):String {
    val bytes=Base64.decode(encoded,Base64.NO_WRAP)
    val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE,garminKey(),GCMParameterSpec(128,bytes,0,12))
    return String(cipher.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8)
}

private val network=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
internal fun Context.queueGarmin(manual:Boolean=false) {
    val prefs=garminPrefs()
    if(!prefs.contains("secret") || prefs.getBoolean("invalid",false) || (!manual && !prefs.getBoolean("auto",false))) return
    if(!manual && System.currentTimeMillis()-prefs.getLong("attempt",0)<900000L) return
    prefs.edit().putString("status","Warte auf Verbindung …").apply()
    WorkManager.getInstance(this).enqueueUniqueWork(immediate,ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<GarminWorker>().setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,15,TimeUnit.MINUTES).build())
}

internal fun Context.garminAuto(enabled:Boolean) {
    garminPrefs().edit().putBoolean("auto",enabled).apply()
    val work=WorkManager.getInstance(this)
    if(enabled) {
        work.enqueueUniquePeriodicWork(periodic,ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<GarminWorker>(2,TimeUnit.HOURS).setConstraints(network)
                .setInitialDelay(2,TimeUnit.HOURS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,15,TimeUnit.MINUTES).build())
        queueGarmin(true)
    } else {
        work.cancelUniqueWork(periodic)
        work.cancelUniqueWork(immediate)
    }
}

internal fun Context.connectGarmin(key:String,from:LocalDate) {
    require(key.isNotBlank() && key.none { it.isWhitespace() })
    val prefs=garminPrefs()
    val auto=prefs.getBoolean("auto",true)
    prefs.edit().remove("invalid").putString("secret",seal(key)).putString("from",from.toString()).apply()
    if(auto) garminAuto(true) else queueGarmin(true)
}

internal fun Context.disconnectGarmin() {
    garminAuto(false)
    garminPrefs().edit().clear().apply()
    vault().deleteEntry(alias)
}

internal fun InputStream.limitedGarminBytes(limit:Int):ByteArray {
    val out=ByteArrayOutputStream()
    val buf=ByteArray(8192)
    while(true) {
        val n=read(buf)
        if(n<0) return out.toByteArray()
        require(out.size()+n<=limit)
        out.write(buf,0,n)
    }
}

private class GarminHttp(val code:Int):IOException()
private fun requestGarmin(path:String,authorization:String,post:Boolean=false):ByteArray {
    val conn=URL("https://personal.connectapi.garmin.com"+path).openConnection() as HttpURLConnection
    try {
        conn.instanceFollowRedirects=false
        conn.useCaches=false
        conn.connectTimeout=15000
        conn.readTimeout=30000
        conn.setRequestProperty("Accept","*/*")
        conn.setRequestProperty("Authorization",authorization)
        if(post) {
            conn.requestMethod="POST"
            conn.doOutput=true
            conn.setFixedLengthStreamingMode(0)
            conn.outputStream.close()
        }
        if(conn.responseCode!=200) throw GarminHttp(conn.responseCode)
        return conn.inputStream.use { it.limitedGarminBytes(if(post)32000 else 16000000) }
    } finally { conn.disconnect() }
}

internal suspend fun TrainingApp.storeGarmin(item:GarminItem,record:GarminRecording?,reason:String=""):String =
    db.withTransaction {
        ensureIdle()
        val old=journal.get(item.key)?.let { JSONObject(it) }
        if(old!=null && old.str("reason").isEmpty()) return@withTransaction ""
        if(record==null && (old?.optBoolean("separate")==true || old?.has("mergeInto")==true)) return@withTransaction reason
        val why=if(record==null) reason else {
            val current=journal.all().associate { it.key to JSONObject(it.data) }
            val log=record.log
            val match=if(old?.optBoolean("separate")==true) GarminMatch() else current.garminMatch(log,old?.str("mergeInto").orEmpty())
            if(current.containsKey("log:"+log.str("id")) || current.logs().any {
                it.str("mergedGarminId")==item.id || it.optJSONObject("garminLinks")?.str(log.str("sport"))==item.id
            }) {
                ""
            } else if(match.phone!=null) {
                val id=match.phone.getString("id")
                val update=match.phone.supplement(record,journal.pulses(id))
                if(update.extra.isNotEmpty()) journal.insertPulses(update.extra)
                journal.save(Entry("log:$id",update.log.toString()))
                ""
            } else if(match.reason.isNotEmpty()) match.reason else {
                current.assign(log)
                journal.save(Entry("log:"+log.str("id"),log.toString()))
                if(record.points.isNotEmpty()) journal.insertPoints(record.points)
                if(record.samples.isNotEmpty()) journal.insertPulses(record.samples)
                ""
            }
        }
        journal.save(Entry(item.key,item.receipt(why).put("started",record?.log?.optLong("started"))
            .put("ended",record?.log?.optLong("ended")).put("elapsed",record?.log?.optLong("elapsed")).toString()))
        why
    }

class GarminWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    private val app=context.training()
    private val prefs=app.garminPrefs()

    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val encoded=prefs.getString("secret",null) ?: return@withContext Result.success()
        if(prefs.getBoolean("invalid",false)) return@withContext Result.success()
        if(!lock.tryLock()) return@withContext Result.success()
        fun invalidKey():Result {
            if(prefs.getString("secret",null)==encoded)
                prefs.edit().putBoolean("invalid",true).remove("status").apply()
            return Result.success()
        }
        fun status(text:String) {
            if(prefs.getString("secret",null)==encoded) prefs.edit().putString("status",text).apply()
        }
        fun retry(text:String):Result {
            status(text)
            return if(runAttemptCount<3) Result.retry() else Result.success()
        }
        try {
            if(app.journal.get("active")!=null || TrainingService.live.value!=null) return@withContext retry("Abgleich nach dem Training")
            prefs.edit().putLong("attempt",System.currentTimeMillis()).apply()
            status("Verbinde mit Garmin …")
            val secret=runCatching { unseal(encoded) }.getOrNull()
                ?: return@withContext invalidKey()
            val token=try {
                requestGarmin("/personalapitoken-service/personal-api/personal-api-key/token","ApiKey $secret",true)
                    .toString(Charsets.UTF_8).trim()
            } catch(e:GarminHttp) {
                if(e.code==400) return@withContext invalidKey()
                throw e
            }
            require(token.isNotBlank())
            val from=LocalDate.parse(prefs.getString("from",null))
            val today=LocalDate.now()
            val pending=app.journal.all().filter { it.key.startsWith("garmin:") }.map { JSONObject(it.data) }
                .filter { it.optBoolean("separate") || it.has("mergeInto") }.minOfOrNull { LocalDate.parse(it.getString("date")) }
            val since=maxOf(from,minOf(pending ?: today,prefs.getString("through",null)?.let { LocalDate.parse(it).minusDays(30) } ?: from))
            var offset=0
            var imported=0
            var incomplete=false
            val visited=mutableSetOf<String>()
            while(true) {
                currentCoroutineContext().ensureActive()
                val path="/activitylist-service/activities/search/activities?start=$offset&limit=50&startDate=$since&endDate=$today"
                val rows=JSONArray(requestGarmin(path,"Bearer $token").toString(Charsets.UTF_8))
                if(rows.length()==0) break
                for(i in 0 until rows.length()) {
                    currentCoroutineContext().ensureActive()
                    val item=GarminItem.parse(rows.getJSONObject(i))
                    if(item.day !in since..today) continue
                    check(visited.add(item.id))
                    val old=app.journal.get(item.key)?.let { JSONObject(it) }
                    if(old!=null && (old.str("reason").isBlank() || (old.str("type")==item.type &&
                        (item.sport==null || old.str("reason")==REVIEW_GARMIN)))) continue
                    if(item.sport==null) {
                        app.storeGarmin(item,null,"Sportart nicht unterstützt")
                        continue
                    }
                    status("Importiere "+item.sport+" · "+item.day)
                    val record=try {
                        item.decodeFit(requestGarmin("/download-service/files/activity/"+item.id,"Bearer $token"))
                    } catch(e:CancellationException) { throw e }
                    catch(e:Exception) {
                        if(e is GarminHttp && (e.code==401 || e.code==403 || e.code==429 || e.code>=500)) throw e
                        if(e is IOException && e !is GarminHttp && e !is java.util.zip.ZipException) throw e
                        incomplete=true
                        app.storeGarmin(item,null,if(e is GarminHttp)"Download fehlgeschlagen (HTTP "+e.code+")" else "FIT-Datei nicht lesbar")
                        continue
                    }
                    currentCoroutineContext().ensureActive()
                    if(prefs.getString("secret",null)!=encoded) return@withContext Result.success()
                    if(app.storeGarmin(item,record).isEmpty()) imported++
                }
                offset+=rows.length()
                if(rows.length()<50) break
            }
            currentCoroutineContext().ensureActive()
            if(prefs.getString("secret",null)==encoded) {
                prefs.edit().putLong("last",System.currentTimeMillis()).apply {
                    if(!incomplete) putString("through",today.toString())
                }.apply()
                val review=app.journal.all().count { it.key.startsWith("garmin:") && JSONObject(it.data).str("reason")==REVIEW_GARMIN }
                status("$imported übernommen"+(if(review>0)" · $review zu prüfen" else "")+
                    if(incomplete)" · Einzelne Dateien fehlen" else "")
                if(imported>0 && app.driveEnabled()) app.queueDrive()
            }
            Result.success()
        } catch(e:CancellationException) { throw e }
        catch(e:GarminHttp) {
            when(e.code) {
                401,403 -> invalidKey()
                429 -> retry("Garmin-Anfragelimit erreicht. Später erneut versuchen.")
                else -> retry("Garmin meldet HTTP "+e.code+". Abgleich unvollständig.")
            }
        } catch(_:IOException) { retry("Garmin nicht erreichbar. Abgleich unvollständig.") }
        catch(_:Exception) { retry("Abgleich unterbrochen. Bitte später erneut versuchen.") }
        finally { lock.unlock() }
    }
}
