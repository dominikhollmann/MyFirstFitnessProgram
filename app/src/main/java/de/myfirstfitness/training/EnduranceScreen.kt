package de.myfirstfitness.training

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import org.json.JSONObject

@Composable internal fun WorkoutScreen(s:JSONObject,db:Data,modifier:Modifier) {
    val context=LocalContext.current
    val prefs=remember { context.getSharedPreferences("endurance",Context.MODE_PRIVATE) }
    var awake by remember { mutableStateOf(prefs.getBoolean("keepScreenOn",false)) }
    val view=LocalView.current
    DisposableEffect(view,awake) {
        val previous=view.keepScreenOn
        val changed=awake && !previous
        if(changed) view.keepScreenOn=true
        onDispose { if(changed) view.keepScreenOn=false }
    }
    val strength=s.strengthStep()
    val m=if(strength==null) EnduranceMetrics(s,LocalHeart.current) else null
    val steps=s.steps()
    val index=s.optInt("index")
    val paused=s.optBoolean("paused")
    val rest=strength?.isRest()==true
    val reps=strength?.has("reps")==true
    val sport=m?.sport ?: "Krafttraining"
    val color=LocalBrand.current.sport(sport)
    val accent=if(rest) LocalBrand.current.accent else color
    val title=m?.title ?: if(rest) "Satzpause" else strength!!.str("name")
    val round=remember(s.str("id")) { s.roundLabels() }.getOrNull(index)
    val section=m?.section ?: "Abschnitt ${index+1} von ${steps.size}"
    var swap by remember(index) { mutableStateOf(false) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var menu by remember(index) { mutableStateOf(false) }
    var stop by remember { mutableStateOf(false) }
    fun cmd(action:String) { menu=false; TrainingService.send(context,action) }
    BoxWithConstraints(modifier) {
        val wide=maxWidth>maxHeight && maxWidth>=560.dp
        val compact=maxHeight<680.dp
        Column(Modifier.fillMaxSize().padding(horizontal=if(maxWidth<360.dp) 14.dp else 22.dp)
            .padding(vertical=if(compact) 5.dp else 12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(LocalBrand.current.tint(accent),CircleShape),Alignment.Center) {
                    Icon(when {
                        rest -> setRestIcon
                        strength!=null -> Icons.Rounded.FitnessCenter
                        sport=="Laufen" -> Icons.AutoMirrored.Rounded.DirectionsRun
                        else -> Icons.AutoMirrored.Rounded.DirectionsBike
                    },sport,Modifier.size(26.dp),tint=accent)
                }
                Column(Modifier.padding(start=12.dp).weight(1f)) {
                    Text(title,style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
                    val progress=when {
                        round==null -> section
                        paused -> round
                        else -> "$round · Abschnitt ${index+1}/${steps.size}"
                    }
                    Text((if(paused) "Pausiert · " else "")+progress,style=MaterialTheme.typography.bodyMedium,
                        color=if(paused) LocalBrand.current.warning else LocalBrand.current.muted,maxLines=2)
                }
                if(!locked) Box {
                    IconButton(onClick={menu=true}) { Icon(Icons.Rounded.MoreVert,"Trainingsmenü") }
                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                        m?.step?.let { GuideLink(it) }
                        s.optJSONObject("source")?.let { GuideLink(it) }
                        if(m?.step!=null) DropdownMenuItem(text={Text(if(m.step.has("manual")) "Abschnitt bestätigen" else "Nächster Abschnitt")},
                            leadingIcon={Icon(Icons.Rounded.SkipNext,null)},onClick={cmd("next")})
                        if(strength!=null && !rest && db.library().any { it.kind()==strength.kind() && it.str("name")!=title })
                            DropdownMenuItem(text={Text("Übung austauschen")},onClick={menu=false;swap=true})
                        if(index>0) DropdownMenuItem(text={Text("Vorheriger Abschnitt")},
                            leadingIcon={Icon(Icons.Rounded.SkipPrevious,null)},onClick={cmd("previous")})
                        DropdownMenuItem(text={Text("Display sperren")},leadingIcon={Icon(Icons.Rounded.Lock,null)},
                            onClick={menu=false;locked=true})
                        DropdownMenuItem(text={Text("Display anlassen")},trailingIcon={Switch(awake,null)},
                            onClick={awake=!awake;prefs.edit { putBoolean("keepScreenOn",awake) }})
                    }
                }
            }
            if(steps.isNotEmpty()) SegmentTrack(index,steps.size,color)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val height=maxHeight
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min=height),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceEvenly) {
                    if(m==null) {
                        StrengthPanel(s,strength!!,locked,(height-205.dp).coerceIn(165.dp,305.dp))
                    } else {
                        if(wide) Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end=12.dp)) { IntensityPanel(m,70) }
                            Column(Modifier.weight(1f)) { RemainingPanel(m,166.dp) }
                        } else {
                            IntensityPanel(m,if(compact) 76 else 104)
                            val space=if(compact) 265.dp else 320.dp
                            RemainingPanel(m,(height-space-if(m.status.isEmpty()) 0.dp else 22.dp).coerceIn(156.dp,304.dp))
                        }
                        Totals(m,wide)
                        if(m.status.isNotEmpty()) Text(m.status,color=LocalBrand.current.warning,
                            style=MaterialTheme.typography.bodyMedium,textAlign=TextAlign.Center)
                        if(m.next!=null) Row(Modifier.fillMaxWidth().padding(vertical=5.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                            Icon(Icons.Rounded.KeyboardDoubleArrowRight,null,tint=color)
                            Note("Danach")
                            Text(m.next,style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            val buttons=Modifier.fillMaxWidth().height(if(compact) 58.dp else 74.dp)
            if(strength!=null && !locked) {
                val label=if(reps) "Satz bestätigen" else if(rest) "Satzpause überspringen" else "Übung abschließen"
                val palette=LocalBrand.current
                Button(onClick={TrainingService.send(context,"confirmStep",s.stepToken())},
                    modifier=Modifier.fillMaxWidth().height(if(compact) 52.dp else 64.dp),shape=ControlShape,
                    border=if(reps) null else BorderStroke(1.dp,palette.accent.copy(alpha=.55f)),
                    colors=ButtonDefaults.buttonColors(if(reps) palette.accent else MaterialTheme.colorScheme.surface,
                        if(reps) palette.onAccent else palette.accent)) {
                    Icon(if(reps) Icons.Rounded.Check else Icons.Rounded.SkipNext,null)
                    Spacer(Modifier.width(6.dp))
                    Fitted(label,19)
                }
                Spacer(Modifier.height(10.dp))
            }
            if(locked) {
                Row(buttons.background(MaterialTheme.colorScheme.surface,ControlShape)
                    .combinedClickable(role=Role.Button,onClick={},onLongClickLabel="Entsperren",onLongClick={locked=false}),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                    Icon(Icons.Rounded.Lock,null)
                    Spacer(Modifier.width(8.dp))
                    Text("Zum Entsperren gedrückt halten",style=MaterialTheme.typography.labelLarge)
                }
            } else Row(buttons,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                LiveButton(if(paused) "Fortsetzen" else "Pause",if(paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    Modifier.weight(1.35f),if(reps) MaterialTheme.colorScheme.surface else LocalBrand.current.accent,
                    if(reps) LocalBrand.current.text else LocalBrand.current.onAccent) {
                    cmd(if(paused) "resume" else "pause")
                }
                LiveButton("Stopp",Icons.Rounded.Stop,Modifier.weight(1f),
                    LocalBrand.current.tint(LocalBrand.current.error),LocalBrand.current.error) { stop=true }
            }
        }
    }
    if(swap && strength!=null) AlertDialog(onDismissRequest={swap=false},title={Text("Übung austauschen")},
        text={Column(Modifier.verticalScroll(rememberScrollState())) {
            db.library().filter { it.kind()==strength.kind() && it.str("name")!=title }
                .sortedByDescending { it.str("name") in strength.words("alternatives") }.forEach { e ->
                    TextButton(onClick={TrainingService.send(context,"swap",e.toString(),s.stepToken());swap=false}) { Text(e.str("name")) }
                }
        }},confirmButton={TextButton(onClick={swap=false}) { Text("Abbrechen") }})
    if(stop) FinishTraining(s) { stop=false }
}

@Composable private fun LiveButton(label:String,icon:ImageVector,modifier:Modifier,bg:Color,fg:Color,click:()->Unit) {
    Button(onClick=click,modifier=modifier.fillMaxHeight(),shape=RoundedCornerShape(16.dp),
        colors=ButtonDefaults.buttonColors(containerColor=bg,contentColor=fg),contentPadding=PaddingValues(horizontal=6.dp)) {
        Icon(icon,null,Modifier.size(26.dp))
        Spacer(Modifier.width(5.dp))
        Fitted(label,20)
    }
}

@Composable private fun DividerLine() = HorizontalDivider(color=LocalBrand.current.line)

@Composable internal fun Fitted(value:String,max:Int,modifier:Modifier=Modifier) {
    Text(value,modifier,maxLines=1,fontWeight=FontWeight.Bold,
        style=MaterialTheme.typography.titleLarge.copy(lineHeight=androidx.compose.ui.unit.TextUnit.Unspecified),
        autoSize=TextAutoSize.StepBased(minFontSize=12.sp,maxFontSize=max.sp,stepSize=1.sp))
}

@Composable private fun SegmentTrack(index:Int,count:Int,color:Color) {
    val line=LocalBrand.current.line
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val groups=count.coerceAtMost(24)
        val current=index*groups/count
        val space=size.width/groups
        val gap=minOf(5.dp.toPx(),space/4)
        repeat(groups) { i ->
            drawRoundRect(when { i<current -> color.copy(alpha=.55f); i==current -> color; else -> line },
                Offset(i*space,center.y-2.5.dp.toPx()),
                Size(space-gap,5.dp.toPx()),CornerRadius(3.dp.toPx()))
        }
    }
}

