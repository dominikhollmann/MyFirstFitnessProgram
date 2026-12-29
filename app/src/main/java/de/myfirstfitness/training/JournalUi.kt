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
    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
        Text(label,Modifier.weight(1f))
        Text(if(value<0) "offen" else "$value / 10",color=LocalBrand.current.muted)
    }
    // A tap on the initial thumb at zero may finish without a value change.
    var selected by remember(value) { mutableIntStateOf(value) }
    Slider(value.coerceAtLeast(0).toFloat(),{
        selected=(it+.5f).toInt()
        update(selected)
    },valueRange=0f..10f,steps=9,onValueChangeFinished={
        if(selected<0) update(0)
    })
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

@Composable private fun SwimFields(minutes:String,meters:String,onMinutes:(String)->Unit,onMeters:(String)->Unit) {
    OutlinedTextField(minutes,{if(minuteInput.matches(it)) onMinutes(it)},
        label={Text("Dauer in Minuten (optional)")}, singleLine=true, modifier=Modifier.fillMaxWidth(),
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
    OutlinedTextField(meters,{if(minuteInput.matches(it)) onMeters(it)},
        label={Text("Strecke in Metern (optional)")}, singleLine=true, modifier=Modifier.fillMaxWidth(),
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
}

@Composable fun Feedback(s:JSONObject,app:TrainingApp,db:Data,finished:Boolean,close:()->Unit) {
    var fit by rememberSaveable {mutableIntStateOf(s.optInt("fit"))}
    var knees by rememberSaveable {mutableIntStateOf(s.optInt("knees",if(s.manualSwim()) -1 else 0))}
    var note by rememberSaveable {mutableStateOf(s.str("note"))}
    var planId by rememberSaveable {mutableStateOf(s.str("planId"))}
    val scope=rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var duration by rememberSaveable { mutableStateOf(if(s.manualSwim()) {
        if(s.has("elapsed")) (s.getLong("elapsed")/60).toString() else ""
    } else clock(s.optLong("elapsed"))) }
    var km by rememberSaveable { mutableStateOf(if(s.has("meters")) java.math.BigDecimal.valueOf(s.getDouble("meters"))
        .movePointLeft(if(s.manualSwim()) 0 else 3).stripTrailingZeros().toPlainString().replace('.',',') else "") }
    var error by remember { mutableStateOf("") }
    val swim=s.optJSONObject("swimActual")
    var swimMinutes by rememberSaveable { mutableStateOf(swim?.optLong("elapsed")?.takeIf { it>0 }?.div(60)?.toString().orEmpty()) }
    var swimMeters by rememberSaveable { mutableStateOf(swim?.str("meters").orEmpty()) }
    val corrected=if(s.withSwim()) s.withSwimValues(swimMinutes,swimMeters) else if(!editing) s else if(s.manualSwim()) s.swimTotals(duration,km) else s.correctTotals(duration,km)
    val choices=db.candidates(s)
    val ask=s.optBoolean("ambiguous") && choices.isNotEmpty()
    var decided by rememberSaveable { mutableStateOf(false) }
    PageTitle(s.title())
    val parts=rememberDetails(s,app)
    val multi=s.bars().size>1 || parts.size>1
    Note(s.str("date")+" · "+s.bars().joinToString(" → ")+
        if(parts.isEmpty() || multi) " · "+s.recordedTime()+if(s.optDouble("meters",0.0)>0) " · "+s.distance() else "" else "")
    val quick=finished && parts.isNotEmpty() && !ask && !editing && !s.withSwim()
    @Composable fun submit() {
        if(error.isNotBlank()) Notice("Änderung fehlgeschlagen",error)
        if(ask && !decided) Note("Bitte eine Einheit oder „Ohne Plan“ auswählen.")
        Primary(if(finished) "Rückmeldung speichern" else "Rückmeldung ändern",enabled=!ask || decided) {
            if(corrected==null) {
                error="Bitte Dauer und Strecke prüfen."
                return@Primary
            }
            val assigned=choices.find { it.str("id")==planId }
            val saved=corrected.copyJson().put("fit",fit.takeIf {it>0})
                .put("knees",knees.takeIf {it>=0}).put("note",note).put("planId",planId).put("ambiguous",false)
                .put("assignedPlan",if(planId.isEmpty()) null else assigned ?: s.optJSONObject("assignedPlan"))
            app.put("log:"+s.str("id"),saved)
            close()
        }
    }
    @Composable fun response() {
        Block {
            Head("Deine Rückmeldung")
            FitScore(fit){fit=it}
            if(s.has("effort")) Note("Frühere Anstrengung · "+s.str("effort")+"/10")
            Score("Kniebeschwerden",knees){knees=it}
            OutlinedTextField(note,{note=it},label={Text("Notiz")},modifier=Modifier.fillMaxWidth())
        }
    }
    parts.forEachIndexed { i,part ->
        key(part.span.block,part.span.sport) {
            var index by rememberSaveable { mutableIntStateOf(0) }
            DetailSummary(s,part,part.windows.getOrNull(index),multi)
            if(quick && i==0) { response(); submit() }
            AnalysisPanel(part,index) { index=it }
        }
    }
    s.optJSONObject("heartRate")?.let { PulseReport(it) }
    if(s.withSwim()) Block {
        Head("Schwimmen · vor dem Wechsel")
        SwimFields(swimMinutes,swimMeters,{swimMinutes=it},{swimMeters=it})
    }
    if(s.bars().size>1 && s.items("blockResults").isNotEmpty()) Block {
        Head("Aufgezeichnete Blöcke")
        s.items("blockResults").forEach { b ->
            Text(b.str("sport")+" · "+b.recordedTime()+
                (if(b.optDouble("meters",0.0)>0) " · "+b.distance() else "")+
                (b.optJSONObject("heartRate")?.let { " · Ø "+it.str("avgBpm")+" bpm" } ?: ""))
        }
    }
    if(!s.withSwim()) TextButton(onClick={editing=!editing;error=""}) {Text(if(editing) "Änderungen an Messwerten verwerfen" else "Dauer und Strecke bearbeiten")}
    if(editing && s.manualSwim()) Block {
        SwimFields(duration,km,{duration=it},{km=it})
    } else if(editing) Block {
        OutlinedTextField(duration,{duration=it},label={Text("Minuten:Sekunden")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(km,{if(distanceInput.matches(it)) km=it},label={Text("Kilometer (optional)")},
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,modifier=Modifier.fillMaxWidth())
        Note("Die ursprünglichen Messwerte, Abschnitte und GPS-Punkte bleiben erhalten.")
    }
    if(s.steps().any { it.has("actual") }) Block { s.steps().filter { it.has("actual") }.forEach {
        Text(it.str("name")+" · "+(if(it.has("actualReps")) it.str("actualReps")+" ×" else clock(it.optLong("actual")))+
            (if(it.optDouble("actualMeters",0.0)>0) " · "+distanceLabel(it.optLong("actualMeters")) else "")+
            (it.optJSONObject("heartRate")?.let { rate -> " · Ø "+rate.str("avgBpm")+" bpm" } ?: ""))
    } }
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
    if(!quick) response()
    if(!quick) submit()
    TextButton(onClick={deleting=true},modifier=Modifier.fillMaxWidth()) {
        Text("Aufzeichnung löschen",color=MaterialTheme.colorScheme.error)
    }
    if(deleting) RemovalDialog(false,{deleting=false}) {
        deleting=false
        scope.launch {
            runCatching { app.erase(s.getString("id")) }.onSuccess { close() }
                .onFailure { error="Aufzeichnung konnte nicht gelöscht werden." }
        }
    }
}

internal val minuteInput = Regex("[0-9]*")
internal val distanceInput = Regex("[0-9]*([.,][0-9]*)?")

@Composable fun Manual(db:Data,app:TrainingApp,day:String,id:String,close:()->Unit) {
    val context = LocalContext.current
    val picker=LocalBrand.current.picker
    val plan=db.plan().items("sessions").find { it.str("id")==id }
    var sport by rememberSaveable {mutableStateOf(plan?.str("sport") ?: "Laufen")}
    var date by rememberSaveable {mutableStateOf(day)}
    var minutes by rememberSaveable {mutableStateOf("")}
    var km by rememberSaveable {mutableStateOf("")}
    var note by rememberSaveable {mutableStateOf("")}
    var fit by rememberSaveable {mutableIntStateOf(0)}
    val swimming=sport=="Schwimmen"
    val combo=plan?.withSwim()==true
    var swimMinutes by rememberSaveable { mutableStateOf("") }
    var swimMeters by rememberSaveable { mutableStateOf("") }
    var knees by rememberSaveable(swimming) {mutableIntStateOf(if(swimming) -1 else 0)}
    var error by remember {mutableStateOf(false)}
    PageTitle(if(swimming) "Schwimmen nachtragen" else "Einheit nachtragen")
    Block {
        if(plan==null) Row(Modifier.horizontalScroll(rememberScrollState())) {
            sports.forEach { n -> FilterChip(sport==n,{if(swimming!=(n=="Schwimmen")) km="";sport=n;error=false},{Text(n)},Modifier.padding(end=5.dp)) }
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
        if(swimming) {
            Note("Alle Angaben sind freiwillig.")
            SwimFields(minutes,km,{minutes=it},{km=it})
        } else {
            if(combo) {
                Head("Schwimmen")
                SwimFields(swimMinutes,swimMeters,{swimMinutes=it},{swimMeters=it})
                Head("Übrige Blöcke und Wechsel")
            }
            OutlinedTextField(minutes,{if (minuteInput.matches(it)) minutes=it},
                label={Text("Dauer in Minuten")}, singleLine=true, modifier=Modifier.fillMaxWidth(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
            OutlinedTextField(km,{if (distanceInput.matches(it)) km=it},
                label={Text("Kilometer (optional)")}, singleLine=true, modifier=Modifier.fillMaxWidth(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
        }
        FitScore(fit){fit=it}
        Score("Kniebeschwerden",knees){knees=it}
        OutlinedTextField(note,{note=it},label={Text("Notiz (optional)")},modifier=Modifier.fillMaxWidth())
    }
    if(error) Notice("Eintrag nicht gespeichert","Bitte Datum, Dauer und Strecke prüfen.")
    Primary(if(swimming && plan!=null) "Als erledigt speichern" else "Speichern") {
        val d=runCatching { LocalDate.parse(date) }.getOrNull()
        if(d==null || d>LocalDate.now()) { error=true; return@Primary }
        val base=newLog(plan?.let { db.resolveSession(it) } ?: JSONObject().put("sport",sport),d)
        val log=if(swimming) base.swimTotals(minutes,km) else {
            val duration=minutes.toLongOrNull()
            val distance=km.replace(',','.').toDoubleOrNull()
            if(duration==null || duration !in 1..1440 ||
                (km.isNotBlank() && (distance==null || distance !in 0.0..2000.0))) null
            else {
                base.put("elapsed",duration*60).put("meters",distance?.times(1000))
                if(combo) base.withSwimValues(swimMinutes,swimMeters) else base
            }
        }
        if(log==null) error=true
        else {
            log
                .put("fit",fit.takeIf {it>0}).put("knees",knees.takeIf {it>=0}).put("manual",true)
                .put("note",note)
            app.put("log:"+log.str("id"),log)
            close()
        }
    }
}

@Composable fun Morning(db:Data,app:TrainingApp,today:LocalDate,onSaved:()->Unit,manual:(String)->Unit) {
    val key="check:$today"
    val check=db[key] ?: JSONObject()
    val sessions=db.plan().onDay(today).map { db.resolveSession(it) }
    PageTitle("Morgenbericht")
    Note(today.format(fullDate))
    Block {
        if(sessions.isEmpty()) Text("Heute ist kein Training geplant.")
        sessions.forEach {
            Text(it.slot()+" · "+it.title())
            db.timing(it).label.takeIf(String::isNotBlank)?.let { hint -> Note(hint) }
        }
        val packing=db.plan().packingFor(sessions)
        if(packing.isNotEmpty()) { Head("Packliste");packing.forEach { Text("• $it") } }
    }
    db.unconfirmed(today).forEach { s ->
        Block {
            Text(s.dayLabel()+" · "+s.title()+" – hast du trainiert?")
            TextButton(onClick={manual(s.str("id"))}) { Text("Ja, nachtragen") }
            if(!s.swim()) TextButton(onClick={
                val log=newLog(s,LocalDate.parse(s.str("date"))).put("pending",true).put("elapsed",null).put("meters",null)
                app.put("log:"+log.str("id"),log)
            }) {Text("Ja, auf Messwerte warten")}
            TextButton(onClick={app.put("skip:"+s.str("id"),s)}) { Text("Ausgefallen") }
        }
    }
    var knees by rememberSaveable(key) { mutableStateOf(emptyMap<String,Int>()) }
    val runs=db.morningRuns(today)
    runs.forEach { log ->
        val id=log.str("id")
        key(id) {
            Block {
                Score("Knie nach "+log.title(),knees[id] ?: log.optInt("nextKnee",0)) { knees=knees+(id to it) }
            }
        }
    }
    Block {
        Head("Wie fühlst du dich?")
        var values by rememberSaveable(key) { mutableStateOf(emptyMap<String,Int>()) }
        listOf("Müdigkeit","Muskelkater","Motivation","Beschwerden").forEach { name ->
            Score(name,values[name] ?: check.optInt(name,-1)) { values=values+(name to it) }
        }
        val scope=rememberCoroutineScope()
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        if(failed) Notice("Tagescheck nicht gespeichert","Bitte versuche es erneut.")
        Primary(if(db.containsKey(key))"Tagescheck aktualisieren" else "Tagescheck speichern",enabled=!saving) {
            if(saving) return@Primary
            saving=true
            failed=false
            scope.launch {
                try {
                    app.saveMorning(today,values,runs.associate { it.str("id") to knees[it.str("id")] })
                } catch(e:CancellationException) {
                    throw e
                } catch(_:Exception) {
                    saving=false
                    failed=true
                    return@launch
                }
                onSaved()
            }
        }
    }
}

@Composable fun Stats(db:Data,skipped:(JSONObject)->Unit,open:(String)->Unit) {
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
        val unknown=week.filter { it.manualSwim() && (!it.has("elapsed") || !it.has("meters")) }
        val totalTime=if(week.isNotEmpty() && week.none { it.has("elapsed") }) "–" else (times.sum()/60).toString()
        val totalKm=if(week.isNotEmpty() && week.none { it.has("meters") }) "–" else "%.1f".format(week.sumOf { it.optDouble("meters",0.0) }/1000)
        Text("$totalTime min · $totalKm km")
        if(unknown.isNotEmpty()) Note("Summen enthalten nur eingetragene Zeiten und Strecken.")
        times.forEachIndexed { i,t ->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(start.plusDays(i.toLong()).format(DateTimeFormatter.ofPattern("EE",Locale.GERMAN)),Modifier.width(38.dp))
                LinearProgressIndicator(progress={t.toFloat()/times.max().coerceAtLeast(1)},modifier=Modifier.weight(1f))
                val missing=unknown.any { !it.has("elapsed") && it.str("date")==start.plusDays(i.toLong()).toString() }
                Text(if(t==0L && missing) "  –" else "  "+(t/60)+" min",fontSize=13.sp)
            }
        }
    }
    if(week.any { it.bars().size>1 }) Block {
        Head("Zeit je Sportart")
        week.flatMap { it.statsParts() }.groupBy { it.str("sport") }.forEach { (name,list) ->
            Text(name+" · "+if(list.none { it.has("elapsed") }) "–" else clock(list.sumOf { it.optLong("elapsed") }))
        }
    }
    Head("Verlauf")
    val history=remember(db,mode) { db.historyRows(logs,includeSkipped=mode!=2) }
    if(logs.isNotEmpty()) Note("Zum Bearbeiten oder Löschen eine Aktivität antippen.")
    if(history.isEmpty()) Note("Noch keine passenden Aktivitäten.")
    history.forEach { row ->
        val s=row.entry
        SportRow(s.str("sport"),s.title(),s.str("date")+" · "+row.result.label,mark=row.result.mark,bars=s.bars()) {
            if(row.result.mark==DayMark.SKIPPED) skipped(s) else open("log:"+s.str("id"))
        }
    }
}
