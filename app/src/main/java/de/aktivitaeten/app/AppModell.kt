package de.aktivitaeten.app

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.util.Log
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException

/** [index]: der wievielte nächste Ort. [ort]: fest gewähltes Ziel. */
data class Zielwahl(val index: Int = 0, val ort: Ort? = null)

data class Ansicht(
    val jetzt: LocalDateTime = LocalDateTime.now(),
    val hier: Punkt? = null,
    val filter: Filter = Filter(),
    val treffer: List<Treffer> = emptyList(),
    val ziel: Treffer? = null,
    val aufDemWeg: List<Treffer> = emptyList(),
    val gemerkt: Set<String> = emptySet(),
    /** Beim Schild "Passt jetzt": die Idee zum gezeigten Ziel. */
    val idee: Idee? = null,
    /** Ziel von Hand oder vom Glücksrad gewählt: Dann zählt seine Art, nicht das Schild in der Leiste. */
    val gewaehlt: Boolean = false,
    val rad: List<Radfeld> = emptyList(),
    /** Für die Auswahl am Glücksrad: je Art ein Feld. */
    val radArten: List<Radfeld> = emptyList(),
    val tourArten: List<Schild> = emptyList(),
    /** Der Vorschlag der Startseite. Ohne Idee ist es der nächste offene Ort. */
    val tipp: Pair<Idee?, Treffer>? = null,
) {
    /** Farbe des Bildschirms. */
    val farbschild get() = when {
        gewaehlt || filter.schild == Schild.JETZT -> ziel?.ort?.kategorie?.schild ?: Schild.JETZT
        else -> filter.schild
    }
}

data class Ladestand(val laedt: Boolean = false, val stand: Long? = null, val fehler: Boolean = false, val termineLaden: Boolean = false)

private const val WOCHE = 7 * 24 * 60 * 60 * 1000L

/** Wege ändern sich seltener als Orte. */
private const val NETZ_ALTER = 30 * 24 * 60 * 60 * 1000L

class AppModell(app: Application) : AndroidViewModel(app), LocationListener {
    private val daten = Ortsdaten(app)
    private val veranstaltungen = Veranstaltungen(app)
    private val merkliste = Merkliste(app)
    private val tourspeicher = Tourspeicher(app)
    private val ortung = app.getSystemService(LocationManager::class.java)
    private var eisbahnen = emptyList<Ort>()
    private var bereich: Bereich? = null
    private var letzterVersuch = 0L
    private val netz = MutableStateFlow<Netz?>(null)
    private val netzLaedt = MutableStateFlow(false)
    private var netzVersuch = 0L
    private var termine = emptyList<Ort>()
    private var termineVom: LocalDate? = null
    private var termineVersuch = 0L
    private var bereit = false

    /** Einer nach dem anderen, damit die Merkliste immer im letzten Stand gespeichert wird. */
    private val schreiber = Dispatchers.IO.limitedParallelism(1)

    val hier = MutableStateFlow<Location?>(null)
    private val orte = MutableStateFlow<List<Ort>>(emptyList())
    private val gemerkt = MutableStateFlow<List<Ort>>(emptyList())
    private val filter = MutableStateFlow(Filter())
    private val zielwahl = MutableStateFlow(Zielwahl())
    val laden = MutableStateFlow(Ladestand())
    val tour = MutableStateFlow<Tour?>(null)
    val kiez = MutableStateFlow<Kiez?>(null)
    val detail = MutableStateFlow<Ort?>(null)
    val erlaubt = MutableStateFlow(darfOrten())

    /** Kamera der Karte, damit sie beim Wechsel der Reiter bleibt. */
    var kamera: org.maplibre.android.camera.CameraPosition? = null

    private val uhr = flow { while (true) { emit(LocalDateTime.now()); delay(30_000) } }

