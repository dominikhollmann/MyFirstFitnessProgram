package de.myfirstfitness.training

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import org.json.JSONObject
import kotlin.math.roundToInt

internal val hfRange=100..250
internal val LocalHeart=compositionLocalOf { HeartRate() }
internal fun Data.heart()=HeartRate(plan().optInt("hfMax"),get("pulseSettings")?.optBoolean("percent")==true)

internal data class HeartRate(val maximum:Int=0,val preferPercent:Boolean=false) {
    val percent=preferPercent && maximum in hfRange
    val unit=if(percent) "%" else "bpm"
    fun value(bpm:Double)=if(percent) bpm*100/maximum else bpm
    fun number(bpm:Int)=if(bpm>0) value(bpm.toDouble()).roundToInt().toString() else "–"
    fun label(bpm:Int)=number(bpm)+" "+unit
    fun range(low:Int,high:Int)=number(low)+"–"+number(high)+" "+unit
    fun statsRange(low:Int,high:Int)=range(low,high)+if(percent) " HFmax" else ""
    fun target(step:JSONObject)=if(percent && step.has("lowPct"))
        step.str("lowPct")+"–"+step.str("highPct")+" %" else range(step.optInt("low"),step.optInt("high"))

    // Use the unrounded measurement for zone boundaries, independent of the selected unit.
    fun zone(bpm:Int):Int=when {
        maximum !in hfRange || bpm<=0 -> -1
        bpm*10<maximum*5 -> 0
        bpm*10<maximum*6 -> 1
        bpm*10<maximum*7 -> 2
        bpm*10<maximum*8 -> 3
        bpm*10<maximum*9 -> 4
        else -> 5
    }
    fun tint(bpm:Int,default:Color,dark:Boolean):Color=when(zone(bpm)) {
        0 -> if(dark) Color(0xFFADB9C6) else Color(0xFF697682)
        1 -> if(dark) Color(0xFF99B6E3) else Color(0xFF5979A6)
        2 -> if(dark) Color(0xFF46D887) else Color(0xFF008744)
        3 -> if(dark) Color(0xFFFFE335) else Color(0xFFD4AC00)
        4 -> if(dark) Color(0xFFFFA740) else Color(0xFFE37709)
        5 -> if(dark) Color(0xFFFF6469) else Color(0xFFD72F38)
        else -> default
    }
}

internal fun JSONObject.applyHeartTargets(maximum:Int) {
    for(step in steps()+items("swimBlock")) {
        if(!step.has("lowPct")) continue
        require(maximum in hfRange) { "Für Prozentziele zuerst die maximale Herzfrequenz festlegen." }
        val low=step.num("lowPct",1..100)
        val high=step.num("highPct",low..100)
        step.put("low",(low*maximum+50)/100).put("high",(high*maximum+50)/100)
    }
}
