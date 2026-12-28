package de.aktivitaeten.app

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

/** [index]: der wievielte Vorschlag. [ort]: festes Ziel, auch wenn unterwegs etwas anderes näher kommt.
 * [art]: von „Alle“ zufällig gezogen. */
data class Zielwahl(val index: Int = 0, val ort: Ort? = null, val art: Schild? = null)

data class Ansicht(
    val jetzt: LocalDateTime = LocalDateTime.now(),
    val hier: Punkt? = null,
    val filter: Filter = Filter(),
    val treffer: List<Treffer> = emptyList(),
    val ziel: Treffer? = null,
    val aufDemWeg: List<Treffer> = emptyList(),
    val gemerkt: Set<String> = emptySet(),
    /** Ohne Auswahl auf der Karte: die Idee zum gezeigten Ziel. */
    val idee: Idee? = null,
    /** Festes Ziel: Dann zählt seine Art, nicht die Auswahl auf der Karte. */
    val gewaehlt: Boolean = false,
    val rad: List<Radfeld> = emptyList(),
    /** Je Art, für die es gerade etwas gibt, ein Feld mit den besten Orten. */
    val artenJetzt: List<Radfeld> = emptyList(),
    /** Wie [artenJetzt], aber notfalls mit eigenen Orten aus der ganzen Stadt. */
    val radArten: List<Radfeld> = emptyList(),
    val tourArten: List<Schild> = emptyList(),
    /** Zur Auswahl auf der Karte: Arten, bei denen gerade etwas offen hat, egal wie weit weg. */
    val kartenArten: List<Schild> = emptyList(),
    /** Geladen, aber noch kein eigener Ort: Dann hilft die Karte beim ersten Eintrag. */
    val ohneEigene: Boolean = false,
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
    /** Offen, solange ein Ort eingetragen oder geändert wird. */
    val neu = MutableStateFlow<Entwurf?>(null)
    private val profilspeicher = Profilspeicher(app)
    val profil = MutableStateFlow(profilspeicher.lesen())
    val profilbild = MutableStateFlow<Bitmap?>(null)
    val erlaubt = MutableStateFlow(darfOrten())

    /** Kamera der Karte, damit sie beim Wechsel der Reiter bleibt. */
    var kamera: org.maplibre.android.camera.CameraPosition? = null

    /** Der Vorschlag unter der Karte, auf eine Zeile verkleinert. */
    var kastenKlein by mutableStateOf(false)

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
                profilbild.value = profilspeicher.bildLesen()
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
        val a = ansicht.value
        val art = if (s == Schild.JETZT) andereArt(a.artenJetzt, a.ziel?.ort?.kategorie?.schild) else null
        // Gibt es nachts nur eine Art, kommt ihr nächster Ort.
        zielwahl.update { Zielwahl(if (art != null && art == it.art) it.index + 1 else 0, art = art) }
    }

    fun nurOffeneUmschalten() = filter.update { it.copy(nurOffen = !it.nurOffen) }

    fun merken(o: Ort) {
        if (!bereit) return
        val neu = gemerkt.updateAndGet { alt -> if (alt.any { it.id == o.id }) alt.filter { it.id != o.id } else alt + o }
        viewModelScope.launch(schreiber) { merkliste.schreiben(neu) }
    }

    /** Neu speichern oder einen gespeicherten Ort ändern. */
    fun hinzufuegen(o: Ort) {
        if (!bereit) return
        val neue = gemerkt.updateAndGet { alt -> if (alt.any { it.id == o.id }) alt.map { if (it.id == o.id) o else it } else alt + o }
        viewModelScope.launch(schreiber) { merkliste.schreiben(neue) }
    }

    /** Sucht in allen geladenen Orten, auch in denen, die sonst nirgends erscheinen. */
    suspend fun suchen(text: String): List<Ort> = withContext(Dispatchers.Default) {
        val m = merker()
        ortSuchen(eigene(orte.value, gemerkt.value) + orte.value.filter { it.id !in m }, text, punkt())
    }

    /** Fragt den Geocoder des Handys (Google) nur mit dem eingegebenen Text, nie mit dem Standort. */
    suspend fun adressenSuchen(text: String): List<Ort>? = withContext(Dispatchers.IO) { adressen(getApplication(), text) }

    fun profilSetzen(p: Profil) { profil.value = p; profilspeicher.schreiben(p) }

    /** Falsch, wenn sich das Bild nicht lesen lässt. Das alte bleibt dann. */
    suspend fun profilbildSetzen(quelle: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            profilbild.value = profilspeicher.bildSchreiben(quelle)
            true
        } catch (e: Exception) {
            // Je nach Foto-App kommen verschiedene Fehler, auch fehlende Rechte.
            Log.w("Profilbild", e)
            false
        }
    }

    fun profilbildLoeschen() { profilspeicher.bildLoeschen(); profilbild.value = null }

    /** Schreibt alle eigenen Orte in die gewählte Datei und liest sie zur Kontrolle zurück. */
    suspend fun sichern(ziel: Uri): Boolean = withContext(Dispatchers.IO) {
        if (!bereit) return@withContext false
        val inhalt = orteSchreiben(gemerkt.value)
        val dateien = getApplication<Application>().contentResolver
        try {
            dateien.openOutputStream(ziel, "wt")?.use { it.write(inhalt.toByteArray()) }
            dateien.openInputStream(ziel)?.use { it.reader().readText() } == inhalt
        } catch (e: Exception) {
            // Speicherorte wie Cloud-Ordner melden Fehler auf viele Arten.
            Log.w("Sicherung", e)
            false
        }
    }

    /** Wie viele Orte dazugekommen sind. Null, wenn die Datei keine Sicherung ist. */
    suspend fun wiederherstellen(quelle: Uri): Int? = withContext(Dispatchers.IO) {
        if (!bereit) return@withContext null
        val aus = try {
            getApplication<Application>().contentResolver.openInputStream(quelle)?.use { orteLesen(it.reader().readText()) }
                ?.takeIf { l -> l.all { it.punkt.lat in -90.0..90.0 && it.punkt.lon in -180.0..180.0 } }
        } catch (e: Exception) {
            Log.w("Sicherung", e)
            null
        } ?: return@withContext null
        val vorher = gemerkt.value.size
        val neue = gemerkt.updateAndGet { ergaenzen(it, aus) }
        withContext(schreiber) { merkliste.schreiben(neue) }
        neue.size - vorher
    }

    fun zielSetzen(o: Ort) { zielwahl.update { Zielwahl(-1, o, it.art) } }

    /** Der gezeigte Vorschlag bleibt das Ziel, bis man etwas anderes wählt. Ein festes Ziel geht vor. */
    fun zielFesthalten(o: Ort) = zielwahl.update { if (it.ort == null) it.copy(ort = o) else it }
    fun kompassBeenden() = zielwahl.update { Zielwahl(maxOf(it.index, 0), art = it.art) }
    private fun alleOrte() = sichtbar(orte.value, gemerkt.value)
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
    fun stationTauschen(): Boolean {
        val t = tour.value ?: return false
        val neu = andereStation(t, alleOrte(), merker(), punkt() ?: return false, LocalDateTime.now()) ?: return false
        tourSetzen(neu.copy(neuGedreht = true))
        return true
    }

    suspend fun ortEmpfehlungen(o: Ort): List<String> =
        withContext(Dispatchers.Default) { empfehlungen(o, alleOrte(), tour.value, LocalDateTime.now(), merker()) }

    fun naechstesZiel() = zielwahl.update { Zielwahl(it.index + 1) }
}

