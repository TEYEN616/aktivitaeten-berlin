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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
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

enum class Seite { START, KOMPASS, KARTE, RAD, TOUR }

@Composable
private fun App(modell: AppModell) {
    var seite by rememberSaveable { mutableStateOf(Seite.START) }
    val ansicht by modell.ansicht.collectAsStateWithLifecycle()
    val laden by modell.laden.collectAsStateWithLifecycle()
    val detail by modell.detail.collectAsStateWithLifecycle()
    val erlaubt by modell.erlaubt.collectAsStateWithLifecycle()
    val fragen = rememberLauncherForActivityResult(RequestMultiplePermissions()) { modell.ortungStarten() }
    val erlauben = { fragen.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
    LaunchedEffect(Unit) { if (!modell.erlaubt.value) erlauben() }
    // Von der Startseite geöffnet, dreht das Glücksrad von selbst.
    var vomStart by rememberSaveable { mutableStateOf(false) }
    val oeffne = { s: Seite -> vomStart = seite == Seite.START; modell.detail.value = null; seite = s }
    BackHandler(seite != Seite.START) { seite = Seite.START }
    BackHandler(detail != null) { modell.detail.value = null }
    val zumKompass = { ort: Ort -> modell.zielSetzen(ort); oeffne(Seite.KOMPASS) }

    // Auf der Karte gehört die Farbe zum gewählten Schild, nicht zum Ziel des Kompasses.
    val aufKarte = seite == Seite.KARTE && detail == null
    val schild = if (detail != null) Schild.JETZT else when (seite) {
        Seite.KOMPASS -> ansicht.farbschild
        Seite.KARTE -> ansicht.filter.schild
        else -> Schild.JETZT
    }
    val grund by animateColorAsState(Color(schild.farbe), tween(350), label = "grund")
    val schrift by animateColorAsState(Color(schild.schrift), tween(350), label = "schrift")

    val dunkel = isSystemInDarkTheme()
    val fenster = LocalActivity.current?.window
    val schriftDunkel = Color(schild.schrift).luminance() < 0.5f
    LaunchedEffect(aufKarte, schriftDunkel, dunkel) {
        fenster?.let {
            val leisten = WindowCompat.getInsetsController(it, it.decorView)
            leisten.isAppearanceLightStatusBars = if (aufKarte) !dunkel else schriftDunkel
            leisten.isAppearanceLightNavigationBars = schriftDunkel
        }
    }

    CompositionLocalProvider(LocalSchildfarbe provides grund) {
        // Gemeinsamer Rahmen: Ohne ihn bleibt das Bild der Details nach dem Schließen stehen.
        Box(Modifier.fillMaxSize()) {
            // Die Seite bleibt unter den Details bestehen, sonst verlöre das Glücksrad sein Ergebnis.
            Box(if (detail != null) Modifier.clearAndSetSemantics {} else Modifier) {
                Flaeche(grund, schrift, Modifier.fillMaxSize()) {
                    when (seite) {
                        Seite.START -> StartSeite(modell, ansicht, laden, erlaubt, erlauben, oeffne)
                        Seite.KOMPASS -> SchildSeite(modell, ansicht, laden, erlaubt, erlauben, oeffne)
                        Seite.KARTE -> KartenSeite(modell, ansicht, laden) { oeffne(Seite.KOMPASS) }
                        Seite.RAD -> RadSeite(ansicht, erlaubt, erlauben, vomStart, { oeffne(Seite.KOMPASS) }, { modell.detail.value = it }, zumKompass)
                        Seite.TOUR -> TourSeite(modell, ansicht, erlaubt, erlauben) { oeffne(Seite.KOMPASS) }
                    }
                }
            }
            detail?.let { ort ->
                Flaeche(grund, schrift, Modifier.fillMaxSize()) { OrtSeite(modell, ort, ansicht, { oeffne(Seite.KOMPASS) }, zumKompass) }
            }
        }
    }
}
