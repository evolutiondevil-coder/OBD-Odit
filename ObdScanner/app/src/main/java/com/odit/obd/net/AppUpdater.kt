package com.odit.obd.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A version of the app published on GitHub (a release with the APK attached). */
data class AppRelease(
    val version: String,
    val title: String?,
    val notes: String?,
    val apkUrl: String,
    val sizeBytes: Long,
)

/**
 * New versions come from the GitHub releases of the app's repository: the build publishes each new
 * version there with its APK. The check asks only for the latest release; nothing about the phone or
 * the car is sent.
 */
object AppUpdater {
    const val REPO = "evolutiondevil-coder/OBD-Odit"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"

    /** The latest release from the GitHub API answer, or null when it has no APK. */
    fun parse(json: String): AppRelease? = runCatching {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val version = o.optString("tag_name").trim().removePrefix("v").removePrefix("V").ifBlank { return null }
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) } ?: return null
        val url = apk.optString("browser_download_url")
        if (!url.startsWith("https://github.com/$REPO/releases/download/")) return null
        AppRelease(
            version = version,
            title = o.optString("name").ifBlank { null },
            notes = o.optString("body").ifBlank { null },
            apkUrl = url,
            sizeBytes = apk.optLong("size"),
        )
    }.getOrNull()

    /** "2.10" is newer than "2.9"; missing parts count as 0 ("2.4" = "2.4.0"). */
    fun isNewer(remote: String, local: String): Boolean {
        fun parts(v: String) = v.split('.', '-', ' ').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val r = parts(remote)
        val l = parts(local)
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    /** Null when GitHub could not be reached or the answer was not usable. */
    suspend fun latest(http: HttpClient = HttpClient()): Result<AppRelease?> {
        val r = http.get(LATEST_URL, maxBytes = 500_000)
        return when {
            r.code == 404 -> Result.success(null) // no release published yet
            !r.ok -> Result.failure(IllegalStateException(if (r.code == -1) "Няма връзка с GitHub" else "GitHub отговори с код ${r.code}"))
            else -> Result.success(r.text()?.let { parse(it) })
        }
    }

    /** Downloads the APK into [dest]; [progress] gets 0..1 (or -1 when the size is unknown). */
    suspend fun download(url: String, dest: File, progress: (Float) -> Unit): Boolean = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        val part = File(dest.path + ".part")
        try {
            dest.parentFile?.mkdirs()
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CheckOBD (Android)")
            }
            if (conn.responseCode !in 200..299) return@withContext false
            val total = conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done > 100_000_000) return@withContext false
                        progress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
            dest.delete()
            part.renameTo(dest)
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
            if (part.exists() && !dest.exists()) part.delete()
        }
    }
}
