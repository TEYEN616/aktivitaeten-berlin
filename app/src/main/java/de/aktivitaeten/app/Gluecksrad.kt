package de.aktivitaeten.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** [orte]: die Auswahl, aus der das Los zieht. */
data class Radfeld(val titel: String, val schild: Schild, val orte: List<Treffer>)

/** So weit darf ein erkundeter Ort weg sein, damit ihn das Rad zieht: einmal quer durch die Stadt, nicht bis Paris. */
private const val RADIUS_GEMERKT = 35_000.0

private fun auswahl(orte: List<Ort>, gemerkt: Set<String>, hier: Punkt, jetzt: LocalDateTime, passt: (Ort) -> Boolean) = orte
    .filter { passt(it) && it.name != OHNE_NAMEN && it.lohntJetzt(jetzt) }
    .map { Treffer(it, entfernung(hier, it.punkt), richtung(hier, it.punkt)) }
    .sortedBy { rang(it, gemerkt) + if (it.ort.status(jetzt) == Status.OFFEN) 0.0 else VORTEIL_OFFEN }

/** Nur Ideen, die zu Uhrzeit und Monat passen und für die es einen Ort gibt. Dazu Passendes aus den erkundeten Orten. */
fun radfelder(orte: List<Ort>, gemerkt: Set<String>, hier: Punkt, jetzt: LocalDateTime): List<Radfeld> {
    val passend = IDEEN.filter { it.passt(jetzt) }
    val arten = passend.map { it.kategorie }
    val ideen = passend
        // Nah genug zum Hingehen, aber nicht jedes Mal derselbe Ort.
        .map { idee -> Radfeld(idee.titel, idee.kategorie.schild, auswahl(orte, gemerkt, hier, jetzt) { it.kategorie == idee.kategorie }.take(8)) }
    val erkundet = auswahl(orte, gemerkt, hier, jetzt) { it.id in gemerkt && it.kategorie in arten }.filter { it.entfernung < RADIUS_GEMERKT }
    return (ideen.take(7) + Radfeld("Schon erkundet", Schild.GEMERKT, erkundet)).filter { it.orte.isNotEmpty() }
}

/** Selbst gewählte Arten gelten zu jeder Uhrzeit, solange nicht alles zu hat. */
fun radArten(orte: List<Ort>, gemerkt: Set<String>, hier: Punkt, jetzt: LocalDateTime): List<Radfeld> =
    HAUPTARTEN.map { s -> Radfeld(s.titel, s, auswahl(orte, gemerkt, hier, jetzt) { it.kategorie in s.kategorien }.take(8)) }.filter { it.orte.isNotEmpty() }

private val GEHEIM = Color(0xFF3D64E6)

/** Nachts passt wenig: Dann kommen die Felder mehrfach vor, damit es ein Rad bleibt. */
fun radFuellen(felder: List<Radfeld>): List<Radfeld> =
    if (felder.isEmpty()) felder else List((6 + felder.size - 1) / felder.size) { felder }.flatten()

/** Feld unter dem Zeiger oben. Feld 0 steht bei Winkel 0 mittig oben, die übrigen folgen im Uhrzeigersinn. */
fun radFeld(winkel: Float, anzahl: Int): Int = (-winkel / (360f / anzahl)).roundToInt().mod(anzahl)

/** Endwinkel nach vollen Runden; [versatz] von -0,5 bis 0,5 lässt das Rad nicht immer genau mittig halten. */
fun radZiel(winkel: Float, feld: Int, anzahl: Int, versatz: Float, rechtsherum: Boolean): Float {
    val ziel = -(feld + versatz) * 360f / anzahl
    val runden = floor(winkel / 360f) + if (rechtsherum) 5 else -5
    return (ziel + 360f).mod(360f) + runden * 360f
}

val AUSROLLEN = CubicBezierEasing(0.1f, 0.6f, 0.1f, 1f)

