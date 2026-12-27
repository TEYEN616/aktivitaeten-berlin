package de.aktivitaeten.app

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import org.json.JSONObject

/** So weit reicht das Wegenetz um den gerundeten Standort, rund 4 km in jede Richtung. */
const val NETZ_LAT = 0.04
const val NETZ_LON = 0.06

/** Ab dieser Richtungsänderung ist es ein Abbiegen, darunter macht der Weg nur eine Kurve. */
private const val KNICK = 35.0
/** Zwei Knicke in diesem Abstand sind einer: Wer nur die Straßenseite wechselt, biegt nicht ab. */
private const val ZUSAMMEN = 25.0
/** So weit vor und hinter einem Knick wird die Richtung gemessen. */
private const val ARM = 12.0

/** [winkel]: links negativ, rechts positiv, null am Ziel. [blick]: Richtung, in die es jetzt geht. [abstand]: Entfernung vom Weg. */
data class Schritt(
    val meter: Double, val winkel: Double?, val strasse: String?, val blick: Double,
    val rest: Double, val gelaufen: Double, val abstand: Double,
)

enum class Wegstand { LAEDT, WEIT, OHNE_NETZ, DA }

/** Ohne [schritt] bleibt nur die Luftlinie, [stand] sagt warum. */
data class Fuehrung(val stand: Wegstand = Wegstand.LAEDT, val schritt: Schritt? = null)

fun Schritt.titel(): String {
    val w = winkel ?: return "Zum Ziel"
    val seite = if (w < 0) "links" else "rechts"
    return when {
        abs(w) > 160 -> "Umkehren"
        abs(w) > 130 -> "Scharf $seite abbiegen"
        abs(w) < 60 -> "Halb $seite abbiegen"
        else -> "${seite.replaceFirstChar(Char::uppercase)} abbiegen"
    }
}

fun Schritt.meterText() = if (winkel != null && meter < 15) "Jetzt" else entfernungText(meter)

private class Knick(val bei: Double, val winkel: Double, val strasse: String?)

/** Ein fertiger Weg. Gerechnet wird in Metern östlich und nördlich der Netzmitte. */
class Route internal constructor(private val netz: Netz, private val xs: DoubleArray, private val ys: DoubleArray, private val ziel: Punkt) {
    private val bis = DoubleArray(xs.size).also { b -> for (i in 1 until b.size) b[i] = b[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) }
    val laenge get() = bis.last()
    private val knicke = knickeFinden()

    /** Der Punkt nach [s] Metern. */
    fun punkt(s: Double) = bei(s).let { netz.punkt(it[0], it[1]) }

    private fun bei(s: Double): DoubleArray {
        if (s <= 0) return doubleArrayOf(xs[0], ys[0])
        if (s >= laenge) return doubleArrayOf(xs.last(), ys.last())
        val i = bis.binarySearch(s).let { if (it >= 0) it else -it - 1 }.coerceAtLeast(1)
        val f = (s - bis[i - 1]) / (bis[i] - bis[i - 1])
        return doubleArrayOf(xs[i - 1] + (xs[i] - xs[i - 1]) * f, ys[i - 1] + (ys[i] - ys[i - 1]) * f)
    }

    private fun grad(von: Double, nach: Double): Double {
        val a = bei(von)
        val b = bei(nach)
        return normiert(Math.toDegrees(kotlin.math.atan2(b[0] - a[0], b[1] - a[1])))
    }

