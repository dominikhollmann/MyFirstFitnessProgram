package de.myfirstfitness.training

import org.json.*
import java.time.LocalDate

internal val kinds=mapOf("dauer" to "seconds","strecke" to "meters","wiederholungen" to "reps","manuell" to "manual")
internal val unitKeys=mapOf("sekunden" to "seconds","minuten" to "seconds","meter" to "meters","wiederholungen" to "reps","manuell" to "manual")
internal val metadata=mapOf("link" to "link","name" to "name","bereich" to "area","beschreibung" to "description","hinweise" to "tips","ausruestung" to "equipment","alternativen" to "alternatives")

internal fun Data.updateCatalog(doc:JSONObject,catalog:MutableMap<String,JSONObject>,changed:MutableMap<String,JSONObject>) {
    doc.only("neu aendern entfernen")
    for(op in listOf("neu","aendern")) for(e in doc.list(op)) {
        e.only("id zieltyp "+metadata.keys.joinToString(" "))
        val id=e.label("id",80)
        require(id.matches(Regex("[a-zA-Z0-9_-]+")) && id !in changed)
        require(if(op=="neu") id !in catalog && "exercise:$id" !in this else id in catalog)
        val out=JSONObject().put("exercise",id).put("targetKind",kinds.getValue(e.label("zieltyp")))
        for((key,field) in metadata) when(key) {
            "link" -> e.copyLinkTo(out)
            "hinweise","ausruestung","alternativen" -> if(e.has(key)) {
                val a=e.getJSONArray(key)
                require(a.length()<=12)
                repeat(a.length()) { val v=a.get(it); require(v is String && v.isNotBlank() && v.length<=180) }
                out.put(field,a)
            }
            else -> out.put(field,e.label(key,if(key=="beschreibung")1500 else 100))
        }
        catalog[id]=out
        changed[id]=out
    }
    if(doc.has("entfernen")) {
        val ids=doc.getJSONArray("entfernen")
        repeat(ids.length()) { require(ids.get(it) is String) }
    }
    for(id in doc.words("entfernen")) {
        require(id !in changed)
        changed[id]=requireNotNull(catalog.remove(id)).copyJson().put("archived",true)
    }
    require(catalog.values.map { it.str("name").lowercase() }.distinct().size==catalog.size)
}

private fun JSONObject.compileStep(catalog:Map<String,JSONObject>,sport:String):JSONObject {
    if(has("pause")) {
        only("pause")
        return JSONObject().put("name","Pause").put("seconds",num("pause",1..86400)).put("rest",true)
    }
    only("link aufgabe uebung umfang intensitaet ansage "+unitKeys.keys.joinToString(" "))
    require(has("uebung") xor has("aufgabe"))
    val e=if(has("uebung")) catalog[label("uebung")] ?: error("Unbekannte Übung") else null
    val out=JSONObject()
    if(e!=null) out.put("exercise",e.str("exercise")) else out.put("name",label("aufgabe"))
    copyLinkTo(out)
    if(has("ansage")) out.put("cue",label("ansage",180))
    val keys=unitKeys.keys.filter { has(it) }
    val u=if(has("umfang")) {
        require(keys.isEmpty())
        getJSONObject("umfang").apply { only("typ wert") }
    } else JSONObject().put("typ",keys.single()).put("wert",get(keys.single()))
    val type=u.label("typ")
    val key=unitKeys.getValue(type)
    require(e==null || key==e.kind()) { "Vorgabe passt nicht zum Zieltyp der Übung." }
    if(key=="manual") {
        require(!u.has("wert") || u.get("wert")==true)
        out.put(key,true)
    } else out.put(key,u.num("wert",1..500000)*if(type=="minuten")60 else 1)
    if(has("intensitaet")) out.setIntensity(getJSONObject("intensitaet"),sport)
    return out
}

private fun JSONObject.applyDefinition(e:JSONObject) {
    put("exercise",e.str("exercise"))
    metadata.values.forEach { if(it!="link" || !has("link")) put(it,e.opt(it)) }
}

