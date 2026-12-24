package de.aktivitaeten.app

import java.time.LocalDate
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject

enum class Kategorie(val titel: String, val farbe: Long) {
    SPAETI("Späti", 0xFFE0A100),
    BAR("Bar", 0xFFB5489A),
    RESTAURANT("Restaurant", 0xFFD9482B),
    IMBISS("Imbiss", 0xFFE8752A),
    CAFE("Café", 0xFF9A6A45),
    EIS("Eislaufen", 0xFF2E8FC9),
    KULTUR("Kultur", 0xFF6B5BD0),
    NATUR("Natur", 0xFF3C9455),
    SPASS("Spiel & Sauna", 0xFF1E9C98),
    BADEN("Baden", 0xFF2F6FD6),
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
) {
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
        if (saisonZu(tag)) return Status.ZU
        return zeitenAm(tag)?.status(jetzt) ?: Status.UNBEKANNT
    }

    fun heuteText(tag: LocalDate): String {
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
    val name = t.text("name") ?: if (kategorie == Kategorie.SPAETI) OHNE_NAMEN else return@mapNotNull null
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
    )
}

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
        t.text("leisure") in setOf("swimming_area", "water_park") || t.text("natural") == "beach" -> Kategorie.BADEN
        t.text("leisure") in setOf("park", "nature_reserve") || t.text("tourism") == "viewpoint" -> Kategorie.NATUR
        t.text("leisure") in setOf("bowling_alley", "miniature_golf", "escape_game", "amusement_arcade", "sauna") ->
            Kategorie.SPASS
        else -> null
    }
}

/** Recherchierte Eisbahnen haben Vorrang vor OSM-Einträgen derselben Bahn. */
fun zusammenfuehren(osm: List<Ort>, eisbahnen: List<Ort>): List<Ort> =
    eisbahnen + osm.filter { o ->
        o.kategorie != Kategorie.EIS || eisbahnen.none { entfernung(it.punkt, o.punkt) < 300 }
    }

private fun JSONArray.objekte() = (0 until length()).map(::getJSONObject)
private fun JSONObject.text(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
