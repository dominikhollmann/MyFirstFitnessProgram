package de.myfirstfitness.training

import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.*

internal enum class StatsPeriod(val label:String) {
    WEEKS("4 Wochen"), QUARTER("3 Monate"), YEAR("1 Jahr"), ALL("Gesamt")
}
internal enum class PlanScope(val label:String) { ALL("Gesamt"), PLANNED("Mit Plan"), FREE("Ohne Plan") }
internal data class StatActivity(val log:JSONObject,val day:LocalDate,val parts:List<JSONObject>) {
    val seconds=parts.sumOf { it.optLong("elapsed") }
    val meters=parts.sumOf { it.optDouble("meters",0.0) }
    val running=parts.filter { it.str("sport")=="Laufen" }
}
internal data class Bucket(val start:LocalDate,val end:LocalDate,val activities:List<StatActivity>,val checks:List<JSONObject>) {
    val times=activities.flatMap { it.parts }.groupBy { it.str("sport") }.mapValues { (_,parts)->parts.sumOf { it.optLong("elapsed") } }
    val seconds=times.values.sum()
}
internal data class StatsResult(val buckets:List<Bucket>,val total:Bucket,val previous:Long?,val outcomes:List<Int>,
    val free:Int,val weekly:Boolean) {
    val ratings=total.activities.map { it.log.optInt("fit") }.filter { it in 1..5 }
}

private fun String.statDate()=runCatching { LocalDate.parse(this) }.getOrNull()

// A manual combination has one total. Only separate a swim when its measurements were entered independently.
private fun JSONObject.statBlocks():List<JSONObject> {
    if(bars().size<=1) return listOf(this)
    if(items("blockResults").isNotEmpty()) return results()
    val swim=optJSONObject("swimActual") ?: return statsParts()
    val rest=JSONObject().put("sport",bars().drop(1).distinct().joinToString(" → "))
    for(k in listOf("elapsed","meters")) if(has(k)) rest.put(k,max(0.0,optDouble(k)-swim.optDouble(k,0.0)))
    return listOf(swim,rest)
}

internal fun Data.statistics(today:LocalDate,period:StatsPeriod,sport:String?,scope:PlanScope):StatsResult {
    val logs=logs()
    val plan=plan().items("sessions")
    val checks=entries.filter { it.key.startsWith("check:") }.mapNotNull { (k,v)->
        k.removePrefix("check:").statDate()?.let { it to v }
    }
    val from=when(period) {
        StatsPeriod.WEEKS -> today.minusDays(27)
        StatsPeriod.QUARTER -> today.minusMonths(3).plusDays(1)
        StatsPeriod.YEAR -> today.minusYears(1).plusDays(1)
        StatsPeriod.ALL -> ((logs+plan).mapNotNull { it.str("date").statDate() }+checks.map { it.first }+today).min()
    }
    val weekly=period==StatsPeriod.WEEKS || period==StatsPeriod.QUARTER
    val previousStart=from.minusDays(ChronoUnit.DAYS.between(from,today)+1)
    val activities=logs.mapNotNull { log ->
        val day=log.str("date").statDate() ?: return@mapNotNull null
        if(day !in previousStart..today || log.optBoolean("pending")) return@mapNotNull null
        if(scope!=PlanScope.ALL && (log.optBoolean("ambiguous") || log.isTraining()!=(scope==PlanScope.PLANNED))) return@mapNotNull null
        val parts=log.statBlocks().filter { sport==null || it.str("sport")==sport }
        if(parts.isEmpty()) null else StatActivity(log,day,parts)
    }.sortedWith(compareBy<StatActivity> { it.day }.thenBy { it.log.optLong("started") })
    val actual=activities.filter { it.day>=from }
    val previous=activities.filter { it.day<from }.sumOf { it.seconds }.takeIf { weekly && it>0 }
    fun bucket(a:LocalDate,b:LocalDate)=Bucket(a,b,actual.filter { it.day in a..b },checks.filter { it.first in a..b }.map { it.second })
    val bins=mutableListOf<Bucket>()
    var a=from
    val months=max(1,ceil((ChronoUnit.MONTHS.between(from.withDayOfMonth(1),today.withDayOfMonth(1))+1)/18.0).toInt())
    while(a<=today) {
        val b=minOf(today,if(weekly) a.plusDays(6) else a.withDayOfMonth(1).plusMonths(months.toLong()).minusDays(1))
        bins.add(bucket(a,b))
        a=b.plusDays(1)
    }
    val linked=logs.filter { it.isTraining() }.associateBy { it.str("planId") }
    val counts=MutableList(4){0}
    if(scope!=PlanScope.FREE) {
        val targets=plan.associateBy { it.str("id") }
        for((id,log) in linked) {
            if(log.str("date").statDate()?.let { it in from..today }!=true) continue
            if(sport!=null && sport !in log.bars() && sport !in targets[id]?.bars().orEmpty()) continue
            counts[when(dayResult(log).mark) { DayMark.COMPLETE->0; DayMark.PARTIAL->1; else->3 }]++
        }
        for((id,target) in targets) {
            val date=target.str("date").statDate() ?: continue
            if(id in linked || date !in from..today || (sport!=null && sport !in target.bars())) continue
            if(unrecordedMark(target)!=null) counts[2]++ else if(date<today) counts[3]++
        }
    }
    return StatsResult(bins,bucket(from,today),previous,counts,actual.count { !it.log.isTraining() && !it.log.optBoolean("ambiguous") },weekly)
}

