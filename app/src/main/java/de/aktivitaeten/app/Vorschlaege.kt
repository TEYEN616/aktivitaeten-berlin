package de.aktivitaeten.app

import java.time.LocalDateTime
import kotlin.math.max

/** Eine Idee mit Jahres- und Uhrzeitfenster. [von] > [bis] heißt: über Mitternacht. */
data class Idee(
    val titel: String,
    val grund: String,
    val kategorie: Kategorie,
    val von: Int,
    val bis: Int,
    val monate: Set<Int> = (1..12).toSet(),
) {
    fun passt(jetzt: LocalDateTime): Boolean {
        // Nach Mitternacht zählt ein Abendfenster noch zum Vortag.
        val nachts = von > bis && jetzt.hour < bis
        val tag = if (nachts) jetzt.minusDays(1) else jetzt
        val stunde = jetzt.hour
        return tag.monthValue in monate && if (von <= bis) stunde in von until bis else stunde >= von || stunde < bis
    }
}

val WINTER = setOf(12, 1, 2, 3)
private val SOMMER = setOf(6, 7, 8)

/** Reihenfolge = Rang: Saisonales zuerst. */
val IDEEN = listOf(
    Idee("Eislaufen gehen", "Eissaison: Dezember bis März", Kategorie.EIS, 9, 21, WINTER),
    Idee("Baden gehen", "Sommer und warm genug fürs Wasser", Kategorie.BADEN, 9, 19, SOMMER),
    Idee("Heute los", "Veranstaltung in Berlin", Kategorie.TERMIN, 9, 22),
    Idee("Frühstücken", "Guter Start in den Tag", Kategorie.CAFE, 6, 11),
    Idee("Mittag essen", "Zeit für eine warme Mahlzeit", Kategorie.RESTAURANT, 11, 14),
    Idee("Kaffee und Kuchen", "Nachmittagspause", Kategorie.CAFE, 14, 17),
    Idee("Raus ins Grüne", "Winterlicht nutzen, es wird früh dunkel", Kategorie.NATUR, 9, 15, setOf(11, 12, 1, 2)),
    Idee("Raus ins Grüne", "Es ist noch lange hell", Kategorie.NATUR, 8, 19, (3..10).toSet()),
    Idee("Museum oder Galerie", "Drinnen, bei jedem Wetter", Kategorie.KULTUR, 10, 17),
    Idee("Abendessen", "Jetzt haben die Küchen auf", Kategorie.RESTAURANT, 17, 22),
    Idee("Kino oder Theater", "Abendprogramm", Kategorie.KULTUR, 17, 22),
    Idee("In eine Bar", "Der Abend ist noch jung", Kategorie.BAR, 18, 3),
    Idee("Bowling, Spiele, Sauna", "Drinnen etwas unternehmen", Kategorie.SPASS, 14, 22),
    Idee("Später Imbiss", "Hunger nach Küchenschluss", Kategorie.IMBISS, 22, 4),
    Idee("Schnell zum Späti", "Getränk oder Snack auf die Hand", Kategorie.SPAETI, 19, 6),
)

data class Vorschlag(val idee: Idee, val ort: Ort?, val entfernung: Double?)

/** So viel weiter darf ein sicher offener Ort weg sein als einer mit unbekannten Zeiten. */
private const val VORTEIL_OFFEN = 2000.0

/** Passende Ideen, je mit dem nächsten Ort. */
fun vorschlaege(orte: List<Ort>, hier: Punkt?, jetzt: LocalDateTime): List<Vorschlag> =
    IDEEN.filter { it.passt(jetzt) }.map { idee ->
        val auswahl = orte.filter { it.kategorie == idee.kategorie && it.lohntJetzt(jetzt) }.map { o ->
            val nachteil = if (o.status(jetzt) == Status.OFFEN) 0.0 else VORTEIL_OFFEN
            Triple(o, nachteil, hier?.let { entfernung(it, o.punkt) })
        }
        val bester = auswahl.minByOrNull { it.second + (it.third ?: 0.0) }
        Vorschlag(idee, bester?.first, bester?.third)
    }

data class Treffer(val ort: Ort, val entfernung: Double, val richtung: Double)

data class Filter(
    val schild: Schild = Schild.JETZT,
    val nurOffen: Boolean = false,
)

/** Gefiltert und nach Entfernung sortiert. "Nur offene" lässt unbekannte Zeiten weg. */
fun filtern(orte: List<Ort>, hier: Punkt, f: Filter, jetzt: LocalDateTime, gemerkt: Set<String> = emptySet()): List<Treffer> = orte
    .filter {
        when (f.schild) {
            Schild.GEMERKT -> it.id in gemerkt
            Schild.HEUTE -> it.kategorie == Kategorie.TERMIN && it.status(jetzt) != Status.ZU
            Schild.JETZT -> it.termine.isEmpty() || it.lohntJetzt(jetzt)
            else -> it.kategorie in f.schild.kategorien
        }
    }
    .map { Treffer(it, entfernung(hier, it.punkt), richtung(hier, it.punkt)) }
    .filter { !f.nurOffen || it.ort.status(jetzt) == Status.OFFEN }
    // Bei Veranstaltungen zählt erst der Tag, dann der Weg. Laufendes gilt als heute.
    .sortedWith(
        compareBy(
            { if (f.schild == Schild.HEUTE) maxOf(it.ort.naechsterTermin(jetzt)!!.von.toLocalDate(), jetzt.toLocalDate()) else null },
            { it.entfernung },
        ),
    )

/**
 * Andere Orte ungefähr in Richtung des Ziels, höchstens etwas weiter weg als das Ziel.
 * Erst je Kategorie der nächste, damit nicht fünf Restaurants untereinander stehen.
 */
fun aufDemWeg(orte: List<Ort>, hier: Punkt, ziel: Ort, jetzt: LocalDateTime, anzahl: Int = 5): List<Treffer> {
    val kurs = richtung(hier, ziel.punkt)
    val grenze = max(entfernung(hier, ziel.punkt), 1500.0)
    return orte.asSequence()
        .filter { it.id != ziel.id }
        .map { Treffer(it, entfernung(hier, it.punkt), richtung(hier, it.punkt)) }
        .filter { it.entfernung <= grenze && gleicheRichtung(kurs, it.richtung) && it.ort.lohntJetzt(jetzt) }
        .sortedBy { it.entfernung }
        .distinctBy { it.ort.kategorie }
        .sortedBy { it.ort.kategorie == ziel.kategorie }
        .take(anzahl)
        .sortedBy { it.entfernung }
        .toList()
}
