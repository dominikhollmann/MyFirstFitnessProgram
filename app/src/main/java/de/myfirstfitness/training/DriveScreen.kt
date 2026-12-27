package de.myfirstfitness.training

import android.app.Activity
import android.content.*
import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.google.android.gms.auth.api.identity.Identity
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable internal fun DriveSection(app:TrainingApp,db:Data) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val prefs=app.drivePrefs
    var state by remember { mutableStateOf<Map<String,*>>(prefs.all) }
    var notice by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val client=remember { Identity.getAuthorizationClient(context) }
    DisposableEffect(prefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { p,_ -> state=p.all }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun enable() {
        prefs.edit { putBoolean("enabled",true) }
        notice=""
        app.queueDrive()
    }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if(result.resultCode==Activity.RESULT_OK && runCatching {
            client.getAuthorizationResultFromIntent(result.data).accessToken!=null
        }.getOrDefault(false)) enable() else notice="Google-Zugang nicht bestätigt."
    }
    fun authorize() {
        notice="Google-Zugang wird geprüft …"
        client.authorize(driveRequest).addOnSuccessListener { result ->
            val resolution=result.pendingIntent
            when {
                resolution!=null -> launcher.launch(IntentSenderRequest.Builder(resolution).build())
                result.accessToken!=null -> enable()
                else -> notice="Google-Zugang nicht verfügbar."
            }
        }.addOnFailureListener { notice="Anmeldung fehlgeschlagen. Google Play-Dienste und OAuth-Einrichtung prüfen." }
    }
    fun open(url:String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,url.toUri())) }
            .onFailure { notice="Link konnte nicht geöffnet werden." }
    }
    val enabled=state["enabled"]==true
    PageTitle("Google Drive")
    Block {
        if(enabled) {
            val status=state["status"]?.toString().orEmpty()
            if(status.startsWith("Plan abgelehnt") || status.contains("fehlgeschlagen") || status.contains("gestoppt")) Notice("Abgleich prüfen",status)
            else Text(status)
            (state["last"] as? Long)?.let { Note("Letzter Abgleich · "+stamp(it)) }
            Primary("Jetzt abgleichen") { notice="";app.queueDrive() }
            TextButton(onClick={open("https://chatgpt.com/")}) { Text("ChatGPT öffnen  ↗") }
            for((key,name) in listOf("output" to "Trainingsdaten","input" to "Trainingsplan")) {
                state[key]?.let { id ->
                    TextButton(onClick={open("https://docs.google.com/document/d/$id/edit")}) { Text("$name in Drive  ↗") }
                }
            }
            TextButton(onClick={authorize()}) { Text("Zugang erneuern") }
            TextButton(onClick={app.stopDrive();notice="Dokumente bleiben in Drive."}) { Text("Abgleich ausschalten") }
        } else {
            Note("Optional · Benötigt die Google-Einrichtung für My TrAIner. Synchronisiert Ziele, Plan, Übungen, Trainingswerte, freie Notizen und Knieverlauf mit zwei privaten Google-Dokumenten. Keine GPS-Daten oder einzelnen Pulsmessungen.")
            Note("Änderungen am Plandokument werden automatisch übernommen. Gib niemandem Schreibzugriff.")
            TextButton(onClick={open("https://github.com/dominikhollmann/MyFirstFitnessProgram/blob/main/docs/GOOGLE-DRIVE.md")}) { Text("Einrichtung und Datenschutz  ↗") }
            Primary("Google Drive verbinden") { authorize() }
        }
        if(notice.isNotEmpty()) Note(notice)
    }
    db["driveReceipt"]?.let { receipt ->
        Block {
            Head("Letzte Planänderung über Drive")
            Note(stamp(receipt.optLong("stamp"))+" · "+receipt.optInt("count")+" Einheiten im Plan")
            if(receipt.str("id")==db.plan().revision())
                TextButton(onClick={confirm=true}) { Text("Vorherigen Plan wiederherstellen") }
        }
    }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("Letzte Planänderung zurücknehmen?")},
        text={Text("Auch die zugehörigen Änderungen der Übungsbibliothek werden zurückgenommen. Aufzeichnungen bleiben erhalten.")},
        confirmButton={TextButton(onClick={
            confirm=false
            scope.launch { notice=if(app.undoDrive()) "Vorheriger Plan wiederhergestellt." else "Nicht möglich. Laufende und abgeschlossene Einheiten bleiben geschützt." }
        }) { Text("Wiederherstellen") }},
        dismissButton={TextButton(onClick={confirm=false}) { Text("Abbrechen") }})
}
private fun stamp(ms:Long)=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm"))
