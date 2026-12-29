package de.myfirstfitness.training

import android.app.Application
import android.content.Context
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

@Entity
data class Entry(@PrimaryKey val key: String, val data: String)

@Entity(primaryKeys = ["session","stamp"])
data class Point(val session: String, val stamp: Long, val latitude: Double, val longitude: Double,
                 val altitude: Double?, val accuracy: Float, val speed: Float?,
                 val pressureHpa:Float?=null, val verticalAccuracy:Float?=null, val speedAccuracy:Float?=null)

@Dao
interface Journal {
    @Query("SELECT * FROM Entry") fun observe(): Flow<List<Entry>>
    @Query("SELECT * FROM Entry") suspend fun all(): List<Entry>
    @Query("SELECT data FROM Entry WHERE `key`=:key") suspend fun get(key: String): String?
    @Upsert suspend fun save(entry: Entry)
    @Query("DELETE FROM Entry WHERE `key`=:key") suspend fun remove(key: String)
    @Query("DELETE FROM Point WHERE session=:id") suspend fun removePoints(id:String)
    @Upsert suspend fun track(point: Point)
    @Query("SELECT * FROM Point WHERE rowid > :after ORDER BY rowid LIMIT 1000")
    suspend fun batch(after:Long): List<Point>
    @Query("SELECT rowid FROM Point WHERE session=:session AND stamp=:stamp")
    suspend fun rowId(session:String,stamp:Long):Long
    @Query("SELECT COUNT(*) FROM Point") suspend fun pointCount():Int
    @Query("DELETE FROM Point") suspend fun clearPoints()
    @Query("DELETE FROM Entry") suspend fun clearEntries()
    @Insert suspend fun insertPoints(points:List<Point>)
    @Insert suspend fun insertPulse(sample:Pulse)
    @Insert suspend fun insertPulses(samples:List<Pulse>)
    @Query("SELECT * FROM Pulse WHERE session=:id ORDER BY elapsedMs,seq") suspend fun pulses(id:String):List<Pulse>
    @Query("SELECT * FROM Pulse WHERE seq>:after ORDER BY seq LIMIT 1000") suspend fun pulseBatch(after:Long):List<Pulse>
    @Query("SELECT COUNT(*) FROM Pulse") suspend fun pulseCount():Int
    @Query("DELETE FROM Pulse WHERE session=:id") suspend fun removePulses(id:String)
    @Query("DELETE FROM Pulse") suspend fun clearPulses()
    @Query("SELECT * FROM Point WHERE session=:id ORDER BY stamp") suspend fun route(id: String): List<Point>
}

@Database(entities = [Entry::class, Point::class, Pulse::class], version = 3,
    autoMigrations=[AutoMigration(from=1,to=2),AutoMigration(from=2,to=3)])
abstract class TrainingDb : RoomDatabase() {
    abstract fun journal(): Journal
}

class TrainingApp : Application() {
    val db by lazy { Room.databaseBuilder(this, TrainingDb::class.java, "training.db").build() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val journal get() = db.journal()
    val data by lazy { journal.observe().map { it.associate { e -> e.key to JSONObject(e.data) } }
        .flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, emptyMap()) }

    override fun onCreate() {
        super.onCreate()
        // Stop previously queued Sunday requests after upgrading.
        androidx.work.WorkManager.getInstance(this).cancelAllWorkByTag("coach-week")
        deleteSharedPreferences("coach-access")
        scope.launch(Dispatchers.IO) {
            journal.observe().map { rows ->
                rows.filter { it.key=="plan" || it.key.startsWith("check:") ||
                    it.key.startsWith("skip:") || it.key.startsWith("log:") || it.key.startsWith("exercise:") }
                    .associate { it.key to it.data } to rows.any { it.key=="active" }
            }.distinctUntilChanged().drop(1).collect { (_,active) ->
                if(!active && driveEnabled()) queueDrive()
            }
        }
    }

    fun put(key: String, value: JSONObject) {
        val record = Entry(key, value.toString())
        scope.launch { journal.save(record) }
    }

    // A background sync may have added samples while the feedback form was open.
    fun saveFeedback(original:JSONObject,edited:JSONObject) {
        val key="log:"+edited.getString("id")
        scope.launch {
            db.withTransaction {
                val latest=journal.get(key)?.let { JSONObject(it) } ?: return@withTransaction
                if(latest.has("mergedGarminId") && latest.str("mergedGarminId")!=original.str("mergedGarminId")) {
                    for(field in listOf("mergedGarminId","garminLinks","calories","stepCount","stepCountEstimated","avgCadenceSpm",
                        "avgStepLengthCm","stepLengthEstimated","runningOverlapOnly","runWindows","heartRate","blockResults","steps"))
                        if(latest.has(field)) edited.put(field,latest.get(field))
                }
                journal.save(Entry(key,edited.toString()))
            }
        }
    }

