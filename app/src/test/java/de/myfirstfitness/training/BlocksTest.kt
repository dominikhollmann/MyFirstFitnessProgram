package de.myfirstfitness.training

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BlocksTest {
    private val today=LocalDate.parse("2027-01-05")
    private val raw=java.io.File("../chatgpt-project/beispiele.json").readText()
    private val empty:Data=emptyMap()
    private fun change()=empty.parseChange(raw,today)
    private fun PlanChange.data():Data=mapOf("plan" to plan)+library.associateBy { "exercise:"+it.str("exercise") }

    @Test fun normalizedRoundTrip() {
        val db=change().data()
        val out=db.driveSummary(today,"OK")
        assertEquals(2,out.getInt("version"))
        assertEquals("dauer",out.items("uebungen").single { it.str("id")=="standard-0" }.str("zieltyp"))
        val s=out.items("sessions").first()
        assertFalse(s.toString().contains("Seitstütz links"))
        assertFalse(s.has("steps"))
        assertEquals(6,s.items("bloecke")[1].items("abschnitte").size)
        s.remove("status")
        val edited=db.parseChange(JSONObject().put("basis",out.str("basis")).put("version",2)
            .put("aendern",JSONArray().put(s)).toString(),today)
        assertTrue(same(db.plan().items("sessions")[0],edited.plan.items("sessions")[0]))
    }

    @Test fun catalogEditsRespectHistoryAndReferences() {
        val db=change().data()
        val e=JSONObject(raw).getJSONObject("uebungen").items("neu").single().put("name","Neuer Name")
        val edit=JSONObject().put("basis",db.plan().revision()).put("version",2)
            .put("uebungen",JSONObject().put("aendern",JSONArray().put(e)))
        val id=db.plan().items("sessions").first().str("id")
        val renamed=db.parseChange(edit.toString(),today)
        assertFalse(renamed.plan.toString().contains("Neuer Name"))
        assertTrue(renamed.data().resolveSession(renamed.plan.items("sessions").first()).toString().contains("Neuer Name"))
        val history=db+("log:a" to JSONObject().put("planId",id))
        assertFalse(history.parseChange(edit.toString(),today).plan.toString().contains("Neuer Name"))
        edit.put("uebungen",JSONObject().put("entfernen",JSONArray().put(e.str("id"))))
        assertThrows(Exception::class.java) { db.parseChange(edit.toString(),today) }
        val removed=history.parseChange(edit.toString(),today)
        assertTrue(removed.library.single().optBoolean("archived"))
        assertFalse(removed.data().library().any { it.str("exercise")==e.str("id") })
    }

    @Test fun offlineSwimAndTimedTransitions() {
        val sessions=change().plan.items("sessions")
        val tri=sessions[1]
        assertEquals(listOf("Schwimmen","Radfahren","Laufen"),tri.bars())
        assertTrue(sessions[2].swim())
        assertFalse(tri.hasSwim())
        val log=newLog(tri,today)
        val pulses=mutableListOf<Pulse>()
        repeat(4) { i ->
            val x=log.currentStep()!!
            if(i%2==0) {
                assertTrue(x.optBoolean("manual"))
                assertFalse(x.has("low"))
            }
            pulses.add(Pulse("test",0,i*10000L,i,120+i,0,0))
            log.put("elapsed",10*(i+1)).finishPhase()
        }
        log.recordPulseResults(pulses,40000)
        assertEquals(4,log.results().size)
        assertEquals(121,log.results()[1].getJSONObject("heartRate").getInt("avgBpm"))
        val updated=log.withSwimValues("10","400")!!.withSwimValues("11","450")!!
        assertEquals(700,updated.getInt("elapsed"))
        assertEquals(450,updated.getInt("meters"))
        assertEquals(40,updated.withSwimValues("","")!!.getInt("elapsed"))
        assertEquals(5,updated.results().size)
        assertEquals("Erledigt",emptyMap<String,JSONObject>().status(updated))
    }

    @Test fun paceBoundsAndWindow() {
        val x=change().plan.items("sessions")[0].steps()[1]
        assertEquals(1000.0/320,x.getDouble("minMps"),0.0001)
        assertFalse(x.has("low"))
        val guide=SpeedGuide()
        repeat(20) { assertNull(guide.accept(x,it*1000L,4.0*it).second) }
        assertEquals("Etwas langsamer",guide.accept(x,20000L,80.0).second)
        assertNull(guide.accept(x,29000L,116.0).first)
    }

    @Test fun repeatedSportStaysSeparateAndPulseSamplesStayPrivate() {
        val input=JSONObject(raw)
        val tri=input.items("neu")[1]
        val blocks=tri.getJSONArray("bloecke")
        blocks.remove(0)
        blocks.put(blocks.getJSONObject(0).copyJson())
        val db=empty.parseChange(input.toString(),today).data()
        val session=db.plan().items("sessions")[1]
        assertEquals(listOf("Radfahren","Laufen","Radfahren"),session.bars())
        val log=newLog(session,today)
        repeat(5) { log.put("elapsed",it+1).finishPhase() }
        log.recordPulseResults(listOf(Pulse("test",100,500,0,110,0,0)),5000)
        log.steps()[0].getJSONObject("heartRate").put("rawPulses","private")
        log.results()[0].put("gps","private")
        val activity=(db+("log:a" to log)).driveSummary(today,"OK").items("activities").single()
        assertFalse(activity.toString().contains("private"))
        assertEquals(5,activity.items("bloecke").size)
        assertEquals(110,activity.items("steps")[0].getJSONObject("heartRate").getInt("avgBpm"))
        assertTrue(db.candidates(newLog(JSONObject().put("sport","Radfahren"),LocalDate.parse(session.str("date")))).isEmpty())
    }

    @Test fun manualAndFreeTasksAndReferences() {
        val doc=JSONObject(raw)
        val first=doc.items("neu")[0].put("ref","lauf")
        first.getJSONArray("bloecke").put(JSONObject().put("sport","Sonstiges").put("abschnitte",
            JSONArray().put(JSONObject().put("aufgabe","Balance").put("manuell",true))))
        doc.items("neu")[1].put("datum",first.str("datum")).put("nach","lauf")
        val sessions=empty.parseChange(doc.toString(),today).plan.items("sessions")
        assertTrue(sessions.first().steps().last().optBoolean("manual"))
        assertEquals(sessions.first().str("id"),sessions[1].str("after"))
    }

    @Test fun rejectsInvalidBlocks() {
        for(bad in listOf(raw.replace("standard-0","missing"),raw.replace("05:00","05:40"),
            raw.replace("pace_km","pace_100m"),raw.replace("Krafttraining","Schwimmen"),
            raw.replace("dauer","strecke"),raw.replace("20.5","24.0"),raw.replace("02:00","02:61"))) {
            assertThrows(Exception::class.java) { empty.parseChange(bad,today) }
        }
    }
}

private fun same(a:Any?, b:Any?):Boolean = when {
    a is JSONObject && b is JSONObject -> a.length()==b.length() &&
        a.keys().asSequence().all { b.has(it) && same(a.opt(it),b.opt(it)) }
    a is org.json.JSONArray && b is org.json.JSONArray -> a.length()==b.length() &&
        (0 until a.length()).all { same(a.opt(it),b.opt(it)) }
    else -> a==b
}
