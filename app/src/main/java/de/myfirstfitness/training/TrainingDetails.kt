package de.myfirstfitness.training

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Locale
import kotlin.math.*

@Composable internal fun rememberDetails(s:JSONObject,app:TrainingApp):List<DetailPart> {
    val result by produceState(emptyList<DetailPart>(),s) {
        if(s.optBoolean("manual") || s.spans().isEmpty()) return@produceState
        val id=s.str("id")
        value=withContext(Dispatchers.Default) {
            s.detailParts(app.journal.route(id),app.journal.pulses(id))
        }
    }
    return result
}

@Composable internal fun DetailSummary(s:JSONObject,part:DetailPart,window:ReadingWindow?,multi:Boolean) {
    val sport=part.span.sport
    val meters=if(multi) part.span.meters else s.optDouble("meters",0.0)
    val seconds=if(multi) part.duration else s.optDouble("elapsed",0.0)
    val running=sport=="Laufen"
    Surface(shape=CardShape) {
        Column {
            if(multi) Text(sport,Modifier.padding(12.dp),color=LocalBrand.current.sport(sport),fontWeight=FontWeight.Bold)
            RouteMap(part,window)
            Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                @Composable fun field(label:String,value:String) {
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(label,fontSize=12.sp,color=LocalBrand.current.muted)
                        Text(value,fontWeight=FontWeight.Bold,fontSize=18.sp)
                    }
                }
                if(meters>0) field("Strecke · km","%.2f".format(Locale.GERMAN,meters/1000))
                field("Dauer",clock(seconds.toLong()))
                if(meters>0 && seconds>0) field(if(running)"Ø Pace · min/km" else "Ø km/h",
                    tempoText(if(running) seconds*1000/meters else meters*3.6/seconds,running))
            }
        }
    }
}

@Composable internal fun AnalysisPanel(part:DetailPart,index:Int,select:(Int)->Unit) {
    val rows=part.windows
    val row=rows.getOrNull(index) ?: return
    val brand=LocalBrand.current
    val running=part.span.sport=="Laufen"
    val inset=39.dp
    Block {
        Head("Trainingsverlauf")
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={select(index-1)},enabled=index>0) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft,"Vorheriger Messabschnitt") }
            Text(clock(row.start.toLong())+" – "+clock((row.start+row.duration).roundToLong()),fontWeight=FontWeight.Bold)
            IconButton(onClick={select(index+1)},enabled=index<rows.lastIndex) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,"Nächster Messabschnitt") }
        }
        val scrub=Modifier.pointerInput(part) {
            fun pick(x:Float) {
                val t=(x-inset.toPx())/(size.width-inset.toPx())*part.duration
                select(rows.indices.minBy { abs(rows[it].middle-t) })
            }
            awaitEachGesture {
                val down=awaitFirstDown()
                pick(down.position.x)
                horizontalDrag(down.id) { change -> pick(change.position.x);change.consume() }
            }
        }
        Column(scrub) {
            val heart=LocalHeart.current
            Curve(part,index,"Puls",heart.unit,brand.error,{it.bpm?.let(heart::value)})
            Curve(part,index,if(running)"Pace" else "Geschwindigkeit",if(running)"min/km" else "km/h",brand.swim,
                {it.tempo},pace=running,decimal=!running)
            Curve(part,index,"Höhenprofil","m",brand.accent,{it.height},grade=row.grade)
            if(running) {
                Curve(part,index,"Schrittfrequenz","Schritte/min",brand.sport("Laufen"),{it.cadence})
                Curve(part,index,"Schrittlänge","cm",brand.warning,{it.stepLength})
            }
            val color=brand.sport(part.span.sport)
            val phase=part.phases.indexOfFirst { row.middle>=it.start && row.middle<it.end }
            Column(Modifier.fillMaxWidth().padding(start=inset)) {
                if(part.phases.size>1) Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                    part.phases.forEachIndexed { i,p ->
                        val w=size.width/part.duration
                        val gap=min(2.dp.toPx().toDouble(),(p.end-p.start)*w*.15)
                        val h=if(i==phase) 7.dp.toPx() else 4.dp.toPx()
                        drawRoundRect(when {i==phase->color;i<phase->color.copy(alpha=.48f);else->brand.line},
                            Offset((p.start*w+gap).toFloat(),(size.height-h)/2),Size(((p.end-p.start)*w-2*gap).toFloat(),h),CornerRadius(h/2))
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    for(i in 0..4) Text(clock((part.duration*i/4).roundToLong()),fontSize=11.sp,color=brand.muted)
                }
            }
            part.phases.getOrNull(phase)?.let { p ->
                Text(p.name+" · "+clock(p.end-p.start),color=color,fontWeight=FontWeight.Bold)
                Note("Abschnitt "+(phase+1)+" von "+part.phases.size)
            }
        }
        if(part.report.has("ascentM")) Note("↗ "+part.report.optDouble("ascentM").roundToInt()+" m Aufstieg   ↘ "+
            part.report.optDouble("descentM").roundToInt()+" m Abstieg"+when(part.report.str("heightSource")) {
                "barometer" -> " · Barometer"
                "gps" -> " · GPS"
                "mixed" -> " · GPS + Barometer"
                else -> ""
            })
    }
    val splits=part.report.items("splits")
    if(splits.isNotEmpty()) Block {
        Head("Kilometerzeiten")
        @Composable fun split(a:String,b:String,c:String) {
            Row(Modifier.fillMaxWidth()) {
                Text(a,Modifier.weight(1f));Text(b,Modifier.weight(1f));Text(c)
            }
        }
        split("Strecke","Zeit","Ø Puls")
        splits.forEachIndexed { i,r ->
            HorizontalDivider(color=brand.line)
            val m=r.optDouble("meters").roundToInt()
            split(if(m==1000)"km "+(i+1) else "$m m",clock(r.optDouble("seconds").roundToLong()),
                if(r.has("avgBpm")) LocalHeart.current.label(r.optInt("avgBpm")) else "–")
        }
    }
}

