package de.aktivitaeten.app

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun JetztSeite(
    modell: AppModell,
    a: Ansicht,
    laden: Ladestand,
    erlaubt: Boolean,
    erlauben: () -> Unit,
    zumKompass: (Ort) -> Unit,
    alle: (Kategorie) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
                Text(
                    DateTimeFormatter.ofPattern("EEEE, d. MMMM · H:mm", Locale.GERMAN).format(a.jetzt),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Was passt jetzt?", style = MaterialTheme.typography.headlineLarge)
                if (sonderzeitenWahrscheinlich(a.jetzt.toLocalDate())) {
                    Text(
                        "Feiertagszeit: Viele Orte haben heute andere Zeiten. Schau vorher auf die Webseite.",
                        Modifier.padding(top = 6.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (a.hier == null) item { StandortHinweis(erlaubt, erlauben) }
        items(a.vorschlaege, key = { it.idee.titel }) { v ->
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Punktfarbe(v.idee.kategorie, 14)
                        Spacer(Modifier.width(10.dp))
                        Text(v.idee.titel, style = MaterialTheme.typography.titleLarge)
                    }
                    Text(v.idee.grund, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val ort = v.ort
                    if (ort == null) {
                        Text("Gerade nichts Offenes in den geladenen Orten.", Modifier.padding(top = 8.dp))
                    } else {
                        Column(Modifier.fillMaxWidth().clickable { modell.detail.value = ort }.padding(vertical = 8.dp)) {
                            Text(ort.name, fontWeight = FontWeight.SemiBold)
                            val weit = v.entfernung?.let { entfernungText(it) + " · " }.orEmpty()
                            Text(weit + statusText(ort, a.jetzt), color = statusFarbe(ort, a.jetzt))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ort != null && a.hier != null) Button({ zumKompass(ort) }) { Text("Kompass dorthin") }
                        TextButton({ alle(v.idee.kategorie) }) { Text("Alle ansehen") }
                    }
                }
            }
        }
        if (eislaufenSpaeter(a.jetzt)) item {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Punktfarbe(Kategorie.EIS, 14)
                Text("Eislaufen: am Tag wieder, Saison bis März", Modifier.weight(1f).padding(horizontal = 10.dp))
                TextButton({ alle(Kategorie.EIS) }) { Text("Eisbahnen") }
            }
        }
        item { DatenZeile(laden, a.hier != null, modell::aktualisieren) }
    }
}

@Composable
fun KartenSeite(modell: AppModell, a: Ansicht, laden: Ladestand, erlaubt: Boolean, erlauben: () -> Unit) {
    var liste by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(8.dp))
        FilterZeile(a.filter, modell::filterAendern)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            listOf("Karte", "Liste").forEachIndexed { i, titel ->
                SegmentedButton(liste == (i == 1), { liste = i == 1 }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(titel) }
            }
        }
        if (a.hier == null) StandortHinweis(erlaubt, erlauben)
        when {
            !liste -> Karte(modell, a, Modifier.weight(1f).fillMaxWidth())
            a.hier != null && a.treffer.isEmpty() -> Leer(a.filter, Modifier.weight(1f))
            else -> LazyColumn(Modifier.weight(1f)) {
                items(a.treffer.take(200), key = { it.ort.id }) { t -> OrtZeile(t, a.jetzt) { modell.detail.value = t.ort } }
            }
        }
        DatenZeile(laden, a.hier != null, modell::aktualisieren)
    }
}

@Composable
private fun Leer(f: Filter, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        val rat = if (f.nurOffen) "Viele Orte haben unbekannte Zeiten: Schalte „Jetzt geöffnet“ aus." else "Wähle eine größere Entfernung oder eine andere Art."
        Text("Nichts gefunden. $rat", textAlign = TextAlign.Center)
    }
}

