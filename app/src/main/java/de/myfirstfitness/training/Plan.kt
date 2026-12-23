package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

val sports = listOf("Radfahren", "Laufen", "Schwimmen", "Krafttraining", "Wechsel", "Bouldern", "Wandern", "Sonstiges")
val exercises = listOf("Plank", "Sit-ups", "Liegestütze", "Klimmzüge", "Stuhlkniebeuge", "Rudern mit Band")
val routes = listOf("Frei", "Hin und zurück", "Arbeitsweg", "Festes Ziel")
fun JSONArray.rows() = List(length()) { getJSONObject(it) }
fun JSONObject.items(key: String) = optJSONArray(key)?.rows().orEmpty()
fun JSONObject.str(key: String) = optString(key, "")
fun JSONObject.copyJson() = JSONObject(toString())
fun JSONObject.steps() = items("steps")
fun JSONObject.seconds() = steps().sumOf { it.optLong("seconds") }
fun JSONObject.title() = str("title").ifBlank { str("sport") }
fun JSONObject.goalLabel(day: LocalDate): String? = optJSONObject("goal")?.let {
    Goal(it.getString("label"), LocalDate.parse(it.getString("date"))).display(day)
}

private fun JSONObject.id(key: String): String = getString(key).also {
    require(it.matches(Regex("[A-Za-z0-9_-]{1,80}"))) { "Ungültige ID für $key" }
}

private fun JSONObject.limit(key: String, min: Int, max: Int) {
    if (has(key)) require(get(key) is Number && getDouble(key) == getInt(key).toDouble() && getInt(key) in min..max) {
        "$key muss zwischen $min und $max liegen"
    }
}

fun readPlan(raw: String, current: JSONObject): JSONObject {
    require(raw.length in 2..1_000_000) { "Ungültige Dateigröße" }
    val p = JSONObject(raw)
    require(p.getInt("schemaVersion") == 1) { "Unbekanntes Format" }
    val base = current.optString("proposalId", "initial")
    require(p.id("basePlanId") == base) { "Veralteter Plan – bitte neu erstellen" }
    require(p.id("proposalId") != base) { "Bereits übernommen" }
    val config = if (p.has("config")) p.getJSONObject("config") else JSONObject()
    val goal = if (config.has("goal")) config.opt("goal") else current.opt("goal")
    p.remove("goal")
    if (goal != null && goal != JSONObject.NULL) {
        require(goal is JSONObject && goal.str("label").isNotBlank() && goal.str("label").length <= 50)
        LocalDate.parse(goal.getString("date"))
        p.put("goal", goal)
    }
    val ids = mutableSetOf<String>()
    val sessions = p.getJSONArray("sessions").rows()
    require(sessions.size <= 730)
    for (s in sessions) {
        require(ids.add(s.id("id"))) { "Doppelte Einheit" }
        LocalDate.parse(s.getString("date"))
        val time = LocalTime.parse(s.getString("time"))
        require(s.str("time").length == 5)
        if (s.has("until")) require(s.str("until").length == 5 && LocalTime.parse(s.getString("until")) > time)
        require(s.str("sport") in sports && s.title().length <= 100)
        require(s.optString("route", "Frei") in routes)
        s.limit("remind", 0, 1440)
        s.limit("drink", 1, 600)
        s.limit("food", 1, 600)
        require(s.steps().size in 1..300) { "Abschnitte fehlen" }
        for (x in s.steps()) {
            require(x.str("name").isNotBlank() && x.str("name").length <= 100)
            require(x.optString("sport", s.str("sport")) in sports)
            require(listOf("seconds", "reps", "meters").count { x.has(it) } == 1) { "Genau ein Abschnittsziel angeben" }
            x.limit("seconds", 1, 86400)
            x.limit("meters", 1, 500000)
            x.limit("reps", 1, 1000)
            x.limit("low", 1, 250)
            x.limit("high", 1, 250)
            require(x.has("low") == x.has("high") && x.optInt("low") <= x.optInt("high"))
        }
    }
    return p
}

fun JSONObject.isTraining() = str("planId").isNotEmpty()
fun JSONObject.onDay(day: LocalDate) = items("sessions").filter { it.str("date") == day.toString() }.sortedBy { it.str("time") }

fun stepLabel(x: JSONObject): String = when {
    x.has("reps") -> x.str("reps") + " Wiederholungen"
    x.has("meters") -> x.str("meters") + " Meter"
    x.has("seconds") -> clock(x.getLong("seconds")) + " min"
    else -> "Offen"
}

fun diff(old: JSONObject, new: JSONObject): List<String> {
    val a = old.items("sessions").associateBy { it.str("id") }
    val b = new.items("sessions").associateBy { it.str("id") }
    fun info(s: JSONObject?) = s?.let { it.str("date") + " " + it.str("time") + " " + it.title() } ?: "–"
    return buildList {
        if (old.opt("goal")?.toString() != new.opt("goal")?.toString()) add("Ziel: " + (new.optJSONObject("goal")?.let { it.str("label")+" · "+it.str("date") } ?: "entfernt"))
        for (id in a.keys + b.keys) if (a[id].toString() != b[id].toString()) {
            add(info(a[id]) + " → " + info(b[id]))
        }
    }
}

fun turnDue(doneMeters: Double, active: Long, steps: List<JSONObject>, index: Int, elapsed: Long, segment: Double): Boolean {
    if (active < 10 || doneMeters < 20 || steps.isEmpty()) return false
    val speed = doneMeters / active
    val remaining = steps.drop(index).mapIndexed { n, x ->
        when {
            x.has("meters") -> (x.optDouble("meters") - if (n == 0) segment else 0.0).coerceAtLeast(0.0)
            else -> (x.optLong("seconds") - if (n == 0) elapsed else 0L).coerceAtLeast(0) *
                (x.optDouble("speedMps", speed).takeIf { it.isFinite() && it >= 0 } ?: speed)
        }
    }.sum()
    return doneMeters >= remaining
}
