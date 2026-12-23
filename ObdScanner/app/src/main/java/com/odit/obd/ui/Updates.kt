package com.odit.obd.ui

import android.app.Application
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.odit.obd.BuildConfig
import com.odit.obd.net.AppRelease
import com.odit.obd.net.AppUpdater
import com.odit.obd.net.HttpClient
import com.odit.obd.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class Ready(val release: AppRelease, val apk: File) : UpdateState
    data class Failed(val text: String, val release: AppRelease? = null) : UpdateState
}

/** New versions of the app: the check on GitHub, the download and the checks before installing. */
class Updates(
    private val app: Application,
    private val prefs: SharedPreferences,
    private val http: HttpClient,
    /** Network work runs here; states are set on the main thread. */
    private val scope: CoroutineScope,
    private val say: (String) -> Unit,
) {
    var state by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    /** Look for a new version when the app starts (at most every 12 hours). */
    var auto by mutableStateOf(prefs.getBoolean("autoUpdate", true))
        private set
    var checkedAt by mutableLongStateOf(prefs.getLong("updateCheckedAt", 0L))
        private set

    fun chooseAuto(on: Boolean) {
        auto = on
        prefs.edit().putBoolean("autoUpdate", on).apply()
    }

    fun checkOnStart() {
        if (!auto || isScreenTest) return
        if (System.currentTimeMillis() - checkedAt < 12 * 3600_000L) return
        check(manual = false)
    }

    fun check(manual: Boolean = true) {
        if (state is UpdateState.Checking || state is UpdateState.Downloading) return
        if (!Network.isOnline(app)) {
            if (manual) state = UpdateState.Failed("Няма интернет.")
            return
        }
        state = UpdateState.Checking
        scope.launch {
            val result = AppUpdater.latest(http)
            withContext(Dispatchers.Main) {
                result.onSuccess { r ->
                    checkedAt = System.currentTimeMillis()
                    prefs.edit().putLong("updateCheckedAt", checkedAt).apply()
                    if (r != null && AppUpdater.isNewer(r.version, BuildConfig.VERSION_NAME)) {
                        state = UpdateState.Available(r)
                        if (!manual) say("Има нова версия на Check OBD: ${r.version}. Вижте „Още“.")
                    } else {
                        state = if (manual) UpdateState.UpToDate else UpdateState.Idle
                    }
                }.onFailure { e ->
                    state = if (manual) UpdateState.Failed(e.message ?: "Неуспешна проверка.") else UpdateState.Idle
                }
            }
        }
    }

    fun download() {
        val r = when (val u = state) {
            is UpdateState.Available -> u.release
            is UpdateState.Failed -> u.release ?: return
            else -> return
        }
        val dest = File(File(app.cacheDir, "updates"), "CheckOBD-${r.version}.apk")
        state = UpdateState.Downloading(r, 0f)
        scope.launch {
            // Earlier downloads are not needed any more.
            dest.parentFile?.listFiles()?.forEach { if (it.name != dest.name) it.delete() }
            var last = 0L
            val ok = AppUpdater.download(r.apkUrl, dest) { p ->
                val now = System.currentTimeMillis()
                if (now - last > 150) {
                    last = now
                    scope.launch(Dispatchers.Main) { if (state is UpdateState.Downloading) state = UpdateState.Downloading(r, p) }
                }
            }
            val problem = if (ok) checkApk(dest, r) else "Изтеглянето не успя. Опитайте пак."
            withContext(Dispatchers.Main) {
                state = if (problem == null) UpdateState.Ready(r, dest) else UpdateState.Failed(problem, r)
                if (problem != null) dest.delete()
            }
        }
    }

    /**
     * Before offering to install: the file must be this app, a newer version, and signed with the same
     * key as the installed one (Android would refuse anything else anyway, with a less clear message).
     */
    @Suppress("DEPRECATION")
    private fun checkApk(apk: File, r: AppRelease): String? {
        val pm = app.packageManager
        val name = app.packageName
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = runCatching { pm.getPackageArchiveInfo(apk.path, flags) }.getOrNull() ?: return "Изтегленият файл не е приложение."
        if (info.packageName != name) return "Изтегленият файл е друго приложение."
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        if (code <= BuildConfig.VERSION_CODE) return "Изтеглената версия (${r.version}) не е по-нова от инсталираната."
        val installed = runCatching { pm.getPackageInfo(name, flags) }.getOrNull() ?: return null
        fun signers(p: PackageInfo): Set<String>? = if (Build.VERSION.SDK_INT >= 28) {
            p.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet()
        } else {
            p.signatures?.map { it.toCharsString() }?.toSet()
        }
        val a = signers(info)
        val b = signers(installed)
        if (a != null && b != null && a != b) return "Изтеглената версия е подписана с друг ключ и не може да замени инсталираната."
        return null
    }
}

/** Screen tests: no real network, no start animation. */
internal val isScreenTest: Boolean get() = Build.FINGERPRINT == "robolectric"
