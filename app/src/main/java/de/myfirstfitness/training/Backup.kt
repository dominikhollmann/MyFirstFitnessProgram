package de.myfirstfitness.training

import androidx.room.withTransaction
import java.io.*
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.*
import org.json.JSONObject

internal data class BackupInfo(val created:Long,val trainings:Int,val points:Int,val checksum:List<Byte>,val pulses:Int)

private const val MAGIC="MyTrAIner"
private const val VERSION=3
private const val MAX_RECORD=8_000_000
private const val MAX_RECORDS=200_000
private const val MAX_TOTAL=128_000_000L

// Discard obsolete records on restore without invalidating the rest of an older backup.
private fun retiredRecord(key:String) = key.startsWith("coachMsg:") ||
    key in setOf("profile","coachBudget","coachDraft","coachWeekDraft","coachSettings","coachNotice")

private fun validateRecord(key:String, raw:String) {
    val obj=JSONObject(raw)
    when {
        key=="appearance" -> Appearance.valueOf(obj.getString("mode"))
        key=="pulseSettings" -> require(obj.getInt("delay") in alertDelays)
        key=="watchSettings" -> require(obj.get("enabled") is Boolean)
        key=="reminders" -> obj.keys().forEach { LocalTime.parse(obj.getString(it)) }
        key=="plan" || key.startsWith("version:") -> {
            readPlan(raw,JSONObject().put("proposalId",obj.getString("basePlanId")))
            obj.goalLabel(LocalDate.now())
            if(key!="plan") require(key=="version:"+obj.str("proposalId"))
        }
        key.startsWith("log:") -> {
            require(obj.str("id").isNotBlank() && key=="log:"+obj.str("id"))
            LocalDate.parse(obj.getString("date"))
            require(obj.str("sport") in sports)
            if(obj.has("meters")) require(obj.getDouble("meters").isFinite())
            if(!obj.optBoolean("pending") && (!obj.manualSwim() || obj.has("elapsed"))) require(obj.getLong("elapsed")>=0)
            obj.steps().forEach { stepLabel(it) }
        }
        key.startsWith("check:") || key.startsWith("return:") -> LocalDate.parse(key.substringAfter(':'))
        key.startsWith("skip:") -> require(key=="skip:"+obj.getString("id"))
        key.startsWith("exercise:") -> require(key=="exercise:"+obj.getString("exercise") && obj.str("name").isNotBlank() && obj.kind()!=null)
        key=="driveReceipt" -> require(obj.getString("hash").length==64)
        key.startsWith("garmin:") -> {
            require(key.substringAfter(':').toLong()>0)
            LocalDate.parse(obj.getString("date"))
            obj.getString("reason")
        }
        else -> error("Unbekannter Datensatz")
    }
}

// One length-prefixed UTF-8 record per entry. GPS samples follow in batches.
internal suspend fun writeBackup(output:OutputStream,entries:List<Entry>,mode:Appearance,
                                 pointCount:Int,pulseCount:Int=0,
                                 pulseBatch:suspend (Long)->List<Pulse> = { emptyList() },
                                 next:suspend ()->List<Point>) {
    val hash=MessageDigest.getInstance("SHA-256")
    val out=DataOutputStream(DigestOutputStream(output,hash))
    val rows=entries.filterNot { retiredRecord(it.key) || it.key=="appearance" } +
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
            for(value in listOf(p.pressureHpa,p.verticalAccuracy,p.speedAccuracy)) {
                out.writeBoolean(value!=null)
                value?.let(out::writeFloat)
            }
        }
        written+=batch.size
    }
    require(written==pointCount)
    out.writeInt(pulseCount)
    var cursor=0L
    var remaining=pulseCount
    while(remaining>0) {
        val samples=pulseBatch(cursor)
        require(samples.size in 1..remaining)
        for(p in samples) {
            out.writeUTF(p.session)
            out.writeLong(p.stamp)
            out.writeLong(p.elapsedMs)
            out.writeInt(p.step)
            out.writeInt(p.bpm)
            out.writeInt(p.low)
            out.writeInt(p.high)
        }
        cursor=samples.last().seq
        remaining-=samples.size
    }
    output.write(hash.digest())
    output.flush()
}

