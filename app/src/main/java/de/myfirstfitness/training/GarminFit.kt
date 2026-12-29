package de.myfirstfitness.training

import com.garmin.fit.*
import org.json.*
import java.io.ByteArrayInputStream
import java.time.*
import java.util.zip.ZipInputStream
import kotlin.math.*

internal fun garminSport(type:String):String? = when(type.lowercase()) {
    "other","other_activity","uncategorized","generic","bouldering","sonstige" -> "Bouldern"
    "swimming","lap_swimming","open_water_swimming","pool_swimming" -> "Schwimmen"
    "running","trail_running","treadmill_running","indoor_running","track_running","virtual_run","ultra_run","street_running" -> "Laufen"
    "cycling","road_biking","mountain_biking","gravel_cycling","indoor_cycling","virtual_ride","e_bike_fitness",
    "e_bike_mountain","cyclocross","bmx","track_cycling","commuting","touring","recumbent_cycling","bike_commuting" -> "Radfahren"
    else -> null
}

internal data class GarminItem(val id:String,val type:String,val name:String,val day:LocalDate) {
    val sport=garminSport(type)
    val key="garmin:$id"
    fun receipt(reason:String)=JSONObject().put("date",day.toString()).put("name",name).put("type",type).put("reason",reason)
    companion object {
        fun parse(row:JSONObject):GarminItem {
            val id=row.getLong("activityId").also { require(it>0) }.toString()
            val type=row.optJSONObject("activityType")?.str("typeKey")?.takeIf { it.isNotBlank() } ?: "Unbekannt"
            val local=row.getString("startTimeLocal")
            return GarminItem(id,type,row.str("activityName").take(150),LocalDate.parse(local.take(10)))
        }
    }
}

internal data class GarminRecording(val log:JSONObject,val samples:List<Pulse>,val points:List<Point>)

private fun ByteArray.unpackFit():ByteArray {
    if(take(2)!=listOf(80.toByte(),75.toByte())) return this
    ZipInputStream(ByteArrayInputStream(this)).use { zip ->
        repeat(12) {
            val file=zip.nextEntry ?: error("FIT fehlt")
            if(!file.isDirectory) {
                require(file.name.endsWith(".fit",true))
                return zip.limitedGarminBytes(16_000_000)
            }
        }
        error("ZIP")
    }
}