@Composable
fun RadSeite(a: Ansicht, erlaubt: Boolean, erlauben: () -> Unit, vonSelbst: Boolean, zurueck: () -> Unit, details: (Ort) -> Unit, zumKompass: (Ort) -> Unit) {
    var gewaehlt by rememberSaveable { mutableStateOf(emptyList<Schild>()) }
    val rad = if (gewaehlt.isEmpty()) a.rad else a.radArten.filter { it.schild in gewaehlt }
    var felder by remember { mutableStateOf(radFuellen(rad)) }
    var dreht by remember { mutableStateOf(false) }
    var ergebnis by remember { mutableStateOf<Treffer?>(null) }
    val winkel = remember { Animatable(0f) }
    val lauf = rememberCoroutineScope()
    val fuehlen = LocalHapticFeedback.current
    val gemerkt by rememberUpdatedState(a.gemerkt)

    // Beim Drehen und solange ein Ergebnis steht, darf sich das Rad nicht unter dem Zeiger ändern.
    LaunchedEffect(rad, dreht, ergebnis) { if (!dreht && ergebnis == null) felder = radFuellen(rad) }
    LaunchedEffect(felder.size) {
        if (felder.size > 1) snapshotFlow { radFeld(winkel.value, felder.size) }.distinctUntilChanged().drop(1)
            .collect { fuehlen.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }

    val drehen = { rechtsherum: Boolean ->
        if (!dreht && rad.isNotEmpty()) {
            val neu = radFuellen(rad)
            felder = neu
            dreht = true
            ergebnis = null
            lauf.launch {
                val feld = Random.nextInt(neu.size)
                winkel.animateTo(radZiel(winkel.value, feld, neu.size, Random.nextFloat() * 0.7f - 0.35f, rechtsherum), tween(4500, easing = AUSROLLEN))
                ergebnis = mischen(neu[feld].orte) { it.ort.id in gemerkt }.first()
                dreht = false
            }
        }
    }

    var gestartet by rememberSaveable { mutableStateOf(!vonSelbst) }
    LaunchedEffect(rad.isEmpty()) {
        if (!gestartet && rad.isNotEmpty()) { gestartet = true; drehen(true) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Glücksrad", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
            Knopf("Kompass", R.drawable.ic_kompass, klick = zurueck)
        }
        if (a.hier == null) return@Column StandortHinweis(erlaubt, erlauben, Modifier.weight(1f))
        if (felder.isEmpty()) {
            val rat = if (gewaehlt.isEmpty()) "Gerade ist nichts Passendes geladen. Schau später noch einmal vorbei." else "Davon hat gerade nichts offen. Nimm etwas dazu."
            Text(rat, Modifier.weight(1f).padding(20.dp), style = MaterialTheme.typography.headlineSmall)
            return@Column Lustauswahl(gewaehlt) { gewaehlt = it }
        }
        Rad(felder, winkel, dreht, drehen, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp))
        val unten = felder[radFeld(winkel.value, felder.size)]
        val fund = ergebnis
        // Feste Mindesthöhen, damit das Rad beim Drehen nicht springt.
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 124.dp)) {
            Text(unten.titel, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (fund == null) {
                Text(if (dreht) "Mal sehen …" else "Tippe auf das Rad oder wische es an.", style = MaterialTheme.typography.titleLarge)
            } else {
                Column(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Details öffnen") { details(fund.ort) }.heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(fund.ort.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${entfernungText(fund.entfernung)}, ${statusText(fund.ort, a.jetzt)}", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (fund != null) Knopf("Weg dorthin", gewaehlt = null, voll = true) { zumKompass(fund.ort) }
            if (!dreht) Knopf(if (fund == null) "Drehen" else "Nochmal drehen", gewaehlt = null, voll = fund == null) { drehen(true) }
        }
        Lustauswahl(gewaehlt) { if (!dreht) { gewaehlt = it; ergebnis = null } }
    }
}

/** Was ins Glücksrad kommt, mit denselben Symbolen wie am Kompass. */
@Composable
private fun Lustauswahl(gewaehlt: List<Schild>, waehlen: (List<Schild>) -> Unit) {
    val schrift = LocalContentColor.current
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Worauf hast du Lust?", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HAUPTARTEN.forEach { s ->
                val an = s in gewaehlt
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(if (an) schrift else Color.Transparent).border(1.5.dp, schrift, CircleShape)
                        .toggleable(an, role = Role.Switch) { waehlen(if (an) gewaehlt - s else gewaehlt + s) },
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(s.bild), s.titel, Modifier.size(26.dp), tint = if (an) LocalSchildfarbe.current else schrift) }
            }
        }
    }
}

