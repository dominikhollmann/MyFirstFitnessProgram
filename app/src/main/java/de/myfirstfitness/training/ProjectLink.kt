package de.myfirstfitness.training

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import java.net.URI

// Only accept private project pages. Never persist query parameters or fragments.
private val projectPath=Regex("/g/g-p-[a-zA-Z0-9][a-zA-Z0-9_-]*/project/?")

internal fun projectLink(input:String):String? {
    val uri=runCatching { URI(input.trim()) }.getOrNull() ?: return null
    if(!uri.scheme.equals("https",true) || !uri.rawAuthority.equals("chatgpt.com",true)) return null
    val path=uri.rawPath ?: return null
    return if(projectPath.matches(path)) "https://chatgpt.com"+path.trimEnd('/') else null
}

private val Context.projectPrefs get()=getSharedPreferences("projectLink",Context.MODE_PRIVATE)

private fun Context.openProject(link:String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW,link.toUri()))
    } catch(_:ActivityNotFoundException) {
        Toast.makeText(this,"Keine App zum Öffnen des Links gefunden.",Toast.LENGTH_LONG).show()
    }
}

@Composable internal fun ProjectButton(setup:()->Unit) {
    val context=LocalContext.current
    FloatingActionButton(
        modifier=Modifier.size(56.dp),
        shape=CircleShape,
        containerColor=MaterialTheme.colorScheme.primary,
        contentColor=MaterialTheme.colorScheme.onPrimary,
        onClick={
            val link=context.projectPrefs.getString("url",null)?.let(::projectLink)
            if(link==null) setup() else context.openProject(link)
        }
    ) {
        Icon(Icons.Rounded.AutoAwesome,"Trainingsplanung mit ChatGPT")
    }
}

@Composable internal fun ProjectSettings(openAfterSave:Boolean,dismiss:()->Unit) {
    val context=LocalContext.current
    val prefs=context.projectPrefs
    val saved=remember { prefs.getString("url",null).orEmpty() }
    var input by remember { mutableStateOf(saved) }
    val link=projectLink(input)
    val invalid=input.isNotBlank() && link==null
    PageTitle("ChatGPT-Projekt")
    Block {
        Head("Projektlink")
        Note("Öffne dein Projekt im Browser und kopiere die Adresse der Projektübersicht. Du musst das Projekt nicht teilen.")
        OutlinedTextField(input,{input=it},modifier=Modifier.fillMaxWidth(),label={Text("Projekt-URL")},
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri),maxLines=4,
            isError=invalid,supportingText={
                Text(if(invalid) "Erwartet wird https://chatgpt.com/g/g-p-…/project" else "Nur auf diesem Gerät gespeichert.")
            })
        Button(enabled=link!=null,modifier=Modifier.fillMaxWidth(),shape=ControlShape,onClick={
            if(link!=null) {
                prefs.edit { putString("url",link) }
                dismiss()
                if(openAfterSave) context.openProject(link)
            }
        }) { Text(if(openAfterSave) "Speichern und öffnen" else "Speichern") }
        if(saved.isNotEmpty()) TextButton(onClick={
            prefs.edit { remove("url") }
            dismiss()
        }) { Text("Link entfernen",color=MaterialTheme.colorScheme.error) }
    }
}
