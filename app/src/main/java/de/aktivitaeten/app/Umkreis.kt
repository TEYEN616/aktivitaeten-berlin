package de.aktivitaeten.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Bereich für Karte, „Alle“ und Glücksrad. [km] null: beliebig weit. [ring]: nur innerhalb der Ringbahn. */
data class Umkreis(val km: Int? = null, val ring: Boolean = false) {
    val aktiv get() = km != null || ring
    val text get() = listOfNotNull(km?.let { "$it km" }, if (!ring) null else if (km == null) "Ganzer Ring" else "Ring").joinToString()
    /** Geladen sind sonst nur rund 9 km um den gerundeten Standort. Der Ring zählt nicht mit: Er blendet nur aus und bringt nie Orte dazu. */
    val brauchtStadt get() = km == null || km > 5

    fun enthaelt(p: Punkt, hier: Punkt, ringlinie: List<Punkt>) =
        (km == null || entfernung(hier, p) <= km * 1000) && (!ring || imRing(p, ringlinie))
}

val UMKREISE = listOf(1, 2, 5, 10, null)

/** Eine Zeile je Punkt: Breite und Länge. */
fun ringLesen(text: String): List<Punkt> = text.lines().filter { it.isNotBlank() }.map { z -> z.split(" ").let { Punkt(it[0].toDouble(), it[1].toDouble()) } }

/** Liegt der Punkt in der geschlossenen Linie? Zählt, wie oft ein Strahl nach Osten sie kreuzt. */
private fun imRing(p: Punkt, linie: List<Punkt>): Boolean = linie.indices.count { i ->
    val a = linie[i]
    val b = linie[(i + 1) % linie.size]
    (a.lat > p.lat) != (b.lat > p.lat) && p.lon < (b.lon - a.lon) * (p.lat - a.lat) / (b.lat - a.lat) + a.lon
} % 2 == 1

/** Umriss des Bereichs. Leer ohne Auswahl, oder wenn der Umkreis nicht bis in den Ring reicht. */
fun flaeche(u: Umkreis, hier: Punkt, ringlinie: List<Punkt>): List<Punkt> {
    if (u.km == null) return if (u.ring) ringlinie else emptyList()
    val hoch = Math.toDegrees(u.km * 1000 / 6_371_000.0)
    val breit = hoch / cos(Math.toRadians(hier.lat))
    val kreis = List(72) { (it * 2 * PI / 72).let { w -> Punkt(hier.lat + hoch * sin(w), hier.lon + breit * cos(w)) } }
    if (!u.ring) return kreis
    // Die Ringlinie nacheinander an jeder Kante des Kreises abschneiden (Sutherland-Hodgman).
    val rest = kreis.indices.fold(ringlinie) { linie, i ->
        val a = kreis[i]
        val b = kreis[(i + 1) % kreis.size]
        fun seite(p: Punkt) = (b.lon - a.lon) * (p.lat - a.lat) - (b.lat - a.lat) * (p.lon - a.lon)
        linie.indices.flatMap { n ->
            val p = linie[n]
            val q = linie[(n + 1) % linie.size]
            val sp = seite(p)
            val sq = seite(q)
            val schnitt = if ((sp >= 0) == (sq >= 0)) null else (sp / (sp - sq)).let { Punkt(p.lat + it * (q.lat - p.lat), p.lon + it * (q.lon - p.lon)) }
            listOfNotNull(p.takeIf { sp >= 0 }, schnitt)
        }
    }
    // Berührt der Kreis den Ring nur in einer Einbuchtung, bleibt eine Linie ohne Fläche.
    val inhalt = abs(rest.indices.sumOf { i -> rest[(i + 1) % rest.size].let { q -> (rest[i].lon - hier.lon) * (q.lat - hier.lat) - (q.lon - hier.lon) * (rest[i].lat - hier.lat) } }) / 2
    return if (inhalt > 1e-8) rest else emptyList()
}

class Umkreisspeicher(context: Context) {
    private val ablage = context.getSharedPreferences("umkreis", Context.MODE_PRIVATE)
    fun lesen() = Umkreis(ablage.getInt("km", 0).takeIf { it in UMKREISE }, ablage.getBoolean("ring", false))
    fun schreiben(u: Umkreis) = ablage.edit { putInt("km", u.km ?: 0); putBoolean("ring", u.ring) }
}

/** Wirkt sofort, die Karte dahinter zeigt den Bereich schon. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterBlatt(a: Ansicht, offenUmschalten: () -> Unit, waehlen: (Umkreis) -> Unit, schliessen: () -> Unit) {
    val u = a.umkreis
    val farben = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = schliessen, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = BLATT) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Was soll die Karte zeigen?", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.headlineSmall)
            Schalter("Nur was offen hat", "Geschlossenes verschwindet", a.filter.nurOffen) { offenUmschalten() }
            Schalter("Nur im Ring", "Alles innerhalb der Ringbahn", u.ring) { waehlen(u.copy(ring = it)) }
            Text("Umkreis", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(CircleShape).border(1.5.dp, farben.outline, CircleShape).selectableGroup()) {
                UMKREISE.forEachIndexed { i, km ->
                    val an = u.km == km
                    if (i > 0) VerticalDivider(thickness = 1.5.dp, color = farben.outline)
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).background(if (an) farben.primary else Color.Transparent).selectable(an, role = Role.RadioButton) { waehlen(u.copy(km = km)) },
                        contentAlignment = Alignment.Center,
                    ) { Text(km?.let { "$it km" } ?: "Alles", color = if (an) farben.onPrimary else farben.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                }
            }
            CompositionLocalProvider(LocalSchildfarbe provides farben.surface) {
                Knopf("${orteText(a.treffer.size)} zeigen", gewaehlt = null, voll = true, modifier = Modifier.padding(top = 18.dp).fillMaxWidth().heightIn(min = 52.dp), klick = schliessen)
            }
        }
    }
}

@Composable
private fun Schalter(titel: String, text: String, an: Boolean, umschalten: (Boolean) -> Unit) {
    val farben = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().toggleable(an, role = Role.Switch, onValueChange = umschalten).heightIn(min = 62.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titel, style = MaterialTheme.typography.titleLarge)
            Text(text, color = farben.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(an, null, colors = SwitchDefaults.colors(uncheckedTrackColor = farben.surface, uncheckedThumbColor = farben.outline))
    }
}
