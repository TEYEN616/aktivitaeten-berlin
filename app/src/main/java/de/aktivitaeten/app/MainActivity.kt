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

@Composable
private fun App(modell: AppModell) {
    var karte by rememberSaveable { mutableStateOf(false) }
    val ansicht by modell.ansicht.collectAsStateWithLifecycle()
    val laden by modell.laden.collectAsStateWithLifecycle()
    val detail by modell.detail.collectAsStateWithLifecycle()
    val erlaubt by modell.erlaubt.collectAsStateWithLifecycle()
    val fragen = rememberLauncherForActivityResult(RequestMultiplePermissions()) { modell.ortungStarten() }
    val erlauben = { fragen.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
    LaunchedEffect(Unit) { if (!modell.erlaubt.value) erlauben() }
    var rad by rememberSaveable { mutableStateOf(false) }
    var tour by rememberSaveable { mutableStateOf(false) }
    BackHandler(karte || rad || tour) { karte = false; rad = false; tour = false }
    val zumKompass = { ort: Ort -> modell.zielSetzen(ort); modell.detail.value = null; karte = false; rad = false; tour = false }

    // Auf der Karte gehört die Farbe zum gewählten Schild, nicht zum Ziel des Kompasses.
    val schild = if (rad || tour) Schild.JETZT else if (karte) ansicht.filter.schild else ansicht.farbschild
    val grund by animateColorAsState(Color(schild.farbe), tween(350), label = "grund")
    val schrift by animateColorAsState(Color(schild.schrift), tween(350), label = "schrift")

    val dunkel = isSystemInDarkTheme()
    val fenster = LocalActivity.current?.window
    val schriftDunkel = Color(schild.schrift).luminance() < 0.5f
    LaunchedEffect(karte, schriftDunkel, dunkel) {
        fenster?.let {
            val leisten = WindowCompat.getInsetsController(it, it.decorView)
            leisten.isAppearanceLightStatusBars = if (karte) !dunkel else schriftDunkel
            leisten.isAppearanceLightNavigationBars = schriftDunkel
        }
    }

    CompositionLocalProvider(LocalSchildfarbe provides grund) {
        Flaeche(grund, schrift, Modifier.fillMaxSize()) {
            if (tour) TourSeite(modell, ansicht, erlaubt, erlauben) { tour = false }
            else if (rad) RadSeite(ansicht, erlaubt, erlauben, { rad = false }, { modell.detail.value = it }, zumKompass)
            else if (karte) KartenSeite(modell, ansicht, laden, erlaubt, erlauben) { karte = false }
            else SchildSeite(modell, ansicht, laden, erlaubt, erlauben, { karte = true }, { rad = true }) { tour = true }
        }
    }
    detail?.let { ort ->
        OrtBlatt(ort, ansicht, { modell.detail.value = null }, modell::merken, zumKompass)
    }
}
