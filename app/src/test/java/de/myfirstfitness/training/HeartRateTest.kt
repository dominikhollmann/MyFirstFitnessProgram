package de.myfirstfitness.training

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HeartRateTest {
    @Test fun statsIdentifyThePercentReference() {
        assertEquals("80–86 % HFmax",HeartRate(175,true).statsRange(140,150))
        assertEquals("140–150 bpm",HeartRate(175,false).statsRange(140,150))
        assertEquals("140–150 bpm",HeartRate(0,true).statsRange(140,150))
    }

    private val today=LocalDate.parse("2027-01-01")
    private val raw="""{"version":2,"basis":"initial","hfMax":183,
        "neu":[{"datum":"2027-01-02","titel":"Locker","bloecke":[{"sport":"Laufen",
        "abschnitte":[{"aufgabe":"Laufen","minuten":10,"intensitaet":{"typ":"hfmax","von":65,"bis":75}}]}]}]}"""
    private val empty:Data=emptyMap()
    private fun JSONObject.firstStep()=items("sessions").single().steps().single()

    @Test fun zonesUseUnroundedValuesRegardlessOfUnit() {
        val heart=HeartRate(200,true)
        assertEquals("bpm",HeartRate(0,true).unit)
        assertEquals("105 %",heart.label(210))
        assertEquals(-1,heart.zone(0))
        for(i in 5..9) {
            assertEquals(i-5,heart.zone(i*20-1))
            assertEquals(i-4,heart.zone(i*20))
            assertEquals(i-4,heart.copy(preferPercent=false).zone(i*20))
        }
    }

    @Test fun importAndDisplaySameTarget() {
        val plan=empty.parseChange(raw,today).plan
        val data=mapOf("plan" to plan)
        val out=data.driveSummary(today,"OK")
        assertEquals(183,out.getInt("hfMax"))
        val target=out.items("sessions").single().items("bloecke").single().items("abschnitte").single().getJSONObject("intensitaet")
        assertEquals("hfmax",target.str("typ"))
        assertEquals(65,target.getInt("von"))
        assertEquals(75,target.getInt("bis"))
        val log=newLog(plan.items("sessions").single(),today).put("pulseBpm",128)
        val heart=HeartRate(183,true)
        val percent=EnduranceMetrics(log,heart)
        assertEquals("70",percent.primary.value)
        assertEquals("65–75 %",percent.target!!.text)
        assertTrue(log.sectionSpeech(heart).contains("65 bis 75 Prozent"))
        val absolute=EnduranceMetrics(log,data.heart())
        assertEquals("119–137 bpm",absolute.target!!.text)
        assertEquals(absolute.target!!.direction,percent.target!!.direction)
    }

    @Test fun updateOnlyOpenTargetsAndKeepOriginalPlanForUndo() {
        val plan=empty.parseChange(raw,today).plan
        val data=mapOf("plan" to plan)
        val update=JSONObject().put("basis",plan.revision()).put("version",2).put("hfMax",200).toString()
        assertEquals(130,data.parseChange(update,today).plan.firstStep().getInt("low"))
        val log=newLog(plan.items("sessions").single(),today)
        val done=data+("log:1" to log)
        assertEquals(119,done.parseChange(update,today).plan.firstStep().getInt("low"))
        assertEquals(119,data.parseChange(update,today.plusDays(2)).plan.firstStep().getInt("low"))
        assertEquals(119,plan.firstStep().getInt("low"))
        assertNull((data+("active" to log)).evaluateDrive(update,today).change)
    }

    @Test fun rejectAmbiguousLegacyTargetsAndInvalidBounds() {
        for(value in listOf(JSONObject(raw).apply { remove("hfMax") }.toString(),raw.replace("hfmax","puls"),
            raw.replace("183","251"),raw.replace("65","76"),raw.replace("75","101"))) {
            assertNull(empty.evaluateDrive(value,today).change)
        }
        val only=empty.parseChange("""{"version":2,"basis":"initial","hfMax":190}""",today).plan
        val update=JSONObject(raw).apply { remove("hfMax"); put("basis",only.revision()) }
        assertEquals(124,mapOf("plan" to only).parseChange(update.toString(),today).plan.firstStep().getInt("low"))
    }
}
