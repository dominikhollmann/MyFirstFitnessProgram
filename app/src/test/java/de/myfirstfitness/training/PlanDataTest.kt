package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class PlanDataTest {
    private val today=LocalDate.parse("2026-12-24")
    private fun session(id:String,offset:Long)=JSONObject().put("id",id).put("date",today.plusDays(offset).toString())
        .put("sport","Laufen").put("title","Locker").put("steps",JSONArray("""[{"name":"Joggen","seconds":600}]"""))
    private val a=session("a",-4)
    private val b=session("b",-2)
    private val c=session("c",1)
    private fun data(vararg items:JSONObject)=mutableMapOf("plan" to JSONObject().put("proposalId","v1")
        .put("sessions",JSONArray(items.toList())))
    private fun answer(s:JSONObject)=JSONObject().put("upsert",JSONArray().put(s)).put("remove",JSONArray())

    @Test fun missingIsNotSkippedAndRestDaysDoNotBreakStreak() {
        val db=data(a,b,c)
        db["skip:a"]=a
        assertEquals(listOf("b"),db.unconfirmed(today).map { it.str("id") })
        assertNull(db.returnKey(today))
        db["skip:b"]=b
        assertEquals("return:2026-12-20",db.returnKey(today))
        db["log:extra"]=JSONObject().put("date","2026-12-21")
        assertNull(db.returnKey(today))
    }
    @Test fun multipleSessionsCountOnlyOnce() {
        val db=data(a,session("b",-4))
        db["skip:a"]=a
        db["skip:b"]=b
        assertNull(db.returnKey(today))
    }
    @Test fun noLocationDataEvenWhenNested() {
        a.put("targetLat",12345).steps()[0].put("coordinates",12345)
        val db=data(a,b)
        db["log:1"]=a.copyJson().put("source",a).put("gpsPoints",12345).put("fit",5)
            .put("note","Gegenwind").put("effort",7).put("knees",2)
        db["profile"]=JSONObject().put("Ziele","Sprint").put("latitude",12345)
        val payload=db.trainingContext(today).toString()
        assertFalse(payload.contains("12345"))
        assertFalse(payload.contains("Sprint"))
        listOf("Gegenwind","fit","effort","knees","ungeklärt").forEach { assertTrue(payload.contains(it)) }
    }
    @Test fun proposalsPreserveUntouchedTrainingAndRequireCurrentBase() {
        val db=data(a,b,c)
        val p=db.applyPlanDelta(answer(session("c",2)),today)!!
        assertEquals(3,p.items("sessions").size)
        assertEquals("v1",p.str("basePlanId"))
        assertEquals("2026-12-25",db.plan().items("sessions").last().str("date"))
        assertThrows(IllegalArgumentException::class.java) {readPlan(p.toString(),JSONObject().put("proposalId","v2"))}
        assertThrows(IllegalArgumentException::class.java) {db.applyPlanDelta(answer(session("a",1)),today)}
        db["log:1"]=JSONObject().put("planId","c")
        assertThrows(IllegalArgumentException::class.java) {db.applyPlanDelta(answer(c),today)}
    }
    @Test fun invalidChangesRejected() {
        val db=data(c)
        assertThrows(IllegalArgumentException::class.java) {db.applyPlanDelta(answer(c.put("steps",JSONArray())),today)}
    }
}
