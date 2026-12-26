package de.myfirstfitness.training

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import kotlinx.coroutines.delay
import org.json.JSONObject

private data class Sensor(val address:String,val name:String,val advertised:Boolean=false)
private fun Context.savedSensor():Sensor? {
    val prefs=pulsePrefs()
    val address=prefs.getString("address",null) ?: return null
    return Sensor(address,prefs.getString("name",null) ?: "Pulssensor")
}

@SuppressLint("MissingPermission")
@Composable internal fun PulseScreen(app:TrainingApp,db:Data) {
    val prefs=remember { app.pulsePrefs() }
    var saved by remember { mutableStateOf(app.savedSensor()) }
    var selected by remember { mutableStateOf<Sensor?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val found=remember { mutableStateMapOf<String,Sensor>() }
    val permissions=if(Build.VERSION.SDK_INT>=31)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    fun allowed()=permissions.all { app.checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED }
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if(allowed()) scanning=true else status="Zugriff fehlt. Bitte die Berechtigung in den App-Einstellungen erlauben."
    }

    if(scanning) {
        LaunchedEffect(Unit) {
            found.clear()
            val manager=app.getSystemService(BluetoothManager::class.java)
            val scanner=runCatching { manager?.adapter?.bluetoothLeScanner }.getOrNull()
            if(scanner==null) {
                status="Bitte Bluetooth einschalten und erneut suchen."
                scanning=false
                return@LaunchedEffect
            }
            status="Suche nach Geräten …"
            fun add(device:BluetoothDevice,name:String?,hr:Boolean) {
                if(!scanning) return
                val label=name ?: runCatching { device.name }.getOrNull()
                if(label.isNullOrBlank() && !hr) return
                val key=device.address
                val old=found[key]
                found[key]=Sensor(key,label ?: "Pulssensor",hr || old?.advertised==true)
            }
            val callback=object:ScanCallback() {
                override fun onScanResult(type:Int,result:ScanResult) {
                    add(result.device,result.scanRecord?.deviceName,result.scanRecord?.serviceUuids?.contains(ParcelUuid(heartService))==true)
                }
                override fun onScanFailed(errorCode:Int) {
                    if(scanning) { status="Suche fehlgeschlagen. Bitte später erneut versuchen."; scanning=false }
                }
            }
            try {
                manager?.getConnectedDevices(BluetoothProfile.GATT)?.forEach { add(it,null,false) }
                scanner.startScan(callback)
                delay(15_000)
                status=if(found.isEmpty()) "Kein Gerät gefunden. Prüfe die Pulsübertragung auf der Uhr." else "Suche beendet"
                scanning=false
            } catch(_:SecurityException) {
                status="Bluetooth-Berechtigung fehlt"
                scanning=false
            } catch(_:IllegalStateException) {
                status="Bitte Bluetooth einschalten."
                scanning=false
            } finally {
                try { scanner.stopScan(callback) }
                catch(_:SecurityException) { /* Permission revoked during discovery. */ }
                catch(_:IllegalStateException) { /* Bluetooth was turned off. */ }
            }
        }
    }

    selected?.let { sensor ->
        DisposableEffect(sensor) {
            val link=PulseLink(app,sensor.address) { message,bpm ->
                status=if(bpm==null) message else "Verbunden · $bpm bpm"
                if(bpm!=null && saved?.address!=sensor.address) {
                    prefs.edit { putString("address",sensor.address); putString("name",sensor.name) }
                    saved=sensor
                }
            }
            link.start()
            onDispose { link.close() }
        }
    }

    PageTitle("Pulssensor & Uhr")
    WatchOptions(app,db)
    Block {
        Head(saved?.name ?: "Bluetooth-Puls")
        Note(if(saved==null) "Aktiviere die Pulsübertragung auf der Uhr. Wähle dein Gerät aus. Der erste gültige Messwert speichert die Auswahl auf diesem Handy."
            else "Automatische Verbindung beim Trainingsstart. Aktiviere vorher die Pulsübertragung auf der Uhr.")
        if(selected!=null && selected?.address!=saved?.address) Text("Prüfe "+selected?.name)
        if(status.isNotEmpty()) Text(status)
        if(selected!=null && saved?.address==selected?.address && status.endsWith(" bpm")) {
            Note("Sensor gespeichert. Du kannst jetzt zu Heute zurückkehren.")
        }
        if(selected!=null) {
            TextButton(onClick={selected=null; status=""}) { Text("Verbindungstest beenden") }
        } else {
            Primary(if(scanning) "Suche beenden" else "Sensor suchen") {
                if(scanning) { scanning=false; status="" }
                else if(allowed()) scanning=true else request.launch(permissions)
            }
            found.values.sortedByDescending { it.advertised }.forEach { sensor ->
                OutlinedButton(onClick={scanning=false; selected=sensor; found.clear()},shape=ControlShape,
                    modifier=Modifier.fillMaxWidth()) {
                    Text(sensor.name+" · "+sensor.address.takeLast(5)+if(sensor.advertised) " · Puls" else "")
                }
            }
        }
        if(saved!=null) TextButton(onClick={
            prefs.edit { clear() }
            saved=null; selected=null; status=""; found.clear(); scanning=false
        }) { Text("Sensor vergessen") }
    }
    Block {
        Head("Sprachhinweise")
        Note("Bei durchgehender Abweichung vom Zielpuls des Abschnitts. Wiederholung frühestens nach einer Minute bei gleicher Abweichung.")
        alertDelays.chunked(3).forEach { group ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                group.forEach { seconds ->
                    FilterChip(selected=db.pulseDelay()==seconds,onClick={
                        app.put("pulseSettings",JSONObject().put("delay",seconds))
                    },label={Text(if(seconds==0) "Aus" else "$seconds s")},modifier=Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable private fun WatchOptions(app:TrainingApp,db:Data) {
    val enabled=db.cuesEnabled()
    val cues=remember { TrainingCues(app) }
    var status by remember { mutableStateOf("") }
    fun test() {
        status=if(cues.show(Cue("Test · Intervall 1/3","Locker laufen · 2 Min. · 120–140 bpm"),temporary=true))
            "Test gesendet. Prüfe, ob er auf der Uhr erscheint."
        else "Bitte Benachrichtigungen und den Kanal für Trainingshinweise in Android erlauben."
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { test() }
    Block {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Text("Trainingshinweise für die Uhr",modifier=Modifier.weight(1f),fontWeight=FontWeight.Bold)
            Switch(checked=enabled,onCheckedChange={ value ->
                status=""
                app.put("watchSettings",JSONObject().put("enabled",value))
                if(!value) cues.clear()
            })
        }
        if(enabled) {
            Note("Lass Mi Fitness die Benachrichtigungen von My TrAIner weiterleiten. Hinweise können auch deinen Puls enthalten.")
            OutlinedButton(onClick={
                if(Build.VERSION.SDK_INT>=33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    !=PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else test()
            },shape=ControlShape,modifier=Modifier.fillMaxWidth()) { Text("Testbenachrichtigung senden") }
            if(status.isNotBlank()) Note(status)
        }
    }
}

@Composable internal fun LivePulse(s:JSONObject,step:JSONObject?) {
    val bpm=s.optInt("pulseBpm")
    val target=step?.has("low")==true
    if(!target && !s.has("pulseState")) return
    val band=when {
        bpm==0 || !target -> ""
        bpm<step.optInt("low") -> " · Zu niedrig"
        bpm>step.optInt("high") -> " · Zu hoch"
        else -> " · Im Ziel"
    }
    if(target) Note("Zielpuls "+step.str("low")+"–"+step.str("high")+" bpm")
    if(s.optBoolean("complete")) return
    val paused=s.optBoolean("paused")
    val text=when {
        paused -> "Pulsmessung pausiert"
        bpm>0 -> "$bpm bpm$band"
        else -> s.str("pulseState").ifEmpty { "Kein Pulssensor eingerichtet" }
    }
    val color=when {
        paused || bpm==0 -> LocalBrand.current.muted
        target && bpm !in step.optInt("low")..step.optInt("high") -> LocalBrand.current.warning
        else -> MaterialTheme.colorScheme.primary
    }
    Text(text,color=color,fontWeight=if(paused || bpm==0) FontWeight.Normal else FontWeight.Bold)
}

@Composable internal fun PulseReport(summary:JSONObject) {
    Block {
        Head("Puls")
        Text("Ø "+summary.str("avgBpm")+" bpm  ·  Max. "+summary.str("maxBpm")+" bpm")
        Note(clock(summary.optLong("measuredSeconds"))+" gemessen · "+summary.str("count")+" Messwerte")
        if(summary.has("inTargetSeconds")) {
            Text("Im Zielbereich · "+clock(summary.optLong("inTargetSeconds")))
            Note("Darunter · "+clock(summary.optLong("belowSeconds"))+"   Darüber · "+clock(summary.optLong("aboveSeconds")))
        }
    }
}
