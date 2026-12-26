package de.myfirstfitness.training

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject
import java.time.*

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.work.*
import java.util.concurrent.TimeUnit

fun reminderTimes(s:JSONObject):List<LocalDateTime> {
    if(s.str("time").isBlank()) return emptyList()
    val time=LocalDateTime.parse(s.str("date")+"T"+s.str("time"))
    val first=time.minusMinutes(s.optLong("remind",0))
    val end=s.str("until").takeIf { it.isNotBlank() }?.let { time.with(LocalTime.parse(it)) }
    return listOfNotNull(first,end?.minusMinutes(15)?.takeIf { it>time })
}

private fun enqueue(ctx:Context,key:String,whenLocal:LocalDateTime,base:String) {
    val delay=Duration.between(Instant.now(),whenLocal.atZone(ZoneId.systemDefault()).toInstant()).toMillis()
    if(delay<=0) return
    val token=whenLocal.toString()
    val job=OneTimeWorkRequestBuilder<ReminderWorker>()
        .setInputData(workDataOf("key" to key,"time" to token,"base" to base))
        .setInitialDelay(delay,TimeUnit.MILLISECONDS).build()
    WorkManager.getInstance(ctx).enqueueUniqueWork("notify:$base:$key:$token",ExistingWorkPolicy.KEEP,job)
}

fun schedule(ctx:Context,plan:JSONObject,prefs:JSONObject) {
    val today=LocalDate.now()
    plan.items("sessions").filter { it.str("date")>=today.toString() }.forEach { s ->
        reminderTimes(s).forEach { enqueue(ctx,s.str("id"),it,plan.str("proposalId")) }
    }
    for(i in 0L..7L) {
        val date=today.plusDays(i)
        val time=prefs.str(date.dayOfWeek.name)
        if(time.isNotBlank()) enqueue(ctx,"",LocalDateTime.of(date,LocalTime.parse(time)),"")
    }
}

class ReminderWorker(private val ctx:Context, params:WorkerParameters):CoroutineWorker(ctx,params) {
    override suspend fun doWork():Result {
        val app=ctx.training()
        val key=inputData.getString("key") ?: return Result.failure()
        val expected=LocalDateTime.parse(inputData.getString("time"))
        val now=LocalDateTime.now()
        val db=app.journal.all().associate { it.key to JSONObject(it.data) }
        val plan=db.plan()
        val prefs=db["reminders"] ?: JSONObject()
        val heading:String
        val body:String
        if(key.isEmpty()) {
            schedule(ctx,plan,prefs)
            if(prefs.str(expected.dayOfWeek.name)!=expected.toLocalTime().toString() || now.toLocalDate()!=expected.toLocalDate() || db["check:"+now.toLocalDate()]!=null) return Result.success()
            heading="Morgenbericht · Tagescheck"
            body=plan.onDay(now.toLocalDate()).joinToString(" · ") { it.slot()+" "+it.title() }.ifEmpty { "Heute ist kein Training geplant" }
        } else {
            if(plan.str("proposalId")!=inputData.getString("base") || db.forSession(key)!=null || db["skip:$key"]!=null || db["active"]?.str("planId")==key) return Result.success()
            val s=plan.items("sessions").find { it.str("id")==key } ?: return Result.success()
            if(now>LocalDateTime.parse(s.str("date")+"T"+s.optString("until",s.str("time"))).plusMinutes(15)) return Result.success()
            heading="Training · "+s.str("time")
            body=s.title()
        }
        val nm=ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("plan","Tagesplan",NotificationManager.IMPORTANCE_DEFAULT))
        if(android.os.Build.VERSION.SDK_INT>=33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) return Result.success()
        val id=(key+expected).hashCode()
        val open=PendingIntent.getActivity(ctx,id,Intent(ctx,MainActivity::class.java).setAction(if(key.isEmpty()) "morning" else "today"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(id,Notification.Builder(ctx,"plan").setSmallIcon(R.drawable.notification_runner)
            .setContentTitle(heading).setContentText(body).setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).build())
        return Result.success()
    }
}

// Keep the daily keys so existing backups and already queued workers remain compatible.
internal data class MorningTimes(val enabled:Boolean, val weekdays:LocalTime, val weekend:LocalTime) {
    fun time(day:DayOfWeek)=if(day<=DayOfWeek.FRIDAY) weekdays else weekend

    fun preferences()=JSONObject().apply {
        for(day in DayOfWeek.entries) {
            put(if(enabled) day.name else "last_"+day.name,time(day).toString())
        }
    }
}

internal fun JSONObject.morningTimes():MorningTimes {
    fun group(days:List<DayOfWeek>,defaultHour:Int):LocalTime {
        fun mostCommon(prefix:String)=days.mapNotNull { day ->
            str(prefix+day.name).takeIf { it.isNotBlank() }
        }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val time=mostCommon("") ?: mostCommon("last_")
        return time?.let { LocalTime.parse(it) } ?: LocalTime.of(defaultHour,0)
    }
    return MorningTimes(DayOfWeek.entries.any { has(it.name) },
        group(DayOfWeek.entries.take(5),7),group(DayOfWeek.entries.takeLast(2),9))
}

@Composable private fun MorningTimeRow(label:String,time:LocalTime,save:(LocalTime)->Unit) {
    val context=LocalContext.current
    val picker=LocalBrand.current.picker
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f))
        OutlinedButton(shape=ControlShape,onClick={
            android.app.TimePickerDialog(context,picker,{ _,h,m ->
                save(LocalTime.of(h,m))
            },time.hour,time.minute,true).show()
        }) { Text(time.toString()) }
    }
}

@Composable fun ReminderOptions(app:TrainingApp,db:Data) {
    val prefs=db["reminders"] ?: JSONObject()
    val times=prefs.morningTimes()
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun save(value:MorningTimes) {
        app.put("reminders",value.preferences())
        if(value.enabled && !times.enabled && android.os.Build.VERSION.SDK_INT>=33)
            request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    PageTitle("Morgenbericht")
    Block {
        Row(Modifier.fillMaxWidth().toggleable(times.enabled,role=Role.Switch,
            onValueChange={ save(times.copy(enabled=it)) }),verticalAlignment=Alignment.CenterVertically) {
            Text("Benachrichtigung",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            Switch(checked=times.enabled,onCheckedChange=null)
        }
        HorizontalDivider(color=LocalBrand.current.line)
        MorningTimeRow("Montag bis Freitag",times.weekdays) { save(times.copy(weekdays=it)) }
        MorningTimeRow("Samstag und Sonntag",times.weekend) { save(times.copy(weekend=it)) }
        if(times.enabled && DayOfWeek.entries.any { prefs.str(it.name)!=times.time(it).toString() }) {
            Note("Deine bisherigen Einzelzeiten sind noch aktiv. Ab der nächsten Änderung gelten die beiden angezeigten Zeiten für alle Tage.")
        }
    }
    Note("Ton und Vibration richten sich nach den Android-Einstellungen und dem aktiven Ruhemodus.")
}
