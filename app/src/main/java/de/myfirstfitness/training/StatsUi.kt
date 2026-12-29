package de.myfirstfitness.training

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.*

private fun durationStat(seconds:Long)=when {
    seconds>=3600 -> (seconds/3600).toString()+" h "+seconds%3600/60+" min"
    seconds>=60 -> (seconds/60).toString()+" min"
    else -> "$seconds s"
}
internal fun Bucket.timeLabel(sport:String?=null):String {
    val parts=activities.flatMap { it.parts }.filter { sport==null || it.str("sport")==sport }
    if(parts.isNotEmpty() && parts.none { it.has("elapsed") }) return "–"
    return durationStat(if(sport==null) seconds else times.getValue(sport))
}
internal fun Bucket.rangeLabel():String {
    val fmt=DateTimeFormatter.ofPattern("dd.MM.yy")
    return start.format(fmt)+" – "+end.format(fmt)
}

@Composable private fun Picker(label:String,items:List<String>,modifier:Modifier=Modifier,select:(Int)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(onClick={open=true},shape=ControlShape,modifier=Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal=12.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(label,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                Icon(Icons.Rounded.ExpandMore,null)
            }
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false}) {
            items.forEachIndexed { index,item ->
                DropdownMenuItem(text={Text(item)},onClick={open=false;select(index)})
            }
        }
    }
}

