package de.myfirstfitness.training

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable internal fun RouteMap(part:DetailPart,window:ReadingWindow?) {
    if(part.route.isEmpty()) return
    val context=LocalContext.current
    val tiles=remember { context.mapKey().takeIf { it.isNotBlank() }?.let(::OutdoorTiles) }
    var large by remember { mutableStateOf(false) }
    MapPanel(part,window,tiles,false) {large=true}
    if(large) Dialog(onDismissRequest={large=false},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) { MapPanel(part,window,tiles,true) {large=false} }
    }
}

@Composable private fun MapPanel(part:DetailPart,window:ReadingWindow?,tiles:OutdoorTiles?,large:Boolean,toggle:()->Unit) {
    val brand=LocalBrand.current
    val route=part.route
    val color=brand.sport(part.span.sport)
    val bounds=remember(part) {
        val points=route.flatMap { listOf(it.a,it.b) }
        val left=points.minOf { it.x }
        val top=points.minOf { it.y }
        val right=points.maxOf { it.x }
        val bottom=points.maxOf { it.y }
        listOf(World((right+left)/2,(bottom+top)/2),World(right-left,bottom-top))
    }
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth().then(if(large)Modifier.weight(1f) else Modifier.height(205.dp))
            .clipToBounds().background(brand.background)) {
            val width=constraints.maxWidth.toDouble()
            val height=constraints.maxHeight.toDouble()
            val tileSize=with(LocalDensity.current){256.dp.toPx().toDouble()}
            val fit=min(width/max(bounds[1].x,1e-10),height/max(bounds[1].y,1e-10))*.75
            var zoom by remember(part,width,height) { mutableDoubleStateOf(log2(fit/tileSize).coerceIn(1.0,18.0)) }
            var center by remember(part,width,height) { mutableStateOf(bounds[0]) }
            val scale=tileSize*2.0.pow(zoom)
            fun screen(p:World)=Offset(((p.x-center.x)*scale+width/2).toFloat(),((p.y-center.y)*scale+height/2).toFloat())
            val z=zoom.roundToInt()
            val count=1 shl z
            val startX=center.x-width/2/scale
            val startY=center.y-height/2/scale
            val size=scale/count
            if(tiles!=null) {
                val xs=floor(startX*count).toInt()..floor(startX*count+width/size).toInt()
                val ys=floor(startY*count).toInt()..floor(startY*count+height/size).toInt()
                for(x in xs) for(y in ys) {
                    if(x !in 0 until count || y !in 0 until count) continue
                    val tile=Tile(z,x,y,brand.dark)
                    key(tile) {
                        val image by produceState<ImageBitmap?>(null,tiles) {
                            delay(160)
                            value=try { tiles.load(tile)?.asImageBitmap() } catch (_:OutdoorTiles.KeyRejected) { null }
                        }
                        image?.let { bitmap ->
                            val left=((x-startX*count)*size).roundToInt()
                            val top=((y-startY*count)*size).roundToInt()
                            Canvas(Modifier.matchParentSize()) {
                                val side=ceil(size).toInt()+1
                                drawImage(bitmap,dstOffset=IntOffset(left,top),dstSize=IntSize(side,side))
                            }
                        }
                    }
                }
            }
            val routePath=remember(part,center,scale,width,height) {
                Path().apply {
                    var previous:RouteEdge?=null
                    for(edge in route) {
                        if(previous?.to!=edge.from || previous.b!=edge.a) screen(edge.a).let { moveTo(it.x,it.y) }
                        screen(edge.b).let { lineTo(it.x,it.y) }
                        previous=edge
                    }
                }
            }
            Canvas(Modifier.matchParentSize().then(if(!large)Modifier.clickable(onClickLabel="Karte vergrößern",onClick=toggle)
                else Modifier.pointerInput(part,width,height) {
                    detectTransformGestures { focus,pan,factor,_ ->
                        val before=tileSize*2.0.pow(zoom)
                        zoom=(zoom+log2(factor.toDouble())).coerceIn(1.0,18.0)
                        val after=tileSize*2.0.pow(zoom)
                        fun shift(px:Float,delta:Float)=(px-delta)/before-px/after
                        center=World((center.x+shift(focus.x-width.toFloat()/2,pan.x)).coerceIn(0.0,1.0),
                            (center.y+shift(focus.y-height.toFloat()/2,pan.y)).coerceIn(0.0,1.0))
                    }
                })) {
                fun line(c:Color,w:Float)=drawPath(routePath,c,style=androidx.compose.ui.graphics.drawscope.Stroke(
                    w.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
                line(brand.surface,6f)
                line(color,3.5f)
                fun marker(p:World,c:Color,r:Int) {
                    drawCircle(brand.surface,(r+2).dp.toPx(),screen(p))
                    drawCircle(c,r.dp.toPx(),screen(p))
                }
                marker(route.first().a,brand.success,5)
                marker(route.last().b,color,4)
                window?.let { part.location(it.middle) }?.let {
                    marker(it,brand.text,8)
                    drawCircle(brand.surface,3.dp.toPx(),screen(it))
                }
            }
            Surface(Modifier.align(Alignment.TopEnd).padding(6.dp),shape=ControlShape) {
                IconButton(onClick=toggle) {Icon(if(large)Icons.Rounded.Close else Icons.Rounded.Fullscreen,
                    if(large)"Schließen" else "Vollbild")}
            }
            window?.distance?.let {
                Surface(Modifier.align(Alignment.BottomStart).padding(6.dp),shape=ControlShape) {
                    Text("%.2f km".format(java.util.Locale.GERMAN,it/1000),Modifier.padding(6.dp),fontSize=12.sp)
                }
            }
        }
        if(tiles==null) Note("Strecke ohne Karte · Schlüssel unter Einstellungen → Karte")
        else Credits()
    }
}

@Composable private fun Credits() {
    val uri=LocalUriHandler.current
    Row(Modifier.fillMaxWidth().padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically) {
        Image(painterResource(R.drawable.maptiler),"MapTiler",Modifier.clickable {uri.openUri("https://www.maptiler.com/")}
            .background(Color(0xff27415b)).padding(3.dp))
        Column(Modifier.weight(1f),horizontalAlignment=Alignment.End) {
            Text("© MapTiler",Modifier.clickable {uri.openUri("https://www.maptiler.com/copyright/")},fontSize=11.sp,lineHeight=15.sp)
            Text("© OpenStreetMap contributors",Modifier.clickable {uri.openUri("https://www.openstreetmap.org/copyright")},fontSize=11.sp,lineHeight=15.sp)
        }
    }
}
