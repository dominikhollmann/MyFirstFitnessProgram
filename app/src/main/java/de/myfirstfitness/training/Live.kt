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

@Composable fun Active(s:JSONObject) {
    val ctx=LocalContext.current
    fun cmd(name:String, v:String?=null) = TrainingService.send(ctx,name,v)
    var confirm by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    val x=s.currentStep()
    val paused=s.optBoolean("paused")
    val done=s.optBoolean("complete")
    Head(s.title())
    Surface(color=pine,contentColor=Color.White,shape=RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(when {
                done -> "Alle Abschnitte abgeschlossen"
                paused -> "Pausiert"
                x==null -> "Freies Training"
                else -> "Abschnitt "+(s.optInt("index")+1)+" / "+s.steps().size
            },color=accent)
            if(x!=null) Head(x.str("name"))
            val value=when {
                x?.has("reps")==true -> x.str("reps")+" ×"
                x?.has("seconds")==true -> clock((x.optLong("seconds")-s.phaseTime()).coerceAtLeast(0))
                x?.has("meters")==true -> (x.optLong("meters")-s.optDouble("meters")+s.optDouble("startMeters",0.0)).toInt().coerceAtLeast(0).toString()+" m"
                else -> clock(s.optLong("elapsed"))
            }
            Text(value,fontSize=48.sp,fontWeight=FontWeight.Bold)
            if(x?.has("low")==true) Text("Ziel "+x.str("low")+"–"+x.str("high")+" bpm · Kein Pulssignal")
            Text("Gesamt  "+clock(s.optLong("elapsed"))+if(s.optBoolean("gps")) "   ·   "+s.distance()
                else if(s.optBoolean("gpsEnabled")) " · Suche GPS" else " · Ohne GPS")
            s.steps().getOrNull(s.optInt("index")+1)?.let {Text("Danach: "+it.str("name"),color=accent)}
        }
    }
    if(x!=null) Primary(if(x.has("reps"))"Satz bestätigen" else "Nächster Abschnitt") {cmd("next")}
    val last=s.steps().take(s.optInt("index")).lastOrNull { it.has("actualReps") }
    if(last!=null) Block {
        Note("Letzter Satz · "+last.str("name"))
        Row(verticalAlignment=Alignment.CenterVertically) {
            Button(onClick={cmd("adjust","-1")},enabled=last.optInt("actualReps")>0,
                shape=RoundedCornerShape(10.dp),modifier=Modifier.heightIn(min=52.dp)) {Text("−1",fontSize=20.sp)}
            Text(last.str("actualReps")+" ×",Modifier.weight(1f),fontSize=30.sp,
                fontWeight=FontWeight.Bold,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            Button(onClick={cmd("adjust","1")},shape=RoundedCornerShape(10.dp),
                modifier=Modifier.heightIn(min=52.dp)) {Text("+1",fontSize=20.sp)}
        }
    }
    if(!done) Primary(if(paused)"Fortsetzen" else "Pause") {cmd(if(paused)"resume" else "pause")}
    OutlinedButton(onClick={confirm=true},modifier=Modifier.fillMaxWidth()) {Text("Training beenden")}
    if(x!=null && (x.str("name") in exercises || x.has("reps"))) {
        ExerciseGuide(x.str("name"))
        TextButton(onClick={choose=!choose}) { Text("Übung austauschen") }
        if(choose) exercises.filter { (it=="Plank")==x.has("seconds") }.forEach { n ->
            TextButton(onClick={cmd("swap",n);choose=false}) {Text(n)}
        }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Training abschließen?")},
        text={Text("Die bisherige Aufzeichnung wird gespeichert.")},
        confirmButton={TextButton(onClick={confirm=false;cmd("end")}){Text("Speichern")}},
        dismissButton={TextButton(onClick={confirm=false}){Text("Abbrechen")}})
}

@Composable fun ExerciseGuide(name:String) {
    val guide=when(name) {
        "Plank" -> "Unterarme unter den Schultern aufstützen. Körper in einer Linie halten. Ruhig weiteratmen und die Hüfte nicht absinken lassen."
        "Sit-ups" -> "In Rückenlage die Beine anstellen. Beim Ausatmen den Oberkörper kontrolliert aufrichten. Beim Einatmen absenken. Nicht am Kopf ziehen."
        "Liegestütze" -> "Hände etwas weiter als schulterbreit. Körper in einer Linie absenken und beim Ausatmen hochdrücken. Schultern nicht zu den Ohren ziehen."
        "Klimmzüge" -> "Stabile Stange greifen. Schulterblätter kontrolliert nach unten führen. Beim Ausatmen hochziehen und langsam absenken. Schwung vermeiden."
        "Stuhlkniebeuge" -> "Vor einem stabilen Stuhl stehen. Hüfte nach hinten führen und kontrolliert hinsetzen. Beim Ausatmen aufstehen. Knie in Fußrichtung führen."
        "Rudern mit Band" -> "Band sicher vor dir befestigen. Mit aufrechtem Oberkörper die Ellbogen beim Ausatmen nach hinten führen. Langsam nachgeben. Schultern tief halten."
        else -> return
    }
    Block { Head(name); Text(guide) }
}
