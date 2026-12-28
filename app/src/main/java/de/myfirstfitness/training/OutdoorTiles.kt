package de.myfirstfitness.training

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal fun Context.mapPrefs()=getSharedPreferences("outdoor",Context.MODE_PRIVATE)
internal fun Context.mapKey()=mapPrefs().getString("key",null).orEmpty()

internal data class Tile(val zoom:Int,val x:Int,val y:Int,val dark:Boolean) {
    fun address():String {
        val style=if(dark) "outdoor-v4-dark" else "outdoor-v4"
        return "https://api.maptiler.com/maps/$style/256/$zoom/$x/$y.png"
    }
}

internal class OutdoorTiles(private val token:String) {
    private val cache=LruCache<Tile,Bitmap>(64)
    private val pool=Dispatchers.IO.limitedParallelism(4)
    suspend fun load(tile:Tile):Bitmap?=withContext(pool) {
        cache.get(tile)?.let { return@withContext it }
        val connection=URL(tile.address()+"?key="+token).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=6000
            connection.readTimeout=8000
            connection.useCaches=false
            connection.setRequestProperty("User-Agent","de.myfirstfitness.training/1 Android")
            when(connection.responseCode) {
                200 -> connection.inputStream.use { BitmapFactory.decodeStream(it) }?.also {cache.put(tile,it)}
                401,403 -> throw KeyRejected()
                else -> null
            }
        } catch (_:IOException) { null } finally { connection.disconnect() }
    }
    class KeyRejected:Exception()
}

@Composable internal fun MapSettings() {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var enabled by remember { mutableStateOf(context.mapKey().isNotBlank()) }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    PageTitle("Karte")
    Block {
        Head("MapTiler Outdoor")
        Note(if(enabled) "Aktiv · Schlüssel auf diesem Gerät gespeichert" else "Ohne Schlüssel siehst du die Strecke ohne Hintergrundkarte.")
        Note("Beim Öffnen der Trainingsdetails erkennt MapTiler die angeforderten Kartenausschnitte. Der GPS-Track bleibt auf deinem Gerät. Der Schlüssel ist von der Datensicherung ausgeschlossen.")
        OutlinedTextField(token,{token=it.trim();message=""},enabled=!busy,singleLine=true,
            label={Text(if(enabled)"Neuer API-Schlüssel" else "API-Schlüssel")},
            visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
            modifier=Modifier.fillMaxWidth())
        if(message.isNotEmpty()) Note(message)
        Primary(if(busy)"Prüfe …" else "Prüfen und speichern",enabled=!busy && token.isNotBlank()) {
            if(!token.matches(Regex("[a-zA-Z0-9_-]{8,128}"))) {
                message="Bitte nur den Schlüssel einfügen, keine URL."
                return@Primary
            }
            busy=true
            scope.launch {
                try {
                    val client=OutdoorTiles(token)
                    if(listOf(false,true).all { client.load(Tile(1,1,0,it))!=null }) {
                        context.mapPrefs().edit().putString("key",token).apply()
                        token=""
                        enabled=true
                        message="Verbindung erfolgreich · Hell und Dunkel geprüft"
                    } else message="Karte nicht verfügbar. Internet und MapTiler-Kontingent prüfen."
                } catch (_:OutdoorTiles.KeyRejected) {
                    message="Zugriff abgelehnt. Schlüssel und User-Agent de.myfirstfitness.training prüfen."
                } finally {busy=false}
            }
        }
        if(enabled) TextButton(enabled=!busy,onClick={
            context.mapPrefs().edit().remove("key").apply()
            token="";enabled=false;message=""
        }) {Text("Schlüssel vom Gerät entfernen")}
    }
}
