package de.myfirstfitness.training

import android.content.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

fun example(today:LocalDate, base:String):String = """
{
  "schemaVersion": 1,
  "proposalId": "demo-${System.currentTimeMillis()}",
  "basePlanId": "$base",
  "sessions": [
    {"id":"ride-$today","date":"$today","time":"17:00","title":"Radfahren","sport":"Radfahren",
     "route":"Hin und zurück","drink":20,"steps":[
     {"name":"Locker einfahren","seconds":600},{"name":"Gleichmäßig fahren","seconds":1500},{"name":"Ausfahren","seconds":600}]},
    {"id":"strength-$today","date":"$today","time":"19:30","title":"Rumpftraining","sport":"Krafttraining",
     "steps":[{"name":"Sit-ups","reps":10},{"name":"Pause","seconds":45},{"name":"Plank","seconds":30}]}
  ]
}
""".trimIndent()

@Composable fun Exchange(db:Data,app:TrainingApp,close:()->Unit) {
    val context=LocalContext.current
    val clip=context.getSystemService(ClipboardManager::class.java)
    var raw by remember { mutableStateOf("") }
    var error by remember {mutableStateOf("")}
    var proposal by remember {mutableStateOf<JSONObject?>(null)}
    var gps by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val base=db.plan().optString("proposalId","initial")
    fun preview(text:String) {
        error=""
        raw=text
        proposal=runCatching {
            readPlan(text,db.plan()).also {
                require(!db.containsKey("version:"+it.str("proposalId"))) {
                    "Dieser Vorschlag wurde bereits verwendet. Bitte einen neuen Vorschlag erstellen."
                }
            }
        }.onFailure {error=importError(it)}.getOrNull()
    }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            runCatching {
                val text=withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                        val output=StringBuilder()
                        val buffer=CharArray(8192)
                        while(true) {
                            val size=reader.read(buffer)
                            if(size<0) break
                            output.append(buffer,0,size)
                            require(output.length<=1_000_000)
                        }
                        output.toString()
                    }
                }
                preview(text)
            }.onFailure {error="Datei nicht lesbar oder zu groß"}
        }
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if(uri!=null) scope.launch {
            error=runCatching {
                withContext(Dispatchers.IO) {
                    val snapshot=db.summary(gps)
                    if(gps) snapshot.put("gpsPoints",JSONArray(app.journal.points().map {
                        JSONObject().put("session",it.session).put("time",it.stamp).put("lat",it.latitude)
                            .put("lon",it.longitude).put("altitude",it.altitude).put("accuracy",it.accuracy).put("speed",it.speed)
                    }))
                    context.contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use { it.write(snapshot.toString(2)) }
                }
                "Datei gespeichert"
            }.getOrElse { "Export fehlgeschlagen" }
        }
    }
    Head("Plan und Austausch")

    if(error.isNotBlank()) Text(error)
    val p=proposal
    if(p!=null) {
        Head("Vorschlag prüfen")
        Changes(db.plan(),p)
        Primary("Änderungen übernehmen") {
            app.scope.launch {
                runCatching {app.accept(raw)}.onSuccess {close()}.onFailure {error=importError(it)}
            }
        }
        OutlinedButton(onClick={proposal=null;raw=""},modifier=Modifier.fillMaxWidth()) {Text("Ablehnen")}
    } else {
        Block {
            Primary("Plandatei öffnen") {pick.launch(arrayOf("application/json","text/*","application/octet-stream"))}
            OutlinedButton(onClick={preview(clip.primaryClip?.getItemAt(0)?.text?.toString().orEmpty())},modifier=Modifier.fillMaxWidth()) {Text("Aus Zwischenablage einfügen")}
            if(base=="initial") TextButton(onClick={preview(example(LocalDate.now(),base))}) {Text("Beispielplan für heute ansehen")}
        }
        Block {
            Head("Für ChatGPT")
            Note("Enthält Plan, Trainingshistorie, Tageschecks und persönliche Rückmeldungen. Nur mit vertrauenswürdigen Diensten teilen.")
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(checked=gps,onCheckedChange={gps=it})
                Text("GPS-Rohdaten einschließen")
            }
            Primary("Zusammenfassung speichern") {export.launch("training-"+LocalDate.now()+".json")}
        }
    }
}

fun importError(e:Throwable):String = when(e) {
    is java.time.format.DateTimeParseException -> "Datum oder Uhrzeit ungültig. Bitte JJJJ-MM-TT und HH:mm verwenden."
    is IllegalArgumentException, is IllegalStateException -> e.message?.takeUnless {
        it=="Failed requirement." || it=="Check failed."
    } ?: "Ungültiger Plan. Bitte Sportart, Zielwerte und Zeiten prüfen."
    else -> "Die Datei enthält keinen gültigen Trainingsplan. Öffne den Planvorschlag aus ChatGPT."
}

