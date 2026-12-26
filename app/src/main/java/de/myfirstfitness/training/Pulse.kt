package de.myfirstfitness.training

import androidx.room.*
import org.json.JSONObject
import kotlin.math.roundToInt

@Entity(indices=[Index("session")])
data class Pulse(
    val session:String, val stamp:Long, val elapsedMs:Long, val step:Int,
    val bpm:Int, val low:Int, val high:Int,
    @PrimaryKey(autoGenerate=true) val seq:Long=0
)

internal val alertDelays=listOf(0,5,10,15,30,60)
internal fun Data.pulseDelay()=get("pulseSettings")?.optInt("delay",15)?.takeIf { it in alertDelays } ?: 15

// Bluetooth Heart Rate Measurement (0x2A37). Contact is optional on some sensors.
internal fun parsePulse(data:ByteArray):Int? {
    val flags=data.firstOrNull()?.toInt() ?: return null
    if(flags and 6==4 || data.size<2) return null
    var value=data[1].toInt() and 255
    if(flags and 1!=0) {
        if(data.size<3) return null
        value+= (data[2].toInt() and 255) shl 8
    }
    return value.takeIf { it in 1..300 }
}

internal fun Pulse.band()=when {
    low==0 -> null
    bpm<low -> -1
    bpm>high -> 1
    else -> 0
}

// Limit time credited to each sample so a lost signal never fills a long gap.
internal fun pulseSummary(values:List<Pulse>,endMs:Long):JSONObject? {
    if(values.isEmpty()) return null
    val times=LongArray(3)
    var measured=0L
    values.forEachIndexed { i,p ->
        val next=values.getOrNull(i+1)
        val ms=((next?.elapsedMs ?: endMs)-p.elapsedMs).coerceIn(0L,2000L)
        measured+=ms
        p.band()?.let { times[it+1]+=ms }
    }
    return JSONObject().put("avgBpm",(values.sumOf { it.bpm.toLong() }.toDouble()/values.size).roundToInt())
        .put("maxBpm",values.maxOf { it.bpm }).put("measuredSeconds",measured/1000)
        .put("count",values.size).apply {
            if(values.any { it.low>0 }) {
                put("belowSeconds",times[0]/1000)
                put("inTargetSeconds",times[1]/1000)
                put("aboveSeconds",times[2]/1000)
            }
        }
}
