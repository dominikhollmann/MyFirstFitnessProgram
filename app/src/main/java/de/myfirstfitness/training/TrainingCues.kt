package de.myfirstfitness.training

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import org.json.JSONObject

internal data class Cue(val title:String,val detail:String)

private fun durationLabel(seconds:Long)=when {
    seconds<60 -> "$seconds Sek."
    seconds%60==0L -> "${seconds/60} Min."
    else -> clock(seconds)+" min"
}

internal fun JSONObject.sectionCue():Cue {
    val steps=steps()
    val index=optInt("index")
    val step=steps.getOrNull(index) ?: return Cue(title(),if(optLong("elapsed")==0L)
        "Freies Training gestartet" else "Freies Training · "+clock(optLong("elapsed")))
    val target=when {
        step.has("seconds") -> durationLabel((step.optLong("seconds")-phaseTime()).coerceAtLeast(0))
        step.has("meters") -> distanceLabel((step.optLong("meters")-optDouble("meters",0.0)+optDouble("startMeters",0.0)).toLong().coerceAtLeast(0))
        else -> step.optInt("resumeReps",step.optInt("reps")).toString()+" Wdh."
    }
    val name=step.str("name")
    val parts=mutableListOf(target)
    if(step.has("low")) parts.add(step.str("low")+"–"+step.str("high")+" bpm")
    if(name.contains("Pause",true) || name.contains("Erholung",true))
        steps.getOrNull(index+1)?.let { parts.add("Danach: "+it.str("name")) }
    return Cue("${index+1}/${steps.size} · $name",parts.joinToString(" · "))
}

internal fun JSONObject.currentCue():Cue {
    val section=sectionCue()
    return when {
        optBoolean("complete") -> Cue("Alle Abschnitte geschafft",title()+" · "+clock(optLong("elapsed")))
        optBoolean("paused") -> Cue("Training pausiert",section.title+" · "+section.detail)
        else -> section
    }
}

internal fun JSONObject.endCue()=Cue("Training abgeschlossen",title()+" · "+clock(optLong("elapsed")))

internal fun Data.cuesEnabled()=get("watchSettings")?.optBoolean("enabled",true) ?: true

internal class TrainingCues(private val context:Context) {
    private val manager=context.getSystemService(NotificationManager::class.java)
    private val channel="watch-instructions"
    private val tag="training-cue"

    fun clear() {
        manager.activeNotifications.filter { it.tag==tag }.forEach { manager.cancel(tag,it.id) }
    }

    fun show(cue:Cue,temporary:Boolean=false):Boolean {
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            !=PackageManager.PERMISSION_GRANTED) return false
        if(!manager.areNotificationsEnabled()) return false
        if(manager.getNotificationChannel(channel)==null) {
            manager.createNotificationChannel(NotificationChannel(channel,"Trainingshinweise für die Uhr",
                NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null,null)
                enableVibration(false)
                setShowBadge(false)
            })
        }
        if(manager.getNotificationChannel(channel)?.importance==NotificationManager.IMPORTANCE_NONE) return false
        val open=PendingIntent.getActivity(context,26,Intent(context,MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification=Notification.Builder(context,channel)
            .setSmallIcon(R.drawable.notification_runner)
            .setContentTitle(cue.title)
            .setContentText(cue.detail)
            .setStyle(Notification.BigTextStyle().bigText(cue.detail))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(if(temporary) 60_000L else 86_400_000L)
            .build()
        // A new ID gives notification listeners a distinct event instead of a timer update.
        clear()
        manager.notify(tag,SystemClock.elapsedRealtime().toInt(),notification)
        return true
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
