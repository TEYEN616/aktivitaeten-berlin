package de.aktivitaeten.app

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Zuletzt geladener Bereich. [mitte] ist der gerundete Punkt, nie der genaue Standort. Nicht [vollstaendig]: von einer älteren App-Version. */
data class Bereich(val mitte: Punkt, val stand: Long, val orte: List<Ort>, val vollstaendig: Boolean = true)

class Ortsdaten(private val context: Context) {
    private val datei = File(context.filesDir, "orte.txt")
    private val stadtdatei = File(context.filesDir, "stadt.txt")
    private val wegedatei = File(context.filesDir, "wege.txt")

    fun eisbahnen(): List<Ort> =
        eisbahnenLesen(context.assets.open("eisbahnen.json").use { it.reader().readText() })

    fun ringbahn(): List<Punkt> = ringLesen(context.assets.open("ringbahn.txt").use { it.reader().readText() })

    fun kiez(): Kiez = kiezLesen(context.assets.open("kiez_boxhagener_platz.json").use { it.reader().readText() })

    fun gespeichert() = lesen(datei)
    fun stadtGespeichert() = lesen(stadtdatei)

    private fun lesen(datei: File): Bereich? = runCatching {
        val (kopf, json) = datei.readText().split("\n", limit = 2)
        val teile = kopf.split(";")
        val (lat, lon, stand) = teile
        Bereich(Punkt(lat.toDouble(), lon.toDouble()), stand.toLong(), osmLesen(json), teile.getOrNull(3) == FASSUNG)
    }.getOrNull()

    /** Lädt den Bereich um den gerundeten Standort. Erst ein vollständiges Ergebnis ersetzt das alte. */
    suspend fun laden(hier: Punkt): Bereich = gerundet(hier).let { holen(datei, it, abfrage(it)) }

    /** Fremde Orte in ganz Berlin, immer dieselbe Anfrage ohne Standort. */
    suspend fun stadtLaden(): Bereich = holen(stadtdatei, STADTMITTE, stadtabfrage())

    private suspend fun holen(datei: File, mitte: Punkt, sql: String): Bereich = withContext(Dispatchers.IO) {
        var fehler: Exception? = null
        // Freier Server ohne Garantie: wenige Versuche mit Pausen.
        for (pause in listOf(0L, 8_000L, 20_000L)) {
            delay(pause)
            try {
                val json = postpass(sql)
                val orte = osmLesen(json).ifEmpty { throw IOException("Keine Orte erhalten") }
                val stand = System.currentTimeMillis()
                sicherSchreiben(datei, "${mitte.lat};${mitte.lon};$stand;$FASSUNG\n$json")
                return@withContext Bereich(mitte, stand, orte)
            } catch (e: IOException) {
                fehler = e
            } catch (e: org.json.JSONException) {
                fehler = e
            }
        }
        throw fehler!!
    }

    fun netzGespeichert(): Netz? = runCatching {
        val (kopf, json) = wegedatei.readText().split("\n", limit = 2)
        val (lat, lon, stand) = kopf.split(";")
        netzLesen(json, Punkt(lat.toDouble(), lon.toDouble()), stand.toLong())
    }.getOrNull()

    /** Fußwege um den gerundeten Standort. Die Route rechnet das Handy, der Dienst erfährt weder Start noch Ziel. */
    suspend fun netzLaden(hier: Punkt): Netz = withContext(Dispatchers.IO) {
        val mitte = gerundet(hier)
        val stand = System.currentTimeMillis()
        val json = postpass(wegeabfrage(mitte), "&" + URLEncoder.encode("options[geojson]", "UTF-8") + "=false")
        val netz = netzLesen(json, mitte, stand)
        sicherSchreiben(wegedatei, "${mitte.lat};${mitte.lon};$stand\n$json")
        netz
    }

    private fun postpass(sql: String, dazu: String = "") =
        http(SERVER, "data=" + URLEncoder.encode(sql, "UTF-8") + dazu, "application/x-www-form-urlencoded")

