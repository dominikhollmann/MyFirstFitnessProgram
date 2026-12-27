package de.myfirstfitness.training

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SwimTest {
    private val today=LocalDate.of(2028,2,29)
    private fun session()=JSONObject().put("id","pool").put("date",today.toString())
        .put("sport","Schwimmen").put("title","Schwimmen").put("steps",JSONArray())
    private fun plan(s:JSONObject)=emptyMap<String,JSONObject>().applyPlanDelta(
        JSONObject().put("upsert",JSONArray().put(s)).put("remove",JSONArray()),today)!!

    @Test fun clubAppointmentWithoutLiveTracking() {
        val s=plan(session().put("occasion","Vereinstraining")).items("sessions").single()
        assertTrue(s.hasSwim())
        assertEquals("Vereinstraining",s.displayTarget())
        assertFalse("Schwimmen" in liveSports)
        assertTrue("Krafttraining" in liveSports)
        assertThrows(IllegalArgumentException::class.java) { plan(session().put("sport","Laufen")) }
    }

    @Test fun swimPlanCountsMetersAndKeepsPreviewTarget() {
        val s=session()
        s.getJSONArray("steps").put(JSONObject().put("name","4 × 50 m").put("meters",200).put("low",90).put("high",120))
            .put(JSONObject().put("name","Erholen").put("seconds",20))
            .put(JSONObject().put("name","Kraul").put("meters",100))
        val planned=plan(s).items("sessions").single()
        assertEquals("300 m",planned.displayTarget())
        assertEquals(90,planned.steps().first().getInt("low"))
        assertThrows(IllegalArgumentException::class.java) { plan(s.put("sport","Radfahren").apply {
            steps().first().put("sport","Schwimmen")
        }) }
    }

    @Test fun optionalMeasurementsAreEditable() {
        val log=newLog(session(),today).put("manual",true)
        val time=log.swimTotals("45","")!!
        assertEquals(2700L,time.getLong("elapsed"))
        assertFalse(time.has("meters"))
        val distance=time.swimTotals("","750")!!
        assertFalse(distance.has("elapsed"))
        assertEquals(750,distance.getInt("meters"))
        assertEquals(1200,distance.swimTotals("40","1200")!!.getInt("meters"))
        assertNull(log.swimTotals("0",""))
        assertNull(log.swimTotals("","-10"))
        assertNull(log.swimTotals("","1,5"))
    }

    @Test fun participationCountsWithoutInventingMeasurements() {
        val s=session()
        s.getJSONArray("steps").put(JSONObject().put("name","Kraul").put("meters",750))
        val log=newLog(s,today).put("manual",true).swimTotals("","")!!
        val db=mapOf("plan" to plan(s),"log:"+log.str("id") to log)
        assertEquals("Erledigt",db.status(log))
        assertTrue(db.unconfirmed(today.plusDays(1)).isEmpty())
        val context=db.trainingContext(today)
        assertTrue(context.getBoolean("offlineSwim"))
        val activity=context.items("activities").single()
        assertFalse(activity.has("elapsed"))
        assertFalse(activity.has("meters"))
        assertEquals("Ohne Zeitangabe",log.recordedTime())
    }

    @Test fun backupRoundTripWithLegacyWatchSettings() {
        val s=session()
        val log=newLog(s,today).put("manual",true).swimTotals("","")!!
        val buffer=ByteArrayOutputStream()
        val restored=mutableListOf<Entry>()
        runBlocking {
            writeBackup(buffer,listOf(Entry("plan",plan(s).toString()),
                Entry("log:"+log.str("id"),log.toString()),Entry("watchSettings","""{"enabled":true}""")),
                Appearance.DARK,0) { emptyList() }
            readBackup(buffer.toByteArray().inputStream(),save={ restored.add(it) })
        }
        val record=JSONObject(restored.single { it.key.startsWith("log:") }.data)
        assertTrue(record.manualSwim())
        assertFalse(record.has("elapsed"))
    }
}
