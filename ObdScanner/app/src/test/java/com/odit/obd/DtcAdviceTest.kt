package com.odit.obd

import com.odit.obd.obd.Dtc
import com.odit.obd.obd.DtcAdvisor
import com.odit.obd.obd.DtcDatabase
import com.odit.obd.obd.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DtcAdviceTest {

    private fun severity(code: String) = DtcAdvisor.severityOf(Dtc(code))

    @Test
    fun urgentCodesAreMarkedAsSuch() {
        assertEquals(Severity.STOP, severity("P0217")) // overheating
        assertEquals(Severity.STOP, severity("P0524")) // oil pressure too low
        assertEquals(Severity.HIGH, severity("P0301")) // misfire
        assertEquals(Severity.HIGH, severity("P0335")) // crankshaft sensor
        assertEquals(Severity.MEDIUM, severity("P0420"))
        assertEquals(Severity.LOW, severity("P0455")) // fuel cap
        assertEquals(Severity.LOW, severity("P0380")) // glow plugs (the Clio IV of the logs)
    }

    /** Ranges overlap: the group must fit what the code says. */
    @Test
    fun theAdviceFitsTheCode() {
        fun causes(code: String) = DtcAdvisor.adviceFor(code)!!.causes.joinToString()
        assertTrue(causes("P0033").contains("турбо"))
        assertTrue(causes("P0046").contains("турбо"))
        assertTrue(causes("P0031").contains("ламбда сонда"))
        assertTrue(causes("P0243").contains("турбо"))
        assertTrue(causes("P0193").contains("горивен филтър"))
        assertTrue(causes("P0703").contains("спирачката"))
        assertTrue(causes("P0715").contains("кутията"))
        assertTrue(causes("P20EE").contains("AdBlue"))
        assertTrue(causes("U0121").contains("акумулатор"))
        assertTrue(DtcAdvisor.adviceFor("B0012")!!.drive.contains("възглавници"))
        // Intake manifold codes are not AdBlue ones.
        assertNull(DtcAdvisor.adviceFor("P2070"))
        assertNull(DtcAdvisor.adviceFor("P2015"))
    }

    /** A manufacturer's code means different things in different makes: no advice is invented for it. */
    @Test
    fun manufacturerCodesGetNoAdvice() {
        for (code in listOf("P1570", "P3006", "B1001", "C1234", "U1123")) assertNull(code, DtcAdvisor.adviceFor(code))
        assertNull(DtcAdvisor.adviceFor(Dtc("01314", raw = true, vagNumber = 1314)))
        assertEquals(Severity.UNKNOWN, severity("P1570"))
        assertNull(DtcAdvisor.adviceFor("???"))
    }

    @Test
    fun everyAdviceIsComplete() {
        var n = 0
        for (i in 0x0000..0x2FFF) {
            val code = "P%04X".format(i)
            val a = DtcAdvisor.adviceFor(code) ?: continue
            n++
            assertTrue(code, a.drive.isNotBlank() && a.causes.isNotEmpty() && a.checks.isNotEmpty())
        }
        assertTrue(n > 400)
        // The common codes the app describes have advice too.
        for (code in listOf("P0101", "P0113", "P0128", "P0135", "P0171", "P0299", "P0325", "P0341", "P0401", "P0442", "P0505", "P0562", "P2002", "P2463")) {
            assertNotNull(code, DtcAdvisor.adviceFor(code))
            assertTrue(code, DtcDatabase.isKnown(code))
        }
    }
}
