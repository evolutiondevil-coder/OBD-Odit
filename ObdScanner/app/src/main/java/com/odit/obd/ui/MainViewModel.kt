package com.odit.obd.ui

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.odit.obd.bt.BleTransport
import com.odit.obd.bt.ClassicTransport
import com.odit.obd.bt.DeviceScanner
import com.odit.obd.bt.FoundDevice
import com.odit.obd.bt.ObdTransport
import com.odit.obd.bt.TransportException
import com.odit.obd.elm.CommLog
import com.odit.obd.elm.Elm327
import com.odit.obd.elm.ObdProtocol
import com.odit.obd.obd.Brand
import com.odit.obd.obd.EcuDtc
import com.odit.obd.obd.EcuIdentity
import com.odit.obd.obd.FreezeFrame
import com.odit.obd.obd.ObdSession
import com.odit.obd.obd.Readiness
import com.odit.obd.obd.VehicleNotRespondingException
import com.odit.obd.sim.DemoScenario
import com.odit.obd.sim.SimulatedElm
import com.odit.obd.vin.VinParser
import com.odit.obd.vin.VinReader
import com.odit.obd.vin.VinReport
import com.odit.obd.BuildConfig
import com.odit.obd.uds.DiagType
import com.odit.obd.uds.FoundModule
import com.odit.obd.uds.KLineDirect
import com.odit.obd.uds.ModuleCatalog
import com.odit.obd.obd.AdapterCheck
import com.odit.obd.obd.AdapterReport
import com.odit.obd.obd.ProtocolAttempt
import com.odit.obd.uds.ModuleAddress
import com.odit.obd.data.AppPackSource
import com.odit.obd.data.DataPacks
import com.odit.obd.data.PackUpdater
import com.odit.obd.obd.DtcDatabase
import com.odit.obd.data.PackInfo
import com.odit.obd.check.BatteryTest
import com.odit.obd.check.CheckStep
import com.odit.obd.check.HealthResult
import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.DeadlineKind
import com.odit.obd.garage.daysLeftText
import com.odit.obd.remind.ReminderJob
import com.odit.obd.report.Report
import com.odit.obd.garage.Garage
import com.odit.obd.garage.SavedModule
import com.odit.obd.garage.ScanRecord
import com.odit.obd.garage.OdoSource
import com.odit.obd.garage.ServicePlan
import com.odit.obd.vehicle.UserVehicle
import com.odit.obd.vehicle.VehicleDecoder
import com.odit.obd.vehicle.VehicleIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.odit.obd.net.HttpClient
import com.odit.obd.net.Network
import com.odit.obd.online.DemoOnlineDecoder
import com.odit.obd.online.OnlineVehicleDecoder
import com.odit.obd.online.VpicDecoder
import kotlinx.coroutines.withContext
import java.io.File
import com.odit.obd.uds.ModuleScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { CONNECT, HOME, CHECK, DTC, MODULES, LIVE, CHART, BATTERY, READINESS, FREEZE, INFO, TERMINAL, GARAGE, CAR, SERVICE, SETTINGS }

enum class LinkMode(val title: String) { AUTO("Авто"), BLE("BLE"), CLASSIC("Класически") }

sealed interface ConnState {
    data object Idle : ConnState
    data class Connecting(val step: String) : ConnState
    data object Connected : ConnState

    /** The link dropped and the app is getting it back by itself; what was read stays on screen. */
    data class Reconnecting(val attempt: Int) : ConnState
    data class Failed(val message: String) : ConnState
}

data class SavedDevice(val address: String, val name: String)

data class Overview(
    val vin: String? = null,
    val voltage: Double? = null,
    val readiness: Readiness? = null,
    /** Every VIN the car reported, and from where. */
    val vinReport: VinReport = VinReport.EMPTY,
    /** The VIN shown was typed in by the user because the car did not report one. */
    val vinManual: Boolean = false,
)

/** Outcome of the last clear, shown on the screen until the next read. */
data class ClearNotice(val ok: Boolean, val title: String, val detail: String? = null)

/** "Грешката е изтрита." / "Грешките са изтрити (3)." */
fun clearedText(n: Int): String = when (n) {
    0 -> "Няма грешки за изтриване."
    1 -> "Грешката е изтрита."
    else -> "Грешките са изтрити ($n)."
}

data class DtcUi(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val stored: List<EcuDtc> = emptyList(),
    val pending: List<EcuDtc> = emptyList(),
    val permanent: List<EcuDtc> = emptyList(),
    val error: String? = null,
    /** Codes that were cleared but the car reported again at once (the fault is still present). */
    val returned: Set<String> = emptySet(),
) {
    val total: Int get() = stored.size + pending.size + permanent.size
}

data class ModulesUi(
    val scanning: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val current: String = "",
    val modules: List<FoundModule> = emptyList(),
    val finished: Boolean = false,
    val error: String? = null,
    /** "tx:code" of codes that came back right after clearing. */
    val returned: Set<String> = emptySet(),
)

data class Loadable<T>(val loading: Boolean = false, val data: T? = null, val error: String? = null)

data class InfoData(val vin: String?, val identities: List<EcuIdentity>)