@Composable private fun Reading(item:Readout,icon:ImageVector,max:Int,tint:Color=LocalBrand.current.muted) {
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,Modifier.size(19.dp),tint=tint)
        Text(item.title,color=LocalBrand.current.muted,style=MaterialTheme.typography.labelLarge)
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
        Fitted(item.value,max,Modifier.weight(1f,fill=false))
        if(item.unit.isNotEmpty()) Text(item.unit,Modifier.padding(start=8.dp,top=(max/3).dp),
            color=LocalBrand.current.muted,fontWeight=FontWeight.SemiBold,fontSize=20.sp)
    }
}

@Composable private fun IntensityPanel(m:EnduranceMetrics,max:Int) {
    val band=m.target
    val color=if(band!=null && band.direction!=0) LocalBrand.current.warning else LocalBrand.current.accent
    Column(Modifier.fillMaxWidth().alpha(if(m.paused) .6f else 1f),horizontalAlignment=Alignment.CenterHorizontally) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
            Fitted(m.primary.value,max,Modifier.weight(1f,fill=false))
            Column(Modifier.padding(start=10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    if(m.pulseFirst) ZoneHeart(m.bpm ?: 0) else Icon(Icons.Rounded.Speed,null,Modifier.size(18.dp),tint=color)
                    Text(if(m.primary.title=="Geschwindigkeit") " Tempo" else " "+m.primary.title,color=color,fontWeight=FontWeight.Bold)
                }
                Text(m.primary.unit,color=LocalBrand.current.muted,fontSize=20.sp)
            }
        }
        if(band!=null) {
            ZoneBar(band)
            val bounds=band.text.substringBefore(" ").split("–").let { if(m.primary.title=="Pace") it.reversed() else it }
            Row(Modifier.fillMaxWidth().padding(horizontal=7.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(bounds.first(),Modifier.weight(.27f),textAlign=TextAlign.End,color=LocalBrand.current.muted)
                Box(Modifier.weight(.46f),contentAlignment=Alignment.Center) {
                    if(band.direction!=0) Text(if(band.direction<0) "↑ Schneller" else "↓ Langsamer",
                        fontWeight=FontWeight.Bold,color=color,maxLines=1,autoSize=TextAutoSize.StepBased(10.sp,17.sp))
                }
                Text(bounds.last(),Modifier.weight(.27f),color=LocalBrand.current.muted)
            }
        } else if(m.effort!=null) Text("Ziel · "+m.effort,color=color,style=MaterialTheme.typography.titleMedium)
    }
}