    companion object {
        /**
         * Freier OSM-Dienst von Geofabrik. Apps sind erlaubt, wenn sie sich ausweisen, selten laden und speichern.
         * shortcut: nur für eine Person gedacht; vor einer Veröffentlichung eigenen Server oder bezahlten Zugang nehmen.
         */
        private const val SERVER = "https://postpass.geofabrik.de/api/interpreter"
        /** Erhöhen, wenn die Abfrage mehr liefert: Dann lädt die App einmal neu. */
        private const val FASSUNG = "2"
        private val FELDER = listOf(
            "name", "amenity", "shop", "tourism", "leisure", "natural", "access", "opening_hours", "website",
            "contact:website", "addr:street", "addr:housenumber", "addr:postcode", "addr:city",
            "cuisine", "outdoor_seating", "sport",
        )

        private const val ZU_FUSS = "('yes','designated','permissive')"

        /** Alles, wo man zu Fuß gehen darf, als kompakte Linien. */
        fun wegeabfrage(m: Punkt): String {
            val box = "%.3f,%.3f,%.3f,%.3f".format(Locale.ROOT, m.lon - NETZ_LON, m.lat - NETZ_LAT, m.lon + NETZ_LON, m.lat + NETZ_LAT)
            return """SELECT tags->>'highway' AS h, tags->>'name' AS n, tags->>'foot' AS f, tags->>'access' AS a,
ST_AsEncodedPolyline(ST_GeometryN(geom,1),6) AS g
FROM postpass_line WHERE geom && ST_MakeEnvelope($box,4326) AND tags->>'highway' IN ('footway','path','pedestrian','steps',
'living_street','residential','service','unclassified','tertiary','tertiary_link','secondary','secondary_link','primary',
'primary_link','track','cycleway','trunk')
AND coalesce(tags->>'foot','') NOT IN ('no','private')
AND (coalesce(tags->>'access','') NOT IN ('no','private') OR tags->>'foot' IN $ZU_FUSS)
AND (tags->>'highway' NOT IN ('cycleway','trunk') OR tags->>'foot' IN $ZU_FUSS)"""
        }

        /** Rechteck von rund 9 km in jede Richtung um den gerundeten Punkt. */
        fun abfrage(m: Punkt): String {
            val box = "%.3f,%.3f,%.3f,%.3f".format(Locale.ROOT, m.lon - 0.13, m.lat - 0.08, m.lon + 0.13, m.lat + 0.08)
            return """${auswahl(box)} AND (tags->>'shop' IN ('kiosk','convenience')
OR (tags->>'leisure' = 'pitch' AND tags->>'sport' LIKE '%table_tennis%')
OR (tags ? 'name' AND (tags->>'amenity' IN ('bar','pub','nightclub','biergarten','restaurant','fast_food','cafe','ice_cream')
OR $FREMDE)))"""
        }

        private val STADTMITTE = Punkt(52.52, 13.40)

        /** Berlin mit Umland. Lokale fehlen, denn die erscheinen nur, wenn man sie selbst gespeichert hat. */
        fun stadtabfrage() = "${auswahl("12.950,52.250,13.950,52.800")} AND tags ? 'name' AND ($FREMDE)"

        private fun auswahl(box: String): String {
            val spalten = FELDER.joinToString { "tags->>'$it' AS \"$it\"" }
            return "SELECT osm_type, osm_id, $spalten, ST_PointOnSurface(geom) AS geom\nFROM postpass_pointpolygon WHERE geom && ST_MakeEnvelope($box,4326)"
        }

        private const val FREMDE = """tags->>'amenity' IN ('cinema','theatre')
OR tags->>'tourism' IN ('museum','gallery','viewpoint')
OR tags->>'leisure' IN ('park','nature_reserve','swimming_area','water_park','bowling_alley','miniature_golf',
'escape_game','amusement_arcade','ice_rink')
OR tags->>'natural' = 'beach'"""
    }
}

/** GET, oder POST mit [inhalt]. */
fun http(adresse: String, inhalt: String? = null, art: String? = null): String {
    val c = URL(adresse).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", "AktivitaetenApp/0.2 (private Android app, single user)")
        if (inhalt != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", art)
            c.outputStream.use { it.write(inhalt.toByteArray()) }
        }
        if (c.responseCode != 200) throw IOException("${c.url.host} antwortet mit ${c.responseCode}")
        return c.inputStream.use { it.reader().readText() }
    } finally {
        c.disconnect()
    }
}

/** Erst eine vollständige neue Datei ersetzt die alte. */
fun sicherSchreiben(datei: File, text: String) {
    val neu = File(datei.path + ".neu")
    neu.writeText(text)
    if (!neu.renameTo(datei)) throw IOException("Speichern fehlgeschlagen")
}
