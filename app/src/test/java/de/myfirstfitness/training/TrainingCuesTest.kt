package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TrainingCuesTest {
    private fun session()=newLog(JSONObject().put("sport","Krafttraining")
        .put("steps",JSONArray()
            .put(JSONObject().put("name","Pause").put("seconds",45))
            .put(JSONObject().put("name","Sit-ups").put("reps",10))
            .put(JSONObject().put("name","Laufen").put("meters",500).put("low",120).put("high",140))))

    @Test fun instructionsFollowActualProgress() {
        val s=session()
        assertEquals(Cue("1/3 · Pause","45 Sek. · Danach: Sit-ups"),s.currentCue())
        s.put("elapsed",45).finishPhase()
        assertEquals(Cue("2/3 · Sit-ups","10 Wdh."),s.currentCue())
        s.finishPhase()
        s.put("meters",200)
        assertEquals(Cue("3/3 · Laufen","300 m · 120–140 bpm"),s.currentCue())
        s.put("paused",true)
        assertEquals("Training pausiert",s.currentCue().title)
        assertTrue(s.previousPhase())
        assertTrue(s.currentCue().detail.contains("Sit-ups"))
        s.put("complete",true)
        assertTrue(s.currentCue().title.contains("Abschnitte"))
        assertTrue(s.endCue().detail.contains("00:45"))
    }

    @Test fun freeAndTimeBased() {
        val s=newLog(JSONObject().put("sport","Laufen"))
        assertEquals("Laufen",s.currentCue().title)
        val timed=session()
        timed.currentStep()!!.put("seconds",180)
        assertTrue(timed.currentCue().detail.startsWith("3 Min."))
        timed.put("elapsed",30)
        assertTrue(timed.currentCue().detail.startsWith("02:30"))
    }

    @Test fun onlyWaitForConfiguredSensorsOnNewSessions() {
        assertFalse(needsPreparation(false,false,false))
        assertFalse(needsPreparation(true,true,true))
        assertTrue(needsPreparation(false,true,false))
        assertTrue(needsPreparation(false,false,true))
        val s=session().put("preparing",true).put("waitPulse",true).put("gpsEnabled",true)
        assertFalse(s.sensorsReady())
        s.put("pulseBpm",94)
        assertFalse(s.sensorsReady())
        s.put("gps",true)
        assertTrue(s.sensorsReady())
        s.remove("pulseBpm")
        assertFalse(s.sensorsReady())
        s.startRecording(10000L)
        assertFalse(s.has("preparing"))
        assertFalse(s.has("waitPulse"))
        assertEquals(10000L,s.getLong("started"))
        assertEquals(0,s.getInt("elapsed"))
    }

    @Test fun eitherSensorAlone() {
        assertTrue(session().put("waitPulse",true).put("pulseBpm",97).sensorsReady())
        assertTrue(session().put("gpsEnabled",true).put("gps",true).sensorsReady())
        assertFalse(session().put("gpsEnabled",true).sensorsReady())
        assertFalse(session().put("waitPulse",true).sensorsReady())
    }

    @Test fun optionalCues() {
        assertTrue(emptyMap<String,JSONObject>().cuesEnabled())
        assertFalse(mapOf("watchSettings" to JSONObject().put("enabled",false)).cuesEnabled())
    }
}
