package de.myfirstfitness.training

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PlanSetsTest {
    private fun swim(m:Int)=JSONObject().put("name","Kraul").put("meters",m).put("sport","Schwimmen")
    private fun rest(s:Int=20)=JSONObject().put("name","Pause").put("seconds",s).put("rest",true).put("sport","Schwimmen")

    @Test fun adjacentSeriesWithWarmup() {
        val plan=listOf(swim(200))+List(4) { listOf(swim(50),rest()) }.flatten()+
            List(4) { listOf(swim(100),rest()) }.flatten()
        val sets=planSets(plan)
        assertEquals(listOf(1,4,4),sets.map { it.count })
        assertEquals("4 × 50 m + 20 s Pause",sets[1].heading())
        assertEquals("4 × 100 m + 20 s Pause",sets[2].heading())
        assertEquals(17,plan.size)
    }

    @Test fun noExtraRest() {
        for(n in 2..4) {
            val steps=List(n) { listOf(swim(50),rest()) }.flatten().dropLast(1)+swim(200)
            val sets=planSets(steps)
            assertEquals("$n × 50 m · 20 s Pause dazwischen",sets.first().heading())
            assertEquals(200,sets.last().steps.single().getInt("meters"))
        }
    }

    @Test fun differentTargetsAndLinksStaySeparate() {
        val steps=listOf(swim(50),rest(),swim(50),rest(30),swim(50).put("link","https://example.org"),
            swim(50).put("low",120).put("high",150),swim(50).put("blockIndex",1))
        assertTrue(planSets(steps).all { it.count==1 })
    }

    @Test fun compoundRoundsAndSimpleRepetitions() {
        val round=listOf(swim(50),rest(),swim(100),rest())
        assertEquals("3 Runden",planSets(round+round+round).single().heading())
        assertEquals("3 × 50 m",planSets(List(3) { swim(50) }).single().heading())
    }
}
