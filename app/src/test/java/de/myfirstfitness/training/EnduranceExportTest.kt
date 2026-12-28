package de.myfirstfitness.training

import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class EnduranceExportTest {
    private val today=LocalDate.parse("2026-12-28")
    private val start=1800000000000L
    private fun log(seconds:Int)=JSONObject().put("date",today.toString()).put("sport","Laufen")
        .put("id","private-session").put("elapsed",seconds).put("meters",5*seconds)
        .put("started",start).put("ended",start+seconds*1000)
    private fun point(i:Int,height:Double?=500.0+i*0.25)=Point("private-session",start+i*1000,
        45.123456+i*5/111195.0,12.345678,height,2f,5f)
    private fun pulse(i:Int,bpm:Int)=Pulse("private-session",start+i*1000,i*1000L,0,bpm,0,0)
    private fun export(log:JSONObject,points:List<Point>,pulse:List<Pulse>)=runBlocking {
        mapOf("log:1" to log).withEndurance(today,"Bereit",{ points },{ pulse })
    }
    private fun JSONObject.part()=items("activities").single().items("endurance").single()

    @Test fun detailsShareWindowsAndRespectSportAndSectionDurations() {
        val s=log(95).put("steps",JSONArray("""[{"name":"Locker","actual":15},{"name":"Tempo","actual":80}]"""))
        val points=(0..95).map { point(it) }
        val samples=(0..94).map { pulse(it,133) }
        val run=s.detailParts(points,samples).single()
        assertEquals(export(s,points,samples).part().getJSONArray("series").toString(),run.report.getJSONArray("series").toString())
        assertEquals("03:20".removePrefix("0"),tempoText(run.windows.first().tempo,true))
        assertEquals(5.0,run.windows.last().duration,0.0)
        assertEquals(15L,run.phases.last().start)
        assertEquals(95L,run.phases.last().end)
        assertEquals(points[15].world(),run.location(15.0))
        val bike=s.put("sport","Radfahren").detailParts(points,samples).single()
        assertEquals("18,0",tempoText(bike.windows.first().tempo,false))
    }

    @Test fun detailMapDoesNotBridgeSignalLossOrGuessMissingData() {
        val points=(0..15).map {point(it,null)}+(45..60).map {point(it,null)}
        val part=log(60).detailParts(points,emptyList()).single()
        assertNull(part.location(30.0))
        assertTrue(part.windows.all { it.height==null && it.bpm==null && it.tempo==null })
        assertTrue(part.report.items("splits").isEmpty())
        assertTrue(log(60).detailParts(emptyList(),emptyList()).isEmpty())
    }

    @Test fun mapRequestsUseOutdoorWithoutTrackOrKeyInBaseAddress() {
        assertEquals("https://api.maptiler.com/maps/outdoor-v4/256/1/1/0.png",Tile(1,1,0,false).address())
        assertEquals("https://api.maptiler.com/maps/outdoor-v4-dark/256/1/1/0.png",Tile(1,1,0,true).address())
    }

    @Test fun splitTimeSeriesAndPrivacy() {
        val log=log(215).apply { appendClock(start,0) }
        val doc=export(log,(0..215).map { point(it) },(0..214).map { pulse(it,if(it<200) 135 else 122) })
        val part=doc.part()
        val series=part.getJSONArray("series")
        assertEquals(8,series.length())
        assertEquals(5,series.getJSONArray(7).getInt(1))
        assertEquals(18.0,series.getJSONArray(2).getDouble(4),0.1)
        assertEquals(5.0,series.getJSONArray(2).getDouble(7),0.3)
        assertEquals(53.75,part.getDouble("ascentM"),1.0)
        assertEquals(0,part.getInt("descentM"))
        val splits=part.items("splits")
        assertEquals(2,splits.size)
        assertEquals(200,splits.first().getInt("seconds"))
        assertEquals(135,splits.first().getInt("avgBpm"))
        assertEquals(75,splits.last().getInt("meters"))
        assertEquals(122,splits.last().getInt("avgBpm"))
        for(secret in listOf("private-session","45.123456","12.345678","latitude","altitude","stamp","routeClock","elapsedMs",start.toString()))
            assertFalse(secret,doc.toString().contains(secret))
    }

    @Test fun pauseAndAltitudeJumpAreNotMovement() {
        val log=log(60).put("ended",start+180000)
        val route=(0..30).map { point(it,510.0) }+(150..180).map { point(it,880.0) }
        assertTrue(log.travel(route,60000).isEmpty())
        log.appendClock(start,0)
        log.appendClock(start+150000,30000)
        val part=export(log,route,emptyList()).part()
        assertEquals(0,part.getInt("ascentM"))
        assertEquals(300,part.items("splits").single().getInt("meters"))
        assertEquals(2,part.getJSONArray("series").length())
    }

    @Test fun noInventedElevationOrSinglePulseOrSplitAcrossGap() {
        val route=(0..15).map { point(it,null) }+(45..60).map { point(it,null) }
        val part=export(log(60),route,listOf(pulse(4,199))).part()
        val row=part.getJSONArray("series").getJSONArray(0)
        assertTrue(row.isNull(2) && row.isNull(4) && row.isNull(7))
        assertFalse(part.has("ascentM") || part.has("splits"))
        assertFalse(part.toString().contains("199"))
    }

    @Test fun descentWithIsolatedSpike() {
        val part=export(log(60),(0..60).map { point(it,if(it==15) 780.0 else 500-it*0.25) },emptyList()).part()
        assertEquals(15.0,part.getDouble("descentM"),1.0)
        assertTrue(part.getJSONArray("series").getJSONArray(0).getDouble(7)<0)
    }

    @Test fun recoveryAndPaceOnlyDuringRecording() {
        val log=log(150).put("steps",JSONArray("""[{"actual":30,"minMps":4,"maxMps":6},{"actual":120}]"""))
        val samples=(0..149).map { pulse(it,when { it<30 -> 165; it<90 -> 145; else -> 130 }) }
        val doc=export(log,(0..150).map { point(it) },samples)
        val recovery=doc.part().items("recovery").single()
        assertEquals(20,recovery.getInt("drop60Bpm"))
        assertEquals(35,recovery.getInt("drop120Bpm"))
        assertEquals(30,doc.items("activities").single().items("steps").first().getJSONArray("speedSeconds").getInt(1))
        val paused=samples.map { if(it.elapsedMs>40000) it.copy(stamp=it.stamp+20000) else it }
        assertTrue(export(log,emptyList(),paused).part().items("recovery").isEmpty())
    }

    @Test fun comboSkipsStrengthAndResetsClock() {
        val log=log(60).put("blockResults",JSONArray("""[{"elapsed":30,"sport":"Krafttraining"},
            {"elapsed":30,"sport":"Radfahren","blockIndex":1}]"""))
        val part=export(log,emptyList(),(0..59).map { pulse(it,if(it<30) 100 else 140) }).part()
        assertEquals("Radfahren",part.str("sport"))
        val row=part.getJSONArray("series").getJSONArray(0)
        assertEquals(0,row.getInt(0))
        assertEquals(140,row.getInt(2))
        assertTrue(row.isNull(3))
    }

    @Test fun weeksKneesAndManualEntries() {
        val db=mapOf("log:a" to log(300).put("date","2026-11-15").put("knees",0).put("nextKnee",3),
            "log:b" to log(600).put("date","2026-11-16"),"log:c" to log(150).put("manual",true))
        val doc=runBlocking { db.withEndurance(today,"Bereit",{ error("route") },{ error("pulse") }) }
        assertEquals(listOf("2026-11-16","2026-11-09"),doc.items("older").map { it.str("weekStart") })
        assertEquals(0,doc.items("kneeHistory").single().getInt("knees"))
        assertEquals(3,doc.items("kneeHistory").single().getInt("nextKnee"))
        assertFalse(doc.items("activities").single().has("endurance"))
    }
}
