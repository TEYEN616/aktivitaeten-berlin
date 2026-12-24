package de.aktivitaeten.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.MonthDay

enum class Status { OFFEN, ZU, UNBEKANNT }

private const val TAG = 24 * 60
private val TAGE = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")

/** Minuten ab Tagesbeginn, [ende] auch über 1440 hinaus. [offen]: danach vielleicht länger ("18:00+"). */
data class Spanne(val start: Int, val ende: Int, val offen: Boolean = false)

/**
 * Liest die häufigen Formen des OSM-Formats "opening_hours" (Wochentage, PH, mehrere Zeiten, off, 24/7).
 * shortcut: Alles andere (Monate, Wochen, Sonnenuntergang, Kommentare) gilt als unbekannt statt geraten;
 * eine volle Bibliothek lohnt erst, wenn zu viele Orte "unbekannt" sind.
 */
class Oeffnungszeiten private constructor(private val regeln: List<Regel>?) {
    private class Regel(val tage: Set<Int>, val feiertag: Boolean, val spannen: List<Spanne>, val zusatz: Boolean)

    /** null = für diesen Tag nicht sicher bekannt. */
    fun spannen(tag: LocalDate): List<Spanne>? {
        if (regeln == null) return null
        if (immerOffen) return listOf(Spanne(0, TAG))
        val art = feiertagsArt(tag)
        if (art == FeiertagsArt.REGIONAL) return null
        val istFeiertag = art == FeiertagsArt.UEBERALL
        if (istFeiertag && regeln.none { it.feiertag }) return null
        var ergebnis = emptyList<Spanne>()
        for (r in regeln) {
            val passt = if (istFeiertag) r.feiertag else tag.dayOfWeek.value in r.tage
            if (passt) ergebnis = if (r.zusatz) ergebnis + r.spannen else r.spannen
        }
        return ergebnis
    }

    val immerOffen get() = regeln === IMMER

    fun status(jetzt: LocalDateTime): Status {
        val minute = jetzt.hour * 60 + jetzt.minute
        val heute = spannen(jetzt.toLocalDate())
        val gestern = spannen(jetzt.toLocalDate().minusDays(1))
        var unklar = heute == null
        for ((spannen, versatz) in listOf(heute to 0, gestern to TAG)) {
            for (s in spannen.orEmpty()) {
                val m = minute + versatz
                if (m < s.start) continue
                if (m < s.ende) return Status.OFFEN
                if (s.offen && (versatz == 0 || minute < 6 * 60)) unklar = true
            }
        }
        // Gestern unbekannt zählt nur für die Stunden nach Mitternacht.
        if (gestern == null && minute < 6 * 60) unklar = true
        return if (unklar) Status.UNBEKANNT else Status.ZU
    }

    fun heuteText(tag: LocalDate): String? {
        if (immerOffen) return "rund um die Uhr"
        val s = spannen(tag) ?: return null
        if (s.isEmpty()) return "geschlossen"
        val sortiert = s.sortedBy { it.start }
        val letzte = sortiert.last()
        return sortiert.joinToString(", ") {
            if (it.ende == it.start) "ab ${uhr(it.start)}" else "${uhr(it.start)}–${uhr(it.ende)}"
        } + " Uhr" + if (letzte.offen && letzte.ende > letzte.start) " oder länger" else ""
    }

