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
import androidx.compose.ui.graphics.vector.ImageVector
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

private val navigation = listOf("Heute","Kalender","Plan","Statistik")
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
@Composable fun Primary(t:String, enabled:Boolean=true, icon:ImageVector?=null, onClick:()->Unit) {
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
        interactionSource=source,enabled=enabled,shape=ControlShape) {
        if(icon!=null) {
            Icon(icon,null)
            Spacer(Modifier.width(8.dp))
        }
        Text(t)
    }
}

@Composable private fun HomeAction(icon:ImageVector,label:String,action:()->Unit) {
    TextButton(onClick=action,modifier=Modifier.fillMaxWidth(),shape=ControlShape) {
        Icon(icon,null)
        Spacer(Modifier.width(12.dp))
        Text(label,Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight,null)
    }
}

@Composable internal fun SportRow(sport:String, title:String, sub:String, value:String="", mark:DayMark?=null, bars:List<String> = listOf(sport), action:()->Unit) {
    val tint=LocalBrand.current.sport(bars.first())
    Surface(onClick=action,modifier=Modifier.fillMaxWidth(),shape=CardShape) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact=maxWidth<288.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale>1.3f
            Row(Modifier.fillMaxWidth().heightIn(min=66.dp).padding(start=12.dp,end=16.dp,top=10.dp,bottom=10.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                    bars.forEach { Box(Modifier.size(5.dp,40.dp).background(LocalBrand.current.sport(it),RoundedCornerShape(3.dp))) }
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(title,style=MaterialTheme.typography.titleMedium,color=tint)
                    if(sub.isNotBlank()) Note(sub)
                    if(compact && value.isNotEmpty()) Text(value,style=MaterialTheme.typography.labelLarge)
                }
                when(mark) {
                    DayMark.COMPLETE -> Icon(Icons.Rounded.CheckCircle,"Erledigt",tint=LocalBrand.current.accent)
                    DayMark.PARTIAL -> Icon(Icons.Rounded.Contrast,null,tint=LocalBrand.current.warning)
                    DayMark.SKIPPED -> Icon(Icons.Rounded.Cancel,null,tint=LocalBrand.current.error)
                    null -> Unit
                }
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
    var detailOrigin by rememberSaveable { mutableStateOf("Heute") }
    var settingsOrigin by rememberSaveable { mutableStateOf("Heute") }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var selected by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<JSONObject?>(null) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    val agendaPages=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val screen = (ctx as MainActivity).launchScreen
    val launch by screen.collectAsState()
    LaunchedEffect(launch) {
        if(launch!=null) detailOrigin="Heute"
        if(launch=="coach") page=if(app.driveEnabled()) "Plan" else "Coach"
        if(launch=="morning") page="Morgenbericht"
        if(launch=="today") page="Heute"
        screen.value=null
    }
    LaunchedEffect(db.plan().toString(),db["reminders"]?.toString(),today) {
        withContext(Dispatchers.IO) { schedule(ctx,db.plan(),db["reminders"] ?: JSONObject()) }
    }
    LaunchedEffect(Unit) { while(true) { today=LocalDate.now(); delay(30000) } }
    val permissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        detailOrigin="Heute"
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
        val s=if(session.has("started")) session else newLog(db.resolveSession(session))
        val active=db["active"]
        if(active!=null && s.str("id")!=active.str("id")) {
            android.widget.Toast.makeText(ctx,"Offene Einheit zuerst abschließen",android.widget.Toast.LENGTH_LONG).show()
            page="Heute"
            return
        }
        pending=s
        val requested=mutableListOf<String>()
        if(android.os.Build.VERSION.SDK_INT>=33) requested.add(android.Manifest.permission.POST_NOTIFICATIONS)
        if(s.str("sport") in listOf("Laufen","Radfahren","Wandern") || s.steps().any { it.has("meters") || it.str("sport") in listOf("Laufen","Radfahren","Wandern") }) {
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
        page=detailOrigin
        detailOrigin="Heute"
        val fit=log?.optInt("fit") ?: 0
        if(log!=null && (fit==1 || fit==5)) {
            offer=log.title()+" am "+log.dayLabel()+" war "+fitLabels[fit-1].lowercase()+". Bitte passe meinen Plan an."
        }
    }
    fun coach(prompt:String) {
        if(app.driveEnabled()) { page="Plan";return }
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
        "Coach" -> "Plan"
        "Bibliothek" -> "Frei"
        "Erinnerungen","Pulse","Backup" -> "Einstellungen"
        "Einstellungen" -> settingsOrigin
        "Training","Einheit","Nachtragen" -> detailOrigin
        else -> "Heute"
    }
    androidx.activity.compose.BackHandler(enabled=page!="Heute" || active!=null) {
        if(active==null) { page=backPage; detailOrigin="Heute" }
    }
    fun details(s:JSONObject) {
        val log=db.forSession(s.str("id"))
        if(log!=null) { selected="log:"+log.str("id");page="Training" }
        else { selected=s.str("id");page="Einheit" }
    }
    Scaffold(bottomBar={
        if(active==null) NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
            navigation.forEachIndexed { index,name ->
                NavigationBarItem(selected=page==name,onClick={detailOrigin="Heute";page=name;day=today.toString()},
                    icon={Icon(listOf(Icons.Rounded.Home,Icons.Rounded.DateRange,Icons.Rounded.List,Icons.Rounded.BarChart)[index],null)},
                    label={Text(name)})
            }
        }
    }) { inset ->
        if(page=="Kalender" && active==null) {
            agendaPages.SaveableStateProvider("agenda") {
                Agenda(db,today,Modifier.padding(inset).fillMaxSize(),
                    settings={settingsOrigin=page;page="Einstellungen"},
                    coach={page=if(app.driveEnabled()) "Plan" else "Coach"},
                    add={date -> detailOrigin="Kalender";selected="";day=date.toString();page="Nachtragen"},
                    planned={detailOrigin="Kalender";details(it)},
                    recorded={detailOrigin="Kalender";selected="log:"+it.str("id");page="Training"})
            }
        } else key(if(active!=null)"live" else page) {
            val scroll=rememberScrollState()
            Column(Modifier.padding(inset).fillMaxSize().imePadding().verticalScroll(scroll).padding(16.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                if(active!=null) {
                    Active(active,db)
                    return@Column
                }
                if(page in navigation) BrandHeader { settingsOrigin=page; page="Einstellungen" }
                else TextButton(onClick={page=backPage;detailOrigin="Heute"}) { Text("‹  $backPage") }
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
                        if(!app.driveEnabled()) db["coachNotice"]?.let { notice ->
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
                                    Note(listOf(next.bars().joinToString(" → ").takeUnless { it==next.title() },if(next.bars().size>1) next.agendaDuration() else next.displayTarget()).filterNotNull().joinToString(" · "))
                                    db.timing(next).label.takeIf(String::isNotBlank)?.let { Text(it,color=LocalBrand.current.warning) }
                                }
                                Primary(if(next==null)"Freies Training" else if((next.hasSwim() || next.withSwim())) "Training ansehen" else "Training starten") {
                                    if(next==null)page="Frei" else if((next.hasSwim() || next.withSwim())) details(next) else begin(next)
                                }
                            }
                            if(next!=null) OutlinedButton(shape=ControlShape,onClick={page="Frei"},modifier=Modifier.fillMaxWidth()) { Text("+ Freies Training") }
                        }
                        if(list.isNotEmpty() || db.logs().any { it.str("date")==today.toString() }) Head("Tagesplan")
                        DayList(db,today,::details) { selected=it;page="Training" }
                        Block {
                            HomeAction(Icons.Rounded.WbTwilight,"Morgenbericht und Packliste") { page="Morgenbericht" }
                            HomeAction(Icons.Rounded.Add,"Einheit nachtragen") { day=today.toString();selected="";page="Nachtragen" }
                        }
                    }
                    "Frei" -> {
                        PageTitle("Freies Training")
                        Note("Wähle die Sportart. Bei Bedarf verbindet die App vor dem Start Pulssensor und GPS.")
                        liveSports.forEach { sport ->
                            SportRow(sport,sport,"") { begin(JSONObject().put("sport",sport)) }
                        }
                        TextButton(onClick={page="Bibliothek"}) { Text("Übungsbibliothek  ›") }
                    }
                    "Bibliothek" -> LibraryScreen(db) { begin(it) }
                    "Einheit" -> db.plan().items("sessions").find { it.str("id")==selected }?.let { raw ->
                        val s=db.resolveSession(raw)
                        PageTitle(s.title())
                        Note(s.dayLabel()+" · "+s.slot()+" · "+s.bars().joinToString(" → "))
                        db.timing(s).label.takeIf(String::isNotBlank)?.let { Note(it) }
                        if(s.hasSwim()) Note("Ohne Live-Aufzeichnung · "+s.targetLabel())
                        if(s.withSwim()) Block {
                            Head("Schwimmen · ohne Aufzeichnung")
                            Note("Starte den Wechsel erst nach dem Schwimmen. Zeit und Strecke kannst du am Ende ergänzen.")
                            s.items("swimBlock").forEach { x ->
                                Text(x.str("name")+" · "+stepLabel(x))
                                if(x.intensityLabel().isNotEmpty()) Note(x.intensityLabel())
                                Guide(x)
                            }
                        }
                        if(s.steps().isNotEmpty()) Block { s.steps().forEach { x ->
                            Text(x.str("name")+" · "+stepLabel(x))
                            Guide(x)
                            if(x.intensityLabel().isNotEmpty()) Note(x.intensityLabel())
                        } }
                        if(s.hasSwim()) {
                            if(s.str("date")<=today.toString()) Primary("Als erledigt markieren") {
                                day=s.str("date"); page="Nachtragen"
                            }
                        } else {
                            Primary(if(s.withSwim()) "Nach Schwimmen Wechsel starten" else "Training starten") { begin(s) }
                            TextButton(onClick={page="Nachtragen";day=s.str("date")}) { Text("Nachtragen") }
                        }
                    }
                    "Plan" -> LocalPlan(app,db,{page="Coach"}) {imported=true;page="Heute"}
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
                        Stats(db,skipped={detailOrigin="Statistik";details(it)}) {
                            detailOrigin="Statistik";selected=it;page="Training"
                        }
                        Primary("Einheit nachtragen",icon=Icons.Rounded.Add) {day=today.toString();selected="";page="Nachtragen"}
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
        val mark=if(result!=null) result.mark else db.unrecordedMark(s)
        val sub=result?.label ?: run {
            val skipped=mark==DayMark.SKIPPED
            listOf(s.slot(),s.displayTarget(),if(skipped) "Ausgefallen" else "Geplant",
                if(skipped) "" else db.timing(s).label).filter(String::isNotBlank).joinToString(" · ")
        }
        SportRow(s.str("sport"),s.title(),sub,mark=mark,bars=s.bars()) {
            if(activity!=null) log("log:"+activity.str("id")) else details(s)
        }
    }
    logs.forEach { s ->
        val result=db.dayResult(s)
        SportRow(s.str("sport"),s.title(),result.label,mark=result.mark,bars=s.bars()) {
            log("log:"+s.str("id"))
        }
    }
}
