package de.myfirstfitness.training

import org.json.JSONObject
import java.time.Duration
import java.time.LocalTime
import kotlin.math.roundToLong

internal fun duration(total:Long,hours:Boolean=true) = buildList {
    if(hours && total>=3600) add((total/3600).toString()+" h")
    val minutes=if(hours) total/60%60 else total/60
    if(minutes>0) add("$minutes min")
    if(total%60>0) add((total%60).toString()+" s")
}.joinToString(" ")

internal fun JSONObject.displayTarget():String {
    val steps=steps()
    return when {
        steps.isNotEmpty() && steps.all { it.has("seconds") } -> duration(seconds(),false)
        steps.size==1 && steps.first().has("reps") -> steps.first().str("reps")+" ×"
        steps.size==1 -> stepLabel(steps.first())
        else -> targetLabel()
    }
}

// Display only. Never feed an estimate back into the plan, matching, or recorded totals.
internal fun JSONObject.agendaDuration():String {
    val steps=(items("swimBlock")+steps()).filterNot { it.optBoolean("transition") }
    if(steps.isEmpty()) {
        val start=str("time").takeIf { it.isNotBlank() } ?: return ""
        val end=str("until").takeIf { it.isNotBlank() } ?: return ""
        return duration(Duration.between(LocalTime.parse(start),LocalTime.parse(end)).seconds)
    }
    if(steps.all { it.has("seconds") }) return duration(steps.sumOf { it.optLong("seconds") })
    var total=0.0
    for(step in steps) {
        total+=when {
            step.has("seconds") -> step.getDouble("seconds")
            step.has("manual") -> return displayTarget()
            step.has("reps") -> step.getDouble("reps")*3
            else -> {
                val speed=step.optDouble("speedMps").takeIf { it.isFinite() && it>0 }
                    ?: when(step.str("sport").ifBlank { str("sport") }) {
                        "Laufen" -> 1000.0/420
                        "Radfahren" -> 20.0/3.6
                        "Schwimmen" -> 100.0/150
                        "Wandern" -> 4.5/3.6
                        else -> return displayTarget()
                    }
                step.getDouble("meters")/speed
            }
        }
    }
    val rounded=if(total<180) total.roundToLong().coerceAtLeast(1) else (total/60).roundToLong()*60
    return "ca. "+duration(rounded)
}
