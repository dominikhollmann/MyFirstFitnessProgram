package de.myfirstfitness.training

import kotlin.math.*

private fun Point.level(pressure:Boolean):Double? {
    if(pressure) return pressureHpa?.toDouble()?.takeIf { it in 300.0..1100.0 }
        ?.let { 44330*(1-(it/1013.25).pow(0.19029495)) }
    return altitude?.takeIf { it.isFinite() && (verticalAccuracy ?: 0f)<=20f }
}

// Never subtract absolute GPS altitude from a barometric level, even on sensor dropout.
internal class Elevation {
    private val edges=mutableListOf<Travel>()
    private val heights=mutableListOf<Double>()
    private var pressure=false
    fun add(edge:Travel,a:Point,b:Point) {
        val usePressure=a.pressureHpa!=null && b.pressureHpa!=null
        if(pressure!=usePressure) finish()
        pressure=usePressure
        val first=a.level(pressure)
        val last=b.level(pressure)
        if(first==null || last==null) {
            finish()
            return
        }
        if(edges.isEmpty()) heights.add(first)
        edges.add(edge)
        heights.add(last)
    }

    fun finish() {
        if(edges.size>=4) smooth()
        edges.clear()
        heights.clear()
    }

    private fun smooth() {
        val x=DoubleArray(heights.size)
        edges.forEachIndexed { i,e -> x[i+1]=x[i]+e.meters }
        if(x.last()<15) return
        fun median(a:Int,b:Int)=heights.subList(a,b).sorted()[(b-a)/2]
        // A GPS fix can settle vertically well after the first horizontal fix.
        if(!pressure && edges.first().from<10000 && edges.last().to-edges.first().from>=30000) {
            val stop=edges.indexOfFirst { it.to-edges.first().from>=15000 }+1
            val end=edges.indexOfFirst { it.to-edges.first().from>=30000 }+1
            val unstable=(0 until stop).any { i ->
                edges[i].to-edges.first().from<=10000 && abs(heights[i+1]-heights[i])>max(4.0,edges[i].meters*0.4)
            }
            if(end>stop && unstable) {
                val reference=median(stop,end)
                for(i in 0 until stop) heights[i]=reference
            }
        }
        val levels=DoubleArray(x.size) { i -> median(max(0,i-2),min(x.size,i+3)) }
        // Integral of piecewise-linear height. Weight by distance, not time spent on a hill.
        val area=DoubleArray(x.size)
        for(i in edges.indices) area[i+1]=area[i]+edges[i].meters*(levels[i]+levels[i+1])/2
        fun integral(at:Double):Double {
            val index=x.binarySearch(at)
            if(index>=0) return area[index]
            val i=-index-2
            val d=at-x[i]
            return area[i]+d*(levels[i]+(levels[i+1]-levels[i])*d/(2*edges[i].meters))
        }
        fun filtered(i:Int):Double {
            val r=minOf(if(pressure) 12.5 else 37.5,x[i],x.last()-x[i])
            if(r<0.01) return levels[i]
            return (integral(min(x.last(),x[i]+r))-integral(max(0.0,x[i]-r)))/(2*r)
        }
        var previous=filtered(0)
        edges.forEachIndexed { i,e ->
            val next=filtered(i+1)
            e.rise=(next-previous).takeIf { abs(it)<=e.meters*0.4 }
            e.barometric=pressure
            previous=next
        }
    }
}

// Count a climb/descent only once its excursion is significant. Keep the finer profile for charts.
internal fun elevationTotals(edges:List<Travel>):Pair<Double,Double> {
    var up=0.0
    var down=0.0
    var height=0.0
    var base=0.0
    var peak=0.0
    var previous:Travel?=null
    fun commit() {
        up+=max(0.0,peak-base)
        down+=max(0.0,base-peak)
        base=peak
    }
    for(edge in edges) {
        val prior=previous
        if(edge.rise==null || prior==null || prior.to!=edge.from || prior.barometric!=edge.barometric ||
            prior.segment!=edge.segment) {
            commit()
            base=0.0
            peak=0.0
            height=0.0
        }
        previous=edge
        height+=edge.rise ?: continue
        val threshold=if(edge.barometric) 2.0 else 5.0
        if((peak-base)*(height-peak)<0 && abs(height-peak)>=threshold) commit()
        if(peak==base) {
            if(abs(height-base)>=threshold) peak=height
        } else if((peak-base)*(height-peak)>0) peak=height
    }
    commit()
    return up to down
}