@SuppressLint("MissingPermission")
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("odit", Context.MODE_PRIVATE)
    val log = CommLog()
    private val btAdapter: BluetoothAdapter? =
        (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private var deviceScanner: DeviceScanner? = null

    var screen by mutableStateOf(Screen.CONNECT)
        private set
    var conn by mutableStateOf<ConnState>(ConnState.Idle)
        private set
    var devices by mutableStateOf<List<FoundDevice>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var linkMode by mutableStateOf(
        runCatching { LinkMode.valueOf(prefs.getString("linkMode", null) ?: "AUTO") }.getOrDefault(LinkMode.AUTO),
    )
        private set
    var lastDevice by mutableStateOf(
        prefs.getString("lastAddress", null)?.let { SavedDevice(it, prefs.getString("lastName", null) ?: it) },
    )
        private set
    var demo by mutableStateOf(false)
        private set

    var linkDescription by mutableStateOf("")
        private set
    var adapterVersion by mutableStateOf("")
        private set
    var protocol by mutableStateOf<ObdProtocol?>(null)
        private set
    var vehicleError by mutableStateOf<String?>(null)
        private set

    /** Why the car probably did not answer, in plain words (shown with [vehicleError]). */
    var connectDiagnosis by mutableStateOf<String?>(null)
        private set

    /** What the adapter answered for every protocol tried. */
    var connectAttempts by mutableStateOf<List<ProtocolAttempt>>(emptyList())
        private set

    /** Result of the last "Проверка на адаптера". */
    var adapterReport by mutableStateOf<AdapterReport?>(null)
        private set

    var overview by mutableStateOf(Overview())
        private set
    var dtc by mutableStateOf(DtcUi())
        private set

    /** What the last clear did; cleared again by the next read or scan. */
    var clearNotice by mutableStateOf<ClearNotice?>(null)
        private set
    var modules by mutableStateOf(ModulesUi())
        private set
    var readiness by mutableStateOf(Loadable<Readiness>())
        private set
    var freeze by mutableStateOf(Loadable<FreezeFrame>())
        private set
    var info by mutableStateOf(Loadable<InfoData>())
        private set

    /** Text of the operation in progress, shown as a progress bar. */
    val busy: String?
        get() = (conn as? ConnState.Reconnecting)?.let { "Връзката прекъсна. Свързвам отново (${it.attempt} от $RECONNECT_TRIES)…" } ?: work
    private var work by mutableStateOf<String?>(null)

    /** One-shot message for the snackbar. */
    var message by mutableStateOf<String?>(null)

    // ------------------------------------------------------------ car data
    private val packs = AppPackSource(app)
    @Volatile private var data: DataPacks = DataPacks.EMPTY
    private val decoder: VehicleDecoder get() = VehicleDecoder(data.wmi, data.vinRules)
    private val realGarage = Garage(File(app.filesDir, "garage"))
    private val demoGarage = Garage(File(app.cacheDir, "demo-garage"))
    private val garage: Garage get() = if (demo) demoGarage else realGarage

    /** Make, model, year… of the connected car, with how sure each value is. */
    var vehicle by mutableStateOf(VehicleIdentity.UNKNOWN)
        private set

    /** The garage entry of the connected car. */
    var car by mutableStateOf<CarRecord?>(null)
        private set

    /** All cars in the garage (real ones, not demo cars). */
    var garageCars by mutableStateOf<List<CarRecord>>(emptyList())
        private set

    /**
     * Garage cars this one may be, for a car that did not say its VIN: those that talk the same way first,
     * then those whose VIN had to be given by hand before, then the ones seen last.
     */
    val vinChoices: List<CarRecord>
        get() = garageCars.filter { it.vin != null && it.vin != overview.vin }.sortedWith(
            compareByDescending<CarRecord> { sameProtocol(it) }.thenByDescending { it.vinManual }.thenByDescending { it.lastSeen },
        )

    /** The connected car uses the protocol this garage car was read with. */
    fun sameProtocol(c: CarRecord): Boolean = protocol != null && c.protocol == protocol?.code

    private suspend fun reloadPacks() {
        data = withContext(Dispatchers.IO) { runCatching { DataPacks.load(packs) }.getOrDefault(DataPacks.EMPTY) }
        recomputeVehicle()
    }

    /** When the data packs were last checked for updates (0 = never). */
    var packsCheckedAt by mutableStateOf(prefs.getLong("packsCheckedAt", 0L))
        private set
    var packsUpdating by mutableStateOf(false)
        private set
    private var packCheckForMake: String? = null

    /**
     * Downloads newer data packs (at most once a day, or when a make is recognised that may have its
     * own pack). Runs on the network scope; the app keeps using the current packs meanwhile.
     */
    fun maybeUpdatePacks(force: Boolean = false) {
        if (!onlineEnabled || demo || packsUpdating) return
        val make = vehicle.make?.value?.lowercase()
        val due = force || System.currentTimeMillis() - packsCheckedAt > 24 * 3600_000L || (make != null && make != packCheckForMake)
        if (!due) return
        packCheckForMake = make
        val app = getApplication<Application>()
        packsUpdating = true
        onlineScope.launch {
            val result = if (Network.isOnline(app)) {
                PackUpdater(http, File(app.filesDir, "odit-data")).update(
                    localVersion = { packs.version(it) },
                    wanted = { e -> e.makes.isEmpty() || (make != null && make in e.makes) || e.id in packs.ids() },
                )
            } else {
                null
            }
            withContext(Dispatchers.Main) {
                packsUpdating = false
                if (result?.reachable == true) {
                    packsCheckedAt = System.currentTimeMillis()
                    prefs.edit().putLong("packsCheckedAt", packsCheckedAt).apply()
                    if (result.updated.isNotEmpty()) {
                        reloadPacks()
                        message = "Обновени данни: ${result.updated.joinToString()}"
                    } else if (force) {
                        message = "Данните са актуални."
                    }
                } else if (force) {
                    message = "Няма връзка със сървъра за данни."
                }
            }
        }
    }

    // ------------------------------------------------------------ online help
    private val http = HttpClient()

    /** Network work runs here, never in the adapter queue ([op]), so it cannot slow a scan down. */
    private val onlineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** New versions of the app. */
    val updates = Updates(app, prefs, http, onlineScope) { message = it }

    /** User consent for "Онлайн помощ" (off until the user agrees). */
    var onlineEnabled by mutableStateOf(prefs.getBoolean("online", false))
        private set

    /** The first-run explanation has been answered. */
    var onlineAsked by mutableStateOf(prefs.getBoolean("onlineAsked", false))
        private set

    /** An online lookup is running (shown as a small note, never blocks anything). */
    var onlineBusy by mutableStateOf(false)
        private set

    /** Demo only: simulate having internet. */
    var demoOnline by mutableStateOf(true)

    private val triedOnline = mutableSetOf<String>()

    fun setOnline(enabled: Boolean) {
        onlineEnabled = enabled
        onlineAsked = true
        prefs.edit().putBoolean("online", enabled).putBoolean("onlineAsked", true).apply()
        if (enabled) {
            car?.let { maybeDecodeOnline(it) }
            maybeUpdatePacks()
        }
    }

    private val vehicleProvider: OnlineVehicleDecoder
        get() = if (demo) DemoOnlineDecoder(demoOnline) else VpicDecoder(http)

    /** What "Онлайн помощ" sends, for the explanation texts. */
    val onlineSends: String get() = VpicDecoder(http).sends

    /**
     * Adds what the online decoder knows about the car, in the background, once per car (cached in the
     * garage so it is there offline next time). Silent when offline or when the service has nothing.
     */
    private fun maybeDecodeOnline(c: CarRecord) {
        val vin = c.vin ?: return
        if (c.online != null) return
        val allowed = if (demo) true else onlineEnabled
        if (!allowed || !triedOnline.add(c.id)) return
        val provider = vehicleProvider
        val app = getApplication<Application>()
        onlineScope.launch {
            if (!demo && !Network.isOnline(app)) {
                triedOnline.remove(c.id) // try again later, when there is a connection
                return@launch
            }
            withContext(Dispatchers.Main) { onlineBusy = true }
            val info = try {
                provider.decode(vin)
            } catch (_: Exception) {
                null
            }
            withContext(Dispatchers.Main) {
                onlineBusy = false
                if (info != null && car?.id == c.id) {
                    updateCar { it.copy(online = info) }
                    recomputeVehicle()
                }
            }
        }
    }

    /** Titles of the bundled / downloaded data packs and their sources (shown in "Информация"). */
    fun dataSources(): List<PackInfo> = data.infos

    private var transport: ObdTransport? = null
    private var session by mutableStateOf<ObdSession?>(null)
    private var connectJob: Job? = null
    private var opJob: Job? = null

    val bluetoothAvailable: Boolean get() = btAdapter != null
    /**
     * The car answers. The session's own flag is not something Compose can watch; it changes only while
     * an operation runs, so reading [work] too makes the screens look again when one ends.
     */
    val vehicleReady: Boolean get() = work.let { session?.vehicleConnected == true }

    /** The adapter is connected (even if the car did not answer standard OBD). */
    val adapterReady: Boolean get() = session != null
    private val brand: Brand get() = vehicle.group

    /** The car is from the VW group (its old modules mostly speak KW1281). */
    val isVagGroup: Boolean get() = brand == Brand.VAG

    // ------------------------------------------------------------- navigation

    /** Screens opened over the current tab, to go back through. */
    private val trail = ArrayDeque<Screen>()

    /** The first tab: the car when an adapter is connected, else the connection screen. */
    private val root: Screen get() = if (session != null || conn is ConnState.Reconnecting) Screen.HOME else Screen.CONNECT

    fun open(target: Screen) {
        val to = if (target == Screen.HOME || target == Screen.CONNECT) root else target
        val needsVehicle = to in setOf(Screen.DTC, Screen.MODULES, Screen.CHART, Screen.BATTERY, Screen.READINESS, Screen.FREEZE)
        // Modules and the battery need only the adapter: modules can be reached directly over the K-line.
        val allowed = vehicleReady || (to in setOf(Screen.MODULES, Screen.BATTERY) && adapterReady)
        if (needsVehicle && !allowed) {
            message = if (session == null) "Първо се свържете с адаптера." else "Няма връзка с автомобила. Включете запалването и натиснете „Опитай отново“."
            return
        }
        if (to == screen) return
        if (to in TABS) trail.clear() else trail.addLast(screen)
        show(to)
        when (to) {
            Screen.DTC -> if (!dtc.loaded && !dtc.loading) readDtcs()
            Screen.READINESS -> loadReadiness()
            Screen.FREEZE -> if (freeze.data == null) loadFreeze()
            Screen.INFO -> if (info.data == null && session != null) loadInfo()
            Screen.GARAGE -> refreshGarage()
            Screen.BATTERY -> startBatteryTest()
            else -> Unit
        }
    }

    /** Changes the screen; live data and the battery test run only while they are looked at. */
    private fun show(to: Screen) {
        val from = screen
        screen = to
        if (to == Screen.LIVE || to == Screen.CHART) startLive() else live.stop()
        if (from == Screen.BATTERY && to != Screen.BATTERY) stopBatteryTest()
        if (from == Screen.MODULES && to != Screen.MODULES) stopModuleScan()
    }

    /** Returns false when the system should handle back (leave the app). */
    fun back(): Boolean {
        if (screen == Screen.CONNECT || screen == Screen.HOME) return false
        val to = trail.removeLastOrNull() ?: root
        show(if (to == Screen.HOME || to == Screen.CONNECT) root else to)
        return true
    }

    /** True when the screen is the start of a tab (the bottom bar shows, no back arrow). */
    val onTab: Boolean get() = screen in TABS

    // --------------------------------------------------------------- settings

    /** The start animation has played (not in screen tests, where it would cover the screen being tested). */
    var splashDone by mutableStateOf(isScreenTest)
        private set

    fun finishSplash() {
        splashDone = true
    }

    /** For the screen test of the start animation. */
    internal fun replaySplash() {
        splashDone = false
    }

    var themeMode by mutableStateOf(
        prefs.getString("theme", null)?.let { t -> runCatching { ThemeMode.valueOf(t) }.getOrNull() } ?: ThemeMode.NIGHT,
    )
        private set

    fun chooseTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme", mode.name).apply()
    }

    /** Connect to the last adapter as soon as the app opens. */
    var autoConnect by mutableStateOf(prefs.getBoolean("autoConnect", false))
        private set

    fun chooseAutoConnect(on: Boolean) {
        autoConnect = on
        prefs.edit().putBoolean("autoConnect", on).apply()
    }

    // --------------------------------------------------------------- scanning

    fun chooseLinkMode(mode: LinkMode) {
        linkMode = mode
        prefs.edit().putString("linkMode", mode.name).apply()
    }

    fun startScan() {
        val adapter = btAdapter ?: return
        stopScan()
        val s = DeviceScanner(getApplication(), adapter)
        deviceScanner = s
        scanning = true
        devices = emptyList()
        s.start { list -> devices = list }
        viewModelScope.launch {
            delay(15_000)
            if (deviceScanner === s) stopScan()
        }
    }

    fun stopScan() {
        deviceScanner?.stop()
        deviceScanner = null
        scanning = false
    }

    // ------------------------------------------------------------- connection

    fun connect(address: String, name: String, seenBle: Boolean = false) {
        val adapter = btAdapter ?: return
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull() ?: return
        stopScan()
        val order = transportOrder(device, seenBle)
        connectTo(
            Target(name, order, SavedDevice(address, name), reconnects = true) { kind ->
                if (kind == LinkMode.BLE) BleTransport(getApplication(), device) else ClassicTransport(adapter, device)
            },
        )
    }

    fun connectDemo(scenario: DemoScenario = DemoScenario.NORMAL) {
        stopScan()
        demoScenario = scenario
        demoGarage.all().forEach { demoGarage.delete(it.id) }
        connectTo(
            Target("демо: ${scenario.title}", listOf(LinkMode.AUTO), null, reconnects = false) {
                SimulatedElm(scenario, clock = { android.os.SystemClock.elapsedRealtime() }, latencyMs = 35)
            },
        )
    }

    /** For the screen tests: a car whose link can be dropped, treated like a real one. */
    internal fun connectForTest(make: () -> ObdTransport) =
        connectTo(Target("тест", listOf(LinkMode.AUTO), null, reconnects = true) { make() })

    private var demoScenario: DemoScenario? = null

    private fun transportOrder(device: BluetoothDevice, seenBle: Boolean): List<LinkMode> {
        when (linkMode) {
            LinkMode.BLE -> return listOf(LinkMode.BLE)
            LinkMode.CLASSIC -> return listOf(LinkMode.CLASSIC)
            LinkMode.AUTO -> Unit
        }
        val remembered = prefs.getString("lastKind", null)
            ?.takeIf { prefs.getString("lastAddress", null) == device.address }
            ?.let { runCatching { LinkMode.valueOf(it) }.getOrNull() }
        val type = runCatching { device.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN)
        val order = when (type) {
            BluetoothDevice.DEVICE_TYPE_LE -> listOf(LinkMode.BLE)
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> listOf(LinkMode.CLASSIC)
            BluetoothDevice.DEVICE_TYPE_DUAL -> listOf(LinkMode.BLE, LinkMode.CLASSIC)
            else -> if (seenBle) listOf(LinkMode.BLE, LinkMode.CLASSIC) else listOf(LinkMode.CLASSIC, LinkMode.BLE)
        }
        return if (remembered != null && remembered in order) listOf(remembered) + (order - remembered) else order
    }

    /** What the user connected to: enough to get the link back when it drops. */
    private class Target(
        val label: String,
        val order: List<LinkMode>,
        val save: SavedDevice?,
        val reconnects: Boolean,
        val transport: (LinkMode) -> ObdTransport,
    )

    private var target: Target? = null

    private fun connectTo(t: Target) {
        disconnectInternal()
        log.note("═══ нова връзка: ${t.label} ═══")
        target = t
        connectJob = viewModelScope.launch {
            conn = ConnState.Connecting("Свързване с ${t.label}…")
            val error = openLink(t, 45_000) { conn = ConnState.Connecting(it) }
            val s = session
            if (error == null && s != null) {
                conn = ConnState.Connected
                // Another tab opened meanwhile stays: the user is reading something there.
                if (screen == Screen.CONNECT) {
                    trail.clear()
                    show(Screen.HOME)
                }
                connectVehicle(s)
                resumeLive()
            } else {
                target = null
                conn = ConnState.Failed(
                    (error?.message ?: "Неуспешна връзка") +
                        "\n\nПроверете дали адаптерът е включен в OBD буксата и дали светодиодът му свети. " +
                        "Затворете други OBD приложения (напр. MUCAR), защото адаптерът приема само една връзка.",
                )
            }
        }
    }

    /** Opens the Bluetooth link and sets the adapter up. Returns what went wrong, or null. */
    private suspend fun openLink(t: Target, timeoutMs: Long, step: (String) -> Unit): Throwable? {
        var lastError: Throwable = TransportException("Неуспешна връзка")
        for (kind in t.order) {
            var link: ObdTransport? = null
            try {
                // Fails by itself when Bluetooth was switched off meanwhile.
                val l = t.transport(kind)
                link = l
                step("Свързване (${l.description})…")
                withTimeout(timeoutMs) { l.connect() }
                step("Инициализация на адаптера…")
                val s = ObdSession(Elm327(l, log), log) { android.os.SystemClock.elapsedRealtime() }
                s.initAdapter()
                transport = l
                session = s
                demo = l is SimulatedElm && !t.reconnects
                linkDescription = l.description
                adapterVersion = s.adapterVersion
                t.save?.let { saveDevice(it, kind) }
                // The way that worked goes first when the link has to be opened again.
                target = Target(t.label, listOf(kind), t.save, t.reconnects, t.transport)
                return null
            } catch (e: TimeoutCancellationException) {
                log.note("неуспех (${link?.description ?: kind.title}): няма отговор за ${timeoutMs / 1000} с")
                link?.close()
                lastError = TransportException("Адаптерът не отговори навреме")
            } catch (e: CancellationException) {
                link?.close()
                throw e
            } catch (e: Exception) {
                log.note("неуспех (${link?.description ?: kind.title}): ${e.message}")
                link?.close()
                lastError = e
            }
        }
        return lastError
    }

    private fun saveDevice(d: SavedDevice, kind: LinkMode) {
        lastDevice = d
        prefs.edit()
            .putString("lastAddress", d.address)
            .putString("lastName", d.name)
            .putString("lastKind", kind.name)
            .apply()
    }

    /** [before]: the protocol of the car whose link was lost, when this gets it back. */
    private suspend fun connectVehicle(s: ObdSession, before: ObdProtocol? = null) {
        vehicleError = null
        connectDiagnosis = null
        work = "Свързване с автомобила…"
        try {
            // Tried first, for a faster connection: the protocol saved for this VIN (if the user gave one),
            // else that of the car last seen with this adapter.
            val fromGarage = car?.protocol ?: lastDevice?.address?.takeIf { !demo }?.let { garage.lastForAdapter(it)?.protocol }
            val preferred = (fromGarage ?: prefs.getString("protocol", null)?.firstOrNull())?.let { ObdProtocol.fromCode(it) }
            // Protocols of the other cars seen with this adapter, newest first.
            val known = if (demo) emptyList() else lastDevice?.address?.let { a ->
                runCatching { garage.all() }.getOrDefault(emptyList()).filter { it.adapter == a }.mapNotNull { c -> c.protocol?.let { ObdProtocol.fromCode(it) } }
            }.orEmpty()
            val p = s.connectVehicle(if (demo) null else preferred, known) { step -> work = step }
            protocol = p
            // A VIN given by hand belongs to one car. When another kind of link comes back, the adapter is in another car.
            if (before != null && p != before && !(ObdSession.isKLine(p) && ObdSession.isKLine(before))) {
                sessionManualVin = null
                picked = null
            }
            connectAttempts = s.attempts
            if (!demo) prefs.edit().putString("protocol", p.code.toString()).apply()
            work = "Четене на данни за автомобила…"
            loadOverview(s)
            log.note("кола: ${vehicle.shortName.ifBlank { "неизвестна" }}, VIN ${overview.vin ?: "няма"}, протокол ${p.code}")
        } catch (e: VehicleNotRespondingException) {
            connectAttempts = s.attempts
            // Not the one of the car before: it must not be written to a car chosen now.
            protocol = null
            val voltage = runCatching { s.batteryVoltage() }.getOrNull()
            overview = overview.copy(voltage = voltage)
            connectDiagnosis = diagnose(s.attempts, voltage)
            vehicleError = e.message
        } catch (e: TransportException) {
            connectionLost(e)
        } finally {
            work = null
        }
    }

    /** Plain-words guess at why no protocol worked, from how the adapter answered. */
    private fun diagnose(attempts: List<ProtocolAttempt>, voltage: Double?): String {
        val kLine = attempts.filter { it.protocol in setOf(ObdProtocol.KWP_FAST, ObdProtocol.KWP_SLOW, ObdProtocol.ISO_9141) }
        val volts = voltage?.let { "%.1f V".format(Locale.US, it) }
        return when {
            voltage != null && voltage < 6.0 ->
                "Адаптерът не отчита напрежение от колата ($volts). Проверете дали е влязъл докрай в буксата, както и бушона " +
                    "на диагностичната букса (често е общ със запалката)."
            // A unit answered the K-line wake-up but not one OBD request (Renault Scénic I in a real log).
            kLine.any { it.woke } ->
                "Модул на колата отговори на събуждането по K-line, но не и на стандартните OBD2 заявки. Значи колата " +
                    "е отпреди OBD2/EOBD или говори само по протокола на производителя (при по-старите Renault — „ISO8“). " +
                    "Натиснете „Директна връзка (стари коли, K-line)“ по-долу — така се питат модулите поотделно."
            // A real K-line wake-up takes seconds; an instant refusal means the adapter never tried.
            kLine.isNotEmpty() && kLine.all { it.answer == "?" || (it.ms < 900 && it.answer != "OK") } ->
                "Адаптерът отказа опитите по K-line почти мигновено — изглежда в този режим той не поддържа K-line, " +
                    "а по нея говорят колите отпреди CAN (до около 2005–2008 г.). Пратете лога, за да се потвърди."
            else ->
                "Колата не отговори на нито един стандартен OBD2 протокол" + (volts?.let { " (напрежение $it)" } ?: "") + ". " +
                    "Ако запалването е включено, най-вероятно колата е отпреди OBD2: в Европа той е задължителен от 2001 г. " +
                    "за бензиновите и от 2004 г. за дизеловите коли. Опитайте „Директна връзка“ по-долу."
        }
    }

    fun retryVehicle() {
        val s = session ?: return
        if (opJob?.isActive == true || connectJob?.isActive == true) return
        opJob = viewModelScope.launch {
            val before = car?.id
            connectVehicle(s)
            // It is another car than the one shown while nothing answered.
            if (vehicleReady && before != null && car?.id != before) { forgetReadings(); live.reset() }
            resumeLive()
        }
    }

    /** [sameCar]: the car is known already, this only reads it again. */
    private suspend fun loadOverview(s: ObdSession, sameCar: Boolean = false) {
        val voltage = soft { s.batteryVoltage() }
        val report = readVin(s, sameCar)
        val r = soft { s.readiness() }
        overview = overview.copy(voltage = voltage, readiness = r)
        applyVin(report)
        soft { readDistance(s) }
        remindService()
    }

    /**
     * Who the car is. Read again over the same link, silence (the ignition was switched off meanwhile) does
     * not take back the VIN the car gave before.
     */
    private suspend fun readVin(s: ObdSession, sameCar: Boolean): VinReport {
        val now = soft { VinReader(s).read(modules.modules) } ?: VinReport.EMPTY
        return if (sameCar && now.vin == null && overview.vinReport.vin != null) overview.vinReport else now
    }

    private var serviceReminded = false

    /** Once per connection: the service is due soon or overdue. */
    private fun remindService() {
        if (serviceReminded) return
        val st = car?.service?.status() ?: return
        if (st.level != com.odit.obd.garage.ServiceLevel.SOON && st.level != com.odit.obd.garage.ServiceLevel.OVERDUE) return
        serviceReminded = true
        message = "Обслужване: " + serviceLine(st).replaceFirstChar { it.lowercase() }
    }

    // --------------------------------------------------------------- service

    /** Distance the engine control unit counted since the codes were cleared (PID 31), from this connection. */
    var distanceCounter by mutableStateOf<Int?>(null)
        private set

    /** The car reports its odometer itself (PID A6). */
    var carHasOdometer by mutableStateOf(false)
        private set

    /** The car whose service screen is open (the connected one, or one from the garage). */
    var serviceCarId by mutableStateOf<String?>(null)
        private set

    val serviceCar: CarRecord?
        get() = serviceCarId?.let { id -> car?.takeIf { it.id == id } ?: garageCars.firstOrNull { it.id == id } }

    /** True when the service screen shows the car connected now. */
    val serviceCarConnected: Boolean get() = serviceCarId != null && car?.id == serviceCarId && vehicleReady

    /**
     * Reads what the car counts: its odometer (newer cars) or the km since the codes were cleared,
     * which moves on the odometer typed by the user. Standard OBD has no service counter.
     */
    private suspend fun readDistance(s: ObdSession) {
        val supported = s.supportedPids(1)
        val odo = if (0xA6 in supported) soft { s.readPid(0xA6) } else null
        val counter = if (0x31 in supported) soft { s.readPid(0x31) }?.toInt() else null
        carHasOdometer = odo != null && odo > 0
        distanceCounter = counter
        if (carHasOdometer || counter != null) updateCar { it.copy(service = it.service.fromCar(odo, counter)) }
    }

    fun openService(id: String? = car?.id) {
        if (id == null) {
            message = "Първо се свържете с колата или я изберете от гаража."
            return
        }
        serviceCarId = id
        open(Screen.SERVICE)
    }

    /** The garage car whose own screen is open. */
    var openCarId by mutableStateOf<String?>(null)
        private set
    val openCar: CarRecord? get() = openCarId?.let { id -> garageCars.firstOrNull { it.id == id } }

    fun openCar(id: String) {
        openCarId = id
        open(Screen.CAR)
    }

    /** Changes a garage car, also when it is the one connected now. */
    private fun changeCar(id: String, change: (CarRecord) -> CarRecord) {
        if (car?.id == id) {
            updateCar(change)
        } else {
            val c = realGarage.get(id) ?: return
            runCatching { realGarage.save(change(c)) }
            refreshGarage()
        }
    }

    // ------------------------------------------------------------- reminders

    /** Notifications on the phone for the deadlines and the service. */
    var reminders by mutableStateOf(prefs.getBoolean(ReminderJob.PREF_ON, true))
        private set

    fun chooseReminders(on: Boolean) {
        reminders = on
        prefs.edit().putBoolean(ReminderJob.PREF_ON, on).apply()
        scheduleReminders()
    }

    private fun scheduleReminders() {
        val wanted = reminders && garageCars.any { it.deadlines.dates.isNotEmpty() || it.service.isSet }
        ReminderJob.schedule(getApplication(), wanted)
    }

    fun setDeadline(carId: String, kind: DeadlineKind, date: Long?) {
        changeCar(carId) { it.copy(deadlines = it.deadlines.with(kind, date)) }
        scheduleReminders()
    }

    private fun updateService(change: (ServicePlan) -> ServicePlan) {
        val id = serviceCarId ?: return
        changeCar(id) { it.copy(service = change(it.service)) }
        scheduleReminders()
    }

    /** Interval and last service as the user set them. */
    fun saveServiceSettings(intervalKm: Int, intervalMonths: Int, lastKm: Int?, lastDate: Long?) =
        updateService { it.copy(intervalKm = intervalKm, intervalMonths = intervalMonths, lastKm = lastKm, lastDate = lastDate) }

    /** Odometer typed by the user; while connected, the km counter of the engine is the new starting point. */
    fun setOdometer(km: Int) = updateService {
        it.withOdometer(km, OdoSource.USER, counter = if (serviceCarConnected) distanceCounter else null)
    }

    /** What the cluster shows ("SERVICE DUE IN 30 DAYS", or km left). */
    fun setFromCluster(days: Int?, km: Int?) = updateService { p ->
        val now = System.currentTimeMillis()
        p.copy(
            dueDate = days?.let { ServicePlan.addDays(now, it) },
            dueKm = km?.let { k -> p.odoKm?.let { it + k } },
        )
    }

    fun clearClusterValues() = updateService { it.copy(dueDate = null, dueKm = null) }

    fun serviceDone(km: Int?) {
        val counter = if (serviceCarConnected) distanceCounter else null
        updateService { it.done(km, counter) }
        val id = serviceCarId ?: return
        val note = km?.let { "при " + String.format(java.util.Locale("bg"), "%,d", it) + " км" }
        val record = ScanRecord(System.currentTimeMillis(), ScanRecord.SERVICE, emptyList(), note)
        changeCar(id) { it.copy(history = (it.history + record).takeLast(Garage.MAX_HISTORY)) }
        message = "Обслужването е запомнено. Нулирайте и напомнянето на таблото — стъпките са на този екран."
    }

    /** Runs a read that may fail without stopping the caller; a lost connection still propagates. */
    private inline fun <T> soft(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: TransportException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** VIN typed for the car connected now. It is not kept for the adapter: the next car may be another one. */
    private var sessionManualVin: String? = null

    private fun manualVin(): String? = sessionManualVin

    /** The garage entry chosen by hand, and what was in it before (null when it is new). */
    private var picked: Pair<String, CarRecord?>? = null

    /**
     * The VIN given by hand was of another car: that one gets back the protocol and the date it had, and an
     * entry made only by a mistyped number goes away.
     */
    private fun undoPick() {
        val (id, was) = picked ?: return
        picked = null
        val now = garage.get(id) ?: return
        if (was != null) {
            runCatching { garage.save(now.copy(adapter = was.adapter, protocol = was.protocol, lastSeen = was.lastSeen, vinManual = was.vinManual)) }
        } else if (now.untouched) {
            runCatching { garage.delete(id) }
        }
        refreshGarage()
    }

    private fun applyVin(report: VinReport) {
        val manual = manualVin()
        val vin = report.vin ?: manual
        overview = overview.copy(
            vin = vin,
            vinReport = report,
            vinManual = report.vin == null && manual != null,
        )
        attachCar(vin)
        // Chosen by mistake for another car once, it stops counting as "typed" when the car says it itself.
        if (vin != null && car?.vinManual != overview.vinManual) updateCar { it.copy(vinManual = overview.vinManual) }
    }

    /** It is another car than the one shown: forgets who it is, so that the VIN can be given again. */
    fun chooseAnotherCar() {
        if (busy != null) return
        val typed = sessionManualVin != null
        sessionManualVin = null
        undoPick()
        if (vehicleReady) {
            applyVin(overview.vinReport)
            return
        }
        // Not answering: the VIN on screen is of the car before (the adapter was moved), or was given by hand.
        overview = Overview(voltage = overview.voltage)
        car = null
        distanceCounter = null
        carHasOdometer = false
        if (!typed) { forgetReadings(); live.reset() }
        recomputeVehicle()
    }

    /** Finds or creates the garage entry for the connected car and refreshes what is known about it. */
    private fun attachCar(vin: String?) {
        val adapter = if (demo) "demo" else lastDevice?.address
        val id = vin?.let { CarRecord.idForVin(it) } ?: adapter?.let { CarRecord.idForAdapter(it) } ?: return
        // In the demo a car picked from the real garage is copied: the demo never changes the real one.
        val existing = garage.get(id) ?: if (demo) realGarage.get(id) else null
        val record = (existing ?: CarRecord(id, vin, if (vin == null) "Автомобил без VIN" else null, adapter)).copy(
            adapter = adapter,
            protocol = protocol?.code ?: existing?.protocol,
            lastSeen = System.currentTimeMillis(),
        )
        runCatching { garage.save(record) }
        car = record
        recomputeVehicle()
        refreshGarage()
        maybeDecodeOnline(record)
        maybeUpdatePacks()
    }

    private fun recomputeVehicle() {
        vehicle = if (overview.vin == null && car == null) VehicleIdentity.UNKNOWN else decoder.decode(overview.vin, car?.user, car?.online)
        // Selects the manufacturer pack for trouble-code descriptions.
        DtcDatabase.currentMake = vehicle.make?.value
    }

    private fun updateCar(change: (CarRecord) -> CarRecord) {
        val c = car ?: return
        val updated = change(c)
        runCatching { garage.save(updated) }
        car = updated
        refreshGarage()
    }

    private fun addHistory(kind: String, codes: List<String>, note: String? = null) =
        updateCar { it.copy(history = (it.history + ScanRecord(System.currentTimeMillis(), kind, codes, note)).takeLast(Garage.MAX_HISTORY)) }

    fun refreshGarage() {
        garageCars = runCatching { realGarage.all() }.getOrDefault(emptyList())
    }

    /** Reads the garage from the disk again (a test wrote to it). */
    internal fun reloadGarage() {
        garageCars = runCatching { realGarage.reload() }.getOrDefault(emptyList())
    }

    /** Saves the user's corrections (empty fields clear a correction). */
    fun saveUserVehicle(user: UserVehicle) {
        updateCar { it.copy(user = user) }
        recomputeVehicle()
    }

    /** Title and corrections typed for a car in the garage (empty fields clear them). */
    fun editGarageCar(id: String, title: String?, user: UserVehicle) {
        val clean = title?.trim()?.ifBlank { null }
        changeCar(id) { it.copy(title = clean, user = user) }
        if (car?.id == id) recomputeVehicle()
    }

    fun deleteCar(id: String) {
        runCatching { realGarage.delete(id) }
        refreshGarage()
        if (screen == Screen.CAR) back()
    }

    /** Identity of a garage car without connecting (for the garage screen). */
    fun identityOf(c: CarRecord): VehicleIdentity = decoder.decode(c.vin, c.user, c.online)

    /** Returns an error text, or null when the VIN was accepted. */
    fun setManualVin(input: String): String? {
        val vin = input.trim().uppercase().replace(" ", "")
        if (vin.isEmpty()) {
            sessionManualVin = null
            undoPick()
            applyVin(overview.vinReport)
            return null
        }
        if (!VinParser.isValidFormat(vin)) {
            return "VIN трябва да е точно 17 знака: цифри и латински букви без I, O и Q."
        }
        if (vin != sessionManualVin) {
            undoPick()
            val id = CarRecord.idForVin(vin)
            picked = id to garage.get(id)
        }
        sessionManualVin = vin
        val unnamed = car?.takeIf { it.vin == null }?.id
        applyVin(overview.vinReport)
        // The entry "Автомобил без VIN" made while connecting is not needed any more, unless something is kept in it.
        if (unnamed != null && garage.get(unnamed)?.untouched == true) {
            runCatching { garage.delete(unnamed) }
            refreshGarage()
        }
        return null
    }

    /** Checks which commands the adapter knows and whether its K-line is real (see [AdapterCheck]). */
    fun runAdapterCheck() {
        op("Проверка на адаптера…") { s ->
            adapterReport = AdapterCheck(s) { android.os.SystemClock.elapsedRealtime() }.run { step -> work = step }
        }
    }

    /** Text of the raw communication log for sharing. */
    fun exportLog(): String = log.export(
        linkedMapOf(
            "app" to "Check OBD ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "exported" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()),
            "adapter" to listOf(adapterVersion, linkDescription).filter { it.isNotBlank() }.joinToString(" · "),
            "protocol" to (protocol?.let { "${it.code} ${it.title}" } ?: "—"),
            "vin" to (overview.vin ?: "—"),
            "vehicle" to vehicle.shortName.ifBlank { "—" },
            "vin-sources" to overview.vinReport.found.joinToString { "${it.ecu}/${it.method.name}=${it.vin}" }.ifEmpty { "—" },
            "android" to "${android.os.Build.VERSION.RELEASE} (${android.os.Build.MODEL})",
            "adapter-check" to (adapterReport?.summary ?: "—"),
            "connect-attempts" to connectAttempts.joinToString("; ") { "${it.protocol.code}=${it.answer} (${it.ms} ms)" }.ifEmpty { "—" },
        ),
    )

    fun refreshOverview() {
        op("Обновяване…") { s ->
            loadOverview(s, sameCar = true)
            if (overview.readiness == null && !s.awake()) message = ObdSession.CAR_SILENT
        }
    }

    fun disconnect() {
        disconnectInternal()
        conn = ConnState.Idle
        leaveCarScreens()
    }

    /** Without a connection only the connection screen, the garage and the settings have something to show. */
    private fun leaveCarScreens() {
        if (screen in setOf(Screen.GARAGE, Screen.CAR, Screen.SETTINGS, Screen.TERMINAL) || (screen == Screen.SERVICE && serviceCar != null)) return
        trail.clear()
        show(Screen.CONNECT)
    }

    private fun disconnectInternal() {
        connectJob?.cancel()
        connectJob = null
        target = null
        closeLink()
        demo = false
        protocol = null
        vehicleError = null
        connectDiagnosis = null
        connectAttempts = emptyList()
        adapterReport = null
        sessionManualVin = null
        picked = null
        overview = Overview()
        vehicle = VehicleIdentity.UNKNOWN
        car = null
        distanceCounter = null
        carHasOdometer = false
        serviceReminded = false
        onlineBusy = false
        triedOnline.clear()
        forgetReadings()
        live.reset()
    }

    /** Stops what uses the adapter and closes the link. What was read stays. */
    private fun closeLink() {
        opJob?.cancel()
        opJob = null
        batteryJob = null
        live.stop()
        transport?.close()
        transport = null
        session = null
        work = null
    }

    /** Everything read from the car, except who it is. */
    private fun forgetReadings() {
        dtc = DtcUi()
        clearNotice = null
        modules = ModulesUi()
        check = CheckUi()
        battery = null
        readiness = Loadable()
        freeze = Loadable()
        info = Loadable()
    }

    /**
     * The link dropped. With a real adapter the app gets it back by itself (a phone call, a weak signal, the
     * adapter restarting while the engine is cranked), keeping what is on screen; the demo just ends.
     */
    private fun connectionLost(e: Throwable) {
        log.note("връзката прекъсна: ${e.message}")
        val t = target
        if (t == null || !t.reconnects) {
            disconnectInternal()
            conn = ConnState.Failed("Връзката с адаптера прекъсна. Свържете се отново.")
            leaveCarScreens()
            return
        }
        connectJob?.cancel()
        closeLink()
        settleInterrupted()
        conn = ConnState.Reconnecting(1)
        connectJob = viewModelScope.launch {
            val before = car?.id
            val beforeProtocol = protocol
            for (attempt in 1..RECONNECT_TRIES) {
                conn = ConnState.Reconnecting(attempt)
                delay(1_500L * attempt)
                if (openLink(t, 15_000) { } != null) continue
                val s = session ?: continue
                conn = ConnState.Connected
                connectVehicle(s, beforeProtocol)
                // The adapter may have been moved to another car meanwhile: nothing of the old one stays.
                if (car?.id != before) { forgetReadings(); live.reset() }
                if (vehicleReady) {
                    message = "Връзката е възстановена."
                    resumeLive()
                }
                return@launch
            }
            disconnectInternal()
            conn = ConnState.Failed("Връзката с адаптера прекъсна и не се възстанови. Свържете се отново.")
            leaveCarScreens()
        }
    }

    /** An operation was cut in the middle: nothing may stay "loading" forever. */
    private fun settleInterrupted() {
        if (dtc.loading) dtc = dtc.copy(loading = false, error = "Връзката прекъсна по време на четенето.")
        if (modules.scanning) modules = modules.copy(scanning = false, finished = true, error = "Връзката прекъсна по време на търсенето.")
        if (check.running) check = check.copy(step = null, error = "Връзката прекъсна по време на проверката. Пуснете я отново.")
        if (readiness.loading) readiness = Loadable(error = "Връзката прекъсна.")
        if (freeze.loading) freeze = Loadable(error = "Връзката прекъсна.")
        if (info.loading) info = Loadable(error = "Връзката прекъсна.")
        if (screen == Screen.BATTERY) back()
    }

    /** Runs one adapter operation at a time and turns errors into messages. */
    private fun op(label: String, onError: ((String) -> Unit)? = null, block: suspend (ObdSession) -> Unit): Boolean {
        val s = session ?: run { message = "Няма връзка с адаптера."; return false }
        if (opJob?.isActive == true) {
            message = "Изчакайте текущата операция да завърши."
            return false
        }
        opJob = viewModelScope.launch {
            // Right after connecting the app still reads who the car is: two things must never talk to the
            // adapter at once, so this one goes next.
            connectJob?.join()
            if (session !== s) return@launch
            work = label
            try {
                block(s)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TransportException) {
                connectionLost(e)
            } catch (e: Exception) {
                val text = e.message ?: e.javaClass.simpleName
                if (onError != null) onError(text) else message = text
            } finally {
                work = null
            }
        }
        return true
    }

    // ------------------------------------------------------------------ DTCs

    fun readDtcs() {
        clearNotice = null
        dtc = dtc.copy(loading = true, error = null)
        val started = op("Четене на грешките…", onError = { dtc = dtc.copy(loading = false, error = it) }) { s ->
            val stored = s.readDtcs(0x03)
            val pending = s.readDtcs(0x07)
            val permanent = runCatching { s.readDtcs(0x0A) }.getOrDefault(emptyList())
            dtc = DtcUi(loading = false, loaded = true, stored = stored, pending = pending, permanent = permanent)
            addHistory(ScanRecord.OBD, (stored + pending).map { it.dtc.code }.distinct())
        }
        if (!started) dtc = dtc.copy(loading = false)
    }

    fun clearDtcs() {
        op("Изтриване на грешките…") { s ->
            // Compare with what the car reports right now, not with a list that may be old.
            val before = (soft { s.readDtcs(0x03) + s.readDtcs(0x07) } ?: (dtc.stored + dtc.pending)).map { it.dtc.code }.distinct()
            soft { readDistance(s) }
            val result = s.clearDtcs()
            if (result.ok && distanceCounter != null) {
                distanceCounter = 0
                updateCar { it.copy(service = it.service.copy(counterKm = 0)) }
            }
            delay(700) // the control unit needs a moment after clearing
            val stored = s.readDtcs(0x03)
            val pending = s.readDtcs(0x07)
            val permanent = runCatching { s.readDtcs(0x0A) }.getOrDefault(emptyList())
            val after = (stored + pending).map { it.dtc.code }.toSet()
            val back = before.filter { it in after }
            val gone = before.size - back.size
            dtc = DtcUi(loaded = true, stored = stored, pending = pending, permanent = permanent, returned = if (result.ok) back.toSet() else emptySet())
            freeze = Loadable()

            val permanentNote = if (permanent.isNotEmpty()) {
                "Постоянните грешки (${permanent.size}) не се изтриват с уред — изчезват сами, след като колата провери, че проблемът е отстранен."
            } else {
                null
            }
            val notice = when {
                !result.ok -> ClearNotice(false, "Грешките не са изтрити", result.message)
                back.isEmpty() -> ClearNotice(true, clearedText(gone), permanentNote)
                else -> ClearNotice(
                    gone > 0,
                    if (gone > 0) "Изтрити: $gone. Върнаха се веднага: ${back.size}" else if (back.size == 1) "Грешката се върна веднага" else "Грешките се върнаха веднага (${back.size})",
                    listOfNotNull(
                        "${back.joinToString()} — проблемът е налице в момента, затова колата записва грешката отново. Отстранете причината и изтрийте пак.",
                        permanentNote,
                    ).joinToString("\n"),
                )
            }
            clearNotice = notice
            check = CheckUi() // its result speaks of the codes before
            if (result.ok && gone > 0) addHistory(ScanRecord.CLEAR, before.filter { it !in after }, "OBD")

            // The module list (if scanned) shows the same control units: refresh the ones that had codes.
            val stale = modules.modules.filter { it.dtcs.isNotEmpty() && it.type != DiagType.KLINE }
            if (result.ok && stale.isNotEmpty() && s.protocol.isCan) {
                work = "Проверка на модулите…"
                val fresh = soft {
                    ModuleScanner(s).scan(false, brand, { _, _, _ -> }, {}, only = stale.map { ModuleAddress(it.tx, it.rx, it.catalogName) })
                }
                if (fresh != null) {
                    modules = modules.copy(
                        modules = modules.modules.map { old -> fresh.firstOrNull { it.tx == old.tx } ?: old },
                        returned = emptySet(),
                    )
                }
            }
            loadOverview(s, sameCar = true)
            // Cleared from the home screen: show the result where the list is.
            if (screen == Screen.HOME) open(Screen.DTC)
        }
    }

    // ------------------------------------------------------------ full check

    var check by mutableStateOf(CheckUi())
        private set

    /** Battery, engine, readiness and all modules, one after another, with one verdict at the end. */
    fun runCheck() {
        if (check.running) return
        val previous = car?.lastCheck()
        clearNotice = null
        check = CheckUi(step = CheckStep.BATTERY)
        val started = op("Пълна проверка…", onError = { check = check.copy(step = null, error = it) }) { s ->
            try {
                val voltage = s.batteryVoltage()
                val rpm = soft { s.readPid(0x0C) }
                check = check.copy(step = CheckStep.ENGINE)
                var engineError: String? = null
                val engine = try {
                    val stored = s.readDtcs(0x03)
                    val pending = s.readDtcs(0x07)
                    val permanent = soft { s.readDtcs(0x0A) }.orEmpty()
                    dtc = DtcUi(loaded = true, stored = stored, pending = pending, permanent = permanent)
                    stored + pending + permanent
                } catch (e: CancellationException) {
                    throw e
                } catch (e: TransportException) {
                    throw e
                } catch (e: Exception) {
                    engineError = e.message
                    null
                }
                check = check.copy(step = CheckStep.READINESS)
                val ready = soft { s.readiness() }
                if (ready != null) {
                    readiness = Loadable(data = ready)
                    overview = overview.copy(readiness = ready, voltage = voltage ?: overview.voltage)
                }
                check = check.copy(step = CheckStep.MODULES)
                val found = if (s.protocol.isCan) checkModules(s) else null
                val result = HealthResult(
                    time = System.currentTimeMillis(),
                    voltage = voltage,
                    engineRunning = rpm?.let { it > 300 },
                    engine = engine,
                    engineError = engineError,
                    readiness = ready,
                    modules = found,
                    modulesNote = if (found == null) {
                        "Колата не е с CAN шина: останалите модули се търсят отделно от „Всички модули“ (1–2 минути)."
                    } else {
                        null
                    },
                )
                addHistory(
                    ScanRecord.CHECK, result.codes.map { it.displayCode },
                    listOfNotNull(voltage?.let { volts(it) }, found?.let { modulesText(it.size) }).joinToString(", ").ifBlank { null },
                )
                check = CheckUi(result = result, previous = previous)
            } catch (e: CancellationException) {
                if (check.running) check = check.copy(step = null)
                throw e
            }
        }
        if (!started) check = check.copy(step = null)
    }

    /** The quick list, then the modules only a full scan found before. */
    private suspend fun checkModules(s: ObdSession): List<FoundModule> {
        modules = ModulesUi(scanning = true)
        try {
            val scanner = ModuleScanner(s)
            val found = scanner.scan(
                false, brand,
                onProgress = { done, total, label ->
                    modules = modules.copy(done = done, total = total, current = label)
                    check = check.copy(stepProgress = if (total > 0) done.toFloat() / total else 0f, detail = label)
                },
                onFound = { m -> modules = modules.copy(modules = modules.modules + m) },
            )
            val missing = knownModules.filter { k -> k.is29 == s.protocol.is29bit && found.none { it.responseHeader == k.header } }
            val more = if (missing.isEmpty()) emptyList() else scanner.scan(
                false, brand, { _, _, _ -> }, { m -> modules = modules.copy(modules = modules.modules + m) },
                only = missing.map { ModuleAddress(it.tx, it.rx, it.name) },
            )
            val all = found + more.filter { m -> found.none { it.responseHeader == m.responseHeader } }
            modules = modules.copy(scanning = false, finished = true, modules = all)
            updateCar { it.copy(modules = Garage.fromModules(all)) }
            applyVin(VinReader.withModules(overview.vinReport, all))
            return all
        } catch (e: Exception) {
            // A lost link is told apart in [settleInterrupted].
            if (e !is TransportException && modules.scanning) modules = modules.copy(scanning = false, finished = true)
            throw e
        }
    }

    fun stopCheck() {
        if (check.running) opJob?.cancel()
    }

    // ---------------------------------------------------------- battery test

    var battery by mutableStateOf<BatteryRun?>(null)
        private set
    private var batteryJob: Job? = null

    /** Reads the voltage several times a second until the screen is left. */
    private fun startBatteryTest() {
        val run = BatteryRun()
        battery = run
        val started = op("Четене на напрежението…") { s ->
            var n = 0
            val slow = vehicleReady && ObdSession.isKLine(s.protocol)
            while (true) {
                val v = s.batteryVoltage()
                // Now and then the car is asked whether the engine turns: the voltage alone cannot tell an
                // engine without charging from one that did not start. On the K-line that question takes half a
                // second or more, long enough to miss the dip while cranking: ask rarely until it was seen.
                val every = if (slow && run.phase == BatteryTest.Phase.REST && run.results.none { it.cranking }) 40 else 8
                val running = if (++n % every == 0 && vehicleReady) (soft { s.readPid(0x0C) } ?: 0.0) > 300 else null
                if (v != null) run.add(android.os.SystemClock.elapsedRealtime(), v, running)
                delay(if (v == null) 500 else 120)
            }
        }
        if (started) batteryJob = opJob
    }

    fun restartBatteryTest() {
        val old = batteryJob
        viewModelScope.launch {
            old?.cancelAndJoin()
            if (screen == Screen.BATTERY) startBatteryTest()
        }
    }

    private fun stopBatteryTest() {
        batteryJob?.cancel()
        batteryJob = null
    }

    // --------------------------------------------------------------- modules

    /** Modules this car had last time (from the garage). */
    val knownModules: List<SavedModule> get() = car?.modules.orEmpty()

    fun scanModules(full: Boolean, knownOnly: Boolean = false) {
        clearNotice = null
        modules = ModulesUi(scanning = true)
        val only = if (knownOnly) knownModules.map { ModuleAddress(it.tx, it.rx, it.name) } else null
        val started = op(if (full) "Пълно сканиране на модулите…" else "Сканиране на модулите…",
            onError = { modules = modules.copy(scanning = false, error = it) }) { s ->
            try {
                val found = ModuleScanner(s).scan(
                    full, brand, only = only,
                    onProgress = { done, total, label -> modules = modules.copy(done = done, total = total, current = label) },
                    onFound = { m -> modules = modules.copy(modules = modules.modules + m) },
                )
                modules = modules.copy(scanning = false, finished = true, modules = found)
                updateCar { it.copy(modules = Garage.fromModules(found)) }
                addHistory(ScanRecord.MODULES, found.flatMap { m -> m.dtcs.map { it.displayCode } }.distinct(), modulesText(found.size))
                val before = overview.vinReport
                if (before.vin == null && s.protocol.isCan) {
                    // The VIN may only be stored in a module the scan just found.
                    applyVin(soft { VinReader(s).read(found) } ?: VinReader.withModules(before, found))
                } else {
                    applyVin(VinReader.withModules(before, found))
                }
            } catch (e: CancellationException) {
                if (modules.scanning) modules = modules.copy(scanning = false, finished = true)
                throw e
            }
        }
        if (!started) modules = ModulesUi()
    }

    /** EXPERIMENTAL: looks for control units directly on the K-line (old cars, see [KLineDirect]). */
    fun scanKLine() {
        clearNotice = null
        modules = ModulesUi(scanning = true)
        val started = op("Търсене на модули по K-line…", onError = { modules = modules.copy(scanning = false, error = it) }) { s ->
            try {
                val found = KLineDirect(s).scan(
                    ModuleCatalog.kLineTargets(brand),
                    onProgress = { done, total, label -> modules = modules.copy(done = done, total = total, current = label) },
                    onFound = { m -> modules = modules.copy(modules = modules.modules + m) },
                )
                modules = modules.copy(
                    scanning = false, finished = true, modules = found,
                    error = if (found.isEmpty()) {
                        "Нито един модул не отговори по K-line. Проверете дали запалването е включено. Ако е — пратете лога " +
                            "(„Още“ → „Изпрати лога“), за да се види какво отговаря адаптерът."
                    } else {
                        null
                    },
                )
                if (found.isNotEmpty()) {
                    updateCar { it.copy(modules = Garage.fromModules(found)) }
                    addHistory(ScanRecord.MODULES, found.flatMap { m -> m.dtcs.map { it.displayCode } }.distinct(), modulesText(found.size) + ", K-line")
                    applyVin(VinReader.withModules(overview.vinReport, found))
                }
            } catch (e: CancellationException) {
                if (modules.scanning) modules = modules.copy(scanning = false, finished = true)
                throw e
            }
        }
        if (!started) modules = ModulesUi()
    }

    fun stopModuleScan() {
        if (modules.scanning && !check.running) opJob?.cancel()
    }

    fun clearModules(list: List<FoundModule>) {
        op("Изтриване на грешките в модулите…") { s ->
            val (kLine, can) = list.partition { it.type == DiagType.KLINE }
            val list = can + kLine
            val results = (if (can.isEmpty()) emptyList() else ModuleScanner(s).clear(can, brand)) +
                (if (kLine.isEmpty()) emptyList() else KLineDirect(s).clear(kLine))
            var current = modules.modules
            var cleared = 0
            val clearedCodes = mutableListOf<String>()
            val back = mutableListOf<String>()
            val returned = mutableSetOf<String>()
            val failures = mutableListOf<String>()
            for ((i, pair) in results.withIndex()) {
                val (r, again) = pair
                val m = list[i]
                val beforeCodes = m.dtcs.map { it.displayCode }
                val now = when {
                    again != null -> again
                    // Cleared, but the module is still restarting: do not leave the old rows on screen.
                    r.ok -> m.copy(dtcs = emptyList(), readError = "Изтрито. Модулът не отговори при повторната проверка — сканирайте отново след малко.")
                    else -> m
                }
                current = current.map { if (it.tx == m.tx) now else it }
                if (r.ok) {
                    val still = now.dtcs.map { it.displayCode }.filter { it in beforeCodes }
                    cleared += beforeCodes.size - still.size
                    clearedCodes += beforeCodes.filter { it !in still }
                    still.forEach { returned += "${m.tx}:$it"; back += "${m.title}: $it" }
                } else {
                    failures += "${m.title}: ${r.message}"
                }
            }
            modules = modules.copy(modules = current, returned = returned)
            if (clearedCodes.isNotEmpty()) addHistory(ScanRecord.CLEAR, clearedCodes, "модули")

            val details = mutableListOf<String>()
            if (back.isNotEmpty()) {
                details += "Върнаха се веднага (проблемът е налице в момента): " + back.joinToString("; ")
            }
            if (failures.isNotEmpty()) details += failures
            val notice = when {
                details.isEmpty() -> ClearNotice(true, clearedText(cleared))
                cleared > 0 -> ClearNotice(true, "Изтрити: $cleared", details.joinToString("\n"))
                failures.isNotEmpty() && back.isEmpty() -> ClearNotice(false, "Грешките не са изтрити", details.joinToString("\n"))
                else -> ClearNotice(false, if (back.size == 1) "Грешката се върна веднага" else "Грешките се върнаха веднага (${back.size})", details.joinToString("\n"))
            }
            clearNotice = notice
            check = CheckUi() // its result speaks of the codes before

            // The engine list (OBD) and the lamp status are now out of date too.
            dtc = DtcUi()
            freeze = Loadable()
            if (s.vehicleConnected) loadOverview(s, sameCar = true)
        }
    }

    // ------------------------------------------------------------- live data

    val live = LiveData(
        prefs, viewModelScope,
        adapterTaken = { opJob?.isActive == true || connectJob?.isActive == true },
        onLost = { connectionLost(it) },
        clock = { android.os.SystemClock.elapsedRealtime() },
    )

    /** The car started answering while its live data are on screen. */
    private fun resumeLive() {
        if (screen == Screen.LIVE || screen == Screen.CHART) startLive()
    }

    private fun startLive() {
        val s = session ?: return
        if (s.vehicleConnected) live.start(s)
    }

    fun openChart(pid: Int) {
        live.focus = pid
        open(Screen.CHART)
    }

    // --------------------------------------------------------- other screens

    fun loadReadiness() {
        readiness = readiness.copy(loading = true, error = null)
        if (!op("Четене на мониторите…", onError = { readiness = Loadable(error = it) }) { s ->
            val r = s.readiness()
            readiness = when {
                r != null -> Loadable(data = r)
                s.awake() -> Loadable(error = "Автомобилът не върна данни за готовност.")
                else -> Loadable(error = ObdSession.CAR_SILENT)
            }
            if (r != null) overview = overview.copy(readiness = r)
        }) readiness = readiness.copy(loading = false)
    }

    fun loadFreeze() {
        freeze = freeze.copy(loading = true, error = null)
        if (!op("Четене на замразените данни…", onError = { freeze = Loadable(error = it) }) { s ->
            val ff = s.freezeFrame()
            freeze = if (ff == null) {
                Loadable(error = "Няма замразени данни (обикновено се записват само когато има запаметена грешка).")
            } else {
                Loadable(data = ff)
            }
        }) freeze = freeze.copy(loading = false)
    }

    fun loadInfo() {
        info = info.copy(loading = true, error = null)
        if (!op("Четене на информацията…", onError = { info = Loadable(error = it) }) { s ->
            applyVin(readVin(s, sameCar = true))
            val voltage = s.batteryVoltage()
            if (voltage != null) overview = overview.copy(voltage = voltage)
            info = Loadable(data = InfoData(overview.vin, s.identities()))
        }) info = info.copy(loading = false)
    }

    // ---------------------------------------------------------------- terminal

    fun sendRaw(command: String) {
        val cmd = command.trim()
        if (cmd.isEmpty()) return
        op("Изпращане…") { s ->
            s.elm.send(cmd, 10_000)
            if (cmd.startsWith("AT", ignoreCase = true)) s.adapterDirty = true
        }
    }

    // ------------------------------------------------------------------ report

    fun report(): Report {
        val c = car
        val svc = c?.service
        val lines = buildList {
            if (svc?.isSet == true) add("Обслужване" to serviceLine(svc.status()))
            for (d in c?.deadlines?.all().orEmpty()) add(d.kind.title to "${day(d.date)} (${daysLeftText(d.daysLeft)})")
        }
        return Report.of(
            Report.Companion.Input(
                car = carTitle(c, vehicle) ?: vehicle.shortName.ifBlank { "Автомобил" },
                time = System.currentTimeMillis(),
                vin = overview.vin,
                protocol = protocol?.title,
                adapter = listOf(adapterVersion, linkDescription).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
                odometer = svc?.odoKm?.let { km(it) },
                check = check.result,
                engine = if (dtc.loaded) dtc.stored + dtc.pending + dtc.permanent else null,
                modules = modules.modules,
                readiness = overview.readiness,
                voltage = overview.voltage,
                service = lines,
            ),
        )
    }

    /** The recorded live data as a table, or null when nothing was recorded. */
    fun finishRecording(): String? = live.stopRecording()?.csv()

    init {
        viewModelScope.launch {
            reloadPacks()
            refreshGarage()
            maybeUpdatePacks()
            updates.checkOnStart()
            scheduleReminders()
        }
    }

    override fun onCleared() {
        onlineScope.cancel()
        stopScan()
        disconnectInternal()
        super.onCleared()
    }

    companion object {
        /** Screens of the bottom bar. */
        val TABS = setOf(Screen.CONNECT, Screen.HOME, Screen.CHECK, Screen.LIVE, Screen.GARAGE, Screen.SETTINGS)
        private const val RECONNECT_TRIES = 4
    }
}
