package de.aktivitaeten.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Barlow Condensed (SIL OFL, siehe assets/barlow_OFL.txt): der Schrift auf Straßenschildern verwandt. */
val Barlow = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
)

private val Hell = lightColorScheme(
    primary = Color(0xFF14506F), onPrimary = Color.White, secondary = Color(0xFF14506F),
    primaryContainer = Color(0xFF14506F), onPrimaryContainer = Color.White,
    secondaryContainer = Color(0xFFD3E5EF), onSecondaryContainer = Color(0xFF0E2A3B),
    background = Color(0xFFF4F6F8), onBackground = Color(0xFF12202A),
    surface = Color(0xFFF4F6F8), onSurface = Color(0xFF12202A), onSurfaceVariant = Color(0xFF4C5D69),
    surfaceContainer = Color.White, surfaceContainerLow = Color.White, outline = Color(0xFF9AA9B3),
)
private val Dunkel = darkColorScheme(
    primary = Color(0xFF8CC6E4), onPrimary = Color(0xFF062838), secondary = Color(0xFF8CC6E4),
    primaryContainer = Color(0xFF8CC6E4), onPrimaryContainer = Color(0xFF062838),
    secondaryContainer = Color(0xFF244456), onSecondaryContainer = Color(0xFFD6EAF5),
    background = Color(0xFF0E1922), onBackground = Color(0xFFE6EDF2),
    surface = Color(0xFF0E1922), onSurface = Color(0xFFE6EDF2), onSurfaceVariant = Color(0xFFA3B5C1),
    surfaceContainer = Color(0xFF172632), surfaceContainerLow = Color(0xFF172632), outline = Color(0xFF5B6E7B),
)

@Composable
fun AppThema(inhalt: @Composable () -> Unit) {
    val t = Typography()
    fun schild(groesse: Int, dicke: FontWeight = FontWeight.Medium) =
        TextStyle(fontFamily = Barlow, fontWeight = dicke, fontSize = groesse.sp, lineHeight = (groesse * 1.1f).sp)
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dunkel else Hell,
        typography = t.copy(
            headlineLarge = schild(38), headlineMedium = schild(30), headlineSmall = schild(26),
            titleLarge = schild(22), titleMedium = schild(20, FontWeight.SemiBold), labelLarge = schild(19, FontWeight.SemiBold),
        ),
        content = inhalt,
    )
}

/** Fläche mit eigener Farbe; Text und Symbole darin übernehmen [schrift]. */
@Composable
fun Flaeche(farbe: Color, schrift: Color, modifier: Modifier = Modifier, inhalt: @Composable () -> Unit) =
    Surface(modifier.fillMaxWidth(), color = farbe, contentColor = schrift, content = inhalt)

/** Umrandeter Knopf in der Schildfarbe; [gewaehlt] und [voll] (Hauptknopf) drehen die Farben um. */
@Composable
fun Knopf(text: String, bild: Int? = null, klick: () -> Unit) = Knopf(text, bild, gewaehlt = null, klick = klick)

