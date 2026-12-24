package de.aktivitaeten.app

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class Punkt(val lat: Double, val lon: Double)

/** Luftlinie in Metern (Haversine). */
fun entfernung(a: Punkt, b: Punkt): Double {
    val p1 = Math.toRadians(a.lat)
    val p2 = Math.toRadians(b.lat)
    val h = sin((p2 - p1) / 2).pow(2) +
        cos(p1) * cos(p2) * sin(Math.toRadians(b.lon - a.lon) / 2).pow(2)
    return 2 * 6_371_000.0 * asin(sqrt(h))
}

/** Richtung von a nach b in Grad, 0 = Norden, im Uhrzeigersinn. */
fun richtung(a: Punkt, b: Punkt): Double {
    val p1 = Math.toRadians(a.lat)
    val p2 = Math.toRadians(b.lat)
    val dl = Math.toRadians(b.lon - a.lon)
    return normiert(Math.toDegrees(atan2(sin(dl) * cos(p2), cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl))))
}

fun normiert(grad: Double): Double = ((grad % 360) + 360) % 360

/** Kürzeste Drehung von [von] nach [nach], -180 bis 180. */
fun drehung(von: Double, nach: Double): Double = normiert(nach - von + 180) - 180

fun gleicheRichtung(a: Double, b: Double, toleranz: Double = 25.0) = abs(drehung(a, b)) <= toleranz

fun himmelsrichtung(grad: Double): String =
    listOf("Norden", "Nordosten", "Osten", "Südosten", "Süden", "Südwesten", "Westen", "Nordwesten")[
        (normiert(grad) / 45).roundToInt() % 8,
    ]

fun entfernungText(meter: Double): String = when {
    meter < 1000 -> "${(meter / 10).roundToInt() * 10} m"
    else -> "%.1f km".format(java.util.Locale.GERMANY, meter / 1000)
}

/** Auf ein grobes Raster (rund 2 km) gerundet: Nur diesen Punkt sieht der Ortsdienst. */
fun gerundet(p: Punkt) = Punkt(rasten(p.lat, 0.02), rasten(p.lon, 0.03))

private fun rasten(wert: Double, schritt: Double) =
    ((floor(wert / schritt) + 0.5) * schritt * 1000).roundToInt() / 1000.0
