package de.myfirstfitness.training

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import org.json.*

@Composable internal fun Guide(x:JSONObject) {
    val text=x.str("description").ifEmpty { standardGuide(x.str("name")) }
    GuideLink(x)
    if(text.isNotBlank()) Text(text)
    x.words("tips").forEach { Note("• $it") }
    x.words("equipment").takeIf { it.isNotEmpty() }?.let { Note("Ausrüstung · "+it.joinToString()) }
    x.words("alternatives").takeIf { it.isNotEmpty() }?.let { Note("Alternativen · "+it.joinToString()) }
}

@Composable internal fun LibraryScreen(db:Data,begin:(JSONObject)->Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("") }
    var queue by rememberSaveable { mutableStateOf("[]") }
    var rest by rememberSaveable { mutableStateOf("30") }
    val chosen=JSONArray(queue).rows()
    PageTitle("Übungsbibliothek")
    if(chosen.isNotEmpty()) Block {
        Head("Dein Training")
        chosen.forEachIndexed { index,x ->
            TextButton(onClick={queue=JSONArray(chosen.filterIndexed { i,_ -> i!=index }).toString()}) {
                Text(x.str("name")+" · "+stepLabel(x)+"   ×")
            }
        }
        if(chosen.size>1) CountField("Pause zwischen Übungen (s)",rest) { rest=it }
        val seconds=if(chosen.size==1) 0 else rest.toIntOrNull()
        if(seconds!=null && seconds in 0..3600) Primary("Training starten") {
            val steps=JSONArray()
            chosen.forEachIndexed { i,x ->
                if(i>0 && seconds>0) steps.put(JSONObject().put("name","Pause").put("rest",true).put("seconds",seconds))
                steps.put(x)
            }
            begin(JSONObject().put("sport","Krafttraining").put("title","Freie Übungen").put("steps",steps))
        } else Note("Pause von 0 bis 3600 Sekunden eingeben.")
    }
    OutlinedTextField(search,{search=it},label={Text("Übung, Bereich, Ausrüstung oder Quelle")},singleLine=true,modifier=Modifier.fillMaxWidth())
    val matches=remember(db) { db.library() }.filter { e ->
        (e.str("name")+" "+e.str("area")+" "+linkHost(e.str("link")).orEmpty()+" "+e.words("equipment").joinToString()).contains(search.trim(),true)
    }
    if(matches.isEmpty()) Note("Keine passende Übung gefunden.")
    matches.forEach { e -> key(e.str("exercise")) {
        val id=e.str("exercise")
        Block {
            TextButton(onClick={selected=if(selected==id) "" else id}) { Text(e.str("name")+"  "+if(selected==id)"⌃" else "›") }
            Note(e.str("area")+" · "+when(e.kind()) { "seconds"->"Dauer"; "reps"->"Wiederholungen"; "meters"->"Strecke"; else->"Manuell" })
            if(selected==id) {
                Guide(e)
                val history=remember(db,id) { db.performances(e) }
                if(history.isNotEmpty()) {
                    Head("Letzte Leistungen")
                    history.forEach { Note(it) }
                }
                val kind=e.kind()!!
                var value by rememberSaveable { mutableStateOf(e.str(kind)) }
                val max=when(kind) { "seconds"->86400;"meters"->500000;else->1000 }
                if(kind!="manual") CountField(when(kind) {
                    "seconds" -> "Sekunden"; "meters" -> "Meter"; else -> "Wiederholungen"
                },value) {value=it}
                if(kind=="manual" || (value.toIntOrNull() ?: 0) in 1..max) {
                    TextButton(onClick={
                        val x=e.copyJson()
                        if(kind!="manual") x.put(kind,value.toInt()) else x.put("manual",true)
                        x.remove("cue")
                        queue=JSONArray(chosen+x).toString()
                        selected=""
                        search=""
                    },enabled=chosen.size<100 && queue.length+e.toString().length<65000) { Text("+ Hinzufügen") }
                } else Note("Wert von 1 bis $max eingeben.")
            }
        }
    } }
}

@Composable private fun CountField(label:String,value:String,change:(String)->Unit) {
    OutlinedTextField(value,{ if(it.length<=6 && it.all(Char::isDigit)) change(it) },
        label={Text(label)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
}
