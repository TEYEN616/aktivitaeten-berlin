package de.aktivitaeten.app

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Startseite: ein Schild mit einem Pfeil. Farbe = Art des Ortes. */
@Composable
fun SchildSeite(modell: AppModell, a: Ansicht, laden: Ladestand, erlaubt: Boolean, erlauben: () -> Unit, zurKarte: () -> Unit, zumRad: () -> Unit, zurTour: () -> Unit) {
    val tour by modell.tour.collectAsStateWithLifecycle()
    val ziel = a.ziel
    var wegOffen by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    a.idee != null -> a.idee.titel
                    a.farbschild == Schild.HEUTE && ziel != null && ziel.ort.status(a.jetzt) != Status.OFFEN -> "Demnächst"
                    else -> a.farbschild.titel
                },
                Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Knopf("Karte", R.drawable.ic_karte, zurKarte)
        }
        when {
            a.hier == null -> StandortHinweis(erlaubt, erlauben, Modifier.weight(1f))
            ziel == null -> Leer(a.filter, laden, Modifier.weight(1f))
            else -> Wegweiser(modell, a, ziel, Modifier.weight(1f)) { wegOffen = true }
        }
        if (a.hier != null) FlowRow(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Knopf("Glücksrad", R.drawable.ic_rad, zumRad)
            if (ziel != null) Knopf(if (a.idee != null) "Andere Idee" else "Anderer Ort", klick = modell::naechstesZiel)
            // Ausgefüllt, solange eine Tour läuft.
            Knopf("Tour", gewaehlt = null, voll = tour != null, klick = zurTour)
        }
        SchildLeiste(a, modell::schildWaehlen, Modifier.navigationBarsPadding())
    }
    if (wegOffen && ziel != null) AufDemWeg(a, ziel, { wegOffen = false }) { wegOffen = false; modell.detail.value = it }
}