    companion object {
        private val IMMER = listOf(Regel((1..7).toSet(), true, listOf(Spanne(0, TAG)), false))
        private val REGEL = Regex("""^((?:(?:Mo|Tu|We|Th|Fr|Sa|Su|PH)(?:-(?:Mo|Tu|We|Th|Fr|Sa|Su))?[,\s]*)*)(.*)$""")
        private val ZEIT = Regex("""^(\d{1,2}):(\d{2})(?:-(\d{1,2}):(\d{2}))?(\+)?$""")

        fun lesen(text: String?): Oeffnungszeiten {
            val t = text?.trim().orEmpty()
            if (t.isEmpty()) return Oeffnungszeiten(null)
            if (t == "24/7") return Oeffnungszeiten(IMMER)
            return Oeffnungszeiten(runCatching { regeln(t) }.getOrNull())
        }

        private fun regeln(t: String): List<Regel>? {
            val liste = mutableListOf<Regel>()
            for (block in t.split(";").map { it.trim() }.filter { it.isNotEmpty() }) {
                // "Mo-Fr 10:00-18:00, Sa 10:00-14:00": Komma nach Uhrzeit und vor Wochentag trennt Zusatzregeln.
                val teile = block.split(Regex("""(?<=[\d+f]),\s*(?=[A-Z])"""))
                for ((i, teil) in teile.withIndex()) liste += regel(teil.trim(), i > 0) ?: return null
            }
            return liste
        }

        private fun regel(t: String, zusatz: Boolean): Regel? {
            val m = REGEL.find(t) ?: return null
            val tage = mutableSetOf<Int>()
            var feiertag = false
            val tagText = m.groupValues[1].trim()
            for (teil in tagText.split(',', ' ').filter { it.isNotBlank() }) {
                if (teil == "PH") { feiertag = true; continue }
                val (a, b) = teil.split("-").let { it.first() to it.last() }
                var i = TAGE.indexOf(a)
                val ende = TAGE.indexOf(b)
                if (i < 0 || ende < 0) return null
                while (true) { tage += i + 1; if (i == ende) break; i = (i + 1) % 7 }
            }
            if (tagText.isEmpty()) tage += 1..7
            val rest = m.groupValues[2].trim()
            if (rest == "off" || rest == "closed") return Regel(tage, feiertag, emptyList(), zusatz)
            if (rest.isEmpty()) return null
            val spannen = rest.split(",").map { spanne(it.trim()) ?: return null }
            return Regel(tage, feiertag, spannen, zusatz)
        }

        private fun spanne(t: String): Spanne? {
            val g = ZEIT.find(t)?.groupValues ?: return null
            val start = g[1].toInt() * 60 + g[2].toInt()
            val offen = g[5] == "+"
            if (g[3].isEmpty()) return if (offen) Spanne(start, start, true) else null
            var ende = g[3].toInt() * 60 + g[4].toInt()
            if (start >= TAG || ende > 2 * TAG) return null
            if (ende <= start) ende += TAG
            return Spanne(start, ende, offen)
        }
    }
}

private fun uhr(minuten: Int): String {
    val m = if (minuten == TAG) minuten else minuten % TAG
    return if (m % 60 == 0) "${m / 60}" else "%d:%02d".format(m / 60, m % 60)
}

enum class FeiertagsArt { KEINER, UEBERALL, REGIONAL }

/** Feiertage in Berlin und Brandenburg. REGIONAL = nur in einem der beiden Länder. */
fun feiertagsArt(tag: LocalDate): FeiertagsArt {
    val ostern = ostersonntag(tag.year)
    val fest = setOf(MonthDay.of(1, 1), MonthDay.of(5, 1), MonthDay.of(10, 3), MonthDay.of(12, 25), MonthDay.of(12, 26))
    return when {
        MonthDay.from(tag) in fest -> FeiertagsArt.UEBERALL
        tag in listOf(-2L, 1L, 39L, 50L).map(ostern::plusDays) -> FeiertagsArt.UEBERALL
        tag == ostern || tag == ostern.plusDays(49) -> FeiertagsArt.REGIONAL
        MonthDay.from(tag) == MonthDay.of(3, 8) || MonthDay.from(tag) == MonthDay.of(10, 31) -> FeiertagsArt.REGIONAL
        else -> FeiertagsArt.KEINER
    }
}

/** An diesen Tagen gelten fast überall Sonderzeiten, die in den Daten oft fehlen. */
fun sonderzeitenWahrscheinlich(tag: LocalDate) =
    feiertagsArt(tag) != FeiertagsArt.KEINER || MonthDay.from(tag) in setOf(MonthDay.of(12, 24), MonthDay.of(12, 31))

/** Gaußsche Osterformel (Variante von Meeus/Jones/Butcher). */
fun ostersonntag(jahr: Int): LocalDate {
    val a = jahr % 19
    val b = jahr / 100
    val c = jahr % 100
    val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val n = h + l - 7 * m + 114
    return LocalDate.of(jahr, n / 31, n % 31 + 1)
}
