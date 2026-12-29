package de.myfirstfitness.training

// Split a fix crossing a phase boundary proportionally, retaining the original split distances.
internal fun smoothTravel(raw:List<Travel>,cuts:java.util.SortedSet<Long>):List<Travel> {
    val result=ArrayList<Travel>(raw.size)
    val boundaries=cuts.iterator()
    var cut=if(boundaries.hasNext()) boundaries.next() else Long.MAX_VALUE
    var phase=0L
    var begin=0
    for(edge in raw) {
        var from=edge.from
        while(from<edge.to) {
            while(cut<=from) {
                phase=cut
                cut=if(boundaries.hasNext()) boundaries.next() else Long.MAX_VALUE
            }
            val last=result.lastOrNull()
            if(last!=null && (last.to!=from || last.segment!=edge.segment || last.phaseStart!=phase)) {
                filterPace(result.subList(begin,result.size))
                begin=result.size
            }
            val to=minOf(edge.to,cut)
            val fraction=(to-from).toDouble()/(edge.to-edge.from)
            val meters=edge.meters*fraction
            result.add(edge.copy(from=from,to=to,meters=meters,smoothMeters=meters,
                rise=edge.rise?.times(fraction),phaseStart=phase))
            from=to
        }
    }
    filterPace(result.subList(begin,result.size))
    return result
}

// Centered 60 s mean speed. Reflect the signal at phase boundaries so no other pace leaks in.
private fun filterPace(group:List<Travel>) {
    if(group.size<2) return
    val times=LongArray(group.size+1)
    val distances=DoubleArray(times.size)
    times[0]=group.first().from
    group.forEachIndexed { i,e ->
        times[i+1]=e.to
        distances[i+1]=distances[i]+e.meters
    }
    val start=times.first()
    val end=times.last()
    val radius=minOf(30000L,(end-start)/4)
    if(radius==0L) return
    fun distance(t:Long):Double {
        if(t<start) return -distance(2*start-t)
        if(t>end) return 2*distances.last()-distance(2*end-t)
        val index=times.binarySearch(t)
        if(index>=0) return distances[index]
        val i=-index-2
        return distances[i]+group[i].meters*(t-times[i])/(times[i+1]-times[i])
    }
    for(e in group) {
        val mid=(e.from+e.to)/2
        e.smoothMeters=(distance(mid+radius)-distance(mid-radius))*(e.to-e.from)/(2*radius)
    }
    val total=group.sumOf { it.smoothMeters }
    if(total>0) group.forEach { it.smoothMeters*=distances.last()/total }
}
