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

    private fun change(block:Int)=JSONObject().put("transition",true).put("sport","Wechsel")
        .put("manual",true).put("blockIndex",block)

    @Test fun oneAnnouncementPerSportEvenWithIntervalsAndLongChange() {
        val s=log(task("Locker",60),task("Tempo",60),change(1),
            JSONObject().put("sport","Radfahren").put("blockIndex",1).put("meters",2000))
        val spoken=mutableListOf<String>()
        val speak:(String)->Boolean={ spoken.add(it) }
        assertNull(s.put("elapsed",30).midpointSpeech(speak))
        s.put("elapsed",60).put("meters",180).finishPhase()
        s.midpointSpeech(speak)
        assertNull(s.copyJson().put("elapsed",90).midpointSpeech(speak))
        s.put("elapsed",120).put("meters",350).finishPhase()
        assertNull(s.put("elapsed",420).midpointSpeech(speak))
        s.finishPhase()
        assertNull(s.put("meters",1349).midpointSpeech(speak))
        s.put("meters",1350).midpointSpeech(speak)
        assertNull(s.put("meters",1600).midpointSpeech(speak))
        assertEquals(listOf("Halbzeit beim Laufen.","Halbzeit beim Radfahren."),spoken)
    }

    @Test fun runThenStrengthOnlyAnnouncesRunAndRetriesMissingAudioFocus() {
        val s=log(task("Laufen",1800),change(1),task("Plank",60).put("sport","Krafttraining").put("blockIndex",1))
        assertNull(s.put("elapsed",899).midpointSpeech())
        s.put("elapsed",900).midpointSpeech { false }
        assertEquals("Halbzeit beim Laufen.",s.put("elapsed",901).midpointSpeech { true })
        s.put("elapsed",1800).finishPhase()
        s.put("elapsed",1830).finishPhase()
        assertNull(s.put("elapsed",1860).midpointSpeech())
    }

    @Test fun repeatedSportAfterStrengthStartsItsOwnClock() {
        val s=log(task("Laufen",100),change(1),JSONObject().put("sport","Krafttraining").put("reps",5).put("blockIndex",1),
            change(2),task("Laufen",80).put("sport","Laufen").put("blockIndex",2))
        s.put("elapsed",50).midpointSpeech { true }
        for(t in listOf(100,115,180,205)) s.put("elapsed",t).finishPhase()
        assertNull(s.put("elapsed",244).midpointSpeech())
        assertEquals("Halbzeit beim Laufen.",s.put("elapsed",245).midpointSpeech())
    }
}
