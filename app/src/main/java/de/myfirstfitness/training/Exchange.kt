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
        proposal=runCatching {readPlan(text,db.plan())}.onFailure {error="Plan abgelehnt. Format, Planstand, IDs und Zeiten prüfen."}.getOrNull()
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
    Note("Aktueller Stand · "+base)
    if(error.isNotBlank()) Text(error)
    val p=proposal
    if(p!=null) {
        Head("Vorschlag prüfen")
        Text("Dieser Vorschlag ersetzt den gesamten aktuellen Plan. Aufzeichnungen bleiben erhalten.")
        Block {diff(db.plan(),p).forEach {Text(it)}}
        p.items("sessions").forEach { s ->
            Block {
                Text(s.str("date")+" · "+s.str("time")+" · "+s.title())
                s.steps().forEach { Note(it.str("name")+" · "+stepLabel(it)) }
            }
        }
        Primary("Gesamten Plan übernehmen") {
            app.scope.launch {
                runCatching {app.accept(raw)}.onSuccess {close()}.onFailure {error="Plan nicht übernommen. Bitte Planstand prüfen."}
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
