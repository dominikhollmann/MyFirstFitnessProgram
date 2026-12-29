package de.myfirstfitness.training

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RouteFilterTest {
    @Test fun liveUsesInterpolatedDistanceAndForgetsOutages() {
        val guide=SpeedGuide()
        for(i in 0..4) guide.accept(null,i*4000L,i*8.0)
        assertEquals(2.0,guide.accept(null,18000,36.0).first!!,0.0001)
        assertNull(guide.accept(null,25000,41.0).first)
    }

    @Test fun preserveDistanceAndSeparateShortIntervalsAndPauses() {
        val raw=(0..29).map { i ->
            Travel(i*1000L,(i+1)*1000L,when {
                i<10 -> if(i%2==0) 1.0 else 3.0
                i<20 -> 5.0
                else -> 1.0
            },segment=if(i<20) 0 else 1)
        }
        val filtered=smoothTravel(raw,sortedSetOf(0L,10000L))
        assertEquals(80.0,filtered.sumOf { it.smoothMeters },0.001)
        assertTrue(filtered.take(10).all { abs(it.smoothMeters-2)<0.9 })
        assertTrue(filtered.drop(10).take(10).all { it.smoothMeters==5.0 })
        assertTrue(filtered.takeLast(10).all { it.smoothMeters==1.0 })
        val rows=Span("Laufen",0,0,30000,80.0).analysis(filtered,emptyList(),emptyList())!!.getJSONArray("series")
        assertEquals(10,rows.getJSONArray(0).getInt(1))
        assertEquals(7.2,rows.getJSONArray(0).getDouble(4),0.001)
    }

    @Test fun settlingFixesDoNotCreateAnInitialClimb() {
        val route=(0..60).map { i -> Point("a",1000L+i*1000,45+i*5/111195.0,10.0,
            if(i<3) 120.0 else 100.0,2f,5f) }
        val s=JSONObject().put("started",1000).put("ended",61000)
        val edges=s.travel(route,60000)
        assertTrue(edges.isNotEmpty())
        assertEquals(0.0 to 0.0,elevationTotals(edges))
    }

    @Test fun splitAcrossStepKeepsHeightAndDistance() {
        val halves=smoothTravel(listOf(Travel(0,4000,10.0,2.0)),sortedSetOf(1000L))
        assertEquals(2.5,halves.first().meters,0.0)
        assertEquals(1.5,halves.last().rise!!,0.0)
    }

    @Test fun ignoreMinorReversalsAndKeepSourcePrivate() {
        val edges=listOf(6.0,-3.0,5.0,-7.0).mapIndexed { i,r -> Travel(i*1000L,(i+1)*1000L,50.0,r) }
        assertEquals(8.0 to 7.0,elevationTotals(edges))
        assertEquals(11.0 to 10.0,elevationTotals(edges.map { it.copy(barometric=true) }))
        val points=(0..60).map { i -> Point("a",1000L+i*1000,45+i*5/111195.0,10.0,10.0+i,2f,5f,
            1002.77f,35f,0.1f) }
        val s=JSONObject().put("started",1000).put("ended",61000).put("elapsed",60).put("sport","Laufen")
        val part=s.endurance(points,emptyList(),JSONObject()).single()
        assertEquals("barometer",part.str("heightSource"))
        assertEquals(0,part.getInt("ascentM"))
        assertFalse(part.toString().contains("1002.77"))
        val gps=s.travel(points.map { it.copy(pressureHpa=null) },60000)
        assertTrue(gps.isNotEmpty() && gps.all { it.rise==null })
    }
}
