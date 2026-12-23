package de.myfirstfitness.training

import java.time.*
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class FlexibleTest {
    private val day=LocalDate.of(2028,1,1)
    private val plan=JSONObject(example(day,"initial"))
    private val bike=plan.items("sessions")[0]
    private val strength=plan.items("sessions")[1]
    private val db=mapOf("plan" to plan)
    private fun read()=readPlan(plan.toString(),JSONObject())
    private fun free(seconds:Int)=newLog(JSONObject().put("sport","Radfahren"),day)
        .put("elapsed",seconds).put("started",day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())

    @Test fun noClockRequired() {
        bike.remove("time")
        strength.remove("time")
        strength.put("period","Abends").put("after",bike.str("id")).put("direct",true)
        bike.put("occasion","Heimweg")
        assertEquals("Heimweg",read().onDay(day).first().slot())
        assertTrue(reminderTimes(bike).isEmpty())
        assertTrue(db.timing(strength).waitRecommended)
        assertTrue(db.timing(strength).label.startsWith("Direkt"))
        bike.put("after",strength.str("id"))
        assertThrows(IllegalArgumentException::class.java) {read()}
    }

    @Test fun orderAndRestUseActualFinish() {
        strength.put("after",bike.str("id")).put("gapMinutes",120)
        val end=Instant.parse("2028-01-01T10:00:00Z")
        val data=db+("log:a" to newLog(bike,day).put("ended",end.toEpochMilli()))
        assertTrue(data.timing(strength,end.plusSeconds(7199)).waitRecommended)
        assertFalse(data.timing(strength,end.plusSeconds(7200)).waitRecommended)
        strength.put("direct",true)
        assertThrows(IllegalArgumentException::class.java) {read()}
    }

    @Test fun assignmentIgnoresHourAndAsksOutsideLimits() {
        for(n in listOf(1890,2700,3645)) {
            val log=free(n)
            db.assign(log)
            assertEquals(bike.str("id"),log.str("planId"))
            assertFalse(log.optBoolean("ambiguous"))
        }
        for(n in listOf(0,1889,3646)) {
            val log=free(n)
            db.assign(log)
            assertFalse(log.isTraining())
            assertTrue(log.getBoolean("ambiguous"))
        }
        val other=free(2700).put("date",day.plusDays(1))
        db.assign(other)
        assertFalse(other.isTraining())
        assertFalse(other.getBoolean("ambiguous"))
    }

    @Test fun multipleChoicesEvenIfOnlyOneFits() {
        plan.getJSONArray("sessions").put(bike.copyJson().put("id","second")
            .put("steps",JSONArray().put(JSONObject().put("seconds",60))))
        val log=free(2700)
        db.assign(log)
        assertTrue(log.optBoolean("ambiguous"))
        assertFalse(log.isTraining())
    }

    @Test fun completionAndExport() {
        assertFalse(bike.partial(free(2565)))
        assertTrue(bike.partial(free(2564)))
        val short=bike.copyJson().put("steps",JSONArray().put(JSONObject().put("seconds",120)))
        assertFalse(short.partial(free(90)))
        assertTrue(short.partial(free(89)))
        val log=free(2000)
        db.assign(log)
        val exported=(db+("log:x" to log)).summary().items("activities").single()
        assertEquals("Teilweise absolviert",exported.str("status"))
    }

    @Test fun pausedAdvanceAndCorrectedReps() {
        val log=newLog(strength.copyJson(),day).put("paused",true)
        log.finishPhase()
        assertTrue(log.getBoolean("paused"))
        assertEquals(0L,log.phaseTime())
        log.put("elapsed",45).finishPhase()
        log.put("elapsed",75).finishPhase()
        assertFalse(strength.partial(log))
        log.steps().first().put("actualReps",8)
        assertTrue(strength.partial(log))
    }

    @Test fun changesAndDuplicateMessages() {
        assertEquals("Neu",changeKind(null,bike))
        assertEquals("Entfernt",changeKind(bike,null))
        assertEquals("Unverändert",changeKind(bike,bike.copyJson()))
        assertEquals("Verschoben",changeKind(bike,bike.copyJson().put("time","08:00")))
        val changed=bike.copyJson()
        changed.steps().first().put("seconds",59)
        assertEquals("Geändert",changeKind(bike,changed))
        val active=read()
        val error=assertThrows(IllegalArgumentException::class.java) {readPlan(plan.toString(),active)}
        assertTrue(importError(error).contains("bereits aktiv"))
    }

    @Test fun gpsAndCountdown() {
        assertEquals(FixAction.RESET,movement(12f,2.0,8f,9f,0.1f))
        assertEquals(FixAction.HOLD,movement(4f,3.0,12f,8f,null))
        assertEquals(FixAction.COUNT,movement(6f,4.0,4f,5f,1.5f))
        assertEquals(FixAction.HOLD,movement(100f,1.0,4f,4f,3f))
        assertEquals(FixAction.RESET,movement(60f,50.0,4f,4f,3f))
        assertNull(warning("Plank",10,10))
        assertNull(warning("Plank",30,9))
        assertEquals("Noch zehn Sekunden.",warning("Plank",30,10))
        assertTrue(warning("Pause",45,10)!!.contains("bereit"))
    }
}
