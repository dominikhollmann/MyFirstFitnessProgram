package de.myfirstfitness.training

import java.time.LocalDate
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    private val date=LocalDate.of(2028,4,2)
    private val plan=JSONObject(example(date,"initial"))
    private val ride=plan.items("sessions").first()

    @Test fun previousRetainsProgressAndRawTotals() {
        val log=newLog(ride,date)
        assertFalse(log.previousPhase())
        log.put("elapsed",55).put("meters",130.0).finishPhase()
        log.put("elapsed",58).put("meters",145.0).put("paused",true)
        assertTrue(log.previousPhase())
        assertEquals(55L,log.phaseTime())
        assertEquals(58,log.getInt("elapsed"))
        assertEquals(145.0,log.getDouble("meters"),0.01)
        assertEquals(15.0,log.getDouble("startMeters"),0.01)
        assertTrue(log.getBoolean("paused"))
        assertFalse(ride.steps().first().has("actual"))
    }
    @Test fun completedTimedStepRestartsWithoutLoop() {
        val log=newLog(ride,date).put("elapsed",600)
        log.finishPhase()
        log.put("complete",true)
        assertTrue(log.previousPhase())
        assertFalse(log.optBoolean("complete"))
        assertEquals(0L,log.phaseTime())
    }
    @Test fun previousRemembersRepetitions() {
        val log=newLog(plan.items("sessions")[1],date)
        log.finishPhase()
        log.steps()[0].put("actualReps",8)
        log.previousPhase()
        log.finishPhase()
        assertEquals(8,log.steps()[0].getInt("actualReps"))
    }
    @Test fun historyEditsAreValidatedAndKeepOriginals() {
        val log=newLog(ride,date).put("elapsed",123).put("meters",1520)
        assertNull(log.correctTotals("2:65","3"))
        assertNull(log.correctTotals("00:00","4"))
        assertNull(log.correctTotals("12:09","-4"))
        val edited=log.correctTotals("21:03","4,7")!!
        assertEquals(1263,edited.getInt("elapsed"))
        assertEquals(4700,edited.getInt("meters"))
        val second=edited.correctTotals("50:00","")!!
        assertFalse(second.has("meters"))
        assertEquals(123,second.getJSONObject("originalTotals").getInt("elapsed"))
        assertEquals(1520,second.getJSONObject("originalTotals").getInt("meters"))
        assertEquals(123,log.getInt("elapsed"))
    }
    @Test fun distanceOnlyMatchingUsesDayAndBothLimits() {
        ride.put("steps",JSONArray().put(JSONObject().put("meters",1500).put("name","Anfahrt"))
            .put(JSONObject().put("seconds",60).put("name","Pause"))
            .put(JSONObject().put("meters",3500).put("name","Rückweg")))
        assertEquals("5 km",ride.targetLabel())
        assertEquals("1,5 km",stepLabel(ride.steps().first()))
        for(meters in listOf(4249,4250,5000,5750,5751)) {
            val free=newLog(JSONObject().put("sport","Radfahren"),date).put("meters",meters)
            mapOf("plan" to plan).assign(free)
            assertEquals(meters in 4250..5750,free.isTraining())
            assertEquals(!free.isTraining(),free.optBoolean("ambiguous"))
        }
    }
    @Test fun compactChangeAvoidsDuplicatingExercise() {
        val a=JSONObject().put("name","Plank").put("seconds",30)
        assertEquals("Plank · 30 Sek. → 20 Sek.",stepChange(a,a.copyJson().put("seconds",20)))
        assertEquals("Ohne Plan",emptyMap<String,JSONObject>().status(JSONObject()))
    }
}
