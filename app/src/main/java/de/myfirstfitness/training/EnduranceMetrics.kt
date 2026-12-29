package de.myfirstfitness.training

import org.json.JSONObject
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToLong

internal fun JSONObject.enduranceSport(step:JSONObject?):String? =
    step?.str("sport").orEmpty().ifBlank { str("sport") }.takeIf { it=="Laufen" || it=="Radfahren" }

internal fun JSONObject.useEnduranceDisplay():Boolean {
    if(optBoolean("preparing") || optBoolean("complete")) return false
    val step=currentStep()
    return step?.optBoolean("transition")!=true && step?.has("reps")!=true && enduranceSport(step)!=null
}

internal data class Readout(val title:String,val value:String,val unit:String="")
internal data class TargetBar(val text:String,val position:Float?,val direction:Int)

internal fun targetBar(text:String,value:Double?,low:Double,high:Double):TargetBar {
    if(value==null) return TargetBar(text,null,0)
    val width=(high-low).coerceAtLeast(high*0.04).coerceAtLeast(0.01)
    val marker=when {
        value<low -> 0.24-0.27*(low-value)/width
        value>high -> 0.76+0.27*(value-high)/width
        low==high -> 0.5
        else -> 0.29+0.42*(value-low)/(high-low)
    }
    return TargetBar(text,marker.coerceIn(0.02,0.98).toFloat(),when {
        value<low -> -1
        value>high -> 1
        else -> 0
    })
}

internal fun elapsedLabel(seconds:Long):String =
    if(seconds<3600) clock(seconds) else "${seconds/3600}:"+clock(seconds%3600)

private fun decimal(value:Double,digits:Int=1)="%.${digits}f".format(Locale.GERMANY,value)

internal class EnduranceMetrics(s:JSONObject) {
    val steps=s.steps()
    val index=s.optInt("index")
    val step=steps.getOrNull(index)
    val sport=checkNotNull(s.enduranceSport(step))
    val paused=s.optBoolean("paused")
    val title=step?.str("name") ?: sport
    val section=if(step==null) "Freies Training" else "Abschnitt ${index+1} von ${steps.size}"
    val next=steps.getOrNull(index+1)?.let {
        val goal=when {
            it.has("seconds") -> duration(it.getLong("seconds"))
            it.has("meters") -> distanceLabel(it.getLong("meters"))
            else -> ""
        }
        it.str("name")+if(goal.isBlank()) "" else " · $goal"
    }
    private val bpm=s.optInt("pulseBpm").takeIf { it>0 && !paused }
    private val speed=s.optDouble("liveSpeed").takeIf { it.isFinite() && it>=0 && !paused && s.optBoolean("gps") }
    private val intensity=step?.optJSONObject("intensity")
    val speedGoal=step?.has("minMps")==true
    private val pace=if(speedGoal) intensity?.str("typ")=="pace_km" else sport=="Laufen"
    val pulseFirst=step?.has("low")==true || (!speedGoal && (s.has("pulseState") || bpm!=null))
    private val pulse=Readout("Puls",bpm?.toString() ?: "–","bpm")
    private val tempo=if(pace) Readout("Pace",speed?.takeIf { it>0.1 }?.let {
        clock((200/it).roundToLong()*5).removePrefix("0")
    } ?: "–","min/km") else Readout("Geschwindigkeit",speed?.let { decimal(it*3.6) } ?: "–","km/h")
    val primary=if(pulseFirst) pulse else tempo
    val other=if(pulseFirst) tempo else pulse
    val target=when {
        step==null -> null
        step.has("low") -> targetBar("${step.str("low")}–${step.str("high")} bpm",bpm?.toDouble(),
            step.getDouble("low"),step.getDouble("high"))
        speedGoal -> targetBar(step.intensityLabel().replace('.',',').removeSuffix(" min/km"),
            speed,step.getDouble("minMps"),step.getDouble("maxMps"))
        else -> null
    }
    val effort=intensity?.takeIf { it.str("typ")=="subjektiv" }?.str("wert")
    private val meters=s.optDouble("meters",0.0)
    val distance=if(meters>0 || s.optBoolean("gps")) decimal(meters/1000,2) else "–"
    val elapsed=elapsedLabel(s.optLong("elapsed"))
    val fraction=when {
        step==null -> 0f
        step.has("meters") -> 1f-((meters-s.optDouble("startMeters",0.0))/step.getDouble("meters")).toFloat()
        step.has("seconds") -> 1f-s.phaseTime().toFloat()/step.getLong("seconds")
        else -> 0f
    }.coerceIn(0f,1f)
    val remaining=when {
        step==null -> Readout("Gesamtzeit",elapsed)
        step.has("meters") -> {
            val left=ceil(step.getDouble("meters")-(meters-s.optDouble("startMeters",0.0))).toLong().coerceAtLeast(0)
            if(left>=10000) Readout("Reststrecke",decimal(left/1000.0,2),"km")
            else Readout("Reststrecke",left.toString(),"m")
        }
        step.has("seconds") -> Readout("Restzeit",elapsedLabel((step.getLong("seconds")-s.phaseTime()).coerceAtLeast(0)))
        else -> Readout("Abschnittszeit",elapsedLabel(s.phaseTime()))
    }
    val status=if(paused) "" else listOfNotNull(
        if(!s.optBoolean("gpsEnabled")) "Ohne GPS" else if(!s.optBoolean("gps")) "Suche GPS …" else null,
        if(bpm==null && (pulseFirst || s.has("pulseState"))) s.str("pulseState").ifBlank { "Kein Pulssensor" } else null
    ).joinToString(" · ")
}
