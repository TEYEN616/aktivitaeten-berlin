package de.aktivitaeten.app

import android.content.Context
import android.location.Geocoder
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** [endeBekannt] = false: [bis] ist nur geschätzt. [uhrzeit] = false: nur der Tag steht fest. */
data class Termin(val von: LocalDateTime, val bis: LocalDateTime, val uhrzeit: Boolean = true, val endeBekannt: Boolean = true)

/** Vorstellungen haben einen festen Beginn. Bei Ausstellungen und Märkten kann man später dazukommen. */
private val Termin.vorstellung get() = uhrzeit && (!endeBekannt || Duration.between(von, bis) <= Duration.ofHours(5))

/** Heute, noch nicht vorbei und als Vorstellung noch nicht begonnen. */
fun Termin.lohnt(jetzt: LocalDateTime) = bis > jetzt && von.toLocalDate() <= jetzt.toLocalDate() && (von > jetzt || !vorstellung)

/** Läuft schon eine Vorstellung und heute folgt noch eine, zählt die spätere. */
fun Ort.naechsterTermin(jetzt: LocalDateTime) =
    (termine.filter { it.lohnt(jetzt) }.ifEmpty { termine.filter { it.bis > jetzt } }).minByOrNull { it.von }

private val UHR = DateTimeFormatter.ofPattern("H:mm")
private fun uhrText(t: LocalDateTime) = (if (t.minute == 0) "${t.hour}" else UHR.format(t)) + " Uhr"

fun terminText(o: Ort, jetzt: LocalDateTime): String {
    val t = o.naechsterTermin(jetzt) ?: return "vorbei"
    val heute = jetzt.toLocalDate()
    val tag = t.von.toLocalDate()
    return when {
        tag == heute && !t.uhrzeit -> "heute, Uhrzeit unbekannt"
        t.von <= jetzt && t.endeBekannt -> "läuft bis ${uhrText(t.bis)}"
        t.von <= jetzt -> "seit ${uhrText(t.von)}"
        tag == heute -> "beginnt um ${uhrText(t.von)}"
        else -> (if (tag == heute.plusDays(1)) "morgen" else "am ${tag.dayOfMonth}.${tag.monthValue}.") +
            if (t.uhrzeit) " um ${uhrText(t.von)}" else ""
    }
}

/** Nur was man als Ausflug machen würde; Beratung, Kurse und Kindergruppen bleiben draußen. */
private val PASSEND = setOf(
    "Art", "ChristmasTime", "Dance", "Exhibitions", "Festivals", "Lectures", "Music", "Stages", "Walks", "WeeklyMarkets",
)
private val UNPASSEND = setOf("Children", "Seniors")

/** Veranstaltung, deren Adresse noch keinen Punkt auf der Karte hat. */
data class OhnePunkt(val adresse: String, val ort: Ort)

private fun de(o: JSONObject?, feld: String) = o?.optJSONObject(feld)?.text("de")

private fun webadresse(s: String?) = s?.trim()?.let { if (it.startsWith("www.")) "https://$it" else it }?.takeIf { it.startsWith("http") }

/** Verbindet Termine, Beschreibungen und Spielstätten von kulturdaten.berlin. */
fun kulturdatenLesen(termine: List<JSONObject>, angebote: List<JSONObject>, staetten: List<JSONObject>): List<OhnePunkt> {
    val angebot = angebote.associateBy { it.getString("identifier") }
    val staette = staetten.associateBy { it.getString("identifier") }
    fun JSONObject.bezug(feld: String) = optJSONArray(feld)?.optJSONObject(0)?.text("referenceId")
    return termine.filter { it.optString("scheduleStatus") != "event.cancelled" }
        .groupBy { it.bezug("attractions") to it.bezug("locations") }
        .mapNotNull { (ids, gruppe) ->
            val a = angebot[ids.first] ?: return@mapNotNull null
            val s = staette[ids.second] ?: return@mapNotNull null
            val arten = a.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.getString(it).substringAfterLast('.') } }.orEmpty()
            if (arten.none { it in PASSEND } || arten.any { it in UNPASSEND }) return@mapNotNull null
            val name = de(a, "title")?.replace(Regex("""\s*\.{4,}\s*"""), " ")?.trim() ?: return@mapNotNull null
            val adresse = s.optJSONObject("address")?.let { "${it.text("streetAddress") ?: return@mapNotNull null}, ${it.text("postalCode").orEmpty()} Berlin" }
                ?: return@mapNotNull null
            val zeiten = gruppe.mapNotNull { runCatching { termin(it.getJSONObject("schedule")) }.getOrNull() }.distinct()
            if (zeiten.isEmpty()) return@mapNotNull null
            OhnePunkt(
                adresse,
                Ort(
                    id = "kd/${ids.first}/${ids.second}", name = name, kategorie = Kategorie.TERMIN, punkt = Punkt(0.0, 0.0),
                    adresse = listOfNotNull(de(s, "title")?.trim(), adresse).joinToString(", "),
                    link = webadresse(a.text("website")) ?: webadresse(a.optJSONArray("externalLinks")?.optJSONObject(0)?.text("url")),
                    termine = zeiten, info = de(a, "description")?.trim(),
                ),
            )
        }
}