    private fun knickeFinden(): List<Knick> {
        // Direkt am Start und am Ziel sagt ein Knick nichts, da zählen Pfeil und Entfernung.
        val stellen = (1 until xs.size - 1).map { bis[it] }.filter { s ->
            s > 5 && laenge - s > 5 && abs(drehung(grad(s - ARM, s), grad(s, s + ARM))) > KNICK
        }
        val gruppen = mutableListOf<MutableList<Double>>()
        for (s in stellen) {
            val g = gruppen.lastOrNull()
            if (g != null && s - g.last() < ZUSAMMEN && s - g.first() < 2 * ZUSAMMEN) g += s else gruppen += mutableListOf(s)
        }
        return gruppen.mapNotNull { g ->
            val nach = grad(g.last(), g.last() + ZUSAMMEN)
            val winkel = drehung(grad(g.first() - ZUSAMMEN, g.first()), nach)
            if (abs(winkel) < KNICK) return@mapNotNull null
            val p = bei(g.last() + ZUSAMMEN)
            Knick(g.first(), winkel, netz.strasse(p[0], p[1], nach))
        }
    }

    /** Nur der nächste Schritt. [vorher]: bis dahin war man schon, damit ein Weg an sich selbst vorbei nicht zurückspringt. */
    fun schritt(hier: Punkt, vorher: Double): Schritt {
        val x = netz.x(hier)
        val y = netz.y(hier)
        var abstand = Double.MAX_VALUE
        var wertung = Double.MAX_VALUE
        var s = 0.0
        for (i in 1 until xs.size) {
            val t = anteil(x, y, xs[i - 1], ys[i - 1], xs[i], ys[i])
            val d = hypot(xs[i - 1] + (xs[i] - xs[i - 1]) * t - x, ys[i - 1] + (ys[i] - ys[i - 1]) * t - y)
            val da = bis[i - 1] + (bis[i] - bis[i - 1]) * t
            val w = d + abs(da - vorher) * 0.05
            if (w < wertung) { wertung = w; abstand = d; s = da }
        }
        val k = knicke.firstOrNull { it.bei > s + 5 }
        val ende = k?.bei ?: laenge
        val voraus = bei(minOf(s + ZUSAMMEN, maxOf(ende, s + 8)))
        // Das letzte Stück vom Weg zur Tür kennt das Netz nicht.
        val blick = if (k == null && laenge - s < ZUSAMMEN) richtung(hier, ziel)
        else normiert(Math.toDegrees(kotlin.math.atan2(voraus[0] - x, voraus[1] - y)))
        val rest = laenge - s + entfernung(netz.punkt(xs.last(), ys.last()), ziel)
        return Schritt(if (k == null) rest else k.bei - s, k?.winkel, k?.strasse, blick, rest, s, abstand)
    }
}

