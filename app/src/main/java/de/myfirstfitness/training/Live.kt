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

@Composable fun Active(s:JSONObject,db:Data=emptyMap()) {
    val ctx=LocalContext.current
    fun cmd(name:String, v:String?=null) = TrainingService.send(ctx,name,v)
    var confirm by remember { mutableStateOf(false) }
    var choose by remember(s.optInt("index")) { mutableStateOf(false) }
    val x=s.currentStep()
    val round=remember(s.str("id")) { s.roundLabels() }.getOrNull(s.optInt("index"))
    val paused=s.optBoolean("paused")
    val done=s.optBoolean("complete")
    PageTitle(s.title())
    s.optJSONObject("source")?.let { GuideLink(it) }
    if(s.optBoolean("preparing")) {
        Block {
            Head("Training vorbereiten")
            if(s.optBoolean("waitPulse")) {
                Text(if(s.has("pulseBpm")) "Puls · "+LocalHeart.current.label(s.optInt("pulseBpm"))
                    else s.str("pulseState").ifEmpty { "Verbinde Pulssensor …" })
                Note(if(s.has("pulseBpm")) "Pulssensor bereit" else "Sendet dein Sensor Bluetooth-Puls?")
            }
            if(s.optBoolean("gpsEnabled")) Text(if(s.optBoolean("gps")) "GPS bereit" else "Suche GPS …")
            Note("Sobald die Signale da sind, startet die Zeit automatisch. Bei einem Sofortstart läuft die Suche weiter.")
            Primary("Sofort starten") { cmd("startNow") }
            TextButton(onClick={cmd("cancelPreparation")},modifier=Modifier.fillMaxWidth()) { Text("Abbrechen") }
        }
        return
    }
    val accent=LocalBrand.current.sport(x?.str("sport").orEmpty().ifBlank { s.str("sport") })
    Surface(shape=CardShape) {
        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(when {
                done -> "Alle Abschnitte abgeschlossen"
                paused -> if(round==null) "Pausiert" else "Pausiert · $round"
                x==null -> "Freies Training"
                round!=null -> "$round · Abschnitt ${s.optInt("index")+1}/${s.steps().size}"
                else -> "Abschnitt "+(s.optInt("index")+1)+" / "+s.steps().size
            },color=accent)
            if(x!=null) Head(x.str("name"))
            val value=when {
                x?.optBoolean("transition")==true -> clock(s.phaseTime())
                x?.has("reps")==true -> x.optInt("resumeReps",x.optInt("reps")).toString()+" ×"
                x?.has("seconds")==true -> clock((x.optLong("seconds")-s.phaseTime()).coerceAtLeast(0))
                x?.has("meters")==true -> (x.optLong("meters")-s.optDouble("meters")+s.optDouble("startMeters",0.0)).toInt().coerceAtLeast(0).toString()+" m"
                else -> clock(s.optLong("elapsed"))
            }
            Text(value,style=MaterialTheme.typography.displaySmall)
            if(x!=null && !x.has("low") && x.intensityLabel().isNotEmpty()) {
                Text("Ziel · "+x.intensityLabel())
                if(s.has("liveSpeed")) Note("Aktuell · "+x.speedLabel(s.getDouble("liveSpeed")))
            }
            LivePulse(s,x)
            Text("Gesamt  "+clock(s.optLong("elapsed"))+if(s.optBoolean("gps")) "   ·   "+s.distance()
                else if(s.optBoolean("gpsEnabled")) " · Suche GPS" else " · Ohne GPS")
            s.steps().getOrNull(s.optInt("index")+1)?.let {Text("Danach: "+it.str("name"),color=accent)}
        }
    }
    val next=if(x?.optBoolean("transition")==true) s.steps()[s.optInt("index")+1].str("sport")+" starten" else if(x?.has("manual")==true)"Abschnitt bestätigen" else if(x?.has("reps")==true)"Satz bestätigen" else "Nächster Abschnitt"
    when {
        done -> Primary("Training beenden") {confirm=true}
        paused && x!=null -> OutlinedButton(shape=ControlShape,onClick={cmd("next")},modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) {Text(next)}
        paused -> Primary("Fortsetzen") {cmd("resume")}
        x==null -> Primary("Pause") {cmd("pause")}
        else -> Primary(next) {cmd("next")}
    }
    if(x!=null) {
        if(paused) Primary("Fortsetzen") {cmd("resume")}
        else OutlinedButton(shape=ControlShape,onClick={cmd("pause")},modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) {Text("Pause")}
    }
    if(s.optInt("index")>0) TextButton(onClick={cmd("previous")}) {
        Icon(Icons.Rounded.Undo,null)
        Text("Vorheriger Abschnitt")
    }
    val last=s.steps().take(s.optInt("index")).lastOrNull { it.has("actualReps") }
    if(last!=null) Block {
        Note("Letzter Satz · "+last.str("name"))
        Row(verticalAlignment=Alignment.CenterVertically) {
            FilledTonalButton(onClick={cmd("adjust","-1")},enabled=last.optInt("actualReps")>0,
                shape=ControlShape,modifier=Modifier.heightIn(min=52.dp)) {Text("−1",fontSize=20.sp)}
            Text(last.str("actualReps")+" ×",Modifier.weight(1f),fontSize=30.sp,
                fontWeight=FontWeight.Bold,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            FilledTonalButton(onClick={cmd("adjust","1")},shape=ControlShape,
                modifier=Modifier.heightIn(min=52.dp)) {Text("+1",fontSize=20.sp)}
        }
    }
    if(!done) OutlinedButton(shape=ControlShape,onClick={confirm=true},modifier=Modifier.fillMaxWidth()) {Text("Training beenden")}
    if(x!=null && !done) key(s.optInt("index")) {
        Guide(x)
        val options=db.library().filter { it.kind()==x.kind() && it.str("name")!=x.str("name") }
            .sortedByDescending { it.str("name") in x.words("alternatives") }
        if(!x.optBoolean("rest") && options.isNotEmpty() && (x.has("exercise") || x.has("reps") || x.str("name") in exercises)) {
            TextButton(onClick={choose=!choose}) { Text("Übung austauschen") }
            if(choose) options.forEach { e ->
                TextButton(onClick={cmd("swap",e.toString());choose=false}) {Text(e.str("name"))}
            }
        }
    }
    if(confirm) FinishTraining(s) { confirm=false }
}

