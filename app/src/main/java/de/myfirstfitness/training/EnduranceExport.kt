package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.*

private val outdoor=setOf("Laufen","Radfahren","Wandern")
private fun Double.tenth()=round(this*10)/10
private fun List<Pulse>.averagePulse()=takeIf { size>=3 }?.map { it.bpm }?.average()?.roundToInt()

internal data class Span(val sport:String,val block:Int,val from:Long,val to:Long,val meters:Double)
internal fun JSONObject.spans():List<Span> {
    val blocks=items("blockResults").ifEmpty { listOf(this) }
    var cursor=0L
    return blocks.map { part ->
        val start=cursor
        cursor+=part.optLong("elapsed")*1000
        Span(part.str("sport"),part.optInt("blockIndex"),start,cursor,part.optDouble("meters",0.0))
    }.filter { (it.sport in outdoor || (has("garminId") && it.sport in listOf("Bouldern","Schwimmen"))) && it.to>it.from }
}

private class Window(val start:Long,val end:Long) {
    var distance=0.0
    var filtered=0.0
    var climbed=0.0
    var descended=0.0
    var heightCoverage=0.0
    var measured=0L

    fun add(edge:Travel) {
        val overlap=min(edge.to,end)-max(edge.from,start)
        if(overlap<=0) return
        val fraction=overlap.toDouble()/(edge.to-edge.from)
        measured+=overlap
        distance+=edge.meters*fraction
        filtered+=edge.smoothMeters*fraction
        edge.rise?.let {
            heightCoverage+=edge.meters*fraction
            climbed+=max(it,0.0)*fraction
            descended+=max(-it,0.0)*fraction
        }
    }

    fun row(origin:Long,values:List<Pulse>):JSONArray {
        val seconds=(end-start)/1000.0
        val height=heightCoverage>=20 && heightCoverage>=distance*0.8
        return JSONArray().put((start-origin)/1000).put(seconds).put(values.averagePulse() ?: JSONObject.NULL)
            .put(distance.tenth().takeIf { measured>0 } ?: JSONObject.NULL)
            .put((round(filtered*3600/measured*1000)/1000).takeIf { measured>=(end-start)*0.8 } ?: JSONObject.NULL)
            .put(climbed.tenth().takeIf { height } ?: JSONObject.NULL)
            .put(descended.tenth().takeIf { height } ?: JSONObject.NULL)
            .put(if(height) ((climbed-descended)*100/heightCoverage).tenth() else JSONObject.NULL)
            .put((measured/1000.0).tenth())
    }
}

private fun Span.splits(edges:List<Travel>,pulses:List<Pulse>):JSONArray {
    val result=JSONArray()
    var start=from
    var distance=0.0
    var km=1
    var index=0
    fun split(end:Long,meters:Double) {
        val first=index
        while(index<pulses.size && pulses[index].elapsedMs<end) index++
        result.put(JSONObject().put("meters",meters.tenth()).put("seconds",((end-start)/1000.0).tenth())
            .put("avgBpm",pulses.subList(first,index).averagePulse()))
        start=end
    }
    for(edge in edges) {
        if(distance+edge.meters+0.000001>=km*1000.0) {
            val fraction=(km*1000.0-distance)/edge.meters
            split(edge.from+((edge.to-edge.from)*fraction).roundToLong(),1000.0)
            km++
        }
        distance+=edge.meters
    }
    val rest=distance-(km-1)*1000.0
    if(rest>=0.1 && start<to) split(to,rest)
    return result
}

// Compare trailing 10-second means at the end of each effort and 60/120 s later.
// A free activity uses its highest complete 10-second window. No inference beyond the recording.
private fun Span.recovery(values:List<Pulse>,ends:List<Long>):JSONArray {
    val result=JSONArray()
    if(values.size<6) return result
    fun index(ms:Long):Int {
        var i=0
        var j=values.size
        while(i<j) {
            val m=(i+j)/2
            if(values[m].elapsedMs<ms) i=m+1 else j=m
        }
        return i
    }
    fun mean(end:Long):Int? {
        val samples=values.subList(index(end-10000),index(end))
        if(samples.size<3 || samples.last().elapsedMs-samples.first().elapsedMs<6000) return null
        return samples.averagePulse()
    }
    val peak=ends.none { it+60000<=to }
    val candidates=if(peak) {
        listOfNotNull((from+10000..to step 10000).mapNotNull { ms -> mean(ms)?.let { ms to it } }.maxByOrNull { it.second }?.first)
    } else ends
    for(end in candidates) {
        if(end+60000>to) continue
        val bpm=mean(end) ?: continue
        val row=JSONObject().put("reference",if(peak) "peak" else "stepEnd").put("atSecond",(end-from)/1000).put("baselineBpm",bpm)
        val first=values[index(end-10000)]
        for(seconds in listOf(60,120)) {
            val until=end+seconds*1000
            if(until>to) continue
            val after=mean(until) ?: continue
            val last=values[index(until)-1]
            if(abs((last.stamp-first.stamp)-(last.elapsedMs-first.elapsedMs))>2000) continue
            row.put("drop${seconds}Bpm",bpm-after)
        }
        if(row.has("drop60Bpm") || row.has("drop120Bpm")) result.put(row)
    }
    return result
}

