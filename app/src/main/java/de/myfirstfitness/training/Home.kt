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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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

private val navigation = listOf("Heute","Kalender","Coach","Statistik")
private val symbols = listOf(Icons.Rounded.DirectionsBike, Icons.Rounded.DirectionsRun,
    Icons.Rounded.Pool, Icons.Rounded.FitnessCenter, Icons.Rounded.SwapHoriz,
    Icons.Rounded.Landscape, Icons.Rounded.Hiking, Icons.Rounded.Sports)
val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d. MMMM",Locale.GERMAN)

@Composable fun Block(content: @Composable ColumnScope.()->Unit) {
    Surface(Modifier.fillMaxWidth(), shape=CardShape) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}
@Composable fun PageTitle(t:String) = Text(t,style=MaterialTheme.typography.headlineLarge)
@Composable fun Head(t:String) = Text(t,style=MaterialTheme.typography.titleLarge)
@Composable fun Note(t:String) = Text(t,style=MaterialTheme.typography.bodyMedium,color=LocalBrand.current.muted)
@Composable fun Primary(t:String, enabled:Boolean=true, onClick:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val accent=LocalBrand.current.accent
    val ring=Modifier.drawBehind {
        if(focused) {
            val outset=4.5.dp.toPx()
            drawRoundRect(accent,Offset(-outset,-outset),Size(size.width+2*outset,size.height+2*outset),
                CornerRadius(16.5.dp.toPx()),style=Stroke(3.dp.toPx()))
        }
    }
    Button(onClick,Modifier.fillMaxWidth().then(ring).heightIn(min=48.dp),
        interactionSource=source,enabled=enabled,shape=ControlShape) { Text(t) }
}