/** [geheim]: Fragezeichen statt Arten, damit das Rad nichts verrät. */
@Composable
fun Rad(felder: List<Radfeld>, winkel: Animatable<Float, *>, dreht: Boolean, drehen: (Boolean) -> Unit, modifier: Modifier, geheim: Boolean = false) {
    val rand = LocalSchildfarbe.current
    val zeiger = LocalContentColor.current
    val bilder = Schild.entries.associateWith { painterResource(it.bild) }
    val messer = rememberTextMeasurer()
    val lauf = rememberCoroutineScope()
    val gesperrt by rememberUpdatedState(dreht)
    val start by rememberUpdatedState(drehen)
    var gezogen by remember { mutableFloatStateOf(0f) }
    val beschreibung = if (geheim) "Glücksrad mit geheimen Zielen" else "Glücksrad mit " + felder.map { it.titel }.distinct().joinToString(", ")
    Canvas(
        modifier.semantics { contentDescription = beschreibung }.pointerInput(Unit) { detectTapGestures { start(true) } }.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { gezogen = 0f },
                onDragEnd = { if (abs(gezogen) > 8f) start(gezogen > 0) },
            ) { c, _ ->
                if (gesperrt) return@detectDragGestures
                fun grad(p: Offset) = Math.toDegrees(atan2(p.y - size.height / 2.0, p.x - size.width / 2.0))
                val schritt = drehung(grad(c.previousPosition), grad(c.position)).toFloat()
                gezogen += schritt
                lauf.launch { if (!gesperrt) winkel.snapTo(winkel.value + schritt) }
            }
        },
    ) {
        val r = size.minDimension / 2 - 10.dp.toPx()
        val bogen = 360f / felder.size
        val ecke = Offset(center.x - r, center.y - r)
        felder.forEachIndexed { i, f ->
            rotate(winkel.value + i * bogen) {
                drawArc(if (geheim && i % 2 == 1) GEHEIM else Color(f.schild.farbe), -90f - bogen / 2, bogen, true, ecke, Size(2 * r, 2 * r))
                val schrift = Color(f.schild.schrift)
                if (geheim) {
                    val t = messer.measure("?", TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 44.dp.toSp()))
                    drawText(t, schrift, Offset(center.x - t.size.width / 2f, center.y - r * 0.8f))
                    return@rotate
                }
                val g = 34.dp.toPx()
                translate(center.x - g / 2, center.y - r * 0.8f) {
                    with(bilder.getValue(f.schild)) { draw(Size(g, g), colorFilter = ColorFilter.tint(schrift)) }
                }
                val t = messer.measure(f.schild.titel, TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 17.dp.toSp()))
                drawText(t, schrift, Offset(center.x - t.size.width / 2f, center.y - r * 0.8f + g + 2.dp.toPx()))
            }
        }
        // Trennlinien zuletzt, sonst übermalt sie das nächste Feld.
        if (felder.size > 1) for (i in felder.indices) rotate(winkel.value + (i + 0.5f) * bogen) {
            drawLine(rand, center, Offset(center.x, center.y - r - 1), 3.dp.toPx())
        }
        drawCircle(rand, r * 0.16f)
        drawCircle(zeiger, r * 0.09f)
        val b = 15.dp.toPx()
        val spitze = Path().apply {
            moveTo(center.x, center.y - r + 22.dp.toPx())
            lineTo(center.x - b, center.y - r - 10.dp.toPx())
            lineTo(center.x + b, center.y - r - 10.dp.toPx())
            close()
        }
        drawPath(spitze, rand, style = androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx()))
        drawPath(spitze, zeiger)
    }
}
