package de.myfirstfitness.training

import androidx.room.withTransaction
import java.io.*
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.*
import org.json.JSONObject

internal data class BackupInfo(val created:Long,val trainings:Int,val points:Int,val checksum:List<Byte>)

private const val MAGIC="MyTrAIner"
private const val VERSION=1
private const val MAX_RECORD=8_000_000
private const val MAX_RECORDS=200_000
private const val MAX_TOTAL=128_000_000L

private fun validateRecord(key:String, raw:String) {
    val obj=JSONObject(raw)
    when {
        key=="appearance" -> Appearance.valueOf(obj.getString("mode"))
        key=="reminders" -> obj.keys().forEach { LocalTime.parse(obj.getString(it)) }
        key=="coachSettings" -> if(obj.has("time")) LocalTime.parse(obj.getString("time"))
        key=="plan" || key.startsWith("version:") -> {
            readPlan(raw,JSONObject().put("proposalId",obj.getString("basePlanId")))
            obj.goalLabel(LocalDate.now())
            if(key!="plan") require(key=="version:"+obj.str("proposalId"))
        }
        key=="coachDraft" || key=="coachWeekDraft" -> {
            obj.getJSONObject("answer")
            readPlan(obj.getString("raw"),JSONObject().put("proposalId",obj.getString("base")))
        }
        key.startsWith("log:") -> {
            require(obj.str("id").isNotBlank() && key=="log:"+obj.str("id"))
            LocalDate.parse(obj.getString("date"))
            require(obj.str("sport") in sports)
            if(obj.has("meters")) require(obj.getDouble("meters").isFinite())
            if(!obj.optBoolean("pending")) require(obj.getLong("elapsed")>=0)
            obj.steps().forEach { stepLabel(it) }
        }
        key.startsWith("check:") || key.startsWith("return:") -> LocalDate.parse(key.substringAfter(':'))
        key.startsWith("skip:") -> require(key=="skip:"+obj.getString("id"))
        key.startsWith("coachMsg:") -> obj.getString("message")
        key=="profile" || key=="coachNotice" -> Unit
        else -> error("Unbekannter Datensatz")
    }
}

// One length-prefixed UTF-8 record per entry. GPS samples follow in batches.
internal suspend fun writeBackup(output:OutputStream,entries:List<Entry>,mode:Appearance,
                                 pointCount:Int,next:suspend ()->List<Point>) {
    val hash=MessageDigest.getInstance("SHA-256")
    val out=DataOutputStream(DigestOutputStream(output,hash))
    val rows=entries.filterNot { it.key=="coachBudget" || it.key=="appearance" } +
        (entries.find { it.key=="appearance" } ?: Entry("appearance",JSONObject().put("mode",mode.name).toString()))
    require(rows.size<=MAX_RECORDS)
    out.writeUTF(MAGIC)
    out.writeInt(VERSION)
    out.writeLong(System.currentTimeMillis())
    out.writeInt(rows.size)
    var total=0L
    for((key,raw) in rows) {
        validateRecord(key,raw)
        val bytes=raw.toByteArray()
        total+=bytes.size+key.length
        require(bytes.size<=MAX_RECORD && total<=MAX_TOTAL)
        out.writeUTF(key)
        out.writeInt(bytes.size)
        out.write(bytes)
    }
    out.writeInt(pointCount)
    var written=0
    while(written<pointCount) {
        val batch=next()
        require(batch.isNotEmpty())
        for(p in batch) {
            out.writeUTF(p.session)
            out.writeLong(p.stamp)
            out.writeDouble(p.latitude)
            out.writeDouble(p.longitude)
            out.writeBoolean(p.altitude!=null)
            p.altitude?.let(out::writeDouble)
            out.writeFloat(p.accuracy)
            out.writeBoolean(p.speed!=null)
            p.speed?.let(out::writeFloat)
        }
        written+=batch.size
    }
    require(written==pointCount)
    output.write(hash.digest())
    output.flush()
}

internal suspend fun readBackup(input:InputStream, save:suspend (Entry)->Unit={},
                                track:suspend (List<Point>)->Unit={}):BackupInfo {
    val hash=MessageDigest.getInstance("SHA-256")
    val reader=DataInputStream(DigestInputStream(input,hash))
    require(reader.readUTF()==MAGIC && reader.readInt()==VERSION)
    val created=reader.readLong()
    require(created>0)
    val count=reader.readInt()
    require(count in 1..MAX_RECORDS)
    val keys=mutableSetOf<String>()
    var total=0L
    repeat(count) {
        val key=reader.readUTF()
        require(keys.add(key))
        val length=reader.readInt()
        total+=length+key.length
        require(length in 2..MAX_RECORD && total<=MAX_TOTAL)
        val raw=ByteArray(length).also { reader.readFully(it) }.decodeToString(throwOnInvalidSequence=true)
        validateRecord(key,raw)
        save(Entry(key,raw))
    }
    require("appearance" in keys)
    val points=reader.readInt()
    require(points>=0)
    var remaining=points
    while(remaining>0) {
        val batch=List(minOf(1000,remaining)) {
            val p=Point(reader.readUTF(),reader.readLong(),reader.readDouble(),reader.readDouble(),
                if(reader.readBoolean()) reader.readDouble() else null,reader.readFloat(),
                if(reader.readBoolean()) reader.readFloat() else null)
            require(p.latitude in -90.0..90.0 && p.longitude in -180.0..180.0 &&
                p.accuracy.isFinite() && p.altitude?.isFinite()!=false && p.speed?.isFinite()!=false)
            p
        }
        track(batch)
        remaining-=batch.size
    }
    val checksum=hash.digest()
    val footer=ByteArray(checksum.size).also { reader.readFully(it) }
    require(checksum.contentEquals(footer) && reader.read()==-1)
    return BackupInfo(created,keys.count { it.startsWith("log:") },points,checksum.toList())
}

private suspend fun TrainingApp.ensureIdle() {
    check(TrainingService.live.value==null && journal.get("active")==null)
}

internal suspend fun TrainingApp.backup(output:OutputStream,mode:Appearance) = coach.whileIdle {
    db.withTransaction {
        ensureIdle()
        var after=0L
        writeBackup(output,journal.all(),mode,journal.pointCount()) {
            val batch=journal.batch(after)
            batch.lastOrNull()?.let { after=journal.rowId(it.session,it.stamp) }
            batch
        }
    }
}

internal suspend fun TrainingApp.restore(input:InputStream,preview:BackupInfo) = coach.whileIdle {
    db.withTransaction {
        ensureIdle()
        journal.clearEntries()
        journal.clearPoints()
        // Any IO, validation or insertion failure rolls both tables back.
        check(readBackup(input,journal::save,journal::insertPoints)==preview)
        ensureIdle()
    }
}
