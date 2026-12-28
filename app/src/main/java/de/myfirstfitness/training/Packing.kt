package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

private val packingId=Regex("[A-Za-z0-9_-]{1,80}")

private fun defaults():List<JSONObject> {
    fun template(id:String,name:String,sport:String,vararg gear:String)=JSONObject()
        .put("id",id).put("name",name).put("sport",sport).put("dinge",JSONArray(gear.toList()))
    return listOf(
        template("rad","Radtraining","Radfahren","Radhose","Trikot","Radschuhe","Trinkflasche"),
        template("arbeitsweg","Arbeitsweg","Radfahren").put("route","Arbeitsweg"),
        template("lauf","Laufen","Laufen","Laufschuhe"),
        template("schwimmen","Schwimmen","Schwimmen","Badehose","Schwimmbrille","Handtuch"),
        template("bouldern","Bouldern","Bouldern","Kletterschuhe","Chalk"),
        JSONObject().put("id","verein").put("name","Zusatz fürs Vereinsschwimmen")
            .put("dinge",JSONArray(listOf("Flossen")))
    )
}

private fun JSONObject.packingStrings(field:String,ids:Boolean=false):List<String> {
    val array=getJSONArray(field)
    require(array.length()<=if(ids) 50 else 40)
    val values=List(array.length()) { i ->
        val v=array.get(i)
        require(v is String && if(ids) packingId.matches(v) else v.isNotBlank() && v.length<=100)
        v.trim()
    }
    require(values.distinctBy { if(ids) it else it.lowercase() }.size==values.size) {
        "Doppelter Eintrag in $field"
    }
    return values
}

internal fun JSONObject.copyPackingTo(target:JSONObject) {
    for(field in listOf("packlisten","packExtras")) if(has(field))
        target.put(field,JSONArray(packingStrings(field,field=="packlisten")))
}

// Rebuild from permitted fields, including when reading restored plans for Drive.
private fun JSONObject.template():JSONObject {
    only("id name sport route dinge")
    val id=get("id")
    require(id is String && packingId.matches(id))
    val out=JSONObject().put("id",id).put("name",label("name")).put("dinge",JSONArray(packingStrings("dinge")))
    if(has("sport")) {
        require(get("sport") is String && str("sport") in sports && str("sport")!="Wechsel")
        out.put("sport",str("sport"))
    }
    if(has("route")) {
        require(has("sport") && get("route") is String && str("route") in routes)
        out.put("route",str("route"))
    }
    return out
}

internal fun JSONObject.packingTemplates():List<JSONObject> {
    if(!has("packlisten")) return defaults()
    val templates=list("packlisten").map { it.template() }
    require(templates.size<=50 && templates.distinctBy { it.str("id") }.size==templates.size)
    val rules=templates.filter { it.has("sport") }
    require(rules.distinctBy { it.str("sport") to it.str("route") }.size==rules.size) {
        "Mehrere Packlisten für dieselbe Sportart und Route"
    }
    return templates
}

internal fun JSONObject.updatePacking(delta:JSONObject):JSONArray {
    delta.only("neu aendern entfernen")
    val catalog=packingTemplates().associateBy { it.str("id") }.toMutableMap()
    val seen=mutableSetOf<String>()
    if(delta.has("entfernen")) for(id in delta.packingStrings("entfernen",true)) {
        require(seen.add(id) && catalog.remove(id)!=null) { "Unbekannte Packliste $id" }
    }
    for(op in listOf("neu","aendern")) {
        val items=delta.list(op)
        require(items.size<=50)
        for(item in items) {
            val template=item.template()
            val id=template.str("id")
            require(seen.add(id) && (id in catalog)==(op=="aendern")) { "Ungültige Packlisten-ID $id" }
            catalog[id]=template
        }
    }
    require(seen.isNotEmpty()) { "Leere Packlistenänderung" }
    return JSONArray(catalog.values.toList())
}

internal fun Data.validatePacking(result:JSONObject,today:LocalDate) {
    val ids=result.packingTemplates().map { it.str("id") }.toSet()
    val locked=logs().map { it.str("planId") }.toSet()
    for(s in result.items("sessions")) {
        if(s.str("date")<today.toString() || s.str("id") in locked || containsKey("skip:"+s.str("id"))) continue
        for(id in s.words("packlisten")) require(id in ids) { "Unbekannte Packliste $id" }
    }
}

internal fun JSONObject.packingFor(sessions:List<JSONObject>):List<String> {
    val templates=packingTemplates()
    val byId=templates.associateBy { it.str("id") }
    val automatic=templates.filter { it.has("sport") }.associateBy { it.str("sport") to it.str("route") }
    return buildList<String> {
        for(s in sessions) {
            val selected=if(s.has("packlisten")) s.words("packlisten").mapNotNull { byId[it] }
            else s.bars().mapNotNull { sport ->
                automatic[sport to s.str("route").ifBlank { "Frei" }] ?: automatic[sport to ""]
            }
            selected.forEach { addAll(it.words("dinge")) }
            addAll(s.words("packExtras"))
            (s.items("swimBlock")+s.steps()).forEach { addAll(it.words("equipment")) }
            if(s.has("food")) add("Verpflegung")
            if(s.has("drink")) add("Trinkflasche")
        }
    }.distinctBy { it.trim().lowercase() }
}
