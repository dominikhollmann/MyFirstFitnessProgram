package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

private fun List<Double>.mean()=takeIf { it.isNotEmpty() }?.average()?.roundToInt()

internal fun JSONObject.addRunning(readings:List<RunningSample>,offset:Long=0,end:Long=optLong("elapsed")*1000) {
    val valid=readings.filter { it.ms in 0 until end }
    if(!has("stepCount")) {
        // Integrate only observed intervals. Do not extrapolate across signal losses.
        val estimated=valid.zipWithNext().sumOf { (a,b) ->
            val dt=b.ms-a.ms
            if(dt in 1..10000 && b.stamp-a.stamp==dt && a.spm!=null && b.spm!=null)
                (a.spm+b.spm)*dt/120000.0 else 0.0
        }
        if(estimated>=1) put("stepCount",estimated.roundToInt()).put("stepCountEstimated",true)
    }
    val windows=JSONArray()
    for((start,group) in valid.groupBy { it.ms/30000*30 }.toSortedMap()) {
        val cadence=group.mapNotNull { it.spm }.mean()
        val length=group.mapNotNull { it.cm }.mean()
        windows.put(JSONObject().put("startS",start+offset/1000).put("cadenceSpm",cadence).put("stepLengthCm",length))
    }
    if(windows.length()>0) put("runWindows",windows)
    if(!has("avgCadenceSpm")) put("avgCadenceSpm",valid.mapNotNull { it.spm }.mean())
    if(!has("avgStepLengthCm")) {
        val count=optLong("stepCount")
        val cm=if(count>0 && !optBoolean("stepCountEstimated")) (optDouble("meters",0.0)*100/count).takeIf { it in 1.0..400.0 } else null
        val measured=valid.mapNotNull { it.cm }.mean()
        if(measured!=null) put("avgStepLengthCm",measured)
        else if(cm!=null) put("avgStepLengthCm",cm.roundToInt()).put("stepLengthEstimated",true)
    }
}

internal fun JSONObject.markResume(now:Long,ms:Long=optLong("elapsed")*1000) {
    val anchors=optJSONArray("resumes") ?: JSONArray().also { put("resumes",it) }
    anchors.put(JSONObject().put("stamp",now).put("ms",ms))
}

// Each interval ends at the next pause, not at the next resume.
private data class Active(val stamp:Long,val ms:Long,val end:Long) {
    val until=stamp+end-ms
}
private fun JSONObject.activeTimes():List<Active> {
    val resume=items("resumes").ifEmpty {
        // Older phone recordings stored clock offsets only on GPS (re)acquisition.
        if(has("garminId")) emptyList() else buildList<JSONObject> {
            var origin=getLong("started")
            for(anchor in items("routeClock")) {
                val ms=anchor.optLong("ms")
                val newOrigin=anchor.optLong("stamp")-ms
                if(ms in 1 until optLong("elapsed")*1000 && newOrigin-origin>2000 &&
                    ms>(lastOrNull()?.optLong("ms") ?: 0L)) {
                    add(anchor)
                    origin=newOrigin
                }
            }
        }
    }
    return (0..resume.size).map { i ->
        val anchor=resume.getOrNull(i-1)
        Active(anchor?.getLong("stamp") ?: getLong("started"),anchor?.getLong("ms") ?: 0L,
            resume.getOrNull(i)?.getLong("ms") ?: (optLong("elapsed")-(optJSONObject("swimActual")?.optLong("elapsed") ?: 0L))*1000)
    }
}

internal const val REVIEW_GARMIN="Ähnliche Aufzeichnung vorhanden"
internal data class GarminMatch(val phone:JSONObject?=null,val reason:String="")

// Keep the phone's active clock, but intersect it with the requested sport only.
private fun JSONObject.blockTimes(span:Span)=activeTimes().mapNotNull { interval ->
    val start=max(interval.ms,span.from)
    val end=min(interval.end,span.to)
    if(start<end) Active(interval.stamp+start-interval.ms,start,end) else null
}

internal data class GarminBlock(val span:Span,val start:Long)

internal fun JSONObject.garminBlock(sport:String,start:Long,end:Long):GarminBlock? {
    if(sport !in listOf("Laufen","Radfahren") || optBoolean("manual") || optBoolean("pending") ||
        has("garminId") || optLong("started")<=0) return null
    val linked=optJSONObject("garminLinks")
    if(linked?.has(sport)==true || (linked==null && has("mergedGarminId"))) return null
    val blocks=if(bars()==listOf(sport)) {
        listOf(Span(sport,0,0,optLong("elapsed")*1000,optDouble("meters",0.0)))
    } else {
        if(items("blockResults").isEmpty()) return null
        spans().filter { it.sport==sport }
    }
    return blocks.mapNotNull { span ->
        val times=blockTimes(span)
        if(times.any { it.stamp<end && it.until>start }) GarminBlock(span,times.first().stamp) else null
    }.singleOrNull()
}

internal fun JSONObject.reviewBlock(row:JSONObject):GarminBlock? {
    val start=row.optLong("started")
    return garminBlock(garminSport(row.str("type")) ?: return null,start,
        row.optLong("ended",start+row.optLong("elapsed")*1000))
}

internal fun Data.mergeChoices(row:JSONObject)=logs().filter { it.reviewBlock(row)!=null }

