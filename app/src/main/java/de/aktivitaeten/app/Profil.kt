package de.aktivitaeten.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Nur auf diesem Handy. Kein Konto. */
data class Profil(val name: String = "", val farbe: Long = FARBEN.values.first())

private val FARBEN = mapOf(
    "Gelb" to 0xFFFFC400, "Hellblau" to 0xFF5CC8F5, "Hellgrün" to 0xFFA8D86B, "Orange" to 0xFFFF7A1A, "Rot" to 0xFFD0301A, "Blau" to 0xFF1743D1,
)

class Profilspeicher(private val context: Context) {
    private val bild = File(context.filesDir, "profilbild.jpg")

    private val ablage = context.getSharedPreferences("profil", Context.MODE_PRIVATE)
    fun lesen() = Profil().let { Profil(ablage.getString("name", null) ?: it.name, ablage.getLong("farbe", it.farbe)) }
    fun schreiben(p: Profil) = ablage.edit { putString("name", p.name); putLong("farbe", p.farbe) }
    fun bildLesen(): Bitmap? = BitmapFactory.decodeFile(bild.path)
    fun bildLoeschen() { bild.delete() }

    /** Klein, quadratisch und neu gespeichert: So bleiben Aufnahmeort und andere Fotodaten draußen. */
    fun bildSchreiben(quelle: Uri): Bitmap {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, quelle)) { d, info, _ ->
            val (w, h) = info.size.run { width to height }
            val mass = PROFILBILD / minOf(w, h).toFloat()
            val breit = maxOf(PROFILBILD, (w * mass).roundToInt())
            val hoch = maxOf(PROFILBILD, (h * mass).roundToInt())
            d.setTargetSize(breit, hoch)
            d.crop = Rect((breit - PROFILBILD) / 2, (hoch - PROFILBILD) / 2, (breit + PROFILBILD) / 2, (hoch + PROFILBILD) / 2)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val neu = File(bild.path + ".neu")
        val fertig = neu.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (!fertig || !neu.renameTo(bild)) throw IOException("Speichern fehlgeschlagen")
        return b
    }
}

/** Kantenlänge in Pixeln. */
private const val PROFILBILD = 512