internal fun JSONObject.compileBlocks(session:JSONObject,catalog:Map<String,JSONObject>) {
    val blocks=list("bloecke")
    require(blocks.size in 1..16)
    val steps=JSONArray()
    var size=0L
    var total=0
    blocks.forEachIndexed { index,b ->
        b.only("sport abschnitte")
        val sport=b.label("sport")
        require(sport in liveSports || (sport=="Schwimmen" && index==0))
        val offline=sport=="Schwimmen" && blocks.size>1
        val target=if(offline) JSONArray() else steps
        if(offline) session.put("swimBlock",target)
        else if(steps.length()==0) session.put("sport",sport)
        if(index>0) {
            steps.put(JSONObject().put("sport","Wechsel").put("name","Wechsel zu $sport")
                .put("manual",true).put("transition",true).put("blockIndex",index))
            total++
        }
        val sections=b.list("abschnitte")
        require(sections.isNotEmpty() || sport=="Schwimmen")
        for(x in sections) {
            val group=if(x.has("runden")) {
                x.only("runden abschnitte")
                x.list("abschnitte").also { require(it.isNotEmpty()) }
            } else listOf(x)
            val repeat=if(x.has("runden")) x.num("runden",1..100) else 1
            total+=group.size*repeat
            require(total<=300)
            val parsed=group.map {
                val step=it.compileStep(catalog,sport).put("sport",sport).put("blockIndex",index)
                size+=(step.toString().length.toLong()+(catalog[step.str("exercise")]?.toString()?.length ?: 0))*repeat
                require(size<=80000)
                step
            }
            repeat(repeat) { parsed.forEach { target.put(it.copyJson()) } }
        }
    }
    session.put("steps",steps)
    session.trimmedStrengthSteps()?.let { session.put("steps",it) }
}

// Expand all rounds first. Keep breaks between sets and before sport changes.
private fun JSONObject.trimmedStrengthSteps():JSONArray? {
    val steps=optJSONArray("steps") ?: return null
    var end=steps.length()
    while(end>0) {
        val x=steps.getJSONObject(end-1)
        if(x.str("sport").ifBlank { str("sport") }!="Krafttraining" ||
            !x.isRest() || !x.has("seconds") || x.has("exercise")) break
        end--
    }
    if(end==steps.length() || end==0 || steps.getJSONObject(end-1).optBoolean("transition")) return null
    return JSONArray().apply { repeat(end) { put(steps.getJSONObject(it)) } }
}

// Expand definitions only for presentation and execution. Logs freeze the instructions at start.
internal fun Data.resolveSession(session:JSONObject):JSONObject {
    val trimmed=session.trimmedStrengthSteps()
    if(trimmed==null && (session.steps()+session.items("swimBlock")).none { it.has("exercise") && !it.has("name") }) return session
    val definitions=library().associateBy { it.str("exercise") }
    val resolved=session.copyJson()
    if(trimmed!=null) resolved.put("steps",JSONArray(trimmed.toString()))
    for(x in resolved.steps()+resolved.items("swimBlock")) {
        if(!x.has("exercise") || x.has("name")) continue
        val id=x.str("exercise")
        val e=definitions[id] ?: get("exercise:$id")
        if(e==null) x.put("name",id) else x.applyDefinition(e)
    }
    return resolved
}

internal fun Data.validateReferences(plan:JSONObject,changed:Map<String,JSONObject>,today:LocalDate) {
    val locked=logs().map { it.str("planId") }.toSet()+get("active")?.str("planId")
    for(s in plan.items("sessions")) {
        if(s.str("date")<today.toString() || s.str("id") in locked || containsKey("skip:"+s.str("id"))) continue
        val all=s.steps()+s.items("swimBlock")
        if(all.none { it.str("exercise") in changed }) continue
        val updated=this+changed.mapKeys { "exercise:"+it.key }
        require(updated.resolveSession(s).toString().length<=80000) { "Einheit zu groß." }
        for(x in all) {
            val id=x.str("exercise")
            val e=changed[id] ?: continue
            require(!e.optBoolean("archived") && x.kind()==e.kind()) { "Übung ist noch im Plan. Einheit ebenfalls ändern." }
        }
    }
}

internal fun JSONObject.withSwim()=has("swimBlock") || optJSONObject("source")?.has("swimBlock")==true
internal fun JSONObject.bars():List<String> {
    val result=mutableListOf<String>()
    if(withSwim()) result.add("Schwimmen")
    var last=""
    for(x in steps()) {
        val sport=x.str("sport").ifBlank { str("sport") }
        if(sport=="Wechsel") continue
        val key=x.str("blockIndex")+sport
        if(key!=last) result.add(sport)
        last=key
    }
    return result.ifEmpty { listOf(str("sport")) }
}
