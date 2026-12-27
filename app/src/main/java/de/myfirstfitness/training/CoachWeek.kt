package de.myfirstfitness.training

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.work.*
import org.json.JSONObject
import java.time.*
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

internal fun nextReview(now:ZonedDateTime,time:LocalTime):ZonedDateTime {
    val sunday=now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).with(time)
    return if(sunday.isAfter(now)) sunday else sunday.plusWeeks(1)
}

internal fun scheduleReview(ctx:Context,time:String,now:ZonedDateTime=ZonedDateTime.now()) {
    if(time.isBlank()) return
    val next=nextReview(now,LocalTime.parse(time))
    val request=OneTimeWorkRequestBuilder<CoachWeek>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInitialDelay(Duration.between(now,next).toMillis(),TimeUnit.MILLISECONDS)
        .setInputData(workDataOf("date" to next.toLocalDate().toString(),"time" to time))
        .addTag("coach-week").build()
    WorkManager.getInstance(ctx).enqueueUniqueWork("coach-week-"+next.toLocalDate()+time,ExistingWorkPolicy.KEEP,request)
}

class CoachWeek(private val ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params) {
    override suspend fun doWork():Result {
        if(ctx.driveEnabled()) return Result.success()
        val app=ctx.training()
        val time=inputData.getString("time") ?: return Result.failure()
        val day=LocalDate.parse(inputData.getString("date"))
        val prefs=JSONObject(app.journal.get("coachSettings") ?: "{}")
        if(!app.coach.paired.value || time!=prefs.str("time")) return Result.success()
        val now=ZonedDateTime.now()
        scheduleReview(ctx,time,now.plusMinutes(1))
        val id="week-$day"
        if(now.toLocalDate()>day.plusDays(6) || app.journal.get("coachMsg:$id")!=null) return Result.success()
        val start=maxOf(day.plusDays(1),now.toLocalDate())
        val question="Rückblick für ${day.minusDays(6)} bis $day. Plane $start bis ${day.plusDays(7)}. "+
            "Offene Einheiten als ungeklärt behandeln. Keine Wiedereinstiegsplanung ohne Klärung."
        val success=app.coach.send(question,"week",id)
        val available=listOf("coachDraft","coachWeekDraft").any { key ->
            app.journal.get(key)?.let { JSONObject(it).str("id")==id }==true
        }
        val text=when {
            !success -> "Wochenrückblick nicht verfügbar. Bitte öffne den Coach."
            available -> "Dein Wochenvorschlag ist bereit."
            else -> "Dein Wochenrückblick ist bereit."
        }
        app.journal.save(Entry("coachNotice",JSONObject().put("text",text).toString()))
        val manager=ctx.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("coach","Coach",NotificationManager.IMPORTANCE_DEFAULT))
        if(android.os.Build.VERSION.SDK_INT<33 ||
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) {
            val open=PendingIntent.getActivity(ctx,401,Intent(ctx,MainActivity::class.java).setAction("coach"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.notify(401,Notification.Builder(ctx,"coach").setSmallIcon(R.drawable.notification_runner)
                .setContentTitle("My TrAIner").setContentText(text).setContentIntent(open).setAutoCancel(true).build())
        }
        return Result.success()
    }
}
