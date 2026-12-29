package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal fun List<Entry>.freshTraining():List<Entry> {
    check(none { it.key=="active" })
    // An old proposal, including one based on "initial", must never match again.
    val plan=JSONObject().put("schemaVersion",1).put("proposalId","reset-"+UUID.randomUUID())
        .put("basePlanId","initial").put("sessions",JSONArray())
    firstOrNull { it.key=="plan" }?.let { plan.put("hfMax",JSONObject(it.data).opt("hfMax")) }
    val settings=setOf("appearance","pulseSettings","reminders")
    return filter { it.key in settings } + Entry("plan",plan.toString())
}
