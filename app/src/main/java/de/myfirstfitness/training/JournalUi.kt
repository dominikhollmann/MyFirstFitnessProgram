package de.myfirstfitness.training

import android.content.*
import android.app.DatePickerDialog
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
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
import androidx.compose.ui.semantics.*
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

@Composable fun Score(label:String,value:Int,update:(Int)->Unit) {
    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.heightIn(min=48.dp)) {
        Text(label,Modifier.weight(1f))
        OutlinedButton(shape=ControlShape,onClick={update(0)},contentPadding=PaddingValues(horizontal=12.dp)) { Text("0 setzen") }
        Text(if(value<0) "offen" else "$value / 10",Modifier.width(68.dp))
    }
    Slider(value.coerceAtLeast(0).toFloat(),{update((it+.5f).toInt())},valueRange=0f..10f,steps=9)
}

@Composable private fun FitScore(value:Int,select:(Int)->Unit) {
    Text("Wie war die Belastung für dich?")
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        fitLabels.forEachIndexed { index,label ->
            val chosen=value==index+1
            Surface(onClick={select(if(chosen) 0 else index+1)},shape=ControlShape,
                color=if(chosen) LocalBrand.current.accent else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier=Modifier.weight(1f).semantics { contentDescription=label; selected=chosen }) {
                Box(Modifier.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                    Text(listOf("−−","−","✓","+","++")[index],fontWeight=FontWeight.Bold,
                        color=if(chosen) LocalBrand.current.onAccent else LocalBrand.current.text)
                }
            }
        }
    }
    Note(fitLabels.getOrNull(value-1) ?: "Viel zu leicht  ·  Genau richtig  ·  Viel zu schwer")
}