    val ansicht = combine(combine(orte, gemerkt, ::Pair), hier, filter, zielwahl, uhr) { (orte, gemerkt), ort, filter, wahl, jetzt ->
        rechnen(orte, gemerkt, ort?.let { Punkt(it.latitude, it.longitude) }, filter, wahl, jetzt)
    }.conflate().flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Ansicht())

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                eisbahnen = daten.eisbahnen()
                kiez.value = daten.kiez()
                bereich = daten.gespeichert()
                veranstaltungen.gespeichert()?.let { (tag, liste) -> termineVom = tag; termine = liste }
                gemerkt.value = merkliste.lesen()
                tour.value = tourspeicher.lesen()
            }
            bereit = true
            laden.update { it.copy(stand = bereich?.stand) }
            zusammenstellen()
            autoLaden()
            termineAktualisieren()
        }
    }

    private suspend fun zusammenstellen() = withContext(Dispatchers.Default) {
        orte.value = zusammenfuehren(bereich?.orte.orEmpty(), eisbahnen) + termine
    }

    private fun darfOrten() = listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION).any {
        getApplication<Application>().checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    /** Nur solange die App sichtbar ist. */
    @SuppressLint("MissingPermission")
    fun ortungStarten() {
        if (bereit) termineAktualisieren()
        erlaubt.value = darfOrten()
        if (!erlaubt.value) return
        val quellen = ortung.allProviders
        val quelle = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { it in quellen } ?: return
        if (hier.value == null) ortung.getLastKnownLocation(quelle)?.let(::onLocationChanged)
        // Ohne diese Angabe spart das Handy am GPS, dann ist der Standort zum Abbiegen zu ungenau.
        val genau = LocationRequest.Builder(2000L).setMinUpdateDistanceMeters(3f).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        ortung.requestLocationUpdates(quelle, genau, getApplication<Application>().mainExecutor, this)
    }

    fun ortungStoppen() = ortung.removeUpdates(this)

    override fun onLocationChanged(location: Location) {
        hier.value = location
        autoLaden()
        val t = tour.value ?: return
        val weg = entfernung(Punkt(location.latitude, location.longitude), t.station.punkt)
        if (!t.aufgedeckt && weg < ANGEKOMMEN && location.accuracy < 50) aufdecken()
    }

    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    private fun autoLaden() {
        val p = hier.value?.let { Punkt(it.latitude, it.longitude) } ?: return
        val b = bereich
        val noetig = b == null || !b.vollstaendig || System.currentTimeMillis() - b.stand > WOCHE || entfernung(b.mitte, p) > 3000
        val gewartet = letzterVersuch == 0L || SystemClock.elapsedRealtime() - letzterVersuch > 10 * 60_000
        if (bereit && noetig && gewartet) aktualisieren()
    }

    /** Einmal am Tag; nach einem Fehlschlag frühestens nach 10 Minuten wieder, außer auf Wunsch. */
    private fun termineAktualisieren(sofort: Boolean = false) {
        val heute = LocalDate.now()
        val gewartet = termineVersuch == 0L || SystemClock.elapsedRealtime() - termineVersuch > 10 * 60_000
        if (laden.value.termineLaden || !sofort && (termineVom == heute || !gewartet)) return
        termineVersuch = SystemClock.elapsedRealtime()
        laden.update { it.copy(termineLaden = true) }
        viewModelScope.launch {
            try {
                termine = veranstaltungen.laden(heute)
                termineVom = heute
                zusammenstellen()
            } catch (e: IOException) {
                Log.w("Termine", e)
            } catch (e: JSONException) {
                Log.w("Termine", e)
            } finally {
                laden.update { it.copy(termineLaden = false) }
            }
        }
    }

    fun aktualisieren(vonHand: Boolean = false) {
        if (vonHand) termineAktualisieren(sofort = true)
        val p = hier.value?.let { Punkt(it.latitude, it.longitude) } ?: return
        if (laden.value.laedt) return
        letzterVersuch = SystemClock.elapsedRealtime()
        laden.update { it.copy(laedt = true, fehler = false) }
        viewModelScope.launch {
            val neu = runCatching { daten.laden(p) }.getOrNull()
            if (neu != null) { bereich = neu; zusammenstellen() }
            laden.update { it.copy(laedt = false, stand = bereich?.stand, fehler = neu == null) }
        }
    }

    /** Der jeweils nächste Schritt zu Fuß bis [ziel]. Rechnet nur, solange die Anzeige offen ist. */
    fun fuehrung(ziel: Punkt): Flow<Fuehrung> = flow {
        var route: Route? = null
        var aus: Netz? = null
        var gelaufen = 0.0
        combine(hier.filterNotNull(), netz, netzLaedt) { ort, n, _ -> Pair(ort, n) }.conflate().collect { (ort, n) ->
            val p = Punkt(ort.latitude, ort.longitude)
            netzSichern(p)
            if (n == null || !n.enthaelt(p) || !n.enthaelt(ziel)) {
                emit(Fuehrung(if (netzLaedt.value) Wegstand.LAEDT else if (n?.enthaelt(p) == true) Wegstand.WEIT else Wegstand.OHNE_NETZ))
                return@collect
            }
            var s = route?.takeIf { aus === n }?.schritt(p, gelaufen)
            // Verlaufen oder anders gegangen: Von hier aus neu rechnen.
            if (s == null || s.abstand > 30 + (ort.accuracy / 2).coerceAtMost(30f)) {
                route = n.route(p, ziel)
                aus = n
                s = route?.schritt(p, 0.0)
            }
            gelaufen = s?.gelaufen ?: 0.0
            emit(Fuehrung(if (s == null) Wegstand.OHNE_NETZ else Wegstand.DA, s))
        }
    }.flowOn(Dispatchers.Default)

    /** Lädt das Wegenetz erst, wenn eine Führung es braucht. Ein altes Netz ist besser als keins. */
    private fun netzSichern(p: Punkt) {
        fun gut(n: Netz?) = n != null && System.currentTimeMillis() - n.stand < NETZ_ALTER && entfernung(n.mitte, p) < 2200
        if (gut(netz.value) || netzVersuch != 0L && SystemClock.elapsedRealtime() - netzVersuch < 60_000) return
        if (!netzLaedt.compareAndSet(expect = false, update = true)) return
        netzVersuch = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            try {
                if (netz.value == null) netz.value = withContext(Dispatchers.IO) { daten.netzGespeichert() }
                if (!gut(netz.value)) netz.value = daten.netzLaden(p)
            } catch (e: IOException) {
                Log.w("Wege", e)
            } catch (e: JSONException) {
                Log.w("Wege", e)
            } finally {
                netzLaedt.value = false
            }
        }
    }

    fun schildWaehlen(s: Schild) {
        filter.update { it.copy(schild = s) }
        zielwahl.value = Zielwahl()
    }

    fun nurOffeneUmschalten() = filter.update { it.copy(nurOffen = !it.nurOffen) }

    fun merken(o: Ort) {
        if (!bereit) return
        val neu = gemerkt.updateAndGet { alt -> if (alt.any { it.id == o.id }) alt.filter { it.id != o.id } else alt + o }
        viewModelScope.launch(schreiber) { merkliste.schreiben(neu) }
    }

    fun zielSetzen(o: Ort) { zielwahl.value = Zielwahl(ort = o) }
    private fun alleOrte() = gemerkt.value.let { g -> orte.value.let { alle -> alle + g.filter { m -> alle.none { it.id == m.id } } } }
    private fun merker() = gemerkt.value.mapTo(HashSet()) { it.id }
    private fun punkt() = hier.value?.let { Punkt(it.latitude, it.longitude) }

    suspend fun tourPlanen(wahl: Set<Schild>, km: Int): Tour? = withContext(Dispatchers.Default) {
        punkt()?.let { tourPlanen(alleOrte(), wahl, merker(), it, km, LocalDateTime.now()) }
    }

    suspend fun kiezTourPlanen(thema: Thema?): Tour? = withContext(Dispatchers.Default) {
        val k = kiez.value ?: return@withContext null
        punkt()?.let { kiezTourPlanen(k, thema, merker(), it) }
    }

    fun tourSetzen(t: Tour?) {
        tour.value = t
        viewModelScope.launch(schreiber) { runCatching { tourspeicher.schreiben(t) }.onFailure { Log.w("Tour", it) } }
    }

    fun aufdecken() { tour.value?.let { tourSetzen(it.copy(aufgedeckt = true)) } }
    fun tourWeiter() { tour.value?.let { tourSetzen(if (it.letzte) null else weiter(it, alleOrte(), merker(), punkt(), LocalDateTime.now())) } }

    /** Einmal pro Tour. Falsch, wenn es in der Nähe nichts anderes gibt; dann bleibt der Versuch erhalten. */
    fun neuDrehen(): Boolean {
        val t = tour.value ?: return false
        val neu = andereStation(t, alleOrte(), merker(), punkt() ?: return false, LocalDateTime.now()) ?: return false
        tourSetzen(neu.copy(neuGedreht = true))
        return true
    }

    suspend fun ortEmpfehlungen(o: Ort): List<String> =
        withContext(Dispatchers.Default) { empfehlungen(o, alleOrte(), tour.value, LocalDateTime.now(), merker()) }

    fun naechstesZiel() = zielwahl.update { Zielwahl(index = if (it.ort == null) it.index + 1 else 0) }
}

