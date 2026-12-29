package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EnduranceTest {
    private fun log(sport:String="Laufen",vararg steps:JSONObject)=
        newLog(JSONObject().put("sport",sport).put("steps",JSONArray(steps.toList())))
            .put("gpsEnabled",true).put("gps",true).put("liveSpeed",3.0).put("elapsed",93)
    private fun pace()=JSONObject().put("meters",400).apply {
        setIntensity(JSONObject().put("typ","pace_km").put("von","05:30").put("bis","05:50"),"Laufen")
    }

    @Test fun freeRunAndRideShowTimeAndCurrentSpeed() {
        val run=EnduranceMetrics(log())
        assertEquals("5:35",run.primary.value)
        assertEquals("01:33",run.remaining.value)
        assertNull(run.target)
        val ride=EnduranceMetrics(log("Radfahren"))
        assertEquals("10,8",ride.primary.value)
        assertEquals("km/h",ride.primary.unit)
        assertEquals("1:00:05",elapsedLabel(3605))
    }

    @Test fun pulseTargetWithIndependentPaceAndTime() {
        val s=log("Laufen",JSONObject().put("low",135).put("high",150).put("seconds",180),
            JSONObject().put("name","Trabpause").put("seconds",120))
            .put("segmentStart",51).put("pulseBpm",143)
        val m=EnduranceMetrics(s)
        assertEquals("143",m.primary.value)
        assertEquals("5:35",m.other.value)
        assertEquals(0,m.target!!.direction)
        assertEquals("02:18",m.remaining.value)
        assertEquals("Trabpause · 2 min",m.next)
        assertEquals(1,EnduranceMetrics(s.put("pulseBpm",155)).target!!.direction)
        s.remove("pulseBpm")
        assertNull(EnduranceMetrics(s).target!!.position)
    }

    @Test fun fasterPaceIsOnRightAndDistanceIsRelativeToSection() {
        val s=log("Laufen",pace()).put("liveSpeed",1000.0/318).put("startMeters",3600).put("meters",3720.5)
            .put("pulseBpm",158)
        val m=EnduranceMetrics(s)
        assertEquals("5:20",m.primary.value)
        assertEquals("158",m.other.value)
        assertEquals(1,m.target!!.direction)
        assertTrue(m.target.position!!>.7f)
        assertEquals("280",m.remaining.value)
        assertEquals("3,72",m.distance)
        assertEquals(-1,EnduranceMetrics(s.put("liveSpeed",2.0)).target!!.direction)
        assertEquals("0",EnduranceMetrics(s.put("meters",4010)).remaining.value)
    }

    @Test fun missingGpsOrPauseCannotShowStaleSpeedOrGuidance() {
        val s=log("Radfahren",pace()).put("gps",false)
        val m=EnduranceMetrics(s)
        assertEquals("–",m.primary.value)
        assertNull(m.target!!.position)
        assertTrue(m.status.contains("GPS"))
        val paused=EnduranceMetrics(s.put("gps",true).put("paused",true))
        assertNull(paused.target!!.position)
        assertEquals("",paused.status)
    }

    @Test fun cyclingUsesOnlyThePlannedRangeForGuidance() {
        val x=JSONObject().put("seconds",600).apply {
            setIntensity(JSONObject().put("typ","geschwindigkeit").put("von",24).put("bis",28),"Radfahren")
        }
        val s=log("Radfahren",x).put("liveSpeed",26.4/3.6).put("pulseBpm",135)
        val m=EnduranceMetrics(s)
        assertEquals("26,4",m.primary.value)
        assertEquals("km/h",m.primary.unit)
        assertEquals(0,m.target!!.direction)
        assertEquals(m.target,EnduranceMetrics(s.put("pulseBpm",165)).target)
        val pulse=log("Radfahren",JSONObject().put("seconds",300).put("low",120).put("high",140))
            .put("pulseBpm",135)
        val primary=EnduranceMetrics(pulse)
        assertEquals("bpm",primary.primary.unit)
        assertEquals("km/h",primary.other.unit)
        assertEquals(primary.target,EnduranceMetrics(pulse.put("liveSpeed",11.0)).target)
    }

    @Test fun noSpeedAnnouncementsWithoutSpeedTarget() {
        for(step in listOf(null,JSONObject().put("low",120).put("high",150))) {
            val guide=SpeedGuide()
            for(i in 0..30) {
                val (speed,message)=guide.accept(step,i*1000L,3.0*i)
                assertNull(message)
                if(i>=5) assertEquals(3.0,speed!!,0.001)
            }
        }
    }

    @Test fun usesActiveSportAndLeavesTransitionsAndStrengthAlone() {
        val s=log("Krafttraining",JSONObject().put("sport","Radfahren").put("seconds",15),
            JSONObject().put("sport","Wechsel").put("transition",true),
            JSONObject().put("sport","Krafttraining").put("reps",10))
        assertTrue(s.useEnduranceDisplay())
        assertFalse(s.put("index",1).useEnduranceDisplay())
        assertFalse(s.put("index",2).useEnduranceDisplay())
        assertFalse(log().put("complete",true).useEnduranceDisplay())
        assertFalse(log().put("preparing",true).useEnduranceDisplay())
        assertFalse(log("Wandern").useEnduranceDisplay())
    }
}
