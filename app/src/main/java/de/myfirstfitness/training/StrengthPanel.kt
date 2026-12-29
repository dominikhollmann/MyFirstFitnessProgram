package de.myfirstfitness.training

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import kotlin.math.*

internal val setRestIcon:ImageVector get()=Icons.Rounded.Air

@Composable internal fun Countdown(reading:Readout,fraction:Float,total:String,color:Color,diameter:Dp,icon:ImageVector) {
    val palette=LocalBrand.current
    Box(Modifier.size(diameter).aspectRatio(1f).semantics(mergeDescendants=true) {},contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width=size.minDimension*.04f
            val radius=(size.minDimension-width)/2
            val ring=Stroke(width,cap=StrokeCap.Round)
            drawCircle(palette.line,radius,style=ring)
            fun point(turn:Float,r:Float):Offset {
                val angle=turn*2*PI
                return center+Offset(sin(angle).toFloat()*r,-cos(angle).toFloat()*r)
            }
            repeat(60) { tick ->
                val major=tick%5==0
                drawLine(palette.muted.copy(alpha=if(major) .65f else .3f),
                    point(tick/60f,radius-width*1.35f),point(tick/60f,radius-width*if(major) 2f else 1.6f),1.3.dp.toPx())
            }
            if(fraction>0f) {
                val inset=Offset(width/2,width/2)
                drawArc(color,-90f,360f*fraction,false,inset,androidx.compose.ui.geometry.Size(radius*2,radius*2),style=ring)
                val end=point(fraction,radius)
                drawCircle(palette.background,width*.85f,end)
                drawCircle(color,width*.6f,end)
            }
        }
        Column(Modifier.fillMaxWidth(.72f),horizontalAlignment=Alignment.CenterHorizontally) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Icon(icon,null,Modifier.size(18.dp),tint=color)
                Text(" "+reading.title,fontWeight=FontWeight.Bold,color=color,style=MaterialTheme.typography.labelLarge)
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Fitted(reading.value,82,Modifier.weight(1f,fill=false))
                if(reading.unit.isNotEmpty()) Fitted(" "+reading.unit,28)
            }
            Fitted("von "+total,16)
        }
    }
}

@Composable private fun Counter(count:Int,locked:Boolean,change:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
        @Composable fun Adjust(delta:Int) {
            OutlinedIconButton(onClick={change(delta)},enabled=!locked && (delta>0 || count>0),
                modifier=Modifier.size(62.dp),shape=ControlShape,border=BorderStroke(1.dp,LocalBrand.current.line),
                colors=IconButtonDefaults.outlinedIconButtonColors(containerColor=MaterialTheme.colorScheme.surface)) {
                if(delta>0) Icon(Icons.Rounded.Add,"Eine mehr",Modifier.size(32.dp))
                else Icon(Icons.Rounded.Remove,"Eine weniger",Modifier.size(32.dp))
            }
        }
        Adjust(-1)
        Box(Modifier.weight(1f).padding(horizontal=6.dp),contentAlignment=Alignment.Center) {
            Fitted(count.toString(),120)
        }
        Adjust(1)
    }
}

private fun JSONObject.hasGuide()=has("link") || str("description").isNotBlank() || standardGuide(str("name")).isNotBlank() || words("tips").isNotEmpty()