internal fun List<JSONObject>.meanScore(key:String)=mapNotNull { it.optInt(key,-1).takeIf { v->v in 0..10 } }
    .takeIf { it.isNotEmpty() }?.average()

internal data class ExerciseScore(val id:String,val name:String,val timed:Boolean,val value:Int,val day:LocalDate)
internal fun StatsResult.exerciseScores()=total.activities.flatMap { entry ->
    entry.log.steps().mapNotNull { x ->
        if(!x.has("actual") || x.str("sport").ifBlank { entry.log.str("sport") }!="Krafttraining") return@mapNotNull null
        val timed=!x.has("actualReps")
        if(timed && (x.optInt("actual")<=0 || x.has("reps") || x.str("name").contains("pause",true))) return@mapNotNull null
        val id=x.str("exercise").ifBlank { x.str("name") }
        if(id.isBlank()) return@mapNotNull null
        ExerciseScore("$id-$timed",x.str("name").ifBlank { id },timed,x.optInt(if(timed)"actual" else "actualReps"),entry.day)
    }
}.groupBy { it.id }

internal data class Effort(val seconds:Double,val meters:Double,val ascent:Double?)
internal fun JSONObject.flatEffort():Effort {
    var seconds=0.0
    var distance=0.0
    val series=getJSONArray("series")
    for(i in 0 until series.length()) {
        val row=series.getJSONArray(i)
        if(row.optInt(2) !in 140..150 || abs(row.optDouble(7)) !in 0.0..1.0 ||
            row.isNull(4) || row.optDouble(3,0.0)<=0) continue
        seconds+=row.getDouble(1)
        distance+=row.getDouble(3)
    }
    return Effort(seconds,distance,optDouble("ascentM").takeIf { it.isFinite() })
}

internal suspend fun computeEfforts(entries:List<StatActivity>,sport:String,db:Journal):Map<String,List<Effort>> {
    val result=mutableMapOf<String,List<Effort>>()
    for(entry in entries) {
        val log=entry.log
        if(log.optBoolean("manual")) continue
        val id=log.str("id")
        val spans=log.spans()
        val end=spans.maxOfOrNull { it.to } ?: continue
        val edges=log.travel(db.route(id),end)
        if(edges.isEmpty()) continue
        val pulses=db.pulses(id)
        result[id]=spans.filter { it.sport==sport }.mapNotNull { it.analysis(edges,pulses,emptyList())?.flatEffort() }
    }
    return result
}

internal fun Bucket.rate(sport:String,efforts:Map<String,List<Effort>>?=null):Double? {
    val values=if(efforts!=null) activities.flatMap { efforts[it.log.str("id")].orEmpty() }
        else activities.filter { it.seconds>0 && it.meters>0 }.map { Effort(it.seconds.toDouble(),it.meters,null) }
    val seconds=values.sumOf {it.seconds}
    val meters=values.sumOf {it.meters}
    if(meters<=0 || seconds<=0) return null
    return when(sport) {
        "Laufen"->seconds*1000/meters
        "Schwimmen"->seconds*100/meters
        else->meters*3.6/seconds
    }
}
