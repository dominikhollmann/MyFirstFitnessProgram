package de.myfirstfitness.training

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

internal fun decimalStat(value:Double)="%.1f".format(Locale.GERMAN,value)

@Composable internal fun StatKey(color:Color,name:String) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(9.dp)) { drawCircle(color) }
        Text(name,style=MaterialTheme.typography.labelMedium)
    }
}

@Composable private fun ChartFrame(data:StatsResult,labels:List<String>,content:@Composable BoxScope.()->Unit) {
    val brand=LocalBrand.current
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.height(136.dp).padding(end=6.dp),Arrangement.SpaceBetween,Alignment.End) {
            labels.forEach { Text(it,color=brand.muted,fontSize=11.sp,lineHeight=16.sp) }
        }
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth().padding(vertical=8.dp).height(120.dp)) {
                Canvas(Modifier.matchParentSize()) {
                    for(i in 0..2) {
                        val y=i*size.height/2
                        drawLine(brand.line,Offset(0f,y),Offset(size.width,y),1.dp.toPx())
                    }
                }
                content()
            }
            Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween) {
                val fmt=DateTimeFormatter.ofPattern(if(data.weekly)"dd.MM." else "MMM yy",Locale.GERMAN)
                val n=data.buckets.size
                listOf(0,n/2,n-1).distinct().forEach { i ->
                    Text(data.buckets[i].start.format(fmt),color=brand.muted,fontSize=11.sp)
                }
            }
        }
    }
}

@Composable internal fun VolumeBars(data:StatsResult,selected:Int?,choose:(Int?)->Unit) {
    val brand=LocalBrand.current
    val max=data.buckets.maxOf { it.seconds }
    if(max<=0) return
    val unit=if(max>=3600) 3600 else 60
    val top=ceil(max.toDouble()/unit).toInt().coerceAtLeast(1)
    val suffix=if(unit==60)" min" else " h"
    ChartFrame(data,listOf("$top$suffix",decimalStat(top/2.0),"0")) {
        Row(Modifier.matchParentSize()) {
            data.buckets.forEachIndexed { index,b ->
                val active=selected==index
                Canvas(Modifier.weight(1f).fillMaxHeight()
                    .semantics { contentDescription=b.rangeLabel()+" · "+b.timeLabel(); this.selected=active }
                    .clickable { choose(if(active)null else index) }) {
                    if(active) drawRect(brand.tint(brand.accent))
                    val width=min(size.width*.72f,38.dp.toPx())
                    var y=size.height
                    b.times.toSortedMap().forEach { (name,time) ->
                        val h=size.height*time/unit/top
                        y-=h
                        drawRect(brand.sport(name),Offset((size.width-width)/2,y),Size(width,h),
                            alpha=if(selected==null || active)1f else .55f)
                    }
                }
            }
        }
    }
}

@Composable internal fun Trend(data:StatsResult,series:List<Pair<Color,List<Double?>>>,
    fixedScale:Boolean=false,pace:Boolean=false,format:(Double)->String=::decimalStat) {
    val values=series.flatMap { it.second }.filterNotNull()
    if(values.isEmpty()) { Note("Noch keine Messwerte.");return }
    val low=if(fixedScale)0.0 else max(0.0,floor(values.min())-1)
    val high=if(fixedScale)10.0 else ceil(values.max())+1
    val ticks=listOf(high,(high+low)/2,low)
    val surface=LocalBrand.current.surface
    ChartFrame(data,(if(pace)ticks.reversed() else ticks).map(format)) {
        Canvas(Modifier.matchParentSize().semantics {
            contentDescription=series.joinToString(". ") { (_,points) ->
                points.mapIndexedNotNull { i,v -> v?.let { data.buckets[i].rangeLabel()+" "+format(it) } }.joinToString()
            }
        }) {
            series.forEach { (color,points) ->
                var previous:Offset?=null
                points.forEachIndexed { i,value ->
                    if(value==null) previous=null else {
                        val fraction=((value-low)/(high-low)).toFloat()
                        val point=Offset((i+.5f)*size.width/points.size,size.height*if(pace)fraction else 1-fraction)
                        previous?.let { drawLine(color,it,point,2.5.dp.toPx()) }
                        drawCircle(surface,4.5.dp.toPx(),point)
                        drawCircle(color,3.2.dp.toPx(),point)
                        previous=point
                    }
                }
            }
        }
    }
}
