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
    private var announced = false
    fun sample(t: Long, bpm: Int?, low: Int, high: Int): String? {
        val next = when {
            bpm == null -> 0
            bpm < low -> -1
            bpm > high -> 1
            else -> 0
        }
        if (next != side || bpm == null) {
            val returned = announced && next == 0 && bpm != null
            side = next
            since = t
            announced = false
            if (returned) return "Wieder im Zielbereich"
        }
        if (next == 0 || announced || t - since < delaySeconds) return null
        announced = true
        return if (next > 0) "Puls über dem Zielbereich" else "Puls unter dem Zielbereich"
    }
}

fun clock(seconds: Long): String = "%02d:%02d".format(seconds / 60, seconds % 60)
