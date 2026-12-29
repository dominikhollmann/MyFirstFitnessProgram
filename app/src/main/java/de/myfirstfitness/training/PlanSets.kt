package de.myfirstfitness.training

import org.json.JSONObject

internal data class PlanSet(val steps:List<JSONObject>,val count:Int,val betweenOnly:Boolean=false) {
    val compact get()=count>1 && (steps.size==1 || steps.size==2 && steps.last().plainRest())
    fun heading():String {
        if(!compact) return "$count Runden"+if(betweenOnly) " · Letzte Pause entfällt" else ""
        val x=steps.first()
        val target=if(x.has("seconds")) duration(x.getLong("seconds")) else stepLabel(x)
        val pause=steps.getOrNull(1)?.let { duration(it.getLong("seconds")) }
        return "$count × $target"+when {
            pause==null -> ""
            betweenOnly -> " · $pause Pause dazwischen"
            else -> " + $pause Pause"
        }
    }
}

private fun JSONObject.plainRest()=has("seconds") && isRest() &&
    !has("link") && !has("exercise") && !has("cue") && intensityLabel().isEmpty()

// Imports and existing plans both store expanded steps. Only fold exact consecutive copies for display.
internal fun planSets(steps:List<JSONObject>):List<PlanSet> = buildList {
    val keys=steps.map { it.toString() }
    var i=0
    while(i<steps.size) {
        val first=steps[i]
        var set=PlanSet(listOf(first),1)
        if(!first.optBoolean("transition") && !first.plainRest()) {
            for(width in 1..(steps.size-i+1)/2) {
                val last=steps[i+width-1]
                if(last.optBoolean("transition") || last.str("blockIndex")!=first.str("blockIndex") ||
                    last.str("sport")!=first.str("sport")) break
                if(keys[i]!=keys.getOrNull(i+width)) continue
                var n=1
                while(i+(n+1)*width<=steps.size &&
                    (0 until width).all { k -> keys[i+k]==keys[i+n*width+k] }) n++
                // A final strength circuit can be one rest shorter than the others.
                if(width>1 && last.plainRest() && i+(n+1)*width-1==steps.size &&
                    (0 until width-1).all { k -> keys[i+k]==keys[i+n*width+k] }) {
                    set=PlanSet(steps.subList(i,i+width),n+1,true)
                    break
                }
                if(n>1) {
                    set=PlanSet(steps.subList(i,i+width),n)
                    break
                }
            }
            // Some plans put the rest only between repetitions, with no trailing pause.
            val next=i+set.count*set.steps.size
            if(!set.betweenOnly && (set.count==1 || set.steps.size==2) && steps.getOrNull(i+1)?.plainRest()==true) {
                val extra=if(set.count==1) i+2 else next
                if(keys.getOrNull(extra)==keys[i] && steps.getOrNull(extra+1)?.plainRest()!=true) {
                    set=PlanSet(steps.subList(i,i+2),set.count+1,true)
                }
            }
        }
        add(set)
        i+=set.count*set.steps.size-(if(set.betweenOnly) 1 else 0)
    }
}

// Use the original plan. Active steps acquire measurements and may be swapped during a set.
internal fun JSONObject.roundLabels():List<String?> {
    val planned=optJSONObject("source")?.steps() ?: return emptyList()
    return buildList {
        for(set in planSets(planned)) {
            repeat(set.count) { round ->
                val label=if(set.count>1) "Runde ${round+1} von ${set.count}" else null
                val skipRest=set.betweenOnly && round==set.count-1
                repeat(set.steps.size-(if(skipRest) 1 else 0)) { add(label) }
            }
        }
    }
}
