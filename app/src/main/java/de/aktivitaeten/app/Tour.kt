package de.aktivitaeten.app

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

const val STATIONEN = 3

/** Ab hier gilt eine Station als erreicht. */
const val ANGEKOMMEN = 40.0

/** So viel länger als die Luftlinie ist ein Fußweg in der Stadt ungefähr. */
const val UMWEG = 1.3
private const val METER_PRO_MINUTE = 75.0
private const val AUFENTHALT = 30L
private const val MINDESTABSTAND = 150.0
private const val TOUR_GILT = 12 * 60 * 60 * 1000L

/** [stelle]: die aktuelle Station. Sie bleibt geheim, bis sie [aufgedeckt] ist. */
data class Tour(
    val stationen: List<Ort>,
    val wahl: Set<Schild>,
    val stelle: Int = 0,
    val aufgedeckt: Boolean = false,
    val neuGedreht: Boolean = false,
    val seit: Long = System.currentTimeMillis(),
) {
    val station get() = stationen[stelle]
    val letzte get() = stelle == stationen.lastIndex
    val imKiez get() = station.kiez != null

    /** Geschätzter Fußweg bis zum Ende. */
    fun rest(hier: Punkt) = weglaenge(hier, stationen.drop(stelle)) * UMWEG
}

fun weglaenge(start: Punkt, orte: List<Ort>) =
    (listOf(start) + orte.map { it.punkt }).zipWithNext { a, b -> entfernung(a, b) }.sum()

/** Sicher offen, oder Zeiten unbekannt und die Uhrzeit üblich. Draußen zählt immer die Uhrzeit: kein dunkler Park. */
fun geeignet(o: Ort, wann: LocalDateTime): Boolean {
    if (o.termine.isNotEmpty() || o.kategorie == Kategorie.ANDERES || o.name == OHNE_NAMEN) return false
    if (!o.lohntJetzt(wann)) return false
    val art = if (o.kategorie == Kategorie.TISCHTENNIS) Kategorie.NATUR else o.kategorie
    // Ein Imbiss passt auch zu den Essenszeiten, ein Restaurant aber nicht mitten in der Nacht.
    val ueblich = IDEEN.any { (it.kategorie == art || art == Kategorie.IMBISS && it.kategorie == Kategorie.RESTAURANT) && it.passt(wann) }
    return when (o.status(wann)) {
        Status.ZU -> false
        Status.OFFEN -> ueblich || art != Kategorie.NATUR && art != Kategorie.BADEN
        Status.UNBEKANNT -> ueblich
    }
}

private fun Ort.gehoertZu(s: Schild, gemerkt: Set<String>) = if (s == Schild.GEMERKT) id in gemerkt else kategorie in s.kategorien

/** Arten, für die es gerade etwas in Laufweite gibt. */
fun tourArten(orte: List<Ort>, gemerkt: Set<String>, hier: Punkt, jetzt: LocalDateTime): List<Schild> {
    val nah = orte.filter { entfernung(hier, it.punkt) < 4000 && geeignet(it, jetzt) }
    return schilder(jetzt.monthValue).filter { s -> nah.any { it.gehoertZu(s, gemerkt) } }
}

/** Zieht erst die Art und dann den Ort, sonst gewinnen immer die Restaurants. Noch nicht besuchte Arten zuerst, Erkundetes bevorzugt. */
private fun ziehen(
    orte: List<Ort>, wahl: Set<Schild>, gemerkt: Set<String>, von: Punkt, weit: Double, ankunft: (Double) -> LocalDateTime,
    bisher: List<Ort>, zufall: Random,
): Ort? {
    val nah = orte.filter { o -> entfernung(von, o.punkt) in MINDESTABSTAND..weit && bisher.none { entfernung(it.punkt, o.punkt) < MINDESTABSTAND } }
    val (alt, neu) = wahl.shuffled(zufall).partition { s -> bisher.any { it.gehoertZu(s, gemerkt) } }
    return (neu + alt).firstNotNullOfOrNull { s ->
        mischen(nah.filter { it.gehoertZu(s, gemerkt) }, zufall) { it.id in gemerkt }
            .map { it to ankunft(entfernung(von, it.punkt)) }.sortedBy { (o, wann) -> !o.sicherOffen(wann) }.firstOrNull { (o, wann) -> geeignet(o, wann) }?.first
    }
}

