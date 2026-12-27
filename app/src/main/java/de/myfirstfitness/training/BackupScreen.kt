package de.myfirstfitness.training

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

@Composable internal fun BackupScreen(app:TrainingApp,db:Data,mode:Appearance) {
    val scope=rememberCoroutineScope()
    val resolver=app.contentResolver
    var pending by remember { mutableStateOf<Pair<Uri,BackupInfo>?>(null) }
    var busy by remember { mutableStateOf("") }
    var success by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var resetDrive by remember { mutableStateOf<Boolean?>(null) }
    val available="active" !in db && busy.isEmpty()
    fun perform(label:String,failure:String,block:suspend ()->String) {
        if(busy.isNotEmpty()) return
        busy=label
        success=""
        error=""
        scope.launch {
            try {
                success=block()
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { error=failure }
            finally { busy="" }
        }
    }

    val create=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if(uri!=null) perform("Daten werden gesichert","Bitte Speicherplatz und Schreibzugriff prüfen. Eine unvollständige Datei nicht verwenden.") {
            withContext(Dispatchers.IO) {
                resolver.openOutputStream(uri,"wt")!!.buffered().use { app.backup(it,mode) }
            }
            "Datenstand gesichert"
        }
    }
    val select=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) perform("Sicherung wird geprüft","Die Datei ist unlesbar, beschädigt oder inkompatibel. Bitte eine vollständige .mtrain-Datei auswählen.") {
            val info=withContext(Dispatchers.IO) {
                resolver.openInputStream(uri)!!.buffered().use { readBackup(it) }
            }
            pending=uri to info
            ""
        }
    }

    PageTitle("Datensicherung")
    if(success.isNotEmpty()) Notice(success,"",MessageKind.Success)
    if(error.isNotEmpty()) Notice("Vorgang fehlgeschlagen",error)
    if("active" in db) Note("Bitte zuerst das offene Training abschließen oder verwerfen.")
    if(busy.isNotEmpty()) {
        AlertDialog(onDismissRequest={},properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false),
            title={Text(busy)},text={LinearProgressIndicator(Modifier.fillMaxWidth())},confirmButton={})
    }
    val selection=pending
    if(selection==null) {
        Block {
            Note("Enthält Pläne, Aktivitäten mit GPS und Puls, Tageschecks, Übungsbibliothek und Einstellungen.")
            Note("Die Datei ist unverschlüsselt. Wähle einen privaten Speicherort.")
            Primary("Datenstand sichern",available) {
                val stamp=LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss"))
                create.launch("MyTrAIner-$stamp.mtrain")
            }
            OutlinedButton(onClick={select.launch(arrayOf("*/*"))},enabled=available,
                shape=ControlShape,modifier=Modifier.fillMaxWidth()) { Text("Datenstand wiederherstellen") }
        }
        Note("Google Drive und Pulssensor bei Bedarf nach der Wiederherstellung erneut verbinden.")
        TextButton(enabled=available,onClick={resetDrive=app.driveEnabled()}) {
            Text("Trainingsdaten zurücksetzen",color=MaterialTheme.colorScheme.error)
        }
        resetDrive?.let { drive ->
            AlertDialog(onDismissRequest={resetDrive=null},title={Text("Alle Trainingsdaten löschen?")},
                text={Text("Du löschst alle Aufzeichnungen ("+db.logs().size+"), Pläne, Ziele, Tageschecks, Notizen, GPS- und Pulswerte sowie eigene Übungen. Einstellungen und Standardübungen bleiben erhalten.\n\n"+
                    (if(drive) "Das Plandokument in Google Drive wird geleert. Der nächste Abgleich ersetzt die Trainingsdaten in Drive."
                    else "Google Drive ist aus. Nur die Daten auf diesem Gerät werden gelöscht.")+
                    "\n\nSicherungsdateien bleiben erhalten. Ohne Sicherung lässt sich das Löschen nicht rückgängig machen.",Modifier.verticalScroll(rememberScrollState()))},
                dismissButton={TextButton(onClick={resetDrive=null}) { Text("Abbrechen") }},
                confirmButton={
                    TextButton(onClick={
                        resetDrive=null
                        val failure=if(drive) "Bitte den Drive-Zugang und beide Dokumente prüfen. Das Plandokument wurde eventuell bereits geleert."
                            else "Bitte offene Trainings und den Verbindungsstatus prüfen."
                        perform("Trainingsdaten werden gelöscht",failure) {
                            app.resetTraining(drive)
                            if(drive) "Lokale Trainingsdaten gelöscht. Abgleich in Google Drive prüfen."
                            else "Lokale Trainingsdaten gelöscht"
                        }
                    }) { Text("Endgültig löschen",color=MaterialTheme.colorScheme.error) }
                })
        }
        val version=remember(app) { app.packageManager.getPackageInfo(app.packageName,0).versionName }
        Note("Installierte App-Version · ${version ?: "unbekannt"}")
    } else {
        val (uri,info)=selection
        val date=Instant.ofEpochMilli(info.created).atZone(ZoneId.systemDefault())
        Block {
            Head("Sicherung prüfen")
            Text(date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm 'Uhr'")))
            Text("Trainings in der Sicherung · "+info.trainings)
            Text("GPS-Punkte · "+info.points)
            Text("Pulsmesswerte · "+info.pulses)
            Text("Trainings auf diesem Gerät · "+db.logs().size)
            Notice("Lokale Daten ersetzen?","Neuere Änderungen gehen verloren. Verwende nur eigene Sicherungen.",MessageKind.Warning)
            Button(enabled=available,shape=ControlShape,modifier=Modifier.fillMaxWidth(),
                colors=ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.error,contentColor=MaterialTheme.colorScheme.onError),
                onClick={
                    pending=null
                    perform("Daten werden wiederhergestellt","Wiederherstellung fehlgeschlagen. Der bisherige Datenstand bleibt erhalten.") {
                        withContext(Dispatchers.IO) {
                            resolver.openInputStream(uri)!!.buffered().use { app.restore(it,info) }
                        }
                        "Datenstand wiederhergestellt"
                    }
                }) { Text("Daten vollständig ersetzen") }
            TextButton(onClick={pending=null},modifier=Modifier.fillMaxWidth()) { Text("Abbrechen") }
        }
    }
}
