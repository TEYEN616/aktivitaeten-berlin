package de.aktivitaeten.app

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDateTime
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [index]: der wievielte nächste Ort. [ort]: fest gewähltes Ziel, [geheim] bei "Auf gut Glück". */
data class Zielwahl(val index: Int = 0, val ort: Ort? = null, val geheim: Boolean = false)

data class Ansicht(
    val jetzt: LocalDateTime = LocalDateTime.now(),
    val hier: Punkt? = null,
    val filter: Filter = Filter(),
    val treffer: List<Treffer> = emptyList(),
    val vorschlaege: List<Vorschlag> = emptyList(),
    val ziel: Treffer? = null,
    val geheim: Boolean = false,
    val aufDemWeg: List<Treffer> = emptyList(),
)

data class Ladestand(val laedt: Boolean = false, val stand: Long? = null, val fehler: Boolean = false)

private const val WOCHE = 7 * 24 * 60 * 60 * 1000L

class AppModell(app: Application) : AndroidViewModel(app), LocationListener {
    private val daten = Ortsdaten(app)
    private val ortung = app.getSystemService(LocationManager::class.java)
    private var eisbahnen = emptyList<Ort>()
    private var bereich: Bereich? = null
    private var letzterVersuch = 0L
    private var bereit = false

    val hier = MutableStateFlow<Location?>(null)
    private val orte = MutableStateFlow<List<Ort>>(emptyList())
    private val filter = MutableStateFlow(Filter())
    private val zielwahl = MutableStateFlow(Zielwahl())
    val laden = MutableStateFlow(Ladestand())
    val detail = MutableStateFlow<Ort?>(null)
    val erlaubt = MutableStateFlow(darfOrten())

    /** Kamera der Karte, damit sie beim Wechsel der Reiter bleibt. */
    var kamera: org.maplibre.android.camera.CameraPosition? = null

    private val uhr = flow { while (true) { emit(LocalDateTime.now()); delay(30_000) } }

    val ansicht = combine(orte, hier, filter, zielwahl, uhr) { orte, ort, filter, wahl, jetzt ->
        rechnen(orte, ort?.let { Punkt(it.latitude, it.longitude) }, filter, wahl, jetzt)
    }.conflate().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Ansicht())

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                eisbahnen = daten.eisbahnen()
                bereich = daten.gespeichert()
            }
            bereit = true
            laden.update { it.copy(stand = bereich?.stand) }
            zusammenstellen()
            autoLaden()
        }
    }

    private suspend fun zusammenstellen() = withContext(Dispatchers.Default) {
        orte.value = zusammenfuehren(bereich?.orte.orEmpty(), eisbahnen)
    }

    private fun darfOrten() = listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION).any {
        getApplication<Application>().checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    /** Nur solange die App sichtbar ist. */
    @SuppressLint("MissingPermission")
    fun ortungStarten() {
        erlaubt.value = darfOrten()
        if (!erlaubt.value) return
        val quellen = ortung.allProviders
        val quelle = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { it in quellen } ?: return
        if (hier.value == null) ortung.getLastKnownLocation(quelle)?.let(::onLocationChanged)
        ortung.requestLocationUpdates(quelle, 3000L, 4f, this)
    }

    fun ortungStoppen() = ortung.removeUpdates(this)

    override fun onLocationChanged(location: Location) {
        hier.value = location
        autoLaden()
    }

    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    private fun autoLaden() {
        val p = hier.value?.let { Punkt(it.latitude, it.longitude) } ?: return
        val b = bereich
        val noetig = b == null || System.currentTimeMillis() - b.stand > WOCHE || entfernung(b.mitte, p) > 3000
        val gewartet = letzterVersuch == 0L || SystemClock.elapsedRealtime() - letzterVersuch > 10 * 60_000
        if (bereit && noetig && gewartet) aktualisieren()
    }

    fun aktualisieren() {
        val p = hier.value?.let { Punkt(it.latitude, it.longitude) } ?: return
        if (laden.value.laedt) return
        letzterVersuch = SystemClock.elapsedRealtime()
        laden.update { it.copy(laedt = true, fehler = false) }
        viewModelScope.launch {
            val neu = runCatching { daten.laden(p) }.getOrNull()
            if (neu != null) { bereich = neu; zusammenstellen() }
            laden.value = Ladestand(false, bereich?.stand, neu == null)
        }
    }

    fun kategorieWaehlen(k: Kategorie?) {
        filter.update { it.copy(kategorie = k) }
        zielwahl.value = Zielwahl()
    }

    fun filterAendern(f: Filter) {
        filter.value = f
        zielwahl.value = Zielwahl()
    }

    fun zielSetzen(o: Ort) { zielwahl.value = Zielwahl(ort = o) }
    fun naechstesZiel() = zielwahl.update { Zielwahl(index = if (it.ort == null) it.index + 1 else 0) }
    fun verraten() = zielwahl.update { it.copy(geheim = false) }

    fun aufGutGlueck() {
        val a = ansicht.value
        val grenze = a.filter.maxMeter?.toDouble() ?: 3000.0
        val auswahl = a.treffer.filter { it.ort.status(a.jetzt) != Status.ZU && it.ort.id != a.ziel?.ort?.id && it.ort.name != OHNE_NAMEN }
            .let { alle -> alle.filter { it.entfernung in 100.0..grenze }.ifEmpty { alle.take(5) } }
        // Erst die Art, dann der Ort, sonst gewinnen fast immer Restaurants.
        val gruppe = auswahl.groupBy { it.ort.kategorie }.values.randomOrNull(Random) ?: return
        zielwahl.value = Zielwahl(ort = gruppe.random().ort, geheim = true)
    }
}

private fun rechnen(orte: List<Ort>, hier: Punkt?, filter: Filter, wahl: Zielwahl, jetzt: LocalDateTime): Ansicht {
    val ideen = vorschlaege(orte, hier, jetzt)
    if (hier == null) return Ansicht(jetzt, null, filter, vorschlaege = ideen)
    val treffer = filtern(orte, hier, filter, jetzt)
    val ziel = if (wahl.ort != null) {
        Treffer(wahl.ort, entfernung(hier, wahl.ort.punkt), richtung(hier, wahl.ort.punkt))
    } else {
        val moeglich = treffer.asSequence().filter { it.ort.status(jetzt) != Status.ZU }.take(20).toList()
        if (moeglich.isEmpty()) null else moeglich[wahl.index % moeglich.size]
    }
    val weg = ziel?.let { aufDemWeg(orte, hier, it.ort, jetzt) }.orEmpty()
    return Ansicht(jetzt, hier, filter, treffer, ideen, ziel, wahl.geheim, weg)
}
