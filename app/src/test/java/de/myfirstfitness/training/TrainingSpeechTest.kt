package de.myfirstfitness.training

import org.json.*
import org.junit.Assert.*
import org.junit.Test

class TrainingSpeechTest {
    private fun log(vararg steps:JSONObject)=newLog(JSONObject().put("sport","Laufen").put("steps",JSONArray(steps.toList())))
    private fun task(name:String,seconds:Int)=JSONObject().put("name",name).put("seconds",seconds)

    @Test fun cueAndIntensityOnlyForCurrentStep() {
        val s=log(task("Joggen",300).put("cue","5 Minuten locker joggen. Achte auf dein Knie.")
            .put("intensity",JSONObject().put("typ","subjektiv").put("wert","Locker")),task("Pause",120),
            task("Locker gehen",300).put("cue","Aufrecht bleiben").put("low",110).put("high",130))
        assertEquals("5 Minuten locker joggen. Achte auf dein Knie. Locker. Danach 2 Minuten Pause.",s.sectionSpeech())
        s.put("elapsed",290)
        assertEquals("Noch zehn Sekunden, dann 2 Minuten Pause.",s.countdownSpeech(289))
        s.put("elapsed",300).finishPhase()
        assertEquals("2 Minuten Pause. Danach 5 Minuten Locker gehen.",s.sectionSpeech())
        s.put("elapsed",410)
        assertEquals("Noch zehn Sekunden, dann 5 Minuten Locker gehen.",s.countdownSpeech(409))
        s.put("elapsed",420).finishPhase()
        assertEquals("Aufrecht bleiben. Zielpuls 110 bis 130.",s.sectionSpeech())
    }

    @Test fun countdownCrossingAndFinalStep() {
        assertNull(log(task("Kurz",10)).countdownSpeech(0))
        val s=log(task("Plank",30)).put("elapsed",21)
        assertNull(s.countdownSpeech(20))
        assertEquals("Noch 9 Sekunden. Dann bist du fertig.",s.countdownSpeech(19))
        assertNull(s.put("elapsed",29).countdownSpeech(18))
    }

    @Test fun distanceTransitionAndReps() {
        val s=log(JSONObject().put("name","Sprint").put("meters",400),
            JSONObject().put("transition",true).put("name","Wechsel zu Krafttraining"),
            JSONObject().put("name","Sit-ups").put("reps",8).put("cue","Langsam abrollen."))
        assertEquals("400 Meter Sprint. Danach Wechsel zu Krafttraining.",s.sectionSpeech())
        s.finishPhase()
        assertEquals("Wechsel zu Krafttraining. Bestätige am Handy, sobald du bereit bist. Danach Sit-ups, 8 Wiederholungen.",s.sectionSpeech())
        s.finishPhase()
        assertEquals("Langsam abrollen.",s.sectionSpeech())
        assertNull(s.midpointSpeech())
    }

    @Test fun timeHalfwayNeedsNoGpsAndOnlyExplicitReturnRouteTellsYouToTurn() {
        val s=log(task("Joggen",300),task("Pause",120),task("Gehen",300))
        assertNull(s.put("elapsed",359).midpointSpeech())
        assertTrue(s.put("elapsed",360).midpointSpeech()!!.contains("Halbzeit"))
        s.getJSONObject("source").put("route","Arbeitsweg")
        assertFalse(s.midpointSpeech()!!.contains("umdrehen"))
        s.getJSONObject("source").put("route","Hin und zurück")
        assertTrue(s.midpointSpeech()!!.contains("umdrehen"))
        assertNull(s.put("turned",true).midpointSpeech())
    }

    @Test fun rideDistanceAndFreeTraining() {
        val s=log(JSONObject().put("name","Rad").put("meters",5000)).put("sport","Radfahren")
        assertNull(s.put("meters",2499).midpointSpeech())
        assertTrue(s.put("meters",2500).midpointSpeech()!!.contains("Strecke"))
        assertNull(log().midpointSpeech())
    }
}
