package de.myfirstfitness.training

import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class PackingTest {
    private val today=LocalDate.parse("2027-01-05")
    private val empty:Data=emptyMap()
    private val swim="""{"titel":"Verein","datum":"2027-01-05","bloecke":[{"sport":"Schwimmen","abschnitte":[]}]}"""
    private fun Data.apply(body:String):Data {
        val raw="""{"version":2,"basis":"${plan().revision()}",$body}"""
        val result=evaluateDrive(raw,today)
        val change=checkNotNull(result.change) { result.message }
        return this+mapOf("version:"+plan().revision() to plan(),"plan" to change.plan,"driveReceipt" to result.receipt!!)
    }
    private fun Data.gear()=plan().packingFor(plan().onDay(today).map { resolveSession(it) })

    @Test fun defaultsAndCombinedBlocks() {
        val commute=JSONObject().put("sport","Radfahren").put("route","Arbeitsweg")
        assertTrue(JSONObject().packingFor(listOf(commute)).isEmpty())
        val db=empty.apply(""""neu":[{"datum":"2027-01-05","titel":"Koppeltraining","trinken":20,"essen":60,
            "packExtras":["Trikot","Banane"],"bloecke":[
            {"sport":"Schwimmen","abschnitte":[]},{"sport":"Radfahren","abschnitte":[{"aufgabe":"Fahren","minuten":20}]},
            {"sport":"Krafttraining","abschnitte":[{"uebung":"standard-5","wiederholungen":5}]}]}]""")
        val gear=db.gear()
        assertTrue(gear.containsAll(listOf("Schwimmbrille","Theraband","Verpflegung","Radschuhe","Banane")))
        assertEquals(1,gear.count { it=="Trinkflasche" })
        assertEquals(1,gear.count { it=="Trikot" })
    }

    @Test fun updateExistingSessionsUndoAndBackup() {
        val db=empty.apply(""""neu":[$swim]""")
        val template=db.driveSummary(today,"OK").items("packlisten").single { it.str("id")=="schwimmen" }
        template.getJSONArray("dinge").put("Pullbuoy")
        val updated=db.apply(""""packlisten":{"aendern":[$template]}""")
        assertTrue("Pullbuoy" in updated.gear())
        assertFalse("Pullbuoy" in db.gear())
        assertFalse("Pullbuoy" in mapOf("plan" to updated.previousDrivePlan(today)!!).gear())
        val revised=updated.apply(""""ziel":{"name":"Sprint","datum":"2027-07-01"}""")
        val out=ByteArrayOutputStream()
        val restored=mutableMapOf<String,JSONObject>()
        runBlocking {
            writeBackup(out,listOf(Entry("plan",revised.plan().toString())),Appearance.SYSTEM,0) { emptyList() }
            readBackup(out.toByteArray().inputStream(),save={ restored[it.key]=JSONObject(it.data) })
        }
        assertEquals(updated.gear(),restored.gear())
    }

    @Test fun templateOnlyOnEmptyPlanAndClubSelection() {
        val db=empty.apply(""""packlisten":{"aendern":[{"id":"verein","name":"Zusatz","dinge":["Flossen","Brett"]}]}""")
        assertTrue(db.plan().items("sessions").isEmpty())
        val club=JSONObject(swim).put("packlisten",JSONArray(listOf("schwimmen","verein")))
        val withClub=db.apply(""""neu":[$club]""")
        assertTrue(withClub.gear().containsAll(listOf("Badehose","Flossen","Brett")))
        assertFalse("Flossen" in db.apply(""""neu":[$swim]""").gear())
    }

    @Test fun manualSelectionAndDeletion() {
        val explicit=JSONObject(swim).put("packlisten",JSONArray().put("technik")).put("packExtras",JSONArray().put("Flossen"))
        val db=empty.apply(""""packlisten":{"neu":[{"id":"technik","name":"Technik","dinge":["Brett"]}]},"neu":[$explicit]""")
        assertEquals(listOf("Brett","Flossen"),db.gear())
        val out=db.driveSummary(today,"OK").items("sessions").single()
        assertEquals("technik",out.words("packlisten").single())
        assertEquals("Flossen",out.words("packExtras").single())
        val remove=""""packlisten":{"entfernen":["technik"]}"""
        assertTrue(runCatching { db.apply(remove) }.isFailure)
        out.remove("status")
        out.put("packlisten",JSONArray())
        val changed=db.apply("""$remove,"aendern":[$out]""")
        assertEquals(listOf("Flossen"),changed.gear())
        assertFalse(changed.plan().packingTemplates().any { it.str("id")=="technik" })
    }

    @Test fun invalidChangesCannotAlterPlan() {
        for(row in listOf(
            """{"id":"neu","name":"Test","dinge":[" "]}""",
            """{"id":"neu","name":"Test","dinge":[],"sport":"Radfahren"}""",
            """{"id":"neu","name":"Test","dinge":[],"latitude":50}""",
            """{"id":"lauf","name":"Test","dinge":[]}"""
        )) assertTrue(runCatching { empty.apply(""""packlisten":{"neu":[$row]}""") }.isFailure)
        val missing=JSONObject(swim).put("packlisten",JSONArray().put("fehlt"))
        assertTrue(runCatching { empty.apply(""""neu":[$missing]""") }.isFailure)
    }
}
