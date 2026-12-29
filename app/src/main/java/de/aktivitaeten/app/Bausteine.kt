package de.aktivitaeten.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
    primary = Color(0xFF14213D), onPrimary = Color.White, secondary = Color(0xFF14213D),
    primaryContainer = Color(0xFF14213D), onPrimaryContainer = Color.White,
    secondaryContainer = Color(0xFFE9EDF5), onSecondaryContainer = Color(0xFF14213D),
    background = Color.White, onBackground = Color(0xFF14213D),
    surface = Color.White, onSurface = Color(0xFF14213D), onSurfaceVariant = Color(0xFF4A5672),
    surfaceContainer = Color.White, surfaceContainerLow = Color.White, surfaceContainerHigh = Color.White, outline = Color(0xFF75809A),
)
private val Dunkel = darkColorScheme(
    primary = Color.White, onPrimary = Color(0xFF14213D), secondary = Color.White,
    primaryContainer = Color.White, onPrimaryContainer = Color(0xFF14213D),
    secondaryContainer = Color(0xFF2A3A5E), onSecondaryContainer = Color.White,
    background = Color(0xFF14213D), onBackground = Color.White,
    surface = Color(0xFF14213D), onSurface = Color.White, onSurfaceVariant = Color(0xFFB9C4DC),
    surfaceContainer = Color(0xFF14213D), surfaceContainerLow = Color(0xFF14213D), surfaceContainerHigh = Color(0xFF14213D), outline = Color(0xFF8A97B8),
)

/** Barlow nur für große Titel, sonst die Schrift des Handys. */
@Composable
fun AppThema(inhalt: @Composable () -> Unit) {
    val t = Typography().run {
        fun eng(s: TextStyle) = s.copy(letterSpacing = 0.sp)
        copy(bodyLarge = eng(bodyLarge), bodyMedium = eng(bodyMedium), bodySmall = eng(bodySmall), labelMedium = eng(labelMedium), labelSmall = eng(labelSmall))
    }
    fun gross(groesse: Int) = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = groesse.sp, lineHeight = (groesse * 1.15f).sp)
    fun schrift(groesse: Int, dicke: FontWeight) = t.bodyLarge.copy(fontSize = groesse.sp, fontWeight = dicke, lineHeight = (groesse * 1.35f).sp)
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dunkel else Hell,
        typography = t.copy(
            headlineLarge = gross(38), headlineMedium = gross(32), headlineSmall = gross(27),
            titleLarge = schrift(17, FontWeight.Medium), titleMedium = schrift(16, FontWeight.SemiBold), labelLarge = schrift(15, FontWeight.Medium),
        ),
        content = inhalt,
    )
}

/** Fläche mit eigener Farbe; Text und Symbole darin übernehmen [schrift]. */
@Composable
fun Flaeche(farbe: Color, schrift: Color, modifier: Modifier = Modifier, inhalt: @Composable () -> Unit) =
    Surface(modifier.fillMaxWidth(), color = farbe, contentColor = schrift, content = inhalt)

/** Ruhiger Knopf ohne Umrandung; [gewaehlt] und [voll] (Hauptknopf) drehen die Farben um. */
@Composable
fun Knopf(text: String, bild: Int? = null, klick: () -> Unit) = Knopf(text, bild, gewaehlt = null, klick = klick)

