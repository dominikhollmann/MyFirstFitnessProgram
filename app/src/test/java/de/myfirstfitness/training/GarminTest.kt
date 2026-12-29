package de.myfirstfitness.training

import com.garmin.fit.*
import kotlinx.coroutines.runBlocking
import org.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.*

class GarminTest {
    private val today=LocalDate.of(2026,12,29)
    private fun item(type:String)=GarminItem("42",type,"Private title",today)
    private fun fit():ByteArray {
        val file=java.io.File.createTempFile("example",".fit")
        try {
            val writer=FileEncoder(file,Fit.ProtocolVersion.V2_0)
            val t=1100000000L
            writer.write(FileIdMesg().apply { setType(com.garmin.fit.File.ACTIVITY) })
            repeat(10) { i ->
                writer.write(RecordMesg().apply {
                    setTimestamp(DateTime(t+5*i))
                    setHeartRate((95+i).toShort())
                    setPositionLat(610000000+i*200)
                    setPositionLong(95000000)
                })
            }
            writer.write(SessionMesg().apply {
                setStartTime(DateTime(t))
                setTimestamp(DateTime(t+50))
                setTotalTimerTime(50f)
                setTotalElapsedTime(50f)
                setTotalDistance(100f)
                setAvgHeartRate(98)
                setMaxHeartRate(104)
                setTotalCalories(10)
                setNumActiveLengths(4)
                setPoolLength(25f)
            })
            writer.close()
            return file.readBytes()
        } finally { file.delete() }
    }

    @Test fun listAndSportMapping() {
        val entry=GarminItem.parse(JSONObject("""{"activityId":35000000000,"startTimeLocal":"2026-12-29 12:45:00","activityType":{"typeKey":"other"}}"""))
        assertEquals("35000000000",entry.id)
        assertEquals(today,entry.day)
        for(type in listOf("other","generic","Sonstige","bouldering")) assertEquals("Bouldern",garminSport(type))
        assertEquals("Laufen",garminSport("trail_running"))
        assertEquals("Radfahren",garminSport("cycling"))
        assertEquals("Schwimmen",garminSport("open_water_swimming"))
        assertNull(garminSport("walking"))
        assertNull(garminSport("strength_training"))
    }

    @Test fun zippedBoulderingUsesDeviceAverageAndOmitsDistanceAndLocation() {
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("42_ACTIVITY.fit"));it.write(fit()) }
        val record=item("other").decodeFit(out.toByteArray())
        assertEquals(10,record.samples.size)
        assertEquals(98,record.log.getJSONObject("heartRate").getInt("avgBpm"))
        assertFalse(record.log.has("meters"))
        assertTrue(record.points.isEmpty())
        assertEquals(50,record.log.getInt("elapsed"))
        assertEquals(2,record.log.detailParts(record.points,record.samples).single().windows.size)
        val data=mapOf("log:garmin-42" to record.log)
        val ai=runBlocking { data.withEndurance(today,"OK",{record.points},{record.samples}) }.toString()
        assertTrue(ai.contains("avgBpm"))
        assertFalse(ai.contains("garminId"))
        assertFalse(ai.contains("Private title"))
        assertFalse(ai.contains("latitude"))
    }

    @Test fun poolWorkoutMatchesOnlyOneClubSession() {
        val swim=item("lap_swimming").decodeFit(fit()).log
        assertEquals(4,swim.getInt("lengths"))
        assertEquals(100,swim.getInt("meters"))
        fun plan(vararg ids:String)=mapOf("plan" to JSONObject().put("sessions",JSONArray(ids.map {
            JSONObject().put("id",it).put("sport","Schwimmen").put("date",today.toString()).put("steps",JSONArray())
        })))
        plan("a","b").assign(swim)
        assertTrue(swim.optBoolean("ambiguous"))
        plan("a").assign(swim)
        assertEquals("a",swim.str("planId"))
    }

    @Test fun outdoorGpsRemainsLocalAndConcurrentRecordingsAreDuplicates() {
        val run=item("running").decodeFit(fit())
        assertEquals(10,run.points.size)
        val phone=run.log.copyJson().put("id","phone")
        val data=mapOf("log:phone" to phone)
        assertTrue(data.garminDuplicate(run.log))
        assertFalse(data.garminDuplicate(item("cycling").decodeFit(fit()).log))
        phone.put("started",phone.getLong("started")+7200000).put("ended",phone.getLong("ended")+7200000)
        assertFalse(data.garminDuplicate(run.log))
        val export=run.log.endurance(run.points,run.samples,JSONObject()).toString()
        assertFalse(export.contains("position"))
        assertFalse(export.contains("longitude"))
    }

    @Test fun invalidFitRejected() {
        val bytes=fit()
        bytes[bytes.lastIndex]=bytes.last().inc()
        assertTrue(runCatching { item("running").decodeFit(bytes) }.isFailure)
    }

    @Test fun receiptsRoundTripWithoutCreatingActivities() {
        val row=item("walking")
        val out=ByteArrayOutputStream()
        runBlocking {
            writeBackup(out,listOf(Entry(row.key,row.receipt("Sportart nicht unterstützt").toString())),Appearance.SYSTEM,0) { emptyList() }
            val entries=mutableListOf<Entry>()
            readBackup(out.toByteArray().inputStream(),{entries.add(it)},{},{})
            assertTrue(entries.any { it.key==row.key })
        }
    }
}