internal fun Span.analysis(raw:List<Travel>,samples:List<Pulse>,ends:List<Long>):JSONObject? {
    val values=samples.filter { it.elapsedMs in from until to }.sortedBy { it.elapsedMs }
    val track=raw.filter { it.from>=from && it.from<to && it.to<=to+1000 }
    if(track.isEmpty() && values.size<3) return null
    // Reconcile spherical replay with Android's ellipsoidal distance, never stretch a partial track.
    val ratio=(meters/track.sumOf { it.meters }).takeIf { it in 0.99..1.01 } ?: 1.0
    val edges=track.map { edge ->
        edge.copy(to=min(edge.to,to),meters=edge.meters*ratio,smoothMeters=edge.smoothMeters*ratio)
    }
    val cuts=edges.mapTo(java.util.TreeSet<Long>()) { it.phaseStart }.apply { add(from); add(to) }
    val windows=mutableMapOf<Long,Window>()
    fun key(ms:Long)=maxOf(from+(ms-from)/30000*30000,cuts.floor(ms) ?: from)
    fun window(at:Long)=windows.getOrPut(at) {
        Window(at,min(from+((at-from)/30000+1)*30000,cuts.higher(at) ?: to))
    }
    for(edge in edges) {
        var at=key(edge.from)
        while(at<edge.to) {
            val w=window(at)
            w.add(edge)
            at=w.end
        }
    }
    val pulseGroups=values.groupBy { key(it.elapsedMs) }
    pulseGroups.filterValues { it.size>=3 }.keys.forEach { window(it) }
    val heights=edges.filter { it.rise!=null }
    val complete=edges.isNotEmpty() && edges.zipWithNext().none { (a,b) -> b.from-a.to>10000 } &&
        edges.first().from-from<=10000 && to-edges.last().to<=10000
    return JSONObject().put("sport",sport).put("blockIndex",block)
        .put("series",JSONArray(windows.toSortedMap().map { (ms,w) -> w.row(from,pulseGroups[ms].orEmpty()) }))
        .put("splits",if(complete) splits(edges,values) else null).put("recovery",recovery(values,ends))
        .apply {
            if(heights.isNotEmpty()) {
                val (up,down)=elevationTotals(edges)
                put("ascentM",up.tenth())
                put("descentM",down.tenth())
                put("heightSource",when {
                    heights.all { it.barometric } -> "barometer"
                    heights.none { it.barometric } -> "gps"
                    else -> "mixed"
                })
                put("elevationCoveredM",heights.sumOf { it.meters }.tenth())
            }
        }
}

// Keep the regular GPS/pulse columns unchanged. Cadence can also be available without either sensor.
internal fun JSONObject.withRunning(span:Span,analysis:JSONObject?):JSONObject? {
    if(span.sport!="Laufen" || !has("runWindows")) return analysis
    val rows=items("runWindows").filter { it.optLong("startS")*1000 in span.from until span.to }
    if(rows.isEmpty()) return analysis
    val report=analysis ?: JSONObject().put("sport",span.sport).put("blockIndex",span.block).put("series",JSONArray())
    report.put("runningSeries",JSONArray(rows.map { row ->
        JSONObject().put("startS",row.getLong("startS")-span.from/1000)
            .put("cadenceSpm",row.opt("cadenceSpm")).put("stepLengthCm",row.opt("stepLengthCm"))
    }))
    return report
}

internal fun JSONObject.endurance(points:List<Point>,samples:List<Pulse>,output:JSONObject):List<JSONObject> {
    val spans=spans()
    val edges=travel(points,spans.maxOfOrNull { it.to } ?: return emptyList())
    var cursor=0L
    val ends=mutableListOf<Long>()
    val stepsOut=output.items("steps")
    steps().forEachIndexed { index,step ->
        val start=cursor
        cursor+=step.optLong("actual")*1000
        if(cursor-start>=10000 && !step.optBoolean("transition")) ends.add(cursor)
        if(step.has("minMps") && index in stepsOut.indices) {
            val times=LongArray(3)
            for(edge in edges) {
                val overlap=min(cursor,edge.to)-max(start,edge.from)
                if(overlap<=0) continue
                val speed=edge.smoothMeters*1000/(edge.to-edge.from)
                times[when {
                    speed<step.optDouble("minMps") -> 0
                    speed>step.optDouble("maxMps") -> 2
                    else -> 1
                }]+=overlap
            }
            if(times.sum()>0) stepsOut[index].put("speedSeconds",JSONArray(times.map { (it/1000.0).tenth() }))
        }
    }
    return spans.mapNotNull { span ->
        withRunning(span,span.analysis(edges,samples,ends.filter { it>span.from && it<=span.to }))
    }
}

internal suspend fun Data.withEndurance(today:LocalDate,message:String,
    route:suspend (String)->List<Point>,pulses:suspend (String)->List<Pulse>):JSONObject {
    val doc=driveSummary(today,message)
    val activities=doc.items("activities")
    val recent=logs().filter { it.str("date")>=detailStart(today) }
    var remaining=949500-doc.toString().length
    for((index,log) in recent.withIndex()) {
        val id=log.str("id")
        if(id.isBlank() || log.optBoolean("manual") || log.spans().isEmpty()) continue
        val activity=activities[index]
        val before=activity.toString().length
        val parts=log.endurance(route(id),pulses(id),activity)
        if(parts.isEmpty()) continue
        doc.put("seriesColumns",JSONArray(listOf("startS","durationS","avgBpm","meters","kmh","ascentM","descentM","gradePct","trackedS")))
        activity.put("endurance",JSONArray(parts))
        if(activity.toString().length-before>remaining) {
            doc.put("enduranceTruncated",true)
            parts.forEach { it.remove("series");it.remove("runningSeries") }
            if(activity.toString().length-before>remaining) {
                activity.remove("endurance")
                activity.items("steps").forEach { it.remove("speedSeconds") }
            }
        }
        remaining-=activity.toString().length-before
    }
    return doc
}
