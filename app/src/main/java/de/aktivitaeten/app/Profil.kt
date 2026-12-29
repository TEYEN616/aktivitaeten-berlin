package de.aktivitaeten.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
data class Profil(val name: String = "")

fun profilbildDatei(context: Context) = File(context.filesDir, "profilbild.jpg")

/** Nur dieser Ordner lässt sich für Kamera und Teilen freigeben. */
fun freigabe(context: Context, name: String) = File(context.cacheDir, "bilder").apply { mkdirs() }.resolve(name)

class Profilspeicher(private val context: Context) {
    private val bild = profilbildDatei(context)
    private val ablage = context.getSharedPreferences("profil", Context.MODE_PRIVATE)
    fun lesen() = Profil(ablage.getString("name", null).orEmpty())
    fun schreiben(p: Profil) = ablage.edit { putString("name", p.name) }
    fun bildLesen(): Bitmap? = BitmapFactory.decodeFile(bild.path)
    fun bildLoeschen() { bild.delete(); freigabe(context, "profilbild.jpg").delete() }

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
private const val PROFILBILD = 1080

@Composable
fun ProfilSeite(modell: AppModell, a: Ansicht, orteZeigen: () -> Unit) {
    val p by modell.profil.collectAsStateWithLifecycle()
    val bild by modell.profilbild.collectAsStateWithLifecycle()
    var bildZeigen by rememberSaveable { mutableStateOf(false) }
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
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Profil", style = MaterialTheme.typography.headlineLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Profilbild(p, bild, MaterialTheme.typography.headlineLarge, Modifier.size(80.dp).clip(CircleShape).clickable(onClickLabel = "Profilbild öffnen") { bildZeigen = true })
            Row(
                Modifier.weight(1f).clip(KARTE).clickable(onClickLabel = if (p.name.isEmpty()) "Name eintragen" else "Name ändern", role = Role.Button) { bearbeiten = true }.heightIn(min = 48.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                Text(p.name.ifEmpty { "Name eintragen" }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(painterResource(R.drawable.ic_stift), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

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
        if (anzahl > 0) Knopf("Orte als Datei sichern", gewaehlt = null, modifier = Modifier.fillMaxWidth()) { meldung = null; sichern.launch("umme-ecke-orte-${LocalDate.now()}.json") }
        Knopf("Orte aus Datei holen", gewaehlt = null, modifier = Modifier.fillMaxWidth()) { meldung = null; holen.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
        meldung?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge) }
    }
    if (bearbeiten) ProfilDialog(p, { bearbeiten = false }) { modell.profilSetzen(it); bearbeiten = false }
    if (bildZeigen) Profilbildansicht(modell, p, bild) { bildZeigen = false }
}

fun orteText(n: Int) = if (n == 1) "1 Ort" else "$n Orte"

@Composable
private fun ProfilDialog(p: Profil, zu: () -> Unit, speichern: (Profil) -> Unit) {
    var name by rememberSaveable { mutableStateOf(p.name) }
    AlertDialog(
        onDismissRequest = zu,
        title = { Text("Dein Name") },
        text = { OutlinedTextField(name, { name = it.take(24) }, label = { Text("Ein Spitzname reicht") }, singleLine = true) },
        confirmButton = { TextButton({ speichern(Profil(name.trim())) }) { Text("Speichern") } },
        dismissButton = { TextButton(zu) { Text("Abbrechen") } },
    )
}
