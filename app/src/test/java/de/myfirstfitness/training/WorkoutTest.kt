package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WorkoutTest {
    private fun session(vararg steps:JSONObject)=newLog(JSONObject().put("sport","Krafttraining")
        .put("steps",JSONArray(steps.toList())))

    @Test fun signalsOnlyDuringFinalThreeActiveSeconds() {
        for(rest in listOf(false,true)) {
            val s=session(JSONObject().put("seconds",20).put("rest",rest)).put("segmentStart",100)
            assertEquals(listOf(117,118,119),(100..120).filter { s.put("elapsed",it).countdownSignal() })
            s.put("elapsed",119)
            for(flag in listOf("paused","preparing","complete")) {
                assertFalse(s.put(flag,true).countdownSignal())
                s.remove(flag)
            }
        }
    }

    @Test fun mixedSessionUsesCurrentSportAndExcludesTransitions() {
        val s=session(JSONObject().put("seconds",3).put("sport","Laufen"),
            JSONObject().put("seconds",3).put("transition",true),
            JSONObject().put("sport","Krafttraining").put("seconds",3)).put("sport","Laufen")
        assertFalse(s.countdownSignal())
        s.finishPhase()
        assertFalse(s.countdownSignal())
        s.finishPhase()
        assertTrue(s.countdownSignal())
        assertFalse(s.useEnduranceDisplay())
    }

    @Test fun repEditsSurviveReturningAndIgnoreDelayedTaps() {
        val s=session(JSONObject().put("reps",10),JSONObject().put("reps",15))
        val token=s.stepToken()
        assertFalse(s.countdownSignal())
        s.changeCount(token,-1)
        s.finishPhase()
        assertEquals(9,s.steps().first().getInt("actualReps"))
        assertFalse(s.matchesStep(token))
        s.changeCount(token,1)
        assertEquals(15,s.currentStep()!!.setCount())
        assertTrue(s.previousPhase())
        assertEquals(9,s.currentStep()!!.setCount())
        repeat(15) { s.changeCount(s.stepToken(),-1) }
        assertEquals(0,s.currentStep()!!.setCount())
        assertEquals(10,s.currentStep()!!.getInt("reps"))
    }

    @Test fun ringsUseSectionOffsetsAndClampAtZero() {
        val s=session(JSONObject().put("sport","Laufen").put("seconds",60),
            JSONObject().put("sport","Radfahren").put("meters",400))
            .put("elapsed",105).put("segmentStart",60).put("meters",300)
        assertEquals(.25f,EnduranceMetrics(s).fraction,.001f)
        s.finishPhase()
        assertEquals(.7f,EnduranceMetrics(s.put("meters",420)).fraction,.001f)
        assertEquals(0f,EnduranceMetrics(s.put("meters",702)).fraction,.001f)
    }
}
