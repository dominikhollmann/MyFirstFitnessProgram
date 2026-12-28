package de.myfirstfitness.training

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

internal fun JSONObject.appendClock(stamp:Long,ms:Long) {
    val clock=optJSONArray("routeClock") ?: JSONArray().also { put("routeClock",it) }
    clock.put(JSONObject().put("stamp",stamp).put("ms",ms))
}

// The rest of the analysis only sees active time, horizontal distance and relative elevation.
internal data class Travel(val from:Long,val to:Long,val meters:Double,var rise:Double?=null)

private fun Point.distance(other:Point):Float {
    val lat=Math.toRadians(latitude)
    val next=Math.toRadians(other.latitude)
    val a=sin((next-lat)/2).pow(2)+cos(lat)*cos(next)*sin(Math.toRadians(other.longitude-longitude)/2).pow(2)
    return (12742000*asin(sqrt(a.coerceIn(0.0,1.0)))).toFloat()
}

private class Elevation {
    private val edges=mutableListOf<Travel>()
    private val heights=mutableListOf<Double>()
    fun add(edge:Travel,a:Double?,b:Double?) {
        if(a==null || b==null || !a.isFinite() || !b.isFinite()) {
            finish()
            return
        }
        if(edges.isEmpty()) heights.add(a)
        edges.add(edge)
        heights.add(b)
    }
    fun finish() {
        // Median rejects isolated spikes. Accumulate small changes before accepting a new level.
        if(edges.size>=4) {
            fun level(i:Int):Double {
                val window=heights.subList(max(0,i-2),min(heights.size,i+3)).sorted()
                return window[window.size/2]
            }
            var base=0
            var height=level(0)
            var distance=0.0
            var trend=0.0
            for(i in 1..edges.size) {
                distance+=edges[i-1].meters
                if(distance<25 && i!=edges.size) continue
                val next=level(i)
                val delta=next-height
                if(abs(delta)<3 && i!=edges.size && distance<300) continue
                val continuation=trend*delta>0 && abs(delta)<=distance*0.4
                if((distance>=15 || continuation) && abs(delta)<=distance*0.4) {
                    val slope=if(abs(delta)>=3 || continuation) delta/distance else 0.0
                    for(j in base until i) edges[j].rise=edges[j].meters*slope
                    trend=slope
                } else trend=0.0
                base=i
                height=next
                distance=0.0
            }
        }
        edges.clear()
        heights.clear()
    }
}

internal fun JSONObject.travel(points:List<Point>,durationMs:Long,
    onEdge:((Travel,Point,Point)->Unit)?=null):List<Travel> {
    val anchors=items("routeClock").associate { it.optLong("stamp") to it.optLong("ms") }
    val start=optLong("started")
    // Legacy recordings have no pause offsets. Only use an unambiguous wall clock.
    var offset:Long?=start.takeIf { anchors.isEmpty() && start>0 && abs(optLong("ended")-start-durationMs)<=2000 }
    val result=mutableListOf<Travel>()
    val elevation=Elevation()
    var previous:Point?=null
    for(point in points) {
        anchors[point.stamp]?.let {
            elevation.finish()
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
                    val edge=Travel(from,to,distance.toDouble())
                    result.add(edge)
                    onEdge?.invoke(edge,old,point)
                    elevation.add(edge,old.altitude,point.altitude)
                } else elevation.finish()
            }
        }
        previous=point
    }
    elevation.finish()
    return result
}
