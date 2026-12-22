package de.myfirstfitness.training

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class EngineTest {
    @Test fun countdown() {
        val d = LocalDate.of(2028, 2, 29)
        val g = Goal("Sprint", d)
        assertNull(g.display(d.plusDays(1)))
        assertEquals("Sprint · Heute", g.display(d))
        assertEquals("Sprint · Morgen", g.display(d.minusDays(1)))
    }
    @Test fun delayedAlert() {
        val p = PulseGuard(20)
        fun check(t: Long, bpm: Int?) = p.sample(t, bpm, 100, 130)
        assertNull(check(0, 140))
        assertNull(check(19, 140))
        assertNotNull(check(20, 140))
        assertNull(check(21, 140))
        assertNotNull(check(22, 120))
        assertNull(check(23, 90))
        assertNull(check(24, null))
        assertNull(check(45, 99))
    }

    @Test fun verifyCiRejectsFailure() = assertEquals("CI negative control", 1, 2)
}
