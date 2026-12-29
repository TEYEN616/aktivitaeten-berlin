package de.aktivitaeten.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Die Startseite: oben die Karte, darunter Auswahl und Vorschlag oder die Details zum angetippten Ort. */
@Composable
fun KartenSeite(
    modell: AppModell, a: Ansicht, laden: Ladestand, detail: Ort?, erlaubt: Boolean, erlauben: () -> Unit,
    oeffne: (Seite) -> Unit, loslaufen: (Ort) -> Unit,
) {
    var umkreisOffen by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Karte(modell, a, laden, detail, Modifier.fillMaxSize())
            Row(Modifier.statusBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AufKarte { Offenknopf(a.filter.nurOffen, modell::nurOffeneUmschalten) }
                AufKarte { Knopf("Ort", gewaehlt = null, modifier = Modifier.semantics { contentDescription = "Ort eintragen" }) { modell.neu.value = Entwurf() } }
                // Die Auswahl steht am Knopf, sonst wirken fehlende Orte wie gelöscht.
                AufKarte {
                    Knopf(
                        a.umkreis.text.ifEmpty { "Umkreis" }, gewaehlt = null, voll = a.umkreis.aktiv,
                        modifier = Modifier.semantics { contentDescription = if (a.umkreis.aktiv) "Umkreis ändern: ${a.umkreis.text}" else "Umkreis wählen" },
                    ) { umkreisOffen = true }
                }
            }
            Quellenzeile(Modifier.align(Alignment.BottomStart))
        }
        if (detail != null) {
            OrtBlatt(modell, detail, a, loslaufen = loslaufen)
        } else {
            Artenzeile((listOf(Schild.JETZT) + a.leiste + a.filter.schild).distinct(), { it == a.filter.schild }, mehrere = false, Modifier.padding(vertical = 10.dp), waehlen = modell::schildWaehlen)
            ladehinweis(laden, a.umkreis)?.let { Text(it, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall) }
            Vorschlagskarte(modell, a, laden, erlaubt, erlauben, { umkreisOffen = true }, oeffne)
        }
    }
    if (umkreisOffen) UmkreisBlatt(a.umkreis, modell::umkreisSetzen) { umkreisOffen = false }
}

/** Knöpfe direkt auf der Karte brauchen einen Grund, sonst liest man sie nicht. */
@Composable
private fun AufKarte(knopf: @Composable () -> Unit) = Surface(shape = CircleShape, color = LocalSchildfarbe.current, contentColor = LocalContentColor.current, content = knopf)

/** Uhr statt Text; eingeschaltet sind die Farben umgedreht. */
@Composable
private fun Offenknopf(an: Boolean, klick: () -> Unit) {
    val schrift = LocalContentColor.current
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(if (an) schrift else Color.Transparent).border(1.5.dp, schrift, CircleShape)
            .toggleable(an, role = Role.Switch) { klick() },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_jetzt), "Nur offene zeigen", Modifier.size(24.dp), tint = if (an) LocalSchildfarbe.current else schrift) }
}

/** Vorgeschriebene Nennung der Datenquellen, immer sichtbar. */
@Composable
private fun Quellenzeile(modifier: Modifier) {
    val context = LocalContext.current
    Text(
        "© OpenStreetMap, OpenMapTiles, OpenFreeMap, kulturdaten.berlin",
        modifier.padding(start = 8.dp, end = 88.dp, bottom = 8.dp).background(LocalSchildfarbe.current, RoundedCornerShape(6.dp))
            .clickable { oeffnen(context, "https://www.openstreetmap.org/copyright") }.padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
    )
}

