package de.myfirstfitness.training

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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
