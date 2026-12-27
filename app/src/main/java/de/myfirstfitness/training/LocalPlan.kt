package de.myfirstfitness.training

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.room.withTransaction
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.*

internal suspend fun TrainingApp.confirmChange(raw:String)=db.withTransaction {
    val data=journal.all().associate { it.key to JSONObject(it.data) }
    check(TrainingService.live.value==null && "active" !in data)
    val result=data.parseChange(raw,LocalDate.now())
    saveChange(data,result)
}

internal suspend fun TrainingApp.saveChange(data:Data,result:PlanChange) {
    val plan=result.plan
    val current=data.plan()
    if(current.has("proposalId")) journal.save(Entry("version:"+current.revision(),current.toString()))
    for(e in result.library) journal.save(Entry("exercise:"+e.str("exercise"),e.toString()))
    journal.save(Entry("version:"+plan.revision(),plan.toString()))
    journal.save(Entry("plan",plan.toString()))
}

@Composable internal fun LocalPlan(app:TrainingApp,db:Data,coach:()->Unit,accepted:()->Unit) {
    var raw by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PlanChange?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    var refs by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val today=LocalDate.now()
    val monday=today.with(DayOfWeek.MONDAY)
    val week=db.plan().items("sessions").filter { it.str("date") in monday.toString()..monday.plusDays(6).toString() }
    PageTitle("Trainingsplan")
    Block {
        db.plan().goalLabel(today)?.let { Head(it) }
        Head("Diese Woche")
        Text("${week.count { db.forSession(it.str("id"))!=null }} von ${week.size} Einheiten erfasst")
        week.groupBy { it.str("sport") }.forEach { (name,list) ->
            Note("$name · "+list.joinToString(" + ") { it.agendaDuration().ifBlank { "Termin" } })
        }
    }
    if(!show) DriveSection(app,db,coach)
    TextButton(onClick={show=!show}) { Text(if(show)"Vorschlag schließen" else "ChatGPT-Vorschlag prüfen  ›") }
    if(!show) return
    Block {
        SelectionContainer { Text("basis: "+db.plan().revision()) }
        TextButton(onClick={refs=!refs}) { Text(if(refs)"Einheiten ausblenden" else "Einheiten und IDs anzeigen") }
        if(refs) SelectionContainer {
            Text(db.plan().items("sessions").filter { it.str("date")>=today.toString() }
                .joinToString("\n") { it.str("date")+" · "+it.title()+" · "+it.str("id") }.ifEmpty { "Keine kommenden Einheiten" })
        }
        Note("Füge den JSON-Vorschlag im My-TrAIner-Format ein. Änderungen werden erst nach deiner Bestätigung gespeichert.")
        OutlinedTextField(raw,{ if(it.length<=500000) { raw=it;preview=null;status="" } else status="Vorschlag zu groß" },
            enabled=!busy,label={Text("Änderungsvorschlag")},maxLines=6,modifier=Modifier.fillMaxWidth())
        if(status.isNotEmpty()) Notice("Plan nicht übernommen",status)
        if(busy) LinearProgressIndicator()
        else if(preview==null) Primary("Änderungen prüfen") {
            busy=true
            val source=raw
            scope.launch {
                val result=withContext(Dispatchers.Default) { runCatching { db.parseChange(source,today) } }
                preview=result.getOrNull()
                status=if(preview!=null) "" else (result.exceptionOrNull() as? IllegalArgumentException)?.message
                    ?.takeUnless { it.startsWith("Failed requirement") } ?: "Format, Planstand, IDs und Ziele prüfen."
                busy=false
            }
        }
    }
    preview?.let { change ->
        val updated=db+change.library.associateBy { "exercise:"+it.str("exercise") }
        Changes(db.previewPlan(db.plan()),updated.previewPlan(change.plan))
        change.library.forEach { Block { Head(it.str("name")+if(it.optBoolean("archived")) " · Entfernen" else " · Bibliothek"); Guide(it) } }
        if(!busy) Primary("Vorschlag übernehmen") {
            busy=true
            scope.launch {
                try { app.confirmChange(raw); accepted() }
                catch(e:Exception) {
                    if(e is CancellationException) throw e
                    preview=null
                    status="Planstand geändert oder Training läuft. Bitte erneut prüfen."
                } finally { busy=false }
            }
        }
    }
}
