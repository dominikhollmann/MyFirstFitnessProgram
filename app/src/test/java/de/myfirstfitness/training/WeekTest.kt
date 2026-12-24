package de.myfirstfitness.training

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WeekTest {
    @Test fun followsSystemUnlessOverridden() {
        for (dark in listOf(true,false)) {
            assertEquals(dark,Appearance.SYSTEM.dark(dark))
            assertTrue(Appearance.DARK.dark(dark))
            assertFalse(Appearance.LIGHT.dark(dark))
        }
    }

    @Test fun mondayThroughSundayAcrossYears() {
        val plan=JSONObject("""{"sessions":[
            {"id":"a","date":"2027-01-03","steps":[{"seconds":2700}]},
            {"id":"b","date":"2026-12-28","steps":[{"seconds":900},{"seconds":900}]},
            {"id":"c","date":"2026-12-31","sport":"Radfahren","title":"Grundlagenausdauer","steps":[{"seconds":5400}]},
            {"id":"d","date":"2027-01-04","steps":[{"seconds":10}]}
        ]}""")
        val week=plan.weekOf(LocalDate.parse("2027-01-03"))
        assertEquals(listOf("b","c","a"),week.map { it.str("id") })
        assertEquals("3 Einheiten   ·   2 h 45 min",weekSummary(week))
        assertEquals("90 min",week[1].displayTarget())
        assertEquals("Do  ·  Grundlagenausdauer",week[1].weekSubtitle())
        assertEquals("1 Einheit   ·   10 s",weekSummary(plan.weekOf(LocalDate.parse("2027-01-04"))))
    }

    @Test fun noMisleadingDurationForPartialTimeTargets() {
        val lift=JSONObject("""{"steps":[{"reps":8},{"seconds":30}]}""")
        val swim=JSONObject("""{"steps":[{"meters":750}]}""")
        assertEquals("2 Einheiten",weekSummary(listOf(lift,swim)))
        assertEquals("Keine Einheiten geplant",weekSummary(emptyList()))
    }
}
