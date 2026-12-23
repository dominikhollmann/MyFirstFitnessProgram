package de.myfirstfitness.training

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val REPO = "dominikhollmann/MyFirstFitnessProgram"
private const val MAX_APK = 150_000_000L
internal data class Update(val code: Long, val version: String, val size: Long, val digest: String) {
    val url get() = "https://github.com/$REPO/releases/download/v$version/Training.apk"
}

internal fun releaseUpdate(json: JSONObject, installed: Long): Update? {
    if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
    val tag = json.str("tag_name")
    val match = Regex("""v[0-9]+\.[0-9]+\.([1-9][0-9]*)""").matchEntire(tag) ?: return null
    val code = match.groupValues[1].toLongOrNull() ?: return null
    if (code <= installed) return null
    val asset = json.items("assets").singleOrNull { it.str("name") == "Training.apk" } ?: return null
    val size = asset.optLong("size")
    val digest = asset.str("digest")
    if (size !in 1..MAX_APK || !digest.matches(Regex("sha256:[0-9a-f]{64}"))) return null
    return Update(code, tag.drop(1), size, digest.removePrefix("sha256:"))
}

private fun <T> fetch(address: String, read: (InputStream) -> T): T {
    var url = URL(address)
    repeat(4) {
        require(url.protocol == "https" && url.host in setOf("api.github.com", "github.com",
            "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 20000
            connection.setRequestProperty("User-Agent", "MyFirstFitnessProgram-Android")
            when (connection.responseCode) {
                200 -> return connection.inputStream.use(read)
                301, 302, 303, 307, 308 -> url = URL(url, connection.getHeaderField("Location"))
                else -> error("GitHub HTTP ${connection.responseCode}")
            }
        } finally { connection.disconnect() }
    }
    error("Too many redirects")
}

@Suppress("DEPRECATION")
@Composable internal fun rememberUpdate(): Update? {
    val context = LocalContext.current
    val update by produceState<Update?>(null) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val installed = context.packageManager.getPackageInfo(context.packageName, 0)
                fetch("https://api.github.com/repos/$REPO/releases/latest") {
                    val text = it.bufferedReader().readText()
                    releaseUpdate(JSONObject(text), installed.longVersionCode)
                }
            }.getOrNull()
        }
    }
    return update
}

@Suppress("DEPRECATION")
private suspend fun download(context: Context, update: Update): Uri = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    val temp = File.createTempFile("update", ".apk", dir)
    try {
        val sha = MessageDigest.getInstance("SHA-256")
        fetch(update.url) { source ->
            temp.outputStream().use { out ->
                val buffer = ByteArray(32768)
                var total = 0L
                while (true) {
                    ensureActive()
                    val n = source.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= update.size)
                    sha.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
                require(total == update.size)
            }
        }
        require(sha.digest().joinToString("") { "%02x".format(it) } == update.digest)
        val pm = context.packageManager
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val apk = requireNotNull(pm.getPackageArchiveInfo(temp.path, PackageManager.GET_SIGNING_CERTIFICATES))
        require(apk.packageName == installed.packageName && apk.longVersionCode == update.code &&
            apk.longVersionCode > installed.longVersionCode && apk.versionName == update.version)
        val signer = requireNotNull(installed.signingInfo).apkContentsSigners.single()
        require(requireNotNull(apk.signingInfo).apkContentsSigners.single() == signer)
        val ready = File(dir, "Training.apk")
        check(temp.renameTo(ready))
        FileProvider.getUriForFile(context, "${context.packageName}.updates", ready)
    } finally { temp.delete() }
}

@Composable internal fun UpdateNotice(update: Update) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun install() {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try {
                val uri = download(context, update)
                ensureActive()
                context.startActivity(Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) install()
    }
    Block {
        Text("Update auf ${update.version} verfügbar")
        if (failed) Note("Update fehlgeschlagen. Die bisherige Version bleibt installiert.")
        if (busy) LinearProgressIndicator()
        else TextButton(onClick = {
            if (context.packageManager.canRequestPackageInstalls()) install()
            else runCatching {
                settings.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")))
            }.onFailure { failed = true }
        }) { Text("Herunterladen und installieren") }
    }
}
