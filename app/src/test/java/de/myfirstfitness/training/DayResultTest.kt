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
        assertEquals(DayResult("03:55",true),db.dayResult(planned))
        assertEquals(db.dayResult(planned),db.dayResult(free))
    }

    @Test fun incompleteAndUnresolvedRemainDistinct() {
        val log=newLog(session).put("elapsed",60).put("manual",true)
        assertEquals(DayResult("01:00 · Teilweise absolviert",false),db.dayResult(log))
        assertEquals(DayResult("Messwerte ausstehend",false),db.dayResult(log.put("pending",true)))
        val free=newLog(JSONObject().put("sport","Laufen")).put("ambiguous",true)
        assertFalse(db.dayResult(free).completed)
    }

    @Test fun confirmedSwimWithoutMeasurementsIsComplete() {
        val swim=newLog(session.put("sport","Schwimmen")).put("manual",true).swimTotals("","")!!
        assertEquals(DayResult("Ohne Zeitangabe",true),db.dayResult(swim))
    }
}
