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
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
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
                status=if(found.isEmpty()) "Kein Gerät gefunden. Prüfe, ob dein Sensor Bluetooth-Puls sendet." else "Suche beendet"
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

    val display by rememberUpdatedState(db.heart())
    selected?.let { sensor ->
        DisposableEffect(sensor) {
            val link=PulseLink(app,sensor.address) { message,bpm ->
                status=if(bpm==null) message else "Verbunden · "+display.label(bpm)
                if(bpm!=null && saved?.address!=sensor.address) {
                    prefs.edit { putString("address",sensor.address); putString("name",sensor.name) }
                    saved=sensor
                }
            }
            link.start()
            onDispose { link.close() }
        }
    }

    PageTitle("Puls und Sensor")
    HeartSettings(app,db)
    Block {
        Head(saved?.name ?: "Bluetooth-Puls")
        Note(if(saved==null) "Lege den Brustgurt an oder aktiviere die Bluetooth-Pulsübertragung am Sensor. Wähle dein Gerät aus. Der erste gültige Messwert speichert die Auswahl auf diesem Handy."
            else "Automatische Verbindung beim Trainingsstart. Zum Wechseln einen anderen Sensor suchen und auswählen.")
        if(selected!=null && selected?.address!=saved?.address) Text("Prüfe "+selected?.name)
        if(status.isNotEmpty()) Text(status)
        if(selected!=null && saved?.address==selected?.address && status.startsWith("Verbunden · ")) {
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
                        app.put("pulseSettings",(db["pulseSettings"]?.copyJson() ?: JSONObject()).put("delay",seconds))
                    },label={Text(if(seconds==0) "Aus" else "$seconds s")},modifier=Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable internal fun ZoneHeart(bpm:Int) {
    val brand=LocalBrand.current
    val heart=LocalHeart.current
    val zone=heart.zone(bpm)
    Icon(Icons.Rounded.Favorite,if(zone>0) "Pulszone $zone" else "Puls",Modifier.size(19.dp),
        tint=heart.tint(bpm,if(bpm>0) brand.error else brand.muted,brand.dark))
}

@Composable private fun HeartSettings(app:TrainingApp,db:Data) {
    val heart=db.heart()
    val scope=rememberCoroutineScope()
    var raw by remember(heart) { mutableStateOf(heart.maximum.takeIf { it>0 }?.toString().orEmpty()) }
    var percent by remember(heart) { mutableStateOf(heart.percent) }
    var message by remember { mutableStateOf("") }
    val max=raw.toIntOrNull() ?: 0
    val valid=max in hfRange
    Block {
        Head("Herzfrequenz")
        OutlinedTextField(raw,{ if(it.length<=3 && it.all(Char::isDigit)) { raw=it; message="" } },
            label={Text("Maximale Herzfrequenz (bpm)")},singleLine=true,modifier=Modifier.fillMaxWidth(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),isError=raw.isNotEmpty() && !valid)
        if(!valid) Note("Für Prozentanzeige und Pulszonen eine HFmax von 100 bis 250 bpm eintragen.")
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            FilterChip(selected=!percent,onClick={percent=false;message=""},label={Text("bpm")})
            FilterChip(selected=percent,onClick={percent=true;message=""},enabled=valid,label={Text("% der HFmax")})
        }
        if(valid) {
            val preview=HeartRate(max,percent)
            Note("75 % der HFmax entsprechen rund "+((max*75+50)/100)+" bpm.")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                for(i in 5..9) Column(horizontalAlignment=androidx.compose.ui.Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Favorite,null,Modifier.size(20.dp),
                        tint=preview.tint((max*(i*10+5)+50)/100,LocalBrand.current.muted,LocalBrand.current.dark))
                    Note("ab "+(i*10)+" %")
                }
            }
        }
        if(valid && (heart.maximum!=max || percent!=heart.percent)) {
            OutlinedButton(onClick={
                scope.launch {
                    message=try {
                        app.saveHeart(max,percent,db.plan().revision())
                        "Gespeichert"
                    } catch(e:IllegalArgumentException) { e.message ?: "Bitte Eingabe prüfen." }
                    catch(_:Exception) { "Speichern fehlgeschlagen." }
                }
            },modifier=Modifier.fillMaxWidth()) { Text("Herzfrequenz speichern") }
        }
        if(message.isNotEmpty()) Note(message)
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
    if(target) Note("Zielpuls "+LocalHeart.current.target(step))
    if(s.optBoolean("complete")) return
    val paused=s.optBoolean("paused")
    val text=when {
        paused -> "Pulsmessung pausiert"
        bpm>0 -> LocalHeart.current.label(bpm)+band
        else -> s.str("pulseState").ifEmpty { "Kein Pulssensor eingerichtet" }
    }
    val color=when {
        paused || bpm==0 -> LocalBrand.current.muted
        target && bpm !in step.optInt("low")..step.optInt("high") -> LocalBrand.current.warning
        else -> MaterialTheme.colorScheme.primary
    }
    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        if(bpm>0 && !paused) ZoneHeart(bpm)
        Text(text,color=color,fontWeight=if(paused || bpm==0) FontWeight.Normal else FontWeight.Bold)
    }
}

@Composable internal fun PulseReport(summary:JSONObject) {
    Block {
        Head("Puls")
        Text(listOfNotNull(summary.optInt("avgBpm").takeIf { it>0 }?.let { "Ø "+LocalHeart.current.label(it) },
            summary.optInt("maxBpm").takeIf { it>0 }?.let { "Max. "+LocalHeart.current.label(it) }).joinToString("  ·  "))
        Note((if(summary.has("measuredSeconds")) clock(summary.optLong("measuredSeconds"))+" gemessen · " else "")+
            summary.str("count")+" Messwerte")
        if(summary.has("inTargetSeconds")) {
            Text("Im Zielbereich · "+clock(summary.optLong("inTargetSeconds")))
            Note("Darunter · "+clock(summary.optLong("belowSeconds"))+"   Darüber · "+clock(summary.optLong("aboveSeconds")))
        }
    }
}
