package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

val sports = listOf("Radfahren", "Laufen", "Schwimmen", "Krafttraining", "Wechsel", "Bouldern", "Wandern", "Sonstiges")
internal val liveSports = sports - setOf("Wechsel","Schwimmen")
internal fun JSONObject.swim() = str("sport")=="Schwimmen"
internal fun JSONObject.hasSwim() = swim() || steps().any { it.swim() }
internal fun JSONObject.manualSwim() = optBoolean("manual") && swim()
internal fun JSONObject.recordedTime() = if(has("elapsed")) clock(getLong("elapsed")) else "Ohne Zeitangabe"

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
    require(p.id("proposalId") != base) { "Dieser Trainingsplan ist bereits aktiv." }
    require(p.id("basePlanId") == base) { "Dein Plan hat sich geändert. Bitte den Vorschlag aktualisieren." }
    val config = if (p.has("config")) p.getJSONObject("config") else JSONObject()
    val goal = if (config.has("goal")) config.opt("goal") else current.opt("goal")
    p.remove("goal")
    if (goal != null && goal != JSONObject.NULL) {
        require(goal is JSONObject && goal.str("label").isNotBlank() && goal.str("label").length <= 50)
        LocalDate.parse(goal.getString("date"))
        p.put("goal", goal)
    }
    if(p.has("packlisten")) p.packingTemplates()
    val ids = mutableSetOf<String>()
    val sessions = p.getJSONArray("sessions").rows()
    require(sessions.size <= 730)
    for (s in sessions) {
        s.copyPackingTo(s)
        require(ids.add(s.id("id"))) { "Doppelte Einheit" }
        LocalDate.parse(s.getString("date"))
        val time = if (s.has("time")) LocalTime.parse(s.getString("time")).also { require(s.str("time").length==5) } else null
        if (s.has("until")) require(time!=null && s.str("until").length == 5 && LocalTime.parse(s.getString("until")) > time)
        if (s.has("remind")) require(time!=null) { "Erinnerungen mit Vorlauf benötigen eine feste Uhrzeit." }
        s.limit("gapMinutes",0,1440)
        require(s.str("sport") in sports && s.title().length <= 100)
        require(s.optString("route", "Frei") in routes)
        s.limit("remind", 0, 1440)
        s.limit("drink", 1, 600)
        s.limit("food", 1, 600)
        require(s.getJSONArray("steps").length() in (if(s.swim()) 0 else 1)..300) { "Abschnitte fehlen" }
        for (x in s.steps()+s.items("swimBlock")) {
            require(x.str("exercise").isNotBlank() || (x.str("name").isNotBlank() && x.str("name").length <= 100))
            require(x.optString("sport", s.str("sport")) in sports)
            require(listOf("seconds", "reps", "meters", "manual").count { x.has(it) } == 1) { "Genau ein Abschnittsziel angeben" }
            if(x.has("manual")) require(x.get("manual")==true)
            x.limit("seconds", 1, 86400)
            x.limit("meters", 1, 500000)
            x.limit("reps", 1, 1000)
            x.limit("low", 1, 250)
            x.limit("high", 1, 250)
            require(x.has("low") == x.has("high") && x.optInt("low") <= x.optInt("high"))
        }
    }
    validateSchedule(sessions)
    return p
}

fun JSONObject.isTraining() = str("planId").isNotEmpty()

fun stepLabel(x: JSONObject): String = when {
    x.has("reps") -> x.str("reps") + " Wiederholungen"
    x.has("meters") -> distanceLabel(x.getLong("meters"))
    x.has("seconds") -> clock(x.getLong("seconds")) + " min"
    x.optBoolean("manual") -> "Manuell bestätigen"
    else -> "Offen"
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
