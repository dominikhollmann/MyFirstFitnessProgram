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
            .put("description",standardGuide(name)).put(if(i==0)"seconds" else "reps",if(i==0)30 else 10)
            .put("equipment",JSONArray(when(name) {
                "Klimmzüge" -> listOf("Klimmzugstange")
                "Rudern mit Band" -> listOf("Theraband")
                "Stuhlkniebeuge" -> listOf("Stuhl")
                else -> emptyList<String>()
            }))
    }
    return (defaults+filterKeys { it.startsWith("exercise:") }.values).associateBy { it.str("exercise") }.values.sortedBy { it.str("name").lowercase() }
}
internal fun JSONObject.words(key:String)=optJSONArray(key)?.let { a -> List(a.length()){a.getString(it)} }.orEmpty()
internal fun JSONObject.kind()=listOf("seconds","meters","reps","manual").firstOrNull { has(it) }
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
        JsonToken.NUMBER -> require(nextString().toIntOrNull()!=null)
        JsonToken.STRING -> nextString()
        JsonToken.BOOLEAN -> nextBoolean()
        else -> error("Ungültiger Wert")
    }
}
private fun JSONObject.only(keys:String) {
    val allowed=keys.split(" ")
    keys().forEach { require(it in allowed) { "Unbekanntes Feld: $it" } }
}
private fun JSONObject.label(key:String,max:Int=100):String {
    val v=get(key)
    require(v is String && v.isNotBlank() && v.length<=max) { "Ungültiges Feld: $key" }
    return v.trim()
}
private fun JSONObject.num(key:String,range:IntRange):Int {
    val n=get(key)
    require(n is Int && n in range) { "$key muss zwischen ${range.first} und ${range.last} liegen." }
    return n
}
private fun JSONObject.list(key:String)=if(has(key)) getJSONArray(key).rows() else emptyList()
private fun fresh()=UUID.randomUUID().toString()

