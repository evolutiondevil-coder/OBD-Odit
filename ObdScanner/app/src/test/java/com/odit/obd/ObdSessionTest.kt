package com.odit.obd

import com.odit.obd.elm.CommLog
import com.odit.obd.elm.Elm327
import com.odit.obd.elm.ObdProtocol
import com.odit.obd.elm.ResponseParser
import com.odit.obd.obd.Brand
import com.odit.obd.obd.Dtc
import com.odit.obd.obd.DtcDatabase
import com.odit.obd.obd.DtcKind
import com.odit.obd.obd.LiveReader
import com.odit.obd.obd.ObdSession
import com.odit.obd.obd.Pids
import com.odit.obd.obd.Readiness
import com.odit.obd.sim.SimulatedElm
import com.odit.obd.uds.DiagType
import com.odit.obd.uds.ModuleCatalog
import com.odit.obd.uds.ModuleScanner
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdSessionTest {

    private fun session(protocol: Char = '6'): Pair<ObdSession, SimulatedElm> {
        val sim = SimulatedElm(protocol)
        val log = CommLog()
        return ObdSession(Elm327(sim, log), log) to sim
    }

    private fun connected(protocol: Char = '6'): Pair<ObdSession, SimulatedElm> = runBlocking {
        val (s, sim) = session(protocol)
        s.initAdapter()
        s.connectVehicle(null) {}
        s to sim
    }

    @Test
    fun dtcEncodingRoundTrip() {
        for (code in listOf("P0301", "C0035", "B1001", "U0121", "P2BAD", "P0000")) {
            val (a, b) = Dtc.encode(code)
            assertEquals(code, Dtc.decode(a, b))
        }
        assertEquals("P0133", Dtc.decode(0x01, 0x33))
        assertEquals("U0100", Dtc.decode(0xC1, 0x00))
    }

    @Test
    fun cleanRemovesEchoPromptAndSearching() {
        val raw = "0100\rSEARCHING...\r7E8 06 41 00 BE 3F A8 13\r\r>"
        assertEquals(listOf("7E8 06 41 00 BE 3F A8 13"), Elm327.clean(raw, "0100"))
        val kline = "BUS INIT: ...OK\r48 6B 10 41 00 BE 3F A8 13 C4\r\r>"
        assertEquals(listOf("48 6B 10 41 00 BE 3F A8 13 C4"), Elm327.clean(kline, "0100"))
    }

    @Test
    fun parsesMultiFrameCanPerEcu() {
        val lines = listOf(
            "7E8 10 14 49 02 01 57 56 57",
            "7E9 03 7F 09 11 AA AA AA AA",
            "7E8 21 5A 5A 5A 31 4B 5A 38",
            "7E8 22 57 31 32 33 34 35 36",
        )
        val msgs = ResponseParser.parse(lines, ObdProtocol.CAN_11_500)
        val vinMsg = msgs.first { it.header == "7E8" }
        assertTrue(vinMsg.complete)
        assertEquals(20, vinMsg.data.size)
        assertEquals("WVWZZZ1KZ8W123456", vinMsg.data.drop(3).joinToString("") { it.toChar().toString() })
        val neg = msgs.first { it.header == "7E9" }
        assertEquals(listOf(0x7F, 0x09, 0x11), neg.data.toList())
    }

    @Test
    fun parsesWithoutSpacesAnd29Bit() {
        val msgs = ResponseParser.parse(listOf("18DAF110" + "0641000000000000"), ObdProtocol.CAN_29_500)
        assertEquals(1, msgs.size)
        assertEquals("18DAF110", msgs[0].header)
        assertEquals(listOf(0x41, 0x00, 0x00, 0x00, 0x00, 0x00), msgs[0].data.toList())
    }

    @Test
    fun connectsAndDetectsCan() {
        val (s, _) = connected()
        assertEquals(ObdProtocol.CAN_11_500, s.protocol)
        assertTrue(s.vehicleConnected)
        assertTrue(s.adapterVersion.contains("ELM327"))
    }

    @Test
    fun preferredProtocolFallsBackToAuto() = runBlocking {
        val (s, _) = session()
        s.initAdapter()
        val p = s.connectVehicle(ObdProtocol.KWP_FAST) {}
        assertEquals(ObdProtocol.CAN_11_500, p)
    }

    /**
     * Real logs (2.1): the adapter was last used on a Clio IV (CAN), then on a Golf IV (ISO 9141). The
     * Golf was tried only after the slow automatic search and failed. The protocols of the other cars
     * seen with the adapter now come right after the quick CAN checks.
     */
    @Test
    fun otherCarsOfTheAdapterAreTriedBeforeTheAutomaticSearch() = runBlocking {
        val sim = SimulatedElm('3', 20, com.odit.obd.sim.DemoScenario.NORMAL, false, 0.05)
        val log = CommLog()
        val s = ObdSession(Elm327(sim, log), log).also { it.timeScale = 0.05 }
        s.initAdapter()
        val p = s.connectVehicle(ObdProtocol.CAN_11_500, listOf(ObdProtocol.ISO_9141)) {}
        assertEquals(ObdProtocol.ISO_9141, p)
        assertTrue(s.attempts.none { it.protocol == ObdProtocol.AUTO })
        assertEquals(ObdProtocol.ISO_9141, s.attempts.last().protocol)
    }

    @Test
    fun readsStoredPendingPermanentFromAllEcus() = runBlocking {
        val (s, _) = connected()
        val stored = s.readDtcs(0x03)
        assertEquals(
            setOf("7E8" to "P0301", "7E8" to "P0171", "7E9" to "P0741"),
            stored.map { it.ecu to it.dtc.code }.toSet(),
        )
        assertEquals(listOf("P0420"), s.readDtcs(0x07).map { it.dtc.code })
        val perm = s.readDtcs(0x0A)
        assertEquals(listOf("P0301"), perm.map { it.dtc.code })
        assertEquals(DtcKind.PERMANENT, perm[0].dtc.kind)
    }

    @Test
    fun clearsCodes() = runBlocking {
        val (s, _) = connected()
        assertTrue(s.clearDtcs().ok)
        assertTrue(s.readDtcs(0x03).isEmpty())
        val r = s.readiness()!!
        assertFalse(r.milOn)
        assertEquals(0, r.dtcCount)
    }

    @Test
    fun legacyKLineDtcs() = runBlocking {
        val (s, _) = connected('3')
        assertEquals(ObdProtocol.ISO_9141, s.protocol)
        val stored = s.readDtcs(0x03)
        assertEquals(setOf("P0301", "P0171", "P0741"), stored.map { it.dtc.code }.toSet())
        assertEquals(setOf("10", "18"), stored.map { it.ecu }.toSet())
    }

    @Test
    fun readsVinAndIdentity() = runBlocking {
        val (s, sim) = connected()
        assertEquals(sim.vin, s.readVin())
        val ids = s.identities()
        assertEquals("ECM-EngineControl", ids.first { it.ecu == "7E8" }.name)
    }

    @Test
    fun liveDataAndReadiness() = runBlocking {
        val (s, _) = connected()
        val supported = s.supportedPids()
        assertTrue(0x0C in supported && 0x42 in supported && 0x5C in supported)
        val rpm = s.readPid(0x0C)!!
        assertTrue(rpm in 700.0..900.0)
        assertEquals(88.0, s.readPid(0x05)!!, 0.01)
        assertEquals(14.19, s.readPid(0x42)!!, 0.01)
        val r = s.readiness()!!
        assertTrue(r.milOn)
        assertEquals(2, r.dtcCount)
        assertFalse(r.diesel)
        assertTrue(r.monitors.any { it.name.contains("Катализатор") })
        assertEquals(listOf("Изпарения (EVAP)"), r.incomplete.map { it.name })
        assertNotNull(s.batteryVoltage())
    }

    @Test
    fun freezeFrame() = runBlocking {
        val (s, _) = connected()
        val ff = s.freezeFrame()!!
        assertEquals("P0301", ff.dtc)
        assertTrue(ff.values.any { it.first.pid == 0x0C && it.second == "1000 об/мин" })
    }

    @Test
    fun moduleScanFindsAllModules() = runBlocking {
        val (s, _) = connected()
        s.readVin()
        val found = ModuleScanner(s).scan(full = false, brand = Brand.VAG, onProgress = { _, _, _ -> }, onFound = {})
        val byTx = found.associateBy { it.tx }
        assertEquals(setOf(0x7E0, 0x7E1, 0x713, 0x715, 0x714, 0x70E, 0x710), byTx.keys)
        assertEquals("ABS / ESP (спирачки)", byTx[0x713]!!.title)
        assertEquals("C0035-29", byTx[0x713]!!.dtcs.single().displayCode)
        assertEquals("невалиден сигнал", byTx[0x713]!!.dtcs.single().ftbDescription)
        // U0155 has only "not completed" bits and must not be reported.
        assertEquals(listOf("U0121"), byTx[0x714]!!.dtcs.map { it.code })
        assertEquals(DtcKind.HISTORY, byTx[0x714]!!.dtcs.single().kind)
        assertEquals(DiagType.KWP, byTx[0x710]!!.type)
        assertEquals("ESP MK100", byTx[0x713]!!.identification)
        assertTrue(byTx[0x70E]!!.dtcs.isEmpty())
        // Back to normal OBD afterwards.
        assertEquals(3, s.readDtcs(0x03).size)
    }

    /**
     * Real Clio IV log: modules that answer at "request + 0x20" (Renault) or "+ 0x6A" (VW) sent only the
     * first frame of a long list, because the adapter's automatic flow control went to "reply - 8".
     * Flow control is now set to each module's request id, so the full list comes at the first try.
     */
    @Test
    fun longModuleAnswersComeAtTheFirstTry() = runBlocking {
        val log = CommLog()
        val s = ObdSession(Elm327(SimulatedElm('6'), log), log)
        s.initAdapter()
        s.connectVehicle(null) {}
        val found = ModuleScanner(s).scan(false, Brand.VAG, { _, _, _ -> }, {})
        // The cluster (0x714 -> 0x77E) has two codes: 11 bytes, more than one CAN frame.
        val kombi = found.first { it.tx == 0x714 }
        assertNull(kombi.readError)
        assertEquals("KOMBI", kombi.identification)
        val sent = log.entries().filter { it.dir == CommLog.Dir.TX }.map { it.text }
        assertTrue(sent.contains("ATFCSH714"))
        assertEquals(ModuleCatalog.quickList(Brand.VAG).size, sent.count { it == "1902FF" })
    }

    /**
     * Real Clio IV log (1.7): the engine needs ~400 ms for its code list, so its answer arrived while
     * 7E1 was asked, flow control went to 7E1 and only the first frame came. The late answer is
     * recognised and the engine asked again with time to answer: its whole list is read.
     */
    @Test
    fun slowEngineIsAskedAgain() = runBlocking {
        val log = CommLog()
        val s = ObdSession(Elm327(SimulatedElm(carProtocol = '6', slowEngine = true), log), log)
        s.initAdapter()
        s.connectVehicle(null) {}
        val found = ModuleScanner(s).scan(false, Brand.VAG, { _, _, _ -> }, {})
        val engine = found.single { it.responseHeader == "7E8" }
        assertEquals(0x7E0, engine.tx)
        assertNull(engine.readError)
        assertEquals(setOf("P0301", "P0171"), engine.dtcs.map { it.code }.toSet())
        // The gearbox at 7E1, asked while the late answer came, is still found on its own.
        assertTrue(found.any { it.responseHeader == "7E9" && it.dtcs.single().code == "P0741" })
        assertTrue(log.entries().any { it.dir == CommLog.Dir.NOTE && it.text.contains("отговори късно") })
    }

    @Test
    fun moduleClearUsesExtendedSessionWhenNeeded() = runBlocking {
        val (s, _) = connected()
        val scanner = ModuleScanner(s)
        val found = scanner.scan(false, Brand.VAG, { _, _, _ -> }, {})
        val airbag = found.first { it.tx == 0x715 }
        val (result, again) = scanner.clear(listOf(airbag), Brand.VAG).single()
        assertTrue(result.message, result.ok)
        assertTrue(again!!.dtcs.isEmpty())
    }

    @Test
    fun fullScanIgnoresEmptyAddresses() = runBlocking {
        val (s, _) = connected()
        val found = ModuleScanner(s).scan(full = true, brand = Brand.OTHER, onProgress = { _, _, _ -> }, onFound = {})
        assertEquals(7, found.size)
        assertNull(found.first { it.tx == 0x713 }.catalogName)
    }

    @Test
    fun descriptions() {
        assertEquals("Прекъсване (misfire) в цилиндър 1", DtcDatabase.describe("P0301"))
        assertTrue(DtcDatabase.describe("P0135").contains("банк 1, сонда 1"))
        assertTrue(DtcDatabase.describe("P1234").startsWith("Код на производителя"))
        assertTrue(DtcDatabase.describe("U0121").contains("ABS"))
        assertEquals("1000 об/мин", Pids.all.getValue(0x0C).formatRaw(intArrayOf(0x0F, 0xA0)))
    }

    @Test
    fun readinessDiesel() {
        val r = Readiness.decode(0x00, 0x0F, 0x48, 0x40)
        assertTrue(r.diesel)
        assertEquals(listOf("Филтър за твърди частици (DPF)"), r.incomplete.map { it.name })
    }

    // ------------------------------------------------------------- answers that must not be misread

    @Test
    fun answersWithoutAddressesAreRecognised() {
        fun missing(cmd: String, vararg lines: String) = ResponseParser.headersMissing(cmd, lines.toList())
        assertTrue(missing("0101", "41 01 00 07 E5 E5"))
        assertTrue(missing("1089", "7F 10 12"))
        assertTrue(missing("03", "43 01 03 01"))
        assertTrue(missing("0902", "014", "0: 49 02 01 57 56 57", "1: 5A 5A 5A"))
        // Normal answers of every protocol.
        assertFalse(missing("0101", "48 6B 10 41 01 00 07 E5 E5 D6"))
        assertFalse(missing("0100", "41 6B 10 41 00 BE 3E A8 11 B2"))
        assertFalse(missing("1089", "83 F1 17 7F 10 12 2C"))
        assertFalse(missing("0100", "7E8 06 41 00 98 3B A0 11 AA"))
        assertFalse(missing("03", "18DAF110 02 43 00 55 55 55 55 55"))
        assertFalse(missing("03", "NO DATA"))
        assertFalse(missing("ATRV", "12.6V"))
    }

    /** A transport whose answers the test sends by hand. */
    private class ManualTransport : com.odit.obd.bt.ObdTransport {
        val written = mutableListOf<String>()
        private val channel = kotlinx.coroutines.channels.Channel<ByteArray>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        override val description = "manual"
        override val incoming get() = channel
        override suspend fun connect() {}
        override suspend fun write(data: ByteArray) { written += String(data) }
        fun answer(text: String) { channel.trySend(text.toByteArray()) }
        override fun close() { channel.close() }
    }

    /**
     * Leaving live data in the middle of a read and opening "Грешки": the late answer to 010C must not be
     * taken for the answer to 03 (it has no codes in it, so it looked like "no faults").
     */
    @Test
    fun lateAnswerOfAnAbandonedCommandIsNotTakenForTheNextOne() = runBlocking {
        val t = ManualTransport()
        val elm = Elm327(t, CommLog())
        val live = launch { elm.send("010C") }
        while (t.written.isEmpty()) yield()
        live.cancelAndJoin()

        val codes = async { elm.send("03") }
        repeat(20) { yield() }
        // The answer to 010C comes only now, whatever has been written meanwhile.
        t.answer("7E8 04 41 0C 00 00 AA AA AA \r\r>")
        while (t.written.last() != "03\r") yield()
        repeat(20) { yield() }
        t.answer("7E8 04 43 01 03 01 AA AA AA \r\r>")
        assertEquals(listOf("7E8 04 43 01 03 01 AA AA AA"), codes.await())
    }

    /** Nobody answers "03": that is not "no trouble codes". */
    @Test
    fun silenceIsNotReportedAsNoFaults() = runBlocking {
        val log = """
            # odit-log 1
            00:00:00.000 > ATSP6
            00:00:00.010 < OK\r\r>
            00:00:00.020 > 0100
            00:00:00.030 < 7E8 06 41 00 98 3B A0 11 AA \r\r>
            00:00:00.040 > 03
            00:00:00.050 < NO DATA\r\r>
            00:00:00.060 > 03
            00:00:00.070 < NO DATA\r\r>
            00:00:00.080 > 0101
            00:00:00.090 < 7E8 06 41 01 81 07 E5 E5 AA \r\r>
        """.trimIndent()
        val l = CommLog()
        val s = ObdSession(Elm327(com.odit.obd.sim.ReplayTransport(log), l), l).also { it.timeScale = 0.01 }
        s.connectVehicle(ObdProtocol.CAN_11_500) {}
        val e = runCatching { s.readDtcs(0x03) }.exceptionOrNull()
        assertTrue(e is java.io.IOException)
        assertTrue(e!!.message!!.contains("не отговори"))
    }

    // ------------------------------------------------------------------ fast live data

    private fun liveOn(sim: SimulatedElm): Pair<ObdSession, SimulatedElm> = runBlocking {
        val log = CommLog()
        val s = ObdSession(Elm327(sim, log), log)
        s.initAdapter()
        s.connectVehicle(null) {}
        sim.requests.clear()
        s to sim
    }

    private suspend fun readAll(r: LiveReader, pids: List<Int>): Map<Int, Double?> {
        val out = LinkedHashMap<Int, Double?>()
        r.read(pids) { pid, data -> out[pid] = data?.let { Pids.all[pid]!!.decode(it) } }
        return out
    }

    @Test
    fun liveValuesAreAskedTogetherOnCan() = runBlocking {
        val (s, sim) = liveOn(SimulatedElm('6'))
        val reader = LiveReader(s)
        val pids = listOf(0x0D, 0x05, 0x04, 0x11, 0x0F, 0x42, 0x0B, 0x2F)
        val v = readAll(reader, pids)
        assertEquals(pids.toSet(), v.keys)
        assertEquals(88.0, v[0x05]!!, 0.01)
        assertEquals(14.19, v[0x42]!!, 0.01)
        // Eight values in two requests instead of eight.
        assertEquals(listOf("010D0504110F42", "010B2F"), sim.requests)
        // The trouble codes read right after get the usual waiting time back.
        assertEquals(2, s.readDtcs(0x03).count { it.ecu == "7E8" })
    }

    @Test
    fun liveValuesFallBackWhenTheCarTakesOnlyOneAtATime() = runBlocking {
        val (s, sim) = liveOn(SimulatedElm('6', jointRequests = false, answerCount = false))
        val reader = LiveReader(s)
        val v = readAll(reader, listOf(0x05, 0x04))
        assertEquals(88.0, v[0x05]!!, 0.01)
        assertEquals(33.3, v[0x04]!!, 0.1)
        sim.requests.clear()
        readAll(reader, listOf(0x05, 0x04))
        assertEquals(listOf("0105", "0104"), sim.requests)
    }

    /**
     * Ignition switched off while live data runs (real Clio IV log): that is not a car without joint
     * requests. The round stops at once, and when the car is back the fast way goes on.
     */
    @Test
    fun ignitionOffIsNotTakenForAnUnsupportedRequest() = runBlocking {
        for (protocol in listOf('6', '3')) {
            val (s, sim) = liveOn(SimulatedElm(protocol))
            val reader = LiveReader(s)
            val pids = listOf(0x0C, 0x0D, 0x05, 0x04, 0x11, 0x0F, 0x42, 0x0B)
            readAll(reader, pids)
            sim.requests.clear()
            readAll(reader, pids)
            val usual = sim.requests.toList()

            sim.ignition = false
            sim.requests.clear()
            assertFalse(reader.read(pids) { _, _ -> })
            assertTrue("$protocol: ${sim.requests}", sim.requests.size <= 5)
            assertFalse(reader.awake())

            sim.ignition = true
            assertTrue(reader.awake())
            sim.requests.clear()
            assertTrue(reader.read(pids) { _, _ -> })
            assertEquals(usual, sim.requests)
        }
    }

    /** A value the car lacks is asked about once ("is the car there?"), not in every round. */
    @Test
    fun missingValueDoesNotSlowTheOthersDown() = runBlocking {
        val (s, sim) = liveOn(SimulatedElm('6'))
        val reader = LiveReader(s)
        val pids = listOf(0x0C, 0x05, 0x5E) // 5E: fuel rate, which this car does not have
        assertNull(readAll(reader, pids)[0x5E])
        sim.requests.clear()
        val v = readAll(reader, pids)
        assertEquals(88.0, v[0x05]!!, 0.01)
        assertTrue(sim.requests.none { it == "0100" })
    }

    /** "02 02 -> 00 00" means that nothing is stored: no point in asking for the other values. */
    @Test
    fun withoutAFreezeFrameNothingMoreIsAsked() = runBlocking {
        val (s, sim) = connected()
        sim.engineStored.clear()
        sim.requests.clear()
        assertNull(s.freezeFrame())
        assertEquals(listOf("020000", "020200"), sim.requests)
    }

    @Test
    fun silentCarIsNotACarWithoutFreezeFrame() = runBlocking {
        val (s, sim) = connected()
        sim.ignition = false
        val e = runCatching { s.freezeFrame() }.exceptionOrNull()
        assertEquals(ObdSession.CAR_SILENT, e?.message)
        sim.ignition = true
        assertNotNull(s.freezeFrame())
    }

    /** Real Golf IV log: the first live value after a module scan needs a new wake-up, about 5 s. */
    @Test
    fun liveValueOnKLineWaitsForANewWakeUp() = kotlinx.coroutines.test.runTest {
        val t = ManualTransport()
        val s = ObdSession(Elm327(t, CommLog()), CommLog())
        val answers = launch {
            var seen = 0
            while (true) {
                if (t.written.size > seen) {
                    val cmd = t.written[seen++].trim()
                    when {
                        cmd == "010C" -> { delay(5_000); t.answer("BUS INIT: OK\r48 6B 10 41 0C 0B B8 13 \r\r>") }
                        cmd == "0100" && t.written.none { it.startsWith("ATSP3") } -> t.answer("UNABLE TO CONNECT\r\r>")
                        cmd == "0100" -> t.answer("48 6B 10 41 00 BE 3E B8 11 FA \r\r>")
                        else -> t.answer("OK\r\r>")
                    }
                }
                delay(5)
            }
        }
        s.connectVehicle(ObdProtocol.ISO_9141) {}
        assertEquals(750.0, s.readPid(0x0C)!!, 0.1)
        assertEquals(1, s.liveRequest("010C").positive(0x01).size)
        answers.cancelAndJoin()
    }

    @Test
    fun liveValuesOnKLineSayHowManyAnswersToExpect() = runBlocking {
        val (s, sim) = liveOn(SimulatedElm('3'))
        val reader = LiveReader(s)
        assertEquals(88.0, readAll(reader, listOf(0x05))[0x05]!!, 0.01)
        assertTrue(sim.requests.any { it.startsWith("0105") && it.length == 5 })
    }

    @Test
    fun jointAnswerThatDoesNotFitIsRejected() {
        val ok = LiveReader.split(intArrayOf(0x41, 0x0C, 0x0F, 0xA0, 0x0D, 0x00, 0x05, 0x7B), listOf(0x0C, 0x0D, 0x05))!!
        assertEquals(1000.0, Pids.all[0x0C]!!.decode(ok[0x0C]!!)!!, 0.01)
        assertNull(LiveReader.split(intArrayOf(0x41, 0x0C, 0x0F), listOf(0x0C)))
        assertNull(LiveReader.split(intArrayOf(0x41, 0x0D, 0x00), listOf(0x0C)))
    }
}