private fun rechnen(alle: List<Ort>, gemerkt: List<Ort>, hier: Punkt?, filter: Filter, wahl: Zielwahl, jetzt: LocalDateTime): Ansicht {
    val merker = gemerkt.mapTo(HashSet()) { it.id }
    if (hier == null) return Ansicht(jetzt, null, filter, gemerkt = merker)
    val orte = sichtbar(alle, gemerkt).filter { it.kategorie != Kategorie.TISCHTENNIS }
    fun treffer(o: Ort) = Treffer(o, entfernung(hier, o.punkt), richtung(hier, o.punkt))
    val treffer = filtern(orte, hier, filter, jetzt, merker)
    val artenJetzt = artenJetzt(orte, merker, hier, jetzt)
    val gezogen = artenJetzt.firstOrNull { it.schild == wahl.art }?.orte?.let { it[wahl.index.mod(it.size)] }
    var idee: Idee? = null
    val ziel = if (wahl.ort != null) {
        treffer(wahl.ort)
    } else if (filter.schild == Schild.JETZT && gezogen != null) {
        idee = IDEEN.firstOrNull { it.kategorie == gezogen.ort.kategorie && it.passt(jetzt) }
        gezogen
    } else if (filter.schild == Schild.JETZT) {
        val ideen = passtJetzt(orte, hier, jetzt, merker)
        ideen.getOrNull(wahl.index % ideen.size.coerceAtLeast(1))?.let { (i, o) -> idee = i; treffer(o) }
    } else {
        // "Nur offene" gehört zur Karte; hier hat Offenes ohnehin Vorrang.
        val gefiltert = filtern(orte, hier, filter.copy(nurOffen = false), jetzt, merker)
        val moeglich = gefiltert.filter { it.ort.lohntJetzt(jetzt) && (it.ort.kategorie !in EIGENE_ARTEN || it.nahGenug()) }.sortedWith(vorrang(jetzt, merker))
            // Heute keine Veranstaltung mehr: die der nächsten Tage, als "Demnächst" beschriftet.
            .ifEmpty { gefiltert.filter { filter.schild == Schild.HEUTE && it.ort.status(jetzt) == Status.UNBEKANNT } }.take(20)
        moeglich.getOrNull(wahl.index % moeglich.size.coerceAtLeast(1))
    }
    val offen = orte.filter { it.lohntJetzt(jetzt) }
    val kartenArten = schilder(jetzt.monthValue).filter { s ->
        s == Schild.JETZT || s == filter.schild || if (s == Schild.GEMERKT) gemerkt.isNotEmpty() else offen.any { it.kategorie in s.kategorien }
    }
    val weg = ziel?.let { aufDemWeg(orte, hier, it.ort, jetzt, gemerkt = merker) }.orEmpty()
    return Ansicht(
        jetzt, hier, filter, treffer, ziel, weg, merker, idee, wahl.ort != null,
        radfelder(orte, merker, hier, jetzt), artenJetzt, artenJetzt(orte, merker, hier, jetzt, weit = true), tourArten(orte, merker, hier, jetzt),
        kartenArten, alle.isNotEmpty() && gemerkt.isEmpty() && wahl.art == null,
    )
}
