package de.aktivitaeten.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Diese Arten stehen auf der Startseite und am Glücksrad zur Wahl, solange es dafür gerade etwas gibt. */
val HAUPTARTEN = listOf(Schild.SPAETI, Schild.ESSEN, Schild.CAFE, Schild.BAR)

/** Ein Vorschlag groß, alles andere klein darunter. Ein Tipper genügt zum Loslaufen. */
@Composable
fun StartSeite(modell: AppModell, a: Ansicht, laden: Ladestand, erlaubt: Boolean, erlauben: () -> Unit, oeffne: (Seite) -> Unit) {
    val tour by modell.tour.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Wohin jetzt?", Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.headlineLarge)
        val t = tour
        val tipp = a.tipp
        when {
            t != null -> Kasten(
                Schild.HEUTE, "Deine Tour läuft", "Station ${t.stelle + 1} von ${t.stationen.size}",
                if (t.aufgedeckt) t.station.name else "Ziel geheim", null, "Weiterlaufen",
            ) { oeffne(Seite.TOUR) }
            a.hier == null && !erlaubt -> Kasten(null, "Einmal nötig", "Wo bist du gerade?", null, "Dein genauer Standort bleibt auf dem Handy.", "Standort erlauben", erlauben)
            a.hier == null -> Kasten(null, "Einen Moment", "Standort wird gesucht …", null, "Geht am schnellsten draußen oder am Fenster. Ist der Standort am Handy eingeschaltet?")
            tipp == null -> Kasten(null, "Passt jetzt", "Noch keine Idee", null, leerText(Schild.JETZT, laden, false))
            else -> {
                val (idee, ziel) = tipp
                Kasten(
                    ziel.ort.kategorie.schild, if (idee != null) "Passt jetzt" else "Offen in der Nähe", idee?.titel ?: ziel.ort.kategorie.titel,
                    ziel.ort.name, "${entfernungText(ziel.entfernung)}, ${statusText(ziel.ort, a.jetzt)}", "Loslaufen",
                ) {
                    // Als Schild gewählt, zeigt der Kompass dieselbe Idee und bietet "Andere Idee" an.
                    if (idee != null) modell.schildWaehlen(Schild.JETZT) else modell.zielSetzen(ziel.ort)
                    oeffne(Seite.KOMPASS)
                }
            }
        }
        // Ohne Standort bleiben alle Arten stehen und führen zur Standortfrage.
        val arten = if (a.hier == null) HAUPTARTEN else a.radArten.map { it.schild }
        if (arten.isNotEmpty()) Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Oder lieber", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                arten.forEach { s ->
                    Column(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.large).background(Color(s.farbe))
                            .clickable(role = Role.Button) { modell.schildWaehlen(s); oeffne(Seite.KOMPASS) }.padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(painterResource(s.bild), null, Modifier.size(28.dp), tint = Color(s.schrift))
                        Text(s.titel, color = Color(s.schrift), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
        Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Überrasch mich", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Knopf("Glücksrad", R.drawable.ic_rad, gewaehlt = null, modifier = Modifier.weight(1f)) { oeffne(Seite.RAD) }
                Knopf("Tour", gewaehlt = null, modifier = Modifier.weight(1f)) { oeffne(Seite.TOUR) }
            }
        }
        Column(Modifier.padding(top = 20.dp)) {
            Knopf("Karte", R.drawable.ic_karte, gewaehlt = null, modifier = Modifier.fillMaxWidth()) { oeffne(Seite.KARTE) }
        }
    }
}

/** [schild] null: neutral weiß, solange es noch keinen Vorschlag gibt. */
@Composable
private fun Kasten(schild: Schild?, oben: String, titel: String, name: String?, text: String?, knopf: String? = null, klick: () -> Unit = {}) {
    val grund = Color(schild?.farbe ?: Schild.JETZT.schrift)
    val schrift = Color(schild?.schrift ?: Schild.JETZT.farbe)
    CompositionLocalProvider(LocalSchildfarbe provides grund) {
        Flaeche(grund, schrift, Modifier.clip(MaterialTheme.shapes.extraLarge)) {
            Column(Modifier.heightIn(min = 270.dp).padding(20.dp), Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(oben, style = MaterialTheme.typography.titleLarge)
                    schild?.let { Icon(painterResource(it.bild), null, Modifier.size(32.dp)) }
                }
                Column(Modifier.padding(vertical = 16.dp)) {
                    Text(titel, style = MaterialTheme.typography.headlineLarge)
                    name?.let { Text(it, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    text?.let { Text(it, Modifier.padding(top = 4.dp)) }
                }
                if (knopf != null) Knopf(knopf, gewaehlt = null, voll = true, modifier = Modifier.fillMaxWidth(), klick = klick) else Spacer(Modifier)
            }
        }
    }
}