@Composable
fun Knopf(text: String, bild: Int? = null, gewaehlt: Boolean?, voll: Boolean = false, klick: () -> Unit) {
    val schrift = LocalContentColor.current
    val grund = LocalSchildfarbe.current
    val an = voll || gewaehlt == true
    Row(
        Modifier.heightIn(min = 48.dp).clip(CircleShape)
            .background(if (an) schrift else Color.Transparent)
            .border(1.5.dp, schrift, CircleShape)
            .then(if (gewaehlt == null) Modifier.clickable(role = Role.Button, onClick = klick) else Modifier.toggleable(gewaehlt, role = Role.Switch) { klick() })
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val farbe = if (an) grund else schrift
        bild?.let { Icon(painterResource(it), null, Modifier.size(20.dp), tint = farbe) }
        Text(text, color = farbe, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

val LocalSchildfarbe = staticCompositionLocalOf { Color.Black }

val Schild.bild get() = when (this) {
    Schild.JETZT -> R.drawable.ic_jetzt
    Schild.HEUTE -> R.drawable.ic_heute
    Schild.SPAETI -> R.drawable.ic_spaeti
    Schild.BAR -> R.drawable.ic_bar
    Schild.ESSEN -> R.drawable.ic_essen
    Schild.CAFE -> R.drawable.ic_cafe
    Schild.GEMERKT -> R.drawable.ic_gemerkt
    Schild.EIS -> R.drawable.ic_eis
    Schild.BADEN -> R.drawable.ic_baden
    Schild.KULTUR -> R.drawable.ic_kultur
    Schild.NATUR -> R.drawable.ic_natur
    Schild.SPASS -> R.drawable.ic_spass
}

/** Die Schilder als Symbole am Daumen, gleich auf Startseite und Karte. */
@Composable
fun SchildLeiste(a: Ansicht, waehlen: (Schild) -> Unit, modifier: Modifier = Modifier, aufKarte: Boolean = false) {
    val schrift = LocalContentColor.current
    val grund = LocalSchildfarbe.current
    val alle = schilder(a.jetzt.monthValue)
    // Beim Wechsel zwischen Kompass und Karte bleibt das gewählte Schild sichtbar.
    val stelle = rememberLazyListState((alle.indexOf(a.filter.schild) - 3).coerceAtLeast(0))
    LazyRow(modifier.fillMaxWidth().selectableGroup(), stelle, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        items(alle) { s ->
            val an = s == a.filter.schild
            // Auf der Karte zeigt das erste Schild alle Orte, nicht nur passende: dort keine Uhr.
            val alleOrte = aufKarte && s == Schild.JETZT
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(if (an) schrift else Color.Transparent)
                    .selectable(an, role = Role.Tab) { waehlen(s) },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(if (alleOrte) R.drawable.ic_alle else s.bild), if (alleOrte) "Alle Orte" else s.titel, Modifier.size(26.dp), tint = if (an) grund else schrift) }
        }
    }
}

@Composable
fun Punktfarbe(k: Kategorie) = Box(Modifier.size(14.dp).background(Color(k.schild.farbe), CircleShape))

fun statusText(o: Ort, jetzt: LocalDateTime) = if (o.kiez != null) "ohne Öffnungszeiten" else if (o.termine.isNotEmpty()) terminText(o, jetzt) else when (o.status(jetzt)) {
    Status.OFFEN -> "jetzt geöffnet"
    Status.ZU -> "geschlossen"
    Status.UNBEKANNT -> "Zeiten unbekannt"
}

@Composable
fun statusFarbe(o: Ort, jetzt: LocalDateTime): Color = when (o.status(jetzt)) {
    Status.OFFEN -> if (isSystemInDarkTheme()) Color(0xFF7BD39A) else Color(0xFF1C7A43)
    Status.ZU -> if (isSystemInDarkTheme()) Color(0xFFFF9C86) else Color(0xFFB3381C)
    Status.UNBEKANNT -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun OrtZeile(t: Treffer, jetzt: LocalDateTime, erkundet: Boolean, klick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = klick).heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Punktfarbe(t.ort.kategorie)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.ort.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                // Bei "Erkundeter Ort" steht es schon in der Art.
                t.ort.art + (if (erkundet && t.ort.art != Kategorie.ANDERES.titel) ", erkundet" else "") + ", " + statusText(t.ort, jetzt),
                style = MaterialTheme.typography.bodyMedium, color = statusFarbe(t.ort, jetzt),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(entfernungText(t.entfernung), style = MaterialTheme.typography.headlineSmall)
    }
}

/** Vorgeschriebene Nennung der Datenquellen, darüber nur bei Bedarf ein Hinweis zum Laden. */
@Composable
fun DatenZeile(l: Ladestand) {
    val context = LocalContext.current
    val zeit = l.stand?.let {
        DateTimeFormatter.ofPattern("d.M., H:mm").format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
    }
    val hinweis = when {
        l.laedt -> null
        l.fehler && zeit != null -> "Ortsdienst gerade nicht erreichbar. Gespeicherte Orte vom $zeit."
        l.fehler -> "Ortsdienst gerade nicht erreichbar. Nur die Eisbahnen sind da."
        zeit == null -> "Bisher nur die Eisbahnen geladen"
        else -> null
    }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp)) {
        if (hinweis != null) Text(hinweis, style = MaterialTheme.typography.bodySmall)
        Text(
            "© OpenStreetMap (ODbL), kulturdaten.berlin (CC BY)",
            Modifier.clickable { oeffnen(context, "https://www.openstreetmap.org/copyright") },
            style = MaterialTheme.typography.bodySmall, textDecoration = TextDecoration.Underline,
        )
    }
}

