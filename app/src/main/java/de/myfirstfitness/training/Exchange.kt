package de.myfirstfitness.training

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

private fun same(a:Any?, b:Any?):Boolean = when {
    a is JSONObject && b is JSONObject -> a.length()==b.length() &&
        a.keys().asSequence().all { b.has(it) && same(a.opt(it),b.opt(it)) }
    a is JSONArray && b is JSONArray -> a.length()==b.length() &&
        (0 until a.length()).all { same(a.opt(it),b.opt(it)) }
    else -> a==b
}
private val scheduleKeys=setOf("date","time","period","until","occasion","block","after","direct","gapMinutes")
fun changeKind(a:JSONObject?, b:JSONObject?):String = when {
    a==null -> "Neu"
    b==null -> "Entfernt"
    same(a,b) -> "Unverändert"
    same(a.copyJson().apply { scheduleKeys.forEach { remove(it) } },
        b.copyJson().apply { scheduleKeys.forEach { remove(it) } }) -> "Verschoben"
    else -> "Geändert"
}

private fun JSONObject.details(plan:JSONObject):List<String> = listOf(
    dayLabel(),slot(),str("sport").takeUnless { it==title() }.orEmpty(),str("route"),mapOf("plan" to plan).timing(this).label,
    if(has("remind")) "Erinnerung ${str("remind")} Min. vorher" else "",
    if(has("drink")) "Trinken alle ${str("drink")} Min." else "",
    if(has("food")) "Essen alle ${str("food")} Min." else ""
)

private fun JSONObject.describeStep() = listOf(str("name"),str("sport"),compactGoal(this),
    if(has("low")) "${str("low")}–${str("high")} bpm" else "",
    if(has("intensity")) intensityLabel() else if(has("speedMps")) str("speedMps")+" m/s" else ""
).filter(String::isNotBlank).joinToString(" · ")

@Composable internal fun Changes(old:JSONObject, new:JSONObject) {
    val a=old.items("sessions").associateBy { it.str("id") }
    val b=new.items("sessions").associateBy { it.str("id") }
    val groups=(b.keys+a.keys).groupBy { changeKind(a[it],b[it]) }
    var expanded by remember(new) { mutableStateOf(false) }
    Text(groups.entries.joinToString(" · ") { it.value.size.toString()+" "+it.key.lowercase() })
    if(new.str("reason").isNotBlank()) Text(new.str("reason"))
    fun goal(p:JSONObject)=p.optJSONObject("goal")?.let { it.str("label")+" · "+it.dayLabel() } ?: "Kein Ziel"
    if(goal(old)!=goal(new)) Block { Text("Ziel geändert");Text(goal(old)+" → "+goal(new)) }
    for(kind in listOf("Neu","Geändert","Verschoben","Entfernt","Unverändert")) {
        val ids=groups[kind] ?: continue
        if(kind=="Unverändert") {
            TextButton(onClick={expanded=!expanded}) {
                Text(if(expanded) "Unveränderte ausblenden" else "Unveränderte anzeigen (${ids.size})")
            }
            if(!expanded) continue
        }
        ids.forEach { id ->
            val before=a[id]
            val after=b[id]
            val session=after ?: requireNotNull(before)
            Block {
                val color=when(kind) {
                    "Entfernt" -> MaterialTheme.colorScheme.error
                    "Geändert" -> LocalBrand.current.warning
                    "Verschoben" -> LocalBrand.current.swim
                    "Unverändert" -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.primary
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Surface(color=color.copy(alpha=.12f),shape=RoundedCornerShape(6.dp)) {
                        Text(kind,Modifier.padding(horizontal=7.dp,vertical=4.dp),color=color,fontWeight=FontWeight.Bold,fontSize=13.sp)
                    }
                    Text(if(before!=null && before.title()!=session.title()) before.title()+" → "+session.title() else session.title(),
                        fontWeight=FontWeight.Bold,fontSize=17.sp)
                }
                val previous=before?.details(old)
                val current=after?.details(new)
                val details=current ?: previous.orEmpty()
                Note(details.filterIndexed { i,v -> v.isNotBlank() && (previous==null || current==null || previous[i]==v) }.joinToString(" · "))
                if(previous!=null && current!=null) previous.zip(current).filter { it.first!=it.second }.forEach { (l,r) ->
                    Text(l.ifBlank { "Neu" }+" → "+r.ifBlank { "entfernt" },color=color,fontWeight=FontWeight.Bold)
                }
                val from=before?.items("swimBlock").orEmpty()+before?.steps().orEmpty()
                val to=after?.items("swimBlock").orEmpty()+after?.steps().orEmpty()
                var showAll by remember(new,id) { mutableStateOf(false) }
                val count=maxOf(from.size,to.size)
                if(count>3) TextButton(onClick={showAll=!showAll}) {
                    Text(if(showAll)"Abschnitte ausblenden" else "Alle Abschnitte ansehen ($count)")
                }
                for(i in 0 until count) {
                    val left=from.getOrNull(i)
                    val right=to.getOrNull(i)
                    if(before!=null && after!=null && !same(left,right)) {
                        Text(stepChange(left,right),color=color,fontWeight=FontWeight.Bold)
                    } else if(count<=3 || showAll) Note((right ?: requireNotNull(left)).describeStep())
                }
            }
        }
    }
    Note("Der Vorschlag ersetzt deinen gesamten Plan. Deine Aufzeichnungen bleiben erhalten.")
}

private fun compactGoal(x:JSONObject):String = when {
    x.has("meters") -> distanceLabel(x.getLong("meters"))
    x.has("seconds") && x.getLong("seconds")<60 -> x.str("seconds")+" Sek."
    x.has("seconds") && x.getLong("seconds")%60==0L -> (x.getLong("seconds")/60).toString()+" Min."
    else -> stepLabel(x)
}

fun stepChange(left:JSONObject?, right:JSONObject?):String {
    if(left!=null && right!=null && left.str("name")==right.str("name")) {
        return left.describeStep()+" → "+right.describeStep().removePrefix(right.str("name")+" · ")
    }
    return (left?.describeStep() ?: "Neu")+" → "+(right?.describeStep() ?: "entfernt")
}

enum class MessageKind { Error, Warning, Success }
@Composable fun Notice(title:String, message:String, kind:MessageKind=MessageKind.Error) {
    val scheme=MaterialTheme.colorScheme
    val (bg,fg,icon)=when(kind) {
        MessageKind.Error -> Triple(scheme.errorContainer,scheme.onErrorContainer,Icons.Rounded.Error)
        MessageKind.Warning -> Triple(LocalBrand.current.tint(LocalBrand.current.warning),LocalBrand.current.warning,Icons.Rounded.Warning)
        MessageKind.Success -> Triple(LocalBrand.current.tint(LocalBrand.current.success),LocalBrand.current.success,Icons.Rounded.CheckCircle)
    }
    Surface(Modifier.fillMaxWidth().semantics { liveRegion=LiveRegionMode.Polite },color=bg,contentColor=fg,shape=ControlShape) {
        Row(Modifier.padding(14.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Icon(icon,null)
            Column {
                Text(title,fontWeight=FontWeight.Bold)
                if(message.isNotBlank()) Text(message)
            }
        }
    }
}
