package com.odit.obd

import com.odit.obd.garage.CarRecord
import com.odit.obd.garage.Garage
import com.odit.obd.garage.OdoSource
import com.odit.obd.garage.ResetGuide
import com.odit.obd.garage.ServiceLevel
import com.odit.obd.garage.ServicePlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class ServiceTest {
    private val now = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 27, 10, 0, 0) }.timeInMillis

    @Test
    fun notSetUntilThereIsSomethingToCountFrom() {
        assertEquals(ServiceLevel.NOT_SET, ServicePlan().status(now).level)
        assertEquals(ServiceLevel.NOT_SET, ServicePlan(odoKm = 100_000).status(now).level)
    }

    @Test
    fun dueByKmOrByTimeWhicheverComesFirst() {
        val lastDate = ServicePlan.addMonths(now, -6)
        val p = ServicePlan(intervalKm = 15_000, intervalMonths = 12, lastKm = 100_000, lastDate = lastDate, odoKm = 110_000)
        val st = p.status(now)
        assertEquals(ServiceLevel.OK, st.level)
        assertEquals(5_000, st.kmLeft)
        assertEquals(ServicePlan.daysBetween(now, ServicePlan.addMonths(lastDate, 12)), st.daysLeft)

        assertEquals(ServiceLevel.SOON, p.copy(odoKm = 114_200).status(now).level)
        assertEquals(ServiceLevel.OVERDUE, p.copy(odoKm = 115_300).status(now).level)
        // Few km, but the year is over.
        assertEquals(ServiceLevel.OVERDUE, p.copy(lastDate = ServicePlan.addMonths(now, -13)).status(now).level)
    }

    @Test
    fun theClusterMessageWins() {
        // The Clio IV photo: "SERVICE DUE IN 30 DAYS".
        val p = ServicePlan(lastKm = 100_000, lastDate = ServicePlan.addMonths(now, -2), odoKm = 104_000)
            .copy(dueDate = ServicePlan.addDays(now, 30))
        val st = p.status(now)
        assertEquals(30, st.daysLeft)
        assertEquals(ServiceLevel.SOON, st.level)
        // Done: the cluster message no longer applies, the next one counts from today.
        val done = p.done(104_500, null, now)
        assertNull(done.dueDate)
        assertEquals(119_500, done.nextKm)
        assertEquals(ServiceLevel.OK, done.status(now).level)
        assertEquals(104_500, done.odoKm)
        assertNull(done.counterKm)
    }

    @Test
    fun aServiceDoneDoesNotCountTheSameKmTwice() {
        val p = ServicePlan().withOdometer(120_000, OdoSource.USER, now, counter = 1_000)
        // Typed while connected: the engine counter now is the new starting point.
        val done = p.done(120_400, counter = 1_400, now = now)
        assertEquals(120_400, done.odoKm)
        assertEquals(120_500, done.fromCar(null, 1_500, now).odoKm)
        // Typed away from the car: the next connection only takes a starting point.
        val away = p.done(120_400, counter = null, now = now)
        assertEquals(120_400, away.fromCar(null, 1_500, now).odoKm)
        assertEquals(120_500, away.fromCar(null, 1_500, now).fromCar(null, 1_600, now).odoKm)
    }

    @Test
    fun theOdometerMovesOnWithTheEngineCounter() {
        var p = ServicePlan().withOdometer(120_000, OdoSource.USER, now, counter = 1_000)
        p = p.fromCar(odometer = null, counter = 1_350, now = now)
        assertEquals(120_350, p.odoKm)
        assertEquals(OdoSource.ESTIMATE, p.odoSource)
        // Codes cleared by another tool: the counter starts again, only a new baseline.
        p = p.fromCar(odometer = null, counter = 20, now = now)
        assertEquals(120_350, p.odoKm)
        assertEquals(20, p.counterKm)
        p = p.fromCar(odometer = null, counter = 120, now = now)
        assertEquals(120_450, p.odoKm)
        // A car that reports its odometer is taken as it is.
        p = p.fromCar(odometer = 121_000.4, counter = 130, now = now)
        assertEquals(121_000, p.odoKm)
        assertEquals(OdoSource.CAR, p.odoSource)
        // Without a typed odometer the counter is only remembered.
        val q = ServicePlan().fromCar(null, 500, now)
        assertNull(q.odoKm)
        assertEquals(500, q.counterKm)
    }

    @Test
    fun keptInTheGarage() {
        val p = ServicePlan(20_000, 24, 90_000, now, null, ServicePlan.addDays(now, 30), 99_000, now, OdoSource.ESTIMATE, 77)
        val c = CarRecord("vin-X", "X", null, null, service = p)
        assertEquals(p, Garage.fromJson(Garage.toJson(c)).service)
        // Cars saved by older versions have no service entry.
        val old = Garage.toJson(CarRecord("vin-Y", "Y", null, null)).apply { remove("service") }
        assertEquals(ServicePlan(), Garage.fromJson(old).service)
    }

    @Test
    fun guidesForTheUsersCars() {
        assertEquals("renault-clio4", ResetGuide.best("Renault", "Clio IV", 2013).id)
        assertEquals("renault-clio4", ResetGuide.best("Renault", "Clio", 2016).id)
        assertEquals("renault-clio3", ResetGuide.best("Renault", "Clio III", null).id)
        assertEquals("renault-clio3", ResetGuide.best("Renault", "Clio", 2008).id)
        assertEquals("renault-scenic1", ResetGuide.best("Renault", "Scénic", 1999).id)
        assertEquals("generic", ResetGuide.best("Renault", "Scénic II", 2005).id)
        assertEquals("honda-crv3", ResetGuide.best("Honda", "CR-V", 2012).id)
        assertEquals("vw-golf4", ResetGuide.best("Volkswagen", "Golf IV / Bora", null).id)
        assertEquals("generic", ResetGuide.best("Volkswagen", "Golf V / Jetta V", 2008).id)
        assertEquals("generic", ResetGuide.best(null, null, null).id)
        // A bare name without the year says nothing about the generation.
        assertEquals("generic", ResetGuide.best("Renault", "Clio", null).id)
    }
}