@Composable
private fun Wegweiser(modell: AppModell, a: Ansicht, ziel: Treffer, modifier: Modifier, wegZeigen: () -> Unit) {
    val standort by modell.hier.collectAsStateWithLifecycle()
    val kompass by rememberKompass(standort)
    val da = ziel.entfernung < 30
    Column(modifier.fillMaxWidth()) {
        Pfeil(kompass.grad, ziel.richtung, da, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp))
        Column(Modifier.padding(horizontal = 20.dp)) {
            // Feste Größe: Die Zahl soll auch bei großer Systemschrift in die Zeile passen.
            val gross = with(LocalDensity.current) { (if (da) 84.dp else 108.dp).toSp() }
            Text(
                if (da) "Du bist da" else entfernungText(ziel.entfernung),
                style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = gross, lineHeight = gross), maxLines = 1,
            )
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Details öffnen") { modell.detail.value = ziel.ort }.heightIn(min = 48.dp)) {
                Text(ziel.ort.name, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(schildStatus(ziel.ort, a), style = MaterialTheme.typography.titleLarge)
            }
            if (a.aufDemWeg.isNotEmpty() && !da) {
                val n = a.aufDemWeg.size
                Box(Modifier.clickable(onClick = wegZeigen).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    Text(if (n == 1) "1 Ort auf dem Weg" else "$n Orte auf dem Weg", textDecoration = TextDecoration.Underline)
                }
            }
            val hinweis = kompassHinweis(standort, kompass) ?: when {
                sonderzeitenWahrscheinlich(a.jetzt.toLocalDate()) -> "Feiertagszeit: Schau vorher nach, ob wirklich offen ist."
                else -> "Luftlinie. Halte das Handy flach."
            }
            Text(hinweis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Null, wenn Standort und Kompass in Ordnung sind. */
fun kompassHinweis(standort: Location?, kompass: Kompass): String? {
    val genau = standort?.accuracy ?: 0f
    return when {
        genau > 200 -> "Standort nur auf ${entfernungText(genau.toDouble())} genau. Erlaube „Genauer Standort“ oder geh ans Fenster."
        !kompass.vorhanden -> "Kein Kompasssensor: Der Pfeil gilt, wenn du nach Norden schaust."
        kompass.ungenau -> "Kompass ungenau: Bewege das Handy ein paar Mal in Form einer Acht."
        else -> null
    }
}

private fun schildStatus(o: Ort, a: Ansicht): String {
    val text = statusText(o, a.jetzt)
    if (o.termine.isNotEmpty() || o.status(a.jetzt) != Status.ZU) return text
    return "$text, morgen: ${o.heuteText(a.jetzt.toLocalDate().plusDays(1))}"
}

@Composable
fun Pfeil(blick: Float, richtung: Double, da: Boolean, modifier: Modifier) {
    // Fortlaufender Winkel, damit der Pfeil über Norden den kurzen Weg nimmt.
    val winkel = remember { Animatable((richtung - blick).toFloat()) }
    LaunchedEffect(blick, richtung) {
        winkel.animateTo(winkel.value + drehung(winkel.value.toDouble(), richtung - blick).toFloat(), spring(stiffness = 120f))
    }
    val farbe = LocalContentColor.current
    val beschreibung = if (da) "Ziel erreicht" else "Ziel im ${himmelsrichtung(richtung)}"
    Canvas(modifier.semantics { contentDescription = beschreibung }) {
        val r = size.minDimension / 2
        if (da) return@Canvas drawCircle(farbe, r * 0.6f)
        fun p(x: Float, y: Float) = Offset(center.x + x * r, center.y + y * r)
        rotate(winkel.value) {
            // Alle Ecken liegen im Kreis, so wird beim Drehen nichts abgeschnitten.
            val ecken = listOf(p(0f, -1f), p(0.77f, -0.12f), p(0.27f, -0.12f), p(0.27f, 0.96f), p(-0.27f, 0.96f), p(-0.27f, -0.12f), p(-0.77f, -0.12f))
            drawPath(Path().apply { ecken.forEachIndexed { i, e -> if (i == 0) moveTo(e.x, e.y) else lineTo(e.x, e.y) }; close() }, farbe)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AufDemWeg(a: Ansicht, ziel: Treffer, zu: () -> Unit, klick: (Ort) -> Unit) {
    ModalBottomSheet(onDismissRequest = zu) {
        LazyColumn(Modifier.navigationBarsPadding()) {
            item {
                Text(
                    "Auf dem Weg Richtung ${himmelsrichtung(ziel.richtung)}",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.headlineSmall,
                )
            }
            items(a.aufDemWeg, key = { it.ort.id }) { t -> OrtZeile(t, a.jetzt) { klick(t.ort) } }
        }
    }
}

@Composable
private fun Leer(f: Filter, laden: Ladestand, modifier: Modifier = Modifier) {
    val rat = when {
        f.nurOffen -> "Gerade nichts sicher geöffnet. Tippe auf „Offen“, um alle zu sehen."
        f.schild == Schild.GEMERKT -> "Noch nichts gemerkt. Öffne einen Ort und tippe auf „Merken“."
        f.schild == Schild.HEUTE && laden.termineLaden -> "Veranstaltungen werden geladen …"
        f.schild == Schild.HEUTE -> "Keine Veranstaltungen geladen. Prüfe das Internet und tippe unter „Karte“ auf „Aktualisieren“."
        laden.laedt -> "Orte werden geladen …"
        laden.fehler -> "Der Ortsdienst ist gerade nicht erreichbar. Tippe unter „Karte“ auf „Aktualisieren“."
        else -> "Hier in der Nähe nichts gefunden. Wähle unten ein anderes Schild."
    }
    Box(modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.CenterStart) {
        Text(rat, style = MaterialTheme.typography.headlineSmall)
    }
}

/** Karte oder Liste. Bedient wird unten, oben bleibt alles frei. */
@Composable
fun KartenSeite(modell: AppModell, a: Ansicht, laden: Ladestand, erlaubt: Boolean, erlauben: () -> Unit, zumKompass: () -> Unit) {
    var liste by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        when {
            !liste -> Karte(modell, a, Modifier.weight(1f).fillMaxWidth())
            a.hier == null -> StandortHinweis(erlaubt, erlauben, Modifier.weight(1f).statusBarsPadding())
            a.treffer.isEmpty() -> Leer(a.filter, laden, Modifier.weight(1f).statusBarsPadding())
            else -> Flaeche(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.onBackground, Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
                    items(a.treffer.take(200), key = { it.ort.id }) { t -> OrtZeile(t, a.jetzt) { modell.detail.value = t.ort } }
                }
            }
        }
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Knopf("Kompass", R.drawable.ic_kompass, zumKompass)
            if (liste) Knopf("Karte", R.drawable.ic_karte) { liste = false } else Knopf("Liste", R.drawable.ic_liste) { liste = true }
            Knopf("Offen", gewaehlt = a.filter.nurOffen, klick = modell::nurOffeneUmschalten)
        }
        DatenZeile(laden) { modell.aktualisieren(vonHand = true) }
        SchildLeiste(a, modell::schildWaehlen, Modifier.navigationBarsPadding(), aufKarte = true)
    }
}

data class Kompass(val grad: Float = 0f, val vorhanden: Boolean = true, val ungenau: Boolean = false)

/** Blickrichtung gegen geografisch Nord; der Standort gleicht die magnetische Missweisung aus. */
@Composable
fun rememberKompass(standort: Location?): State<Kompass> {
    val abweichung = standort?.let {
        GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(), it.altitude.toFloat(), System.currentTimeMillis()).declination
    } ?: 0f
    val sensoren = LocalContext.current.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    val stand = remember { mutableStateOf(Kompass()) }
    DisposableEffect(abweichung) {
        val sensor = sensoren.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val hoerer = object : SensorEventListener {
            val matrix = FloatArray(9)
            val lage = FloatArray(3)
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, e.values)
                SensorManager.getOrientation(matrix, lage)
                val grad = normiert(Math.toDegrees(lage[0].toDouble()) + abweichung).toFloat()
                stand.value = stand.value.copy(grad = grad)
            }
            override fun onAccuracyChanged(s: Sensor?, genau: Int) {
                stand.value = stand.value.copy(ungenau = genau <= SensorManager.SENSOR_STATUS_ACCURACY_LOW)
            }
        }
        if (sensor == null) stand.value = Kompass(vorhanden = false)
        else sensoren.registerListener(hoerer, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensoren.unregisterListener(hoerer) }
    }
    return stand
}
