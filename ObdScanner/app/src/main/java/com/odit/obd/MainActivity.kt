package com.odit.obd

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.odit.obd.report.ReportPdf
import com.odit.obd.ui.AppActions
import com.odit.obd.ui.ConnState
import com.odit.obd.ui.MainViewModel
import com.odit.obd.ui.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.odit.obd.ui.OditApp
import com.odit.obd.ui.OditTheme
import java.net.URLEncoder

class MainActivity : ComponentActivity() {

    internal val vm: MainViewModel by viewModels()
    private var pending: (() -> Unit)? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.all { it }) {
                ensureEnabled()
            } else {
                pending = null
                vm.message = "Без разрешение за Bluetooth приложението не може да намери адаптера."
            }
        }

    private val enableLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (bluetoothEnabled()) runPending() else {
                pending = null
                vm.message = "Включете Bluetooth, за да се свържете с адаптера."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            OditTheme(vm.themeMode) {
                OditApp(vm, actions)
            }
        }
        if (savedInstanceState == null) {
            if (intent?.getBooleanExtra(EXTRA_GARAGE, false) == true) vm.open(Screen.GARAGE) else connectOnStart()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_GARAGE, false)) vm.open(Screen.GARAGE)
    }

    private val actions = AppActions(
        withBluetooth = ::withBluetooth,
        shareText = ::share,
        sharePdf = ::sharePdf,
        shareTable = ::shareTable,
        search = ::searchWeb,
        exportLog = ::exportLog,
        openUrl = ::openUrl,
        installApk = ::installApk,
        allowNotifications = ::allowNotifications,
    )

    /** Only when it needs no question: Bluetooth is on and allowed. */
    private fun connectOnStart() {
        val last = vm.lastDevice ?: return
        if (!vm.autoConnect || vm.conn !is ConnState.Idle || !bluetoothEnabled()) return
        if (requiredPermissions().any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) return
        vm.connect(last.address, last.name)
    }

    private val notificationLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.message = "Без разрешение за известия сроковете се виждат само в приложението."
    }

    /** Asked when the first deadline is set, not at the start. */
    private fun allowNotifications() {
        if (Build.VERSION.SDK_INT < 33 || !vm.reminders) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        runCatching { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    private fun requiredPermissions(): List<String> = if (Build.VERSION.SDK_INT >= 31) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun withBluetooth(action: () -> Unit) {
        if (!vm.bluetoothAvailable) {
            vm.message = "Този телефон няма Bluetooth."
            return
        }
        pending = action
        val missing = requiredPermissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) ensureEnabled() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun bluetoothEnabled(): Boolean =
        runCatching { getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)

    private fun ensureEnabled() {
        if (bluetoothEnabled()) {
            runPending()
        } else {
            runCatching { enableLauncher.launch(Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                .onFailure { vm.message = "Включете Bluetooth от настройките." }
        }
    }

    private fun runPending() {
        val action = pending
        pending = null
        action?.invoke()
    }

    private fun share(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "OBD диагностика")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Сподели отчета"))
    }

    private fun exportLog() {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        shareFile("logs", "checkobd-log-$stamp.txt", "text/plain", "Check OBD лог", "Изпрати лога") { it.writeText(vm.exportLog()) }
    }

    private fun sharePdf() {
        val report = vm.report()
        val name = report.car.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').ifBlank { "otchet" }
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date(report.time))
        shareFile("reports", "CheckOBD-$name-$stamp.pdf", "application/pdf", "Диагностичен отчет: ${report.car}", "Сподели отчета") {
            ReportPdf(applicationContext, report).write(it)
        }
    }

    private fun shareTable(csv: String) {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date())
        shareFile("reports", "CheckOBD-danni-$stamp.csv", "text/csv", "Данни на живо", "Сподели записа") { it.writeText(csv) }
    }

    /** Writes a file for sharing (only the latest of its kind is kept) and offers the apps that can take it. */
    private fun shareFile(folder: String, name: String, type: String, subject: String, chooser: String, write: (java.io.File) -> Unit) {
        lifecycleScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = java.io.File(cacheDir, folder).apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    java.io.File(dir, name).also(write)
                }
                val uri = androidx.core.content.FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    this.type = type
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    // Lets the chooser show the file and pass the right to read it on.
                    clipData = android.content.ClipData.newRawUri(name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, chooser))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.message = "Файлът не можа да се сподели: ${e.message}"
            }
        }
    }

    /** Hands the downloaded update to Android's installer (it asks the user and keeps the app's data). */
    private fun installApk(apk: java.io.File) {
        if (!packageManager.canRequestPackageInstalls()) {
            vm.message = "Разрешете на Check OBD да инсталира приложения и натиснете „Инсталирай“ отново."
            try {
                startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
                )
            } catch (_: ActivityNotFoundException) {
            }
            return
        }
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            vm.message = "Телефонът няма инсталатор на приложения."
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            vm.message = "Няма инсталиран браузър."
        }
    }

    private fun searchWeb(query: String) {
        val url = "https://www.google.com/search?q=" + URLEncoder.encode("$query код грешка", "UTF-8")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            vm.message = "Няма инсталиран браузър."
        }
    }

    companion object {
        /** Opened from a reminder: straight to the garage. */
        const val EXTRA_GARAGE = "garage"
    }
}