private fun rechnen(alle: List<Ort>, gemerkt: List<Ort>, hier: Punkt?, filter: Filter, wahl: Zielwahl, jetzt: LocalDateTime): Ansicht {
    val merker = gemerkt.mapTo(HashSet()) { it.id }
    if (hier == null) return Ansicht(jetzt, null, filter, gemerkt = merker)
    // Gemerktes bleibt da, auch wenn es außerhalb des geladenen Bereichs liegt.
    val bekannt = alle.mapTo(HashSet()) { it.id }
    val orte = alle.filter { it.kategorie != Kategorie.TISCHTENNIS } + gemerkt.filter { it.id !in bekannt }
    fun treffer(o: Ort) = Treffer(o, entfernung(hier, o.punkt), richtung(hier, o.punkt))
    val treffer = filtern(orte, hier, filter, jetzt, merker)
    var idee: Idee? = null
    val ziel = if (wahl.ort != null) {
        treffer(wahl.ort)
    } else if (filter.schild == Schild.JETZT) {
        val ideen = vorschlaege(orte, hier, jetzt, merker).filter { it.ort != null }
        ideen.getOrNull(wahl.index % ideen.size.coerceAtLeast(1))?.let { idee = it.idee; treffer(it.ort!!) }
    } else {
        // "Nur offene" gehört zur Karte; hier hat Offenes ohnehin Vorrang.
        val gefiltert = filtern(orte, hier, filter.copy(nurOffen = false), jetzt, merker)
        val moeglich = gefiltert.filter { it.ort.lohntJetzt(jetzt) }
            // Die Knöpfe der Startseite versprechen etwas in der Nähe.
            .sortedWith(compareBy<Treffer> { filter.schild in HAUPTARTEN && it.entfernung > NAH }.then(vorrang(jetzt, merker)))
            // Heute keine Veranstaltung mehr: die der nächsten Tage, als "Demnächst" beschriftet.
            .ifEmpty { gefiltert.filter { filter.schild == Schild.HEUTE && it.ort.status(jetzt) == Status.UNBEKANNT } }.take(20)
        moeglich.getOrNull(wahl.index % moeglich.size.coerceAtLeast(1))
    }
    val weg = ziel?.let { aufDemWeg(orte, hier, it.ort, jetzt, gemerkt = merker) }.orEmpty()
    return Ansicht(
        jetzt, hier, filter, treffer, ziel, weg, merker, idee, wahl.ort != null,
        radfelder(orte, merker, hier, jetzt), radArten(orte, merker, hier, jetzt), tourArten(orte, merker, hier, jetzt),
        starttipp(orte, hier, jetzt, merker)?.let { (i, o) -> i to treffer(o) },
    )
}