/** Ohne Uhrzeit gilt der Tag bis 22 Uhr, sonst führt der Pfeil nachts noch hin. */
private fun ohneUhrzeit(tag: LocalDate) = Termin(tag.atStartOfDay(), tag.atTime(22, 0), uhrzeit = false, endeBekannt = false)

private fun termin(s: JSONObject): Termin {
    val tag = LocalDate.parse(s.getString("startDate"))
    val von = s.text("startTime")?.let(LocalTime::parse) ?: LocalTime.MIDNIGHT
    val bis = s.text("endTime")?.let(LocalTime::parse) ?: LocalTime.MIDNIGHT
    // 00:00 steht dort für "nicht eingetragen".
    if (von == LocalTime.MIDNIGHT && bis == LocalTime.MIDNIGHT) return ohneUhrzeit(tag)
    if (bis == LocalTime.MIDNIGHT || bis == von) return Termin(tag.atTime(von), tag.atTime(von).plusHours(3), endeBekannt = false)
    return Termin(tag.atTime(von), (if (bis < von) tag.plusDays(1) else tag).atTime(bis))
}

private val TAG_DE = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Straßenfeste und Weihnachtsmärkte von berlin.de. Mehrere Wochenenden stehen dort zeilenweise untereinander. */
fun festeLesen(json: String, art: String, heute: LocalDate): List<OhnePunkt> = JSONObject(json).getJSONArray("index").objekte().mapNotNull { o ->
    fun tage(feld: String) = o.text(feld).orEmpty().lines().mapNotNull { runCatching { LocalDate.parse(it.trim(), TAG_DE) }.getOrNull() }
    val termine = tage("von").zip(tage("bis"))
        // Dauereinträge über Monate sagen nicht, wann wirklich etwas ist.
        .filter { (von, bis) -> bis >= heute && von <= heute.plusDays(VORAUS) && bis >= von && bis <= von.plusDays(60) }
        .flatMap { (von, bis) -> (0..VORAUS).map(heute::plusDays).filter { it in von..bis }.map(::ohneUhrzeit) }
    val name = o.text("bezeichnung") ?: o.text("name")
    val strasse = o.text("strasse")?.lines()?.joinToString(", ") { it.trim() }
    if (termine.isEmpty() || name == null || strasse == null) return@mapNotNull null
    val adresse = "$strasse, ${o.text("plz") ?: o.text("plz_ort").orEmpty()}"
    OhnePunkt(
        adresse,
        Ort(
            id = "$art/${o.get("id")}", name = name.trim(), kategorie = Kategorie.TERMIN, punkt = Punkt(0.0, 0.0), adresse = adresse,
            link = webadresse(o.text("www")), termine = termine,
            info = listOfNotNull((o.text("zeit") ?: o.text("oeffnungszeiten"))?.let { "Zeiten: $it" }, o.text("bemerkungen")).joinToString("\n\n"),
        ),
    )
}

private const val VORAUS = 7L
private const val KULTURDATEN = "https://api-v2.kulturdaten.berlin/api"
private const val MAERKTE = "https://www.berlin.de/sen/web/service/maerkte-feste"

class Veranstaltungen(private val context: Context) {
    private val datei = File(context.filesDir, "termine.json")
    private val adressen = File(context.filesDir, "adressen.json")

    /** Tag der letzten Ladung und die Veranstaltungen. */
    fun gespeichert(): Pair<LocalDate, List<Ort>>? = runCatching {
        val o = JSONObject(datei.readText())
        LocalDate.parse(o.getString("tag")) to o.getJSONArray("orte").objekte().map(::ortLesen)
    }.getOrNull()

    /** Holt die nächsten Tage für ganz Berlin; der eigene Standort wird dabei nicht verschickt. */
    suspend fun laden(heute: LocalDate): List<Ort> = withContext(Dispatchers.IO) {
        val termine = mutableListOf<JSONObject>()
        var seite = 1
        do {
            val d = daten(http("$KULTURDATEN/events?page=$seite&pageSize=500&startDate=$heute&endDate=${heute.plusDays(VORAUS)}"))
            val neue = d.getJSONArray("events").objekte()
            termine += neue
        } while (neue.isNotEmpty() && termine.size < d.getInt("totalCount") && seite++ < 10)
        val angebote = suchen("attractions", termine)
        val staetten = suchen("locations", termine)
        val feste = listOf("strassen-volksfeste", "weihnachtsmaerkte").flatMap { art ->
            // Fällt eine der kleinen Listen aus, bleiben die übrigen Termine nutzbar.
            try {
                festeLesen(http("$MAERKTE/$art/index.php/index/all.json?q="), art, heute)
            } catch (e: IOException) { emptyList() } catch (e: JSONException) { emptyList() }
        }
        val orte = verorten(kulturdatenLesen(termine, angebote, staetten) + feste)
        if (orte.isEmpty()) throw IOException("Keine Veranstaltungen erhalten")
        sicherSchreiben(datei, JSONObject().put("tag", heute.toString()).put("orte", JSONArray(orte.map(::ortSchreiben))).toString())
        orte
    }

