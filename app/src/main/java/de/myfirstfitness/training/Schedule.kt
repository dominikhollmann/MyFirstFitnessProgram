package de.myfirstfitness.training

import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

val periods = mapOf("Morgens" to 7, "Vormittags" to 10, "Mittags" to 12, "Nachmittags" to 15, "Abends" to 18)
private val shortDate = DateTimeFormatter.ofPattern("EEE, dd.MM.yyyy", Locale.GERMAN)
fun JSONObject.dayLabel() = LocalDate.parse(str("date")).format(shortDate)
fun JSONObject.slot(): String {
    val window = listOf(str("time"),str("until")).filter(String::isNotBlank).joinToString("–")
    return listOf(window,str("period"),str("occasion"),str("block")).filter(String::isNotBlank)
        .joinToString(" · ").ifBlank { "Flexibel" }
}

fun validateSchedule(sessions: List<JSONObject>) {
    val byId = sessions.associateBy { it.str("id") }
    for (s in sessions) {
        if (s.has("period")) require(s.str("period") in periods && !s.has("time")) {
            "Bitte entweder eine Tageszeit oder eine Uhrzeit angeben."
        }
        for (field in listOf("occasion","block")) if(s.has(field)) {
            require(s.opt(field) is String && s.str(field).isNotBlank() && s.str(field).length <= 100)
        }
        if (s.has("direct")) require(s.opt("direct") is Boolean)
        require(!s.optBoolean("direct") || s.optInt("gapMinutes")==0) { "Direkter Anschluss und Mindestpause widersprechen sich." }
        if (s.has("gapMinutes") || s.optBoolean("direct")) require(s.has("after")) { "Die vorherige Einheit fehlt." }
        val seen = mutableSetOf(s.str("id"))
        var current = s
        while(current.has("after")) {
            val parent = byId[current.str("after")] ?: error("Die vorherige Einheit fehlt.")
            require(seen.add(parent.str("id"))) { "Die Reihenfolge enthält einen Kreis." }
            require(parent.str("date") <= current.str("date")) { "Die vorherige Einheit liegt an einem späteren Tag." }
            current = parent
        }
    }
}

fun JSONObject.onDay(day: LocalDate): List<JSONObject> =
    items("sessions").filter { it.str("date")==day.toString() }.inPlanOrder()

internal fun List<JSONObject>.inPlanOrder():List<JSONObject> {
    val remaining = sortedBy {
        it.str("time").ifBlank { LocalTime.of(periods[it.str("period")] ?: 23, 0).toString() }
    }.associateBy { it.str("id") }.toMutableMap()
    return buildList<JSONObject> {
        while(remaining.isNotEmpty()) {
            val last = lastOrNull()?.str("id")
            val next = remaining.values.firstOrNull { it.optBoolean("direct") && it.str("after")==last }
                ?: remaining.values.firstOrNull { it.str("after") !in remaining }
                ?: remaining.values.first()
            add(next)
            remaining.remove(next.str("id"))
        }
    }
}

data class Timing(val label:String = "", val waitRecommended:Boolean = false)
fun Data.timing(s:JSONObject, now:Instant = Instant.now()):Timing {
    val previous = s.str("after").ifBlank { return Timing() }
    val title = plan().items("sessions").find { it.str("id")==previous }?.title() ?: "vorheriger Einheit"
    val gap = s.optLong("gapMinutes")
    val hint = when {
        gap>0 -> "Nach $title · mindestens $gap Min. Pause"
        s.optBoolean("direct") -> "Direkt nach $title"
        else -> "Nach $title"
    }
    val log = forSession(previous) ?: return Timing(hint,true)
    if (gap==0L) return Timing(hint)
    if (!log.has("ended")) return Timing("$hint · Endzeit unbekannt")
    val earliest = Instant.ofEpochMilli(log.getLong("ended")).plusSeconds(gap*60)
    val local = earliest.atZone(ZoneId.systemDefault())
    val pattern = if (local.toLocalDate().toString()==s.str("date")) "HH:mm" else "dd.MM. HH:mm"
    val label = (if(local.second>0 || local.nano>0) local.plusMinutes(1) else local).format(DateTimeFormatter.ofPattern(pattern))
    return Timing("Nach $title · frühestens ab $label Uhr",now < earliest)
}

private fun List<JSONObject>.distanceTarget():Long {
    val moving=filterNot { it.has("seconds") && it.str("name").trim().equals("Pause",ignoreCase=true) }
    return if(moving.all { it.has("meters") }) moving.sumOf { it.getLong("meters") } else 0
}

fun JSONObject.targetLabel():String {
    val steps = steps()
    return when {
        swim() && steps.isEmpty() -> "Vereinstraining"
        swim() && steps.any { it.has("meters") } -> distanceLabel(steps.sumOf { it.optLong("meters") })
        steps.all { it.has("seconds") } -> clock(seconds())+" min"
        steps.distanceTarget()>0 -> distanceLabel(steps.distanceTarget())
        else -> steps.size.toString()+" Abschnitte"
    }
}

