package de.myfirstfitness.training

import android.content.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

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

@Composable fun ReminderOptions(app:TrainingApp,db:Data) {
    val context=LocalContext.current
    val picker=LocalBrand.current.picker
    val prefs=db["reminders"] ?: JSONObject()
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var expanded by remember { mutableStateOf(false) }
    Block {
        TextButton(onClick={
            expanded=!expanded
            if(expanded && android.os.Build.VERSION.SDK_INT>=33) request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }) { Text("Erinnerungen einstellen") }
        if(expanded) {
            Note("Morgenbericht je Wochentag. Android kann Benachrichtigungen bei Energiesparbetrieb verzögern.")
            DayOfWeek.values().forEach { d ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(d.getDisplayName(java.time.format.TextStyle.FULL,Locale.GERMAN),Modifier.weight(1f))
                    val time=prefs.str(d.name)
                    fun pickTime() {
                        val initial=LocalTime.parse(time.ifBlank { prefs.optString("last_"+d.name,"07:00") })
                        android.app.TimePickerDialog(context,picker,{ _,h,m ->
                            app.put("reminders",prefs.copyJson().put(d.name,LocalTime.of(h,m).toString()))
                        },initial.hour,initial.minute,true).show()
                    }
                    if(time.isNotBlank()) TextButton(onClick={pickTime()}) { Text(time) }
                    Switch(checked=time.isNotBlank(),onCheckedChange={ enabled ->
                        if(enabled) pickTime()
                        else app.put("reminders",prefs.copyJson().put("last_"+d.name,time).apply { remove(d.name) })
                    })
                }
            }
        }
    }
}
