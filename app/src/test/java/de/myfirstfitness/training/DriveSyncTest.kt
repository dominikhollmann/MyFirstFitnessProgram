package de.myfirstfitness.training

import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DriveSyncTest {
    private val today=LocalDate.parse("2027-01-01")
    private val raw=java.io.File("../chatgpt-project/beispiele.json").readText()
    private val first=emptyMap<String,JSONObject>().evaluateDrive(raw,today)
    private val data=mapOf("plan" to first.change!!.plan, "driveReceipt" to first.receipt!!)
    @Test fun applyOnlyOnceAndProtectUndo() {
        assertEquals("Plan übernommen",first.message)
        assertNull(data.evaluateDrive(raw,today).change)
        assertTrue(data.evaluateDrive(raw+" ",today).message.startsWith("Plan abgelehnt"))
        val restored=data.previousDrivePlan(today)!!
        assertEquals(0,restored.items("sessions").size)
        assertNotEquals("initial",restored.revision())
        val after=data+("plan" to restored)
        assertNull(after.evaluateDrive(raw,today).change)
        assertNull(after.previousDrivePlan(today))
        assertTrue(data.plan().items("sessions").isNotEmpty())
    }
    @Test fun runningAndCompletedProtected() {
        assertNull(mapOf("active" to JSONObject()).evaluateDrive(raw,today).change)
        val id=data.plan().items("sessions").first().str("id")
        for(key in listOf("active","log:abc","skip:$id")) {
            assertNull((data+(key to JSONObject().put("planId",id))).previousDrivePlan(today))
        }
        assertNull(data.previousDrivePlan(today.plusDays(14)))
    }
    @Test fun rejectsBrokenOrEmptyInputWithoutTouchingPlan() {
        val before=data.plan().toString()
        assertTrue(data.evaluateDrive("nicht gültig",today).message.startsWith("Plan abgelehnt"))
        assertNull(data.evaluateDrive("",today).change)
        assertEquals(before,data.plan().toString())
    }
    @Test fun exportsOnlyIntendedFields() {
        val session=data.plan().items("sessions").first()
        session.put("targetLat",50).put("secret","hidden")
        session.steps().first().put("latitude",50)
        val log=newLog(session,today).put("note","Beispielnotiz").put("knees",2).put("nextKnee",3)
            .put("heartRate",JSONObject().put("avgBpm",123).put("rawPulses","hidden"))
            .put("longitude",8).put("deviceAddress","hidden")
        val sample=data+mapOf("log:x" to log,"coachMsg:x" to JSONObject().put("message","hidden"),
            "profile" to JSONObject().put("Ziele","Stabilität").put("token","hidden"),
            "check:$today" to JSONObject().put("Müdigkeit",4))
        val out=sample.driveSummary(today,"Bereit")
        assertEquals(data.plan().revision(),out.str("basis"))
        val activity=out.items("activities").single()
        assertEquals("Beispielnotiz",activity.str("note"))
        assertEquals(3,activity.getInt("nextKnee"))
        assertEquals(123,activity.getJSONObject("heartRate").getInt("avgBpm"))
        assertTrue(out.toString().contains("Müdigkeit"))
        for(k in listOf("hidden","targetLat","longitude","latitude","history","token","rawPulses","deviceAddress"))
            assertFalse(k,out.toString().contains(k))
    }
    @Test fun privateDocumentsOnly() {
        val m=JSONObject().put("mimeType","application/vnd.google-apps.document")
            .put("ownedByMe",true).put("shared",false).put("trashed",false)
        assertTrue(privateDocument(m))
        assertFalse(privateDocument(m.copyJson().put("shared",true)))
        assertFalse(privateDocument(m.copyJson().put("ownedByMe",false)))
        assertFalse(privateDocument(m.copyJson().put("trashed",true)))
        assertFalse(privateDocument(JSONObject()))
    }
    @Test fun googleDocsSplitTextRunsAndRevisionGuard() {
        val doc=JSONObject("""{"revisionId":"abc","body":{"content":[{"sectionBreak":{}},{"endIndex":6,"paragraph":{"elements":[{"textRun":{"content":"å"}},{"textRun":{"content":"bcd\n"}}]}}]}}""")
        assertEquals("åbcd",documentText(doc))
        val request=replacement(doc,"neu")
        assertEquals("abc",request.getJSONObject("writeControl").getString("requiredRevisionId"))
        val ops=request.items("requests")
        assertEquals(5,ops.first().getJSONObject("deleteContentRange").getJSONObject("range").getInt("endIndex"))
        assertEquals("neu",ops.last().getJSONObject("insertText").getString("text"))
        doc.getJSONObject("body").items("content").last().put("endIndex",2)
        assertEquals(1,replacement(doc,"neu").items("requests").size)
    }
}
