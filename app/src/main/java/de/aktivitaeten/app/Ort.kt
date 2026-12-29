package de.aktivitaeten.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

enum class Kategorie(val titel: String) {
    SPAETI("Späti"), BAR("Bar"), RESTAURANT("Restaurant"), IMBISS("Imbiss"), CAFE("Café"), EIS("Eislaufen"),
    KULTUR("Kultur"), NATUR("Natur"), SPASS("Spiel"), BADEN("Baden"), TERMIN("Veranstaltung"),

    /** Nur aus den erkundeten Orten: Adressen, Läden und Ähnliches. */
    ANDERES("Erkundeter Ort"),

    /** Platten im Freien, nur für die Zufallstour. */
    TISCHTENNIS("Tischtennis");

    val schild get() = Schild.entries.first { this in it.kategorien }
}

/** Ein Schild füllt den ganzen Bildschirm mit seiner Farbe. Ohne Kategorien: zeigt Orte aller Arten. */
enum class Schild(val titel: String, val farbe: Long, val schrift: Long, vararg val kategorien: Kategorie) {
    JETZT("Passt jetzt", 0xFF14213D, 0xFFFFFFFF),
    HEUTE("Heute los", 0xFF1743D1, 0xFFFFFFFF, Kategorie.TERMIN),
    SPAETI("Späti", 0xFFFFC400, 0xFF241C00, Kategorie.SPAETI),
    BAR("Bar", 0xFF5B1A4E, 0xFFFFD9F3, Kategorie.BAR),
    ESSEN("Essen", 0xFFD0301A, 0xFFFFFFFF, Kategorie.RESTAURANT, Kategorie.IMBISS),
    CAFE("Café", 0xFF7A3E1D, 0xFFFFE9D6, Kategorie.CAFE),
    /** Gespeicherte Orte. Der Name GEMERKT bleibt, weil er in gespeicherten Touren steht. */
    GEMERKT("Erkundet", 0xFF0A6B49, 0xFFE2FFF2, Kategorie.ANDERES),
    EIS("Eislaufen", 0xFF5CC8F5, 0xFF00263A, Kategorie.EIS),
    BADEN("Baden", 0xFF00707F, 0xFFFFFFFF, Kategorie.BADEN),
    KULTUR("Kultur", 0xFF4A2A9C, 0xFFEFE7FF, Kategorie.KULTUR),
    NATUR("Natur", 0xFFA8D86B, 0xFF17300A, Kategorie.NATUR),
    SPASS("Spiel", 0xFFFF7A1A, 0xFF2B1100, Kategorie.SPASS, Kategorie.TISCHTENNIS),
}

/** Eislaufen und Baden nur, wenn die Jahreszeit passt. */
fun schilder(monat: Int) = Schild.entries.filter {
    when (it) {
        Schild.EIS -> monat in WINTER
        Schild.BADEN -> monat in 5..9
        else -> true
    }
}

/** Nur bei den recherchierten Eisbahnen gesetzt. */
data class Saison(
    val von: LocalDate?,
    val bis: LocalDate?,
    val sonder: Map<LocalDate, String>,
    val info: String,
    val quelle: String,
    val geprueft: LocalDate,
)

