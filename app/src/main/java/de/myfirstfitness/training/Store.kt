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
    @Upsert suspend fun track(point: Point)
    @Query("SELECT * FROM Point ORDER BY stamp") suspend fun points(): List<Point>
    @Query("SELECT * FROM Point WHERE session=:id ORDER BY stamp") suspend fun route(id: String): List<Point>
}

@Database(entities = [Entry::class, Point::class], version = 1)
abstract class TrainingDb : RoomDatabase() {
    abstract fun journal(): Journal
}

class TrainingApp : Application() {
    val db by lazy { Room.databaseBuilder(this, TrainingDb::class.java, "training.db").build() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val journal get() = db.journal()
    val data by lazy { journal.observe().map { it.associate { e -> e.key to JSONObject(e.data) } }
        .flowOn(Dispatchers.IO).stateIn(scope, SharingStarted.Eagerly, emptyMap()) }

    fun put(key: String, value: JSONObject) {
        val record = Entry(key, value.toString())
        scope.launch { journal.save(record) }
    }

    suspend fun accept(raw: String) {
        db.withTransaction {
            val current = JSONObject(journal.get("plan") ?: "{}")
            val new = readPlan(raw, current)
            val id = "version:" + new.str("proposalId")
            require(journal.get(id) == null) { "Bekannter Planstand" }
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

fun Data.match(s: JSONObject): List<JSONObject> {
    if(s.isTraining() || s.optBoolean("manual")) return emptyList()
    val day=LocalDate.parse(s.str("date"))
    val time=java.time.Instant.ofEpochMilli(s.getLong("started")).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    val seconds=s.optLong("elapsed")
    return plan().onDay(day).filter { candidate ->
        val id=candidate.str("id")
        val start=java.time.LocalTime.parse(candidate.str("time"))
        val end=candidate.str("until").takeIf { it.isNotEmpty() }?.let(java.time.LocalTime::parse) ?: start
        val expected=candidate.seconds()
        val timed=candidate.steps().all { it.has("seconds") }
        val distance=candidate.steps().sumOf { it.optLong("meters") }
        val during=time.toSecondOfDay() in (start.toSecondOfDay()-3600)..(end.toSecondOfDay()+3600)
        candidate.str("sport")==s.str("sport") && during && forSession(id)==null && !containsKey("skip:$id") &&
            (if(timed) seconds in (expected*0.7).toLong()..(expected*1.35).toLong()
             else distance>0 && s.optDouble("meters") in distance*0.85..distance*1.15)
    }
}
fun Data.summary(raw: Boolean = false): JSONObject {
    val out = JSONObject().put("schemaVersion",1).put("basePlanId",plan().optString("proposalId","initial"))
        .put("plan",plan()).put("preferences",get("profile"))
    val history = logs().map { l ->
        val s = l.copyJson()
        if (!raw) {
            s.remove("gps")
            s.remove("targetLat")
            s.remove("targetLon")
            s.remove("source")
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
        .put("steps",s.optJSONArray("steps") ?: JSONArray()).put("elapsed",0)
        .put("index",0).put("segmentStart",0).put("meters",0.0).put("paused",false)

fun Data.forSession(id: String) = logs().find { it.str("planId") == id && id.isNotBlank() }
fun JSONObject.currentStep() = steps().getOrNull(optInt("index"))
fun JSONObject.phaseTime() = optLong("elapsed") - optLong("segmentStart")
fun JSONObject.distance() = "%.2f km".format(optDouble("meters",0.0)/1000)
fun JSONObject.containsRun() = str("sport") == "Laufen" || steps().any { it.str("sport") == "Laufen" }

fun JSONObject.finishPhase() {
    val x = currentStep() ?: return
    x.put("actual",phaseTime()).put("actualMeters",optDouble("meters",0.0)-optDouble("startMeters",0.0))
    if (x.has("reps")) x.put("actualReps",x.optInt("reps"))
    put("index",optInt("index")+1)
    put("segmentStart",optLong("elapsed"))
    put("startMeters",optDouble("meters",0.0))
}
