package de.myfirstfitness.training

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

class GarminMergeTest {
    private val t=1_800_000_000_000L
    private val day=LocalDate.of(2027,1,15)
    private fun log(id:String,start:Int,seconds:Int,sport:String="Laufen")=
        newLog(JSONObject().put("sport",sport),day).put("id",id).put("started",t+start*1000)
            .put("ended",t+(start+seconds)*1000).put("elapsed",seconds)
    private fun watch(start:Int=0,duration:Int=100,sport:String="Laufen"):GarminRecording {
        val log=log("garmin-42",start,duration,sport).put("garminId","42").put("calories",40).put("meters",500)
        val pulses=List(duration) { Pulse("garmin-42",t+(start+it)*1000,it*1000L,0,135,0,0) }
        val run=if(sport=="Laufen") {
            log.put("stepCount",300)
            pulses.map { RunningSample(it.stamp,it.elapsedMs,180.0,98.0) }
        } else emptyList()
        return GarminRecording(log,pulses,emptyList(),run)
    }

    @Test fun onlyOneClearPhoneRecordingCanBeMerged() {
        val phone=log("a",0,100)
        val db=mapOf("log:a" to phone)
        assertSame(phone,db.garminMatch(watch(30).log).phone)
        assertEquals(REVIEW_GARMIN,db.garminMatch(watch(31).log).reason)
        assertEquals(GarminMatch(),db.garminMatch(watch(100).log))
        assertEquals(GarminMatch(),db.garminMatch(watch(sport="Radfahren").log))
        assertEquals(REVIEW_GARMIN,(db+("log:b" to log("b",10,90))).garminMatch(watch().log).reason)
        phone.put("manual",true)
        assertEquals(REVIEW_GARMIN,db.garminMatch(watch().log).reason)
        phone.remove("manual")
        val pending=log("p",500,0).put("pending",true)
        assertEquals(REVIEW_GARMIN,mapOf("log:p" to pending).garminMatch(watch().log).reason)
        phone.put("mergedGarminId","123")
        assertEquals(REVIEW_GARMIN,db.garminMatch(watch().log).reason)
    }

    @Test fun mergePreservesPhoneFieldsAndFillsOnlyPulseGaps() {
        val phone=log("phone",0,100).put("meters",455).put("planId","abc").put("note","keep")
            .put("fit",3).put("steps",JSONArray("""[{"actual":50},{"actual":50,"low":120,"high":150}]"""))
        val pulse=Pulse("phone",t+2000,2000,0,199,0,0)
        val update=phone.supplement(watch(),listOf(pulse))
        val log=update.log
        assertEquals(455,log.getInt("meters"))
        assertEquals(100,log.getInt("elapsed"))
        assertEquals(40,log.getInt("calories"))
        assertEquals(300,log.getInt("stepCount"))
        assertEquals("abc",log.str("planId"))
        assertEquals("keep",log.str("note"))
        assertEquals(3,log.optInt("fit"))
        assertEquals(199,log.getJSONObject("heartRate").getInt("maxBpm"))
        assertTrue(update.extra.none { it.elapsedMs in 2000L..3000L })
        assertTrue(update.extra.all { it.session=="phone" })
        assertEquals(120,update.extra.first { it.elapsedMs==50000L }.low)
        assertEquals(50,log.steps()[1].getJSONObject("heartRate").getInt("inTargetSeconds"))
        val export=runBlocking { mapOf("log:a" to log).withEndurance(day,"OK",{emptyList()},{update.extra}) }
        val activity=export.items("activities").single()
        assertEquals("Smartphone + Garmin",activity.str("recordingSource"))
        assertEquals(300,activity.getInt("stepCount"))
        assertFalse(export.toString().contains("mergedGarminId"))
    }

    @Test fun existingReviewCanBeLinkedWithoutImportingTwice() {
        val phone=log("phone",0,100).put("ended",t+150000)
        val db=mapOf("log:phone" to phone)
        val row=JSONObject().put("type","running").put("started",t+40000).put("elapsed",100)
        assertEquals(listOf(phone),db.mergeChoices(row))
        val run=watch(40).log
        assertEquals(REVIEW_GARMIN,db.garminMatch(run).reason)
        assertSame(phone,db.garminMatch(run,"phone").phone)
        assertEquals(REVIEW_GARMIN,db.garminMatch(run,"gone").reason)
        assertEquals(REVIEW_GARMIN,db.garminMatch(watch(200).log,"phone").reason)
        phone.put("mergedGarminId","42")
        assertTrue(db.mergeChoices(row).isEmpty())
        assertEquals(REVIEW_GARMIN,db.garminMatch(run,"phone").reason)
    }

