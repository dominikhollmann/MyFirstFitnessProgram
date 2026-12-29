package de.myfirstfitness.training

import androidx.room.withTransaction
import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.*
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.*
import android.os.*
import android.speech.tts.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.util.Locale

class TrainingService : Service(), LocationListener {
    companion object {
        val live = MutableStateFlow<JSONObject?>(null)
        val finished = MutableStateFlow<String?>(null)
        fun send(ctx: Context, action: String, data: String? = null, stepToken:String?=null) {
            val i = Intent(ctx,TrainingService::class.java).setAction(action).putExtra("value",data)
            if(stepToken!=null) i.putExtra("stepToken",stepToken)
            if (action == "start") ctx.startForegroundService(i) else ctx.startService(i)
        }
    }

    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val location by lazy { getSystemService(LocationManager::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attrs).setOnAudioFocusChangeListener { if (it < 0) { voice?.stop(); release() } }.build()
    private var voice: TextToSpeech? = null
    private var ready = false
    private var speechId = 0
    private var current: JSONObject? = null
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private var pressure:Float?=null
    private var pressureTime=0L
    private val barometer=object:SensorEventListener {
        override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) {}
        override fun onSensorChanged(event:SensorEvent) {
            pressureTime=event.timestamp
            pressure=event.values.firstOrNull()?.takeIf { it in 300f..1100f }
        }
    }
    private var speeds=SpeedGuide()
    private var speedTime=0L
    private fun resetSpeed(s:JSONObject) {
        speeds=SpeedGuide()
        s.remove("liveSpeed")
    }
    private var previous: Location? = null
    private var anchor = 0L
    private var closing = false
    private var nextWrite = 0L
    private var lastSave: Job? = null
    private var lastPoint: Job? = null
    private var lastPulse: Job? = null
    private var sensor:PulseLink?=null
    private var alerts=PulseGuard(15)
    private val signal=PulseSignal()
    private var preparing=false
    private var fixNanos=0L

    private fun preparationChanged(s:JSONObject) {
        if(!preparing || closing) return
        if(s.optBoolean("gpsEnabled")) s.put("gps",fixNanos>0 && SystemClock.elapsedRealtimeNanos()-fixNanos<=10_000_000_000L)
        if(s.sensorsReady()) startTimer(s)
        else live.value=s.copyJson()
    }