internal fun Data.parseChange(raw:String,today:LocalDate):PlanChange {
    require(raw.length in 2..500000)
    JsonReader(raw.reader()).use {
        it.strictness=Strictness.STRICT
        it.checkValue()
        require(it.peek()==JsonToken.END_DOCUMENT)
    }
    val doc=JSONObject(raw)
    doc.only("version basis neu aendern entfernen ziel")
    doc.num("version",1..1)
    require(doc.label("basis")==plan().revision()) { "Planstand veraltet. Trainingsdaten erneut lesen." }
    val old=plan().items("sessions").associateBy { it.str("id") }
    val catalog=library().associateBy { it.str("exercise") }.toMutableMap()
    val changed=mutableMapOf<String,JSONObject>()
    val refs=mutableMapOf<String,String>()
    val new=doc.list("neu").map { s ->
        require(!s.has("id"))
        val id=fresh()
        if(s.has("ref")) require(refs.put(s.label("ref"),id)==null && s.label("ref") !in old)
        s.put("id",id)
    }
    fun step(x:JSONObject, sport:String):JSONObject {
        x.only("aufgabe uebung bereich beschreibung hinweise ausruestung ansage alternativen sport sekunden minuten meter wiederholungen manuell pause puls")
        val name=x.label("aufgabe")
        val byName=catalog.values.firstOrNull { it.str("name").equals(name,true) }
        val base=if(x.has("uebung")) catalog[x.label("uebung")] ?: error("Übung unbekannt: $name") else byName
        require(base==null || base.str("name").equals(name,true)) { "Übungs-ID passt nicht zu $name" }
        val out=base?.copyJson() ?: JSONObject()
        out.remove("cue")
        out.put("name",name)
        val targets=mapOf("sekunden" to "seconds","minuten" to "seconds","meter" to "meters","wiederholungen" to "reps","manuell" to "manual")
        val k=targets.keys.filter { x.has(it) }.singleOrNull() ?: error("$name braucht genau ein Ziel.")
        out.kind()?.let { out.remove(it) }
        if(k=="manuell") { require(x.get(k)==true); out.put("manual",true) }
        else out.put(targets.getValue(k),x.num(k,1..500000)*(if(k=="minuten")60 else 1))
        if(x.has("pause")) { require(x.get("pause")==true && out.has("seconds"));out.put("rest",true) }
        for((from,to) in mapOf("beschreibung" to "description","bereich" to "area","ansage" to "cue"))
            if(x.has(from)) out.put(to,x.label(from,when(from) { "beschreibung"->1500;"ansage"->180;else->60 }))
        for((from,to) in mapOf("hinweise" to "tips","ausruestung" to "equipment","alternativen" to "alternatives"))
            if(x.has(from)) {
                val a=x.getJSONArray(from)
                require(a.length()<=12)
                repeat(a.length()) { i->val v=a.get(i);require(v is String && v.isNotBlank() && v.length<=180) }
                out.put(to,a)
            }
        val category=if(x.has("sport")) x.label("sport") else sport
        require(category in sports && (category=="Schwimmen")== (sport=="Schwimmen"))
        if(category!="Schwimmen" && !out.has("rest") && (base!=null || category=="Krafttraining" || x.has("bereich") || x.has("beschreibung") || out.has("reps"))) {
            val id=base?.str("exercise") ?: fresh()
            out.put("exercise",id)
            if(!out.has("area")) out.put("area",category)
            catalog[id]=out.copyJson().apply { remove("cue") }
            changed[id]=catalog.getValue(id)
        }
        if(x.has("sport")) out.put("sport",category)
        if(x.has("puls")) {
            val a=x.getJSONArray("puls")
            require(category!="Schwimmen" && a.length()==2 && a.get(0) is Int && a.get(1) is Int)
            require(a.getInt(0) in 1..250 && a.getInt(1) in a.getInt(0)..250) { "Ungültiger Pulsbereich bei $name" }
            out.put("low",a.getInt(0)).put("high",a.getInt(1))
        }
        return out
    }
    val edits=doc.list("aendern")
    for(e in edits) require(e.label("id") in old && !e.has("ref"))
    val sessions=(new+edits).map { s ->
        s.only("id ref datum sport titel abschnitte zeit bis tageszeit block anlass nach direkt pauseMinuten route erinnerung trinken essen")
        val sport=s.label("sport")
        val o=JSONObject().put("id",s.label("id")).put("date",s.label("datum")).put("sport",sport).put("title",s.label("titel"))
        for((a,b) in mapOf("zeit" to "time","bis" to "until","tageszeit" to "period","block" to "block","anlass" to "occasion","route" to "route"))
            if(s.has(a)) o.put(b,s.label(a))
        for((a,b) in mapOf("pauseMinuten" to "gapMinutes","erinnerung" to "remind","trinken" to "drink","essen" to "food"))
            if(s.has(a)) o.put(b,s.num(a,0..1440))
        if(s.has("nach")) o.put("after",refs[s.label("nach")] ?: s.label("nach"))
        if(s.has("direkt")) { require(s.get("direkt") is Boolean);o.put("direct",s.get("direkt")) }
        var length=0L
        val steps=JSONArray()
        for(x in s.list("abschnitte")) {
            val block=if(x.has("runden")) {
                x.only("runden abschnitte")
                x.list("abschnitte").also { require(it.isNotEmpty()) }
            } else listOf(x)
            val count=if(x.has("runden")) x.num("runden",1..100) else 1
            require(steps.length()+count*block.size<=300)
            val parsed=block.map { step(it,sport) }
            length+=parsed.sumOf { it.toString().length.toLong() }*count
            require(length<=80000) { "Einheit zu groß." }
            repeat(count) { parsed.forEach { steps.put(it.copyJson()) } }
        }
        o.put("steps",steps)
        require(o.toString().length<=80000) { "Einheit zu groß. Bitte kürzen." }
        o
    }
    val removed=if(doc.has("entfernen")) doc.getJSONArray("entfernen") else JSONArray()
    repeat(removed.length()) { require(removed.get(it) is String) }
    val delta=JSONObject().put("upsert",JSONArray(sessions)).put("remove",removed)
    if(doc.has("ziel")) {
        val goal=doc.getJSONObject("ziel")
        goal.only("name datum")
        delta.put("goal",JSONObject().put("label",goal.label("name",50)).put("date",goal.label("datum")))
    }
    return PlanChange(coachProposal(delta,today,true) ?: error("Keine Änderung enthalten."),changed.values.toList())
}
