package de.myfirstfitness.training

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MorningTest {
    private val today=LocalDate.parse("2026-12-28")
    private fun runLog(id:String)=JSONObject().put("id",id).put("sport","Laufen")
        .put("date",today.minusDays(1).toString()).put("note","Behalten")

    @Test fun saveCheckWithSeparateKneeScoresAndPreserveExistingData() {
        val db=mapOf("check:$today" to JSONObject().put("Motivation",7),
            "log:a" to runLog("a").put("nextKnee",4),"log:b" to runLog("b"),
            "log:c" to runLog("c").put("nextKnee",3))
        val saved=db+db.morningUpdates(today,mapOf("Müdigkeit" to 2),mapOf("a" to 0,"b" to 5,"c" to null))
        assertEquals(7,saved.getValue("check:$today").getInt("Motivation"))
        assertEquals(2,saved.getValue("check:$today").getInt("Müdigkeit"))
        assertEquals(0,saved.getValue("log:a").getInt("nextKnee"))
        assertEquals("Behalten",saved.getValue("log:a").str("note"))
        assertEquals(5,saved.getValue("log:b").getInt("nextKnee"))
        assertEquals(3,saved.getValue("log:c").getInt("nextKnee"))
    }

    @Test fun saveDefaultZeroOnlyForDisplayedRunsFromYesterday() {
        val db=mapOf("log:a" to runLog("a"),"log:b" to runLog("b").put("date",today.toString()),
            "log:c" to runLog("c").put("sport","Radfahren"),"log:d" to runLog("d"))
        val updates=db.morningUpdates(today,emptyMap(),mapOf("a" to null,"b" to 1,"c" to 1,"deleted" to 3))
        assertEquals(setOf("check:$today","log:a"),updates.keys)
        assertEquals(0,updates.getValue("log:a").getInt("nextKnee"))
        assertEquals(setOf("check:$today"),emptyMap<String,JSONObject>().morningUpdates(today,emptyMap(),emptyMap()).keys)
    }
}
