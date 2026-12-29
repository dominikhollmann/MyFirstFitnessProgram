package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

internal val fitLabels=listOf("Viel zu leicht","Eher zu leicht","Genau richtig","Eher zu schwer","Viel zu schwer")
internal fun Data.unconfirmed(today:LocalDate):List<JSONObject> {
    val done=logs().map { it.str("planId") }.toSet()
    return plan().items("sessions").filter {
        it.str("date")<today.toString() && it.str("id") !in done && !containsKey("skip:"+it.str("id"))
    }.sortedByDescending { it.str("date") }
}

// A rest day does not end a streak. A record without measurements still confirms participation.
internal fun Data.returnKey(today:LocalDate):String? {
    val history=logs()
    val days=history.map { it.str("date") }.toSet()
    val done=history.map { it.str("planId") }.toSet()
    val last=days.maxOrNull().orEmpty()
    if(unconfirmed(today).isNotEmpty()) return null
    val planned=plan().items("sessions").filter { it.str("date")>last && it.str("date")<today.toString() }
        .groupBy { it.str("date") }.toSortedMap()
    val missed=planned.entries.toList().takeLastWhile { (_,sessions)->
        sessions.all { it.str("id") !in done && containsKey("skip:"+it.str("id")) }
    }
    if(missed.size<2) return null
    return "return:"+missed.first().key
}

private fun JSONObject.fields(names:String):JSONObject = JSONObject().also { out ->
    names.split(" ").forEach { k ->
        when(val v=opt(k)) {
            is String -> out.put(k,v.take(1200))
            is Boolean, is Number -> out.put(k,v)
        }
    }
}
internal fun detailStart(today:LocalDate)=today.minusDays(28).toString()

internal fun Data.trainingContext(today:LocalDate):JSONObject {
    val start=detailStart(today)
    val history=logs()
    val done=history.map { it.str("planId") }.toSet()
    val sessions=plan().items("sessions").filter { it.str("date")>=start }.map {
        val id=it.str("id")
        it.driveSession(plan().optInt("hfMax")).put("status",when {
            id in done -> "erfasst"
            containsKey("skip:$id") -> "ausgefallen"
            it.str("date")<today.toString() -> "ungeklärt"
            else -> "geplant"
        })
    }
    val recent=history.filter { it.str("date")>=start }.map { log ->
        log.fields("date sport title planId elapsed meters fit effort knees nextKnee note pending calories poolMeters lengths strokes "+
            "stepCount stepCountEstimated avgCadenceSpm avgStepLengthCm stepLengthEstimated runningOverlapOnly")
            .put("recordingSource",when {
                log.has("mergedGarminId") -> "Smartphone + Garmin"
                log.has("garminId") -> "Garmin"
                else -> null
            })
            .put("heartRate",log.optJSONObject("heartRate")?.fields("avgBpm maxBpm measuredSeconds belowSeconds inTargetSeconds aboveSeconds"))
            .put("bloecke",JSONArray(log.results().map { it.publicMetrics() }))
            .put("status",status(log)).put("steps",JSONArray(log.steps().map {
                it.fields("name actual actualMeters actualReps lowPct highPct minMps maxMps exercise sport blockIndex")
                    .put("heartRate",it.publicMetrics().optJSONObject("heartRate"))
            }))
    }
    val older=history.filter { it.str("date")<start && runCatching { LocalDate.parse(it.str("date")) }.isSuccess }
        .groupBy { LocalDate.parse(it.str("date")).with(java.time.DayOfWeek.MONDAY) }
        .toSortedMap(reverseOrder()).flatMap { (week,entries) ->
            entries.flatMap { it.statsParts() }.groupBy { it.str("sport") }.map { (sport,parts) ->
                JSONObject().put("weekStart",week.toString()).put("sport",sport).put("count",parts.size)
                    .put("seconds",parts.filter { it.has("elapsed") }.takeIf { it.isNotEmpty() }?.sumOf { it.optLong("elapsed") })
                    .put("meters",parts.filter { it.has("meters") }.takeIf { it.isNotEmpty() }?.sumOf { it.optLong("meters") })
            }
        }
    val kneeHistory=history.filter { it.has("knees") || it.has("nextKnee") }
        .map { it.fields("date sport knees nextKnee") }
    val dailySymptoms=filterKeys { it.startsWith("check:") && it.substringAfter(":")<start }
        .mapNotNull { (key,value) -> (value.opt("Beschwerden") as? Number)?.let { key.substringAfter(":") to it } }.toMap()
    val checks=filterKeys { it.startsWith("check:") && it.substringAfter(":")>=start }.mapValues {
        it.value.fields("Müdigkeit Muskelkater Motivation Beschwerden")
    }
    return JSONObject().put("today",today.toString()).put("offlineSwim",true).put("sessions",JSONArray(sessions))
        .put("goal",plan().optJSONObject("goal")?.fields("label date"))
        .put("activities",JSONArray(recent)).put("older",JSONArray(older)).put("checks",JSONObject(checks))
        .put("kneeHistory",JSONArray(kneeHistory)).put("olderDailySymptoms",JSONObject(dailySymptoms))
        .put("openCount",unconfirmed(today).size)
}

// The model only supplies deltas. Preserve history, untouched sessions and version ownership locally.
internal fun Data.applyPlanDelta(answer:JSONObject,today:LocalDate,catalogChange:Boolean=false):JSONObject? {
    val current=plan()
    val updates=answer.getJSONArray("upsert").rows()
    val deleted=answer.getJSONArray("remove")
    val goal=answer.optJSONObject("goal")
    if(updates.isEmpty() && deleted.length()==0 && goal==null && !catalogChange && !answer.has("packlisten") && !answer.has("hfMax")) return null
    val entries=current.items("sessions").associateBy { it.str("id") }.toMutableMap()
    val seen=mutableSetOf<String>()
    val locked=logs().map { it.str("planId") }.toSet()+get("active")?.str("planId")
    fun editable(id:String) {
        require(seen.add(id) && id !in locked && !containsKey("skip:$id"))
        entries[id]?.let { require(it.str("date")>=today.toString()) }
    }
    repeat(deleted.length()) {
        val id=deleted.getString(it)
        editable(id)
        require(entries.remove(id)!=null)
    }
    updates.forEach { raw ->
        val id=raw.getString("id")
        editable(id)
        require(raw.getString("date")>=today.toString() && raw.str("title").isNotBlank())
        val s=raw.copyJson()
        if(s.hasSwim()) {
            require(s.swim() && s.steps().all { !it.has("sport") || it.swim() }) {
                "Bitte Schwimmen und andere Sportarten als separate Einheiten planen."
            }
        }
        entries[id]=s
    }
    val result=JSONObject().put("schemaVersion",1).put("basePlanId",current.optString("proposalId","initial"))
        .put("proposalId","ai-"+UUID.randomUUID())
    val maximum=if(answer.has("hfMax")) answer.num("hfMax",hfRange) else current.optInt("hfMax")
    if(maximum in hfRange) result.put("hfMax",maximum)
    for((id,session) in entries) {
        if(id in locked || containsKey("skip:$id") || session.str("date")<today.toString()) continue
        if(id in seen || maximum!=current.optInt("hfMax")) {
            entries[id]=session.copyJson().apply { applyHeartTargets(maximum) }
        }
    }
    result.put("sessions",JSONArray(entries.values.toList()))
    result.put("packlisten",answer.optJSONArray("packlisten") ?: current.optJSONArray("packlisten"))
    if(goal!=null) result.put("config",JSONObject().put("goal",goal.fields("label date")))
    return readPlan(result.toString(),current)
}
