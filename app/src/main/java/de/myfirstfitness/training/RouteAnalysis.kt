package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

internal fun JSONObject.appendClock(stamp:Long,ms:Long) {
    val clock=optJSONArray("routeClock") ?: JSONArray().also { put("routeClock",it) }
    clock.put(JSONObject().put("stamp",stamp).put("ms",ms))
}

// The rest of the analysis only sees active time, horizontal distance and relative elevation.
internal data class Travel(val from:Long,val to:Long,val meters:Double,var rise:Double?=null,
    val segment:Int=0,var barometric:Boolean=false,var smoothMeters:Double=meters,val phaseStart:Long=0)

private fun Point.distance(other:Point):Float {
    val lat=Math.toRadians(latitude)
    val next=Math.toRadians(other.latitude)
    val a=sin((next-lat)/2).pow(2)+cos(lat)*cos(next)*sin(Math.toRadians(other.longitude-longitude)/2).pow(2)
    return (12742000*asin(sqrt(a.coerceIn(0.0,1.0)))).toFloat()
}

internal fun JSONObject.travel(points:List<Point>,durationMs:Long,
    onEdge:((Travel,Point,Point)->Unit)?=null):List<Travel> {
    val anchors=items("routeClock").associate { it.optLong("stamp") to it.optLong("ms") }
    val start=optLong("started")
    // Legacy recordings have no pause offsets. Only use an unambiguous wall clock.
    var offset:Long?=start.takeIf { anchors.isEmpty() && start>0 && abs(optLong("ended")-start-durationMs)<=2000 }
    val result=mutableListOf<Travel>()
    val elevation=Elevation()
    var segment=0
    var previous:Point?=null
    for(point in points) {
        anchors[point.stamp]?.let {
            elevation.finish()
            segment++
            previous=null
            offset=point.stamp-it
        }
        val origin=offset ?: continue
        if(point.accuracy !in 0.1f..25f) continue
        val old=previous
        if(old==null || point.stamp-old.stamp>10000) {
            elevation.finish()
            previous=point
            continue
        }
        val distance=old.distance(point)
        when(movement(distance,(point.stamp-old.stamp)/1000.0,point.accuracy,old.accuracy,point.speed)) {
            FixAction.HOLD -> continue
            FixAction.RESET -> elevation.finish()
            FixAction.COUNT -> {
                val from=old.stamp-origin
                val to=point.stamp-origin
                if(from>=0 && to<=durationMs+1000 && from>=(result.lastOrNull()?.to ?: 0L)) {
                    val edge=Travel(from,to,distance.toDouble(),segment=segment)
                    result.add(edge)
                    onEdge?.invoke(edge,old,point)
                    elevation.add(edge,old,point)
                } else elevation.finish()
            }
        }
        previous=point
    }
    elevation.finish()
    val cuts=steps().runningFold(0L) { total,step -> total+step.optLong("actual")*1000 }
    return smoothTravel(result,(cuts+spans().map { it.from }).filter { it<durationMs }.toSortedSet())
}
