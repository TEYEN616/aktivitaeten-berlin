package de.aktivitaeten.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.random.Random
import kotlinx.coroutines.launch

/** Zufallstour oder Kiez-Tour: auswählen, drehen, dem Pfeil nachlaufen, an jeder Station eine Karte aufdecken. */
@Composable
fun TourSeite(modell: AppModell, a: Ansicht, erlaubt: Boolean, erlauben: () -> Unit, zurueck: () -> Unit) {
    val tour by modell.tour.collectAsStateWithLifecycle()
    val t = tour
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (t == null) "Tour" else "Station ${t.stelle + 1} von ${t.stationen.size}",
                Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Knopf("Kompass", R.drawable.ic_kompass, klick = zurueck)
        }
        val hier = a.hier
        when {
            t != null && t.aufgedeckt -> Aufgedeckt(modell, a, t)
            hier == null -> StandortHinweis(erlaubt, erlauben, Modifier.weight(1f))
            t == null -> Auswahl(modell, a)
            else -> Unterwegs(modell, t, hier)
        }
    }
}

private val GEHEIMRAD = List(8) { Radfeld("?", Schild.HEUTE, emptyList()) }

@Composable
private fun ColumnScope.Auswahl(modell: AppModell, a: Ansicht) {
    var gewaehlt by rememberSaveable { mutableStateOf(emptyList<Schild>()) }
    var km by rememberSaveable { mutableIntStateOf(4) }
    var imKiez by rememberSaveable { mutableStateOf(false) }
    var thema by rememberSaveable { mutableStateOf<Thema?>(null) }
    val kiez by modell.kiez.collectAsStateWithLifecycle()
    var dreht by remember { mutableStateOf(false) }
    var nichts by remember { mutableStateOf(false) }
    val winkel = remember { Animatable(0f) }
    val lauf = rememberCoroutineScope()

    val drehen = { rechtsherum: Boolean ->
        if (!dreht) {
            dreht = true
            nichts = false
            lauf.launch {
                val wahl = a.tourArten.filter { it in gewaehlt }.ifEmpty { a.tourArten }.toSet()
                val neu = if (imKiez) modell.kiezTourPlanen(thema) else modell.tourPlanen(wahl, km)
                if (neu == null) {
                    nichts = true
                } else {
                    winkel.animateTo(radZiel(winkel.value, Random.nextInt(8), 8, Random.nextFloat() * 0.7f - 0.35f, rechtsherum), tween(3500, easing = AUSROLLEN))
                    modell.tourSetzen(neu)
                }
                dreht = false
            }
        }
    }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Knopf("Zufallstour", gewaehlt = !imKiez) { if (!dreht) { imKiez = false; nichts = false } }
            Knopf("Kiez-Tour", gewaehlt = imKiez) { if (!dreht) { imKiez = true; nichts = false } }
        }
        val k = kiez
        if (imKiez && k != null) {
            Text(k.name, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineMedium)
            val weg = a.hier?.let(k::entfernung) ?: 0.0
            Text(
                if (weg > 1500) "${entfernungText(weg)} von dir. Fahr am besten erst hin." else "Geschichten aus dem Kiez, 1 bis 3 km.",
                Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.titleLarge,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(null) + Thema.entries).forEach { x -> Knopf(x?.titel ?: "Alles", gewaehlt = thema == x) { if (!dreht) thema = x } }
            }
        } else {
            Text("Worauf hast du Lust? Ohne Auswahl ist alles dabei.", Modifier.padding(top = 16.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                a.tourArten.forEach { s ->
                    Knopf(s.titel, s.bild, gewaehlt = s in gewaehlt) { if (!dreht) gewaehlt = if (s in gewaehlt) gewaehlt - s else gewaehlt + s }
                }
            }
            Text("Wie weit zu Fuß?", Modifier.padding(top = 16.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 4, 6).forEach { n -> Knopf("$n km", gewaehlt = km == n) { if (!dreht) km = n } }
            }
        }
        Rad(GEHEIMRAD, winkel, dreht, drehen, Modifier.fillMaxWidth().height(290.dp).padding(top = 12.dp), geheim = true)
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            when {
                nichts && imKiez -> "Die Kiez-Tour lässt sich gerade nicht laden."
                nichts -> "Dafür finde ich gerade keine 3 Stationen. Nimm mehr Arten oder eine andere Strecke."
                dreht -> "Mal sehen …"
                else -> "${if (imKiez) minOf(KIEZ_STATIONEN, kiez?.stationen(thema)?.size ?: 0) else STATIONEN} geheime Stationen. Du siehst nur Pfeil und Entfernung."
            },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Knopf("Drehen", R.drawable.ic_rad, gewaehlt = null, voll = true) { drehen(true) }
    }
}

