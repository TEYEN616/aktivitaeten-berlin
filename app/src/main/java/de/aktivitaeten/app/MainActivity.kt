package de.aktivitaeten.app

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val modell: AppModell by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppThema { App(modell) } }
    }

    override fun onStart() {
        super.onStart()
        modell.ortungStarten()
    }

    override fun onStop() {
        modell.ortungStoppen()
        super.onStop()
    }
}

/** In der Leiste stehen alle außer dem Kompass. */
enum class Seite(val titel: String, val bild: Int) {
    KARTE("Karte", R.drawable.ic_karte), RAD("Rad", R.drawable.ic_rad), TOUR("Tour", R.drawable.ic_tour), PROFIL("Profil", R.drawable.ic_profil),
    KOMPASS("Kompass", R.drawable.ic_kompass),
}

@Composable
private fun App(modell: AppModell) {
    var seite by rememberSaveable { mutableStateOf(Seite.KARTE) }
    val ansicht by modell.ansicht.collectAsStateWithLifecycle()
    val laden by modell.laden.collectAsStateWithLifecycle()
    val detail by modell.detail.collectAsStateWithLifecycle()
    val neu by modell.neu.collectAsStateWithLifecycle()
    val erlaubt by modell.erlaubt.collectAsStateWithLifecycle()
    val fragen = rememberLauncherForActivityResult(RequestMultiplePermissions()) { modell.ortungStarten() }
    val erlauben = { fragen.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
    LaunchedEffect(Unit) { if (!modell.erlaubt.value) erlauben() }
    // Von der Karte geöffnet, dreht das Glücksrad von selbst.
    var vonKarte by rememberSaveable { mutableStateOf(false) }
    val oeffne = { s: Seite ->
        vonKarte = seite == Seite.KARTE
        modell.detail.value = null
        if (seite == Seite.KOMPASS && s != Seite.KOMPASS) modell.kompassBeenden()
        seite = s
    }
    BackHandler(seite != Seite.KARTE) { oeffne(Seite.KARTE) }
    BackHandler(detail != null) { modell.detail.value = null }
    val loslaufen = { ort: Ort -> oeffne(Seite.KOMPASS); modell.zielSetzen(ort) }

    // Nur der Kompass ist vollflächig farbig.
    val schild = ansicht.farbschild.takeIf { seite == Seite.KOMPASS }
    val farben = MaterialTheme.colorScheme
    val grund by animateColorAsState(schild?.let { Color(it.farbe) } ?: farben.surface, tween(350), label = "grund")
    val schrift by animateColorAsState(schild?.let { Color(it.schrift) } ?: farben.onSurface, tween(350), label = "schrift")

    val fenster = LocalActivity.current?.window
    val schriftDunkel = (schild?.let { Color(it.schrift) } ?: farben.onSurface).luminance() < 0.5f
    LaunchedEffect(schriftDunkel) {
        fenster?.let {
            val leisten = WindowCompat.getInsetsController(it, it.decorView)
            leisten.isAppearanceLightStatusBars = schriftDunkel
            leisten.isAppearanceLightNavigationBars = schriftDunkel
        }
    }

    CompositionLocalProvider(LocalSchildfarbe provides grund) {
        Flaeche(grund, schrift, Modifier.fillMaxSize()) {
            Column {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // Auf der Karte gehört das Blatt zur Seite, sonst liegt es darüber und die Seite bleibt bestehen.
                    val blatt = detail.takeIf { seite != Seite.KARTE }
                    Box(if (blatt != null) Modifier.clearAndSetSemantics {} else Modifier) {
                        when (seite) {
                            Seite.KARTE -> KartenSeite(modell, ansicht, laden, detail, erlaubt, erlauben, oeffne, loslaufen)
                            Seite.KOMPASS -> SchildSeite(modell, ansicht, laden, erlaubt, erlauben) { oeffne(Seite.KARTE) }
                            Seite.RAD -> RadSeite(ansicht, laden, erlaubt, erlauben, vonKarte, { modell.detail.value = it }, loslaufen)
                            Seite.TOUR -> TourSeite(modell, ansicht, erlaubt, erlauben)
                            Seite.PROFIL -> ProfilSeite(modell, ansicht) { modell.schildWaehlen(Schild.GEMERKT); oeffne(Seite.KARTE) }
                        }
                    }
                    if (blatt != null) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(null, null, onClickLabel = "Schließen") { modell.detail.value = null })
                        Box(Modifier.align(Alignment.BottomCenter).background(farben.surface, BLATT).then(if (seite == Seite.KOMPASS) Modifier.navigationBarsPadding() else Modifier)) {
                            OrtBlatt(modell, blatt, ansicht, loslaufen = loslaufen)
                        }
                    }
                }
                if (seite != Seite.KOMPASS) Leiste(seite, oeffne)
            }
        }
    }
    neu?.let { e ->
        NeuBlatt(modell, ansicht, laden, e) { ort ->
            modell.neu.value = null
            modell.schildWaehlen(Schild.JETZT)
            oeffne(Seite.KARTE)
            modell.detail.value = ort
        }
    }
}

/** Steht auf jeder Seite außer dem Kompass. „Karte“ führt immer zur Startseite. */
@Composable
private fun Leiste(seite: Seite, oeffne: (Seite) -> Unit) = Column {
    val farben = MaterialTheme.colorScheme
    HorizontalDivider(color = farben.secondaryContainer)
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp).selectableGroup()) {
        (Seite.entries - Seite.KOMPASS).forEach { s ->
            val an = s == seite
            val farbe = if (an) farben.onSurface else farben.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(KARTE).selectable(an, role = Role.Tab) { oeffne(s) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(60.dp, 32.dp).background(if (an) farben.secondaryContainer else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(s.bild), null, Modifier.size(24.dp), tint = farbe)
                }
                Text(s.titel, color = farbe, style = MaterialTheme.typography.labelMedium, fontWeight = if (an) FontWeight.SemiBold else null, maxLines = 1)
            }
        }
    }
}
