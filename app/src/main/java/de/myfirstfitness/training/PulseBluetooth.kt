@file:Suppress("DEPRECATION")
package de.myfirstfitness.training

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.*
import java.util.UUID

internal val heartService=UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
private val measurement=UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
private val config=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

internal fun Context.pulsePrefs()=getSharedPreferences("pulse-device",Context.MODE_PRIVATE)
internal fun Context.canConnectPulse()=Build.VERSION.SDK_INT<31 ||
    checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED

// Only the main looper owns a connection. Late callbacks from closed clients are ignored.
@SuppressLint("MissingPermission")
internal class PulseLink(private val context:Context,private val address:String,
                         private val update:(String,Int?)->Unit) {
    private val handler=Handler(Looper.getMainLooper())
    private var client:BluetoothGatt?=null
    private var closed=false
    private var retry=3000L
    private val timeout=Runnable { fail("Kein Pulssignal") }
    private val stale=Runnable { if(!closed) update("Kein Pulssignal",null) }

    fun start() {
        if(closed) return
        if(!context.canConnectPulse()) {
            update("Bluetooth-Berechtigung fehlt",null)
            return
        }
        update("Verbinde Pulssensor …",null)
        val adapter=context.getSystemService(BluetoothManager::class.java)?.adapter
        client=runCatching {
            adapter?.takeIf { it.isEnabled }?.getRemoteDevice(address)
                ?.connectGatt(context,false,callback,BluetoothDevice.TRANSPORT_LE)
        }.getOrNull()
        if(client==null) fail("Bluetooth nicht verfügbar")
        else handler.postDelayed(timeout,18_000)
    }

    private fun release() {
        handler.removeCallbacksAndMessages(null)
        val old=client
        client=null
        try { old?.close() }
        catch(_:SecurityException) { /* Permission revoked while connected. */ }
    }

    fun close() { closed=true; release() }

    private fun fail(reason:String) {
        release()
        if(closed) return
        update(reason+" · Neuer Versuch …",null)
        handler.postDelayed({ start() },retry)
        retry=minOf(15_000L,retry*2)
    }

    private fun onMain(g:BluetoothGatt,action:()->Unit) {
        handler.post {
            if(!closed && client===g) {
                try { action() } catch(_:SecurityException) { fail("Bluetooth-Berechtigung fehlt") }
                catch(_:IllegalStateException) { fail("Verbindung unterbrochen") }
            }
        }
    }

    private fun receive(g:BluetoothGatt,c:BluetoothGattCharacteristic,bytes:ByteArray) {
        if(c.uuid!=measurement) return
        onMain(g) {
            val value=parsePulse(bytes)
            if(value==null) {
                update("Kein gültiges Pulssignal",null)
            } else {
                retry=3000L
                handler.removeCallbacks(stale)
                handler.removeCallbacks(timeout)
                handler.postDelayed(stale,5000)
                handler.postDelayed(timeout,15_000)
                update("Verbunden",value)
            }
        }
    }

    private val callback=object:BluetoothGattCallback() {
        override fun onConnectionStateChange(g:BluetoothGatt,status:Int,newState:Int)=onMain(g) {
            if(status!=BluetoothGatt.GATT_SUCCESS || newState==BluetoothProfile.STATE_DISCONNECTED)
                fail("Verbindung unterbrochen")
            else if(newState==BluetoothProfile.STATE_CONNECTED && !g.discoverServices())
                fail("Dienste nicht verfügbar")
        }

        override fun onServicesDiscovered(g:BluetoothGatt,status:Int)=onMain(g) {
            val c=g.getService(heartService)?.getCharacteristic(measurement)
            val d=c?.getDescriptor(config)
            if(status!=BluetoothGatt.GATT_SUCCESS || c==null || d==null ||
                c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY==0) {
                fail("Kein Pulsdienst")
                return@onMain
            }
            val enable=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val ok=g.setCharacteristicNotification(c,true) && if(Build.VERSION.SDK_INT>=33)
                g.writeDescriptor(d,enable)==BluetoothStatusCodes.SUCCESS
            else { d.value=enable; g.writeDescriptor(d) }
            if(!ok) fail("Pulsübertragung nicht verfügbar")
        }

        override fun onDescriptorWrite(g:BluetoothGatt,d:BluetoothGattDescriptor,status:Int)=onMain(g) {
            if(status!=BluetoothGatt.GATT_SUCCESS) fail("Pulsübertragung nicht verfügbar")
        }

        @Deprecated("Android 11 und 12")
        override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic) {
            if(Build.VERSION.SDK_INT<33) c.value?.clone()?.let { receive(g,c,it) }
        }

        override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray) {
            receive(g,c,value)
        }
    }
}