    private fun daten(json: String) = JSONObject(json).getJSONObject("data")

    private fun suchen(art: String, termine: List<JSONObject>): List<JSONObject> = termine
        .mapNotNull { it.optJSONArray(art)?.optJSONObject(0)?.text("referenceId") }.distinct().chunked(400)
        .flatMap { ids ->
            val frage = JSONObject().put("searchFilter", JSONObject().put("identifier", JSONObject().put("\$in", JSONArray(ids))))
            daten(http("$KULTURDATEN/$art/search?page=1&pageSize=500", frage.toString(), "application/json")).getJSONArray(art).objekte()
        }

    /** Adressen in Punkte umwandeln (Geocoder des Handys). Jede Adresse wird nur einmal gefragt. */
    @Suppress("DEPRECATION")
    private fun verorten(liste: List<OhnePunkt>): List<Ort> {
        val bekannt = runCatching { JSONObject(adressen.readText()) }.getOrDefault(JSONObject())
        val sucher = Geocoder(context, Locale.GERMANY)
        for (adresse in liste.map { it.adresse }.distinct().filterNot(bekannt::has)) {
            val fund = try {
                sucher.getFromLocationName(adresse, 1, 52.2, 12.9, 52.8, 13.9)?.firstOrNull()
            } catch (e: IOException) { null } ?: continue
            // Nur die Postleitzahl oder "Berlin" getroffen: lieber weglassen als falsch hinzeigen.
            if (fund.featureName == null || fund.featureName == fund.postalCode || fund.featureName == fund.locality) continue
            bekannt.put(adresse, JSONArray(listOf(fund.latitude, fund.longitude)))
        }
        sicherSchreiben(adressen, bekannt.toString())
        return liste.mapNotNull { o ->
            bekannt.optJSONArray(o.adresse)?.let { o.ort.copy(punkt = Punkt(it.getDouble(0), it.getDouble(1))) }
        }
    }
}

/** Die erkundeten Orte. Sie liegen nur auf dem Handy; der Dateiname bleibt, damit nichts verloren geht. */
class Merkliste(context: Context) {
    private val datei = File(context.filesDir, "gemerkt.json")

    /** Eine beschädigte Datei wird zur Seite gelegt statt still überschrieben. */
    fun lesen(): List<Ort> {
        if (!datei.exists()) return emptyList()
        return try {
            orteLesen(datei.readText())
        } catch (e: Exception) {
            datei.renameTo(File(datei.path + ".defekt"))
            emptyList()
        }
    }

    fun schreiben(orte: List<Ort>) = sicherSchreiben(datei, orteSchreiben(orte))
}

fun orteSchreiben(orte: List<Ort>): String = JSONArray(orte.map(::ortSchreiben)).toString()
fun orteLesen(json: String): List<Ort> = JSONArray(json).objekte().map(::ortLesen)

fun ortSchreiben(o: Ort): JSONObject = JSONObject()
    .put("id", o.id).put("name", o.name).put("kategorie", o.kategorie.name).put("lat", o.punkt.lat).put("lon", o.punkt.lon)
    .put("zeiten", o.zeiten).put("adresse", o.adresse).put("link", o.link).put("nurSommer", o.nurSommer).put("info", o.info)
    .put("kueche", o.kueche).put("draussen", o.draussen).put("kiez", o.kiez?.let(::kiezinfoSchreiben)).put("notiz", o.notiz)
    .put("termine", JSONArray(o.termine.map { JSONArray(listOf(it.von.toString(), it.bis.toString(), it.uhrzeit, it.endeBekannt)) }))

fun ortLesen(o: JSONObject) = Ort(
    id = o.getString("id"), name = o.getString("name"), kategorie = Kategorie.valueOf(o.getString("kategorie")),
    punkt = Punkt(o.getDouble("lat"), o.getDouble("lon")), zeiten = o.text("zeiten"), adresse = o.text("adresse"),
    link = o.text("link"), nurSommer = o.optBoolean("nurSommer"), info = o.text("info"),
    kueche = o.text("kueche"), draussen = o.optBoolean("draussen"),
    kiez = o.optJSONObject("kiez")?.let(::kiezinfoLesen), notiz = o.text("notiz"),
    termine = o.getJSONArray("termine").let { t ->
        (0 until t.length()).map(t::getJSONArray).map {
            Termin(LocalDateTime.parse(it.getString(0)), LocalDateTime.parse(it.getString(1)), it.getBoolean(2), it.getBoolean(3))
        }
    },
)
