package de.myfirstfitness.training

import org.json.JSONObject

/** Monotonic time since the last valid measurement, independent of BLE reconnect attempts. */
internal class PulseSignal {
    private var last:Long?=null
    private var warned=false

    fun reset() { last=null; warned=false }

    fun sample(now:Long):String? {
        last=now
        if(!warned) return null
        warned=false
        return "Pulssignal wieder da"
    }

    fun check(now:Long):String? {
        val since=last ?: return null
        if(warned || now-since<10_000) return null
        warned=true
        return "Pulssignal verloren"
    }
}

internal fun needsPreparation(resuming:Boolean,pulse:Boolean,gps:Boolean)=!resuming && (pulse || gps)

internal fun JSONObject.sensorsReady()=(!optBoolean("waitPulse") || optInt("pulseBpm")>0) &&
    (!optBoolean("gpsEnabled") || optBoolean("gps"))

internal fun JSONObject.startRecording(now:Long) {
    remove("preparing")
    remove("waitPulse")
    put("started",now)
    put("date",java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString())
}