@Composable
fun ProfilSeite(modell: AppModell, a: Ansicht, orteZeigen: () -> Unit) {
    val p by modell.profil.collectAsStateWithLifecycle()
    val bild by modell.profilbild.collectAsStateWithLifecycle()
    var bildFehler by rememberSaveable { mutableStateOf(false) }
    var bearbeiten by rememberSaveable { mutableStateOf(false) }
    var meldung by rememberSaveable { mutableStateOf<String?>(null) }
    val lauf = rememberCoroutineScope()
    val sichern = rememberLauncherForActivityResult(CreateDocument("application/json")) { ziel ->
        if (ziel != null) lauf.launch { meldung = if (modell.sichern(ziel)) "Gesichert: ${orteText(a.gemerkt.size)}." else "Sichern hat nicht geklappt. Versuch einen anderen Ordner." }
    }
    val holen = rememberLauncherForActivityResult(OpenDocument()) { quelle ->
        if (quelle != null) lauf.launch {
            meldung = when (val n = modell.wiederherstellen(quelle)) {
                null -> "Das ist keine Sicherung dieser App. Es wurde nichts geändert."
                0 -> "Alle Orte aus der Datei sind schon da."
                else -> "Dazugekommen: ${orteText(n)}."
            }
        }
    }
    // Die Fotoauswahl von Android gibt nur das eine gewählte Bild frei, ohne Berechtigung für alle Fotos.
    val waehlen = rememberLauncherForActivityResult(PickVisualMedia()) { quelle -> if (quelle != null) lauf.launch { bildFehler = !modell.profilbildSetzen(quelle) } }
    val bildWaehlen = { waehlen.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Profil", style = MaterialTheme.typography.headlineLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val grund = Color(p.farbe)
            val schrift = if (grund.luminance() > 0.3f) Color(Schild.JETZT.farbe) else Color.White
            Box(
                Modifier.size(80.dp).clip(CircleShape).background(grund).clickable(onClickLabel = "Profilbild wählen", onClick = bildWaehlen),
                contentAlignment = Alignment.Center,
            ) {
                val foto = bild
                if (foto != null) Image(foto.asImageBitmap(), "Profilbild", Modifier.fillMaxSize())
                else if (p.name.isEmpty()) Icon(painterResource(R.drawable.ic_profil), null, Modifier.size(40.dp), tint = schrift)
                else Text(p.name.take(1).uppercase(), color = schrift, style = MaterialTheme.typography.headlineLarge)
            }
            Text(p.name.ifEmpty { "Noch kein Name" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Knopf("Name und Farbe") { bearbeiten = true }
            Knopf(if (bild == null) "Bild hinzufügen" else "Bild ändern", klick = bildWaehlen)
            if (bild != null) Knopf("Bild entfernen", klick = modell::profilbildLoeschen)
        }
        if (bildFehler) Text("Das Bild lässt sich nicht öffnen. Versuch ein anderes.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })

        Text("Meine Orte", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
        val anzahl = a.gemerkt.size
        Column(
            Modifier.fillMaxWidth().clip(KARTE).background(Color(Schild.GEMERKT.farbe))
                .then(if (anzahl > 0) Modifier.clickable(onClickLabel = "Auf der Karte zeigen", onClick = orteZeigen) else Modifier).padding(18.dp),
        ) {
            Text(if (anzahl == 0) "Noch kein Ort erkundet" else "${orteText(anzahl)} erkundet", color = Color(Schild.GEMERKT.schrift), style = MaterialTheme.typography.headlineMedium)
            if (anzahl > 0) Text("Auf der Karte zeigen", color = Color(Schild.GEMERKT.schrift))
        }
        Knopf("Ort eintragen", R.drawable.ic_plus, gewaehlt = null, voll = true, modifier = Modifier.fillMaxWidth()) { modell.neu.value = Entwurf() }

        Text("Sicherung", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge)
        Text("Alles liegt nur auf diesem Handy. Ohne Sicherung ist es weg, wenn du die App löschst.")
        if (anzahl > 0) Knopf("Orte als Datei sichern", gewaehlt = null, modifier = Modifier.fillMaxWidth()) { meldung = null; sichern.launch("aktivitaeten-orte-${LocalDate.now()}.json") }
        Knopf("Orte aus Datei holen", gewaehlt = null, modifier = Modifier.fillMaxWidth()) { meldung = null; holen.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        meldung?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge) }
    }
    if (bearbeiten) ProfilDialog(p, { bearbeiten = false }) { modell.profilSetzen(it); bearbeiten = false }
}

private fun orteText(n: Int) = if (n == 1) "1 Ort" else "$n Orte"

@Composable
private fun ProfilDialog(p: Profil, zu: () -> Unit, speichern: (Profil) -> Unit) {
    var name by rememberSaveable { mutableStateOf(p.name) }
    var farbe by rememberSaveable { mutableStateOf(p.farbe) }
    AlertDialog(
        onDismissRequest = zu,
        title = { Text("Profil bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Name, ein Spitzname reicht") }, singleLine = true)
                Text("Farbe")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FARBEN.forEach { (titel, f) ->
                        val rand = MaterialTheme.colorScheme.onSurface
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).then(if (f == farbe) Modifier.border(3.dp, rand, CircleShape) else Modifier).padding(6.dp)
                                .background(Color(f), CircleShape).selectable(f == farbe, role = Role.RadioButton) { farbe = f }.semantics { contentDescription = titel },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton({ speichern(Profil(name.trim(), farbe)) }) { Text("Speichern") } },
        dismissButton = { TextButton(zu) { Text("Abbrechen") } },
    )
}
