package de.aktivitaeten.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Bitmap.createBitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconSize
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

private val BERLIN = LatLng(52.52, 13.405)

@Composable
fun Karte(modell: AppModell, a: Ansicht, laden: Ladestand, detail: Ort?, modifier: Modifier) {
    val context = LocalContext.current
    val dunkel = isSystemInDarkTheme()
    var karte by remember { mutableStateOf<MapLibreMap?>(null) }
    var stil by remember { mutableStateOf<Style?>(null) }
    val ansicht = remember {
        MapLibre.getInstance(context)
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true).logoEnabled(false))
            .apply { onCreate(null) }
    }
    val besitzer = LocalLifecycleOwner.current
    DisposableEffect(besitzer) {
        val beobachter = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> ansicht.onStart()
                Lifecycle.Event.ON_RESUME -> ansicht.onResume()
                Lifecycle.Event.ON_PAUSE -> ansicht.onPause()
                Lifecycle.Event.ON_STOP -> ansicht.onStop()
                else -> Unit
            }
        }
        besitzer.lifecycle.addObserver(beobachter)
        ansicht.getMapAsync { m ->
            karte = m
            m.uiSettings.isRotateGesturesEnabled = false
            m.uiSettings.isTiltGesturesEnabled = false
            // Die Quellen nennt die Zeile unten auf der Karte.
            m.uiSettings.isAttributionEnabled = false
            m.cameraPosition = modell.kamera ?: CameraPosition.Builder().target(BERLIN).zoom(10.0).build()
            m.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/" + if (dunkel) "fiord" else "liberty")) {
                ebenen(it, dunkel, context)
                stil = it
            }
            m.addOnMapClickListener { stelle ->
                val p = m.projection.toScreenLocation(stelle)
                val rand = 14 * context.resources.displayMetrics.density
                val treffer = m.queryRenderedFeatures(RectF(p.x - rand, p.y - rand, p.x + rand, p.y + rand), "orte-punkte")
                val naechster = treffer.minByOrNull {
                    val q = m.projection.toScreenLocation((it.geometry() as Point).let { g -> LatLng(g.latitude(), g.longitude()) })
                    PointF(q.x - p.x, q.y - p.y).length()
                }
                val id = naechster?.getStringProperty("id")
                modell.detail.value = modell.ansicht.value.treffer.firstOrNull { it.ort.id == id }?.ort
                naechster != null
            }
        }
        onDispose {
            besitzer.lifecycle.removeObserver(beobachter)
            karte?.let { modell.kamera = it.cameraPosition }
            stil = null
            ansicht.onPause()
            ansicht.onStop()
            ansicht.onDestroy()
        }
    }

    LaunchedEffect(stil, a.treffer.map { it.ort.id }.hashCode()) {
        stil?.getSourceAs<GeoJsonSource>("orte")?.setGeoJson(
            FeatureCollection.fromFeatures(a.treffer.map { t ->
                Feature.fromGeometry(Point.fromLngLat(t.ort.punkt.lon, t.ort.punkt.lat)).apply {
                    addStringProperty("id", t.ort.id)
                    addStringProperty("name", t.ort.name)
                    addStringProperty("art", t.ort.kategorie.schild.name)
                }
            }),
        )
    }
    LaunchedEffect(stil, a.hier) {
        val hier = a.hier ?: return@LaunchedEffect
        stil?.getSourceAs<GeoJsonSource>("ich")?.setGeoJson(Point.fromLngLat(hier.lon, hier.lat))
        if (stil != null && modell.kamera == null) {
            val ziel = CameraPosition.Builder().target(LatLng(hier.lat, hier.lon)).zoom(14.0).build()
            modell.kamera = ziel
            karte?.moveCamera(CameraUpdateFactory.newCameraPosition(ziel))
        }
    }

    LaunchedEffect(stil, a.flaeche) {
        val rand = a.flaeche.map { Point.fromLngLat(it.lon, it.lat) }
        stil?.getSourceAs<GeoJsonSource>("umkreis")
            ?.setGeoJson(FeatureCollection.fromFeatures(if (rand.isEmpty()) emptyList() else listOf(Feature.fromGeometry(Polygon.fromLngLats(listOf(rand + rand.first()))))))
        // Nur nach einer neuen Auswahl, sonst spränge die Karte beim Laufen und beim Wechsel der Reiter.
        val k = karte
        if (stil == null || k == null || a.hier == null || modell.umkreisImBild == a.umkreis) return@LaunchedEffect
        modell.umkreisImBild = a.umkreis
        if (rand.isNotEmpty()) {
            val rahmen = LatLngBounds.Builder().includes(a.flaeche.map { LatLng(it.lat, it.lon) }).build()
            k.animateCamera(CameraUpdateFactory.newLatLngBounds(rahmen, (20 * context.resources.displayMetrics.density).toInt()))
        }
    }

    // Eigene Orte liegen oft weit weg: Nach der Auswahl soll wenigstens der nächste zu sehen sein.
    LaunchedEffect(stil, a.filter.schild) {
        val k = karte
        val hier = a.hier
        if (a.filter.schild == Schild.JETZT || stil == null || k == null || hier == null || a.treffer.isEmpty()) return@LaunchedEffect
        val sichtbar = k.projection.visibleRegion.latLngBounds
        val punkte = a.treffer.map { LatLng(it.ort.punkt.lat, it.ort.punkt.lon) }
        if (punkte.none(sichtbar::contains)) {
            val rahmen = LatLngBounds.Builder().include(LatLng(hier.lat, hier.lon)).include(punkte.first()).build()
            k.animateCamera(CameraUpdateFactory.newLatLngBounds(rahmen, (56 * context.resources.displayMetrics.density).toInt()))
        }
    }

    // Das Blatt verkleinert die Karte, der gewählte Ort soll sichtbar bleiben.
    LaunchedEffect(stil, detail?.id) {
        val k = karte
        if (detail != null && stil != null && k != null) {
            k.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(detail.punkt.lat, detail.punkt.lon), maxOf(k.cameraPosition.zoom, 14.0)))
        }
    }

    Box(modifier) {
        AndroidView({ ansicht }, Modifier.fillMaxSize())
        SmallFloatingActionButton(
            onClick = { if (!laden.laedt) modell.aktualisieren(vonHand = true) },
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
        ) {
            if (laden.laedt || laden.stadtLaedt) CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = "Orte werden geladen" }, LocalContentColor.current, 2.dp)
            else Icon(painterResource(R.drawable.ic_neu_laden), "Orte aktualisieren")
        }
        a.hier?.let { hier ->
            FloatingActionButton(
                onClick = { karte?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(hier.lat, hier.lon), 14.5)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) { Icon(painterResource(R.drawable.ic_hier), "Zu meinem Standort") }
        }
    }
}

