package de.aktivitaeten.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import java.io.File
import kotlinx.coroutines.launch

/** Das Bild, sonst der Anfangsbuchstabe auf der eigenen Farbe. */
@Composable
fun Profilbild(p: Profil, bild: Bitmap?, stil: TextStyle, modifier: Modifier) {
    val grund = Color(p.farbe)
    val schrift = if (grund.luminance() > 0.3f) Color(Schild.JETZT.farbe) else Color.White
    Box(modifier.background(grund), contentAlignment = Alignment.Center) {
        if (bild != null) Image(bild.asImageBitmap(), "Profilbild", Modifier.fillMaxSize())
        else if (p.name.isEmpty()) Icon(painterResource(R.drawable.ic_profil), "Profilbild", Modifier.fillMaxSize(0.5f), tint = schrift)
        else Text(p.name.take(1).uppercase(), color = schrift, style = stil)
    }
}

/** Schwarze Vollbildansicht; der Stift öffnet das Blatt zum Ändern. */
@Composable
fun Profilbildansicht(modell: AppModell, p: Profil, bild: Bitmap?, zu: () -> Unit) {
    val context = LocalContext.current
    val lauf = rememberCoroutineScope()
    var aendern by rememberSaveable { mutableStateOf(false) }
    var entfernen by rememberSaveable { mutableStateOf(false) }
    var fehler by rememberSaveable { mutableStateOf(false) }
    // Die Fotoauswahl von Android gibt nur das eine gewählte Bild frei, ohne Berechtigung für alle Fotos.
    val galerie = rememberLauncherForActivityResult(PickVisualMedia()) { quelle -> if (quelle != null) lauf.launch { fehler = !modell.profilbildSetzen(quelle) } }
    val aufnahme = freigabe(context, "kamera.jpg")
    val kamera = rememberLauncherForActivityResult(TakePicture()) { fertig ->
        lauf.launch {
            if (fertig) fehler = !modell.profilbildSetzen(adresse(context, aufnahme))
            aufnahme.delete()
        }
    }

    Dialog(zu, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val fenster = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(fenster) {
            if (fenster != null) WindowCompat.getInsetsController(fenster, fenster.decorView).run { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Bildknopf(R.drawable.ic_zurueck, "Zurück", zu)
                    Text("Profilbild", Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleLarge)
                    Bildknopf(R.drawable.ic_stift, "Profilbild ändern") { aendern = true }
                    if (bild != null) Bildknopf(R.drawable.ic_teilen, "Profilbild teilen") { teilen(context) }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Profilbild(p, bild, MaterialTheme.typography.displayLarge, Modifier.fillMaxWidth().aspectRatio(1f))
                }
                if (fehler) Text("Das Bild lässt sich nicht öffnen. Versuch ein anderes.", Modifier.padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        if (aendern) Bildblatt(
            entfernen = if (bild == null) null else ({ aendern = false; entfernen = true }),
            kamera = {
                aendern = false
                try {
                    kamera.launch(adresse(context, aufnahme))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "Keine Kamera-App gefunden", Toast.LENGTH_SHORT).show()
                }
            },
            galerie = { aendern = false; galerie.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        ) { aendern = false }
        if (entfernen) AlertDialog(
            onDismissRequest = { entfernen = false },
            title = { Text("Profilbild entfernen?") },
            text = { Text("Bilder in deiner Galerie bleiben erhalten.") },
            confirmButton = { TextButton({ entfernen = false; modell.profilbildLoeschen() }) { Text("Entfernen") } },
            dismissButton = { TextButton({ entfernen = false }) { Text("Abbrechen") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Bildblatt(entfernen: (() -> Unit)?, kamera: () -> Unit, galerie: () -> Unit, zu: () -> Unit) {
    ModalBottomSheet(
        zu, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(Schild.JETZT.farbe), contentColor = Color(Schild.JETZT.schrift),
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Bildknopf(R.drawable.ic_zu, "Schließen", zu)
                if (entfernen != null) Bildknopf(R.drawable.ic_papierkorb, "Profilbild entfernen", entfernen)
            }
            Text("Profilbild", style = MaterialTheme.typography.titleLarge)
        }
        Blattzeile(R.drawable.ic_kamera, "Kamera", kamera)
        Blattzeile(R.drawable.ic_galerie, "Galerie", galerie)
    }
}

@Composable
private fun Bildknopf(bild: Int, text: String, klick: () -> Unit) = IconButton(klick) { Icon(painterResource(bild), text) }

@Composable
private fun Blattzeile(bild: Int, text: String, klick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = klick).heightIn(min = 60.dp).padding(horizontal = 20.dp),
    Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
) {
    Icon(painterResource(bild), null, Modifier.size(26.dp))
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

private fun adresse(context: Context, datei: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".dateien", datei)

/** Gibt nur eine Kopie frei, und nur an die App, die man im Teilen-Menü wählt. */
private fun teilen(context: Context) {
    val bild = adresse(context, profilbildDatei(context).copyTo(freigabe(context, "profilbild.jpg"), overwrite = true))
    val senden = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, bild).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    senden.clipData = ClipData.newRawUri(null, bild)
    context.startActivity(Intent.createChooser(senden, null))
}
