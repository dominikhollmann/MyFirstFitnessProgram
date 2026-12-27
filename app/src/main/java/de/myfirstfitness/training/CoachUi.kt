package de.myfirstfitness.training

import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ScrollState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.work.WorkManager
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.*
import java.util.Locale

@Composable internal fun CoachScreen(db:Data,app:TrainingApp,scroll:ScrollState,question:String,write:(String)->Unit,
                                    clarify:()->Unit,accepted:()->Unit) {
    val api=app.coach
    val paired by api.paired.collectAsState()
    val busy by api.busy.collectAsState()
    val error by api.error.collectAsState()
    var settings by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableIntStateOf(4) }
    val messages=db.messages()
    val pending=db.unconfirmed(LocalDate.now())
    LaunchedEffect(settings,messages.lastOrNull()?.optLong("stamp"),error) {
        withFrameNanos { }
        if(settings || error.isNotEmpty()) scroll.scrollTo(0)
        else if(paired && messages.isNotEmpty()) scroll.scrollTo(scroll.maxValue)
    }
    LaunchedEffect(Unit) {
        app.journal.remove("coachNotice")
        if(paired && !busy) api.refresh()
    }
    Row(verticalAlignment=Alignment.CenterVertically) {
        PageTitle("Coach")
        Spacer(Modifier.weight(1f))
        TextButton(onClick={settings=!settings}) {Text(if(settings)"Zurück" else "Sportprofil & Einstellungen")}
    }
    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(error.isNotBlank()) Notice("Coach",error)
    if(settings) {
        ProfileEditor(db,app)
        if(paired) {
            WeekSettings(db,app)
            TextButton(enabled=!busy,onClick={app.scope.launch { api.disconnect() }}) {Text("Gerät trennen")}
        }
        return
    }
    if(!paired) {
        ConnectCoach(app,busy,db["coachSettings"])
        return
    }
    db["coachBudget"]?.let { Budget(it) }
    if(messages.isEmpty()) Note("Was möchtest du an deinem Training ändern? Dein Plan bleibt aktiv, bis du einen Vorschlag übernimmst.")
    if(!db.containsKey("profile")) TextButton(onClick={settings=true}) { Text("Sportprofil ergänzen ›") }
    if(pending.isNotEmpty()) TextButton(onClick=clarify) {Text("Offene Aufzeichnungen klären (${pending.size}) ›")}
    if(messages.size>amount) TextButton(onClick={amount+=10}) {Text("Ältere Nachrichten anzeigen")}
    messages.takeLast(amount).forEach { m ->
        Block {
            Text(if(m.str("kind")=="week") "Wochenrückblick" else m.str("question"),
                color=LocalBrand.current.accent,style=MaterialTheme.typography.titleMedium)
            Text(m.str("message"))
        }
    }
    val draftKey=if(db.containsKey("coachDraft")) "coachDraft" else "coachWeekDraft"
    if(db.containsKey("coachDraft") && db.containsKey("coachWeekDraft")) {
        Note("Ein zweiter Wochenvorschlag wartet. Sobald du den aktuellen Entwurf abschließt, wird er angezeigt.")
    }
    val draft=db[draftKey]
    if(draft!=null) key(draft.str("id")) {
        Draft(db,app,draftKey,draft,busy,accepted)
    }
    val actions=buildList {
        add("Woche umplanen")
        if(db.plan().onDay(LocalDate.now()).isNotEmpty()) {
            add("Heute weniger Zeit")
            add("Training fällt aus")
        }
        if(db.logs().isNotEmpty()) {
            add("Training war zu schwer")
            add("Training war zu leicht")
            add("Fortschritt auswerten")
        }
        add("Wiedereinstieg planen")
        add("Neues Trainingsziel festlegen")
    }
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        actions.forEach { action -> AssistChip(onClick={write(when(action) {
            "Heute weniger Zeit" -> "Heute habe ich nur noch … Minuten Zeit."
            "Training fällt aus" -> "Diese Einheit fällt aus: "
            "Neues Trainingsziel festlegen" -> "Mein neues Ziel ist "
            else -> action
        })},label={Text(action)}) }
    }
    OutlinedTextField(question,{if(it.length<=4000) write(it)},modifier=Modifier.fillMaxWidth(),
        label={Text("Nachricht an den Coach")},maxLines=6,enabled=!busy)
    val blocked=pending.isNotEmpty() && question.contains("Wiedereinstieg",true)
    if(blocked) Note("Bitte kläre vor dem Wiedereinstieg die offenen Aufzeichnungen.")
    val latest by rememberUpdatedState(question)
    val send={
        val request=question.trim()
        val kind=if(draft!=null || Regex("plan|woche|ziel|einstieg",RegexOption.IGNORE_CASE).containsMatchIn(request)) "plan" else "chat"
        app.scope.launch {
            if(api.send(request,kind) && latest.trim()==request) write("")
        }
    }
    val enabled=!busy && !blocked && question.isNotBlank()
    if(draft==null) Primary("Senden",enabled) {send()}
    else OutlinedButton(onClick={send()},enabled=enabled,shape=ControlShape,modifier=Modifier.fillMaxWidth()) {Text("Mit Coach besprechen")}
}

