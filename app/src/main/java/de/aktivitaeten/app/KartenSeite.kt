package de.aktivitaeten.app

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Die Startseite: oben die Karte mit der Auswahl, darunter das Blatt mit dem Vorschlag oder den Details zum angetippten Ort. */
@Composable
fun KartenSeite(
    modell: AppModell, a: Ansicht, laden: Ladestand, detail: Ort?, erlaubt: Boolean, erlauben: () -> Unit,
    oeffne: (Seite) -> Unit, loslaufen: (Ort) -> Unit,
) {
    var filterOffen by rememberSaveable { mutableStateOf(false) }
    val tour by modell.tour.collectAsStateWithLifecycle()
    // Groß auf der Karte steht nur der Ort, um den es im Blatt geht.
    val gross = detail ?: a.ziel?.ort.takeIf { tour == null && !a.einladen }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // Die Karte reicht bis hinter die runden Ecken des Blatts.
            Karte(modell, a, laden, gross, detail, Modifier.fillMaxSize().layout { m, c ->
                val karte = m.measure(c.copy(minHeight = c.maxHeight + 24.dp.roundToPx(), maxHeight = c.maxHeight + 24.dp.roundToPx()))
                layout(karte.width, c.maxHeight) { karte.place(0, 0) }
            })
            // Der Filterknopf bleibt stehen, die Arten gleiten darunter durch.
            Box(Modifier.statusBarsPadding().padding(top = 8.dp)) {
                Artenzeile(
                    (listOf(Schild.JETZT) + a.leiste + a.filter.schild).distinct(), { it == a.filter.schild }, mehrere = false,
                    aufKarte = true, rand = PaddingValues(start = 68.dp, end = 12.dp, bottom = 8.dp), waehlen = modell::schildWaehlen,
                )
                Filterknopf(a) { filterOffen = true }
            }
            Rundknopf(R.drawable.ic_plus, "Ort eintragen", Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 74.dp)) { modell.neu.value = Entwurf() }
            Quellenzeile(Modifier.align(Alignment.BottomStart))
        }
        if (detail != null) OrtBlatt(modell, detail, a, loslaufen = loslaufen)
        else Vorschlagsblatt(modell, a, tour, laden, erlaubt, erlauben, { filterOffen = true }, oeffne)
    }
    if (filterOffen) FilterBlatt(a, modell::nurOffeneUmschalten, modell::umkreisSetzen) { filterOffen = false }
}

/** Runder Knopf auf der Karte. */
@Composable
fun Rundknopf(bild: Int, text: String, modifier: Modifier = Modifier, klick: () -> Unit) =
    Surface(klick, modifier.size(48.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(bild), text, Modifier.size(24.dp)) }
    }

/** Der rote Punkt zeigt, dass etwas ausgeblendet ist, sonst wirken fehlende Orte wie gelöscht. */
@Composable
private fun Filterknopf(a: Ansicht, klick: () -> Unit) = Box(Modifier.padding(start = 12.dp)) {
    val an = listOfNotNull("nur Offenes".takeIf { a.filter.nurOffen }, a.umkreis.text.ifEmpty { null }).joinToString()
    Rundknopf(R.drawable.ic_filter, "Filter", Modifier.semantics { stateDescription = an.ifEmpty { "aus" } }, klick)
    if (an.isNotEmpty()) Box(
        Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(12.dp).background(Color(Schild.ESSEN.farbe), CircleShape)
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
    )
}

private val QUELLEN = listOf(
    Quelle("© OpenStreetMap-Mitwirkende", "https://www.openstreetmap.org/copyright"), Quelle("© OpenMapTiles", "https://openmaptiles.org/"),
    Quelle("OpenFreeMap", "https://openfreemap.org/"), Quelle("kulturdaten.berlin", "https://kulturdaten.berlin/"),
)

