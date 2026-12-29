package de.myfirstfitness.training

import org.json.JSONObject

private fun secondsSpoken(time:Long):String {
    val minutes=time/60
    val seconds=time%60
    return listOfNotNull(
        when(minutes) { 0L->null;1L->"eine Minute";else->"$minutes Minuten" },
        when(seconds) { 0L->null;1L->"eine Sekunde";else->"$seconds Sekunden" }
    ).joinToString(" und ")
}

private fun String.sentence()=trim().let { if(it.isEmpty() || it.last() in ".!?") it else "$it." }

// A preview describes the task only. Cues, instructions and targets belong to the active step.
private fun JSONObject.shortTask(time:Long=0,meters:Double=0.0):String {
    val name=str("name").trim()
    return when {
        has("seconds") -> secondsSpoken((getLong("seconds")-time).coerceAtLeast(0))+" "+name
        has("meters") -> {
            val left=(getLong("meters")-meters).toLong().coerceAtLeast(0)
            val distance=if(left>=1000 && left%1000==0L) "${left/1000} Kilometer" else "$left Meter"
            "$distance $name"
        }
        has("reps") -> {
            val count=optInt("resumeReps",getInt("reps"))
            if(count==1) "$name, eine Wiederholung" else "$name, $count Wiederholungen"
        }
        else -> name
    }.trim().sentence()
}

private fun JSONObject.nextTask()=steps().getOrNull(optInt("index")+1)?.shortTask()

internal fun JSONObject.sectionSpeech(heart:HeartRate=HeartRate()):String {
    val step=currentStep() ?: return title()
    val current=when {
        step.optBoolean("transition") -> step.str("name").sentence()+" Bestätige am Handy, sobald du bereit bist."
        step.str("cue").isNotBlank() && !step.has("resumeReps") -> step.str("cue").sentence()
        else -> step.shortTask(phaseTime(),optDouble("meters",0.0)-optDouble("startMeters",0.0))
    }
    val target=if(step.has("low") && heart.percent)
        "Zielpuls "+heart.target(step).replace("–"," bis ").replace("%","Prozent der maximalen Herzfrequenz")+"."
        else step.spokenIntensity().sentence()
    return listOfNotNull(current,target.takeIf { it.isNotBlank() },nextTask()?.let { "Danach $it" }).joinToString(" ")
}

internal fun JSONObject.countdownSpeech(previousElapsed:Long):String? {
    val duration=currentStep()?.optLong("seconds") ?: return null
    val left=duration-phaseTime()
    if(duration<=10 || left !in 5L..10L || duration-(previousElapsed-optLong("segmentStart"))<=10) return null
    val amount=if(left==10L) "zehn Sekunden" else secondsSpoken(left)
    val next=nextTask() ?: return "Noch $amount. Dann bist du fertig."
    return "Noch $amount, dann $next"
}

// Do not tell a runner to turn around on a commute. Keep the existing speed-aware
// return calculation separate from ordinary duration/distance milestones.
internal fun JSONObject.midpointSpeech(announce:((String)->Boolean)?=null):String? {
    val all=steps()
    val current=optInt("index")
    val step=all.getOrNull(current) ?: return null
    val sport=step.str("sport").ifBlank { str("sport") }
    if(step.optBoolean("transition") || sport !in listOf("Laufen","Radfahren")) return null
    val block=step.optInt("blockIndex")
    fun sameBlock(x:JSONObject)=!x.optBoolean("transition") && x.optInt("blockIndex")==block &&
        x.str("sport").ifBlank { str("sport") }==sport
    var first=current
    while(first>0 && sameBlock(all[first-1])) first--
    // Keep the flag across pauses, process restarts and corrections to earlier steps.
    val flag=if(first==0) "turned" else "turned:$first"
    if(optBoolean(flag)) return null
    var end=current+1
    while(end<all.size && sameBlock(all[end])) end++
    val tasks=all.subList(first,end)
    if(tasks.any { !it.has("meters") && !it.has("seconds") }) return null
    val index=current-first
    val segment=optDouble("meters",0.0)-optDouble("startMeters",0.0)
    val completed=tasks.subList(0,index)
    val distance=if(first==0) optDouble("meters",0.0) else segment+completed.sumOf { it.optDouble("actualMeters",0.0) }
    val active=if(first==0) optLong("elapsed") else phaseTime()+completed.sumOf { it.optLong("actual") }
    val back=optJSONObject("source")?.str("route")=="Hin und zurück"
    val timed=tasks.all { it.has("seconds") }
    val byDistance=tasks.all { it.has("meters") }
    val reached=when {
        back && distance>=20 && active>=10 -> turnDue(distance,active,tasks,index,phaseTime(),segment)
        timed -> active*2>=tasks.sumOf { it.optLong("seconds") }
        byDistance -> distance*2>=tasks.sumOf { it.optDouble("meters") }
        else -> turnDue(distance,active,tasks,index,phaseTime(),segment)
    }
    if(!reached) return null
    val message=when {
        back -> "Wendepunkt erreicht. Jetzt umdrehen."
        tasks.size!=all.size -> if(sport=="Laufen") "Halbzeit beim Laufen." else "Halbzeit beim Radfahren."
        timed -> "Halbzeit. Die Hälfte der Trainingszeit ist geschafft."
        byDistance -> "Die Hälfte der Strecke ist geschafft."
        else -> "Ungefähr die Hälfte geschafft."
    }
    if(announce!=null) {
        if(!announce(message)) return null
        put(flag,true)
    }
    return message
}