@Composable fun Feedback(s:JSONObject,app:TrainingApp,db:Data,close:(JSONObject?)->Unit) {
    var fit by rememberSaveable {mutableIntStateOf(s.optInt("fit"))}
    var knees by rememberSaveable {mutableIntStateOf(s.optInt("knees",0))}
    var note by rememberSaveable {mutableStateOf(s.str("note"))}
    var planId by rememberSaveable {mutableStateOf(s.str("planId"))}
    val scope=rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var duration by rememberSaveable { mutableStateOf(clock(s.optLong("elapsed"))) }
    var km by rememberSaveable { mutableStateOf(if(s.has("meters")) java.math.BigDecimal.valueOf(s.getDouble("meters"))
        .movePointLeft(3).stripTrailingZeros().toPlainString().replace('.',',') else "") }
    var error by remember { mutableStateOf("") }
    val corrected=if(editing) s.correctTotals(duration,km) else s
    val choices=db.candidates(s)
    val ask=s.optBoolean("ambiguous") && choices.isNotEmpty()
    var decided by rememberSaveable { mutableStateOf(false) }
    PageTitle(s.title())
    s.optJSONObject("heartRate")?.let { PulseReport(it) }
    Note(s.str("date")+" · "+clock(s.optLong("elapsed"))+if(s.optDouble("meters",0.0)>0) " · "+s.distance() else "")
    TextButton(onClick={editing=!editing;error=""}) {Text(if(editing) "Änderungen an Messwerten verwerfen" else "Dauer und Strecke bearbeiten")}
    if(editing) Block {
        OutlinedTextField(duration,{duration=it},label={Text("Minuten:Sekunden")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(km,{if(distanceInput.matches(it)) km=it},label={Text("Kilometer (optional)")},
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,modifier=Modifier.fillMaxWidth())
        Note("Die ursprünglichen Messwerte, Abschnitte und GPS-Punkte bleiben erhalten.")
    }
    if(s.steps().any { it.has("actual") }) Block { s.steps().filter { it.has("actual") }.forEach {
        Text(it.str("name")+" · "+if(it.has("actualReps")) it.str("actualReps")+" ×" else clock(it.optLong("actual")))
    } }
    Block {
        FitScore(fit){fit=it}
        if(s.has("effort")) Note("Frühere Anstrengung · "+s.str("effort")+"/10")
        Score("Kniebeschwerden",knees){knees=it}
        OutlinedTextField(note,{note=it},label={Text("Notiz")},modifier=Modifier.fillMaxWidth())
    }
    Block {
        Head(if(ask) "War das dein geplantes Training?" else "Zuordnung")
        if(ask) Note(if(choices.size>1) "Mehrere Einheiten passen. Wähle eine aus." else
            "Aufgezeichnet · "+clock(s.optLong("elapsed"))+" min · "+s.distance())
        choices.forEach { p ->
            val selected = planId==p.str("id")
            val label = p.title()+" · "+p.slot()+" · "+p.targetLabel()
            FilterChip(selected=selected,onClick={planId=p.str("id");decided=true},label={
                Text((if(selected)"✓ " else "")+label)
            })
            if(selected) Note(if(p.partial(corrected ?: s)) "Teilweise absolviert" else "Erledigt")
        }
        val daily=planId.isEmpty() && (!ask || decided)
        FilterChip(selected=daily,onClick={planId="";decided=true},label={Text(if(daily)"✓ Ohne Plan" else "Ohne Plan")})
    }
    if(error.isNotBlank()) Notice("Änderung fehlgeschlagen",error)
    if(ask && !decided) Note("Bitte eine Einheit oder „Ohne Plan“ auswählen.")
    Primary("Speichern",enabled=!ask || decided) {
        if(corrected==null) {
            error="Bitte Dauer in Minuten und Sekunden sowie die Entfernung prüfen."
            return@Primary
        }
        val assigned=choices.find { it.str("id")==planId }
        val saved=corrected.copyJson().put("fit",fit.takeIf {it>0})
            .put("knees",knees.takeIf {it>=0}).put("note",note).put("planId",planId).put("ambiguous",false)
            .put("assignedPlan",if(planId.isEmpty()) null else assigned ?: s.optJSONObject("assignedPlan"))
        app.put("log:"+s.str("id"),saved)
        close(saved.takeIf { fit!=s.optInt("fit") })
    }
    TextButton(onClick={deleting=true},modifier=Modifier.fillMaxWidth()) {
        Text("Aufzeichnung löschen",color=MaterialTheme.colorScheme.error)
    }
    if(deleting) RemovalDialog(false,{deleting=false}) {
        deleting=false
        scope.launch {
            runCatching { app.erase(s.getString("id")) }.onSuccess { close(null) }
                .onFailure { error="Aufzeichnung konnte nicht gelöscht werden." }
        }
    }
}

internal val minuteInput = Regex("[0-9]*")
internal val distanceInput = Regex("[0-9]*([.,][0-9]*)?")

@Composable fun Manual(db:Data,app:TrainingApp,day:String,id:String,close:(JSONObject?)->Unit) {
    val context = LocalContext.current
    val picker=LocalBrand.current.picker
    val plan=db.plan().items("sessions").find { it.str("id")==id }
    var sport by rememberSaveable {mutableStateOf(plan?.str("sport") ?: "Laufen")}
    var date by rememberSaveable {mutableStateOf(day)}
    var minutes by rememberSaveable {mutableStateOf("")}
    var km by rememberSaveable {mutableStateOf("")}
    var note by rememberSaveable {mutableStateOf("")}
    var fit by rememberSaveable {mutableIntStateOf(0)}
    var knees by rememberSaveable {mutableIntStateOf(0)}
    var error by remember {mutableStateOf(false)}
    PageTitle("Einheit nachtragen")
    Block {
        if(plan==null) Row(Modifier.horizontalScroll(rememberScrollState())) {
            sports.forEach { n -> FilterChip(sport==n,{sport=n},{Text(n)},Modifier.padding(end=5.dp)) }
        } else Text(plan.title())
        val selected = LocalDate.parse(date)
        val dateLabel = selected.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        if (plan != null) Text("Datum · $dateLabel")
        else OutlinedButton(shape=ControlShape,onClick = {
            DatePickerDialog(context,picker, { _, year, month, dayOfMonth ->
                date = LocalDate.of(year, month + 1, dayOfMonth).toString()
            }, selected.year, selected.monthValue - 1, selected.dayOfMonth).apply {
                datePicker.maxDate = System.currentTimeMillis()
            }.show()
        }) {
            Icon(Icons.Rounded.DateRange, null)
            Spacer(Modifier.width(8.dp))
            Text("Datum · $dateLabel")
        }
        OutlinedTextField(minutes,{if (minuteInput.matches(it)) minutes=it},
            label={Text("Dauer in Minuten")}, singleLine=true, modifier=Modifier.fillMaxWidth(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
        OutlinedTextField(km,{if (distanceInput.matches(it)) km=it},
            label={Text("Kilometer (optional)")}, singleLine=true, modifier=Modifier.fillMaxWidth(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
        FitScore(fit){fit=it}
        Score("Kniebeschwerden",knees){knees=it}
        OutlinedTextField(note,{note=it},label={Text("Notiz (optional)")},modifier=Modifier.fillMaxWidth())
    }
    if(error) Notice("Eintrag nicht gespeichert","Bitte Datum, Dauer und Strecke prüfen.")
    Primary("Speichern") {
        val duration=minutes.toLongOrNull()
        val distance=km.replace(',','.').toDoubleOrNull()
        val d=runCatching { LocalDate.parse(date) }.getOrNull()
        if(d==null || d>LocalDate.now() || duration==null || duration !in 1..1440 ||
            (km.isNotBlank() && (distance==null || distance !in 0.0..2000.0))) error=true
        else {
            val log=newLog(plan ?: JSONObject().put("sport",sport),d)
                .put("elapsed",duration*60).put("meters",distance?.times(1000))
                .put("fit",fit.takeIf {it>0}).put("knees",knees.takeIf {it>=0}).put("manual",true)
                .put("note",note)
            app.put("log:"+log.str("id"),log)
            close(log)
        }
    }
}

@Composable fun Morning(db:Data,app:TrainingApp,today:LocalDate,manual:(String)->Unit) {
    val yesterday=today.minusDays(1)
    val key="check:$today"
    val check=db[key] ?: JSONObject()
    val sessions=db.plan().onDay(today)
    PageTitle("Morgenbericht")
    Note(today.format(fullDate))
    ReminderOptions(app,db)
    Block {
        if(sessions.isEmpty()) Text("Heute ist kein Training geplant.")
        sessions.forEach {
            Text(it.slot()+" · "+it.title())
            db.timing(it).label.takeIf(String::isNotBlank)?.let { hint -> Note(hint) }
        }
        val packing=buildSet {
            for(s in sessions) {
                if(s.has("food")) add("Verpflegung")
                if(s.has("drink")) add("Trinkflasche")
                (s.steps().map { it.str("sport") }+s.str("sport")).forEach {
                    when(it) {
                        "Radfahren" -> add("Helm und Radlicht")
                        "Laufen" -> add("Laufschuhe")
                        "Schwimmen" -> add("Schwimmbrille und Handtuch")
                        "Krafttraining" -> if(s.steps().any { x-> x.str("name").contains("Band") }) add("Theraband")
                    }
                }
            }
        }
        if(packing.isNotEmpty()) { Head("Packliste");packing.forEach { Text("• $it") } }
    }
    db.unconfirmed(today).forEach { s ->
        Block {
            Text(s.dayLabel()+" · "+s.title()+" – hast du trainiert?")
            TextButton(onClick={manual(s.str("id"))}) { Text("Ja, nachtragen") }
            TextButton(onClick={
                val log=newLog(s,LocalDate.parse(s.str("date"))).put("pending",true).put("elapsed",null).put("meters",null)
                app.put("log:"+log.str("id"),log)
            }) {Text("Ja, auf Messwerte warten")}
            TextButton(onClick={app.put("skip:"+s.str("id"),s)}) { Text("Ausgefallen") }
        }
    }
    db.logs().filter { it.str("date")==yesterday.toString() && it.containsRun() }.forEach { log ->
        key(log.str("id")) {
            var knee by rememberSaveable { mutableIntStateOf(log.optInt("nextKnee",0)) }
            Block {
                Score("Knie nach "+log.title(),knee){knee=it}
                TextButton(enabled=knee>=0,onClick={app.put("log:"+log.str("id"),log.copyJson().put("nextKnee",knee))}) {Text("Rückmeldung speichern")}
            }
        }
    }
    Block {
        Head("Wie fühlst du dich?")
        val values=remember { mutableStateMapOf<String,Int>() }
        listOf("Müdigkeit","Muskelkater","Motivation","Beschwerden").forEach { name ->
            Score(name,values[name] ?: check.optInt(name,-1)) {values[name]=it}
        }
        Primary(if(db.containsKey(key))"Tagescheck aktualisieren" else "Tagescheck speichern") {
            val c=check.copyJson()
            values.forEach { (k,v)->c.put(k,v) }
            app.put(key,c)
        }
    }
}

@Composable fun Stats(db:Data,open:(String)->Unit) {
    var mode by rememberSaveable {mutableIntStateOf(0)}
    val logs=db.logs().filter { mode==0 || it.isTraining()==(mode==1) }
    PageTitle("Statistik")
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        listOf("Gesamt","Mit Plan","Ohne Plan").forEachIndexed { index,name ->
            FilterChip(mode==index,{mode=index},{Text(name,style=MaterialTheme.typography.labelMedium)})
        }
    }
    val start=LocalDate.now().minusDays(6)
    val week=logs.filter { it.str("date")>=start.toString() }
    Block {
        Head("Letzte 7 Tage")
        val times=(0..6).map { i->week.filter { it.str("date")==start.plusDays(i.toLong()).toString() }.sumOf {it.optLong("elapsed")} }
        Text((times.sum()/60).toString()+" min · %.1f km".format(week.sumOf { it.optDouble("meters",0.0) }/1000))
        times.forEachIndexed { i,t ->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(start.plusDays(i.toLong()).format(DateTimeFormatter.ofPattern("EE",Locale.GERMAN)),Modifier.width(38.dp))
                LinearProgressIndicator(progress={t.toFloat()/times.max().coerceAtLeast(1)},modifier=Modifier.weight(1f))
                Text("  "+(t/60)+" min",fontSize=13.sp)
            }
        }
    }
    Head("Verlauf")
    if(logs.isNotEmpty()) Note("Zum Bearbeiten oder Löschen eine Aktivität antippen.")
    if(logs.isEmpty()) Note("Noch keine passenden Aktivitäten.")
    logs.forEach { s -> SportRow(s.str("sport"),s.title(),s.str("date")+" · "+if(s.optBoolean("pending")) "Messwerte ausstehend" else clock(s.optLong("elapsed"))+" · "+db.status(s)) {open("log:"+s.str("id"))} }
}
