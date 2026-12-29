package de.myfirstfitness.training

import org.json.JSONObject
import kotlin.math.roundToLong

private fun pace(raw:String):Double {
    require(raw.matches(Regex("[0-9]{2}:[0-5][0-9]")))
    return (raw.take(2).toInt()*60+raw.takeLast(2).toInt()).toDouble().also { require(it>0) }
}

internal fun JSONObject.setIntensity(i:JSONObject,sport:String) {
    val type=i.label("typ")
    if(type=="subjektiv") {
        i.only("typ wert")
        require(i.label("wert") in listOf("Sehr locker","Locker","Moderat","Anstrengend","Sehr anstrengend"))
    } else {
        i.only("typ von bis")
        if(type=="hfmax") {
            val low=i.num("von",1..100)
            put("lowPct",low).put("highPct",i.num("bis",low..100))
            return
        }
        require(sport in listOf("Laufen","Radfahren","Wandern","Schwimmen"))
        val (min,max)=when(type) {
            "geschwindigkeit" -> {
                require(i.get("von") is Number && i.get("bis") is Number)
                i.getDouble("von")/3.6 to i.getDouble("bis")/3.6
            }
            "pace_100m","pace_km" -> {
                require((sport=="Schwimmen")== (type=="pace_100m"))
                val distance=if(type=="pace_km") 1000.0 else 100.0
                distance/pace(i.label("bis")) to distance/pace(i.label("von"))
            }
            else -> error("Unbekannte Intensität")
        }
        require(min>0 && min<=max && max<=100)
        put("minMps",min).put("maxMps",max).put("speedMps",(min+max)/2)
    }
    put("intensity",i)
}

internal fun JSONObject.intensityLabel(heart:HeartRate=HeartRate()):String {
    if(has("low")) return "Zielpuls "+heart.target(this)
    val i=optJSONObject("intensity") ?: return ""
    if(i.str("typ")=="subjektiv") return i.str("wert")
    return i.str("von")+"–"+i.str("bis")+i.unitLabel()
}
private fun JSONObject.unitLabel()=when(str("typ")) {
    "pace_km" -> " min/km"
    "pace_100m" -> " min/100 m"
    else -> " km/h"
}
internal fun JSONObject.speedLabel(speed:Double):String {
    val i=optJSONObject("intensity") ?: return ""
    if(speed<=0.1) return "–"
    return (when(i.str("typ")) {
        "pace_km" -> clock((200/speed).roundToLong()*5)
        "pace_100m" -> clock((100/speed).roundToLong())
        else -> "%.1f".format(speed*3.6)
    })+i.unitLabel()
}

// A fresh window per section. A gap must not count towards the warning delay.
internal class SpeedGuide {
    private val samples=ArrayDeque<Pair<Long,Double>>()
    private var since=0L
    private var direction=0
    fun accept(step:JSONObject?,ms:Long,meters:Double):Pair<Double?,String?> {
        if(!meters.isFinite() || meters<0 || samples.lastOrNull()?.let { ms<=it.first }==true) return null to null
        if(samples.isNotEmpty() && (ms-samples.last().first>5000 || meters<samples.last().second)) {
            samples.clear()
            direction=0
        }
        samples.addLast(ms to meters)
        val cutoff=ms-15000
        while(samples.size>1 && samples[1].first<=cutoff) samples.removeFirst()
        val (first,distance)=samples.first()
        if(ms-first<5000) return null to null
        val start=maxOf(cutoff,first)
        val (second,next)=samples[1]
        val baseline=distance+(next-distance)*(start-first)/(second-first)
        val avg=(meters-baseline)*1000/(ms-start)
        if(step==null || !step.has("minMps")) return avg to null
        val band=when {
            avg<step.getDouble("minMps") -> -1
            avg>step.getDouble("maxMps") -> 1
            else -> 0
        }
        if(band!=direction) { direction=band; since=ms }
        val message=if(direction!=0 && ms-since>=15000) {
            since=ms+45000
            if(direction<0) "Etwas schneller" else "Etwas langsamer"
        } else null
        return avg to message
    }
}

internal fun JSONObject.spokenIntensity():String {
    if(has("low")) return "Zielpuls "+str("low")+" bis "+str("high")
    val i=optJSONObject("intensity") ?: return intensityLabel().replace("–"," bis ")
    fun time(key:String):String {
        val raw=i.str(key)
        val min=raw.take(2).toInt()
        val sec=raw.takeLast(2).toInt()
        return listOfNotNull(if(min>0) "$min Minuten" else null,if(sec>0) "$sec Sekunden" else null).joinToString(" ")
    }
    return when(i.str("typ")) {
        "pace_km" -> time("von")+" bis "+time("bis")+" pro Kilometer"
        "geschwindigkeit" -> (i.str("von")+" bis "+i.str("bis")).replace('.',',')+" Kilometer pro Stunde"
        else -> intensityLabel()
    }
}