@Composable fun SportRow(sport:String, title:String, sub:String, value:String="", completed:Boolean=false, action:()->Unit) {
    val tint=LocalBrand.current.sport(sport)
    Surface(onClick=action,modifier=Modifier.fillMaxWidth(),shape=CardShape) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact=maxWidth<340.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale>1.3f
            Row(Modifier.fillMaxWidth().heightIn(min=66.dp).padding(start=12.dp,end=16.dp,top=10.dp,bottom=10.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(5.dp,40.dp).background(tint,RoundedCornerShape(3.dp)))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(title,style=MaterialTheme.typography.titleMedium,color=tint)
                    if(sub.isNotBlank()) Note(sub)
                    if(compact && value.isNotEmpty()) Text(value,style=MaterialTheme.typography.labelLarge)
                }
                if(completed) Icon(Icons.Rounded.CheckCircle,"Erledigt",tint=LocalBrand.current.accent)
                if(!compact && value.isNotEmpty()) Text(value,style=MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable fun TrainingHome(mode:Appearance,selectMode:(Appearance)->Unit) {
    val ctx=LocalContext.current
    val app=ctx.training()
    val update=rememberUpdate()
    val db by app.data.collectAsState()
    val live by TrainingService.live.collectAsState()
    val finished by TrainingService.finished.collectAsState()
    var imported by remember { mutableStateOf(false) }
    LaunchedEffect(imported) { if(imported) { delay(4000); imported=false } }
    var page by rememberSaveable { mutableStateOf("Heute") }
    var settingsOrigin by rememberSaveable { mutableStateOf("Heute") }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var selected by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    val screen = (ctx as MainActivity).launchScreen
    val launch by screen.collectAsState()
    LaunchedEffect(launch) {
        if(launch=="coach") page="Coach"
        if(launch=="morning") page="Morgenbericht"
        if(launch=="today") page="Heute"
        screen.value=null
    }
    LaunchedEffect(db.plan().toString(),db["reminders"]?.toString(),today) {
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
    var question by rememberSaveable { mutableStateOf("") }
    var offer by rememberSaveable { mutableStateOf("") }
    fun afterLog(log:JSONObject?) {
        page="Heute"
        val fit=log?.optInt("fit") ?: 0
        if(log!=null && (fit==1 || fit==5)) {
            offer=log.title()+" am "+log.dayLabel()+" war "+fitLabels[fit-1].lowercase()+". Bitte passe meinen Plan an."
        }
    }
    fun coach(prompt:String) {
        question=prompt
        page="Coach"
        if(app.coach.paired.value && !app.coach.busy.value) {
            question=""
            app.scope.launch { app.coach.send(prompt,"plan") }
        }
    }
    if(offer.isNotBlank()) AlertDialog(onDismissRequest={offer=""},title={Text("Plan anpassen?")},
        text={Text("Möchtest du die Belastung mit dem Coach besprechen?")},
        confirmButton={TextButton(onClick={coach(offer);offer=""}) {Text("Mit Coach besprechen")}},
        dismissButton={TextButton(onClick={offer=""}) {Text("Jetzt nicht")}})
    val review=db["coachSettings"]?.str("time").orEmpty()
    LaunchedEffect(review) { scheduleReview(ctx,review) }
    val active=live
    val backPage=when(page) {
        "Erinnerungen","Pulse","Backup" -> "Einstellungen"
        "Einstellungen" -> settingsOrigin
        else -> "Heute"
    }
    androidx.activity.compose.BackHandler(enabled=page!="Heute" || active!=null) {
        if(active==null) page=backPage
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
                    icon={Icon(listOf(Icons.Rounded.Home,Icons.Rounded.DateRange,Icons.Rounded.Forum,Icons.Rounded.BarChart)[index],null)},
                    label={Text(name)})
            }
        }
    }) { inset ->
        key(if(active!=null)"live" else page) {
            val scroll=rememberScrollState()
            Column(Modifier.padding(inset).fillMaxSize().imePadding().verticalScroll(scroll).padding(16.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if(active!=null) {
                    Active(active)
                    return@Column
                }
                if(page in navigation) BrandHeader { settingsOrigin=page; page="Einstellungen" }
                else TextButton(onClick={page=backPage}) { Text("‹  $backPage") }
                when(page) {
                    "Heute" -> {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Note(today.format(fullDate))
                                PageTitle("Heute")
                            }
                            db.plan().goalLabel(today)?.let { Text(it,Modifier.weight(1f,false),color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold) }
                        }
                        if(imported) Notice("Trainingsplan übernommen","Dein Tagesplan wurde aktualisiert.",MessageKind.Success)
                        db["coachNotice"]?.let { notice ->
                            TextButton(onClick={page="Coach"}) { Text(notice.str("text")+" ›") }
                        }
                        val streak=db.returnKey(today)
                        if(streak!=null && !db.containsKey(streak)) Block {
                            Head("Wiedereinstieg planen?")
                            Note("An zwei geplanten Tagen ist dein Training ausgefallen.")
                            TextButton(onClick={
                                app.put(streak,JSONObject())
                                coach("Plane meinen Wiedereinstieg nach den ausgefallenen Trainingstagen.")
                            }) { Text("Mit Coach planen") }
                            TextButton(onClick={app.put(streak,JSONObject())}) { Text("Jetzt nicht") }
                        } else if(db.unconfirmed(today).isNotEmpty()) {
                            TextButton(onClick={page="Morgenbericht"}) {Text("Offene Aufzeichnungen klären ›")}
                        }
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
                            Block {
                                val tint=LocalBrand.current.sport(next?.str("sport").orEmpty())
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(if(next!=null)"ALS NÄCHSTES  ·  "+next.slot() else "DEIN TAG",
                                        Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=tint)
                                    Icon(if(next==null) Icons.Rounded.Bolt else symbols[sports.indexOf(next.str("sport")).coerceAtLeast(0)],null,Modifier.size(28.dp),tint=tint)
                                }
                                Head(next?.title() ?: if(list.isEmpty())"Kein Training geplant" else "Keine offenen Einheiten")
                                if(next!=null) {
                                    Note(listOf(next.str("sport").takeUnless { it==next.title() },next.displayTarget()).filterNotNull().joinToString(" · "))
                                    db.timing(next).label.takeIf(String::isNotBlank)?.let { Text(it,color=LocalBrand.current.warning) }
                                }
                                Primary(if(next==null)"Freies Training" else if(next.hasSwim()) "Training ansehen" else "Training starten") {
                                    if(next==null)page="Frei" else if(next.hasSwim()) details(next) else begin(next)
                                }
                            }
                            if(next!=null) OutlinedButton(shape=ControlShape,onClick={page="Frei"},modifier=Modifier.fillMaxWidth()) { Text("+ Freies Training") }
                        }
                        if(list.isNotEmpty() || db.logs().any { it.str("date")==today.toString() }) Head("Tagesplan")
                        DayList(db,today,::details) { selected=it;page="Training" }
                        Block {
                            TextButton(onClick={page="Morgenbericht"}) { Text("Morgenbericht und Packliste  ›") }
                            TextButton(onClick={day=today.toString();selected="";page="Nachtragen"}) { Text("Einheit nachtragen  ›") }
                        }
                    }
                    "Frei" -> {
                        PageTitle("Freies Training")
                        Note("Wähle die Sportart. Bei Bedarf verbindet die App vor dem Start Pulssensor und GPS.")
                        val recent=db.logs().firstOrNull { it.str("sport") in liveSports }?.str("sport") ?: "Laufen"
                        Primary("$recent starten") { begin(JSONObject().put("sport",recent)) }
                        liveSports.filter { it!=recent }.forEach { sport ->
                            SportRow(sport,sport,"") { begin(JSONObject().put("sport",sport)) }
                        }
                    }
                    "Kalender" -> {
                        val date=LocalDate.parse(day)
                        val week=db.plan().weekOf(date)
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            PageTitle("Deine Woche")
                            Text(weekSummary(week),color=LocalBrand.current.muted)
                        }
                        week.forEach { session ->
                            SportRow(session.str("sport"),session.str("sport"),session.weekSubtitle(),session.displayTarget()) {
                                details(session)
                            }
                        }
                        Primary("Plan anpassen") { page="Coach" }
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
                            OutlinedButton(shape=ControlShape,onClick={selected="";page="Nachtragen"},modifier=Modifier.fillMaxWidth()) { Text("Einheit nachtragen") }
                        }
                    }
                    "Einheit" -> db.plan().items("sessions").find { it.str("id")==selected }?.let { s ->
                        PageTitle(s.title())
                        Note(s.dayLabel()+" · "+s.slot()+" · "+s.str("sport"))
                        db.timing(s).label.takeIf(String::isNotBlank)?.let { Note(it) }
                        if(s.hasSwim()) Note("Ohne Live-Aufzeichnung · "+s.targetLabel())
                        if(s.steps().isNotEmpty()) Block { s.steps().forEach { x ->
                            Text(x.str("name")+" · "+stepLabel(x))
                            if(!s.hasSwim() && x.has("low")) Note("Zielpuls "+x.str("low")+"–"+x.str("high"))
                        } }
                        if(s.hasSwim()) {
                            if(s.str("date")<=today.toString()) Primary("Als erledigt markieren") {
                                day=s.str("date"); page="Nachtragen"
                            }
                        } else {
                            Primary("Training starten") { begin(s) }
                            TextButton(onClick={page="Nachtragen";day=s.str("date")}) { Text("Nachtragen") }
                        }
                    }
                    "Coach" -> CoachScreen(db,app,scroll,question,{question=it},{page="Morgenbericht"}) {imported=true;page="Heute"}
                    "Einstellungen" -> Settings(mode,selectMode) { page=it }
                    "Erinnerungen" -> ReminderOptions(app,db)
                    "Pulse" -> PulseScreen(app,db)
                    "Backup" -> BackupScreen(app,db,mode)
                    "Training" -> db[selected]?.let { Feedback(it,app,db,::afterLog) }
                    "Nachtragen" -> Manual(db,app,day,selected,::afterLog)
                    "Morgenbericht" -> Morning(db,app,today) { id ->
                        selected=id
                        day=db.plan().items("sessions").first { it.str("id")==id }.str("date")
                        page="Nachtragen"
                    }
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
    sessions.forEach { s ->
        val activity=db.forSession(s.str("id"))
        val result=activity?.let { db.dayResult(it) }
        val sub=result?.label ?: run {
            val skipped=db.containsKey("skip:"+s.str("id"))
            listOf(s.slot(),s.displayTarget(),if(skipped) "Ausgefallen" else "Geplant",
                if(skipped) "" else db.timing(s).label).filter(String::isNotBlank).joinToString(" · ")
        }
        SportRow(s.str("sport"),s.title(),sub,completed=result?.completed==true) {
            if(activity!=null) log("log:"+activity.str("id")) else details(s)
        }
    }
    logs.forEach { s ->
        val result=db.dayResult(s)
        SportRow(s.str("sport"),s.title(),result.label,completed=result.completed) {
            log("log:"+s.str("id"))
        }
    }
}