@Composable private fun Curve(part:DetailPart,index:Int,label:String,unit:String,color:Color,
    read:(ReadingWindow)->Double?,pace:Boolean=false,decimal:Boolean=false,grade:Double?=null) {
    val rows=part.windows
    val values=remember(part,label,LocalHeart.current) { rows.map(read) }
    val limits=remember(values) {
        val known=values.filterNotNull()
        if(known.isEmpty()) null else {
            val lo=floor(known.min()).toInt()-1
            val hi=ceil(known.max()).toInt()+1
            if(pace) max(0,lo) to hi else hi to lo
        }
    } ?: return
    val brand=LocalBrand.current
    fun format(v:Double?)=when {
        v==null -> "–"
        pace || decimal -> tempoText(v,pace)
        else -> v.roundToInt().toString()
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),fontWeight=FontWeight.Medium)
        Text((grade?.let { "%+.1f %% · ".format(Locale.GERMAN,it) } ?: "")+format(values[index])+" "+unit,
            fontWeight=FontWeight.Bold,color=color)
    }
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp).height(62.dp)) {
        Column(Modifier.width(39.dp).fillMaxHeight(),verticalArrangement=Arrangement.SpaceBetween) {
            for(v in listOf(limits.first,limits.second)) Text(format(v.toDouble()),fontSize=11.sp,color=brand.muted)
        }
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            fun x(t:Double)=(size.width*t/part.duration).toFloat()
            fun y(v:Double)=size.height*(.06+.88*(v-limits.first)/(limits.second-limits.first)).toFloat()
            for(i in 0..2) drawLine(brand.line,Offset(0f,size.height*i/2),Offset(size.width,size.height*i/2))
            fun vertical(at:Float,c:Color)=drawLine(c,Offset(at,0f),Offset(at,size.height),1.dp.toPx())
            part.phases.drop(1).forEach { vertical(x(it.start.toDouble()),brand.line) }
            values.forEachIndexed { i,v ->
                if(v==null) return@forEachIndexed
                val point=Offset(x(rows[i].middle),y(v))
                val prev=values.getOrNull(i-1)
                if(prev!=null && rows[i].start<=rows[i-1].start+rows[i-1].duration) {
                    val a=Offset(x(rows[i-1].middle),y(prev))
                    drawLine(color.copy(alpha=.13f),Offset((a.x+point.x)/2,(a.y+point.y)/2),
                        Offset((a.x+point.x)/2,size.height),point.x-a.x)
                    drawLine(color,a,point,2.dp.toPx(),StrokeCap.Round)
                } else drawCircle(color,1.8.dp.toPx(),point)
            }
            val at=x(rows[index].middle)
            vertical(at,brand.muted)
            values[index]?.let {
                drawCircle(brand.surface,6.dp.toPx(),Offset(at,y(it)))
                drawCircle(color,4.dp.toPx(),Offset(at,y(it)))
            }
        }
    }
}
