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
                 val altitude: Double?, val accuracy: Float, val speed: Float?)

@Dao
interface Journal {
    @Query("SELECT * FROM Entry") fun observe(): Flow<List<Entry>>
    @Query("SELECT * FROM Entry") suspend fun all(): List<Entry>
    @Query("SELECT data FROM Entry WHERE `key`=:key") suspend fun get(key: String): String?
    @Upsert suspend fun save(entry: Entry)
    @Query("DELETE FROM Entry WHERE `key`=:key") suspend fun remove(key: String)
    @Query("DELETE FROM Point WHERE session=:id") suspend fun removePoints(id:String)
    @Upsert suspend fun track(point: Point)
    @Query("SELECT * FROM Point ORDER BY stamp") suspend fun points(): List<Point>
    @Query("SELECT * FROM Point WHERE session=:id ORDER BY stamp") suspend fun route(id: String): List<Point>
}

@Database(entities = [Entry::class, Point::class], version = 1)
abstract class TrainingDb : RoomDatabase() {
    abstract fun journal(): Journal
}

class TrainingApp : Application() {
    internal val coach by lazy { CoachApi(this) }
    val db by lazy { Room.databaseBuilder(this, TrainingDb::class.java, "training.db").build() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val journal get() = db.journal()
    val data by lazy { journal.observe().map { it.associate { e -> e.key to JSONObject(e.data) } }
        .flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, emptyMap()) }

    fun put(key: String, value: JSONObject) {
        val record = Entry(key, value.toString())
        scope.launch { journal.save(record) }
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
        }
    }

    suspend fun accept(raw: String,draftKey:String?=null) {
        db.withTransaction {
            val current = JSONObject(journal.get("plan") ?: "{}")
            if(draftKey!=null) {
                val draft=JSONObject(journal.get(draftKey) ?: error("Dieser Vorschlag ist nicht mehr verfügbar."))
                require(draft.getString("raw")==raw)
                val records=journal.all().associate { it.key to JSONObject(it.data) }
                records.coachProposal(draft.getJSONObject("answer"),LocalDate.now())
                journal.remove(draftKey)
            }
            val new = readPlan(raw, current)
            val id = "version:" + new.str("proposalId")
            require(journal.get(id) == null) { "Dieser Vorschlag wurde bereits verwendet. Bitte einen neuen Vorschlag erstellen." }
            journal.save(Entry(id, new.toString()))
            journal.save(Entry("plan", new.toString()))
        }
    }
}

typealias Data = Map<String, JSONObject>
fun Context.training() = applicationContext as TrainingApp
fun Data.plan() = get("plan") ?: JSONObject()
fun Data.logs() = filterKeys { it.startsWith("log:") }.values.sortedByDescending { it.optLong("started") }
private val locationFields = setOf("lat","lon","lng","latitude","longitude","targetlat","targetlon",
    "gps","gpspoints","coordinates","location","locations","track","polyline")
private fun withoutLocations(value:Any):Any = when(value) {
    is JSONObject -> JSONObject().also { clean ->
        value.keys().forEach { k ->
            if(k.lowercase() !in locationFields) clean.put(k,withoutLocations(value.get(k)))
        }
    }
    is JSONArray -> JSONArray().also { clean ->
        for(i in 0 until value.length()) clean.put(withoutLocations(value.get(i)))
    }
    else -> value
}

fun Data.summary(raw: Boolean = false): JSONObject {
    val out = JSONObject().put("schemaVersion",1).put("basePlanId",plan().optString("proposalId","initial"))
        .put("plan",plan()).put("preferences",get("profile"))
    val history = logs().map { l ->
        val s = l.copyJson().put("status", status(l))
        if (!raw) {
            s.remove("gps")
            s.remove("targetLat")
            s.remove("targetLon")
            s.remove("source")
            s.remove("assignedPlan")
        }
        s
    }
    out.put("activities",JSONArray(history)).put("checks",JSONObject(filterKeys { it.startsWith("check:") }))
    out.put("skipped",JSONArray(filterKeys { it.startsWith("skip:") }.values.toList()))
    return if(raw) out else withoutLocations(out) as JSONObject
}

fun newLog(s: JSONObject, day: LocalDate = LocalDate.now()): JSONObject =
    JSONObject().put("id",UUID.randomUUID().toString()).put("date",day.toString())
        .put("started",System.currentTimeMillis()).put("sport",s.str("sport"))
        .put("title",s.title()).put("planId",s.str("id")).put("source",s)
        .put("steps",s.optJSONArray("steps")?.let { JSONArray(it.toString()) } ?: JSONArray()).put("elapsed",0)
        .put("index",0).put("segmentStart",0).put("meters",0.0).put("paused",false)

fun Data.forSession(id: String) = logs().find { it.str("planId") == id && id.isNotBlank() }
fun JSONObject.currentStep() = steps().getOrNull(optInt("index"))
fun JSONObject.phaseTime() = optLong("elapsed") - optLong("segmentStart")
fun JSONObject.distance() = "%.2f km".format(optDouble("meters",0.0)/1000)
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