@Composable private fun ConnectCoach(app:TrainingApp,busy:Boolean,settings:JSONObject?) {
    var address by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val time=settings?.str("time")?.takeIf { it.isNotBlank() } ?: "19:00"
    var auto by rememberSaveable(settings?.toString()) { mutableStateOf(settings==null || settings.str("time").isNotBlank()) }
    val notify=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val scope=rememberCoroutineScope()
    Block {
        Head("Privaten Coach verbinden")
        Note("Dein Dienst und OpenAI erhalten bei Anfragen dein Profil, Plan, Aktivitäten, Bewertungen, Tageschecks, Knieverlauf und freie Notizen. GPS-Daten werden herausgefiltert. Freitext kann persönliche Angaben enthalten. OpenAI kann Daten zur Missbrauchskontrolle bis zu 30 Tage aufbewahren.")
        Note("Nur die Adresse deines eigenen Cloudflare-Dienstes verwenden. Gib hier niemals deinen OpenAI-Schlüssel ein.")
        OutlinedTextField(address,{address=it.trim()},label={Text("https://…workers.dev")},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(code,{code=it.trim()},label={Text("Einmaliger Einrichtungscode")},singleLine=true,
            visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
        Row(verticalAlignment=Alignment.CenterVertically) {
            Checkbox(auto,{auto=it})
            Text("Sonntags um $time Uhr automatisch auswerten")
        }
        Note("Gemeinsames KI-Budget für Chat und Wochenplanung · 3 US-Dollar pro Monat")
        Primary("Verbinden",!busy && runCatching { coachOrigin(address) }.isSuccess &&
                code.matches(Regex("[A-Za-z0-9_-]{32,128}")) && !code.startsWith("sk-")) {
            scope.launch {
                if(app.coach.pair(address,code)) {
                    code=""
                    if(auto) {
                        app.put("coachSettings",JSONObject().put("time",time))
                        if(Build.VERSION.SDK_INT>=33) notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else app.put("coachSettings",JSONObject())
                }
            }
        }
    }
}

@Composable internal fun ProfileEditor(db:Data,app:TrainingApp) {
    val ctx=LocalContext.current
    val values=remember { mutableStateMapOf<String,String>().apply {
        profileFields.forEach { put(it,db["profile"]?.str(it).orEmpty()) }
    } }
    var status by remember { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    val loadProfile=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            status=runCatching {
            val text=withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use {
                val buf=CharArray(16001)
                var n=0
                while(n<buf.size) {
                    val count=it.read(buf,n,buf.size-n)
                    if(count<0) break
                    n+=count
                }
                require(n in 1..16000)
                String(buf,0,n)
            } }
            val profile=JSONObject(text)
            require(profileFields.any { profile.has(it) })
            profileFields.forEach { values[it]=profile.str(it).take(1200) }
            "Entwurf geladen. Bitte prüfen und speichern."
        }.getOrDefault("Profil konnte nicht geladen werden.")
        }
    }
    Block {
        Head("Dein Sportprofil")
        Note("Du bestimmst, was der Coach dauerhaft berücksichtigen soll. Eingaben werden erst nach dem Speichern berücksichtigt.")
        TextButton(onClick={loadProfile.launch(arrayOf("application/json","text/*"))}) {Text("Profilentwurf laden")}
        profileFields.forEach { field ->
            OutlinedTextField(values[field].orEmpty(),{if(it.length<=1200){values[field]=it;status=""}},
                label={Text(field)},modifier=Modifier.fillMaxWidth())
        }
        if(status.isNotEmpty()) Note(status)
        Primary("Profil speichern") {
            app.put("profile",JSONObject(values.toMap()))
            status="Profil gespeichert."
        }
    }
}

@Composable private fun WeekSettings(db:Data,app:TrainingApp) {
    val context=LocalContext.current
    val picker=LocalBrand.current.picker
    val time=db["coachSettings"]?.str("time").orEmpty()
    val notify=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Block {
        Head("Wochenrückblick")
        Note("Sonntags · "+time.ifBlank { "Deaktiviert" })
        TextButton(onClick={
            val t=LocalTime.parse(time.ifBlank { "19:00" })
            TimePickerDialog(context,picker,{_,h,m->
                app.put("coachSettings",JSONObject().put("time",LocalTime.of(h,m).toString()))
                if(Build.VERSION.SDK_INT>=33) notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            },t.hour,t.minute,true).show()
        }) {Text(if(time.isBlank()) "Aktivieren" else "Uhrzeit ändern")}
        if(time.isNotBlank()) TextButton(onClick={
            app.put("coachSettings",JSONObject())
            WorkManager.getInstance(context).cancelAllWorkByTag("coach-week")
        }) {Text("Deaktivieren")}
    }
}

@Composable private fun Budget(b:JSONObject) {
    fun money(key:String)=String.format(Locale.GERMANY,"%.2f $",b.optLong(key)/1e9)
    Block {
        Text("KI-Budget · "+b.str("period"),style=MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(progress={1f-b.optLong("remaining").toFloat()/b.optLong("limit",1).coerceAtLeast(1)},
            modifier=Modifier.fillMaxWidth())
        Note(money("spent")+" von "+money("limit")+" · "+money("remaining")+" verfügbar")
        if(b.optLong("held")>0) Note(money("held")+" reserviert")
    }
}

@Composable private fun Draft(db:Data,app:TrainingApp,key:String,draft:JSONObject,busy:Boolean,accepted:()->Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val raw=draft.str("raw")
    val proposal=remember(raw,db.plan().str("proposalId")) { runCatching { readPlan(raw,db.plan()) }.getOrNull() }
    if(proposal==null) Notice("Vorschlag veraltet","Der aktive Plan hat sich geändert. Bitte neu anfragen.")
    else {
        TextButton(onClick={expanded=!expanded}) { Text(if(expanded)"Vorschlag ausblenden" else "Planvorschlag prüfen ›") }
        if(expanded) {
            Changes(db.plan(),proposal)
            if(error.isNotBlank()) Notice("Übernahme fehlgeschlagen",error)
            Primary("Änderungen übernehmen",!busy) {
                app.scope.launch {
                    runCatching { app.accept(raw,key) }.onSuccess {accepted()}
                        .onFailure {error="Plan oder Aufzeichnungen haben sich geändert. Bitte neu anfragen."}
                }
            }
        }
    }
    OutlinedButton(onClick={app.scope.launch {app.journal.remove(key)}},enabled=!busy,
        shape=ControlShape,modifier=Modifier.fillMaxWidth()) {Text("Vorschlag ablehnen")}
}
