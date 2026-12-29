package de.myfirstfitness.training

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import org.json.JSONObject
import java.net.URI

internal fun linkHost(url:String):String? {
    if(url.length !in 1..2048 || !url.startsWith("https://") || url.any { it.code !in 33..126 }) return null
    val uri=runCatching { URI(url) }.getOrNull() ?: return null
    val host=uri.host ?: return null
    return host.takeIf { uri.rawAuthority==host && it.substringAfterLast('.', "").matches(Regex("[a-zA-Z]{2,63}")) }
}

internal fun JSONObject.copyLinkTo(target:JSONObject) {
    if(!has("link")) return
    val url=get("link")
    require(url is String && linkHost(url)!=null) { "Ungültiger HTTPS-Link" }
    target.put("link",url)
}

@Composable internal fun GuideLink(item:JSONObject,compact:Boolean=false) {
    val url=item.str("link")
    val host=linkHost(url) ?: return
    val context=LocalContext.current
    val label="Ansehen auf "+host.removePrefix("www.")
    fun open() {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }
            .onFailure { Toast.makeText(context,"Link konnte nicht geöffnet werden.",Toast.LENGTH_SHORT).show() }
    }
    if(compact) IconButton(onClick=::open) { Icon(Icons.AutoMirrored.Rounded.OpenInNew,label,tint=MaterialTheme.colorScheme.primary) }
    else TextButton(onClick=::open) {
        Text(label,Modifier.weight(1f,fill=false))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew,null)
    }
}

@Composable internal fun PlanSteps(steps:List<JSONObject>) {
    planSets(steps).forEachIndexed { index,set ->
        if(index>0) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=0.45f))
        if(set.compact) {
            val x=set.steps.first()
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SetHeading(set.heading())
                    Text(x.str("name"))
                    x.intensityLabel(LocalHeart.current).takeIf { it.isNotBlank() }?.let { Note(it) }
                }
                GuideLink(x,compact=true)
            }
        } else {
            if(set.count>1) SetHeading(set.heading())
            set.steps.forEach { PlanStep(it) }
        }
    }
}

@Composable private fun SetHeading(label:String) {
    Text(label,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary,
        fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
}

@Composable private fun PlanStep(x:JSONObject) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(x.str("name")+" · "+stepLabel(x))
            if(x.intensityLabel(LocalHeart.current).isNotEmpty()) Note(x.intensityLabel(LocalHeart.current))
        }
        GuideLink(x,compact=true)
    }
}