/** Ein Vorschlag, ein Tipper zum Loslaufen. Eine laufende Tour geht vor. */
@Composable
private fun Vorschlagskarte(modell: AppModell, a: Ansicht, laden: Ladestand, erlaubt: Boolean, erlauben: () -> Unit, umkreisWaehlen: () -> Unit, oeffne: (Seite) -> Unit) {
    val tour by modell.tour.collectAsStateWithLifecycle()
    val t = tour
    val ziel = a.ziel
    val art = a.filter.schild
    when {
        t != null -> Kasten(
            Schild.HEUTE, "Deine Tour läuft: Station ${t.stelle + 1} von ${t.stationen.size}",
            if (t.aufgedeckt) t.station.name else "Ziel geheim", "Weiterlaufen", kurz = "Tour: Station ${t.stelle + 1} von ${t.stationen.size}", modell = modell,
        ) { oeffne(Seite.TOUR) }
        a.hier == null && !erlaubt -> Kasten(null, "Wo bist du gerade?", "Dein genauer Standort bleibt auf dem Handy.", "Standort erlauben", klick = erlauben)
        a.hier == null -> Kasten(null, "Standort wird gesucht …", "Geht am schnellsten draußen oder am Fenster. Ist der Standort am Handy eingeschaltet?")
        a.ohneEigene && art == Schild.JETZT -> Kasten(
            null, "Wo gehst du gern hin?", "Bars, Cafés, Essen und Spätis erscheinen hier, sobald du sie einträgst.", "Ersten Ort eintragen",
        ) { modell.neu.value = Entwurf() }
        a.ringFern && ziel == null -> Kasten(
            null, NICHT_IM_RING, "Dein Umkreis von ${a.umkreis.km} km reicht nicht bis in den Ring.", "Ganzen Ring zeigen", kurz = NICHT_IM_RING, modell = modell,
        ) { modell.umkreisSetzen(Umkreis(ring = true)) }
        ziel == null && a.umkreis.aktiv && !laden.laedt && !laden.stadtLaedt -> Kasten(
            null, if (art == Schild.JETZT) "Nichts offen im Umkreis" else art.titel, leerText(art, laden, a), "Umkreis ändern", kurz = "Nichts im Umkreis", modell = modell, klick = umkreisWaehlen,
        )
        ziel == null -> Kasten(null, if (art == Schild.JETZT) "Noch keine Idee" else art.titel, leerText(art, laden, a), kurz = if (art == Schild.JETZT) "Noch keine Idee" else art.titel, modell = modell)
        // Was zu hat, bekommt kein „Loslaufen“.
        !ziel.ort.lohntJetzt(a.jetzt) -> Kasten(
            ziel.ort.kategorie.schild,
            when {
                ziel.ort.termine.isNotEmpty() -> "Demnächst"
                ziel.ort.status(a.jetzt) == Status.ZU -> "${ziel.ort.kategorie.titel}: Hat gerade zu"
                else -> "${ziel.ort.kategorie.titel}: Hat wohl gerade zu"
            },
            "${ziel.ort.name}, ${entfernungText(ziel.entfernung)}, ${ziel.ort.oeffnet(a.jetzt) ?: statusText(ziel.ort, a.jetzt)}", "Details",
            { modell.detail.value = ziel.ort }, (if (ziel.ort.termine.isEmpty()) "Zu: " else "") + "${ziel.ort.name}, ${entfernungText(ziel.entfernung)}", modell,
        ) { modell.detail.value = ziel.ort }
        else -> Kasten(
            ziel.ort.kategorie.schild,
            if (a.idee != null) "Passt jetzt: ${a.idee.titel}" else ziel.ort.kategorie.titel,
            "${ziel.ort.name}, ${entfernungText(ziel.entfernung)}, ${statusText(ziel.ort, a.jetzt)}", "Loslaufen",
            { modell.detail.value = ziel.ort }, "${ziel.ort.name}, ${entfernungText(ziel.entfernung)}", modell,
        ) { oeffne(Seite.KOMPASS) }
    }
}

/** [schild] null: neutral weiß, solange es keinen Vorschlag gibt. Mit [kurz] lässt er sich auf diese eine Zeile verkleinern. */
@Composable
private fun Kasten(
    schild: Schild?, titel: String, text: String, knopf: String? = null, details: (() -> Unit)? = null, kurz: String? = null, modell: AppModell? = null,
    klick: () -> Unit = {},
) {
    val klein = kurz != null && modell?.kastenKlein == true
    val grund = Color(schild?.farbe ?: Schild.JETZT.schrift)
    CompositionLocalProvider(LocalSchildfarbe provides grund) {
        Flaeche(grund, Color(schild?.schrift ?: Schild.JETZT.farbe), Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp).clip(KARTE)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = if (klein) 2.dp else 14.dp), Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth().then(if (details != null) Modifier.clickable(onClickLabel = "Details öffnen", onClick = details) else Modifier),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        if (klein) {
                            Text(kurz, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text(titel, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    schild?.let { Icon(painterResource(it.bild), null, Modifier.size(if (klein) 24.dp else 32.dp)) }
                    if (kurz != null && modell != null) IconButton({ modell.kastenKlein = !klein }, Modifier.align(if (klein) Alignment.CenterVertically else Alignment.Top)) {
                        Icon(painterResource(R.drawable.ic_pfeil), if (klein) "Vergrößern" else "Verkleinern", Modifier.rotate(if (klein) 180f else 0f))
                    }
                }
                if (!klein) knopf?.let { Knopf(it, gewaehlt = null, voll = true, modifier = Modifier.fillMaxWidth(), klick = klick) }
            }
        }
    }
}