@Composable
fun StandortHinweis(erlaubt: Boolean, erlauben: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        if (erlaubt) {
            Text("Standort wird gesucht …", style = MaterialTheme.typography.headlineMedium)
            Text("Geht am schnellsten draußen oder am Fenster. Ist der Standort am Handy eingeschaltet?")
        } else {
            Text("Dein Standort fehlt noch", style = MaterialTheme.typography.headlineMedium)
            Text("Er bleibt auf dem Handy. Der Ortsdienst bekommt nur einen auf etwa 2 km gerundeten Bereich.")
            Knopf("Standort erlauben", klick = erlauben)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrtBlatt(ort: Ort, a: Ansicht, zu: () -> Unit, merken: (Ort) -> Unit, zumKompass: (Ort) -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = zu, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionLocalProvider(LocalSchildfarbe provides MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Punktfarbe(ort.kategorie)
                Spacer(Modifier.width(8.dp))
                val weg = a.hier?.let { ", ${entfernungText(entfernung(it, ort.punkt))} Luftlinie" }.orEmpty()
                Text(ort.art + weg, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(ort.name, style = MaterialTheme.typography.headlineLarge)
            Text(statusText(ort, a.jetzt), color = statusFarbe(ort, a.jetzt), fontWeight = FontWeight.SemiBold)
            if (ort.id in a.gemerkt) Text("Erkundet und empfohlen", fontWeight = FontWeight.SemiBold)
            val tag = a.jetzt.toLocalDate()
            if (ort.termine.isEmpty() && ort.kiez == null) {
                Text("Heute: " + ort.heuteText(tag))
                Text("Morgen: " + ort.heuteText(tag.plusDays(1)))
            }
            if (ort.saison == null && ort.termine.isEmpty() && ort.status(a.jetzt) != Status.UNBEKANNT && sonderzeitenWahrscheinlich(tag)) {
                Text("Heute gelten oft Sonderzeiten.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ort.adresse?.let { Text(it) }
            ort.info?.let { Text(it, Modifier.padding(top = 6.dp), maxLines = 12, overflow = TextOverflow.Ellipsis) }
            ort.kiez?.let { Text(it.tipp); Quellen(it.quellen) }
            ort.saison?.let { s ->
                Text(s.info)
                val bis = s.bis?.let { "bis ${datum(it)}" } ?: "Ende nicht bekannt"
                Text("Saison: " + (s.von?.let { "ab ${datum(it)}, " }.orEmpty()) + bis)
                Text(
                    "Geprüft am ${datum(s.geprueft)}, Quelle ansehen",
                    Modifier.clickable { oeffnen(context, s.quelle) }.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
            }
            Button({ zumKompass(ort) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Kompass dorthin") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Knopf("Erkundet".takeIf { ort.id in a.gemerkt } ?: "Speichern", R.drawable.ic_gemerkt, gewaehlt = ort.id in a.gemerkt) { merken(ort) }
                Knopf("Google Maps") { oeffnen(context, googleMaps(ort)) }
                ort.link?.let { Knopf("Webseite") { oeffnen(context, it) } }
            }
        }
        }
    }
}

@Composable
fun Quellen(quellen: List<Quelle>) {
    val context = LocalContext.current
    quellen.forEach { q ->
        Box(Modifier.clickable { oeffnen(context, q.url) }.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            Text("Quelle: ${q.name}", style = MaterialTheme.typography.bodySmall, textDecoration = TextDecoration.Underline)
        }
    }
}

/** Mit vollständiger Adresse nach dem Namen suchen (zeigt Fotos und Bewertungen), sonst exakt die Koordinate. */
fun googleMaps(o: Ort): String {
    val suche = if (o.adresse?.contains(Regex("""\d{5}""")) == true) "${o.name}, ${o.adresse}" else "${o.punkt.lat},${o.punkt.lon}"
    return "https://www.google.com/maps/search/?api=1&query=" + Uri.encode(suche)
}

fun oeffnen(context: Context, adresse: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(adresse)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Keine App zum Öffnen gefunden", Toast.LENGTH_SHORT).show()
    }
}
