package de.myfirstfitness.training

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate

class TrainingResetTest {
    @Test fun onlySettingsAndNewEmptyPlanSurvive() {
        val settings=listOf(Entry("appearance","{}"),Entry("reminders","{}"),Entry("pulseSettings","{}"))
        val old=listOf("plan","version:old","log:1","check:2026-12-27","return:2026-12-25",
            "driveReceipt","skip:1","exercise:test","profile","coachMsg:1").map { Entry(it,"{}") }
        val clean=(settings+old).freshTraining()
        assertEquals(settings,clean.filterNot { it.key=="plan" })
        val data=clean.associate { it.key to JSONObject(it.data) }
        val summary=data.driveSummary(LocalDate.now(),"Bereit")
        assertTrue(summary.getJSONArray("activities").length()==0)
        assertTrue(summary.getJSONArray("sessions").length()==0)
        assertEquals(0,summary.getJSONObject("checks").length())
        assertEquals(62,summary.getJSONArray("uebungen").length())
        assertFalse(summary.has("goal"))
        assertNotEquals("initial",summary.str("basis"))
        assertNotEquals(data.plan().revision(),JSONObject(clean.freshTraining().last().data).revision())
        val stale=JSONObject().put("version",2).put("basis","initial")
        assertNull(data.evaluateDrive(stale.toString(),LocalDate.now()).change)
    }

    @Test fun emptyPlanCanBeRestored()=runBlocking {
        val out=ByteArrayOutputStream()
        writeBackup(out,emptyList<Entry>().freshTraining(),Appearance.SYSTEM,0) { emptyList() }
        assertEquals(0,readBackup(out.toByteArray().inputStream()).trainings)
    }

    @Test(expected=IllegalStateException::class)
    fun refuseOpenTraining() { listOf(Entry("active","{}")).freshTraining() }

    @Test fun clearDrivePlanOnlyAtReadRevision() {
        val doc=JSONObject("""{"revisionId":"abc","body":{"content":[{"endIndex":42}]}}""")
        val request=replacement(doc,"")
        assertEquals("abc",request.getJSONObject("writeControl").str("requiredRevisionId"))
        val changes=request.getJSONArray("requests")
        assertEquals(1,changes.length())
        val range=changes.getJSONObject(0).getJSONObject("deleteContentRange").getJSONObject("range")
        assertEquals(1,range.getInt("startIndex"))
        assertEquals(41,range.getInt("endIndex"))
    }
}