private fun gehzeit(meter: Double) = (meter * UMWEG / METER_PRO_MINUTE).toLong()

/** Drei Stationen mit höchstens [km] Fußweg, bei der Ankunft voraussichtlich offen. Null, wenn sich nichts findet. */
fun tourPlanen(
    orte: List<Ort>, wahl: Set<Schild>, gemerkt: Set<String>, hier: Punkt, km: Int, jetzt: LocalDateTime, zufall: Random = Random,
): Tour? {
    val budget = km * 1000 / UMWEG
    val reichweite = orte.filter { entfernung(hier, it.punkt) <= budget }
    var beste: List<Ort>? = null
    var laenge = 0.0
    repeat(60) {
        val stationen = mutableListOf<Ort>()
        var ort = hier
        var gelaufen = 0.0
        while (stationen.size < STATIONEN) {
            // Etwas mehr als der gleiche Anteil, damit die Abschnitte verschieden lang werden.
            val weit = (budget - gelaufen) / (STATIONEN - stationen.size) * if (stationen.size == STATIONEN - 1) 1.0 else 1.4
            val ankunft = { weg: Double -> jetzt.plusMinutes(gehzeit(gelaufen + weg) + stationen.size * AUFENTHALT) }
            val o = ziehen(reichweite, wahl, gemerkt, ort, weit, ankunft, stationen, zufall) ?: break
            gelaufen += entfernung(ort, o.punkt)
            ort = o.punkt
            stationen += o
        }
        if (stationen.size == STATIONEN && gelaufen > laenge) { beste = stationen; laenge = gelaufen }
        // Mindestens die halbe Strecke, damit 6 km nicht nach drei Häusern enden.
        if (laenge >= budget / 2) return Tour(beste!!, wahl)
    }
    return beste?.let { Tour(it, wahl) }
}

/** Anderes Ziel für die aktuelle Station, ungefähr gleich weit weg. Null, wenn es keins gibt. */
fun andereStation(t: Tour, orte: List<Ort>, gemerkt: Set<String>, hier: Punkt, jetzt: LocalDateTime, zufall: Random = Random): Tour? {
    val bisher = t.stationen
    val weit = maxOf(entfernung(hier, t.station.punkt) * 1.3, 800.0)
    val neu = ziehen(orte, t.wahl, gemerkt, hier, weit, { jetzt.plusMinutes(gehzeit(it)) }, bisher, zufall) ?: return null
    return t.copy(stationen = bisher.toMutableList().also { it[t.stelle] = neu })
}

/** Nächste Station. Eine Kiez-Tour bleibt, wie sie ist. Hat sie inzwischen zu, weil man länger geblieben ist, kommt möglichst eine andere. */
fun weiter(t: Tour, orte: List<Ort>, gemerkt: Set<String>, hier: Punkt?, jetzt: LocalDateTime): Tour {
    val n = t.copy(stelle = t.stelle + 1, aufgedeckt = false)
    if (t.imKiez || hier == null || geeignet(n.station, jetzt.plusMinutes(gehzeit(entfernung(hier, n.station.punkt))))) return n
    return andereStation(n, orte, gemerkt, hier, jetzt) ?: n
}

