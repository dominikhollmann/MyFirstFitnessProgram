package de.myfirstfitness.training

import java.time.DayOfWeek
import java.time.LocalTime
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MorningTimesTest {
    @Test fun defaultsAreOff() {
        assertEquals(MorningTimes(false,LocalTime.of(7,0),LocalTime.of(9,0)),JSONObject().morningTimes())
    }

    @Test fun weekdayAndWeekendBoundariesAndToggle() {
        val times=MorningTimes(true,LocalTime.of(6,15),LocalTime.of(10,30))
        val active=times.preferences()
        assertEquals(times,active.morningTimes())
        for(day in DayOfWeek.entries) {
            assertEquals(if(day.value<=5) "06:15" else "10:30",active.str(day.name))
        }
        val off=times.copy(enabled=false).preferences()
        assertTrue(DayOfWeek.entries.none { off.has(it.name) })
        assertEquals(times,JSONObject(off.toString()).morningTimes().copy(enabled=true))
    }

    @Test fun oldSettingsPreferActiveTimesThenFrequencyThenFirstDay() {
        val old=JSONObject().put("last_MONDAY","08:00").put("TUESDAY","07:30")
            .put("THURSDAY","06:30").put("FRIDAY","06:30")
            .put("SATURDAY","09:15").put("SUNDAY","10:00")
        assertEquals(MorningTimes(true,LocalTime.of(6,30),LocalTime.of(9,15)),old.morningTimes())
        assertFalse(old.has("MONDAY"))
        assertEquals("10:00",old.str("SUNDAY"))
        val saved=JSONObject().put("last_SUNDAY","08:45").morningTimes()
        assertFalse(saved.enabled)
        assertEquals(LocalTime.of(8,45),saved.weekend)
    }
}