@Composable internal fun Stats(db:Data,app:TrainingApp,today:LocalDate) {
    var period by rememberSaveable { mutableStateOf(StatsPeriod.QUARTER) }
    var scope by rememberSaveable { mutableStateOf(PlanScope.ALL) }
    var sport by rememberSaveable { mutableStateOf<String?>(null) }
    val brand=LocalBrand.current
    PageTitle("Statistik")
    Row(Modifier.fillMaxWidth().background(brand.surface,ControlShape).padding(4.dp)) {
        StatsPeriod.entries.forEach { p ->
            Surface(onClick={period=p},shape=ControlShape,modifier=Modifier.weight(1f),
                color=if(p==period)brand.tint(brand.accent) else brand.surface,
                contentColor=if(p==period)brand.accent else brand.muted) {
                Box(Modifier.heightIn(min=42.dp),contentAlignment=Alignment.Center) {
                    Text(p.label,style=MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        val options=listOf("Alle Sportarten")+sports
        Picker(sport ?: options.first(),options,Modifier.weight(1.25f)) { sport=sports.getOrNull(it-1) }
        Picker(scope.label,PlanScope.entries.map { it.label },Modifier.weight(1f)) { scope=PlanScope.entries[it] }
    }
    val data=remember(db,today,period,sport,scope) { db.statistics(today,period,sport,scope) }
    Volume(data,sport) { sport=it }
    when(val s=sport) {
        "Laufen","Radfahren","Wandern","Schwimmen" -> if(data.total.activities.isNotEmpty()) key(s,data) { EnduranceStats(data,requireNotNull(s),app) }
        "Krafttraining" -> StrengthStats(data)
    }
    if(data.outcomes.sum()>0) PlanStats(data,scope)
    if(sport==null || sport=="Laufen") KneeStats(data)
    if(data.ratings.isNotEmpty()) FitStats(data.ratings)
    if(sport==null && data.total.checks.isNotEmpty()) Block {
        Head("Regeneration")
        Note("Alle Tageschecks · Skala 0 bis 10")
        val keys=listOf(brand.accent to "Motivation",brand.warning to "Müdigkeit",brand.bike to "Muskelkater")
        FlowRow(horizontalArrangement=Arrangement.spacedBy(12.dp)) { keys.forEach { StatKey(it.first,it.second) } }
        Trend(data,keys.map { (color,key)-> color to data.buckets.map { it.checks.meanScore(key) } },fixedScale=true)
    }
}

private fun StatsResult.interval():String {
    if(weekly) return "Woche"
    val n=ChronoUnit.MONTHS.between(total.start.withDayOfMonth(1),total.end.withDayOfMonth(1))/18+1
    return if(n==1L)"Monat" else "$n Monate"
}

@Composable private fun Volume(data:StatsResult,sport:String?,select:(String)->Unit) = Block {
    val brand=LocalBrand.current
    var index by remember(data) { mutableStateOf<Int?>(null) }
    val b=index?.let { data.buckets[it] } ?: data.total
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text("Trainingsumfang",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
        Text("pro "+data.interval(),color=brand.accent,style=MaterialTheme.typography.labelMedium)
    }
    if(data.total.activities.isEmpty()) { Note("Noch keine passenden Aktivitäten.");return@Block }
    Text(b.timeLabel(),style=MaterialTheme.typography.headlineLarge)
    val days=b.activities.distinctBy { it.day }.size
    val count=b.activities.size
    Note(b.rangeLabel()+" · "+(if(days==1)"1 Trainingstag" else "$days Trainingstage")+" · "+if(count==1)"1 Einheit" else "$count Einheiten")
    if(index==null && data.previous!=null && b.seconds>0) {
        val delta=((b.seconds.toDouble()/data.previous-1)*100).roundToInt()
        Text((if(delta>0)"+" else "")+"$delta % zum vorherigen Zeitraum",color=brand.accent,style=MaterialTheme.typography.labelLarge)
    }
    VolumeBars(data,index) { index=it }
    if(sport==null) {
        b.times.keys.sortedByDescending { b.times[it] }.chunked(2).forEach { pair ->
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                pair.forEach { name ->
                    Row(Modifier.weight(1f).heightIn(min=38.dp).clickable(enabled=name in sports) { select(name) },
                        verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { StatKey(brand.sport(name),name) }
                        Text(b.timeLabel(name),style=MaterialTheme.typography.labelMedium)
                    }
                }
                if(pair.size==1) Spacer(Modifier.weight(1f))
            }
        }
    } else if(index==null && b.seconds>0) {
        Note("Ø "+durationStat(b.seconds*7/(ChronoUnit.DAYS.between(b.start,b.end)+1))+" pro Woche")
    }
    if(b.activities.any { e->e.parts.any { !it.has("elapsed") || (it.swim() && !it.has("meters")) } })
        Note("Summen enthalten nur eingetragene Zeiten und Strecken.")
}

@Composable private fun Figures(values:List<Pair<String,String>>) {
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        values.forEach { (label,value) ->
            Column(Modifier.weight(1f)) {
                Text(label,style=MaterialTheme.typography.labelMedium,color=LocalBrand.current.muted)
                Text(value,fontWeight=FontWeight.Bold)
            }
        }
    }
}

@Composable private fun EnduranceStats(data:StatsResult,sport:String,app:TrainingApp) = Block {
    val entries=data.total.activities
    val efforts by produceState<Map<String,List<Effort>>>(emptyMap(),entries,sport) {
        value=emptyMap()
        if(sport!="Schwimmen") value=withContext(Dispatchers.Default) { computeEfforts(entries,sport,app.journal) }
    }
    val pace=sport=="Laufen" || sport=="Schwimmen"
    val unit=when(sport) { "Laufen"->"min/km";"Schwimmen"->"min/100 m";else->"km/h" }
    val flat=efforts.takeIf { sport!="Wandern" && data.total.rate(sport,it)!=null }
    fun display(v:Double)=if(pace)clock(v.roundToLong()) else decimalStat(v)
    Head(when(sport) { "Laufen"->"Laufpace";"Schwimmen"->"Schwimmtempo";"Wandern"->"Wandertempo";else->"Geschwindigkeit" })
    Note(if(flat!=null)"Flache Abschnitte bei 140–150 bpm · ±1 % Steigung" else "Durchschnitt pro "+data.interval())
    val color=LocalBrand.current.sport(sport)
    data.total.rate(sport,flat)?.let { rate ->
        Text(display(rate)+" "+unit,color=color,style=MaterialTheme.typography.headlineMedium)
        Trend(data,listOf(color to data.buckets.map { it.rate(sport,flat) }),pace=pace,format=::display)
    } ?: Note("Für die Berechnung fehlen Zeit oder Strecke.")
    val ascents=efforts.values.flatten().mapNotNull { it.ascent }
    val distances=entries.map { it.meters }.filter { it>0 }
    Figures(buildList {
        if(distances.isNotEmpty()) {
            add("Strecke" to (decimalStat(distances.sum()/1000)+" km"))
            add("Längste Einheit" to (decimalStat(distances.max()/1000)+" km"))
        }
        if(ascents.isNotEmpty()) add("Anstieg" to (ascents.sum().roundToInt().toString()+" m"))
    })
}

@Composable private fun StrengthStats(data:StatsResult) = Block {
    Head("Kraftfortschritt")
    val options=remember(data) { data.exerciseScores().values.sortedBy { it.last().name } }
    if(options.isEmpty()) { Note("Noch keine aufgezeichneten Sätze.");return@Block }
    var index by remember(options) { mutableIntStateOf(0) }
    val sets=options[index]
    Picker(sets.last().name,options.map { it.last().name }) { index=it }
    val unit=if(sets.first().timed)" s" else " Wdh."
    Note("Bester Satz pro "+data.interval())
    val points=data.buckets.map { b -> sets.filter { it.day in b.start..b.end }.maxOfOrNull { it.value.toDouble() } }
    Trend(data,listOf(LocalBrand.current.strength to points)) { it.roundToInt().toString() }
    val best=sets.groupBy { it.day }.values.map { group->group.maxOf { it.value } }
    Figures(listOf("Anfang" to (best.first().toString()+unit),"Zuletzt" to (best.last().toString()+unit),"Bestleistung" to (best.max().toString()+unit)))
}

@Composable private fun PlanStats(data:StatsResult,scope:PlanScope)=Block {
    val brand=LocalBrand.current
    val counts=data.outcomes
    val colors=listOf(brand.success,brand.warning,brand.error,brand.muted,brand.accent)
    val icons=listOf(Icons.Rounded.CheckCircle,Icons.Rounded.Contrast,Icons.Rounded.Cancel,Icons.AutoMirrored.Rounded.Help,Icons.Rounded.Add)
    val labels=listOf("Vollständig","Teilweise absolviert","Ausgefallen","Ungeklärt","Ohne Plan")
    Head("Trainingsplan")
    Text(counts.first().toString()+" von "+counts.sum()+" vollständig",style=MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth().height(10.dp),horizontalArrangement=Arrangement.spacedBy(2.dp)) {
        counts.forEachIndexed { i,n -> if(n>0) Spacer(Modifier.weight(n.toFloat()).fillMaxHeight().background(colors[i],ControlShape)) }
    }
    (counts+data.free).forEachIndexed { i,n ->
        if(n>0 && (i<4 || scope==PlanScope.ALL)) Row(verticalAlignment=Alignment.CenterVertically) {
            Icon(icons[i],null,Modifier.size(20.dp),tint=colors[i])
            Text(labels[i],Modifier.padding(start=8.dp).weight(1f))
            Text(n.toString(),fontWeight=FontWeight.Bold)
        }
    }
}

@Composable private fun KneeStats(data:StatsResult) {
    if(data.total.activities.none { it.running.isNotEmpty() }) return
    Block {
        val brand=LocalBrand.current
        Head("Laufen & Knie")
        Note("Laufstrecke in km")
        val km=data.buckets.map { b ->
            val runs=b.activities.flatMap { it.running }
            if(runs.isNotEmpty() && runs.none { it.has("meters") }) null else runs.sumOf { it.optDouble("meters",0.0) }/1000
        }
        Trend(data,listOf(brand.run to km))
        Note("Ø Kniebeschwerden · 0 bis 10")
        FlowRow(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            StatKey(brand.run,"Direkt danach")
            StatKey(brand.bike,"Am Folgetag")
        }
        fun scores(key:String)=data.buckets.map { b -> b.activities.filter { it.running.isNotEmpty() }.map { it.log }.meanScore(key) }
        Trend(data,listOf(brand.run to scores("knees"),brand.bike to scores("nextKnee")),fixedScale=true)
    }
}

@Composable private fun FitStats(ratings:List<Int>)=Block {
    val brand=LocalBrand.current
    Head("Wie war die Belastung?")
    Text((ratings.count { it==3 }*100.0/ratings.size).roundToInt().toString()+" % genau richtig",
        color=brand.accent,style=MaterialTheme.typography.titleMedium)
    fitLabels.forEachIndexed { i,name ->
        val count=ratings.count { it==i+1 }
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(name,Modifier.weight(1.2f),style=MaterialTheme.typography.bodyMedium)
            Box(Modifier.weight(1f).height(9.dp).background(brand.line,ControlShape)) {
                Spacer(Modifier.fillMaxWidth(count.toFloat()/ratings.size).fillMaxHeight().background(
                    when(i) { 2->brand.accent;3,4->brand.warning;else->brand.swim },ControlShape))
            }
            Text(count.toString(),fontWeight=FontWeight.Bold)
        }
    }
}
