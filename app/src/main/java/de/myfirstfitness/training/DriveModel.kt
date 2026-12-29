package de.myfirstfitness.training

import org.json.*

internal fun JSONObject.definition()=JSONObject().also { out ->
    out.put("id",str("exercise")).put("zieltyp",kinds.entries.single { it.value==kind() }.key)
    for((key,field) in metadata) if(has(field)) {
        if(field in listOf("tips","equipment","alternatives")) out.put(key,JSONArray(words(field)))
        else out.put(key,str(field))
    }
}

private fun JSONObject.prescription(maximum:Int):JSONObject {
    if(optBoolean("rest") && has("seconds")) return JSONObject().put("pause",optInt("seconds"))
    val out=JSONObject()
    if(has("exercise")) out.put("uebung",str("exercise")) else out.put("aufgabe",str("name"))
    if(has("link")) out.put("link",str("link"))
    if(has("cue")) out.put("ansage",str("cue"))
    val k=kind() ?: return out
    out.put("umfang",JSONObject().put("typ",unitKeys.entries.first { it.value==k }.key)
        .put("wert",if(k=="manual") true else getInt(k)))
    if(has("lowPct")) out.put("intensitaet",JSONObject().put("typ","hfmax")
        .put("von",getInt("lowPct")).put("bis",getInt("highPct")))
    else if(has("low") && maximum in hfRange && getInt("high")<=maximum) {
        fun pct(key:String)=(getInt(key)*100+maximum/2)/maximum
        out.put("intensitaet",JSONObject().put("typ","hfmax").put("von",pct("low").coerceAtLeast(1))
            .put("bis",pct("high").coerceAtLeast(1)))
    }
    optJSONObject("intensity")?.let { out.put("intensitaet",it.safeFields("typ von bis wert")) }
    return out
}

internal fun JSONObject.driveSession(maximum:Int=0):JSONObject {
    val out=safeFields("id route link")
    copyPackingTo(out)
    for((from,to) in mapOf("title" to "titel","date" to "datum","time" to "zeit","period" to "tageszeit",
        "until" to "bis","block" to "block","after" to "nach","direct" to "direkt","gapMinutes" to "pauseMinuten",
        "occasion" to "anlass","remind" to "erinnerung","drink" to "trinken","food" to "essen"))
        if(has(from)) out.put(to,safeFields(from).opt(from))
    val blocks=JSONArray()
    fun block(name:String):JSONArray {
        val sections=JSONArray()
        blocks.put(JSONObject().put("sport",name).put("abschnitte",sections))
        return sections
    }
    if(has("swimBlock")) {
        val swim=block("Schwimmen")
        items("swimBlock").forEach { swim.put(it.prescription(maximum)) }
    }
    var key=""
    var sections=JSONArray()
    for(step in steps()) {
        if(step.optBoolean("transition")) continue
        val sport=step.str("sport").ifBlank { str("sport") }
        val next=step.str("blockIndex")+sport
        if(next!=key) sections=block(sport)
        sections.put(step.prescription(maximum))
        key=next
    }
    if(blocks.length()==0) block(str("sport"))
    return out.put("bloecke",blocks)
}

internal fun JSONObject.publicMetrics()=safeFields("sport blockIndex elapsed meters").put("heartRate",
    optJSONObject("heartRate")?.safeFields("avgBpm maxBpm measuredSeconds belowSeconds inTargetSeconds aboveSeconds"))