/** Ein Vorschlag für den Ort selbst, dann bis zu zwei Orte nebenan. Andere Stationen der Tour verrät er nicht. */
fun empfehlungen(o: Ort, orte: List<Ort>, tour: Tour?, jetzt: LocalDateTime, gemerkt: Set<String> = emptySet()): List<String> {
    if (o.kiez?.ruhig == true) return listOf(o.kiez.tipp)
    val hier = o.kiez?.tipp ?: when (o.kategorie) {
        Kategorie.SPAETI -> "Hol dir etwas auf die Hand und nimm es mit auf den Weg."
        Kategorie.BAR -> "Frag an der Bar, was hier am liebsten getrunken wird. Alkoholfrei zählt genauso."
        Kategorie.RESTAURANT, Kategorie.IMBISS -> "Frag nach dem Gericht, das hier am häufigsten bestellt wird."
        Kategorie.CAFE -> "Bestell etwas Warmes und bleib kurz sitzen."
        Kategorie.EIS -> "Dreh ein paar Runden. Schau vorher nach Eintritt und Leihschuhen."
        Kategorie.KULTUR -> "Schau nach, was gerade läuft, und such dir eine Sache aus."
        Kategorie.NATUR -> "Such dir den schönsten Platz und mach eine kurze Pause."
        Kategorie.TISCHTENNIS -> "Schläger dabei? Dann spiel eine Runde."
        Kategorie.SPASS -> "Frag, ob spontan noch etwas frei ist."
        Kategorie.BADEN -> "Geh ins Wasser oder halt die Füße rein."
        Kategorie.TERMIN, Kategorie.ANDERES -> "Schau dich in Ruhe um."
    }
    val stationen = tour?.stationen.orEmpty().map { it.id }
    val nebenan = orte.asSequence()
        .filter { it.id !in stationen && it.kategorie != o.kategorie }
        .map { it to entfernung(o.punkt, it.punkt) }
        .filter { (n, weg) -> weg <= 300 && geeignet(n, jetzt) }
        .sortedWith(compareBy({ it.first.kategorie != Kategorie.TISCHTENNIS }, { it.first.id !in gemerkt }, { it.second }))
        .distinctBy { it.first.kategorie }
        .take(2)
        .map { (n, weg) ->
            val art = if (n.kategorie == Kategorie.TISCHTENNIS) "" else " (${n.kategorie.titel}${if (n.id in gemerkt) ", erkundet" else ""})"
            "${entfernungText(maxOf(weg, 10.0))} weiter: ${n.name}$art"
        }
    return listOf(hier) + nebenan
}

fun tourSchreiben(t: Tour): String = JSONObject()
    .put("stationen", JSONArray(t.stationen.map(::ortSchreiben))).put("wahl", JSONArray(t.wahl.map { it.name }))
    .put("stelle", t.stelle).put("aufgedeckt", t.aufgedeckt).put("neuGedreht", t.neuGedreht).put("seit", t.seit).toString()

fun tourLesen(json: String): Tour {
    val o = JSONObject(json)
    val wahl = o.getJSONArray("wahl")
    return Tour(
        o.getJSONArray("stationen").objekte().map(::ortLesen), (0 until wahl.length()).map { Schild.valueOf(wahl.getString(it)) }.toSet(),
        o.getInt("stelle"), o.getBoolean("aufgedeckt"), o.getBoolean("neuGedreht"), o.getLong("seit"),
    ).also { require(it.stelle in it.stationen.indices) }
}

/** Die laufende Tour, damit sie einen Neustart der App übersteht. Enthält nur Stationen, nie den eigenen Weg. */
class Tourspeicher(context: Context) {
    private val datei = File(context.filesDir, "tour.json")

    fun lesen(): Tour? = try {
        if (datei.exists()) tourLesen(datei.readText()).takeIf { System.currentTimeMillis() - it.seit < TOUR_GILT } else null
    } catch (e: IOException) {
        null.also { Log.w("Tour", e) }
    } catch (e: JSONException) {
        null.also { Log.w("Tour", e) }
    } catch (e: IllegalArgumentException) {
        null.also { Log.w("Tour", e) }
    }

    fun schreiben(t: Tour?) { if (t == null) datei.delete() else sicherSchreiben(datei, tourSchreiben(t)) }
}