internal fun Data.garminMatch(watch:JSONObject,chosen:String=""):GarminMatch {
    val sport=watch.str("sport")
    val start=watch.getLong("started")
    val end=watch.getLong("ended")
    val possible=logs().filter { other ->
        val old=other.optLong("started")
        val until=other.optLong("timerStopped",other.optLong("ended",old+other.optLong("elapsed")*1000))
        sport in other.bars() && if(other.optBoolean("manual") || other.optBoolean("pending")) {
            other.str("date")==watch.str("date") && (other.optLong("elapsed")==0L ||
                abs(other.optLong("elapsed")-watch.optLong("elapsed"))<=max(90L,watch.optLong("elapsed")/10))
        } else old<end && until>start
    }
    val review=GarminMatch(reason=REVIEW_GARMIN)
    if(possible.isEmpty() && chosen.isEmpty()) return GarminMatch()
    val phone=(if(chosen.isEmpty()) possible.singleOrNull() else possible.singleOrNull { it.str("id")==chosen }) ?: return review
    val span=phone.garminBlock(sport,start,end)?.span ?: return review
    val times=phone.blockTimes(span)
    val length=span.to-span.from
    val watchLength=watch.optLong("elapsed")*1000
    val watchTimes=watch.activeTimes()
    var cursor=0
    var overlap=0L
    for(t in times) {
        while(cursor<watchTimes.size && watchTimes[cursor].until<=t.stamp) cursor++
        var i=cursor
        while(i<watchTimes.size && watchTimes[i].stamp<t.until) {
            val w=watchTimes[i++]
            overlap+=(min(t.until,w.until)-max(t.stamp,w.stamp)).coerceAtLeast(0)
        }
    }
    // Old recordings with substantial unlocated pauses cannot be aligned safely.
    val full=phone.activeTimes()
    val stopped=phone.optLong("timerStopped",phone.optLong("ended",full.last().until))
    if(length<=0 || watchLength<=0 || overlap<=0 ||
        listOf(full,watchTimes).any { intervals -> intervals.any { it.end<it.ms } ||
            intervals.zipWithNext().any { (a,b) -> a.until>b.stamp } } ||
        (chosen.isEmpty() && (abs(stopped-full.last().until)>15000 || overlap<0.7*max(length,watchLength)))) return review
    return GarminMatch(phone)
}

internal data class Supplement(val log:JSONObject,val extra:List<Pulse>)

internal fun JSONObject.supplement(watch:GarminRecording,existing:List<Pulse>):Supplement {
    val src=watch.log
    val sport=src.str("sport")
    val span=requireNotNull(garminBlock(sport,src.getLong("started"),src.getLong("ended"))).span
    val result=copyJson().put("mergedGarminId",src.getString("garminId"))
    result.put("garminLinks",(result.optJSONObject("garminLinks") ?: JSONObject()).put(sport,src.getString("garminId")))
    val times=blockTimes(span)
    fun activeMs(stamp:Long):Long? {
        val pos=times.binarySearchBy(stamp) { it.stamp }
        val interval=times.getOrNull(if(pos>=0) pos else -pos-2) ?: return null
        return if(stamp<interval.until) interval.ms+stamp-interval.stamp else null
    }
    val steps=result.steps()
    val ends=steps.map { it.optLong("actual")*1000 }.runningFold(0L,Long::plus).drop(1)
    val extra=mutableListOf<Pulse>()
    for(p in watch.samples) {
        val ms=activeMs(p.stamp) ?: continue
        if(ms<=(extra.lastOrNull()?.elapsedMs ?: -1L)) continue
        val pos=existing.binarySearchBy(ms) { it.elapsedMs }
        if(pos>=0) continue
        val after=-pos-1
        if(existing.getOrNull(after-1)?.let { ms-it.elapsedMs<2000 }==true ||
            existing.getOrNull(after)?.let { it.elapsedMs-ms<1000 }==true) continue
        val i=ends.indexOfFirst { it>ms }.takeIf { it>=0 } ?: steps.lastIndex.coerceAtLeast(0)
        val x=steps.getOrNull(i)
        extra.add(Pulse(str("id"),p.stamp,ms,i,p.bpm,x?.optInt("low") ?: 0,x?.optInt("high") ?: 0))
    }
    if(extra.isNotEmpty()) {
        val all=(existing+extra).sortedBy { it.elapsedMs }
        val end=activeTimes().last().end
        if(bars().size==1) result.put("heartRate",result.recordPulseResults(all,end))
        else {
            // Recompute only affected summaries. Other blocks may have manual corrections.
            result.put("heartRate",pulseSummary(all,end))
            val affected=extra.map { it.step }.toSet()
            val byStep=all.groupBy { it.step }
            for(i in affected) steps[i].put("heartRate",pulseSummary(byStep[i].orEmpty(),ends[i]))
            val block=result.items("blockResults").single { it.str("sport")==sport && it.optInt("blockIndex")==span.block }
            block.put("heartRate",pulseSummary(all.filter { it.elapsedMs in span.from until span.to },span.to))
        }
    }
    val watchTimes=src.activeTimes()
    val sameBounds=times.size==watchTimes.size && times.zip(watchTimes).all { (a,b) ->
        abs(a.stamp-b.stamp)<=5000 && abs(a.until-b.until)<=5000
    } && abs(src.getLong("ended")-times.last().until)<=5000 && abs(src.optLong("elapsed")*1000-(span.to-span.from))<=5000
    if(sameBounds) {
        if(bars().size==1 && !result.has("calories")) result.put("calories",src.opt("calories"))
        for(key in listOf("stepCount","stepCountEstimated","avgCadenceSpm","avgStepLengthCm","stepLengthEstimated"))
            if(!result.has(key)) result.put(key,src.opt(key))
    }
    if(sport=="Laufen") {
        val filtered=watch.running.mapNotNull { r -> activeMs(r.stamp)?.let { r.copy(ms=it-span.from) } }
        result.addRunning(filtered,span.from,span.to-span.from)
        if(!sameBounds && filtered.isNotEmpty()) result.put("runningOverlapOnly",true)
    }
    return Supplement(result,extra)
}