    private var tone:ToneGenerator?=null
    private fun signalCountdown(s:JSONObject) {
        if(!s.countdownSignal()) return
        if(tone==null) tone=runCatching { ToneGenerator(AudioManager.STREAM_MUSIC,65) }.getOrNull()
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP,120)
    }

    private fun startTimer(s:JSONObject) {
        preparing=false
        anchor=SystemClock.elapsedRealtime()
        s.startRecording(System.currentTimeMillis())
        signalCountdown(s)
        if(ready) announce(s)
        publish(s,true)
    }

    private fun pulse(s:JSONObject,state:String,bpm:Int?) {
        if(closing) return
        s.put("pulseState",state)
        if(bpm==null || s.optBoolean("paused")) {
            alerts.reset()
            s.remove("pulseBpm")
            preparationChanged(s)
            return
        }
        s.put("pulseBpm",bpm)
        if(preparing) {
            preparationChanged(s)
            if(preparing) return
        }
        signal.sample(SystemClock.elapsedRealtime())?.let(::say)
        val step=s.currentStep()
        val sample=Pulse(s.str("id"),System.currentTimeMillis(),SystemClock.elapsedRealtime()-anchor,
            s.optInt("index"),bpm,step?.optInt("low") ?: 0,step?.optInt("high") ?: 0)
        alerts.accept(sample)?.let(::say)
        val previousWrite=lastPulse
        lastPulse=training().scope.launch {
            previousWrite?.join()
            training().journal.insertPulse(sample)
        }
    }
    private fun release() { audio.abandonAudioFocusRequest(focus) }
    private fun say(text: String):Boolean {
        if (!ready || audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        val id = (++speechId).toString()
        val queued=voice?.speak(text,TextToSpeech.QUEUE_ADD,null,id)==TextToSpeech.SUCCESS
        if(!queued) release()
        return queued
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel("active","Laufendes Training",NotificationManager.IMPORTANCE_LOW))
        voice = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                val tts = voice ?: return@TextToSpeech
                tts.setAudioAttributes(attrs)
                tts.language = Locale.GERMAN
                tts.setOnUtteranceProgressListener(object: UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { worker.launch { if (id == speechId.toString()) release() } }
                    @Deprecated("Legacy callback")
                    override fun onError(id: String?) = onDone(id)
                })
                ready = true
                current?.takeUnless { preparing || closing || it.optBoolean("paused") }?.let { announce(it) }
            }
        }
    }

    private fun announce(s: JSONObject) {
        say(s.sectionSpeech(training().data.value.heart()))
    }

    private var rounds:List<String?> = emptyList()

    private fun notice(s: JSONObject): Notification {
        val paused = s.optBoolean("paused")
        val cmd = if(preparing) "startNow" else if (paused) "resume" else "pause"
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val intent = PendingIntent.getService(this,if(paused) 2 else 1,
            Intent(this,TrainingService::class.java).setAction(cmd),flags)
        val x = s.currentStep()
        val left = if(x?.has("seconds")==true) " · noch " + clock((x.optLong("seconds")-s.phaseTime()).coerceAtLeast(0)) else ""
        val builder=Notification.Builder(this,"active").setSmallIcon(R.drawable.notification_runner)
            .setContentTitle((if(paused) "Pausiert · " else "")+(x?.str("name") ?: s.title())+left)
            .setContentText(clock(s.optLong("elapsed"))+" · "+s.distance()+
                if(s.has("pulseBpm") && !paused) " · "+training().data.value.heart().label(s.optInt("pulseBpm")) else "")
            .setOnlyAlertOnce(true).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),flags))
        if(!preparing) rounds.getOrNull(s.optInt("index"))?.let { builder.setSubText(it) }
        if(preparing) builder.setContentTitle("Training vorbereiten").setContentText("Warte auf Sensorsignal · "+s.title())
        val label=if(preparing) "Sofort starten" else if(paused) "Fortsetzen" else "Pause"
        if(!s.optBoolean("complete")) builder.addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?,label,intent).build())
        return builder.build()
    }

    @SuppressLint("MissingPermission")
    private fun begin(s: JSONObject) {
        current = s
        rounds=s.roundLabels()
        resetSpeed(s)
        s.remove("pulseBpm")
        s.remove("pulseState")
        s.remove("gps")
        val address=pulsePrefs().getString("address",null)
        val usePulse=address!=null && canConnectPulse()
        anchor = SystemClock.elapsedRealtime()-1000*s.optLong("elapsed")
        val gps = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED &&
            location.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
            (s.str("sport") in listOf("Radfahren","Laufen","Wandern") || s.steps().any { it.has("meters") || it.str("sport") in listOf("Radfahren","Laufen","Wandern") })
        val type = if(gps) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else if(Build.VERSION.SDK_INT>=34)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        val connectedType=if(usePulse) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        val resuming=s.optBoolean("paused")
        preparing=needsPreparation(resuming,usePulse,gps)
        s.put("gpsEnabled",gps)
        if(preparing) s.put("preparing",true).put("waitPulse",usePulse)
        startForeground(23,notice(s),type or connectedType)
        if(gps) {
            val requested=runCatching { location.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,0f,this) }
            if(requested.isFailure) s.put("gpsEnabled",false)
            else sensors.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let {
                sensors.registerListener(barometer,it,250000)
            }
        }
        if(address!=null) {
            if(usePulse) {
                alerts=PulseGuard(training().data.value.pulseDelay())
                sensor=PulseLink(this,address) { state,bpm -> pulse(s,state,bpm) }.also { it.start() }
            } else s.put("pulseState","Bluetooth-Berechtigung fehlt")
        }
        when {
            resuming -> publish(s,true)
            preparing -> preparationChanged(s)
            else -> startTimer(s)
        }
        worker.launch {
            while(isActive && !closing) {
                delay(500)
                if(preparing) {
                    if(s.optBoolean("gps") && SystemClock.elapsedRealtimeNanos()-fixNanos>10_000_000_000L)
                        preparationChanged(s)
                }
                else if(!s.optBoolean("paused") && !closing) tick(s)
            }
        }
    }

    private fun tick(s: JSONObject) {
        val sec = (SystemClock.elapsedRealtime()-anchor)/1000
        if(sec <= s.optLong("elapsed")) return
        signal.check(SystemClock.elapsedRealtime())?.let {
            s.remove("pulseBpm")
            s.put("pulseState",it)
            alerts.reset()
            say(it)
        }
        if(s.has("liveSpeed") && SystemClock.elapsedRealtime()-speedTime>5000) resetSpeed(s)
        if(s.optBoolean("gps") && SystemClock.elapsedRealtimeNanos()-fixNanos>10_000_000_000L) {
            s.put("gps",false)
            previous=null
        }
        val previousElapsed=s.optLong("elapsed")
        s.put("elapsed",sec)
        val x = s.currentStep()
        val meters = s.optDouble("meters",0.0)-s.optDouble("startMeters",0.0)
        if(x!=null && (s.phaseTime()>=x.optLong("seconds",Long.MAX_VALUE) || meters>=x.optDouble("meters",Double.MAX_VALUE))) {
            advance(s)
            if(closing || s.optBoolean("paused")) return
        } else {
            signalCountdown(s)
            s.countdownSpeech(previousElapsed)?.let(::say)
        }
        val source = s.getJSONObject("source")
        for(key in listOf("drink","food")) {
            val interval = source.optLong(key)*60
            if(interval>0 && sec/interval>s.optLong(key)) {
                say(if(key=="drink") "Zeit zum Trinken" else "Denk an deine Verpflegung")
                s.put(key,sec/interval)
            }
        }
        s.midpointSpeech()?.let {
            if(say(it)) s.put("turned",true)
        }
        publish(s)
    }

    private fun publish(s: JSONObject, force: Boolean=false) {
        live.value = s.copyJson()
        notifications.notify(23,notice(s))
        if(force || s.optLong("elapsed")>=nextWrite) {
            nextWrite=s.optLong("elapsed")+5
            val row=Entry("active",s.toString())
            val before=lastSave
            lastSave=training().scope.launch { before?.join(); training().journal.save(row) }
        }
    }

    private fun advance(s: JSONObject) {
        if(s.currentStep()==null) return
        alerts.reset()
        resetSpeed(s)
        tone?.stopTone()
        s.finishPhase()
        signalCountdown(s)
        if(s.currentStep()?.optBoolean("transition")==true) previous=null
        if(s.currentStep()==null) {
            if(!s.optBoolean("paused")) s.put("timerStopped",System.currentTimeMillis())
            s.put("paused",true).put("complete",true)
            say("Alle Abschnitte abgeschlossen")
        } else if (s.optBoolean("paused")) s.put("announceAfterPause",true) else announce(s)
        publish(s,true)
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if(closing) return START_NOT_STICKY
        if (i?.action=="start" && current==null) {
            begin(JSONObject(i.getStringExtra("value")!!))
            return START_NOT_STICKY
        }
        val s=current ?: run { stopSelf(); return START_NOT_STICKY }
        if(preparing) {
            when(i?.action) {
                "startNow" -> startTimer(s)
                "cancelPreparation" -> {
                    closing=true
                    sensor?.close()
                    live.value=null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            return START_NOT_STICKY
        }
        val token=i?.getStringExtra("stepToken")
        if(token!=null && !s.matchesStep(token)) return START_NOT_STICKY
        val x=s.currentStep()
        when(i?.action) {
            "pause" -> if(!s.optBoolean("paused")) {
                s.put("timerStopped",System.currentTimeMillis())
                s.put("paused",true)
                s.remove("pulseBpm")
                alerts.reset()
                signal.reset()
                previous=null
                resetSpeed(s)
                tone?.stopTone()
                voice?.stop()
                release()
            }
            "resume" -> if(s.optBoolean("paused") && !s.optBoolean("complete")) {
                anchor=SystemClock.elapsedRealtime()-1000*s.optLong("elapsed")
                s.markResume(System.currentTimeMillis())
                s.remove("timerStopped")
                if(sensor!=null && s.str("pulseState")=="Verbunden") s.put("pulseState","Warte auf Puls …")
                s.put("paused",false)
                if(s.remove("announceAfterPause")==true) announce(s) else say("Weiter")
            }
            "more", "less" -> s.changeCount(i.getStringExtra("value"),if(i.action=="more") 1 else -1)
            "confirmStep" -> if(s.matchesStep(i.getStringExtra("value"))) advance(s)
            "next" -> advance(s)
            "previous" -> if(s.previousPhase()) {
                previous=null
                resetSpeed(s)
                alerts.reset()
                tone?.stopTone()
                voice?.stop()
                release()
                signalCountdown(s)
                if(!s.optBoolean("paused")) announce(s)
            }
            "swap" -> if(x!=null) {
                val e=JSONObject(i.getStringExtra("value")!!)
                if(x.kind()==e.kind()) {
                    for(k in listOf("link","name","exercise","description","tips","equipment","alternatives","area","cue")) {
                        x.remove(k)
                        if(e.has(k) && k!="cue") x.put(k,e.get(k))
                    }
                    if(!s.optBoolean("paused")) announce(s)
                }
            }
            "adjust" -> s.steps().take(s.optInt("index")).lastOrNull { it.has("actualReps") }?.let {
                it.put("actualReps",(it.optInt("actualReps")+i.getStringExtra("value")!!.toInt()).coerceAtLeast(0))
            }
            "end", "discard" -> {
                tone?.stopTone()
                val discard=i.action=="discard"
                closing=true
                sensor?.close()
                val farewell=!discard && !s.optBoolean("complete")
                if(farewell) {
                    voice?.stop()
                    say("Training beendet")
                }
                s.remove("pulseBpm")
                s.remove("pulseState")
                resetSpeed(s)
                val endMs=if(s.optBoolean("paused")) s.optLong("elapsed")*1000 else SystemClock.elapsedRealtime()-anchor
                if(x!=null) x.put("actual",s.phaseTime()).put("actualMeters",s.optDouble("meters",0.0)-s.optDouble("startMeters",0.0))
                s.put("ended",System.currentTimeMillis())
                val key = "log:"+s.str("id")
                training().scope.launch {
                    lastSave?.join()
                    lastPoint?.join()
                    lastPulse?.join()
                    if(discard) training().erase(s.str("id"),active=true)
                    else {
                        val summary=withContext(Dispatchers.Default) {
                            s.recordPulseResults(training().journal.pulses(s.str("id")),endMs)
                        }
                        s.put("heartRate",summary)
                        training().db.withTransaction {
                            val db=training().journal.all().associate { it.key to JSONObject(it.data) }
                            db.assign(s)
                            training().journal.save(Entry(key,s.toString()))
                            training().journal.remove("active")
                        }
                    }
                    if(farewell) withTimeoutOrNull(2500) {
                        while(voice?.isSpeaking==true) delay(50)
                    }
                    finished.value=if(discard) null else key
                    live.value=null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
        publish(s,true)
        return START_NOT_STICKY
    }

    override fun onLocationChanged(p: Location) {
        val s=current ?: return
        if(closing || s.optBoolean("paused")) return
        val valid=p.hasAccuracy() && p.accuracy in 0.1f..25f &&
            SystemClock.elapsedRealtimeNanos()-p.elapsedRealtimeNanos in 0L..10_000_000_000L
        if(preparing) {
            if(!valid) return
            fixNanos=p.elapsedRealtimeNanos
            preparationChanged(s)
            if(preparing) return
        }
        if(p.elapsedRealtimeNanos/1_000_000 < anchor) return
        val step=s.currentStep()
        if(step!=null && step.has("blockIndex") && !step.has("meters") &&
            step.str("sport") !in listOf("Radfahren","Laufen","Wandern")) {
            previous=null
            return
        }
        val point=Point(s.str("id"),p.time,p.latitude,p.longitude,p.altitude.takeIf {p.hasAltitude()},p.accuracy,p.speed.takeIf {p.hasSpeed()},
            pressure?.takeIf { kotlin.math.abs(pressureTime-p.elapsedRealtimeNanos)<=2_000_000_000L },
            p.verticalAccuracyMeters.takeIf { p.hasVerticalAccuracy() && it.isFinite() && it>=0 },
            p.speedAccuracyMetersPerSecond.takeIf { p.hasSpeedAccuracy() && it.isFinite() && it>=0 })
        val before=lastPoint
        lastPoint=training().scope.launch { before?.join(); training().journal.track(point) }
        if(!valid) return
        val old=previous
        if(old==null) {
            // Local clock alignment only. Never connect points across pauses or signal loss.
            s.appendClock(point.stamp,p.elapsedRealtimeNanos/1_000_000-anchor)
            previous=p
        } else {
            val dist=p.distanceTo(old)
            val delta=(p.elapsedRealtimeNanos-old.elapsedRealtimeNanos)/1e9
            when(movement(dist,delta,p.accuracy,old.accuracy,point.speed)) {
                FixAction.COUNT -> {
                    s.put("meters",s.optDouble("meters",0.0)+dist)
                    previous=p
                }
                FixAction.RESET -> { previous=p; resetSpeed(s) }
                FixAction.HOLD -> Unit
            }
        }
        if(previous===p && (step?.has("minMps")==true || s.enduranceSport(step)!=null)) {
            val ms=p.elapsedRealtimeNanos/1000000
            val (average,message)=speeds.accept(step,ms,s.optDouble("meters",0.0))
            speedTime=ms
            s.put("liveSpeed",average)
            message?.let(::say)
        }
        fixNanos=p.elapsedRealtimeNanos
        s.put("gps",true)
    }

    override fun onDestroy() {
        sensor?.close()
        worker.cancel()
        location.removeUpdates(this)
        sensors.unregisterListener(barometer)
        tone?.release()
        voice?.shutdown()
        release()
        live.value=null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?) = null
}
