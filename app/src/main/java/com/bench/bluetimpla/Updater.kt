package com.bench.bluetimpla

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Release(val version: String, val notes: String, val apkUrl: String, val sizeBytes: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** Checks this app's GitHub releases for a newer APK and installs it. */
object Updater {
    private const val LATEST = "https://api.github.com/repos/sensengutierrez/Generic-Bluetooth-device-/releases/latest"
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)

    /** "1.10" > "1.9" > "1.1" */
    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        val l = local.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    suspend fun check(silent: Boolean) {
        if (state.value is UpdateState.Downloading) return
        state.value = UpdateState.Checking
        state.value = withContext(Dispatchers.IO) {
            runCatching {
                val c = (URL(LATEST).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000; readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                }
                if (c.responseCode == 404) return@runCatching UpdateState.UpToDate
                val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val tag = json.getString("tag_name")
                val assets = json.getJSONArray("assets")
                var apk: JSONObject? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name").endsWith(".apk")) { apk = a; break }
                }
                if (apk == null || !isNewer(tag, BuildConfig.VERSION_NAME)) UpdateState.UpToDate
                else UpdateState.Available(
                    Release(tag.trimStart('v'), json.optString("body"), apk.getString("browser_download_url"), apk.optLong("size")),
                )
            }.getOrElse { UpdateState.Failed("Hindi ma-check ang update: ${it.message ?: "walang internet?"}") }
        }
        if (silent && state.value !is UpdateState.Available) state.value = UpdateState.Idle
    }

    suspend fun downloadAndInstall(ctx: Context, r: Release) {
        state.value = UpdateState.Downloading(r, 0f)
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val out = File(dir, "BlueTimpla-${r.version}.apk")
                val c = (URL(r.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true; connectTimeout = 15_000; readTimeout = 30_000
                }
                val total = c.contentLengthLong.takeIf { it > 0 } ?: r.sizeBytes
                c.inputStream.use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            done += n
                            if (total > 0) state.value = UpdateState.Downloading(r, done.toFloat() / total)
                        }
                    }
                }
                out
            }.getOrNull()
        }
        if (file == null) { state.value = UpdateState.Failed("Na-cut ang download. Subukan ulit."); return }
        state.value = UpdateState.Available(r)
        install(ctx, file)
    }

    private fun install(ctx: Context, f: File) {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            state.value = UpdateState.Failed("Payagan muna ang \"Install unknown apps\" para sa BlueTimpla, tapos pindutin ulit ang Update.")
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        @Suppress("DEPRECATION")
        ctx.startActivity(
            Intent(Intent.ACTION_INSTALL_PACKAGE).setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