internal fun GarminItem.decodeFit(bytes:ByteArray):GarminRecording {
    val data=bytes.unpackFit()
    require(Decode().checkFileIntegrity(data.inputStream()))
    val records=mutableListOf<RecordMesg>()
    val sessions=mutableListOf<SessionMesg>()
    val events=mutableListOf<EventMesg>()
    val lengths=JSONArray()
    require(Decode().read(data.inputStream(),MesgListener { msg ->
        when(msg.num) {
            MesgNum.SESSION -> sessions.add(SessionMesg(msg))
            MesgNum.RECORD -> { require(records.size<150000);records.add(RecordMesg(msg)) }
            MesgNum.EVENT -> EventMesg(msg).takeIf { it.event==Event.TIMER }?.let { events.add(it) }
            MesgNum.LENGTH -> if(sport=="Schwimmen" && lengths.length()<2000) {
                val l=LengthMesg(msg)
                lengths.put(JSONObject().put("seconds",l.totalTimerTime?.toDouble()).put("rest",l.lengthType==LengthType.IDLE)
                    .put("strokes",l.totalStrokes?.toInt()).put("stroke",l.swimStroke?.name))
            }
        }
    }))
    val s=sessions.single()
    val start=s.startTime.date.time
    val timer=(s.totalTimerTime ?: s.totalElapsedTime).toDouble()
    val wall=(s.totalElapsedTime ?: s.totalTimerTime).toDouble()
    require(timer in 0.1..604800.0 && wall in 0.1..604800.0)
    val duration=(timer*1000).roundToLong()
    val end=start+(wall*1000).roundToLong()
    val session="garmin-$id"
    val log=newLog(JSONObject().put("sport",requireNotNull(sport)),day)
        .put("id",session).put("garminId",id).put("started",start).put("ended",end)
        .put("elapsed",timer.roundToLong().coerceAtLeast(1)).put("calories",s.totalCalories?.toInt())
        .put("avgTemperature",s.avgTemperature?.toInt()).put("maxTemperature",s.maxTemperature?.toInt())
    log.remove("meters")
    if(sport!="Bouldern") log.put("meters",s.totalDistance?.takeIf { it.isFinite() && it>0 })
    if(sport=="Schwimmen") {
        log.put("poolMeters",s.poolLength?.toDouble()).put("lengths",s.numActiveLengths?.toInt()).put("strokes",s.totalStrokes?.toLong())
        if(lengths.length()>0) log.put("swimLengths",lengths)
    }
    val samples=mutableListOf<Pulse>()
    val points=mutableListOf<Point>()
    val changes=events.mapNotNull { e -> e.timestamp?.date?.time?.let { it to e.eventType?.name.orEmpty() } }.sortedBy { it.first }
    var cursor=0
    var pausedAt:Long?=null
    var paused=0L
    var anchor=true
    for(r in records) {
        val stamp=r.timestamp?.date?.time ?: continue
        if(stamp !in start..end+1000) continue
        while(cursor<changes.size && changes[cursor].first<=stamp) {
            val (time,kind)=changes[cursor++]
            if(kind.startsWith("STOP") && pausedAt==null) pausedAt=time
            if(kind=="START" && pausedAt!=null) {
                paused+=time-pausedAt
                pausedAt=null
                anchor=true
            }
        }
        if(pausedAt!=null && stamp>pausedAt) continue
        val ms=stamp-start-paused
        if(ms !in 0..duration+1000) continue
        r.heartRate?.toInt()?.takeIf { it in 1..300 }?.let {
            samples.add(Pulse(session,stamp,min(ms,duration),0,it,0,0))
        }
        if(sport!="Laufen" && sport!="Radfahren") continue
        val lat=(r.positionLat ?: continue)*180.0/2147483648
        val lon=(r.positionLong ?: continue)*180.0/2147483648
        if(abs(lat)>90 || (lat==0.0 && lon==0.0) || stamp<=(points.lastOrNull()?.stamp ?: 0)) continue
        if(anchor) { log.appendClock(stamp,ms);anchor=false }
        points.add(Point(session,stamp,lat,lon,(r.enhancedAltitude ?: r.altitude)?.toDouble(),
            r.gpsAccuracy?.toFloat()?.takeIf { it>0 } ?: 5f,r.enhancedSpeed ?: r.speed))
    }
    // Smart recording is irregular. Prefer the device average and never infer continuous coverage.
    val avg=s.avgHeartRate?.toInt() ?: samples.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt()
    val peak=s.maxHeartRate?.toInt() ?: samples.maxOfOrNull { it.bpm }
    if(avg!=null || peak!=null) log.put("heartRate",JSONObject().put("avgBpm",avg).put("maxBpm",peak).put("count",samples.size))
    return GarminRecording(log,samples,points)
}

internal fun Data.garminDuplicate(log:JSONObject):Boolean = logs().any { other ->
    val start=log.optLong("started")
    val old=other.optLong("started")
    val sameSport=log.str("sport") in other.bars()
    val overlap=min(log.optLong("ended"),other.optLong("ended",old+other.optLong("elapsed")*1000))-max(start,old)
    val shortest=min(log.optLong("elapsed"),other.optLong("elapsed"))
    other.str("id")==log.str("id") || sameSport && (if(other.optBoolean("manual")) {
        other.str("date")==log.str("date") && (other.optLong("elapsed")==0L ||
            abs(other.optLong("elapsed")-log.optLong("elapsed"))<=max(90L,log.optLong("elapsed")/10))
    } else shortest>0 && overlap>=shortest*500)
}
