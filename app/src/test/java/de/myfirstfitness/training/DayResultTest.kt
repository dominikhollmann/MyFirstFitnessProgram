package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DayResultTest {
    private val db:Data=emptyMap()
    private val session=JSONObject().put("id","test").put("sport","Laufen")
        .put("steps",JSONArray().put(JSONObject().put("seconds",240)))

    @Test fun plannedAndFreeShowTheSameCompletionAndActualTime() {
        val planned=newLog(session).put("elapsed",235).put("manual",true)
        val free=newLog(JSONObject().put("sport","Krafttraining")).put("elapsed",235)
        assertEquals(DayResult("03:55",DayMark.COMPLETE),db.dayResult(planned))
        assertEquals(db.dayResult(planned),db.dayResult(free))
    }

    @Test fun incompleteAndUnresolvedRemainDistinct() {
        val log=newLog(session).put("elapsed",60).put("manual",true)
        assertEquals(DayResult("01:00 · Teilweise absolviert",DayMark.PARTIAL),db.dayResult(log))
        assertEquals(DayResult("Messwerte ausstehend",null),db.dayResult(log.put("pending",true)))
        val free=newLog(JSONObject().put("sport","Laufen")).put("ambiguous",true)
        assertNull(db.dayResult(free).mark)
    }

    @Test fun onlyExplicitlySkippedSessionsGetACross() {
        assertNull(db.unrecordedMark(session))
        assertEquals(DayMark.SKIPPED,mapOf("skip:test" to session).unrecordedMark(session))
    }

    @Test fun confirmedSwimWithoutMeasurementsIsComplete() {
        val swim=newLog(session.put("sport","Schwimmen")).put("manual",true).swimTotals("","")!!
        assertEquals(DayResult("Ohne Zeitangabe",DayMark.COMPLETE),db.dayResult(swim))
    }

    @Test fun skippedHistoryRespectsFilterAndNeverDuplicatesALog() {
        val plan=JSONObject().put("sessions",JSONArray().put(session))
        val data=mapOf("plan" to plan,"skip:test" to session)
        assertTrue(data.logs().isEmpty())
        assertEquals(DayMark.SKIPPED,data.historyRows(emptyList(),true).single().result.mark)
        assertTrue(data.historyRows(emptyList(),false).isEmpty())
        val log=newLog(session).put("elapsed",60).put("manual",true)
        assertEquals(DayMark.PARTIAL,data.historyRows(listOf(log),true).single().result.mark)
        log.put("elapsed",240)
        assertEquals(DayMark.COMPLETE,data.historyRows(listOf(log),true).single().result.mark)
    }
}
