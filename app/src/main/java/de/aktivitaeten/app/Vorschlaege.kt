package de.aktivitaeten.app

import java.time.LocalDateTime
import kotlin.math.max
import kotlin.random.Random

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
    Idee("Bowling und Spiele", "Drinnen etwas unternehmen", Kategorie.SPASS, 14, 22),
    Idee("Später Imbiss", "Hunger nach Küchenschluss", Kategorie.IMBISS, 22, 4),
    Idee("Schnell zum Späti", "Getränk oder Snack auf die Hand", Kategorie.SPAETI, 19, 6),
)

data class Vorschlag(val idee: Idee, val ort: Ort?, val entfernung: Double?)

val DRAUSSEN = setOf(Kategorie.NATUR, Kategorie.BADEN, Kategorie.TISCHTENNIS)

/** Sind die Zeiten unbekannt: Hat so ein Ort um diese Uhrzeit normalerweise offen? */
fun Kategorie.ueblich(jetzt: LocalDateTime) = when (this) {
    Kategorie.CAFE -> jetzt.hour in 6..16
    Kategorie.KULTUR -> jetzt.hour in 10..16
    // Ein Imbiss passt auch zu den Essenszeiten, ein Restaurant aber nicht mitten in der Nacht.
    Kategorie.IMBISS -> IDEEN.any { (it.kategorie == this || it.kategorie == Kategorie.RESTAURANT) && it.passt(jetzt) }
    Kategorie.RESTAURANT, Kategorie.BAR, Kategorie.EIS, Kategorie.SPASS -> IDEEN.any { it.kategorie == this && it.passt(jetzt) }
    else -> true
}

/** Einmal quer durch die Stadt. Weiter weg hilft es nicht, dass ein Ort offen ist. */
const val STADTWEIT = 35_000.0

/** Bis hierhin gelten Späti, Essen, Café, Bar und Natur als nah. */
const val NAH = 5_000.0

val HAUPTARTEN = listOf(Schild.SPAETI, Schild.BAR, Schild.ESSEN, Schild.CAFE, Schild.NATUR)

/** Diese Arten zeigt die App nur, wenn man den Ort selbst gespeichert hat. */
val EIGENE_ARTEN = HAUPTARTEN.flatMap { it.kategorien.toList() }.toSet()

/** Was die App zeigen kann: eigene Orte immer, fremde nur bei Veranstaltungen, Eislaufen, Kultur, Spiel und Baden. Auf der Karte stehen fremde erst, wenn man ihre Art antippt. */
fun sichtbar(alle: List<Ort>, gemerkt: List<Ort>): List<Ort> {
    val ids = gemerkt.mapTo(HashSet()) { it.id }
    return eigene(alle, gemerkt) + alle.filter { it.id !in ids && it.kategorie !in EIGENE_ARTEN }
}

private fun Treffer.nahGenug() = entfernung <= if (ort.kategorie in EIGENE_ARTEN) NAH else STADTWEIT

/** Weiter entfernte eigene Orte nur, wenn in der Nähe nichts passt. */
fun List<Treffer>.nahZuerst() = filter { it.nahGenug() }.ifEmpty { filter { it.entfernung <= STADTWEIT } }

/** Gespeicherte Orte sind erkundet und für gut befunden. So viel weiter dürfen sie weg sein als ein unbekannter Ort. */
const val VORTEIL_ERKUNDET = 1000.0

/** Entfernung für die Rangfolge: Erkundetes rückt vor. Angezeigt wird immer die echte Entfernung. */
fun rang(t: Treffer, erkundet: Set<String>) = t.entfernung - if (t.ort.id in erkundet) VORTEIL_ERKUNDET else 0.0

/** Erst alles sicher Offene, dann Orte mit unbekannten Zeiten, jeweils das Nächste zuerst. */
fun vorrang(jetzt: LocalDateTime, erkundet: Set<String>) =
    compareBy<Treffer>({ it.entfernung > STADTWEIT || !it.ort.sicherOffen(jetzt) }, { rang(it, erkundet) })

/** Jedes zweite Los nimmt Erkundetes zuerst, sonst bleibt es eine Überraschung. */
fun <T> mischen(liste: List<T>, zufall: Random = Random, erkundet: (T) -> Boolean): List<T> {
    val gemischt = liste.shuffled(zufall)
    return if (zufall.nextBoolean()) gemischt.sortedByDescending(erkundet) else gemischt
}

/** Passende Ideen, je mit dem besten Ort. Ideen mit sicher offenem Ort stehen vorn. */
fun vorschlaege(orte: List<Ort>, hier: Punkt, jetzt: LocalDateTime, gemerkt: Set<String> = emptySet()): List<Vorschlag> =
    IDEEN.filter { it.passt(jetzt) }.map { idee ->
        val bester = orte.filter { it.kategorie == idee.kategorie && it.lohntJetzt(jetzt) }
            .map { Treffer(it, entfernung(hier, it.punkt), richtung(hier, it.punkt)) }
            .nahZuerst().minWithOrNull(vorrang(jetzt, gemerkt))
        Vorschlag(idee, bester?.ort, bester?.entfernung)
    }.sortedBy { it.ort?.sicherOffen(jetzt) != true }

/** Alle passenden Ideen mit Ort, die beste zuerst. Gibt es keine, der nächste offene Ort. */
fun passtJetzt(orte: List<Ort>, hier: Punkt, jetzt: LocalDateTime, gemerkt: Set<String> = emptySet()): List<Pair<Idee?, Ort>> =
    vorschlaege(orte, hier, jetzt, gemerkt).mapNotNull { v -> v.ort?.let { v.idee to it } }.ifEmpty {
        listOfNotNull(
            orte.filter { it.sicherOffen(jetzt) }.map { Treffer(it, entfernung(hier, it.punkt), richtung(hier, it.punkt)) }
                .nahZuerst().minByOrNull { it.entfernung }?.let { null to it.ort },
        )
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
            Schild.JETZT -> it.termine.isEmpty() || it.status(jetzt) == Status.OFFEN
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
 * Je Kategorie nur einer, damit nicht fünf Restaurants untereinander stehen: ein erkundeter, sonst der nächste.
 */
fun aufDemWeg(orte: List<Ort>, hier: Punkt, ziel: Ort, jetzt: LocalDateTime, anzahl: Int = 5, gemerkt: Set<String> = emptySet()): List<Treffer> {
    val kurs = richtung(hier, ziel.punkt)
    val grenze = max(entfernung(hier, ziel.punkt), 1500.0)
    return orte.asSequence()
        .filter { it.id != ziel.id }
        .map { Treffer(it, entfernung(hier, it.punkt), richtung(hier, it.punkt)) }
        .filter { it.entfernung <= grenze && gleicheRichtung(kurs, it.richtung) && it.ort.lohntJetzt(jetzt) }
        .sortedWith(compareBy({ !it.ort.sicherOffen(jetzt) }, { it.ort.id !in gemerkt }, { it.entfernung }))
        .distinctBy { it.ort.kategorie }
        .sortedBy { it.ort.kategorie == ziel.kategorie }
        .take(anzahl)
        .sortedBy { it.entfernung }
        .toList()
}