private fun same(a:Any?, b:Any?):Boolean = when {
    a is JSONObject && b is JSONObject -> a.length()==b.length() &&
        a.keys().asSequence().all { b.has(it) && same(a.opt(it),b.opt(it)) }
    a is JSONArray && b is JSONArray -> a.length()==b.length() &&
        (0 until a.length()).all { same(a.opt(it),b.opt(it)) }
    else -> a==b
}
private val scheduleKeys=setOf("date","time","period","until","occasion","block","after","direct","gapMinutes")
fun changeKind(a:JSONObject?, b:JSONObject?):String = when {
    a==null -> "Neu"
    b==null -> "Entfernt"
    same(a,b) -> "Unverändert"
    same(a.copyJson().apply { scheduleKeys.forEach { remove(it) } },
        b.copyJson().apply { scheduleKeys.forEach { remove(it) } }) -> "Verschoben"
    else -> "Geändert"
}

private fun JSONObject.details(plan:JSONObject):String = listOf(
    dayLabel(),slot(),str("sport"),str("route"),mapOf("plan" to plan).timing(this).label,
    if(has("remind")) "Erinnerung ${str("remind")} Min. vorher" else "",
    if(has("drink")) "Trinken alle ${str("drink")} Min." else "",
    if(has("food")) "Essen alle ${str("food")} Min." else ""
).filter(String::isNotBlank).joinToString(" · ")

private fun JSONObject.describeStep() = listOf(str("name"),str("sport"),stepLabel(this),
    if(has("low")) "${str("low")}–${str("high")} bpm" else "",
    if(has("speedMps")) str("speedMps")+" m/s" else ""
).filter(String::isNotBlank).joinToString(" · ")

@Composable private fun Changes(old:JSONObject, new:JSONObject) {
    val a=old.items("sessions").associateBy { it.str("id") }
    val b=new.items("sessions").associateBy { it.str("id") }
    val groups=(b.keys+a.keys).groupBy { changeKind(a[it],b[it]) }
    var expanded by remember(new) { mutableStateOf(false) }
    Text(groups.entries.joinToString(" · ") { it.value.size.toString()+" "+it.key.lowercase() })
    if(new.str("reason").isNotBlank()) Text(new.str("reason"))
    fun goal(p:JSONObject)=p.optJSONObject("goal")?.let { it.str("label")+" · "+it.dayLabel() } ?: "Kein Ziel"
    if(goal(old)!=goal(new)) Block { Text("Ziel geändert");Text(goal(old)+" → "+goal(new)) }
    for(kind in listOf("Neu","Geändert","Verschoben","Entfernt","Unverändert")) {
        val ids=groups[kind] ?: continue
        if(kind=="Unverändert") {
            TextButton(onClick={expanded=!expanded}) {
                Text(if(expanded) "Unveränderte ausblenden" else "Unveränderte anzeigen (${ids.size})")
            }
            if(!expanded) continue
        }
        ids.forEach { id ->
            val before=a[id]
            val after=b[id]
            val session=after ?: requireNotNull(before)
            Block {
                val color=when(kind) {
                    "Entfernt" -> MaterialTheme.colorScheme.error
                    "Geändert" -> if(isSystemInDarkTheme()) Color(0xFFFFBB6C) else Color(0xFF924900)
                    "Verschoben" -> if(isSystemInDarkTheme()) Color(0xFF9FCFFF) else Color(0xFF1257A0)
                    "Unverändert" -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.primary
                }
                Text(kind,color=color,fontWeight=FontWeight.Bold)
                Text(if(before!=null && before.title()!=session.title()) before.title()+" → "+session.title() else session.title())
                val previous=before?.details(old)
                val current=after?.details(new)
                if(previous!=null && current!=null && previous!=current) Note("Bisher · "+previous)
                Text(current ?: previous.orEmpty())
                val from=before?.steps().orEmpty()
                val to=after?.steps().orEmpty()
                for(i in 0 until maxOf(from.size,to.size)) {
                    val left=from.getOrNull(i)
                    val right=to.getOrNull(i)
                    if(before!=null && after!=null && !same(left,right)) {
                        Text((left?.describeStep() ?: "Neu")+" → "+(right?.describeStep() ?: "entfernt"),color=color,fontWeight=FontWeight.Bold)
                    } else Note((right ?: requireNotNull(left)).describeStep())
                }
            }
        }
    }
    Note("Der Vorschlag ersetzt deinen gesamten Plan. Deine Aufzeichnungen bleiben erhalten.")
}
