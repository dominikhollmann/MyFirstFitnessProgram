package de.myfirstfitness.training

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.system.measureNanoTime

class HistoryPerformanceTest {
    private val today=LocalDate.of(2026,12,31)
    private fun history(days:Int):Data=buildMap {
        repeat(days) { i ->
            val day=today.minusDays(i.toLong()).toString()
            val sport=listOf("Laufen","Radfahren","Krafttraining")[i%3]
            val steps=JSONArray()
            repeat(12) { n ->
                val step=JSONObject().put("actual",150).put("name","Test")
                if(i%3==2) step.put("exercise","standard-${n%2}").put("actualReps",n+1)
                steps.put(step)
            }
            put("log:$i",JSONObject().put("id","$i").put("date",day).put("started",(days-i)*86400000L)
                .put("sport",sport).put("elapsed",1800).put("steps",steps))
            put("check:$day",JSONObject().put("fatigue",3))
        }
    }

    @Test fun legacySetsKeepOrderAndRespectExplicitIds() {
        val plank=JSONObject().put("exercise","standard-0").put("name","Plank")
        val custom=JSONObject().put("exercise","custom").put("name","Plank")
        fun step(n:Int)=JSONObject().put("name","Plank").put("actual",20).put("actualReps",n)
        val steps=JSONArray().put(step(1)).put(step(2).put("exercise","custom"))
            .put(step(3).put("exercise","standard-0")).put(JSONObject().put("name","Plank"))
        val db=mapOf("log:1" to JSONObject().put("steps",steps).put("date","2026-01-01"))
        val scores=db.recentPerformances(listOf(plank,custom),12)
        assertEquals("2026-01-01 · 1 × / 3 ×",scores.getValue("standard-0").single())
        assertEquals("2026-01-01 · 2 ×",scores.getValue("custom").single())
    }

    @Test fun multiYearHistory() {
        val benchmark=System.getenv("TRAINING_BENCHMARK")=="1"
        for(years in if(benchmark) listOf(1,5,10) else listOf(5)) {
            val days=years*365
            val db=history(days)
            fun run(label:String, action:()->Unit) {
                action()
                if(benchmark) {
                    val times=List(7) { measureNanoTime(action) }.sorted()
                    println("BENCH $years $label ${times[3]/1000000.0} ms")
                }
            }
            run("agenda") {
                val index=AgendaIndex(db)
                assertEquals(days,index.dates(today,today).sumOf { index.additional(it).size })
            }
            run("stats") {
                val result=db.statistics(today,StatsPeriod.ALL,null,PlanScope.ALL)
                assertEquals(days*1800L,result.total.seconds)
                assertEquals(days,result.total.checks.size)
            }
            run("export") {
                val doc=db.driveSummary(today,"test")
                assertEquals(29,doc.items("activities").size)
                assertEquals(days-29,doc.items("older").sumOf { it.getInt("count") })
                val scores=doc.items("uebungen").single { it.str("id")=="standard-1" }.words("leistungen")
                assertEquals(12,scores.size)
                assertEquals("2026-12-29 · 2 × / 4 × / 6 × / 8 × / 10 × / 12 ×",scores.first())
                assertTrue(doc.toString().isNotEmpty())
            }
        }
    }
}