/** Fußwege aus OpenStreetMap als Netz, nur der größte zusammenhängende Teil. */
class Netz internal constructor(
    val mitte: Punkt, val stand: Long,
    private val xs: DoubleArray, private val ys: DoubleArray,
    /** Je Kante Anfang, Ende, Weg. */
    private val a: IntArray, private val b: IntArray, private val weg: IntArray,
    private val namen: List<String?>, private val faktoren: DoubleArray,
) {
    private val proLon = METER * cos(Math.toRadians(mitte.lat))
    private val kopf = IntArray(xs.size + 1)
    private val kanten = IntArray(a.size * 2)

    init {
        for (e in a.indices) { kopf[a[e] + 1]++; kopf[b[e] + 1]++ }
        for (i in 1 until kopf.size) kopf[i] += kopf[i - 1]
        val frei = kopf.copyOf()
        for (e in a.indices) { kanten[frei[a[e]]++] = e; kanten[frei[b[e]]++] = e }
    }

    fun x(p: Punkt) = (p.lon - mitte.lon) * proLon
    fun y(p: Punkt) = (p.lat - mitte.lat) * METER
    fun punkt(x: Double, y: Double) = Punkt(mitte.lat + y / METER, mitte.lon + x / proLon)
    fun enthaelt(p: Punkt) = abs(p.lat - mitte.lat) < NETZ_LAT && abs(p.lon - mitte.lon) < NETZ_LON

    private fun laenge(e: Int) = hypot(xs[a[e]] - xs[b[e]], ys[a[e]] - ys[b[e]])

    private fun naechsteKante(x: Double, y: Double): Int = a.indices.minBy { abstand(x, y, it) }

    private fun abstand(x: Double, y: Double, e: Int): Double {
        val t = anteil(x, y, xs[a[e]], ys[a[e]], xs[b[e]], ys[b[e]])
        return hypot(xs[a[e]] + (xs[b[e]] - xs[a[e]]) * t - x, ys[a[e]] + (ys[b[e]] - ys[a[e]]) * t - y)
    }

    /** Gehwege haben meist keinen Namen, dann zählt die Straße, neben der sie laufen. */
    internal fun strasse(x: Double, y: Double, grad: Double): String? {
        var bester: String? = null
        var nah = 25.0
        for (e in a.indices) {
            val name = namen[weg[e]] ?: continue
            if (abs(xs[a[e]] - x) > 400 || abs(ys[a[e]] - y) > 400) continue
            val d = abstand(x, y, e)
            if (d >= nah) continue
            val r = Math.toDegrees(kotlin.math.atan2(xs[b[e]] - xs[a[e]], ys[b[e]] - ys[a[e]]))
            if (gleicheRichtung(r, grad, 30.0) || gleicheRichtung(r + 180, grad, 30.0)) { nah = d; bester = name }
        }
        return bester
    }

    /** Kürzester Fußweg (A*). Null, wenn das Netz nicht bis dorthin reicht. */
    fun route(von: Punkt, nach: Punkt): Route? {
        if (a.isEmpty() || !enthaelt(von) || !enthaelt(nach)) return null
        val start = naechsteKante(x(von), y(von))
        val ziel = naechsteKante(x(nach), y(nach))
        val ts = anteil(x(von), y(von), xs[a[start]], ys[a[start]], xs[b[start]], ys[b[start]])
        val tz = anteil(x(nach), y(nach), xs[a[ziel]], ys[a[ziel]], xs[b[ziel]], ys[b[ziel]])
        fun auf(e: Int, t: Double) = Pair(xs[a[e]] + (xs[b[e]] - xs[a[e]]) * t, ys[a[e]] + (ys[b[e]] - ys[a[e]]) * t)
        val (sx, sy) = auf(start, ts)
        val (zx, zy) = auf(ziel, tz)
        if (start == ziel) return Route(this, doubleArrayOf(sx, zx), doubleArrayOf(sy, zy), nach)

        val kosten = DoubleArray(xs.size) { Double.MAX_VALUE }
        val vor = IntArray(xs.size) { -1 }
        val fertig = BooleanArray(xs.size)
        val offen = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        fun merken(n: Int, k: Double, von: Int) {
            if (k >= kosten[n]) return
            kosten[n] = k
            vor[n] = von
            offen += Pair(k + hypot(xs[n] - zx, ys[n] - zy), n)
        }
        val ls = laenge(start) * faktoren[weg[start]]
        val lz = laenge(ziel) * faktoren[weg[ziel]]
        merken(a[start], ls * ts, -1)
        merken(b[start], ls * (1 - ts), -1)
        var bestes = Double.MAX_VALUE
        var letzter = -1
        while (offen.isNotEmpty()) {
            val (schaetzung, n) = offen.poll()!!
            if (schaetzung >= bestes) break
            if (fertig[n]) continue
            fertig[n] = true
            if (n == a[ziel] && kosten[n] + lz * tz < bestes) { bestes = kosten[n] + lz * tz; letzter = n }
            if (n == b[ziel] && kosten[n] + lz * (1 - tz) < bestes) { bestes = kosten[n] + lz * (1 - tz); letzter = n }
            for (i in kopf[n] until kopf[n + 1]) {
                val e = kanten[i]
                merken(if (a[e] == n) b[e] else a[e], kosten[n] + laenge(e) * faktoren[weg[e]], n)
            }
        }
        if (letzter < 0) return null
        val punkte = mutableListOf(Pair(zx, zy))
        var n = letzter
        while (n >= 0) { punkte += Pair(xs[n], ys[n]); n = vor[n] }
        punkte += Pair(sx, sy)
        punkte.reverse()
        // Doppelte Punkte hätten keine Richtung.
        val klar = punkte.filterIndexed { i, p -> i == 0 || hypot(p.first - punkte[i - 1].first, p.second - punkte[i - 1].second) > 0.05 }
            .let { if (it.size > 1) it else listOf(Pair(sx, sy), Pair(zx, zy)) }
        return Route(this, DoubleArray(klar.size) { klar[it].first }, DoubleArray(klar.size) { klar[it].second }, nach)
    }
}

