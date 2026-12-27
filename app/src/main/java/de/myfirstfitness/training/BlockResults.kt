package de.myfirstfitness.training

import org.json.*

private fun JSONObject.groups()=steps().withIndex().filter { it.value.has("actual") }
    .groupBy { it.value.optInt("blockIndex") to it.value.str("sport").ifBlank { str("sport") } }

internal fun JSONObject.recordPulseResults(values:List<Pulse>,endMs:Long):JSONObject? {
    val byStep=values.groupBy { it.step }
    val stepList=steps()
    var end=0L
    val results=JSONArray()
    for((key,group) in groups()) {
        val samples=mutableListOf<Pulse>()
        for((index,x) in group) {
            end+=x.optLong("actual")*1000
            val subset=byStep[index].orEmpty()
            samples.addAll(subset)
            x.put("heartRate",pulseSummary(subset,if(index==stepList.lastIndex) endMs else end))
        }
        results.put(JSONObject().put("sport",key.second).put("blockIndex",key.first)
            .put("elapsed",group.sumOf { it.value.optLong("actual") })
            .put("meters",group.sumOf { it.value.optDouble("actualMeters",0.0) })
            .put("heartRate",pulseSummary(samples,if(group.last().index==stepList.lastIndex) endMs else end)))
    }
    if(results.length()>0) put("blockResults",results)
    return pulseSummary(values,endMs)
}

internal fun JSONObject.withSwimValues(minutes:String,meters:String):JSONObject? {
    val swim=JSONObject().swimTotals(minutes,meters) ?: return null
    val old=optJSONObject("swimActual")
    return copyJson().apply {
        put("elapsed",optLong("elapsed")-(old?.optLong("elapsed") ?: 0L)+swim.optLong("elapsed"))
        put("meters",optDouble("meters",0.0)-(old?.optDouble("meters",0.0) ?: 0.0)+swim.optDouble("meters",0.0))
        put("swimActual",swim.put("sport","Schwimmen").put("blockIndex",0))
    }
}
internal fun JSONObject.results()=listOfNotNull(optJSONObject("swimActual"))+items("blockResults")

internal fun JSONObject.statsParts():List<JSONObject> = when {
    bars().size==1 -> listOf(this)
    items("blockResults").isNotEmpty() -> results()
    bars().size>1 -> listOf(copyJson().put("sport",bars().joinToString(" → ")))
    else -> listOf(this)
}
