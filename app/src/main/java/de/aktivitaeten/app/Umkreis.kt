package de.aktivitaeten.app

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    /** Geladen sind sonst nur rund 9 km um den gerundeten Standort. */
    val brauchtStadt get() = ring || km != null && km > 5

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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UmkreisBlatt(u: Umkreis, waehlen: (Umkreis) -> Unit, schliessen: () -> Unit) {
    ModalBottomSheet(onDismissRequest = schliessen, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionLocalProvider(LocalSchildfarbe provides MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                Text("Umkreis", style = MaterialTheme.typography.headlineMedium)
                Text("Karte, „Alle“ und Glücksrad nehmen nur Orte aus diesem Bereich.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UMKREISE.forEach { km -> Knopf(km?.let { "$it km" } ?: "Alles", gewaehlt = u.km == km) { waehlen(u.copy(km = km)) } }
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(u.ring, role = Role.Checkbox) { waehlen(u.copy(ring = it)) }.heightIn(min = 56.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Checkbox(u.ring, null)
                    Column {
                        Text("Nur im Ring", style = MaterialTheme.typography.titleLarge)
                        Text("Der Bereich endet an der S-Bahn-Ringbahn.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Knopf("Fertig", gewaehlt = null, voll = true, modifier = Modifier.fillMaxWidth(), klick = schliessen)
            }
        }
    }
}
