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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Zufallstour oder Kiez-Tour: auswählen, starten, dem Pfeil nachlaufen, an jeder Station eine Karte aufdecken. */
@Composable
fun TourSeite(modell: AppModell, a: Ansicht, erlaubt: Boolean, erlauben: () -> Unit) {
    val tour by modell.tour.collectAsStateWithLifecycle()
    val t = tour
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (t == null) "Tour" else "Station ${t.stelle + 1} von ${t.stationen.size}",
                Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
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

@Composable
private fun ColumnScope.Auswahl(modell: AppModell, a: Ansicht) {
    var gewaehlt by rememberSaveable { mutableStateOf(emptyList<Schild>()) }
    var km by rememberSaveable { mutableIntStateOf(4) }
    var thema by rememberSaveable { mutableStateOf<Thema?>(null) }
    val kiez by modell.kiez.collectAsStateWithLifecycle()
    var plant by remember { mutableStateOf(false) }
    var nichts by remember { mutableStateOf(false) }
    val lauf = rememberCoroutineScope()
    fun starten(planen: suspend () -> Tour?) {
        if (plant) return
        plant = true
        nichts = false
        lauf.launch {
            val neu = planen()
            if (neu == null) nichts = true else modell.tourSetzen(neu)
            plant = false
        }
    }

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("In deiner Nähe", style = MaterialTheme.typography.headlineMedium)
        Text("$STATIONEN geheime Stationen. Du siehst immer nur den nächsten Schritt.")
        if (a.tourArten.isNotEmpty()) Text("Worauf hast du Lust? Ohne Auswahl ist alles dabei.", style = MaterialTheme.typography.titleLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            a.tourArten.forEach { s ->
                Knopf(s.titel, s.bild, gewaehlt = s in gewaehlt) { gewaehlt = if (s in gewaehlt) gewaehlt - s else gewaehlt + s }
            }
        }
        Text("Wie weit zu Fuß?", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 4, 6).forEach { n -> Knopf("$n km", gewaehlt = km == n) { km = n } }
        }
        Knopf("Tour starten", R.drawable.ic_tour, gewaehlt = null, voll = true, modifier = Modifier.fillMaxWidth()) {
            starten { modell.tourPlanen(a.tourArten.filter { it in gewaehlt }.ifEmpty { a.tourArten }.toSet(), km) }
        }
        if (nichts) Text(
            "Hier finde ich gerade keine 3 Stationen. Nimm mehr Arten, eine längere Strecke oder trag eigene Orte in der Nähe ein.",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )

        val k = kiez ?: return@Column
        Text("Fertige Touren", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.headlineMedium)
        val farbe = Color(Schild.KULTUR.farbe)
        CompositionLocalProvider(LocalSchildfarbe provides farbe) {
            Flaeche(farbe, Color(Schild.KULTUR.schrift), Modifier.clip(KARTE)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(k.name, style = MaterialTheme.typography.headlineSmall)
                    val weg = a.hier?.let(k::entfernung) ?: 0.0
                    val stationen = minOf(KIEZ_STATIONEN, k.stationen(thema).size)
                    Text("$stationen Stationen mit Geschichten aus dem Kiez, 1 bis 3 km." + if (weg > 1500) " ${entfernungText(weg)} von dir, fahr am besten erst hin." else "")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(null) + Thema.entries).forEach { x -> Knopf(x?.titel ?: "Alles", gewaehlt = thema == x) { thema = x } }
                    }
                    Knopf("Diese Tour starten", gewaehlt = null, voll = true, modifier = Modifier.fillMaxWidth()) { starten { modell.kiezTourPlanen(thema) } }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Unterwegs(modell: AppModell, t: Tour, hier: Punkt) {
    val standort by modell.hier.collectAsStateWithLifecycle()
    val kompass by rememberKompass(standort)
    var beenden by rememberSaveable { mutableStateOf(false) }
    var keinAnderes by remember(t.stelle) { mutableStateOf(false) }
    val weg = entfernung(hier, t.station.punkt)
    val fuehrung = rememberFuehrung(modell, t.station.punkt)
    Pfeil(kompass.grad, fuehrung.schritt, richtung(hier, t.station.punkt), false, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp))
    Column(Modifier.padding(horizontal = 20.dp)) {
        NaechsterSchritt(fuehrung, weg)
        Text("Ziel geheim, noch etwa ${entfernungText(t.rest(hier))} bis zum Ende der Tour", style = MaterialTheme.typography.titleLarge)
        Text(
            when {
                keinAnderes -> "In der Nähe gibt es gerade kein anderes Ziel."
                else -> kompassHinweis(standort, kompass) ?: if (fuehrung.stand == Wegstand.DA) "Lass die App offen, dann deckt sich die Karte bei der Ankunft auf." else wegHinweis(fuehrung)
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
        if (!t.neuGedreht && !t.imKiez) Knopf("Andere Station") { keinAnderes = !modell.stationTauschen() }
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
    val tipps by produceState(emptyList<String>(), t.stelle) { value = modell.ortEmpfehlungen(t.station) }
    Box(
        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
            .graphicsLayer { rotationY = drehung.value; cameraDistance = 14 * density },
    ) {
        if (drehung.value > 90f) Rueckseite() else if (t.imKiez) Kiezkarte(modell, a, t, tipps) else Ortskarte(t.station, a, "${t.stelle + 1} / ${t.stationen.size}", tipps) { Knopf("Details") { modell.detail.value = t.station } }
    }
    Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
        Knopf(if (t.letzte) (if (ruhig) "Tour beenden" else "Geschafft, Tour beenden") else "Weiter zu Station ${t.stelle + 2}", gewaehlt = null, voll = true, klick = modell::tourWeiter)
    }
}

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