@Composable
private fun ColumnScope.Unterwegs(modell: AppModell, t: Tour, hier: Punkt) {
    val standort by modell.hier.collectAsStateWithLifecycle()
    val kompass by rememberKompass(standort)
    var beenden by rememberSaveable { mutableStateOf(false) }
    var keinAnderes by remember(t.stelle) { mutableStateOf(false) }
    val weg = entfernung(hier, t.station.punkt)
    Pfeil(kompass.grad, richtung(hier, t.station.punkt), false, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp))
    Column(Modifier.padding(horizontal = 20.dp)) {
        val gross = with(LocalDensity.current) { 108.dp.toSp() }
        Text(entfernungText(weg), style = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = gross, lineHeight = gross), maxLines = 1)
        Text("Ziel geheim", style = MaterialTheme.typography.headlineMedium)
        Text("Noch etwa ${entfernungText(t.rest(hier))} Fußweg bis zum Ende", style = MaterialTheme.typography.titleLarge)
        Text(
            when {
                keinAnderes -> "In der Nähe gibt es gerade kein anderes Ziel."
                else -> kompassHinweis(standort, kompass) ?: "Luftlinie. Lass die App offen, dann deckt sich die Karte bei der Ankunft auf."
            },
            Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium,
        )
    }
    FlowRow(
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Für ungenaues GPS und große Parks. Weit weg würde der Knopf nur das Geheimnis verraten.
        if (weg < 300 + (standort?.accuracy ?: 0f)) Knopf("Ich bin da", gewaehlt = null, voll = true, klick = modell::aufdecken)
        if (!t.neuGedreht && !t.imKiez) Knopf("Neu drehen", R.drawable.ic_rad) { keinAnderes = !modell.neuDrehen() }
        Knopf("Beenden") { beenden = true }
    }
    if (beenden) AlertDialog(
        onDismissRequest = { beenden = false },
        title = { Text("Tour beenden?") },
        text = { Text("Die geheimen Stationen sind dann weg.") },
        confirmButton = { TextButton({ beenden = false; modell.tourSetzen(null) }) { Text("Beenden") } },
        dismissButton = { TextButton({ beenden = false }) { Text("Weiterlaufen") } },
    )
}

@Composable
private fun ColumnScope.Aufgedeckt(modell: AppModell, a: Ansicht, t: Tour) {
    // Dreht sich einmal pro Station um, nicht bei jeder Rückkehr auf die Seite.
    // Orte des Gedenkens erscheinen ruhig, ohne Drehung und Vibration.
    val ruhig = t.station.kiez?.ruhig == true
    var gezeigt by rememberSaveable(t.stelle) { mutableStateOf(ruhig) }
    val drehung = remember(t.stelle) { Animatable(if (gezeigt) 0f else 180f) }
    val fuehlen = LocalHapticFeedback.current
    LaunchedEffect(t.stelle) {
        if (!gezeigt) {
            fuehlen.performHapticFeedback(HapticFeedbackType.LongPress)
            drehung.animateTo(0f, tween(900))
            gezeigt = true
        }
    }
    val tipps by produceState(emptyList<String>(), t.stelle) { value = modell.tourEmpfehlungen(t) }
    Box(
        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
            .graphicsLayer { rotationY = drehung.value; cameraDistance = 14 * density },
    ) {
        if (drehung.value > 90f) Rueckseite() else if (t.imKiez) Kiezkarte(modell, a, t, tipps) else Spielkarte(modell, a, t, tipps)
    }
    Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
        Knopf(if (t.letzte) (if (ruhig) "Tour beenden" else "Geschafft, Tour beenden") else "Weiter zu Station ${t.stelle + 2}", gewaehlt = null, voll = true, klick = modell::tourWeiter)
    }
}

