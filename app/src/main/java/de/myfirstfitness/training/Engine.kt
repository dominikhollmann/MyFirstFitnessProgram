package de.myfirstfitness.training

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class Goal(val label: String, val date: LocalDate) {
    fun display(today: LocalDate): String? {
        val days = ChronoUnit.DAYS.between(today, date)
        return when {
            days < 0 -> null
            days == 0L -> "$label · Heute"
            days == 1L -> "$label · Morgen"
            else -> "$label · $days Tage"
        }
    }
}

class PulseGuard(private val delaySeconds: Int) {
    private var since = 0L
    private var side = 0
    private var announcedAt:Long?=null
    private var previous:Pulse?=null
    fun reset() {
        previous=null
        announcedAt=null
        side=0
    }
    fun accept(p:Pulse):String? {
        val old=previous
        if(old==null || old.step!=p.step || old.low!=p.low || old.high!=p.high ||
            p.elapsedMs-old.elapsedMs !in 0L..3000L) reset()
        previous=p
        if(p.low==0 || delaySeconds==0) return null
        return evaluate(p.elapsedMs,p.bpm,p.low,p.high)
    }
    fun sample(t: Long, bpm: Int?, low: Int, high: Int): String? {
        return evaluate(t*1000,bpm,low,high)
    }
    private fun evaluate(t:Long,bpm:Int?,low:Int,high:Int):String? {
        val next = when {
            bpm == null -> 0
            bpm < low -> -1
            bpm > high -> 1
            else -> 0
        }
        if (next != side || bpm == null) {
            val returned = announcedAt!=null && next == 0 && bpm != null
            side = next
            since = t
            announcedAt = null
            if (returned) return "Wieder im Zielbereich"
        }
        if (next == 0 || t - since < delaySeconds*1000L) return null
        announcedAt?.let { if(t-it<60_000) return null }
        announcedAt=t
        return if (next > 0) "Puls über dem Zielbereich" else "Puls unter dem Zielbereich"
    }
}

fun clock(seconds: Long): String = "%02d:%02d".format(seconds / 60, seconds % 60)

enum class FixAction { HOLD, RESET, COUNT }

fun movement(distance:Float, seconds:Double, accuracy:Float, previousAccuracy:Float, speed:Float?):FixAction {
    if (seconds <= 0 || !distance.isFinite() || accuracy !in 0.1f..25f) return FixAction.HOLD
    if (seconds>30 || (speed!=null && speed<0.5f)) return FixAction.RESET
    val error=maxOf(accuracy,previousAccuracy)
    val threshold=if(speed==null) maxOf(6f,error*1.5f) else maxOf(3f,error*0.65f)
    if(distance<threshold || distance/seconds>35) return FixAction.HOLD
    if(speed!=null && distance>speed*seconds*2.5+error) return FixAction.HOLD
    return FixAction.COUNT
}

fun warning(name:String, duration:Long, remaining:Long):String? {
    if(duration<=10 || remaining!=10L) return null
    return if (name.contains("Pause",true) || name.contains("Erholung",true))
        "Noch zehn Sekunden. Mach dich bereit." else "Noch zehn Sekunden."
}