internal suspend fun readBackup(input:InputStream, save:suspend (Entry)->Unit={},
                                track:suspend (List<Point>)->Unit={},
                                insert:suspend (List<Pulse>)->Unit={}):BackupInfo {
    val hash=MessageDigest.getInstance("SHA-256")
    val reader=DataInputStream(DigestInputStream(input,hash))
    require(reader.readUTF()==MAGIC)
    val version=reader.readInt()
    require(version in 1..VERSION)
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
        if(!retiredRecord(key)) {
            validateRecord(key,raw)
            save(Entry(key,raw))
        }
    }
    require("appearance" in keys)
    val points=reader.readInt()
    require(points>=0)
    var remaining=points
    while(remaining>0) {
        val batch=List(minOf(1000,remaining)) {
            fun optional()=if(version>=3 && reader.readBoolean()) reader.readFloat() else null
            val p=Point(reader.readUTF(),reader.readLong(),reader.readDouble(),reader.readDouble(),
                if(reader.readBoolean()) reader.readDouble() else null,reader.readFloat(),
                if(reader.readBoolean()) reader.readFloat() else null,optional(),optional(),optional())
            require(p.latitude in -90.0..90.0 && p.longitude in -180.0..180.0 &&
                p.accuracy.isFinite() && p.altitude?.isFinite()!=false && p.speed?.isFinite()!=false &&
                p.pressureHpa?.let { it in 300f..1100f }!=false && p.verticalAccuracy?.isFinite()!=false &&
                p.speedAccuracy?.isFinite()!=false)
            p
        }
        track(batch)
        remaining-=batch.size
    }
    val pulses=if(version>=2) reader.readInt() else 0
    require(pulses>=0)
    remaining=pulses
    while(remaining>0) {
        val batch=List(minOf(1000,remaining)) {
            val p=Pulse(reader.readUTF(),reader.readLong(),reader.readLong(),reader.readInt(),
                reader.readInt(),reader.readInt(),reader.readInt())
            require("log:"+p.session in keys && p.bpm in 1..300 && p.elapsedMs>=0 && p.step>=0)
            require((p.low==0 && p.high==0) || (p.low in 1..250 && p.high in p.low..250))
            p
        }
        insert(batch)
        remaining-=batch.size
    }
    val checksum=hash.digest()
    val footer=ByteArray(checksum.size).also { reader.readFully(it) }
    require(checksum.contentEquals(footer) && reader.read()==-1)
    return BackupInfo(created,keys.count { it.startsWith("log:") },points,checksum.toList(),pulses)
}

internal suspend fun TrainingApp.ensureIdle() {
    check(TrainingService.live.value==null && journal.get("active")==null)
}

internal suspend fun TrainingApp.backup(output:OutputStream,mode:Appearance) {
    db.withTransaction {
        ensureIdle()
        var after=0L
        writeBackup(output,journal.all(),mode,journal.pointCount(),journal.pulseCount(),journal::pulseBatch) {
            val batch=journal.batch(after)
            batch.lastOrNull()?.let { after=journal.rowId(it.session,it.stamp) }
            batch
        }
    }
}

internal suspend fun TrainingApp.restore(input:InputStream,preview:BackupInfo) {
    ensureIdle()
    if(driveEnabled()) stopDrive()
    if(garminPrefs().contains("secret")) garminAuto(false)
    db.withTransaction {
        ensureIdle()
        journal.clearEntries()
        journal.clearPoints()
        // Any IO, validation or insertion failure rolls both tables back.
        journal.clearPulses()
        check(readBackup(input,journal::save,journal::insertPoints,journal::insertPulses)==preview)
        ensureIdle()
    }
}
