package de.myfirstfitness.training

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import org.json.JSONObject

@Composable fun RemovalDialog(discard:Boolean, cancel:()->Unit, remove:()->Unit) {
    val action=if(discard) "Verwerfen" else "Löschen"
    AlertDialog(onDismissRequest=cancel,
        title={Text(if(discard) "Training verwerfen?" else "Aufzeichnung löschen?")},
        text={Text("Aufzeichnung, Rückmeldungen und GPS-Punkte werden endgültig entfernt. Dein Trainingsplan bleibt erhalten.")},
        confirmButton={Button(onClick=remove,colors=ButtonDefaults.buttonColors(
            containerColor=MaterialTheme.colorScheme.error,contentColor=MaterialTheme.colorScheme.onError
        )) {Text(action)}},
        dismissButton={TextButton(onClick=cancel) {Text("Abbrechen")}})
}

fun JSONObject.correctTotals(duration:String, km:String):JSONObject? {
    val parts=duration.split(":")
    if(parts.size!=2 || !parts.all { it.isNotEmpty() && minuteInput.matches(it) }) return null
    val minutes=parts[0].toLongOrNull()?.takeIf { it in 0..10080 } ?: return null
    val seconds=parts[1].toLongOrNull()?.takeIf { it in 0..59 } ?: return null
    val total=minutes*60+seconds
    val distance=km.replace(',','.').toDoubleOrNull()
    if(total<=0 || !distanceInput.matches(km) || (km.isNotEmpty() && (distance==null || distance !in 0.0..2000.0))) return null
    val updated=copyJson()
    if(!updated.has("originalTotals")) updated.put("originalTotals", JSONObject()
        .put("elapsed",opt("elapsed")).put("meters",opt("meters")))
    updated.put("elapsed",total).put("meters",distance?.times(1000)).remove("pending")
    return updated
}

internal fun JSONObject.swimTotals(minutes:String,meters:String):JSONObject? {
    val duration=minutes.toLongOrNull()
    val distance=meters.toLongOrNull()
    if(minutes.isNotEmpty() && (duration==null || duration !in 1..1440)) return null
    if(meters.isNotEmpty() && (distance==null || distance !in 1..2_000_000)) return null
    return copyJson().apply {
        put("elapsed",duration?.times(60))
        put("meters",distance)
        remove("pending")
    }
}
