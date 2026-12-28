package de.aktivitaeten.app

import android.content.Context
import android.location.Geocoder
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

/** Ein Ort, der gerade eingetragen oder geändert wird. Ohne [ort] läuft noch die Suche. */
data class Entwurf(
    val suche: String = "",
    val ort: Ort? = null,
    /** Bei selbst angelegten Orten muss die Art erst gewählt werden. */
    val artOffen: Boolean = false,
    val hinweis: String? = null,
)

/** Arten zum Auswählen. Veranstaltungen kommen nur aus der Suche. */
val WAEHLBAR = Kategorie.entries - Kategorie.TERMIN - Kategorie.TISCHTENNIS

fun eigenerOrt(name: String, punkt: Punkt, adresse: String? = null) =
    Ort("eigen/" + UUID.randomUUID(), name, Kategorie.ANDERES, punkt, adresse = adresse)

/** Nur gespeicherte Orte. Öffnungszeiten kommen frisch aus den geladenen Daten, Name, Art und Notiz bleiben, wie gespeichert. */
fun eigene(alle: List<Ort>, gemerkt: List<Ort>): List<Ort> {
    val ids = gemerkt.mapTo(HashSet()) { it.id }
    val frisch = alle.filter { it.id in ids }.associateBy { it.id }
    return gemerkt.map { g ->
        frisch[g.id]?.let { it.copy(name = g.name, kategorie = g.kategorie, notiz = g.notiz, info = it.info ?: g.info, adresse = it.adresse ?: g.adresse) } ?: g
    }
}

/** Sicherung einspielen: Es kommt nur Fehlendes dazu, Vorhandenes bleibt, wie es ist. */
fun ergaenzen(vorhanden: List<Ort>, sicherung: List<Ort>): List<Ort> = (vorhanden + sicherung).distinctBy { it.id }

private val AKZENTE = Regex("""\p{M}+""")
private val TRENNER = Regex("""[^\p{L}\p{N}]+""")
private fun suchform(s: String) =
    TRENNER.replace(AKZENTE.replace(Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD), ""), " ").trim()

/** Alle Wörter müssen in Name oder Adresse vorkommen. Zuerst Namen, die so anfangen, dann das Nächste. */
fun ortSuchen(orte: List<Ort>, text: String, hier: Punkt?, anzahl: Int = 20): List<Ort> {
    val gesucht = suchform(text)
    if (gesucht.length < 2) return emptyList()
    val worte = gesucht.split(' ')
    return orte.asSequence().filter { it.name != OHNE_NAMEN && it.kategorie != Kategorie.TISCHTENNIS }.mapNotNull { o ->
        val name = suchform(o.name)
        val alles = name + " " + suchform(o.adresse.orEmpty())
        when {
            worte.any { it !in alles } -> null
            name.startsWith(gesucht) -> 0 to o
            worte.all { it in name } -> 1 to o
            else -> 2 to o
        }
    }.sortedWith(compareBy({ it.first }, { (_, o) -> hier?.let { entfernung(it, o.punkt) } ?: 0.0 })).map { it.second }.take(anzahl).toList()
}

/** Null: Dienst nicht erreichbar. Erst in Berlin suchen, sonst überall. */
@Suppress("DEPRECATION")
fun adressen(context: Context, text: String): List<Ort>? {
    val sucher = Geocoder(context, Locale.GERMANY)
    return try {
        val funde = sucher.getFromLocationName(text, 5, 52.2, 12.9, 52.8, 13.9).orEmpty().ifEmpty { sucher.getFromLocationName(text, 5).orEmpty() }
        funde.map { f ->
            // Bei reinen Adressen steht hier nur die Hausnummer: Dann bleibt der eingegebene Text der Name.
            val name = f.featureName?.takeIf { n -> n.length > 3 && n.any(Char::isLetter) } ?: text.trim()
            eigenerOrt(name, Punkt(f.latitude, f.longitude), f.getAddressLine(0))
        }.distinctBy { it.adresse to it.name }
    } catch (e: IOException) {
        null
    }
}
