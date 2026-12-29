package de.myfirstfitness.training

import android.app.DatePickerDialog
import android.content.Intent
import android.content.SharedPreferences
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter

@Composable internal fun rememberGarminSettings(app:TrainingApp):Map<String,*> {
    val prefs=app.garminPrefs()
    var state by remember { mutableStateOf(prefs.all.toMap()) }
    DisposableEffect(prefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { p,_->state=p.all.toMap() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

@Composable internal fun GarminKeyLink() {
    val context=LocalContext.current
    TextButton(onClick={
        val uri="https://connect.garmin.com/app/settings/personalApiToken".toUri()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
            .onFailure { Toast.makeText(context,"Garmin Connect konnte nicht geöffnet werden.",Toast.LENGTH_LONG).show() }
    }) { Text("API-Schlüssel bei Garmin erstellen ↗") }
}

@Composable internal fun GarminScreen(app:TrainingApp,db:Data) {
    val context=LocalContext.current
    val state=rememberGarminSettings(app)
    val connected=state.containsKey("secret")
    val invalid=state["invalid"]==true
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var from by remember(connected) { mutableStateOf((state["from"] as? String)?.let { LocalDate.parse(it) } ?: LocalDate.now().minusDays(29)) }
    val picker=LocalBrand.current.picker
    val fmt=DateTimeFormatter.ofPattern("dd.MM.yyyy")
    PageTitle("Garmin Connect")
    Block {
        Note("Schwimmen, Laufen und Radfahren werden übernommen. „Sonstige“ zählt immer als Bouldern.")
        if(!connected || invalid) {
            if(invalid) Notice("Garmin-Zugriff unterbrochen","Der API-Schlüssel ist abgelaufen oder ungültig. Erstelle einen neuen und füge ihn hier ein.")
            else Head("Noch kein API-Schlüssel hinterlegt")
            GarminKeyLink()
            Note("Der Schlüssel bleibt verschlüsselt auf diesem Gerät und wird nur an Garmin gesendet.")
            OutlinedTextField(key,{key=it.trim();error=false},singleLine=true,label={Text("API-Schlüssel")},
                modifier=Modifier.fillMaxWidth(),visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
            if(!invalid) TextButton(onClick={
                DatePickerDialog(context,picker,{_,y,m,d->from=LocalDate.of(y,m+1,d)},
                    from.year,from.monthValue-1,from.dayOfMonth).apply { datePicker.maxDate=System.currentTimeMillis() }.show()
            }) { Text("Import ab "+from.format(fmt)+" ›") }
            if(invalid) Note("Deine Einstellungen bleiben erhalten. Nach dem Wechsel wird einmal abgeglichen.")
            else Note("Beim Öffnen und etwa alle zwei Stunden. Bei aktivem Google-Drive-Abgleich fließen Zusammenfassungen in die Trainingsdaten ein.")
            if(error) Text("Schlüssel konnte nicht gespeichert werden.",color=LocalBrand.current.error)
            Primary(if(invalid)"Schlüssel ersetzen" else "Verbinden und importieren",enabled=key.isNotBlank()) {
                runCatching { app.connectGarmin(key,from) }.onSuccess { key="" }.onFailure { error=true }
            }
        } else {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Automatisch abgleichen",Modifier.weight(1f))
                Switch(state["auto"]==true,{ app.garminAuto(it) })
            }
            Note("Import ab "+LocalDate.parse(state["from"] as String).format(fmt))
            (state["last"] as? Long)?.let {
                Note("Letzter Abgleich · "+Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm")))
            }
            Text(state["status"] as? String ?: "Bereit")
            Primary("Jetzt aktualisieren") { app.queueGarmin(true) }
        }
        if(connected) {
            TextButton(onClick={ app.disconnectGarmin() }) { Text("Verbindung trennen und Schlüssel entfernen") }
            Note("Gespeicherte Trainings bleiben erhalten.")
        }
    }
    val skipped=db.filterKeys { it.startsWith("garmin:") }.entries.filter { it.value.str("reason").isNotBlank() }
        .sortedByDescending { it.value.str("date") }
    if(skipped.isNotEmpty()) Block {
        Head("Nicht übernommen ("+skipped.size+")")
        skipped.forEach { (id,row) ->
            HorizontalDivider()
            Text(row.str("name").ifBlank { row.str("type") })
            Note(row.str("date")+" · "+row.str("type"))
            Text(row.str("reason"),color=LocalBrand.current.warning)
            if(row.str("reason")==REVIEW_GARMIN) {
                val start=Instant.ofEpochMilli(row.getLong("started")).atZone(ZoneId.systemDefault())
                Note(start.format(DateTimeFormatter.ofPattern("HH:mm"))+" Uhr · "+row.recordedTime())
                fun decide(separate:Boolean,mergeInto:String?=null) {
                    app.scope.launch {
                        app.db.withTransaction {
                            val current=app.journal.get(id)?.let { JSONObject(it) } ?: return@withTransaction
                            if(current.str("reason")!=REVIEW_GARMIN) return@withTransaction
                            current.put("reason",when {
                                mergeInto!=null -> "Zusammenführung vorgemerkt"
                                separate -> "Import vorgemerkt"
                                else -> ""
                            }).put("separate",separate).put("mergeInto",mergeInto)
                            app.journal.save(Entry(id,current.toString()))
                        }
                        if(separate || mergeInto!=null) app.queueGarmin(true)
                    }
                }
                if(connected && !invalid) {
                    val choices=db.mergeChoices(row)
                    if(choices.isNotEmpty()) {
                        Text("Gehören beide Aufzeichnungen zum selben Training?")
                        Note("Handyzeit und Strecke bleiben erhalten. Garmin ergänzt Messwerte im gemeinsamen Zeitraum. Bei älteren Trainings können Pausenzeiten abweichen.")
                        for(phone in choices) {
                            val block=phone.reviewBlock(row) ?: continue
                            val time=Instant.ofEpochMilli(block.start).atZone(ZoneId.systemDefault())
                            Text("Handy · "+phone.title())
                            Note(block.span.sport+" · "+time.format(DateTimeFormatter.ofPattern("HH:mm"))+" Uhr · "+
                                clock((block.span.to-block.span.from)/1000))
                            Button(onClick={decide(false,phone.getString("id"))},shape=ControlShape) { Text("Mit diesem Training zusammenführen") }
                        }
                    } else Note("Kein eindeutig überlappender Lauf- oder Radblock verfügbar. Prüfe Sportart und Zeiten im Kalender.")
                }
                TextButton(onClick={decide(false)}) { Text("Schon erfasst · ignorieren") }
                if(connected && !invalid) TextButton(onClick={decide(true)}) { Text("Als eigene Einheit importieren") }
            }
        }
    }
}