@Composable
fun Knopf(text: String, bild: Int? = null, gewaehlt: Boolean?, voll: Boolean = false, modifier: Modifier = Modifier, klick: () -> Unit) {
    val schrift = LocalContentColor.current
    val grund = LocalSchildfarbe.current
    val an = voll || gewaehlt == true
    // Auf farbigem Grund abgetönt, sodass der Text mindestens 4,5:1 Kontrast behält.
    val ruhig = when {
        grund == MaterialTheme.colorScheme.surface -> MaterialTheme.colorScheme.secondaryContainer
        schrift.luminance() > 0.5f && grund.luminance() > 0.05f -> Color.Black.copy(alpha = 0.14f)
        else -> schrift.copy(alpha = 0.08f)
    }
    Row(
        modifier.heightIn(min = 48.dp).clip(CircleShape)
            .background(if (an) schrift else ruhig)
            .then(if (gewaehlt == null) Modifier.clickable(role = Role.Button, onClick = klick) else Modifier.toggleable(gewaehlt, role = Role.Switch) { klick() })
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        val farbe = if (an) grund else schrift
        bild?.let { Icon(painterResource(it), null, Modifier.size(20.dp), tint = farbe) }
        Text(text, color = farbe, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

/** Hauptknopf in der Farbe der Art. Im Dunkeln die hellere ihrer beiden Farben, sonst verschwindet er im Blatt. */
@Composable
fun Artknopf(text: String, art: Schild, modifier: Modifier = Modifier, klick: () -> Unit) {
    val (dunkler, heller) = listOf(Color(art.farbe), Color(art.schrift)).sortedBy { it.luminance() }
    val flaeche = if (isSystemInDarkTheme()) heller else Color(art.farbe)
    CompositionLocalProvider(LocalContentColor provides flaeche, LocalSchildfarbe provides if (flaeche == heller) dunkler else heller) {
        Knopf(text, gewaehlt = null, voll = true, modifier = modifier, klick = klick)
    }
}

/** Oben runde Fläche, die von unten in die Seite ragt. */
val BLATT = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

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

/** Arten zur Auswahl, gleich auf Karte und Glücksrad. [mehrere]: Es dürfen mehrere an sein. [zu]: grau und nicht wählbar, mit dem Grund. */
@Composable
fun Artenzeile(
    arten: List<Schild>, an: (Schild) -> Boolean, mehrere: Boolean, modifier: Modifier = Modifier, zu: Map<Schild, String> = emptyMap(),
    aufKarte: Boolean = false, rand: PaddingValues = PaddingValues(horizontal = 16.dp), waehlen: (Schild) -> Unit,
) {
    val farben = MaterialTheme.colorScheme
    LazyRow(
        modifier.fillMaxWidth().then(if (mehrere) Modifier else Modifier.selectableGroup()),
        contentPadding = rand, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(arten, key = { it.name }) { s ->
            val gewaehlt = an(s)
            val alle = s == Schild.JETZT
            val schrift = if (!gewaehlt) farben.onSurface else if (alle) farben.onPrimary else Color(s.schrift)
            val grund = if (!gewaehlt) (if (aufKarte) farben.surface else farben.secondaryContainer) else if (alle) farben.primary else Color(s.farbe)
            Row(
                Modifier.alpha(if (s in zu) 0.5f else 1f).then(if (aufKarte) Modifier.shadow(2.dp, CircleShape) else Modifier)
                    .heightIn(min = 48.dp).clip(CircleShape).background(grund)
                    .then(
                        if (mehrere) Modifier.toggleable(gewaehlt, enabled = s !in zu, role = Role.Switch) { waehlen(s) }
                        else Modifier.selectable(gewaehlt, role = Role.Tab) { waehlen(s) },
                    ).padding(start = 13.dp, end = 15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(painterResource(if (alle) R.drawable.ic_alle else s.bild), null, Modifier.size(20.dp), tint = if (gewaehlt || alle) schrift else farben.onSurfaceVariant)
                Text(if (alle) "Alle" else s.titel + zu[s]?.let { ", $it" }.orEmpty(), color = schrift, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
fun Punktfarbe(k: Kategorie) = Box(Modifier.size(14.dp).background(Color(k.schild.farbe), CircleShape))

fun statusText(o: Ort, jetzt: LocalDateTime) = if (o.kiez != null) "ohne Öffnungszeiten" else if (o.termine.isNotEmpty()) terminText(o, jetzt) else when (o.status(jetzt)) {
    Status.OFFEN -> if (o.immerOffen) "immer offen" else "jetzt geöffnet"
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
        Text(entfernungText(t.entfernung), style = MaterialTheme.typography.titleMedium)
    }
}

/** Nur wenn beim Laden etwas fehlt. */
fun ladehinweis(l: Ladestand, umkreis: Umkreis): String? {
    if (umkreis.brauchtStadt && l.stadtFehler && !l.stadtLaedt) return "Für diesen Umkreis fehlen noch Orte. Tippe oben rechts auf den Kreispfeil."
    val zeit = l.stand?.let { DateTimeFormatter.ofPattern("d.M., H:mm").format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) }
    return when {
        l.laedt || !l.fehler -> null
        zeit != null -> "Ortsdienst gerade nicht erreichbar. Gespeicherte Orte vom $zeit."
        else -> "Ortsdienst gerade nicht erreichbar. Nur die Eisbahnen sind da."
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