/** Das Symbol aus der Auswahlleiste auf seiner Farbe. */
private fun marke(context: Context, art: Schild, rand: Int): Bitmap {
    val mass = context.resources.displayMetrics
    val seite = (30 * mass.density).toInt()
    val mitte = seite / 2f
    val b = createBitmap(mass, seite, seite, Bitmap.Config.ARGB_8888)
    val flaeche = Canvas(b)
    val farbe = Paint(Paint.ANTI_ALIAS_FLAG)
    flaeche.drawCircle(mitte, mitte, mitte, farbe.apply { color = rand })
    flaeche.drawCircle(mitte, mitte, mitte - 1.5f * mass.density, farbe.apply { color = art.farbe.toInt() })
    val innen = (6 * mass.density).toInt()
    context.getDrawable(art.bild)!!.mutate().apply {
        setTint(art.schrift.toInt())
        setBounds(innen, innen, seite - innen, seite - innen)
        draw(flaeche)
    }
    return b
}

private fun ebenen(s: Style, dunkel: Boolean, context: Context) {
    s.addSource(GeoJsonSource("umkreis"))
    s.addSource(GeoJsonSource("orte"))
    s.addSource(GeoJsonSource("ich"))
    val rand = if (dunkel) "#0E1922" else "#FFFFFF"
    Schild.entries.forEach { s.addImage(it.name, marke(context, it, rand.toColorInt())) }
    s.addLayer(FillLayer("umkreis-flaeche", "umkreis").withProperties(fillColor("#1A73E8"), fillOpacity(if (dunkel) 0.35f else 0.22f)))
    s.addLayer(
        SymbolLayer("orte-punkte", "orte").withProperties(
            iconImage(Expression.get("art")),
            iconSize(
                Expression.interpolate(
                    Expression.linear(), Expression.zoom(),
                    Expression.stop(10, 0.6f), Expression.stop(14, 0.9f), Expression.stop(17, 1.1f),
                ),
            ),
            // Jeder Ort bleibt sichtbar, auch wenn sich Symbole überdecken.
            iconAllowOverlap(true),
            iconIgnorePlacement(true),
        ),
    )
    s.addLayer(
        SymbolLayer("orte-namen", "orte").withProperties(
            textField(Expression.get("name")),
            textFont(arrayOf("Noto Sans Regular")),
            textSize(12f),
            textAnchor("top"),
            textOffset(arrayOf(0f, 1.4f)),
            textColor(if (dunkel) "#E6EDF2" else "#12202A"),
            textHaloColor(rand),
            textHaloWidth(1.5f),
        ).apply { minZoom = 14.5f },
    )
    s.addLayer(
        CircleLayer("ich-punkt", "ich").withProperties(
            circleColor("#1A73E8"), circleRadius(9f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f),
        ),
    )
}