fun Data.candidates(log:JSONObject) = plan().onDay(LocalDate.parse(log.str("date"))).filter {
    it.str("sport")==log.str("sport") && !containsKey("skip:"+it.str("id")) &&
        forSession(it.str("id")).let { existing -> existing==null || existing.str("id")==log.str("id") }
}

fun Data.assign(log:JSONObject) {
    if(log.isTraining() || log.optBoolean("manual")) return
    val choices=candidates(log)
    val match=choices.singleOrNull()?.takeIf { it.fits(log) }
    if(match!=null) log.put("planId",match.str("id")).put("assignedPlan",match)
    log.put("ambiguous",choices.isNotEmpty() && match==null)
}

fun JSONObject.fits(log:JSONObject):Boolean {
    val steps=steps()
    if(steps.isEmpty()) return false
    return when {
        steps.all { it.has("seconds") } -> log.optLong("elapsed")*100 in seconds()*70..seconds()*135
        steps.distanceTarget()>0 -> {
            val distance=steps.distanceTarget()
            log.optDouble("meters",0.0)*100 in distance*85.0..distance*115.0
        }
        else -> false
    }
}

private fun shortTime(actual:Long,target:Long) =
    actual*100 < target*95 && target-actual>30

fun JSONObject.partial(log: JSONObject): Boolean {
    val steps=steps()
    if(swim() && log.manualSwim()) return false
    val recorded=log.steps()
    if (recorded.isNotEmpty() && log.optJSONObject("source")?.str("id")==str("id") && !log.optBoolean("manual")) {
        for ((i,step) in recorded.withIndex()) {
            if (!step.has("actual")) return true
            if (step.has("reps") && step.optInt("actualReps")<step.optInt("reps")) return true
            if (step.has("meters") && step.optDouble("actualMeters",0.0)<step.optLong("meters")*0.95) return true
            if (step.has("seconds") && (shortTime(step.optLong("actual"),step.getLong("seconds")) ||
                    (step.optLong("actual")==0L && (i<recorded.lastIndex || recorded.size==1 || log.optBoolean("complete"))))) return true
        }
    }
    return when {
        steps.all { it.has("seconds") } -> log.optLong("elapsed")==0L || shortTime(log.optLong("elapsed"),seconds())
        steps.distanceTarget()>0 -> log.optDouble("meters",0.0)<steps.distanceTarget()*0.95
        else -> false
    }
}

fun Data.status(log:JSONObject):String {
    if(log.optBoolean("pending")) return "Messwerte ausstehend"
    if(log.optBoolean("ambiguous")) return "Zuordnung offen"
    if(!log.isTraining()) return "Ohne Plan"
    val target=plan().items("sessions").find { it.str("id")==log.str("planId") }
        ?: log.optJSONObject("assignedPlan") ?: log.optJSONObject("source")
    return if(target!=null && target.steps().isNotEmpty() && target.partial(log)) "Teilweise absolviert" else "Erledigt"
}

fun distanceLabel(meters:Long):String =
    if(meters<1000) "$meters m" else java.math.BigDecimal.valueOf(meters,3)
        .stripTrailingZeros().toPlainString().replace('.',',')+" km"

internal enum class DayMark { COMPLETE, PARTIAL, SKIPPED }

internal fun Data.unrecordedMark(session:JSONObject):DayMark? =
    if(containsKey("skip:"+session.str("id"))) DayMark.SKIPPED else null

internal data class DayResult(val label:String,val mark:DayMark?)

internal fun Data.dayResult(log:JSONObject):DayResult {
    val state=status(log)
    return when(state) {
        "Erledigt","Ohne Plan" -> DayResult(log.recordedTime(),DayMark.COMPLETE)
        "Teilweise absolviert" -> DayResult(log.recordedTime()+" · "+state,DayMark.PARTIAL)
        "Messwerte ausstehend" -> DayResult(state,null)
        else -> DayResult(log.recordedTime()+" · "+state,null)
    }
}

internal data class HistoryRow(val entry:JSONObject,val result:DayResult)

// Skipped sessions belong to the history list only, never to the activity totals.
internal fun Data.historyRows(logs:List<JSONObject>,includeSkipped:Boolean):List<HistoryRow> {
    val rows=logs.map { log ->
        val result=dayResult(log)
        val label=if(result.mark==DayMark.COMPLETE) result.label+" · "+status(log) else result.label
        HistoryRow(log,result.copy(label=label))
    }.toMutableList()
    if(includeSkipped) {
        val linked=logs.mapTo(mutableSetOf()) { it.str("planId") }
        plan().items("sessions").filter { it.str("id") !in linked && unrecordedMark(it)!=null }.forEach {
            rows.add(HistoryRow(it,DayResult("Ausgefallen",DayMark.SKIPPED)))
        }
    }
    return rows.sortedByDescending { it.entry.str("date") }
}
