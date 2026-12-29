package de.aktivitaeten.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Details zu einem Ort. Das Blatt schiebt sich von unten über die Seite, von der man kommt. */
@Composable
fun OrtBlatt(modell: AppModell, ort: Ort, a: Ansicht, modifier: Modifier = Modifier, loslaufen: (Ort) -> Unit) {
    val context = LocalContext.current
    val tipps by produceState(emptyList<String>(), ort.id) { value = modell.ortEmpfehlungen(ort) }
    val erkundet = ort.id in a.gemerkt
    val hoehe = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    Ortskarte(ort, a, a.hier?.let { entfernungText(entfernung(it, ort.punkt)) }.orEmpty(), tipps, Modifier.fillMaxWidth().heightIn(max = hoehe * 0.55f), zu = { modell.detail.value = null }) {
        Artknopf("Loslaufen", ort.kategorie.schild) { loslaufen(ort) }
        Knopf(if (erkundet) "Erkundet" else "Speichern", R.drawable.ic_gemerkt, gewaehlt = erkundet) { modell.merken(ort) }
        Knopf("Google Maps") { oeffnen(context, googleMaps(ort)) }
        if (erkundet) Knopf("Ändern") { modell.neu.value = Entwurf(ort = ort) }
    }
}

val KARTE = RoundedCornerShape(20.dp)

/** Karte in der Farbe der Art. Mit [zu] als neutrales Blatt: Knöpfe oben, auch morgen, Saison und Notiz. Orte des Gedenkens bleiben ohne Farbe und Bild. */
@Composable
fun Ortskarte(o: Ort, a: Ansicht, ecke: String, tipps: List<String>, modifier: Modifier = Modifier.fillMaxSize(), zu: (() -> Unit)? = null, knoepfe: @Composable () -> Unit) {
    val ausfuehrlich = zu != null
    val schild = o.kategorie.schild
    val ruhig = o.kiez?.ruhig == true
    val farben = MaterialTheme.colorScheme
    val farbe = if (ausfuehrlich) farben.onSurface else if (ruhig) LocalContentColor.current else Color(schild.farbe)
    val papier = if (ausfuehrlich) farben.surface else if (ruhig) LocalSchildfarbe.current else Color(schild.schrift)
    CompositionLocalProvider(LocalContentColor provides farbe, LocalSchildfarbe provides papier) {
        Column(
            modifier.clip(if (ausfuehrlich) BLATT else KARTE).background(papier).verticalScroll(rememberScrollState()).padding(if (ruhig && !ausfuehrlich) 0.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(if (ausfuehrlich) o.art else o.kategorie.titel, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Text(ecke, style = MaterialTheme.typography.titleLarge)
                zu?.let { IconButton(it) { Icon(painterResource(R.drawable.ic_zu), "Schließen") } }
            }
            if (!ruhig && !ausfuehrlich) Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(130.dp).clip(RoundedCornerShape(12.dp)).background(farbe), contentAlignment = Alignment.Center) {
                Icon(painterResource(schild.bild), null, Modifier.size(76.dp), tint = papier)
            }
            Text(o.name, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineLarge)
            Text(statusText(o, a.jetzt).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge)
            if (ausfuehrlich) {
                FlowRow(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { knoepfe() }
                o.notiz?.let { Text(it, style = MaterialTheme.typography.titleLarge) }
            }
            val tag = a.jetzt.toLocalDate()
            val zeiten = o.termine.isEmpty() && o.kiez == null
            if (zeiten && !o.immerOffen && o.status(a.jetzt) != Status.UNBEKANNT) {
                Text("Heute: " + o.heuteText(tag))
                if (ausfuehrlich) Text("Morgen: " + o.heuteText(tag.plusDays(1)))
                if (ausfuehrlich && o.saison == null && sonderzeitenWahrscheinlich(tag)) Text("Heute gelten oft Sonderzeiten.")
            }
            o.kueche?.let { Text("Küche: $it") }
            if (o.draussen) Text("Plätze draußen")
            o.adresse?.let { Text(it) }
            if (o.id in a.gemerkt) Text("Erkundet und empfohlen")
            o.info?.let { Text(it, maxLines = if (ausfuehrlich) 12 else 5, overflow = TextOverflow.Ellipsis) }
            if (ausfuehrlich) o.saison?.let { Saisoninfo(it) }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), 1.5.dp, if (ausfuehrlich) farben.secondaryContainer else farbe)
            Text(if (ruhig) "Vor Ort" else "Empfehlung", style = MaterialTheme.typography.titleLarge)
            tipps.forEach { Text(it) }
            o.kiez?.let { Quellen(it.quellen) }
            if (!ausfuehrlich) FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { knoepfe() }
        }
    }
}

@Composable
private fun Saisoninfo(s: Saison) {
    val context = LocalContext.current
    Text(s.info)
    val bis = s.bis?.let { "bis ${datum(it)}" } ?: "Ende nicht bekannt"
    Text("Saison: " + (s.von?.let { "ab ${datum(it)}, " }.orEmpty()) + bis)
    Text(
        "Geprüft am ${datum(s.geprueft)}, Quelle ansehen",
        Modifier.clickable { oeffnen(context, s.quelle) }.padding(vertical = 14.dp),
        style = MaterialTheme.typography.bodySmall, textDecoration = TextDecoration.Underline,
    )
}
