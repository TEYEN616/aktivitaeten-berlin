package de.aktivitaeten.app

import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

/** So viele Stationen hat eine Kiez-Tour höchstens. Hat ein Thema weniger, kommen alle vor. */
const val KIEZ_STATIONEN = 6

/** Näher beieinander würden sich zwei Karten fast gleichzeitig aufdecken. */
private const val KIEZ_ABSTAND = 120.0

enum class Thema(val titel: String) { GESCHICHTE("Geschichte"), PERSOENLICHKEITEN("Persönlichkeiten"), KULTUR("Kultur") }

data class Quelle(val name: String, val url: String)

/** Nur bei den recherchierten Stationen einer Kiez-Tour. [ruhig]: Ort des Gedenkens, ohne Spielkarte. */
data class Kiezinfo(val themen: Set<Thema>, val tipp: String, val ruhig: Boolean, val quellen: List<Quelle>)

data class Kiez(val name: String, val stationen: List<Ort>) {
    fun stationen(thema: Thema?) = stationen.filter { thema == null || thema in it.kiez!!.themen }
    fun entfernung(hier: Punkt) = stationen.minOf { entfernung(hier, it.punkt) }
}

fun kiezLesen(json: String): Kiez {
    val o = JSONObject(json)
    return Kiez(
        o.getString("name"),
        o.getJSONArray("stationen").objekte().map {
            Ort(
                id = "kiez/" + it.getString("id"), name = it.getString("name"), kategorie = Kategorie.ANDERES,
                punkt = Punkt(it.getDouble("lat"), it.getDouble("lon")), adresse = it.text("adresse"), info = it.getString("text"),
                kiez = kiezinfoLesen(it),
            )
        },
    )
}

/** Steht auch in gespeicherten Orten. Unbekanntes wird übergangen, damit deren Datei lesbar bleibt. */
fun kiezinfoLesen(o: JSONObject): Kiezinfo {
    val themen = o.optJSONArray("themen") ?: JSONArray()
    return Kiezinfo(
        (0 until themen.length()).mapNotNull { i -> Thema.entries.find { it.name == themen.optString(i) } }.toSet(),
        o.optString("tipp"), o.optBoolean("ruhig"),
        (o.optJSONArray("quellen") ?: JSONArray()).objekte().map { Quelle(it.optString("name"), it.optString("url")) },
    )
}

fun kiezinfoSchreiben(k: Kiezinfo): JSONObject = JSONObject()
    .put("themen", JSONArray(k.themen.map { it.name })).put("tipp", k.tipp).put("ruhig", k.ruhig)
    .put("quellen", JSONArray(k.quellen.map { JSONObject().put("name", it.name).put("url", it.url) }))

/** Zufällige Stationen zum Thema in der Reihenfolge mit dem kürzesten Weg. */
fun kiezTourPlanen(kiez: Kiez, thema: Thema?, gemerkt: Set<String>, hier: Punkt, zufall: Random = Random): Tour {
    val wahl = mutableListOf<Ort>()
    for (o in mischen(kiez.stationen(thema), zufall) { it.id in gemerkt }) {
        if (wahl.size < KIEZ_STATIONEN && wahl.none { entfernung(it.punkt, o.punkt) < KIEZ_ABSTAND }) wahl += o
    }
    return Tour(kuerzesterWeg(hier, wahl), emptySet())
}

/** Probiert alle Reihenfolgen durch; bei höchstens sechs Stationen sind das 720. */
fun kuerzesterWeg(start: Punkt, orte: List<Ort>): List<Ort> =
    if (orte.size < 2) orte
    else orte.map { listOf(it) + kuerzesterWeg(it.punkt, orte - it) }.minBy { weglaenge(start, it) }