private const val METER = 111_195.0

/** Wo auf der Strecke von a nach b der Punkt am nächsten liegt, 0 bis 1. */
private fun anteil(x: Double, y: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
    val l = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
    return if (l == 0.0) 0.0 else (((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / l).coerceIn(0.0, 1.0)
}

fun netzLesen(json: String, mitte: Punkt, stand: Long): Netz {
    val wege = JSONObject(json).getJSONArray("result")
    val proLon = METER * cos(Math.toRadians(mitte.lat))
    val nummern = HashMap<Long, Int>()
    val xs = ArrayList<Double>()
    val ys = ArrayList<Double>()
    val a = ArrayList<Int>()
    val b = ArrayList<Int>()
    val weg = ArrayList<Int>()
    val namen = ArrayList<String?>()
    val faktoren = ArrayList<Double>()
    for (o in wege.objekte()) {
        fun feld(k: String) = if (o.isNull(k)) null else o.getString(k)
        namen += feld("n")
        faktoren += when {
            // Daneben liegt ein eigener Gehweg.
            feld("f") == "use_sidepath" -> 1.5
            feld("a") in setOf("customers", "destination", "delivery") -> 1.5
            feld("h") == "steps" -> 1.3
            feld("h") in setOf("primary", "secondary", "trunk", "service") -> 1.2
            else -> 1.0
        }
        var letzter = -1
        linieLesen(o.getString("g")) { lat, lon ->
            // Wege hängen zusammen, wo sie genau denselben Punkt haben.
            val n = nummern.getOrPut(lat.toLong() shl 32 or (lon.toLong() and 0xffffffffL)) {
                xs += (lon / 1e6 - mitte.lon) * proLon
                ys += (lat / 1e6 - mitte.lat) * METER
                xs.size - 1
            }
            if (letzter >= 0 && letzter != n) { a += letzter; b += n; weg += namen.size - 1 }
            letzter = n
        }
    }
    val teil = IntArray(xs.size) { it }
    fun wurzel(i: Int): Int {
        var n = i
        while (teil[n] != n) { teil[n] = teil[teil[n]]; n = teil[n] }
        return n
    }
    for (e in a.indices) teil[wurzel(a[e])] = wurzel(b[e])
    val groesse = IntArray(xs.size)
    for (e in a.indices) groesse[wurzel(a[e])]++
    val groesster = groesse.indices.maxByOrNull { groesse[it] } ?: -1
    val bleibt = a.indices.filter { wurzel(a[it]) == groesster }
    return Netz(
        mitte, stand, xs.toDoubleArray(), ys.toDoubleArray(), IntArray(bleibt.size) { a[bleibt[it]] }, IntArray(bleibt.size) { b[bleibt[it]] },
        IntArray(bleibt.size) { weg[bleibt[it]] }, namen, faktoren.toDoubleArray(),
    )
}

/** Googles „Encoded Polyline“ mit 6 Nachkommastellen, in Millionstel Grad. */
private fun linieLesen(s: String, punkt: (Int, Int) -> Unit) {
    var i = 0
    var lat = 0
    var lon = 0
    fun zahl(): Int {
        var wert = 0
        var stelle = 0
        do {
            val c = s[i++].code - 63
            wert = wert or ((c and 31) shl stelle)
            stelle += 5
        } while (c >= 32)
        return if (wert and 1 == 1) (wert shr 1).inv() else wert shr 1
    }
    while (i < s.length) {
        lat += zahl()
        lon += zahl()
        punkt(lat, lon)
    }
}
