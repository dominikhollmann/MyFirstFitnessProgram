package de.myfirstfitness.training

import android.app.DatePickerDialog
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter

@Composable internal fun GarminScreen(app:TrainingApp,db:Data) {
    val context=LocalContext.current
    val prefs=app.garminPrefs()
    var state by remember { mutableStateOf(prefs.all.toMap()) }
    DisposableEffect(prefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { p,_->state=p.all.toMap() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val connected=state.containsKey("secret")
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf(LocalDate.now().minusDays(29)) }
    val picker=LocalBrand.current.picker
    val fmt=DateTimeFormatter.ofPattern("dd.MM.yyyy")
    PageTitle("Garmin Connect")
    Block {
        Note("Schwimmen, Laufen und Radfahren werden übernommen. „Sonstige“ zählt immer als Bouldern.")
        if(!connected) {
            Head("Persönlicher API-Schlüssel")
            Note("Den Schlüssel in Garmin Connect im Browser unter Einstellungen erstellen. Er bleibt verschlüsselt auf diesem Gerät und wird nur an Garmin gesendet.")
            OutlinedTextField(key,{key=it.trim();error=false},singleLine=true,label={Text("API-Schlüssel")},
                modifier=Modifier.fillMaxWidth(),visualTransformation=PasswordVisualTransformation(),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
            TextButton(onClick={
                DatePickerDialog(context,picker,{_,y,m,d->from=LocalDate.of(y,m+1,d)},
                    from.year,from.monthValue-1,from.dayOfMonth).apply { datePicker.maxDate=System.currentTimeMillis() }.show()
            }) { Text("Import ab "+from.format(fmt)+" ›") }
            Note("Beim Öffnen und etwa alle zwei Stunden. Bei aktivem Google-Drive-Abgleich fließen Zusammenfassungen in die Trainingsdaten ein.")
            if(error) Text("Schlüssel konnte nicht gespeichert werden.",color=LocalBrand.current.error)
            Primary("Verbinden und importieren",enabled=key.isNotBlank()) {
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
            TextButton(onClick={ app.disconnectGarmin() }) { Text("Verbindung trennen und Schlüssel entfernen") }
            Note("Gespeicherte Trainings bleiben erhalten. Zum Wechseln des Schlüssels erneut verbinden.")
        }
    }
    val skipped=db.filterKeys { it.startsWith("garmin:") }.values.filter { it.str("reason").isNotBlank() }
        .sortedByDescending { it.str("date") }
    if(skipped.isNotEmpty()) Block {
        Head("Nicht übernommen ("+skipped.size+")")
        skipped.forEach { row ->
            HorizontalDivider()
            Text(row.str("name").ifBlank { row.str("type") })
            Note(row.str("date")+" · "+row.str("type"))
            Text(row.str("reason"),color=LocalBrand.current.warning)
        }
    }
}