    suspend fun saveMorning(today:LocalDate,values:Map<String,Int>,knees:Map<String,Int?>) {
        db.withTransaction {
            val keys=listOf("check:$today")+knees.keys.map { "log:$it" }
            val current=keys.mapNotNull { key -> journal.get(key)?.let { key to JSONObject(it) } }.toMap()
            current.morningUpdates(today,values,knees).forEach { (key,row) ->
                journal.save(Entry(key,row.toString()))
            }
        }
    }

    suspend fun erase(id:String, active:Boolean=false) {
        db.withTransaction {
            val key=if(active) "active" else "log:$id"
            val record=journal.get(key)
            if(record!=null) {
                require(JSONObject(record).str("id")==id && id.isNotBlank())
                journal.remove(key)
            }
            journal.removePoints(id)
            journal.removePulses(id)
        }
    }

}

typealias Data = Map<String, JSONObject>
fun Context.training() = applicationContext as TrainingApp
internal fun Data.morningRuns(today:LocalDate):List<JSONObject> {
    val yesterday=today.minusDays(1).toString()
    return logs().filter { it.str("date")==yesterday && it.containsRun() }
}

internal fun Data.morningUpdates(today:LocalDate,values:Map<String,Int>,knees:Map<String,Int?>):Data {
    val key="check:$today"
    val check=get(key)?.copyJson() ?: JSONObject()
    values.forEach { (name,value) -> check.put(name,value) }
    val updates=mutableMapOf(key to check)
    for(log in morningRuns(today)) {
        val id=log.str("id")
        if(id !in knees) continue
        val score=knees[id] ?: log.optInt("nextKnee",0)
        if(log.optInt("nextKnee",-1)!=score) updates["log:$id"]=log.copyJson().put("nextKnee",score)
    }
    return updates
}

fun Data.plan() = get("plan") ?: JSONObject()
fun Data.logs() = filterKeys { it.startsWith("log:") }.values.sortedByDescending { it.optLong("started") }
fun newLog(s: JSONObject, day: LocalDate = LocalDate.now()): JSONObject =
    JSONObject().put("id",UUID.randomUUID().toString()).put("date",day.toString())
        .put("started",System.currentTimeMillis()).put("sport",s.str("sport"))
        .put("title",s.title()).put("planId",s.str("id")).put("source",s)
        .put("steps",s.optJSONArray("steps")?.let { JSONArray(it.toString()) } ?: JSONArray()).put("elapsed",0)
        .put("index",0).put("segmentStart",0).put("meters",0.0).put("paused",false)

fun Data.forSession(id: String) = logs().find { it.str("planId") == id && id.isNotBlank() }
fun JSONObject.currentStep() = steps().getOrNull(optInt("index"))
fun JSONObject.phaseTime() = optLong("elapsed") - optLong("segmentStart")
fun JSONObject.distance() = if(swim() && has("meters")) str("meters").removeSuffix(".0")+" m" else "%.2f km".format(optDouble("meters",0.0)/1000)
fun JSONObject.containsRun() = str("sport") == "Laufen" || steps().any { it.str("sport") == "Laufen" }

fun JSONObject.finishPhase() {
    val x = currentStep() ?: return
    x.put("actual",phaseTime()).put("actualMeters",optDouble("meters",0.0)-optDouble("startMeters",0.0))
    if (x.has("reps")) x.put("actualReps",x.optInt("resumeReps",x.optInt("reps")))
    x.remove("resumeReps")
    put("index",optInt("index")+1)
    put("segmentStart",optLong("elapsed"))
    put("startMeters",optDouble("meters",0.0))
}

// Keep total time and GPS distance monotonic, even when correcting a mistaken advance.
fun JSONObject.previousPhase():Boolean {
    val index=optInt("index")-1
    val previous=steps().getOrNull(index) ?: return false
    val time=previous.optLong("actual")
    val distance=previous.optDouble("actualMeters",0.0)
    val restart=time>=previous.optLong("seconds",Long.MAX_VALUE) ||
        distance>=previous.optDouble("meters",Double.MAX_VALUE)
    put("index",index)
    put("segmentStart",optLong("elapsed")-if(restart) 0L else time)
    put("startMeters",optDouble("meters",0.0)-if(restart) 0.0 else distance)
    if(previous.has("actualReps")) previous.put("resumeReps",previous.getInt("actualReps"))
    for(field in listOf("actual","actualMeters","actualReps")) previous.remove(field)
    remove("complete")
    put("announceAfterPause",optBoolean("paused"))
    return true
}
