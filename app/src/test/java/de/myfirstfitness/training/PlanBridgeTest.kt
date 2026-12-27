package de.myfirstfitness.training

import java.io.File
import java.time.LocalDate
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class PlanBridgeTest {
    private val today=LocalDate.parse("2027-01-01")
    private val empty:Data=emptyMap()
    private fun example()=File("../chatgpt-project/beispiele.json").readText()
    @Test fun allSportsAndRounds() {
        val change=empty.parseChange(example(),today)
        val sessions=change.plan.items("sessions")
        assertEquals(3,sessions.size)
        val blocks=sessions.first().steps()
        assertEquals(9,blocks.size)
        assertEquals(blocks[3].str("exercise"),blocks[6].str("exercise"))
        assertTrue(blocks[2].optBoolean("manual"))
        assertEquals(600,blocks[0].getInt("seconds"))
        assertEquals(1,change.library.size)
    }
    @Test fun rejectsBadData() {
        val raw=example()
        for(bad in listOf(raw+" invalid",raw.replace("initial","alt"),raw.replace("115","200"),
            raw.replace("minuten","falschesFeld"),raw.replace("sekunden","wiederholungen"),
            raw.replace("135","300"),raw.replace("2027-01-05","2020-01-05"),raw.replaceFirst("{","{\"version\":1,"))) {
            assertThrows(Exception::class.java) { empty.parseChange(bad,today) }
        }
    }
    @Test fun protectedAndUnchanged() {
        val p=empty.parseChange(example(),today).plan
        val id=p.items("sessions").first().str("id")
        val raw=JSONObject().put("basis",p.revision()).put("version",2).put("entfernen",JSONArray().put(id)).toString()
        val data=mapOf("plan" to p)
        assertEquals(2,data.parseChange(raw,today).plan.items("sessions").size)
        for(key in listOf("active","log:1","skip:$id")) {
            assertThrows(Exception::class.java) { (data+(key to JSONObject().put("planId",id))).parseChange(raw,today) }
        }
        assertEquals(3,p.items("sessions").size)
    }
    @Test fun exerciseSurvivesBackupAndUpdatesKeepHistoricalInstructions() {
        val change=empty.parseChange(example(),today)
        val original=change.plan.items("sessions")[0]
        val entry=change.library.single()
        val entries=listOf(Entry("exercise:"+entry.str("exercise"),entry.toString()),Entry("plan",change.plan.toString()))
        val restored=mutableMapOf<String,JSONObject>()
        kotlinx.coroutines.runBlocking {
            val stream=java.io.ByteArrayOutputStream()
            writeBackup(stream,entries,Appearance.DARK,0) { emptyList() }
            readBackup(stream.toByteArray().inputStream(),save={ restored[it.key]=JSONObject(it.data) })
        }
        assertEquals(empty.library().size+1,restored.library().size)
        val old=newLog(restored.resolveSession(original),today).steps().last()
        val updated=JSONObject(example()).getJSONObject("uebungen").items("neu").single()
            .put("beschreibung","Andere Beschreibung")
        val raw=JSONObject().put("basis",change.plan.revision()).put("version",2)
            .put("uebungen",JSONObject().put("aendern",JSONArray().put(updated))).toString()
        val second=restored.parseChange(raw,today)
        val step=(restored+second.library.associateBy { "exercise:"+it.str("exercise") }).resolveSession(second.plan.items("sessions").first()).steps().last()
        assertEquals(old.str("exercise"),step.str("exercise"))
        assertEquals("Andere Beschreibung",step.str("description"))
        assertNotEquals(step.str("description"),old.str("description"))
        assertThrows(Exception::class.java) { mapOf("plan" to second.plan).parseChange(raw,today) }
    }
    @Test fun progressUsesRecordedReps() {
        val s=JSONObject().put("sport","Krafttraining").put("steps",JSONArray().put(
            JSONObject().put("exercise","standard-1").put("name","Sit-ups").put("reps",8)))
        val log=newLog(s,today)
        log.finishPhase()
        log.steps()[0].put("actualReps",5)
        assertTrue(mapOf("log:1" to log).performances(s.steps()[0]).single().endsWith("5 ×"))
        assertEquals(8,s.steps()[0].getInt("reps"))
    }
}
