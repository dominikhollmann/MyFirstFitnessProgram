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
        assertEquals(9,sessions.size)
        val blocks=sessions.first().steps()
        assertEquals(6,blocks.size)
        assertEquals(blocks[0].str("exercise"),blocks[3].str("exercise"))
        assertEquals("Matte",blocks[0].words("equipment").single())
        assertTrue(sessions[3].steps()[1].optBoolean("manual"))
        assertEquals(sessions[6].str("id"),sessions[7].str("after"))
        assertEquals(600,sessions[6].steps().single().getInt("seconds"))
        assertEquals(1,change.library.count { it.str("name")=="Dead Bug" })
    }
    @Test fun rejectsBadData() {
        val raw=example()
        for(bad in listOf(raw+" invalid",raw.replace("initial","alt"),raw.replace("110","200"),
            raw.replace("minuten","falschesFeld"),raw.replace("sekunden","wiederholungen"),
            raw.replace("135","300"),raw.replace("2027-01-05","2020-01-05"),raw.replaceFirst("{","{\"version\":1,"))) {
            assertThrows(Exception::class.java) { empty.parseChange(bad,today) }
        }
    }
    @Test fun protectedAndUnchanged() {
        val p=empty.parseChange(example(),today).plan
        val id=p.items("sessions").first().str("id")
        val raw=JSONObject().put("basis",p.revision()).put("version",1).put("entfernen",JSONArray().put(id)).toString()
        val data=mapOf("plan" to p)
        assertEquals(8,data.parseChange(raw,today).plan.items("sessions").size)
        for(key in listOf("active","log:1","skip:$id")) {
            assertThrows(Exception::class.java) { (data+(key to JSONObject().put("planId",id))).parseChange(raw,today) }
        }
        assertEquals(9,p.items("sessions").size)
    }
    @Test fun exerciseSurvivesBackupAndUpdatesKeepHistoricalInstructions() {
        val change=empty.parseChange(example(),today)
        val old=change.plan.items("sessions")[0].steps()[0]
        val entry=change.library.single { it.str("name")=="Dead Bug" }
        val entries=listOf(Entry("exercise:"+entry.str("exercise"),entry.toString()),Entry("plan",change.plan.toString()))
        val restored=mutableMapOf<String,JSONObject>()
        kotlinx.coroutines.runBlocking {
            val stream=java.io.ByteArrayOutputStream()
            writeBackup(stream,entries,Appearance.DARK,0) { emptyList() }
            readBackup(stream.toByteArray().inputStream(),save={ restored[it.key]=JSONObject(it.data) })
        }
        assertEquals(7,restored.library().size)
        val body=JSONObject(example())
        val first=body.getJSONArray("neu").getJSONObject(0)
        val updated=first.getJSONArray("abschnitte").getJSONObject(0).getJSONArray("abschnitte").getJSONObject(0)
        updated.put("uebung",entry.str("exercise")).put("beschreibung","Andere Beschreibung")
        first.put("id",change.plan.items("sessions").first().str("id"))
        val raw=JSONObject().put("basis",change.plan.revision()).put("version",1)
            .put("aendern",JSONArray().put(first)).toString()
        val second=restored.parseChange(raw,today)
        val step=second.plan.items("sessions").first().steps().first()
        assertEquals(old.str("exercise"),step.str("exercise"))
        assertEquals("Andere Beschreibung",step.str("description"))
        assertNotEquals(step.str("description"),old.str("description"))
        assertThrows(Exception::class.java) { mapOf("plan" to second.plan).parseChange(raw,today) }
    }
    @Test fun progressUsesRecordedReps() {
        val s=empty.parseChange(example(),today).plan.items("sessions").first()
        val log=newLog(s,today)
        log.finishPhase()
        log.steps()[0].put("actualReps",5)
        assertTrue(mapOf("log:1" to log).performances(s.steps()[0]).single().endsWith("5 ×"))
        assertEquals(8,s.steps()[0].getInt("reps"))
    }
}