data class Ort(
    val id: String,
    val name: String,
    val kategorie: Kategorie,
    val punkt: Punkt,
    val zeiten: String? = null,
    val adresse: String? = null,
    val link: String? = null,
    val saison: Saison? = null,
    /** Biergärten: Die eingetragenen Zeiten gelten meist nur im Sommer. */
    val nurSommer: Boolean = false,
    /** Nur bei Veranstaltungen gesetzt. */
    val termine: List<Termin> = emptyList(),
    val info: String? = null,
    val kueche: String? = null,
    val draussen: Boolean = false,
    /** Nur bei den Stationen einer Kiez-Tour gesetzt. */
    val kiez: Kiezinfo? = null,
    /** Eigene Notiz zu einem gespeicherten Ort. */
    val notiz: String? = null,
) {
    val art get() = if (kiez != null) "Kiez-Tour" else kategorie.titel

    /** Parks ohne eingetragene Zeiten sind frei zugänglich. */
    val immerOffen get() = kategorie == Kategorie.NATUR && zeiten.isNullOrBlank()

    private val oeffnung by lazy { Oeffnungszeiten.lesen(zeiten) }

    /** Zeiten, die an diesem Tag gelten; null = Saison dafür nicht bekannt. */
    private fun zeitenAm(tag: LocalDate): Oeffnungszeiten? {
        val s = saison ?: return if (nurSommer && tag.monthValue !in 4..9) null else oeffnung
        if (!saisonBekannt(tag)) return null
        val extra = s.sonder[tag] ?: return oeffnung
        // Sonderzeiten gelten für genau diesen Tag, auch wenn er ein Feiertag ist.
        return Oeffnungszeiten.lesen(if (extra.isEmpty()) "" else "Mo-Su,PH $extra")
    }

    /** Recherchierte Termine gelten für eine Saison; ab dem 1. Mai danach ist die nächste unbekannt. */
    private fun saisonBekannt(tag: LocalDate): Boolean {
        val s = saison ?: return true
        val ende = s.bis ?: LocalDate.of(s.geprueft.plusMonths(6).year, 3, 1)
        return tag <= ende
    }

    fun saisonZu(tag: LocalDate): Boolean {
        val s = saison ?: return false
        if (s.von != null && tag < s.von) return true
        return s.bis != null && tag > s.bis && tag < LocalDate.of(s.geprueft.plusMonths(6).year, 9, 1)
    }

    fun status(jetzt: LocalDateTime): Status {
        val tag = jetzt.toLocalDate()
        // Veranstaltung: OFFEN = heute noch, UNBEKANNT = erst an einem späteren Tag.
        if (termine.isNotEmpty()) {
            val t = naechsterTermin(jetzt) ?: return Status.ZU
            return if (t.von.toLocalDate() <= tag) Status.OFFEN else Status.UNBEKANNT
        }
        if (immerOffen) return Status.OFFEN
        if (saisonZu(tag)) return Status.ZU
        return zeitenAm(tag)?.status(jetzt) ?: Status.UNBEKANNT
    }

    /** Kann man es jetzt vorschlagen? Unbekannte Zeiten nur zur üblichen Uhrzeit, Vorstellungen nur bis zum Beginn. */
    fun lohntJetzt(jetzt: LocalDateTime) = if (termine.isNotEmpty()) termine.any { it.lohnt(jetzt) } else when (status(jetzt)) {
        Status.OFFEN -> true
        Status.ZU -> false
        Status.UNBEKANNT -> kategorie.ueblich(jetzt)
    }

    /** Draußen gibt es meist keine Zeiten, dort gilt unbekannt als offen. */
    fun sicherOffen(jetzt: LocalDateTime) =
        if (termine.isNotEmpty()) termine.any { it.lohnt(jetzt) && it.uhrzeit }
        else status(jetzt) == Status.OFFEN || status(jetzt) == Status.UNBEKANNT && kategorie in DRAUSSEN

    /** Wann ein geschlossener Ort in den nächsten 7 Tagen wieder öffnet; null = nicht bekannt. */
    fun oeffnet(jetzt: LocalDateTime): String? {
        val heute = jetzt.toLocalDate()
        if (status(jetzt) != Status.ZU || termine.isNotEmpty()) return null
        if (saisonZu(heute)) return heuteText(heute)
        for (n in 0L..7L) {
            val tag = heute.plusDays(n)
            val spannen = zeitenAm(tag)?.spannen(tag) ?: return null
            val start = spannen.map { it.start }.filter { n > 0 || it > jetzt.hour * 60 + jetzt.minute }.minOrNull() ?: continue
            val wann = when (n) { 0L -> "heute"; 1L -> "morgen"; else -> tag.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.GERMAN) }
            return "öffnet $wann um ${uhr(start)} Uhr"
        }
        return null
    }

    /** Zum Beispiel „offen bis 23 Uhr“; null, wenn der Ort nicht offen ist oder das Ende nicht feststeht. */
    fun offenBis(jetzt: LocalDateTime): String? {
        if (status(jetzt) != Status.OFFEN || termine.isNotEmpty() || immerOffen) return null
        val heute = jetzt.toLocalDate()
        val minute = jetzt.hour * 60 + jetzt.minute
        // Nach Mitternacht kann noch die Zeit von gestern gelten.
        val s = listOf(0, 1).flatMap { n -> zeitenAm(heute.minusDays(n.toLong()))?.spannen(heute.minusDays(n.toLong())).orEmpty().map { it.copy(start = it.start - n * 24 * 60, ende = it.ende - n * 24 * 60) } }
            .filter { minute >= it.start && minute < it.ende }.maxByOrNull { it.ende } ?: return null
        // Geht es am nächsten Tag um 0 Uhr weiter, ist 24 Uhr nicht das Ende.
        if (s.ende == 24 * 60 && zeitenAm(heute.plusDays(1))?.spannen(heute.plusDays(1)).orEmpty().any { it.start == 0 }) return null
        return "offen bis ${uhr(s.ende)} Uhr" + if (s.offen) " oder länger" else ""
    }

    fun heuteText(tag: LocalDate): String {
        if (immerOffen) return "immer offen"
        val s = saison
        if (s != null && saisonZu(tag)) {
            return if (s.von != null && tag < s.von) "Saison ab ${datum(s.von)}" else "Saison beendet"
        }
        return zeitenAm(tag)?.heuteText(tag) ?: "Öffnungszeiten unbekannt"
    }
}

