package de.aktivitaeten.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ort eintragen: erst suchen, dann Art und Notiz ergänzen. [zeigen] öffnet den Ort danach auf der Karte. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeuBlatt(modell: AppModell, a: Ansicht, laden: Ladestand, e: Entwurf, zeigen: (Ort) -> Unit) {
    ModalBottomSheet(onDismissRequest = { modell.neu.value = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionLocalProvider(LocalSchildfarbe provides MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { if (e.ort == null) Suche(modell, a, laden, e, zeigen) else Formular(modell, a, e, e.ort, zeigen) }
        }
    }
}

@Composable
private fun Suche(modell: AppModell, a: Ansicht, laden: Ladestand, e: Entwurf, zeigen: (Ort) -> Unit) {
    var text by remember(e) { mutableStateOf(e.suche) }
    var adressen by remember(e) { mutableStateOf<List<Ort>?>(null) }
    var meldung by remember(e) { mutableStateOf<String?>(null) }
    val lauf = rememberCoroutineScope()
    val funde by produceState(emptyList<Ort>(), text, laden) { delay(150); value = modell.suchen(text) }
    val adresseSuchen = {
        if (text.isNotBlank()) lauf.launch {
            meldung = "Adresse wird gesucht …"
            val gefunden = modell.adressenSuchen(text)
            adressen = gefunden
            meldung = if (gefunden == null) "Die Adresssuche ist gerade nicht erreichbar." else if (gefunden.isEmpty()) "Keine Adresse gefunden." else null
        }
        Unit
    }

    Text("Ort eintragen", style = MaterialTheme.typography.headlineLarge)
    OutlinedTextField(
        text, { text = it.take(120); adressen = null; meldung = null }, Modifier.fillMaxWidth(), label = { Text("Name oder Adresse") }, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { adresseSuchen() }),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (text.isNotBlank()) Knopf("Adresse suchen", klick = adresseSuchen)
        a.hier?.let { hier ->
            Knopf("Wo ich gerade bin", R.drawable.ic_hier) {
                val genau = modell.hier.value?.accuracy ?: 0f
                modell.neu.value = Entwurf(
                    text, eigenerOrt(text.trim(), hier), artOffen = true,
                    hinweis = if (genau > 30) "Dein Standort ist gerade nur auf ${entfernungText(genau.toDouble())} genau. Draußen wird er besser." else null,
                )
            }
        }
    }
    (meldung ?: when {
        laden.laedt -> "Orte in deiner Nähe werden geladen …"
        laden.fehler -> "Die Orte in deiner Nähe sind gerade nicht erreichbar. „Adresse suchen“ geht trotzdem."
        text.isNotBlank() && funde.isEmpty() && adressen == null -> "In deiner Nähe kenne ich das nicht. Versuch „Adresse suchen“."
        else -> null
    })?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Column {
        adressen.orEmpty().forEach { o -> Fund(o, a, "Adresse") { modell.neu.value = Entwurf(text, o, artOffen = true) } }
        // Schon gespeichert: ansehen statt doppelt anlegen.
        funde.forEach { o ->
            val da = o.id in a.gemerkt
            Fund(o, a, if (da) "Schon gespeichert" else o.art) { if (da) zeigen(o) else modell.neu.value = Entwurf(text, o) }
        }
    }
}

@Composable
private fun Fund(o: Ort, a: Ansicht, art: String, klick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = klick).heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Punktfarbe(o.kategorie)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(o.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(art, o.adresse).joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        a.hier?.let { Text(entfernungText(entfernung(it, o.punkt)), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
private fun Formular(modell: AppModell, a: Ansicht, e: Entwurf, ort: Ort, zeigen: (Ort) -> Unit) {
    var name by remember(e) { mutableStateOf(ort.name) }
    var art by remember(e) { mutableStateOf(ort.kategorie.takeUnless { e.artOffen }) }
    var notiz by remember(e) { mutableStateOf(ort.notiz.orEmpty()) }
    val gespeichert = ort.id in a.gemerkt
    Text(if (gespeichert) "Ort ändern" else "Ort eintragen", style = MaterialTheme.typography.headlineLarge)
    OutlinedTextField(
        name, { name = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
    )
    ort.adresse?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    e.hinweis?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (ort.kategorie != Kategorie.TERMIN) {
        Text("Was ist es?", style = MaterialTheme.typography.titleLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WAEHLBAR.forEach { k -> Knopf(if (k == Kategorie.ANDERES) "Anderes" else k.titel, gewaehlt = art == k) { art = k } }
        }
    }
    OutlinedTextField(
        notiz, { notiz = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Notiz, zum Beispiel warum er gut ist") }, minLines = 2,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
    val fertig = art
    Button(
        {
            val o = ort.copy(name = name.trim(), kategorie = fertig!!, notiz = notiz.trim().ifEmpty { null })
            modell.hinzufuegen(o)
            zeigen(o)
        },
        Modifier.fillMaxWidth(), enabled = name.isNotBlank() && fertig != null,
    ) { Text(if (name.isBlank()) "Erst einen Namen eingeben" else if (fertig == null) "Erst wählen, was es ist" else "Speichern") }
    if (!gespeichert) Knopf("Zurück zur Suche") { modell.neu.value = Entwurf(e.suche) }
}
