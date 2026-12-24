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

/** Zuletzt geladener Bereich. [mitte] ist der gerundete Punkt, nie der genaue Standort. */
data class Bereich(val mitte: Punkt, val stand: Long, val orte: List<Ort>)

class Ortsdaten(private val context: Context) {
    private val datei = File(context.filesDir, "orte.txt")

    fun eisbahnen(): List<Ort> =
        eisbahnenLesen(context.assets.open("eisbahnen.json").use { it.reader().readText() })

    fun gespeichert(): Bereich? = runCatching {
        val (kopf, json) = datei.readText().split("\n", limit = 2)
        val (lat, lon, stand) = kopf.split(";")
        Bereich(Punkt(lat.toDouble(), lon.toDouble()), stand.toLong(), osmLesen(json))
    }.getOrNull()

    /** Lädt den Bereich um den gerundeten Standort. Erst ein vollständiges Ergebnis ersetzt das alte. */
    suspend fun laden(hier: Punkt): Bereich = withContext(Dispatchers.IO) {
        val mitte = gerundet(hier)
        var fehler: Exception? = null
        // Freier Server ohne Garantie: wenige Versuche mit Pausen.
        for (pause in listOf(0L, 8_000L, 20_000L)) {
            delay(pause)
            try {
                val json = abrufen(abfrage(mitte))
                val orte = osmLesen(json).ifEmpty { throw IOException("Keine Orte erhalten") }
                val stand = System.currentTimeMillis()
                val neu = File(datei.path + ".neu")
                neu.writeText("${mitte.lat};${mitte.lon};$stand\n$json")
                if (!neu.renameTo(datei)) throw IOException("Speichern fehlgeschlagen")
                return@withContext Bereich(mitte, stand, orte)
            } catch (e: IOException) {
                fehler = e
            } catch (e: org.json.JSONException) {
                fehler = e
            }
        }
        throw fehler!!
    }

    private fun abrufen(abfrage: String): String {
        val c = URL(SERVER).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", "AktivitaetenApp/0.1 (private Android app, single user)")
            c.outputStream.use { it.write(("data=" + URLEncoder.encode(abfrage, "UTF-8")).toByteArray()) }
            if (c.responseCode != 200) throw IOException("Ortsdienst antwortet mit ${c.responseCode}")
            return c.inputStream.use { it.reader().readText() }
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /**
         * Freier OSM-Dienst von Geofabrik. Apps sind erlaubt, wenn sie sich ausweisen, selten laden und speichern.
         * shortcut: nur für eine Person gedacht; vor einer Veröffentlichung eigenen Server oder bezahlten Zugang nehmen.
         */
        private const val SERVER = "https://postpass.geofabrik.de/api/interpreter"
        private val FELDER = listOf(
            "name", "amenity", "shop", "tourism", "leisure", "natural", "access", "opening_hours", "website",
            "contact:website", "addr:street", "addr:housenumber", "addr:postcode", "addr:city",
        )

        /** Rechteck von rund 9 km in jede Richtung um den gerundeten Punkt. */
        fun abfrage(m: Punkt): String {
            val box = "%.3f,%.3f,%.3f,%.3f".format(Locale.ROOT, m.lon - 0.13, m.lat - 0.08, m.lon + 0.13, m.lat + 0.08)
            val spalten = FELDER.joinToString { "tags->>'$it' AS \"$it\"" }
            return """SELECT osm_type, osm_id, $spalten, ST_PointOnSurface(geom) AS geom
FROM postpass_pointpolygon WHERE geom && ST_MakeEnvelope($box,4326) AND (tags->>'shop' IN ('kiosk','convenience')
OR (tags ? 'name' AND (
tags->>'amenity' IN ('bar','pub','nightclub','biergarten','restaurant','fast_food','cafe','ice_cream','cinema','theatre')
OR tags->>'tourism' IN ('museum','gallery','viewpoint')
OR tags->>'leisure' IN ('park','nature_reserve','swimming_area','water_park','bowling_alley','miniature_golf',
'escape_game','amusement_arcade','ice_rink','sauna')
OR tags->>'natural' = 'beach')))"""
        }
    }
}
