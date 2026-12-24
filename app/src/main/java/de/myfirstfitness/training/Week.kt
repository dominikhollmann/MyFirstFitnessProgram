package de.myfirstfitness.training

import org.json.JSONObject
import java.time.LocalDate

internal fun JSONObject.weekOf(date:LocalDate):List<JSONObject> {
    val monday=date.minusDays(date.dayOfWeek.value-1L)
    return (0L..6L).flatMap { onDay(monday.plusDays(it)) }
}

private fun JSONObject.timed() = steps().isNotEmpty() && steps().all { it.has("seconds") }

private fun duration(total:Long, hours:Boolean) = buildList {
    if(hours && total>=3600) add("${total/3600} h")
    val minutes=if(hours) total/60%60 else total/60
    if(minutes>0) add("$minutes min")
    if(total%60>0) add("${total%60} s")
}.joinToString(" ")

internal fun weekSummary(week:List<JSONObject>):String {
    if(week.isEmpty()) return "Keine Einheiten geplant"
    val count=if(week.size==1) "1 Einheit" else "${week.size} Einheiten"
    if(!week.all { it.timed() }) return count
    return count+"   ·   "+duration(week.sumOf { it.seconds() },true)
}

internal fun JSONObject.displayTarget() = if(timed()) duration(seconds(),false)
    else if(steps().size==1 && steps().first().has("reps")) steps().first().str("reps")+" ×"
    else if(steps().size==1) stepLabel(steps().first()) else targetLabel()

internal fun JSONObject.weekSubtitle():String {
    val weekday=listOf("Mo","Di","Mi","Do","Fr","Sa","So")[LocalDate.parse(str("date")).dayOfWeek.value-1]
    val detail=if(title()!=str("sport")) title() else steps().firstOrNull()?.str("name")
    return listOfNotNull(weekday,slot().takeUnless { it=="Flexibel" },detail)
        .filter(String::isNotBlank).distinct().joinToString("  ·  ")
}
