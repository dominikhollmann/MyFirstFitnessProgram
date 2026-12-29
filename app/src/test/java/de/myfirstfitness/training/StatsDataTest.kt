package de.myfirstfitness.training

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class StatsDataTest {
    private val today=LocalDate.of(2027,1,6)
    private fun session(id:String="",sport:String="Laufen",day:LocalDate=today)=
        JSONObject().put("id",id).put("sport",sport).put("date",day.toString())
    private fun Data.stats(sport:String?=null,scope:PlanScope=PlanScope.ALL,period:StatsPeriod=StatsPeriod.WEEKS)=
        statistics(today,period,sport,scope)

    @Test fun weeksCoverExactly28DaysAndCompareEqualPeriod() {
        val db=listOf(0,6,7,27,28,55,56).associate { age ->
            "log:$age" to newLog(session(),today.minusDays(age.toLong())).put("elapsed",60)
        }
        val stats=db.stats()
        assertEquals(listOf(60L,0L,60L,120L),stats.buckets.map { it.seconds })
        assertEquals(120L,stats.previous)
        assertEquals(420L,db.stats(period=StatsPeriod.ALL).buckets.sumOf { it.seconds })
        assertEquals(420L,db.stats(period=StatsPeriod.YEAR).buckets.sumOf { it.seconds })
    }

    @Test fun skippedAndUnresolvedAreDistinctAndLinkedActivityWins() {
        val past=today.minusDays(1)
        val run=session("test",day=past).put("steps",JSONArray().put(JSONObject().put("seconds",240)))
        val plan=JSONObject().put("sessions",JSONArray(listOf(run,session("missing",day=past),session("today"),session("later",day=today.plusDays(1)))))
        val db=mapOf("plan" to plan,"skip:test" to run)
        assertEquals(listOf(0,0,1,1),db.stats().outcomes)
        assertEquals(0,db.stats(scope=PlanScope.FREE).outcomes.sum())
        val log=newLog(run,past).put("elapsed",60).put("manual",true)
        val linked=db+("log:a" to log)
        assertEquals(listOf(0,1,0,1),linked.stats().outcomes)
        log.put("elapsed",240)
        assertEquals(listOf(1,0,0,1),linked.stats().outcomes)
        assertTrue(linked.stats(scope=PlanScope.FREE).total.activities.isEmpty())
    }

    @Test fun comboCountsOnceAndSplitsTimeAndPace() {
        val blocks=JSONArray().put(session(sport="Radfahren").put("elapsed",900).put("meters",5000))
            .put(session().put("elapsed",300).put("meters",1000))
        val db=mapOf("log:1" to newLog(session(),today).put("steps",blocks).put("blockResults",blocks).put("fit",3))
        assertEquals(1200L,db.stats().total.seconds)
        assertEquals(1,db.stats().total.activities.size)
        assertEquals(listOf(3),db.stats().ratings)
        assertEquals(300.0,db.stats("Laufen").total.rate("Laufen")!!,0.01)
        assertEquals(20.0,db.stats("Radfahren").total.rate("Radfahren")!!,0.01)
    }

    @Test fun missingValuesNeverCountAsZeroOrDistortTempo() {
        val db=mapOf("log:a" to session(sport="Schwimmen").put("elapsed",600).put("meters",500),
            "log:b" to session(sport="Schwimmen").put("meters",1500),
            "log:c" to session(sport="Schwimmen").put("elapsed",600),
            "check:$today" to JSONObject().put("Motivation",0))
        val total=db.stats().total
        assertEquals(120.0,total.rate("Schwimmen")!!,0.01)
        assertEquals(0.0,total.checks.meanScore("Motivation")!!,0.01)
        assertNull(total.checks.meanScore("Muskelkater"))
    }

    @Test fun effortNeedsMeasuredSpeedPulseAndSlope() {
        val rows=JSONArray("[[0,30,140,100,12,0,0,1],[30,30,150,90,10.8,0,0,-1],[60,30,152,90,10,0,0,0],[90,30,145,100,12,0,0,null],[120,30,145,90,null,0,0,0]]")
        assertEquals(Effort(60.0,190.0,null),JSONObject().put("series",rows).flatEffort())
    }

    @Test fun strengthUsesActualSetsOnly() {
        val steps=JSONArray().put(JSONObject().put("name","Plank").put("actual",25))
            .put(JSONObject().put("name","Pause").put("actual",30))
            .put(JSONObject().put("name","Sit-ups").put("actual",40).put("actualReps",5))
            .put(JSONObject().put("name","Plank").put("seconds",60))
        val db=mapOf("log:a" to session(sport="Krafttraining").put("steps",steps))
        assertEquals(listOf(25,5),db.stats().exerciseScores().values.flatten().map { it.value })
    }
}
