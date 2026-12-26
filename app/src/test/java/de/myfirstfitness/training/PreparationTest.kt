package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PreparationTest {
    private fun session()=newLog(JSONObject().put("sport","Krafttraining")
        .put("steps",JSONArray()
            .put(JSONObject().put("name","Pause").put("seconds",45))
            .put(JSONObject().put("name","Sit-ups").put("reps",10))
            .put(JSONObject().put("name","Laufen").put("meters",500).put("low",120).put("high",140))))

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

    @Test fun signalOnlyAnnouncesSustainedDropoutsOnce() {
        val signal=PulseSignal()
        assertNull(signal.check(12000))
        assertNull(signal.sample(13000))
        assertNull(signal.check(22999))
        assertNull(signal.sample(22999))
        assertEquals("Pulssignal verloren",signal.check(32999))
        assertNull(signal.check(50000))
        assertEquals("Pulssignal wieder da",signal.sample(51000))
        assertNull(signal.sample(52000))
        signal.reset()
        assertNull(signal.check(90000))
        assertNull(signal.sample(91000))
    }
}
