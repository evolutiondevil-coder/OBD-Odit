package com.odit.obd.garage

import java.text.Normalizer

/**
 * How to reset the service reminder of a car by hand, with the buttons of the instrument cluster.
 * Over OBD this would need each maker's own command to the cluster: it is not public, and a wrong
 * write could harm the cluster, so Odit does not send one. These steps come from owner's manuals
 * and tutorials; [sure] is false when they were not confirmed for the exact model.
 */
data class ResetGuide(
    val id: String,
    val title: String,
    val steps: List<String>,
    val note: String?,
    val sure: Boolean,
    val sources: List<String>,
    /** Suggested interval for the reminder (the owner's manual has the exact one). */
    val intervalKm: Int,
    val intervalMonths: Int,
    private val make: String?,
    private val models: List<String> = emptyList(),
    private val years: IntRange? = null,
    /** Model names that fit only as a whole word (a bare "Clio" with the right years is a Clio IV). */
    private val bare: List<String> = emptyList(),
) {
    /** How well the guide fits the car: 0 none, higher is better. */
    fun score(carMake: String?, carModel: String?, carYear: Int?): Int {
        if (make == null) return 1
        if (carMake == null || norm(carMake) != make) return 0
        if (models.isEmpty()) return 2
        val m = carModel?.let { norm(it) } ?: return 0
        val named = models.any { m == it || m.startsWith("$it ") || m.startsWith("$it/") }
        val plain = bare.any { m == it }
        if (!named && !plain) return 0
        if (years != null && carYear != null && carYear !in years) return 0
        // A bare name says nothing about the generation: it needs the year.
        if (!named && (years == null || carYear == null)) return 0
        return if (named) 4 else 3
    }

    companion object {
        private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().trim()

        val all = listOf(
            ResetGuide(
                id = "renault-clio4",
                title = "Renault Clio IV (2012–2019)",
                steps = listOf(
                    "Включете запалването, без да палите двигателя.",
                    "Със стрелките на десния лост (чистачките) превъртете бордовия компютър до „Интервал до обслужване“ (Autonomie révision / Service interval).",
                    "Задръжте стрелката нагоре, докато се покаже екранът с оставащите километри и дни.",
                    "Задръжте стрелката надолу — текстът започва да мига.",
                    "Дръжте, докато спре да мига. Показва се новият пълен интервал и ключето изгасва.",
                    "Ако таблото показва и отделно „до смяна на маслото“ (Autonomie vidange), нулирайте и него по същия начин — Renault иска и двете след смяна на маслото.",
                    "Изключете и включете запалването и проверете, че съобщението вече не излиза.",
                ),
                note = "Описанията се различават според таблото: на някои коли е само един бутон в края на лоста и се държи 5–10 секунди. " +
                    "При дизела (1.5 dCi) броячът за разреждане на маслото е в компютъра на двигателя и се нулира само с уред на Renault — " +
                    "нулирането на таблото не го засяга.",
                sure = false,
                sources = listOf(
                    "https://www.scegliauto.com/en/video/renault/tutorial/92758/",
                    "https://garajo.fr/blog/remise-a-zero-vidange-clio-4",
                    "https://www.bymycar.fr/webzine/comment-enlever-la-cle-de-vidange-sur-la-clio-4/",
                    "https://forum-auto.caradisiac.com/topic/338183-clio-4-d%C3%A9faut-permanent-dilution-dhuile-dtc253f29/",
                ),
                intervalKm = 30_000, intervalMonths = 24,
                make = "renault", models = listOf("clio iv", "clio 4"), years = 2012..2019, bare = listOf("clio"),
            ),
            ResetGuide(
                id = "renault-clio3",
                title = "Renault Clio III (2005–2014)",
                steps = listOf(
                    "Включете запалването, без да палите двигателя.",
                    "С бутона в края на лоста изберете екрана с километрите до обслужване.",
                    "Натиснете и задръжте бутона около 10 секунди, докато екранът покаже пълния интервал без мигане.",
                ),
                note = null,
                sure = true,
                sources = listOf("https://www.manualslib.com/manual/554577/Renault-Clio.html?page=65"),
                intervalKm = 20_000, intervalMonths = 12,
                make = "renault", models = listOf("clio iii", "clio 3"), years = 2005..2014, bare = listOf("clio"),
            ),
            ResetGuide(
                id = "renault-scenic1",
                title = "Renault Scénic I (1996–2003)",
                steps = listOf(
                    "Включете запалването.",
                    "Натиснете и задръжте бутона за нулиране на дневния километраж, докато ключето (символът за обслужване) започне да мига.",
                    "Дръжте, докато ключето спре да мига и остане да свети, после пуснете.",
                    "Изключете запалването. При следващото включване ключето не трябва да свети.",
                ),
                note = "Стъпките са от Laguna I от същите години — не са потвърдени точно за Scénic I. Ако таблото няма ключе, " +
                    "колата няма напомняне за обслужване и няма какво да се нулира.",
                sure = false,
                sources = listOf(
                    "https://renaultmanual.blogspot.com/2013/08/renault-manual-service-reset-oil-level.html",
                    "https://manualslib.com/manual/596469/Renault-Scenic.html?page=72",
                ),
                intervalKm = 15_000, intervalMonths = 12,
                make = "renault", models = listOf("scenic i", "scenic 1", "megane scenic"), years = 1996..2003, bare = listOf("scenic"),
            ),
            ResetGuide(
                id = "honda-crv3",
                title = "Honda CR‑V III (2007–2012) — Maintenance Minder",
                steps = listOf(
                    "Включете запалването (ON), без да палите двигателя.",
                    "Натискайте копчето SEL/RESET на таблото, докато на дисплея се покаже животът на маслото (%).",
                    "Задръжте копчето повече от 10 секунди — процентът и кодовете за обслужване (A, B, 1…) започват да мигат.",
                    "Задръжте го отново повече от 5 секунди — кодовете изчезват и маслото става 100%.",
                ),
                note = "Колата сама изчислява кога е обслужването според начина на каране; интервалът в приложението е само напомняне.",
                sure = false,
                sources = listOf(
                    "https://www.manualowl.com/am/Honda/2012-CR-V/Manual/6994?page=294",
                    "https://techinfo.honda.com/rjanisis/pubs/OM/AH/A3V02626IOM/enu/details/131237047-192706.html",
                ),
                intervalKm = 15_000, intervalMonths = 12,
                make = "honda", models = listOf("cr-v iii", "cr-v 3"), years = 2007..2012, bare = listOf("cr-v", "crv"),
            ),
            ResetGuide(
                id = "vw-golf4",
                title = "VW Golf IV / Bora (1997–2006)",
                steps = listOf(
                    "Изключете запалването.",
                    "Натиснете и задръжте десния бутон под километража (нулиране на дневния километраж).",
                    "Включете запалването, докато държите — показва се „Service“ / „INSP“ / „OEL“. Пуснете бутона.",
                    "Завъртете левия бутон (часовника) надясно — съобщението изчезва.",
                    "Изключете запалването.",
                ),
                note = "Така се нулират колите с постоянен интервал. При колите с LongLife (гъвкав) интервал таблото се " +
                    "нулира само с VAG уред (адаптация на таблото), което Check OBD не прави.",
                sure = false,
                sources = listOf(
                    "https://igorweb.org/eng/resetting-service.html",
                    "https://ross-tech.com/vag-com/cars/vw_sri.html",
                ),
                intervalKm = 15_000, intervalMonths = 12,
                make = "volkswagen", models = listOf("golf iv", "golf 4", "bora"), years = 1997..2006,
            ),
            ResetGuide(
                id = "generic",
                title = "Общо за повечето коли",
                steps = listOf(
                    "Включете запалването, без да палите двигателя.",
                    "Изберете на бордовия компютър екрана за обслужване (ключе, SERVICE, INSP, OIL).",
                    "Задръжте бутона за нулиране (обикновено бутона на дневния километраж или OK) 5–10 секунди, докато показанието се нулира или започне да мига.",
                    "Ако мига, задръжте отново, докато спре.",
                ),
                note = "Точните стъпки са в книжката на колата, в раздела за бордовия компютър или обслужването. " +
                    "Някои коли (най-вече новите BMW, Mercedes и групата VW с LongLife) се нулират само с уреда на марката.",
                sure = false,
                sources = emptyList(),
                intervalKm = 15_000, intervalMonths = 12,
                make = null,
            ),
        )

        /** The best guide for this car (the general one when nothing fits). */
        fun best(make: String?, model: String?, year: Int?): ResetGuide =
            all.maxBy { it.score(make, model, year) }

        fun byId(id: String?): ResetGuide? = all.firstOrNull { it.id == id }
    }
}
