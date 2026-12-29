package de.myfirstfitness.training

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val today=LocalDate.of(2028,2,29)
    private val plan=readPlan(example(today,"initial"),JSONObject())
    private val log=newLog(plan.items("sessions").first(),today).put("nextKnee",2)
        .put("note","Überprüfung").put("targetLat",50.0).apply { remove("meters") }
    private val id=log.str("id")
    private val entries=listOf(
        Entry("plan",plan.toString()),Entry("version:"+plan.str("proposalId"),plan.toString()),
        Entry("log:$id",log.toString()),Entry("profile","{}"),Entry("check:$today","{}"),
        Entry("watchSettings","{\"enabled\":false}"),
        Entry("return:$today","{}"),Entry("skip:ride-$today",plan.items("sessions").first().toString()),
        Entry("coachSettings","{\"time\":\"18:30\"}"),Entry("reminders","{\"MONDAY\":\"07:30\"}"),
        Entry("coachMsg:a",JSONObject().put("message","a".repeat(70000)).toString()),
        Entry("coachDraft",JSONObject().put("answer",JSONObject()).put("base","initial").put("raw",plan.toString()).toString())
    )
    private val points=List(2001) { Point(id,it.toLong(),50.0,8.0,if(it==1) null else 42.0,3f,null,1010f,4f,0.2f) }
    private fun encode(rows:List<Entry> = entries):ByteArray=runBlocking {
        val buffer=ByteArrayOutputStream()
        val batches=points.chunked(500).iterator()
        writeBackup(buffer,rows,Appearance.DARK,points.size) { batches.next() }
        buffer.toByteArray()
    }
    private fun preview(bytes:ByteArray)=runBlocking { readBackup(bytes.inputStream()) }

    @Test fun legacyBackupWithoutPressure() {
        val out=ByteArrayOutputStream()
        val point=Point(id,1L,50.0,8.0,42.0,3f,null)
        runBlocking { writeBackup(out,entries,Appearance.DARK,1) { listOf(point) } }
        for(version in 1..2) {
            // Omit checksum, empty pulse table and three absent sensor flags.
            val body=out.toByteArray().dropLast(32+4+3).toByteArray()+ByteArray(if(version==2) 4 else 0)
            body[2+"MyTrAIner".length+3]=version.toByte()
            val old=body+java.security.MessageDigest.getInstance("SHA-256").digest(body)
            val restored=mutableListOf<Point>()
            val info=runBlocking { readBackup(old.inputStream(),track={ restored.addAll(it) }) }
            assertEquals(0,info.pulses)
            assertEquals(listOf(point),restored)
        }
    }

    @Test fun pulseBackupAcrossBatchBoundaries() {
        val samples=List(2001) { Pulse(id,it.toLong(),it*1000L,0,120,110,140,it+1L) }
        val out=ByteArrayOutputStream()
        val restored=mutableListOf<Pulse>()
        val info=runBlocking {
            writeBackup(out,entries+Entry("pulseSettings","{\"delay\":30}"),Appearance.LIGHT,0,
                samples.size,{ after -> samples.drop(after.toInt()).take(1000) }) { emptyList() }
            readBackup(out.toByteArray().inputStream(),insert={ restored.addAll(it) })
        }
        assertEquals(samples.size,info.pulses)
        assertEquals(samples.map { it.copy(seq=0) },restored)
    }

    @Test fun roundTripWithRawDataAndNoBudget() {
        val bytes=encode(entries+Entry("coachBudget","{}"))
        val rows=mutableListOf<Entry>()
        val restored=mutableListOf<Point>()
        val info=runBlocking { readBackup(bytes.inputStream(),{ rows.add(it) },{ restored.addAll(it) }) }
        assertEquals(preview(bytes),info)
        assertEquals(1,info.trainings)
        assertEquals(points,restored)
        assertEquals(entries.filterNot { it.key=="profile" || it.key.startsWith("coach") }+Entry("appearance","{\"mode\":\"DARK\"}"),rows)
    }

    @Test fun rejectsLegacyUnknownVersionDamageAndTruncation() {
        val good=encode()
        val damaged=good.clone().also { it[it.lastIndex-40]=42 }
        val newer=good.clone().also { it[2+"MyTrAIner".length+3]=4 }
        for(bytes in listOf("{}".toByteArray(),newer,damaged,good.copyOf(good.size-1),good+0.toByte())) {
            assertThrows(Exception::class.java) { preview(bytes) }
        }
        assertNotEquals(preview(good),preview(encode(entries+Entry("check:2027-01-01","{}"))))
    }

    @Test fun rejectsUnexpectedEntriesAndInvalidRecords() {
        listOf("active","coach-access","version:bad","log:x","check:2027-02-29").forEach {
            assertThrows(Exception::class.java) { encode(listOf(Entry(it,"{}"))) }
        }
        assertThrows(Exception::class.java) { preview(encode(entries+entries.first())) }
    }

    @Test fun pendingTrainingWithoutMetrics() {
        val pending=log.copyJson().put("pending",true).apply { remove("elapsed") }
        val info=preview(encode(listOf(Entry("log:$id",pending.toString()))))
        assertEquals(1,info.trainings)
    }
}