/** Vorgeschriebene Nennung der Datenquellen: OpenStreetMap immer sichtbar, alle weiteren per Tipp. */
@Composable
private fun Quellenzeile(modifier: Modifier) {
    var offen by rememberSaveable { mutableStateOf(false) }
    Box(modifier.padding(start = 8.dp).clickable(onClickLabel = "Alle Quellen zeigen") { offen = true }.heightIn(min = 48.dp), contentAlignment = Alignment.BottomStart) {
        Text(
            "© OpenStreetMap", Modifier.padding(bottom = 8.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
        )
    }
    if (offen) AlertDialog(
        onDismissRequest = { offen = false }, title = { Text("Karte und Daten") }, text = { Column { Quellen(QUELLEN) } },
        confirmButton = { TextButton({ offen = false }) { Text("Schließen") } },
    )
}

/** Ein Vorschlag, ein Tipper zum Loslaufen. Eine laufende Tour geht vor. */
@Composable
private fun Vorschlagsblatt(
    modell: AppModell, a: Ansicht, tour: Tour?, laden: Ladestand, erlaubt: Boolean, erlauben: () -> Unit, filterZeigen: () -> Unit, oeffne: (Seite) -> Unit,
) {
    val ziel = a.ziel
    val art = a.filter.schild
    val hinweis = ladehinweis(laden, a.umkreis)
    when {
        tour != null -> Blatt(
            modell, "Deine Tour läuft", if (tour.aufgedeckt) tour.station.name else "Ziel geheim", "Station ${tour.stelle + 1} von ${tour.stationen.size}", hinweis,
        ) { Artknopf("Weiterlaufen", Schild.HEUTE, HAUPTKNOPF.weight(1f)) { oeffne(Seite.TOUR) } }
        a.hier == null && !erlaubt -> Blatt(null, null, "Wo bist du gerade?", "Dein genauer Standort bleibt auf dem Handy.", hinweis) { Hauptknopf("Standort erlauben", klick = erlauben) }
        a.hier == null -> Blatt(null, null, "Standort wird gesucht …", "Geht am schnellsten draußen oder am Fenster. Ist der Standort am Handy eingeschaltet?", hinweis)
        a.einladen -> Blatt(null, null, "Wo gehst du gern hin?", "Bars, Cafés, Essen und Spätis erscheinen hier, sobald du sie einträgst.", hinweis) {
            Hauptknopf("Ersten Ort eintragen") { modell.neu.value = Entwurf() }
        }
        a.ringFern && ziel == null -> Blatt(modell, null, NICHT_IM_RING, "Dein Umkreis von ${a.umkreis.km} km reicht nicht bis in den Ring.", hinweis) {
            Hauptknopf("Ganzen Ring zeigen") { modell.umkreisSetzen(Umkreis(ring = true)) }
        }
        ziel == null && a.umkreis.aktiv && !laden.laedt && !laden.stadtLaedt -> Blatt(
            modell, if (art == Schild.JETZT) null else art.titel, if (art == Schild.JETZT && a.arten.isNotEmpty()) "Nichts offen im Umkreis" else "Nichts im Umkreis", leerText(art, laden, a), hinweis,
        ) { Hauptknopf("Umkreis ändern", klick = filterZeigen) }
        ziel == null -> Blatt(modell, null, if (art == Schild.JETZT) "Noch keine Idee" else art.titel, leerText(art, laden, a), hinweis)
        else -> {
            val o = ziel.ort
            val offen = o.lohntJetzt(a.jetzt)
            val zeile = when {
                offen -> a.idee?.let { "Passt jetzt: ${it.titel}" } ?: o.kategorie.titel
                o.termine.isNotEmpty() -> "Demnächst"
                else -> "${o.kategorie.titel}, hat ${if (o.status(a.jetzt) == Status.ZU) "" else "wohl "}gerade zu"
            }
            val zeit = o.offenBis(a.jetzt) ?: o.oeffnet(a.jetzt) ?: statusText(o, a.jetzt)
            val details = { modell.detail.value = o }
            Blatt(modell, zeile, o.name, "${entfernungText(ziel.entfernung)} entfernt, $zeit", hinweis, details, if (a.nochEiner) modell::andereIdee else null) {
                // Was zu hat, bekommt kein „Loslaufen“.
                if (offen) Artknopf("Loslaufen", o.kategorie.schild, HAUPTKNOPF.weight(1f)) { oeffne(Seite.KOMPASS) }
                else Knopf("Details", gewaehlt = null, modifier = HAUPTKNOPF.weight(1f), klick = details)
                if (a.nochEiner) Knopf(art.andere, gewaehlt = null, modifier = HAUPTKNOPF, klick = modell::andereIdee)
            }
        }
    }
}

private val HAUPTKNOPF = Modifier.heightIn(min = 52.dp)

@Composable
private fun RowScope.Hauptknopf(text: String, klick: () -> Unit) = Knopf(text, gewaehlt = null, voll = true, modifier = HAUPTKNOPF.weight(1f), klick = klick)

/** Beschriftung für den nächsten Vorschlag derselben Art. */
private val Schild.andere get() = when (this) {
    Schild.JETZT -> "Andere Idee"
    Schild.SPAETI -> "Anderer Späti"
    Schild.BAR -> "Andere Bar"
    Schild.ESSEN -> "Anderes Lokal"
    Schild.CAFE -> "Anderes Café"
    Schild.EIS -> "Andere Eisbahn"
    else -> "Anderer Ort"
}

/**
 * Mit [modell] lässt es sich am Griff auf den [titel] verkleinern. [hinweis]: wenn beim Laden etwas fehlt.
 * Mit [details] lässt es sich zur Seite wischen: Das macht [weiter], ohne [weiter] federt der Inhalt zurück.
 */
@Composable
private fun Blatt(
    modell: AppModell?, zeile: String?, titel: String, text: String, hinweis: String?, details: (() -> Unit)? = null,
    weiter: (() -> Unit)? = null, knoepfe: (@Composable RowScope.() -> Unit)? = null,
) {
    val farben = MaterialTheme.colorScheme
    val klein = modell?.kastenKlein == true
    val schwelle = with(LocalDensity.current) { 24.dp.toPx() }
    var gezogen by remember { mutableFloatStateOf(0f) }
    val ziehen = if (modell == null) Modifier else Modifier.draggable(
        rememberDraggableState { gezogen += it }, Orientation.Vertical, onDragStarted = { gezogen = 0f },
        onDragStopped = { if (gezogen > schwelle) modell.kastenKlein = true else if (gezogen < -schwelle) modell.kastenKlein = false },
    )
    val breite = LocalWindowInfo.current.containerSize.width.toFloat()
    val inhalt by rememberUpdatedState(Triple(zeile, titel, text))
    val lauf = rememberCoroutineScope()
    var seitlich by remember { mutableFloatStateOf(0f) }
    var gleitet by remember { mutableStateOf(false) }
    suspend fun gleiten(ziel: Float) = animate(seitlich, ziel, animationSpec = tween(140)) { x, _ -> seitlich = x }
    val wischen = if (details == null) Modifier else Modifier.draggable(
        rememberDraggableState { seitlich += if (weiter == null) it / 4 else it }, Orientation.Horizontal, enabled = !gleitet,
        onDragStopped = { tempo ->
            val schwung = abs(tempo) > 20 * schwelle && tempo.sign == seitlich.sign && abs(seitlich) > schwelle
            gleitet = true
            lauf.launch {
                try {
                    if (weiter != null && (schwung || abs(seitlich) > 3 * schwelle)) {
                        val seite = seitlich.sign
                        val alt = inhalt
                        gleiten(seite * breite)
                        weiter()
                        // Erst wenn der neue Ort da ist, kommt der Inhalt von der anderen Seite herein.
                        withTimeoutOrNull(500) { snapshotFlow { inhalt }.first { it != alt } }
                        seitlich = -seite * breite
                    }
                    gleiten(0f)
                } finally {
                    gleitet = false
                }
            }
        },
    )
    Box(Modifier.fillMaxWidth().background(farben.surface, BLATT).then(ziehen).then(wischen)) {
        // Liegt unter dem Text, sonst überspringt der Screenreader die kleine Zeile.
        if (modell != null) Box(
            Modifier.fillMaxWidth().height(if (klein) 22.dp else 40.dp)
                .clickable(null, null, role = Role.Button) { modell.kastenKlein = !klein }
                .semantics { contentDescription = if (klein) "Vorschlag vergrößern" else "Vorschlag verkleinern" },
            contentAlignment = Alignment.TopCenter,
        ) { Box(Modifier.padding(top = 8.dp).size(32.dp, 4.dp).background(farben.onSurfaceVariant.copy(alpha = 0.45f), CircleShape)) }
        Column(Modifier.graphicsLayer { translationX = seitlich }.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = if (klein) 6.dp else 14.dp)) {
            if (!klein) zeile?.let { Text(it, color = farben.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
            Column(
                (if (details == null) Modifier else Modifier.clickable(onClickLabel = "Details öffnen", onClick = details)).fillMaxWidth().heightIn(min = 48.dp),
                Arrangement.Center,
            ) {
                Text(titel, style = if (klein) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium, maxLines = if (klein) 1 else 2, overflow = TextOverflow.Ellipsis)
                if (!klein) Text(text, Modifier.padding(top = 2.dp), color = farben.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
            hinweis?.let { Text(it, Modifier.padding(top = 6.dp), color = farben.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            if (!klein && knoepfe != null) Row(Modifier.padding(top = 14.dp).fillMaxWidth(), Arrangement.spacedBy(10.dp), content = knoepfe)
        }
    }
}
