package de.aktivitaeten.app

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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

@androidx.compose.runtime.Composable
private fun App(modell: AppModell) {
    var reiter by rememberSaveable { mutableIntStateOf(0) }
    val ansicht by modell.ansicht.collectAsStateWithLifecycle()
    val laden by modell.laden.collectAsStateWithLifecycle()
    val detail by modell.detail.collectAsStateWithLifecycle()
    val erlaubt by modell.erlaubt.collectAsStateWithLifecycle()
    val fragen = rememberLauncherForActivityResult(RequestMultiplePermissions()) { modell.ortungStarten() }
    val erlauben = { fragen.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)) }
    LaunchedEffect(Unit) { if (!modell.erlaubt.value) erlauben() }

    val zumKompass = { ort: Ort -> modell.zielSetzen(ort); modell.detail.value = null; reiter = 2 }

    Scaffold(bottomBar = {
        NavigationBar {
            listOf(
                "Jetzt" to R.drawable.ic_jetzt,
                "Karte" to R.drawable.ic_karte,
                "Kompass" to R.drawable.ic_kompass,
            ).forEachIndexed { i, (titel, bild) ->
                NavigationBarItem(
                    selected = reiter == i,
                    onClick = { reiter = i },
                    icon = { Icon(painterResource(bild), null) },
                    label = { Text(titel) },
                )
            }
        }
    }) { rand ->
        Box(Modifier.fillMaxSize().padding(rand)) {
            when (reiter) {
                0 -> JetztSeite(modell, ansicht, laden, erlaubt, erlauben, zumKompass) { k ->
                    modell.kategorieWaehlen(k)
                    reiter = 1
                }
                1 -> KartenSeite(modell, ansicht, laden, erlaubt, erlauben)
                else -> KompassSeite(modell, ansicht, laden, erlaubt, erlauben)
            }
        }
    }
    detail?.let { OrtBlatt(it, ansicht, { modell.detail.value = null }, zumKompass) }
}
