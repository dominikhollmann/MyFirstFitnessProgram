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

private val navigation = listOf("Heute","Kalender","Statistik")
private val symbols = listOf(Icons.Rounded.DirectionsBike, Icons.Rounded.DirectionsRun,
    Icons.Rounded.Pool, Icons.Rounded.FitnessCenter, Icons.Rounded.SwapHoriz,
    Icons.Rounded.Landscape, Icons.Rounded.Hiking, Icons.Rounded.Sports)
private val hues = listOf(0xFF18A774,0xFFEE7737,0xFF2987DF,0xFF9964DE,0xFFDEA510,0xFF896457,0xFF368D82,0xFF6D82A0)
val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d. MMMM",Locale.GERMAN)
val accent = Color(0xFFA3F5BD)
val pine = Color(0xFF113B33)

@Composable fun Block(content: @Composable ColumnScope.()->Unit) {
    Surface(Modifier.fillMaxWidth(), shape=RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(9.dp),content=content)
    }
}
@Composable fun Head(t: String) = Text(t,fontSize=21.sp,fontWeight=FontWeight.Bold)
@Composable fun Note(t: String) = Text(t,fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
@Composable fun Primary(t: String, enabled:Boolean=true, onClick:()->Unit) {
    Button(onClick,Modifier.fillMaxWidth().heightIn(min=50.dp),enabled=enabled,shape=RoundedCornerShape(10.dp)) { Text(t) }
}
@Composable fun SportRow(sport:String, title:String, sub:String, action:()->Unit) {
    val index=sports.indexOf(sport).let { if(it<0) 7 else it }
    val tint=Color(hues[index])
    Row(Modifier.fillMaxWidth().clickable(onClick=action).heightIn(min=54.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Icon(symbols[index],null,Modifier.background(tint.copy(alpha=.12f),RoundedCornerShape(11.dp)).padding(9.dp),tint=tint)
        Column(Modifier.weight(1f)) { Text(title,fontWeight=FontWeight.SemiBold); if(sub.isNotBlank()) Note(sub) }
        Icon(Icons.Rounded.ChevronRight,null)
    }
}

@Composable fun TrainingHome() {
    val ctx=LocalContext.current
    val app=ctx.training()
    val update=rememberUpdate()
    val db by app.data.collectAsState()
    val live by TrainingService.live.collectAsState()
    val finished by TrainingService.finished.collectAsState()
    var imported by remember { mutableStateOf(false) }
    LaunchedEffect(imported) { if(imported) { delay(4000); imported=false } }
    var page by rememberSaveable { mutableStateOf("Heute") }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var selected by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    val screen = (ctx as MainActivity).launchScreen
    val launch by screen.collectAsState()
    LaunchedEffect(launch) {
        if(launch=="morning") page="Morgenbericht"
        if(launch=="today") page="Heute"
        screen.value=null
    }
    LaunchedEffect(db.plan().str("proposalId"),db["reminders"]?.toString(),today) {
        withContext(Dispatchers.IO) { schedule(ctx,db.plan(),db["reminders"] ?: JSONObject()) }
    }
    LaunchedEffect(Unit) { while(true) { today=LocalDate.now(); delay(30000) } }
    val permissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        page="Heute"
        pending?.let { TrainingService.send(ctx,"start",it.toString()) }
        pending=null
    }
    var early by remember { mutableStateOf<JSONObject?>(null) }
    fun begin(session: JSONObject, confirmed:Boolean=false) {
        if (!confirmed && !session.has("started") && db.timing(session).waitRecommended) {
            early=session
            return
        }
        if(pending!=null || TrainingService.live.value!=null) return
        val s=if(session.has("started")) session else newLog(session)
        val active=db["active"]
        if(active!=null && s.str("id")!=active.str("id")) {
            android.widget.Toast.makeText(ctx,"Offene Einheit zuerst abschließen",android.widget.Toast.LENGTH_LONG).show()
            page="Heute"
            return
        }
        pending=s
        val requested=mutableListOf<String>()
        if(android.os.Build.VERSION.SDK_INT>=33) requested.add(android.Manifest.permission.POST_NOTIFICATIONS)
        if(s.str("sport") in listOf("Laufen","Radfahren","Wandern") || s.steps().any { it.str("sport") in listOf("Laufen","Radfahren") }) {
            requested.add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            requested.add(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }
        permissions.launch(requested.toTypedArray())
    }
    early?.let { session ->
        AlertDialog(onDismissRequest={early=null},title={Text("Schon starten?")},
            text={Text(db.timing(session).label)},
            confirmButton={TextButton(onClick={early=null;begin(session,true)}) {Text("Trotzdem starten")}},
            dismissButton={TextButton(onClick={early=null}) {Text("Zurück")}})
    }
    LaunchedEffect(finished,db) {
        finished?.let { if(db.containsKey(it)) {
            selected=it; page="Training"; TrainingService.finished.value=null
        } }
    }
    val active=live
    androidx.activity.compose.BackHandler(enabled=page!="Heute" || active!=null) {
        if(active==null) page="Heute"
    }
    fun details(s:JSONObject) {
        val log=db.forSession(s.str("id"))
        if(log!=null) { selected="log:"+log.str("id");page="Training" }
        else { selected=s.str("id");page="Einheit" }
    }
    Scaffold(bottomBar={
        if(active==null) NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
            navigation.forEachIndexed { index,name ->
                NavigationBarItem(selected=page==name,onClick={page=name;day=today.toString()},
                    icon={Icon(listOf(Icons.Rounded.Home,Icons.Rounded.DateRange,Icons.Rounded.BarChart)[index],null)},
                    label={Text(name)})
            }
        }
    }) { inset ->
        key(if(active!=null)"live" else page) {
            Column(Modifier.padding(inset).fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement=Arrangement.spacedBy(13.dp)) {
                if(active!=null) {
                    Active(active)
                    return@Column
                }
                if(page !in navigation) TextButton(onClick={page="Heute"}) { Text("‹  Heute") }
                when(page) {
                    "Heute" -> {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Note(today.format(fullDate))
                                Text("Heute",fontSize=30.sp,fontWeight=FontWeight.Bold)
                            }
                            db.plan().goalLabel(today)?.let { Text(it,Modifier.weight(1f,false),color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold) }
                            IconButton(onClick={page="Austausch"}) { Icon(Icons.Rounded.Sync,"Plan und Datenaustausch") }
                        }
                        if(imported) Notice("Trainingsplan übernommen","Dein Tagesplan wurde aktualisiert.",MessageKind.Success)
                        val list=db.plan().onDay(today)
                        val open=list.filter { db.forSession(it.str("id"))==null && db["skip:"+it.str("id")]==null }
                        val next=open.firstOrNull { !db.timing(it).waitRecommended } ?: open.firstOrNull()
                        val old=db["active"]
                        if (old == null && pending == null && update != null) UpdateNotice(update)
                        if(old!=null) {
                            Block {
                                Head("Offene Aufzeichnung")
                                Note(old.title()+" · "+clock(old.optLong("elapsed")))
                                Primary("Wieder öffnen") { begin(old.copyJson().put("paused",true)) }
                            }
                        } else {
                            Surface(color=pine,contentColor=Color.White,shape=RoundedCornerShape(10.dp)) {
                                Column(Modifier.fillMaxWidth().padding(19.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                        Text(if(next!=null)"ALS NÄCHSTES  ·  "+next.slot() else "DEIN TAG",
                                            Modifier.weight(1f),fontSize=12.sp,color=accent,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
                                        Icon(if(next==null) Icons.Rounded.Bolt else symbols[sports.indexOf(next.str("sport")).coerceAtLeast(0)],null,Modifier.size(33.dp),tint=accent)
                                    }
                                    Text(next?.title() ?: if(list.isEmpty())"Kein Training geplant" else "Keine offenen Einheiten",
                                        fontWeight=FontWeight.Bold,fontSize=25.sp)
                                    if(next!=null) Text(next.str("sport")+" · "+next.targetLabel())
                                    if(next!=null) db.timing(next).label.takeIf(String::isNotBlank)?.let { Text(it,color=accent) }
                                    Button(onClick={if(next==null)page="Frei" else begin(next)},Modifier.fillMaxWidth().heightIn(min=50.dp),
                                        colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=pine),shape=RoundedCornerShape(12.dp)) {
                                        Icon(Icons.Rounded.PlayArrow,null);Text(if(next==null)"Freies Training" else "Training starten")
                                    }
                                }
                            }
                            if(next!=null) OutlinedButton(onClick={page="Frei"},modifier=Modifier.fillMaxWidth()) { Text("+ Freies Training") }
                        }
                        if(list.isNotEmpty()) Head("Tagesplan")
                        DayList(db,today,::details) { selected=it;page="Training" }
                        Block {
                            TextButton(onClick={page="Morgenbericht"}) { Text("Morgenbericht und Packliste  ›") }
                            TextButton(onClick={day=today.toString();selected="";page="Nachtragen"}) { Text("Einheit nachtragen  ›") }
                            TextButton(onClick={page="Austausch"}) { Text("Plan und Datenaustausch  ›") }
                        }
                    }
                    "Frei" -> {
                        Head("Freies Training")
                        Note("Mit der Auswahl beginnt die Aufzeichnung.")
                        val recent=db.logs().firstOrNull { it.str("sport") in sports && it.str("sport")!="Wechsel" }?.str("sport") ?: "Laufen"
                        Primary("$recent starten") { begin(JSONObject().put("sport",recent)) }
                        Block { sports.filter { it!="Wechsel" && it!=recent }.forEach { sport ->
                            SportRow(sport,sport,"") { begin(JSONObject().put("sport",sport)) }
                        } }
                    }
                    "Kalender" -> {
                        val date=LocalDate.parse(day)
                        Head("Kalender")
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            IconButton(onClick={day=date.minusWeeks(1).toString()}) { Icon(Icons.Rounded.ChevronLeft,"Vorige Woche") }
                            Text(date.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.GERMAN)),Modifier.weight(1f))
                            IconButton(onClick={day=date.plusWeeks(1).toString()}) { Icon(Icons.Rounded.ChevronRight,"Nächste Woche") }
                        }
                        Row {
                            repeat(7) { i ->
                                val d=date.minusDays(date.dayOfWeek.value.toLong()-1).plusDays(i.toLong())
                                val has=db.plan().onDay(d).isNotEmpty() || db.logs().any { it.str("date")==d.toString() }
                                val bg=if(d==date) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                                Surface(onClick={day=d.toString()},color=bg,modifier=Modifier.weight(1f).padding(1.dp),shape=RoundedCornerShape(12.dp)) {
                                    Column(Modifier.padding(vertical=8.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                                        Text(listOf("Mo","Di","Mi","Do","Fr","Sa","So")[i],fontSize=12.sp)
                                        Text(d.dayOfMonth.toString(),fontWeight=FontWeight.Bold)
                                        Text(if(has)"•" else " ",fontSize=11.sp)
                                    }
                                }
                            }
                        }
                        Head(date.format(fullDate))
                        DayList(db,date,::details) {selected=it;page="Training"}
                        if(!date.isAfter(today)) {
                            Primary("Einheit nachtragen") { selected="";page="Nachtragen" }
                            TextButton(onClick={page="Austausch"}) { Text("Plan importieren") }
                        } else Primary("Plan importieren") { page="Austausch" }
                    }
                    "Einheit" -> db.plan().items("sessions").find { it.str("id")==selected }?.let { s ->
                        Head(s.title())
                        Note(s.dayLabel()+" · "+s.slot()+" · "+s.str("sport"))
                        db.timing(s).label.takeIf(String::isNotBlank)?.let { Note(it) }
                        Block { s.steps().forEach { x ->
                            Text(x.str("name")+" · "+stepLabel(x))
                            if(x.has("low")) Note("Zielpuls "+x.str("low")+"–"+x.str("high"))
                        } }
                        Primary("Training starten") { begin(s) }
                        TextButton(onClick={page="Nachtragen";day=s.str("date")}) { Text("Nachtragen") }
                    }
                    "Austausch" -> Exchange(db,app) {imported=true;page="Heute"}
                    "Training" -> db[selected]?.let { Feedback(it,app,db) {page="Heute"} }
                    "Nachtragen" -> Manual(db,app,day,selected) {page="Heute"}
                    "Morgenbericht" -> Morning(db,app,today) { selected=it;day=today.minusDays(1).toString();page="Nachtragen" }
                    "Statistik" -> {
                        Stats(db) {selected=it;page="Training"}
                        Primary("Einheit nachtragen") {day=today.toString();selected="";page="Nachtragen"}
                    }
                }
            }
        }
    }
}

@Composable private fun DayList(db:Data,day:LocalDate,details:(JSONObject)->Unit,log:(String)->Unit) {
    val sessions=db.plan().onDay(day)
    val ids=sessions.map { it.str("id") }
    val logs=db.logs().filter { it.str("date")==day.toString() && it.str("planId") !in ids }
    if(sessions.isEmpty() && logs.isEmpty()) return
    Block {
        sessions.forEach { s ->
            val activity=db.forSession(s.str("id"))
            val status=when {
                activity!=null -> db.status(activity)
                db.containsKey("skip:"+s.str("id")) -> "Ausgefallen"
                else -> "Geplant"
            }
            SportRow(s.str("sport"),s.title(),listOf(s.slot(),s.targetLabel(),status,if(activity==null)db.timing(s).label else "").filter(String::isNotBlank).joinToString(" · ")) { if(activity!=null) log("log:"+activity.str("id")) else details(s) }
        }
        logs.forEach { s -> SportRow(s.str("sport"),s.title(),"✓ "+clock(s.optLong("elapsed"))) {log("log:"+s.str("id"))} }
    }
}
