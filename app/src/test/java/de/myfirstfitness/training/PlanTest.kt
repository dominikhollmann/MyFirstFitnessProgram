package de.myfirstfitness.training

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PlanTest {
    @Test fun manualInputAllowsOnlyWholeMinutesAndDecimalDistances() {
        listOf("", "30", "120").forEach { assertTrue(minuteInput.matches(it)) }
        listOf("-5", "1.5", "2,5", "30 min").forEach { assertFalse(minuteInput.matches(it)) }
        listOf("", "4", "4,", "4,5", "4.5").forEach { assertTrue(distanceInput.matches(it)) }
        listOf("-1", "4,5.1", "1e2", "4 km").forEach { assertFalse(distanceInput.matches(it)) }
    }

    @Test fun manualNoteSurvivesSummaryWithoutLocations() {
        val log = newLog(JSONObject().put("sport","Wandern"), today)
            .put("manual",true).put("note","Testnotiz")
        val exported = mapOf("log:test" to log).summary().items("activities").single()
        assertEquals("Testnotiz",exported.getString("note"))
    }

    @Test fun ambiguousFreeSessionNeedsConfirmation() {
        val p=read(fixture())
        val whenStarted=today.atTime(17,5).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val log=newLog(JSONObject().put("sport","Radfahren"),today).put("elapsed",2700).put("started",whenStarted)
        val data=mapOf("plan" to p)
        assertEquals(1,data.candidates(log).size)
        p.getJSONArray("sessions").put(p.items("sessions").first().copyJson().put("id","another"))
        assertEquals(2,data.candidates(log).size)
        log.put("elapsed",120)
        data.assign(log)
        assertTrue(log.optBoolean("ambiguous"))
        assertFalse(log.isTraining())
    }

    @Test fun checkCoordinatesAndPlannedNotification() {
        val p=fixture()
        val s=p.items("sessions").first()
        s.put("location",JSONObject().put("latitude",50)).put("until","18:00").put("remind",10)
        val data=mapOf("plan" to read(p))
        assertFalse(data.summary().toString().contains("latitude"))
        assertTrue(data.summary(true).toString().contains("latitude"))
        assertEquals(listOf(today.atTime(16,50),today.atTime(17,45)),reminderTimes(s))
    }
    private val today=LocalDate.of(2028,2,29)
    private fun fixture() = JSONObject(example(today,"initial"))
    private fun read(p:JSONObject) = readPlan(p.toString(),JSONObject())
    private fun reject(change:(JSONObject)->Unit) {
        val p=fixture()
        change(p)
        assertThrows(Exception::class.java) {read(p)}
    }

    @Test fun demoRoundTrip() {
        val plan=read(fixture())
        assertEquals(2,plan.onDay(today).size)
        assertEquals(2700L,plan.onDay(today).first().seconds())
        assertEquals(0,plan.onDay(today.plusDays(1)).size)
        assertNull(plan.goalLabel(today))
    }

    @Test fun invalidChanges() {
        reject {it.put("basePlanId","stale")}
        reject {it.put("schemaVersion",88)}
        reject {it.items("sessions")[0].put("date","2028-02-31")}
        reject {it.items("sessions")[0].put("time","24:00")}
        reject {it.getJSONArray("sessions").put(it.items("sessions").first())}
        reject {it.items("sessions")[0].steps()[0].put("seconds",0)}
        reject {it.items("sessions")[0].steps()[0].put("reps",1)}
        reject {it.items("sessions")[0].steps()[0].put("low",150).put("high",149)}
    }

    @Test fun goalChangeDoesNotRequireReinstall() {
        val g=JSONObject().put("label","Beispiel").put("date",today)
        val p=read(fixture().put("config",JSONObject().put("goal",g)))
        val next=fixture().put("basePlanId",p.str("proposalId")).put("proposalId","update")
        assertEquals("Beispiel · Heute",readPlan(next.toString(),p).goalLabel(today))
        next.put("config",JSONObject().put("goal",JSONObject.NULL))
        assertNull(readPlan(next.toString(),p).goalLabel(today))
        assertEquals("Beispiel · Heute",p.goalLabel(today))
    }

    @Test fun repetitionAndPause() {
        val live=newLog(read(fixture()).onDay(today).last(),today)
        live.put("elapsed",28)
        live.finishPhase()
        live.put("elapsed",33)
        live.steps().first().put("actualReps",8)
        assertEquals(5L,live.phaseTime())
        assertEquals(8,live.steps().first().getInt("actualReps"))
        assertEquals("Pause",live.currentStep()?.getString("name"))
    }

    @Test fun returnDistanceAccountsForIntervals() {
        val steps=listOf(JSONObject().put("seconds",200),JSONObject().put("seconds",100).put("speedMps",1.0))
        assertFalse(turnDue(200.0,100,steps,0,100,200.0))
        assertTrue(turnDue(260.0,130,steps,0,130,260.0))
        val track=listOf(JSONObject().put("meters",5000))
        assertFalse(turnDue(2499.0,1000,track,0,1000,2499.0))
        assertTrue(turnDue(2500.0,1001,track,0,1001,2500.0))
    }

    @Test fun feedbackInSummaryWithoutCoordinates() {
        val activity=newLog(JSONObject().put("sport","Laufen"),today).put("nextKnee",2).put("targetLat",50.0)
        val data=mapOf("log:1" to activity)
        val s=data.summary().items("activities").single()
        assertEquals(2,s.getInt("nextKnee"))
        assertFalse(s.has("targetLat"))
        assertFalse(s.has("source"))
        assertTrue(activity.has("targetLat"))
    }
}
