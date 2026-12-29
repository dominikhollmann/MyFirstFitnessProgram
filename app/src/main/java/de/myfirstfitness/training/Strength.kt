package de.myfirstfitness.training

import org.json.JSONObject

internal fun JSONObject.strengthStep():JSONObject? {
    if(optBoolean("preparing") || optBoolean("complete")) return null
    val x=currentStep() ?: return null
    if(x.optBoolean("transition") || x.str("sport").ifBlank { str("sport") }!="Krafttraining") return null
    return x.takeIf { it.has("seconds") || it.has("reps") }
}

internal fun JSONObject.isRest()=optBoolean("rest") || str("name")=="Pause" ||
    (has("seconds") && !has("exercise") && str("name").equals("Satzpause",ignoreCase=true))

internal fun JSONObject.countdownSignal():Boolean {
    if(optBoolean("paused")) return false
    val step=strengthStep() ?: return false
    return step.optLong("seconds")-phaseTime() in 1L..3L
}

internal fun JSONObject.setCount()=optInt("resumeReps",optInt("reps"))

// Ignore delayed taps from an earlier step or another training.
internal fun JSONObject.matchesStep(token:String?)=token==stepToken()
internal fun JSONObject.stepToken()=str("id")+":"+optInt("index")

internal fun JSONObject.changeCount(token:String?,delta:Int) {
    if(!matchesStep(token)) return
    val step=strengthStep()?.takeIf { it.has("reps") } ?: return
    step.put("resumeReps",(step.setCount()+delta).coerceAtLeast(0))
}
