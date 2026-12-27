package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

internal val fitLabels=listOf("Viel zu leicht","Eher zu leicht","Genau richtig","Eher zu schwer","Viel zu schwer")
internal val profileFields=listOf("Ziele","Leistungsstand","Beschwerden","Verfügbarkeit","Ausrüstung","Vorlieben")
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
private const val sessionFields="id title date sport time period until block after direct gapMinutes occasion route remind drink food"
private const val stepFields="name sport seconds meters reps low high"
private fun JSONObject.publicSession()=fields(sessionFields)
    .put("steps",JSONArray(steps().map { it.fields(stepFields) }))

internal fun Data.messages()=filterKeys { it.startsWith("coachMsg:") }.values.sortedBy { it.optLong("stamp") }

internal fun Data.coachContext(today:LocalDate,draft:JSONObject?=null,forDrive:Boolean=false):JSONObject {
    val start=today.minusDays(28).toString()
    val end=today.plusDays(42).toString()
    val history=logs()
    val done=history.map { it.str("planId") }.toSet()
    val sessions=plan().items("sessions").filter { it.str("date") in start..end || (forDrive && it.str("date")>end) }.map {
        val id=it.str("id")
        (if(forDrive) it.driveSession() else resolveSession(it).publicSession()).put("status",when {
            id in done -> "erfasst"
            containsKey("skip:$id") -> "ausgefallen"
            it.str("date")<today.toString() -> "ungeklärt"
            else -> "geplant"
        })
    }
    val recent=history.filter { it.str("date")>=start }.take(if(forDrive) Int.MAX_VALUE else 60).map { log ->
        log.fields("date sport title planId elapsed meters fit effort knees nextKnee note pending")
            .put("heartRate",log.optJSONObject("heartRate")?.fields("avgBpm maxBpm measuredSeconds belowSeconds inTargetSeconds aboveSeconds"))
            .put("bloecke",if(forDrive) JSONArray(log.results().map { it.publicMetrics() }) else null)
            .put("status",status(log)).put("steps",JSONArray(log.steps().take(if(forDrive) 300 else 30).map {
                it.fields("name actual actualMeters actualReps low high"+if(forDrive) " exercise sport blockIndex" else "")
                    .put("heartRate",if(forDrive) it.publicMetrics().optJSONObject("heartRate") else null)
            }))
    }
    val older=history.filter { it.str("date")<start }.flatMap { it.statsParts() }.groupBy { it.str("sport") }.map { (sport,logs)->
        JSONObject().put("sport",sport).put("count",logs.size).put("seconds",logs.filter { it.has("elapsed") }.takeIf { it.isNotEmpty() }?.sumOf { it.getLong("elapsed") })
            .put("meters",logs.filter { it.has("meters") }.takeIf { it.isNotEmpty() }?.sumOf { it.optLong("meters") })
    }
    val checks=filterKeys { it.startsWith("check:") && it.substringAfter(":")>=start }.mapValues {
        it.value.fields("Müdigkeit Muskelkater Motivation Beschwerden")
    }
    val previous=messages().takeLast(8).map { it.fields("question message") }
    return JSONObject().put("today",today.toString()).put("offlineSwim",true).put("sessions",JSONArray(sessions))
        .put("goal",plan().optJSONObject("goal")?.fields("label date"))
        .put("profile",get("profile")?.fields(profileFields.joinToString(" ")))
        .put("activities",JSONArray(recent)).put("older",JSONArray(older)).put("checks",JSONObject(checks))
        .put("history",JSONArray(previous)).put("openCount",unconfirmed(today).size)
        .put("draft",draft?.let { JSONObject().put("upsert",JSONArray(it.items("upsert").map { s->s.publicSession() }))
            .put("remove",it.optJSONArray("remove")).put("goal",it.optJSONObject("goal")?.fields("label date")) })
}

// The model only supplies deltas. Preserve history, untouched sessions and version ownership locally.
internal fun Data.coachProposal(answer:JSONObject,today:LocalDate,structured:Boolean=false,catalogChange:Boolean=false):JSONObject? {
    val current=plan()
    val updates=answer.getJSONArray("upsert").rows()
    val deleted=answer.getJSONArray("remove")
    val goal=answer.optJSONObject("goal")
    if(updates.isEmpty() && deleted.length()==0 && goal==null && !catalogChange) return null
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
        val s=if(structured) raw.copyJson() else raw.fields(sessionFields).put("steps",JSONArray(raw.getJSONArray("steps").rows().map { it.fields(stepFields) }))
        if(s.hasSwim()) {
            require(s.swim() && s.steps().all { !it.has("sport") || it.swim() }) {
                "Bitte Schwimmen und andere Sportarten als separate Einheiten planen."
            }
            if(!structured) s.steps().forEach { it.remove("low"); it.remove("high") }
        }
        entries[id]=s
    }
    val result=JSONObject().put("schemaVersion",1).put("basePlanId",current.optString("proposalId","initial"))
        .put("proposalId","ai-"+UUID.randomUUID()).put("sessions",JSONArray(entries.values.toList()))
    if(goal!=null) result.put("config",JSONObject().put("goal",goal.fields("label date")))
    return readPlan(result.toString(),current)
}
