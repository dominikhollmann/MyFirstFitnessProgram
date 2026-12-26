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

    @Test fun agendaGroupsDatesAcrossYearsAndIncludesTodayAndSelection() {
        val plan=JSONObject("""{"sessions":[
            {"id":"a","date":"2027-01-03","steps":[{"seconds":2700}]},
            {"id":"b","date":"2026-12-28","steps":[{"seconds":900},{"seconds":900}]},
            {"id":"c","date":"2026-12-31","sport":"Radfahren","title":"Grundlagenausdauer","steps":[{"seconds":5400}]},
            {"id":"d","date":"2027-01-04","steps":[{"seconds":10}]}
        ]}""")
        val today=LocalDate.parse("2027-01-01")
        val index=AgendaIndex(mapOf("plan" to plan))
        assertEquals(listOf("2026-12-28","2026-12-31","2027-01-01","2027-01-02","2027-01-03","2027-01-04"),
            index.dates(today,today.plusDays(1)).map { it.toString() })
        val ride=index.planned(today.minusDays(1)).single()
        assertEquals("90 min",ride.displayTarget())
        assertEquals("1 h 30 min",ride.agendaDuration())
        assertEquals("30 min",index.planned(today.minusDays(4)).single().agendaDuration())
        assertEquals("10 s",index.planned(today.plusDays(3)).single().agendaDuration())
    }

    @Test fun linkedTrainingAppearsOnlyOnceAndFreeLogStaysVisible() {
        val day=LocalDate.parse("2027-01-01")
        val plan=JSONObject("""{"sessions":[
            {"id":"lift","date":"2027-01-01","after":"run","direct":true,"sport":"Krafttraining"},
            {"id":"run","date":"2027-01-01","sport":"Laufen"}
        ]}""")
        val run=newLog(plan.items("sessions").last(),day)
        val free=newLog(JSONObject().put("sport","Bouldern"),day)
        val index=AgendaIndex(mapOf("plan" to plan,"log:run" to run,"log:extra" to free))
        assertEquals(listOf(day),index.dates(day,day))
        assertEquals(listOf("run","lift"),index.planned(day).map { it.str("id") })
        assertSame(run,index.recorded(index.planned(day).first()))
        assertEquals(listOf(free),index.additional(day))
    }

    @Test fun durationsIncludeRestAndDistinguishEstimatesFromMeasuredTime() {
        val lift=JSONObject("""{"sport":"Krafttraining","steps":[{"reps":10},{"seconds":45},{"seconds":30}]}""")
        assertEquals("ca. 1 min 45 s",lift.agendaDuration())
        val swim=JSONObject("""{"sport":"Schwimmen","steps":[{"meters":100},{"seconds":20}]}""")
        assertEquals("ca. 2 min 50 s",swim.agendaDuration())
        val run=JSONObject("""{"sport":"Laufen","steps":[{"meters":1200,"speedMps":2}]}""")
        assertEquals("ca. 10 min",run.agendaDuration())
        val club=JSONObject("""{"sport":"Schwimmen","steps":[]}""")
        assertEquals("",club.agendaDuration())
        assertEquals("45 min",club.put("time","08:00").put("until","08:45").agendaDuration())
    }
}
