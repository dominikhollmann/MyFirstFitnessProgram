package de.myfirstfitness.training

import org.json.*
import java.time.LocalDate
import java.util.UUID
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken

internal fun JSONObject.revision()=str("proposalId").ifBlank { "initial" }

internal fun Data.library():List<JSONObject> {
    val defaults=exercises.mapIndexed { i,name ->
        JSONObject().put("exercise","standard-$i").put("name",name).put("area","Krafttraining")
            .put("link",standardLinks["standard-$i"])
            .put("description",standardGuide(name)).put("targetKind",if(i==0)"seconds" else "reps")
            .put("equipment",JSONArray(when(name) {
                "Klimmzüge" -> listOf("Klimmzugstange")
                "Rudern mit Band" -> listOf("Theraband")
                "Stuhlkniebeuge" -> listOf("Stuhl")
                else -> emptyList<String>()
            }))
    }
    val custom=filterKeys { it.startsWith("exercise:") }.values
    val names=custom.map { it.str("name").trim().lowercase() }.toSet()
    val additions=additionalExercises().filterNot { it.str("name").lowercase() in names }
    return (defaults+additions+custom).associateBy { it.str("exercise") }.values
        .filterNot { it.optBoolean("archived") }.sortedBy { it.str("name").lowercase() }
}
internal fun JSONObject.words(key:String)=optJSONArray(key)?.let { a -> List(a.length()){a.getString(it)} }.orEmpty()
internal fun JSONObject.kind()=listOf("seconds","meters","reps","manual").firstOrNull { has(it) } ?: str("targetKind").takeIf { it in kinds.values }
internal fun Data.performances(e:JSONObject)=logs().mapNotNull { log ->
    val sets=log.steps().filter { x ->
        x.has("actual") && (x.str("exercise")==e.str("exercise") ||
            (!x.has("exercise") && e.str("exercise").startsWith("standard-") && x.str("name")==e.str("name")))
    }
    if(sets.isEmpty()) null else log.str("date")+" · "+sets.joinToString(" / ") { x ->
        when {
            x.has("actualReps") -> x.str("actualReps")+" ×"
            x.has("meters") -> x.optDouble("actualMeters",0.0).toInt().toString()+" m"
            else -> clock(x.optLong("actual"))
        }
    }
}
internal data class PlanChange(val plan:JSONObject,val library:List<JSONObject>)

// Android's JSONObject accepts comments, unquoted strings and trailing text. Reject those before import.
private fun JsonReader.checkValue(depth:Int=0) {
    require(depth<16)
    when(peek()) {
        JsonToken.BEGIN_OBJECT -> {
            beginObject()
            val names=mutableSetOf<String>()
            while(hasNext()) { require(names.add(nextName())); checkValue(depth+1) }
            endObject()
        }
        JsonToken.BEGIN_ARRAY -> { beginArray(); while(hasNext()) checkValue(depth+1); endArray() }
        JsonToken.NUMBER -> require(nextString().matches(Regex("-?[0-9]+([.][0-9]{1,3})?")))
        JsonToken.STRING -> nextString()
        JsonToken.BOOLEAN -> nextBoolean()
        else -> error("Ungültiger Wert")
    }
}
internal fun JSONObject.only(keys:String) {
    val allowed=keys.split(" ")
    keys().forEach { require(it in allowed) { "Unbekanntes Feld: $it" } }
}
internal fun JSONObject.label(key:String,max:Int=100):String {
    val v=get(key)
    require(v is String && v.isNotBlank() && v.length<=max) { "Ungültiges Feld: $key" }
    return v.trim()
}
internal fun JSONObject.num(key:String,range:IntRange):Int {
    val n=get(key)
    require(n is Int && n in range) { "$key muss zwischen ${range.first} und ${range.last} liegen." }
    return n
}
internal fun JSONObject.list(key:String)=if(has(key)) getJSONArray(key).rows() else emptyList()
private fun fresh()=UUID.randomUUID().toString()

internal fun Data.parseChange(raw:String,today:LocalDate):PlanChange {
    require(raw.length in 2..500000)
    JsonReader(raw.reader()).use {
        it.strictness=Strictness.STRICT
        it.checkValue()
        require(it.peek()==JsonToken.END_DOCUMENT)
    }
    val doc=JSONObject(raw)
    doc.num("version",2..2)
    doc.only("version basis neu aendern entfernen ziel uebungen packlisten hfMax")
    require(doc.label("basis")==plan().revision()) { "Planstand veraltet. Trainingsdaten erneut lesen." }
    val old=plan().items("sessions").associateBy { it.str("id") }
    val catalog=library().associateBy { it.str("exercise") }.toMutableMap()
    val changed=mutableMapOf<String,JSONObject>()
    if(doc.has("uebungen")) updateCatalog(doc.getJSONObject("uebungen"),catalog,changed)
    val refs=mutableMapOf<String,String>()
    val new=doc.list("neu").map { s ->
        require(!s.has("id"))
        val id=fresh()
        if(s.has("ref")) require(refs.put(s.label("ref"),id)==null && s.label("ref") !in old)
        s.put("id",id)
    }
    val edits=doc.list("aendern")
    for(e in edits) require(e.label("id") in old && !e.has("ref"))
    var totalLength=0L
    val sessions=(new+edits).map { s ->
        s.only("link id ref datum titel zeit bis tageszeit block anlass nach direkt pauseMinuten route erinnerung trinken essen bloecke packlisten packExtras")
        val o=JSONObject().put("id",s.label("id")).put("date",s.label("datum")).put("title",s.label("titel"))
        s.copyLinkTo(o)
        s.copyPackingTo(o)
        for((a,b) in mapOf("zeit" to "time","bis" to "until","tageszeit" to "period","block" to "block","anlass" to "occasion","route" to "route"))
            if(s.has(a)) o.put(b,s.label(a))
        for((a,b) in mapOf("pauseMinuten" to "gapMinutes","erinnerung" to "remind","trinken" to "drink","essen" to "food"))
            if(s.has(a)) o.put(b,s.num(a,0..1440))
        if(s.has("nach")) o.put("after",refs[s.label("nach")] ?: s.label("nach"))
        if(s.has("direkt")) { require(s.get("direkt") is Boolean);o.put("direct",s.get("direkt")) }
        s.compileBlocks(o,catalog)
        val length=o.toString().length
        totalLength+=length
        require(totalLength<=1000000 && length<=80000) { "Einheit zu groß. Bitte kürzen." }
        o
    }
    val removed=if(doc.has("entfernen")) doc.getJSONArray("entfernen") else JSONArray()
    repeat(removed.length()) { require(removed.get(it) is String) }
    val delta=JSONObject().put("upsert",JSONArray(sessions)).put("remove",removed)
    if(doc.has("hfMax")) delta.put("hfMax",doc.num("hfMax",hfRange))
    if(doc.has("packlisten")) delta.put("packlisten",plan().updatePacking(doc.getJSONObject("packlisten")))
    if(doc.has("ziel")) {
        val goal=doc.getJSONObject("ziel")
        goal.only("name datum")
        delta.put("goal",JSONObject().put("label",goal.label("name",50)).put("date",goal.label("datum")))
    }
    val result=applyPlanDelta(delta,today,changed.isNotEmpty()) ?: error("Keine Änderung enthalten.")
    validatePacking(result,today)
    if(changed.isNotEmpty()) validateReferences(result,changed,today)
    return PlanChange(result,changed.values.toList())
}