@Composable internal fun FinishTraining(s:JSONObject,dismiss:()->Unit) {
    val context=LocalContext.current
    var discard by remember { mutableStateOf(false) }
    if(discard) {
        RemovalDialog(true,dismiss) { dismiss();TrainingService.send(context,"discard") }
        return
    }
    AlertDialog(onDismissRequest=dismiss,title={Text("Training abschließen?")},
        text={Text("Deine Aufzeichnung umfasst "+clock(s.optLong("elapsed"))+" min.")},
        confirmButton={
            Column {
                Primary("Speichern") {dismiss();TrainingService.send(context,"end")}
                TextButton(onClick={discard=true},modifier=Modifier.fillMaxWidth()) {
                    Text("Training verwerfen",color=MaterialTheme.colorScheme.error)
                }
                TextButton(onClick=dismiss,modifier=Modifier.fillMaxWidth()) {Text("Zurück")}
            }
        })
}

internal fun standardGuide(name:String):String = when(name) {
        "Plank" -> "Unterarme unter den Schultern aufstützen. Körper in einer Linie halten. Ruhig weiteratmen und die Hüfte nicht absinken lassen."
        "Sit-ups" -> "In Rückenlage die Beine anstellen. Beim Ausatmen den Oberkörper kontrolliert aufrichten. Beim Einatmen absenken. Nicht am Kopf ziehen."
        "Liegestütze" -> "Hände etwas weiter als schulterbreit. Körper in einer Linie absenken und beim Ausatmen hochdrücken. Schultern nicht zu den Ohren ziehen."
        "Klimmzüge" -> "Stabile Stange greifen. Schulterblätter kontrolliert nach unten führen. Beim Ausatmen hochziehen und langsam absenken. Schwung vermeiden."
        "Stuhlkniebeuge" -> "Vor einem stabilen Stuhl stehen. Hüfte nach hinten führen und kontrolliert hinsetzen. Beim Ausatmen aufstehen. Knie in Fußrichtung führen."
        "Rudern mit Band" -> "Band sicher vor dir befestigen. Mit aufrechtem Oberkörper die Ellbogen beim Ausatmen nach hinten führen. Langsam nachgeben. Schultern tief halten."
        else -> ""
    }