    @Test fun olderPhoneCanUseGpsClockAfterPause() {
        val phone=log("phone",0,100).put("ended",t+120000)
        phone.appendClock(t+1000,1000)
        phone.appendClock(t+70000,50000)
        val w=watch(0,120)
        val merged=phone.supplement(w,emptyList())
        assertEquals(100,merged.extra.size)
        assertEquals(50000L,merged.extra.first { it.stamp==t+70000 }.elapsedMs)
    }

    private fun combo(vararg blocks:Pair<String,Int>):JSONObject {
        val phone=log("combo",0,blocks.sumOf { it.second },blocks.first().first)
        phone.put("steps",JSONArray(blocks.mapIndexed { i,(sport,seconds) ->
            JSONObject().put("sport",sport).put("actual",seconds).put("blockIndex",i)
        }))
        phone.recordPulseResults(emptyList(),phone.getLong("elapsed")*1000)
        return phone
    }

    @Test fun oldReviewShowsOnlyTheRunAndDoesNotFillTransitionOrStrength() {
        val phone=combo("Laufen" to 1800,"Wechsel" to 1021,"Krafttraining" to 800)
        phone.items("blockResults").last().put("meters",12)
        phone.steps().last().put("heartRate",JSONObject().put("avgBpm",112))
        val db=mapOf("log:combo" to phone)
        val row=JSONObject().put("type","running").put("started",t).put("elapsed",2102)
        val w=watch(0,2102)
        assertEquals(listOf(phone),db.mergeChoices(row))
        assertEquals(1800000L,phone.reviewBlock(row)!!.span.to)
        assertSame(phone,db.garminMatch(w.log).phone)
        assertSame(phone,db.garminMatch(w.log,"combo").phone)
        val updated=phone.supplement(w,emptyList())
        assertEquals(1800,updated.extra.size)
        assertTrue(updated.extra.all { it.step==0 })
        assertFalse(updated.log.has("calories"))
        assertEquals(3621,updated.log.getInt("elapsed"))
        assertEquals(112,updated.log.steps().last().getJSONObject("heartRate").getInt("avgBpm"))
        assertEquals(60,updated.log.items("runWindows").size)
        assertEquals(phone.items("blockResults").drop(1).toString(),updated.log.items("blockResults").drop(1).toString())
        assertTrue(mapOf("log:combo" to updated.log).mergeChoices(row).isEmpty())
    }

    @Test fun laterRunUsesItsOwnClockAndCanFollowMergedRide() {
        val phone=combo("Radfahren" to 100,"Wechsel" to 15,"Laufen" to 100)
        val ride=phone.supplement(watch(sport="Radfahren"),emptyList())
        val w=watch(115)
        w.log.put("garminId","43")
        val updated=ride.log.supplement(w,ride.extra)
        assertTrue(updated.extra.all { it.step==2 })
        assertEquals(115L,updated.log.items("runWindows").first().getLong("startS"))
        val run=updated.log.detailParts(emptyList(),updated.extra).last()
        assertEquals(0.0,run.windows.first().start,0.0)
        assertEquals(180.0,run.windows.first().cadence!!,0.0)
        assertNull(phone.garminBlock("Laufen",t,t+110000))
    }

    @Test fun offsetAndPausedTimeAreClippedWithoutChargingWholeWatchTotals() {
        val phone=log("phone",0,100).put("ended",t+110000)
        phone.markResume(t+60000,50000)
        val w=watch(10,110)
        assertSame(phone,mapOf("log:x" to phone).garminMatch(w.log).phone)
        val update=phone.supplement(w,emptyList())
        assertEquals(90,update.extra.size)
        assertTrue(update.extra.none { it.stamp in t+50000 until t+60000 })
        assertEquals(50000L,update.extra.first { it.stamp==t+60000 }.elapsedMs)
        assertTrue(update.log.optBoolean("runningOverlapOnly"))
        assertTrue(update.log.optBoolean("stepCountEstimated"))
        assertTrue(update.log.getInt("stepCount") in 260..270)
        assertFalse(update.log.has("calories"))
    }

    @Test fun cyclingNeedsNoRunningMetricsAndCompletedPhonePulseWins() {
        val w=watch(sport="Radfahren")
        val phone=log("phone",0,100,"Radfahren")
        val db=mapOf("log:x" to phone)
        assertSame(phone,db.garminMatch(w.log).phone)
        val update=phone.supplement(w,w.samples)
        assertTrue(update.extra.isEmpty())
        assertFalse(update.log.has("stepCount"))
        assertEquals(40,update.log.getInt("calories"))
    }
}
