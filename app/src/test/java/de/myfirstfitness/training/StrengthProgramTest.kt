package de.myfirstfitness.training

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StrengthProgramTest {
    private fun compile(blocks:String)=JSONObject().also {
        JSONObject("""{"bloecke":[$blocks]}""").compileBlocks(it,emptyMap())
    }

    @Test fun finalPauseRemovedOnlyAfterExpandingRounds() {
        val session=compile("""{"sport":"Krafttraining","abschnitte":[
            {"runden":2,"abschnitte":[{"aufgabe":"Sit-ups","wiederholungen":6},{"pause":45}]}]}""")
        val log=newLog(session)
        assertEquals(listOf("Sit-ups · 6 Wdh.","Satzpause · 45 s","Sit-ups · 6 Wdh."),log.steps().map { it.programLabel() })
        assertEquals(listOf("Runde 1 von 2","Runde 1 von 2","Runde 2 von 2"),log.roundLabels())
        assertFalse(log.put("index",2).sectionSpeech().contains("Danach"))
    }

    @Test fun previewOnlyShowsFutureStepsWithOriginalNumbers() {
        val log=newLog(compile("""{"sport":"Krafttraining","abschnitte":[
            {"runden":3,"abschnitte":[{"aufgabe":"Sit-ups","wiederholungen":6},{"pause":45}]}]}"""))
        assertEquals(listOf(1,2,3,4),log.upcomingIndices().toList())
        assertEquals(listOf(3,4),log.put("index",2).upcomingIndices().toList())
        assertTrue(log.put("index",4).upcomingIndices().isEmpty())
    }

    @Test fun circuitRetainsRoundLabelsAndFinishingCue() {
        val session=compile("""{"sport":"Krafttraining","abschnitte":[
            {"runden":3,"abschnitte":[{"aufgabe":"Sit-ups","wiederholungen":6},{"pause":15},
            {"aufgabe":"Plank","sekunden":30},{"pause":45}]}]}""")
        val log=newLog(session).put("index",10).put("elapsed",20)
        assertEquals(11,log.steps().size)
        assertEquals(List(11) { "Runde ${it/4+1} von 3" },log.roundLabels())
        assertEquals("Noch zehn Sekunden. Dann bist du fertig.",log.countdownSpeech(19))
    }

    @Test fun existingPlanAndRunningLogStayIntact() {
        val old=JSONObject("""{"sport":"Krafttraining","steps":[{"name":"Plank","seconds":30},
            {"name":"Satzpause","seconds":20},{"name":"Pause","seconds":15}]}""")
        val running=newLog(old)
        val db:Data=emptyMap()
        assertEquals(1,db.resolveSession(old).steps().size)
        assertEquals(3,old.steps().size)
        assertEquals(3,running.steps().size)
    }

    @Test fun preservesRestBeforeTransitionAndAfterEndurance() {
        val session=compile("""{"sport":"Krafttraining","abschnitte":[{"aufgabe":"Plank","sekunden":30},{"pause":20}]},
            {"sport":"Laufen","abschnitte":[{"aufgabe":"Lauf","minuten":5},{"pause":30}]}""")
        assertEquals(5,session.steps().size)
        assertTrue(session.steps()[1].isRest())
        assertTrue(session.steps().last().isRest())
    }
}