fun datum(d: LocalDate) = "${d.dayOfMonth}.${d.monthValue}.${d.year}"

fun eisbahnenLesen(json: String): List<Ort> {
    val wurzel = JSONObject(json)
    val geprueft = LocalDate.parse(wurzel.getString("geprueft"))
    return wurzel.getJSONArray("eisbahnen").objekte().map { o ->
        val sonder = mutableMapOf<LocalDate, String>()
        val s = o.getJSONObject("sonder")
        for (k in s.keys()) {
            val grenzen = k.split("..").map(LocalDate::parse)
            var tag = grenzen.first()
            while (tag <= grenzen.last()) { sonder[tag] = s.getString(k); tag = tag.plusDays(1) }
        }
        Ort(
            id = "eis/" + o.getString("id"),
            name = o.getString("name"),
            kategorie = Kategorie.EIS,
            punkt = Punkt(o.getDouble("lat"), o.getDouble("lon")),
            zeiten = o.getString("zeiten"),
            adresse = o.getString("adresse"),
            link = o.getString("link"),
            saison = Saison(
                von = o.text("von")?.let(LocalDate::parse),
                bis = o.text("bis")?.let(LocalDate::parse),
                sonder = sonder,
                info = o.getString("art") + " · " + o.getString("preis"),
                quelle = o.getString("quelle"),
                geprueft = geprueft,
            ),
        )
    }
}

const val OHNE_NAMEN = "Kiosk ohne Namen"

/** GeoJSON-Antwort von Postpass in Orte umwandeln; Unbrauchbares wird übersprungen. */
fun osmLesen(json: String): List<Ort> = JSONObject(json).getJSONArray("features").objekte().mapNotNull { f ->
    val t = f.getJSONObject("properties")
    val lage = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
    val kategorie = kategorie(t) ?: return@mapNotNull null
    if (t.text("access") in setOf("private", "no")) return@mapNotNull null
    val name = t.text("name") ?: when (kategorie) {
        Kategorie.SPAETI -> OHNE_NAMEN
        Kategorie.TISCHTENNIS -> "Tischtennisplatten"
        else -> return@mapNotNull null
    }
    val strasse = t.text("addr:street")
    Ort(
        id = t.getString("osm_type") + t.getLong("osm_id"),
        name = name,
        kategorie = kategorie,
        punkt = Punkt(lage.getDouble(1), lage.getDouble(0)),
        zeiten = t.text("opening_hours"),
        adresse = strasse?.let {
            val nr = t.text("addr:housenumber")?.let { n -> " $n" }.orEmpty()
            it + nr + t.text("addr:postcode")?.let { plz -> ", $plz ${t.text("addr:city").orEmpty()}".trimEnd() }.orEmpty()
        },
        link = (t.text("website") ?: t.text("contact:website"))?.takeIf { it.startsWith("http") },
        nurSommer = t.text("amenity") == "biergarten",
        kueche = kueche(t.text("cuisine")),
        draussen = t.text("outdoor_seating").let { it != null && it != "no" },
    )
}