@Composable private fun ZoneBar(band:TargetBar) {
    val palette=LocalBrand.current
    Canvas(Modifier.fillMaxWidth().padding(horizontal=7.dp).height(30.dp)) {
        val h=9.dp.toPx()
        val gap=2.dp.toPx()
        val r=CornerRadius(3.dp.toPx())
        fun bar(left:Float,right:Float,color:Color) {
            drawRoundRect(color,Offset(left*size.width+gap,center.y-h/2),
                Size(size.width*(right-left)-2*gap,h),r)
        }
        bar(0f,.27f,if(band.direction<0) palette.warning else palette.line)
        bar(.27f,.73f,palette.accent)
        bar(.73f,1f,if(band.direction>0) palette.warning else palette.line)
        band.position?.let {
            val x=size.width*it
            for(outline in listOf(true,false)) {
                val half=(if(outline) 5.5.dp else 3.5.dp).toPx()
                val height=(if(outline) 31.dp else 27.dp).toPx()
                drawRoundRect(if(outline) palette.background else palette.text,
                    Offset(x-half,center.y-height/2),
                    Size(half*2,height),CornerRadius(half))
            }
        }
    }
}

@Composable private fun RemainingPanel(m:EnduranceMetrics,size:androidx.compose.ui.unit.Dp) {
    val step=m.step
    if(step!=null && (step.has("seconds") || step.has("meters"))) {
        val time=step.has("seconds")
        Countdown(m.remaining,m.fraction,if(time) elapsedLabel(step.getLong("seconds")) else distanceLabel(step.getLong("meters")),
            LocalBrand.current.sport(m.sport),size,if(time) Icons.Rounded.Timer else Icons.Rounded.Route)
        return
    }
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        Reading(m.remaining,if(m.step?.has("meters")==true) Icons.Rounded.Route else Icons.Rounded.Timer,76)
    }
}

@Composable private fun Totals(m:EnduranceMetrics,wide:Boolean) {
    DividerLine()
    Row(Modifier.fillMaxWidth().padding(vertical=if(wide) 3.dp else 10.dp),verticalAlignment=Alignment.CenterVertically) {
        @Composable fun Cell(label:String,value:String) {
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    if(label.startsWith("Puls")) ZoneHeart(m.bpm ?: 0)
                    Text(label,maxLines=1,color=LocalBrand.current.muted,autoSize=TextAutoSize.StepBased(10.sp,15.sp))
                }
                Fitted(value,27)
            }
        }
        val other=if(m.other.title=="Geschwindigkeit") "Tempo" else m.other.title
        Cell("$other · ${m.other.unit}",m.other.value)
        VerticalDivider(Modifier.height(42.dp),color=LocalBrand.current.line)
        Cell("Gesamt · km",m.distance)
        if(m.step!=null) {
            VerticalDivider(Modifier.height(42.dp),color=LocalBrand.current.line)
            Cell("Gesamtzeit",m.elapsed)
        }
    }
    DividerLine()
}