private val KARTE = RoundedCornerShape(20.dp)

@Composable
private fun Rueckseite() = Box(Modifier.fillMaxSize().clip(KARTE).background(Color(Schild.HEUTE.farbe)), contentAlignment = Alignment.Center) {
    Icon(painterResource(R.drawable.ic_kompass), null, Modifier.size(120.dp), tint = Color(Schild.HEUTE.schrift))
}

/** Station einer Kiez-Tour. Beim Gedenken nur Text auf dem Hintergrund der Seite. */
@Composable
private fun Kiezkarte(modell: AppModell, a: Ansicht, t: Tour, tipps: List<String>) {
    val o = t.station
    val k = o.kiez ?: return
    val farbe = if (k.ruhig) LocalContentColor.current else Color(Schild.KULTUR.farbe)
    val papier = if (k.ruhig) LocalSchildfarbe.current else Color(Schild.KULTUR.schrift)
    CompositionLocalProvider(LocalContentColor provides farbe, LocalSchildfarbe provides papier) {
        Column(
            Modifier.fillMaxSize().clip(KARTE).background(papier).verticalScroll(rememberScrollState()).padding(if (k.ruhig) 0.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!k.ruhig) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(o.art, style = MaterialTheme.typography.titleLarge)
                    Text("${t.stelle + 1} / ${t.stationen.size}", style = MaterialTheme.typography.titleLarge)
                }
                Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(110.dp).clip(RoundedCornerShape(12.dp)).background(farbe), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_kultur), null, Modifier.size(64.dp), tint = papier)
                }
            }
            Text(o.name, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineLarge)
            o.adresse?.let { Text(it, style = MaterialTheme.typography.titleLarge) }
            if (o.id in a.gemerkt) Text("Erkundet und empfohlen")
            o.info?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), 1.5.dp, farbe)
            Text(if (k.ruhig) "Vor Ort" else "Tipp", style = MaterialTheme.typography.titleLarge)
            tipps.forEach { Text(it) }
            Quellen(k.quellen)
            Row(Modifier.padding(top = 6.dp)) { Knopf("Details") { modell.detail.value = o } }
        }
    }
}

@Composable
private fun Spielkarte(modell: AppModell, a: Ansicht, t: Tour, tipps: List<String>) {
    val o = t.station
    val schild = o.kategorie.schild
    val farbe = Color(schild.farbe)
    val papier = Color(schild.schrift)
    CompositionLocalProvider(LocalContentColor provides farbe, LocalSchildfarbe provides papier) {
        Column(
            Modifier.fillMaxSize().clip(KARTE).background(papier).verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(o.kategorie.titel, style = MaterialTheme.typography.titleLarge)
                Text("${t.stelle + 1} / ${t.stationen.size}", style = MaterialTheme.typography.titleLarge)
            }
            Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(130.dp).clip(RoundedCornerShape(12.dp)).background(farbe), contentAlignment = Alignment.Center) {
                Icon(painterResource(schild.bild), null, Modifier.size(76.dp), tint = papier)
            }
            Text(o.name, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineLarge)
            val bekannt = o.status(a.jetzt) != Status.UNBEKANNT
            Text(statusText(o, a.jetzt).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge)
            if (bekannt) Text("Heute: " + o.heuteText(a.jetzt.toLocalDate()))
            o.kueche?.let { Text("Küche: $it") }
            if (o.draussen) Text("Plätze draußen")
            o.adresse?.let { Text(it) }
            if (o.id in a.gemerkt) Text("Erkundet und empfohlen")
            o.info?.let { Text(it, maxLines = 5, overflow = TextOverflow.Ellipsis) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), 1.5.dp, farbe)
            Text("Empfehlung", style = MaterialTheme.typography.titleLarge)
            tipps.forEach { Text(it) }
            Row(Modifier.padding(top = 10.dp)) { Knopf("Details") { modell.detail.value = o } }
        }
    }
}