@Composable internal fun StrengthPanel(s:JSONObject,x:JSONObject,locked:Boolean,size:Dp) {
    val palette=LocalBrand.current
    val context=LocalContext.current
    val color=palette.sport("Krafttraining")
    val rest=x.isRest()
    val steps=s.steps()
    val index=s.optInt("index")
    val last=steps.getOrNull(index-1)?.takeIf { it.has("actualReps") }
    val next=steps.getOrNull(index+1)
    var program by rememberSaveable(s.str("id")) { mutableStateOf(false) }
    var guide by remember(index) { mutableStateOf<JSONObject?>(null) }
    var correcting by remember(index) { mutableStateOf(false) }
    if(x.has("reps")) {
        Column(Modifier.heightIn(min=size),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Rounded.Repeat,null,tint=color)
                Text(" Wiederholungen",color=color,style=MaterialTheme.typography.titleMedium)
            }
            Counter(x.setCount(),locked) {
                TrainingService.send(context,if(it>0) "more" else "less",s.stepToken())
            }
            Note("Vorgabe · "+x.str("reps"))
        }
    } else {
        val total=x.getLong("seconds")
        val left=(total-s.phaseTime()).coerceIn(0L,total)
        Countdown(Readout(if(rest) "Erholen" else "Halten",elapsedLabel(left)),left.toFloat()/total,
            if(total<60) "$total Sekunden" else duration(total),if(rest) palette.accent else color,size,
            if(rest) setRestIcon else Icons.Rounded.Timer)
    }
    if(rest && last!=null) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Note("Zuletzt  ")
            Fitted(last.str("name")+" · "+last.str("actualReps")+"×",16,Modifier.weight(1f,fill=false))
            TextButton(onClick={correcting=true},enabled=!locked) {
                Icon(Icons.Rounded.Edit,null,Modifier.size(16.dp))
                Text(" Ändern")
            }
        }
        if(correcting) AlertDialog(onDismissRequest={correcting=false},title={Text(last.str("name"))},
            text={Counter(last.optInt("actualReps"),locked) { TrainingService.send(context,"adjust",it.toString(),s.stepToken()) }},
            confirmButton={TextButton(onClick={correcting=false}) { Text("Fertig") }})
    } else if(!rest && x.hasGuide()) {
        val hint=(listOf(x.str("cue"))+x.words("tips")+x.str("description").ifBlank { standardGuide(x.str("name")) }.split(". "))
            .firstOrNull { it.isNotBlank() && it.length<=36 } ?: "Anleitung anzeigen"
        TextButton(onClick={guide=x},enabled=!locked) {
            Icon(Icons.Rounded.Info,null,Modifier.size(18.dp),tint=palette.muted)
            Text("  "+hint,color=palette.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
    Column {
        HorizontalDivider(color=palette.line)
        Row(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.SpaceEvenly) {
            Icon(Icons.Rounded.Favorite,null,Modifier.size(19.dp),tint=palette.error)
            Fitted(s.str("pulseBpm").ifBlank { "–" },19)
            Note("bpm")
            VerticalDivider(Modifier.height(20.dp),color=palette.line)
            Icon(Icons.Rounded.Timer,null,Modifier.size(19.dp),tint=palette.muted)
            Note("Gesamt")
            Fitted(elapsedLabel(s.optLong("elapsed")),19)
        }
        HorizontalDivider(color=palette.line)
    }
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min=48.dp).clickable(enabled=!locked,role=Role.Button,
            onClickLabel="Gesamtes Programm anzeigen") { program=true },verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.KeyboardArrowUp,"Programm aufklappen",tint=color)
            Column(Modifier.weight(1f).padding(start=10.dp)) {
                Note(if(next==null) "Letzter Abschnitt" else "Danach")
                Fitted(next?.programLabel() ?: "Gesamtes Programm",20)
            }
        }
        if(next!=null && next.hasGuide()) IconButton(onClick={guide=next},enabled=!locked) {
            Icon(Icons.Rounded.Info,"Anleitung nächste Übung",tint=palette.muted)
        }
    }
    if(program && !locked) StrengthProgram(s,steps,index) { program=false }
    guide?.let { exercise ->
        ExerciseDetails(exercise) { guide=null }
    }
}

@Composable private fun ExerciseDetails(exercise:JSONObject,close:()->Unit) {
    AlertDialog(onDismissRequest=close,title={Text(exercise.str("name"))},
        text={Column(Modifier.verticalScroll(rememberScrollState())) { Guide(exercise) }},
        confirmButton={TextButton(onClick=close) { Text("Schließen") }})
}

internal fun JSONObject.programLabel():String {
    val label=if(isRest()) "Satzpause" else str("name")
    val goal=when {
        has("seconds") -> duration(getLong("seconds"))
        has("reps") -> optInt("actualReps",getInt("reps")).toString()+" Wdh."
        has("meters") -> stepLabel(this)
        else -> return label
    }
    return "$label · $goal"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun StrengthProgram(s:JSONObject,steps:List<JSONObject>,index:Int,close:()->Unit) {
    val palette=LocalBrand.current
    val rounds=remember(s.str("id")) { s.roundLabels() }
    val swim=s.optJSONObject("source")?.items("swimBlock").orEmpty()
    val state=rememberLazyListState((swim.size+index-1).coerceAtLeast(0))
    var guide by remember { mutableStateOf<JSONObject?>(null) }
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=palette.background) {
        Row(Modifier.fillMaxWidth().clickable(onClick=close).padding(horizontal=12.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.KeyboardArrowDown,"Programm schließen",Modifier.size(48.dp).padding(10.dp))
            Text("Trainingsprogramm",style=MaterialTheme.typography.titleLarge)
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=520.dp).padding(horizontal=12.dp),state=state) {
            items(swim.size+steps.size) { position ->
                val i=position-swim.size
                val step=if(i<0) swim[position] else steps[i]
                val active=i==index
                val color=palette.sport(step.str("sport").ifBlank { "Krafttraining" })
                Row(Modifier.fillMaxWidth().background(if(active) palette.tint(color) else Color.Transparent,ControlShape)
                    .heightIn(min=56.dp).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.width(44.dp),contentAlignment=Alignment.Center) {
                        if(active) Icon(Icons.Rounded.PlayArrow,null,tint=color)
                        else if(i<0) Icon(Icons.Rounded.Pool,"Schwimmen",tint=color)
                        else Text((i+1).toString(),color=palette.muted)
                    }
                    Column(Modifier.weight(1f)) {
                        val detail=listOfNotNull(if(active) "Jetzt" else null,rounds.getOrNull(i),
                            step.intensityLabel().takeIf { it.isNotBlank() }).joinToString(" · ")
                        if(detail.isNotEmpty()) Note(detail)
                        Text(step.programLabel(),fontWeight=if(active) FontWeight.Bold else FontWeight.Normal)
                    }
                    if(step.hasGuide()) IconButton(onClick={guide=step}) {
                        Icon(Icons.Rounded.Info,"Anleitung für "+step.str("name"),tint=palette.muted)
                    }
                }
            }
        }
        guide?.let { ExerciseDetails(it) { guide=null } }
    }
}
