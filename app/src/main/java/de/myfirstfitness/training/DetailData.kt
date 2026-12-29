package de.myfirstfitness.training

import org.json.JSONObject
import java.util.Locale
import kotlin.math.*

internal data class World(val x:Double,val y:Double)
internal fun Point.world()=World((longitude+180)/360,
    (1-asinh(tan(Math.toRadians(latitude.coerceIn(-85.05112878,85.05112878))))/PI)/2)

internal data class RouteEdge(val from:Long,val to:Long,val a:World,val b:World) {
    fun position(ms:Long):World {
        val t=((ms-from).toDouble()/(to-from)).coerceIn(0.0,1.0)
        return World(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t)
    }
}
internal data class Phase(val name:String,val start:Long,val end:Long)
internal data class ReadingWindow(val start:Double,val duration:Double,val bpm:Double?,
    val tempo:Double?,val height:Double?,val grade:Double?,val distance:Double?,
    val cadence:Double?=null,val stepLength:Double?=null) {
    val middle get()=start+duration/2
}
internal data class DetailPart(val span:Span,val route:List<RouteEdge>,val windows:List<ReadingWindow>,
    val phases:List<Phase>,val report:JSONObject) {
    val duration=(span.to-span.from)/1000.0
    fun location(seconds:Double):World? {
        val ms=span.from+(seconds*1000).roundToLong()
        val i=route.binarySearchBy(ms) { it.to }
        val edge=route.getOrNull(if(i>=0)i else -i-1) ?: return null
        return if(ms>=edge.from) edge.position(ms) else null
    }
}
internal fun tempoText(value:Double?,running:Boolean):String=when {
    value==null -> "–"
    running -> clock(value.roundToLong()).removePrefix("0")
    else -> "%.1f".format(Locale.GERMAN,value)
}

internal fun JSONObject.detailParts(points:List<Point>,samples:List<Pulse>):List<DetailPart> {
    val spans=spans()
    val duration=spans.maxOfOrNull { it.to } ?: return emptyList()
    val route=mutableListOf<RouteEdge>()
    val edges=travel(points,duration) { e,a,b -> route.add(RouteEdge(e.from,e.to,a.world(),b.world())) }
    return spans.mapNotNull { span ->
        val report=withRunning(span,span.analysis(edges,samples,emptyList())) ?:
            if((has("garminId") || has("mergedGarminId")) && samples.isNotEmpty())
            JSONObject().put("series",org.json.JSONArray()) else return@mapNotNull null
        var distance=0.0
        var height=0.0
        val rows=report.getJSONArray("series")
        val windows=List(rows.length()) { i ->
            val row=rows.getJSONArray(i)
            fun number(column:Int)=row.optDouble(column).takeIf { it.isFinite() }
            val meters=number(3)
            val speed=number(4)
            val seconds=row.getDouble(1)
            val tempo=if(span.sport=="Laufen") {
                if(speed!=null && meters!=null && meters>0) seconds*1000/meters else null
            } else speed
            val change=number(5)?.let { it-row.getDouble(6) }
            height+=change ?: 0.0
            distance+=meters ?: 0.0
            ReadingWindow(row.getDouble(0),seconds,number(2),tempo,change?.let { height },number(7),meters?.let { distance-it/2 })
        }
        var cursor=0L
        val phases=steps().filter { it.optInt("blockIndex")==span.block &&
            it.str("sport").ifBlank { str("sport") }==span.sport && it.optLong("actual")>0 }.map {
            val start=cursor
            cursor+=it.getLong("actual")
            Phase(it.str("name"),start,cursor)
        }
        // Garmin smart recording may supply fewer than three readings per 30 s.
        // Include sparse buckets locally without relaxing the export threshold.
        val local=if(has("garminId") || has("mergedGarminId")) {
            val buckets=windows.associateBy { it.start.toLong() }.toMutableMap()
            for(row in report.items("runningSeries")) {
                val start=row.getLong("startS")
                val w=buckets[start] ?: ReadingWindow(start.toDouble(),min(30.0,(span.to-span.from)/1000.0-start),
                    null,null,null,null,null)
                buckets[start]=w.copy(cadence=row.optDouble("cadenceSpm").takeIf { it.isFinite() },
                    stepLength=row.optDouble("stepLengthCm").takeIf { it.isFinite() })
            }
            samples.filter { it.elapsedMs in span.from until span.to }.groupBy { (it.elapsedMs-span.from)/30000*30 }
                .forEach { (start,group) ->
                    val w=buckets[start] ?: ReadingWindow(start.toDouble(),min(30.0,(span.to-span.from)/1000.0-start),
                        null,null,null,null,null)
                    if(w.bpm==null) buckets[start]=w.copy(bpm=group.map { it.bpm }.average())
                }
            buckets.toSortedMap().values.toList()
        } else windows
        DetailPart(span,route.filter { it.from>=span.from && it.from<span.to && it.to<=span.to+1000 },local,phases,report)
    }
}