private val KUECHEN = mapOf(
    "italian" to "italienisch", "pizza" to "Pizza", "pasta" to "Pasta", "german" to "deutsch", "regional" to "regional", "turkish" to "türkisch",
    "kebab" to "Döner", "falafel" to "Falafel", "lebanese" to "libanesisch", "arab" to "arabisch", "syrian" to "syrisch", "persian" to "persisch",
    "vietnamese" to "vietnamesisch", "asian" to "asiatisch", "chinese" to "chinesisch", "thai" to "thailändisch", "japanese" to "japanisch",
    "sushi" to "Sushi", "ramen" to "Ramen", "korean" to "koreanisch", "indian" to "indisch", "greek" to "griechisch", "spanish" to "spanisch",
    "tapas" to "Tapas", "french" to "französisch", "mexican" to "mexikanisch", "american" to "amerikanisch", "burger" to "Burger",
    "chicken" to "Hähnchen", "fish" to "Fisch", "seafood" to "Meeresfrüchte", "steak_house" to "Steak", "african" to "afrikanisch",
    "ethiopian" to "äthiopisch", "georgian" to "georgisch", "russian" to "russisch", "polish" to "polnisch", "balkan" to "vom Balkan",
    "mediterranean" to "mediterran", "international" to "international", "breakfast" to "Frühstück", "coffee_shop" to "Kaffee",
    "cake" to "Kuchen", "ice_cream" to "Eis", "sandwich" to "Sandwiches", "soup" to "Suppen", "vegetarian" to "vegetarisch", "vegan" to "vegan",
)

/** OSM trennt mehrere Küchen mit Semikolon. Unbekannte englische Wörter fallen weg. */
private fun kueche(t: String?) =
    t?.split(';')?.mapNotNull { KUECHEN[it.trim()] }?.distinct()?.take(3)?.joinToString(", ")?.ifEmpty { null }

private fun kategorie(t: JSONObject): Kategorie? = when (t.text("amenity")) {
    "bar", "pub", "nightclub", "biergarten" -> Kategorie.BAR
    "restaurant" -> Kategorie.RESTAURANT
    "fast_food" -> Kategorie.IMBISS
    "cafe", "ice_cream" -> Kategorie.CAFE
    "cinema", "theatre" -> Kategorie.KULTUR
    else -> when {
        t.text("shop") in setOf("kiosk", "convenience") -> Kategorie.SPAETI
        t.text("tourism") in setOf("museum", "gallery") -> Kategorie.KULTUR
        t.text("leisure") == "ice_rink" -> Kategorie.EIS
        t.text("leisure") == "pitch" && "table_tennis" in t.text("sport").orEmpty() -> Kategorie.TISCHTENNIS
        t.text("leisure") in setOf("swimming_area", "water_park") || t.text("natural") == "beach" -> Kategorie.BADEN
        t.text("leisure") in setOf("park", "nature_reserve") || t.text("tourism") == "viewpoint" -> Kategorie.NATUR
        t.text("leisure") in setOf("bowling_alley", "miniature_golf", "escape_game", "amusement_arcade") -> Kategorie.SPASS
        else -> null
    }
}

/** Recherchierte Eisbahnen haben Vorrang vor OSM-Einträgen derselben Bahn. */
fun zusammenfuehren(osm: List<Ort>, eisbahnen: List<Ort>): List<Ort> =
    eisbahnen + osm.filter { o ->
        o.kategorie != Kategorie.EIS || eisbahnen.none { entfernung(it.punkt, o.punkt) < 300 }
    }

fun JSONArray.objekte() = (0 until length()).map(::getJSONObject)
fun JSONObject.text(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