@Composable
fun KompassSeite(modell: AppModell, a: Ansicht, laden: Ladestand, erlaubt: Boolean, erlauben: () -> Unit) {
    val ziel = a.ziel
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
        item { FilterZeile(a.filter, modell::filterAendern) }
        when {
            a.hier == null -> item { StandortHinweis(erlaubt, erlauben) }
            ziel == null -> item { Leer(a.filter) }
            else -> {
                item { Zielanzeige(modell, a, ziel) }
                if (a.aufDemWeg.isNotEmpty()) item {
                    Text(
                        "Auf dem Weg Richtung ${himmelsrichtung(ziel.richtung)}",
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(a.aufDemWeg, key = { it.ort.id }) { t -> OrtZeile(t, a.jetzt) { modell.detail.value = t.ort } }
            }
        }
        item { DatenZeile(laden, a.hier != null, modell::aktualisieren) }
    }
}

@Composable
private fun Zielanzeige(modell: AppModell, a: Ansicht, ziel: Treffer) {
    val standort by modell.hier.collectAsStateWithLifecycle()
    val kompass by rememberKompass(standort?.let {
        GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(), it.altitude.toFloat(), System.currentTimeMillis()).declination
    } ?: 0f)
    val da = ziel.entfernung < 30
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Zifferblatt(kompass.grad, ziel.richtung, Modifier.widthIn(max = 300.dp).fillMaxWidth(0.72f).aspectRatio(1f).padding(top = 12.dp))
        Text(
            if (da) "Du bist da" else entfernungText(ziel.entfernung),
            style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.ExtraBold,
        )
        if (a.geheim && !da) {
            Text("Überraschung", style = MaterialTheme.typography.titleLarge)
            TextButton(modell::verraten) { Text("Ziel verraten") }
        } else {
            Column(Modifier.clickable { modell.detail.value = ziel.ort }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ziel.ort.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(
                    "${ziel.ort.kategorie.titel} · ${statusText(ziel.ort, a.jetzt)}",
                    color = statusFarbe(ziel.ort, a.jetzt),
                )
            }
        }
        val genau = standort?.accuracy ?: 0f
        val hinweis = when {
            genau > 200 -> "Standort nur auf ${entfernungText(genau.toDouble())} genau: Erlaube „Genauer Standort“ oder geh ans Fenster."
            !kompass.vorhanden -> "Kein Kompasssensor: Die Nadel gilt, wenn du nach Norden schaust."
            kompass.ungenau -> "Kompass ungenau: Bewege das Handy ein paar Mal in Form einer Acht."
            else -> "Luftlinie nach ${himmelsrichtung(ziel.richtung)}. Handy flach halten."
        }
        Text(hinweis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(modell::aufGutGlueck) { Text("Auf gut Glück") }
            OutlinedButton(modell::naechstesZiel) { Text("Anderer Ort") }
        }
    }
}

@Composable
private fun Zifferblatt(blick: Float, richtung: Double, modifier: Modifier) {
    // Fortlaufende Winkel, damit die Nadel über Norden den kurzen Weg nimmt.
    val rose = remember { Animatable(-blick) }
    val nadel = remember { Animatable((richtung - blick).toFloat()) }
    LaunchedEffect(blick) {
        rose.animateTo(rose.value + drehung(rose.value.toDouble(), -blick.toDouble()).toFloat(), spring(stiffness = 120f))
    }
    LaunchedEffect(blick, richtung) {
        nadel.animateTo(nadel.value + drehung(nadel.value.toDouble(), richtung - blick).toFloat(), spring(stiffness = 120f))
    }
    val farben = MaterialTheme.colorScheme
    val schrift = MaterialTheme.typography.titleMedium
    val messer = rememberTextMeasurer()
    val beschreibung = "Ziel im ${himmelsrichtung(richtung)}"
    Canvas(modifier.semantics { contentDescription = beschreibung }) {
        val r = size.minDimension / 2
        drawCircle(farben.surfaceContainer, r)
        drawCircle(farben.outline, r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        for (i in 0 until 72) rotate(rose.value + i * 5f) {
            val lang = i % 18 == 0
            drawLine(
                farben.outline, Offset(center.x, center.y - r + 6.dp.toPx()),
                Offset(center.x, center.y - r + (if (lang) 16 else 11).dp.toPx()), (if (lang) 3 else 1).dp.toPx(),
            )
        }
        listOf("N", "O", "S", "W").forEachIndexed { i, b ->
            rotate(rose.value + i * 90f) {
                val t = messer.measure(b, schrift)
                drawText(t, if (i == 0) Signal else farben.onSurfaceVariant, Offset(center.x - t.size.width / 2f, center.y - r + 20.dp.toPx()))
            }
        }
        rotate(nadel.value) {
            val halb = r * 0.13f
            val spitze = Path().apply {
                moveTo(center.x, center.y - r * 0.66f); lineTo(center.x + halb, center.y); lineTo(center.x - halb, center.y); close()
            }
            val ende = Path().apply {
                moveTo(center.x, center.y + r * 0.42f); lineTo(center.x + halb, center.y); lineTo(center.x - halb, center.y); close()
            }
            drawPath(ende, farben.outline)
            drawPath(spitze, Signal)
        }
        drawCircle(farben.surfaceContainer, r * 0.045f)
    }
}

private data class Kompass(val grad: Float = 0f, val vorhanden: Boolean = true, val ungenau: Boolean = false)

/** Blickrichtung gegen geografisch Nord; [abweichung] gleicht die magnetische Missweisung aus. */
@Composable
private fun rememberKompass(abweichung: Float): State<Kompass> {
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
