package com.criapix.fm1droid.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.criapix.fm1droid.Emu
import com.criapix.fm1droid.Gamepad
import com.criapix.fm1droid.data.Catalog
import com.criapix.fm1droid.data.CatalogEntry
import com.criapix.fm1droid.data.Installed
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class SourceTab(val label: String) { INSTALLED("Installiert"), DISCOVER("Entdecken"), UPDATES("Updates") }
private enum class FirmwareCategory(val label: String) { ALL("Alle"), SYNTH("Synth"), DRUM("Drum"), FUN("Fun"), TOOL("Tools") }

private data class FirmwareCard(
  val id: String,
  val name: String,
  val version: String,
  val author: String,
  val about: String,
  val category: FirmwareCategory,
  val installed: Installed? = null,
  val catalog: CatalogEntry? = null,
  val current: Boolean = false,
  val updateAvailable: Boolean = false,
)

private val STOCK_NOTE =
  "Originale M-VAVE-Firmware. Startet mit Emulator-Bank; für mehr Sounds kann ein DX7-SYX geladen werden."

@Composable
fun LibrarySheet(emu: Emu, pad: Gamepad, discoverFirst:Boolean=false, onLaunch:()->Unit= {}, onDismiss: () -> Unit) {
  val state by emu.state.collectAsState()
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  var tab by remember { mutableStateOf(if (discoverFirst || state.installed.isEmpty()) SourceTab.DISCOVER else SourceTab.INSTALLED) }
  var category by remember { mutableStateOf(FirmwareCategory.ALL) }
  var message by remember { mutableStateOf("") }
  var query by remember { mutableStateOf("") }
  var searching by remember { mutableStateOf(false) }
  var selected by remember { mutableIntStateOf(0) }
  var entries by remember { mutableStateOf<List<CatalogEntry>?>(null) }
  var failure by remember { mutableStateOf<String?>(null) }
  var refresh by remember { mutableIntStateOf(0) }
  var busy by remember { mutableStateOf(false) }
  var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
  var confirm by remember { mutableStateOf(false) }
  val cards = remember(state.installed, state.current?.id, entries, tab, category, query) {
    buildCards(state.installed, entries, tab, category, query, state.current?.id).sortedBy { it.name.lowercase() }
  }
  val index = selected.coerceIn(0, (cards.size - 1).coerceAtLeast(0))
  val card = cards.getOrNull(index)
  fun move(delta: Int) { if (!busy && cards.isNotEmpty()) selected = (index + delta + cards.size) % cards.size }
  fun filter(delta: Int) { if (!busy) { category = cycleCategory(category, delta); selected = 0 } }
  fun switch(delta: Int) { if (!busy) { tab = cycleTab(tab, delta); selected = 0; query = "" } }
  fun close() { if (busy) job?.cancel() else onDismiss() }
  fun activate() {
    if (busy || card == null) return
    val c = card
    busy = true
    job = scope.launch {
      try {
        val err = if (c.catalog != null && (c.installed == null || c.updateAvailable)) { if(c.catalog.url == null) "Kein geprüftes Herstellerpaket verfügbar" else emu.installFromCatalog(c.catalog) } else {
          c.installed?.let { emu.boot(it) }; null
        }
        if (err == null) onLaunch() else message = err
      } finally { busy = false }
    }
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
    if (uris.isNotEmpty() && !busy) {
      busy = true
      job = scope.launch {
        var ok = 0; var bad = 0
        try {
          uris.forEachIndexed { i, uri ->
            message = "Import ${i + 1}/${uris.size}"
            if (emu.importUri(uri, bootAfter = false) == null) ok++ else bad++
          }
        } finally { busy = false; message = "$ok importiert · $bad Fehler"; tab = SourceTab.INSTALLED; selected = 0 }
      }
    }
  }
  val pending = (if(tab==SourceTab.INSTALLED) emptyList() else cards).mapNotNull { it.catalog }.filter { e -> e.url != null && state.installed.none { it.source == "catalog:${e.id}" && it.version == e.version } }
  fun downloadAll() {
    val batch = pending.toList(); confirm = false
    if (busy || batch.isEmpty()) return
    busy = true
    job = scope.launch {
      var ok = 0; var bad = 0
      try {
        batch.forEachIndexed { i, e ->
          message = "Download ${i + 1}/${batch.size} · ${e.name}"
          if (emu.installFromCatalog(e, bootAfter = false) == null) ok++ else bad++
        }
      } finally { busy = false; message = "$ok geladen · $bad Fehler" }
    }
  }
  LaunchedEffect(refresh) {
    failure = null
    try { entries = Catalog.fetch(context.filesDir) } catch (e: CancellationException) { throw e } catch (e: Exception) { failure = "Katalog offline" }
  }
  BackHandler { if (confirm) confirm = false else if (searching) searching = false else close() }
  val latestMove by androidx.compose.runtime.rememberUpdatedState<(Int) -> Unit>({ move(it) })
  val latestFilter by androidx.compose.runtime.rememberUpdatedState<(Int) -> Unit>({ filter(it) })
  val latestTab by androidx.compose.runtime.rememberUpdatedState<(Int) -> Unit>({ switch(it) })
  val latestAccept by androidx.compose.runtime.rememberUpdatedState<() -> Unit>({ if (confirm) downloadAll() else activate() })
  val latestBack by androidx.compose.runtime.rememberUpdatedState<() -> Unit>({ if (confirm) confirm = false else if (searching) searching = false else close() })
  DisposableEffect(pad) {
    pad.libraryMode = true
    pad.releaseAll()
    pad.libraryMove = { latestMove(it) }; pad.libraryFilter = { latestFilter(it) }; pad.libraryTab = { latestTab(it) }
    pad.libraryAccept = { latestAccept() }; pad.libraryBack = { latestBack() }
    onDispose { pad.releaseAll(); pad.libraryMode = false; pad.libraryMove = {}; pad.libraryFilter = {}; pad.libraryTab = {}; pad.libraryAccept = {}; pad.libraryBack = {} }
  }
  Surface(Modifier.fillMaxSize(), color = Color(0xFF101714)) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
      val compact = maxHeight < 300.dp
      val narrow = maxWidth < 480.dp
      val small = if (compact) 11.sp else 13.sp
      val normal = if (compact) 14.sp else 16.sp
      val h = if (compact) 29.dp else 36.dp
      Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth().then(if(narrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("HEXENWERK", color = Color(0xFFB8DBA3), fontSize = normal, fontWeight = FontWeight.Bold)
          Spacer(Modifier.weight(1f))
          SourceTab.entries.forEach { s -> Chip(s.label, s == tab, h, small) { if (!busy) { tab = s; selected = 0; query = "" } } }
          Chip("×", false, h, normal) { close() }
        }
        Row(Modifier.fillMaxWidth().then(if(narrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("LB", color = Color.Gray, fontSize = small)
          FirmwareCategory.entries.forEach { c -> Chip(c.label, c == category, h, small) { if (!busy) { category = c; selected = 0 } } }
          Text("RB", color = Color.Gray, fontSize = small)
          Spacer(Modifier.weight(1f))
          Chip("Import", false, h, small) { if (!busy) picker.launch(arrayOf("*/*")) }
          if (tab != SourceTab.INSTALLED) {
            Chip("Alle laden", false, h, small) { if (!busy && pending.isNotEmpty()) confirm = true }
            Chip("Suche", searching, h, small) { searching = !searching }
            Chip("↻", false, h, normal) { if (!busy) refresh++ }
          }
        }
        if (searching && tab != SourceTab.INSTALLED) OutlinedTextField(query, { query = it; selected = 0 }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Firmware suchen") })
        if (card == null) {
          Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text(emptyMessage(tab, entries, failure), fontSize = normal) }
        } else {
          Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Chip("‹", false, h, normal) { move(-1) }
            Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color(0xFF080D0A)), contentAlignment = Alignment.Center) {
              FirmwarePreview(card, context.filesDir, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1.05f).fillMaxSize().verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(card.name, fontSize = if (compact) 19.sp else 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
              Text("${card.category.label} · ${card.version} · ${index + 1}/${cards.size}", color = Color(0xFFA8D99B), fontSize = small)
              if (card.author.isNotBlank()) Text(card.author, fontSize = small)
              card.catalog?.repo?.takeIf { it.startsWith("https://github.com/") }?.let { repo -> Text("Entwickler / Quelle ↗", Modifier.clickable { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(repo))) } }, fontSize=small, color=Color(0xFFA8D99B)) }
              Text(card.about.ifBlank { "Keine Beschreibung" }, fontSize = small, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            Chip("›", false, h, normal) { move(1) }
          }
        }
        Text("Firmware list: The Firmware Hub · CC BY 4.0 · gefiltert", Modifier.clickable { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://thefirmwarehub.com"))) } }, fontSize=10.sp,color=Color(0xFFA8D99B),maxLines=1)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(if (message.isNotBlank()) message else failure ?: "← → wählen · ↑ ↓ Bereich · A laden · B zurück", modifier = Modifier.weight(1f), fontSize = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
          if (busy) Chip("Abbrechen", false, h, small) { job?.cancel() }
          else if (card != null) Chip(if (card.catalog?.url == null && card.installed == null) "Kein Paket" else if (card.updateAvailable) "A · Update" else if (card.installed != null) "A · Starten" else "A · Download", true, h, normal) { activate() }
        }
      }
    }
  }
  if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("${pending.size} Firmwares laden?") }, text = { Text("Nur die aktuelle Auswahl. WLAN empfohlen; mehrere hundert MB möglich. Keine Firmware wird automatisch gestartet.") }, confirmButton = { TextButton(onClick = { downloadAll() }) { Text("Laden") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } })
}

@Composable
private fun Chip(label: String, active: Boolean, height: androidx.compose.ui.unit.Dp, font: androidx.compose.ui.unit.TextUnit, click: () -> Unit) {
  val shape = RoundedCornerShape(6.dp)
  Box(Modifier.height(height).clip(shape).background(if (active) Color(0xFF33583C) else Color(0xFF202A24)).border(1.dp, if (active) Color(0xFF9CDC91) else Color(0xFF4A5D4D), shape).clickable(onClick = click).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
    Text(label, color = Color(0xFFE7F4DF), fontSize = font, maxLines = 1)
  }
}

@Composable
private fun FirmwarePreview(card: FirmwareCard, dir: java.io.File, modifier: Modifier) {
  val localId = card.installed?.id?.takeUnless { card.updateAvailable }
  val bitmap by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, card.id, localId, card.catalog?.image) {
    value = null
    value = withContext(Dispatchers.IO) { localId?.let { android.graphics.BitmapFactory.decodeFile(java.io.File(dir, "previews/$it.png").path) } } ?: card.catalog?.image?.let { Catalog.preview(dir,it) }
  }
  if (bitmap != null) Image(bitmap!!.asImageBitmap(), contentDescription = "Firmware-Vorschau", modifier = modifier, contentScale = ContentScale.Fit)
  else Column(modifier.padding(8.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(card.name, color = Color(0xFFA8D99B), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center)
    Text("Noch kein Bildschirmfoto", color = Color.Gray, fontSize = 11.sp, textAlign = TextAlign.Center)
    Text("Falls verfügbar nach dem ersten Start gespeichert", color = Color.Gray, fontSize = 10.sp, textAlign = TextAlign.Center)
  }
}

private fun buildCards(installed: List<Installed>, entries: List<CatalogEntry>?, tab: SourceTab, category: FirmwareCategory, query: String, currentId: String?): List<FirmwareCard> {
  val q = query.trim()
  return when (tab) {
    SourceTab.INSTALLED -> installed.map {
      FirmwareCard(
        id = it.id,
        name = it.name,
        version = it.version,
        author = it.author.ifBlank { entries?.firstOrNull { e -> it.source == "catalog:${e.id}" || it.name.equals(e.name,true) || it.name.startsWith(e.name+"-",true) }?.author.orEmpty() },
        about = "Lokal installiert",
        category = categoryOf(entries?.firstOrNull { e -> it.source == "catalog:${e.id}" || it.name.equals(e.name, true) || it.name.startsWith(e.name + "-", true) }, it.name),
        catalog = entries?.firstOrNull { e -> it.source == "catalog:${e.id}" || it.name.equals(e.name,true) || it.name.startsWith(e.name+"-",true) },
        installed = it,
        current = it.id == currentId,
      )
    }
    SourceTab.DISCOVER -> (entries ?: emptyList()).map {
      FirmwareCard(
        id = it.id,
        name = it.name,
        version = it.version,
        author = it.author,
        about = if (it.byo) STOCK_NOTE else it.about,
        category = categoryOf(it,it.name),
        catalog = it,
        installed = installed.firstOrNull { local -> local.source == "catalog:${it.id}" && local.version == it.version },
      )
    }
    SourceTab.UPDATES -> {
      val installedBySource = installed.associateBy { it.source }
      (entries ?: emptyList()).mapNotNull { e ->
        val local = installedBySource["catalog:${e.id}"] ?: return@mapNotNull null
        val newer = e.version.isNotBlank() && installed.none { it.source == "catalog:${e.id}" && it.version == e.version }
        if (!newer) return@mapNotNull null
        FirmwareCard(
          id = e.id,
          name = e.name,
          version = e.version,
          author = e.author,
          about = if (e.byo) STOCK_NOTE else e.about,
          category = categoryOf(e,e.name),
          catalog = e,
          installed = local,
          updateAvailable = true,
        )
      }
    }
  }.filter {
    (category == FirmwareCategory.ALL || it.category == category) &&
      (q.isBlank() || listOf(it.name, it.author, it.about).any { text -> text.contains(q, ignoreCase = true) })
  }
}

private fun categoryOf(e: CatalogEntry?, name:String): FirmwareCategory = when(e?.kind) { "synth","groove","chords","tracker" -> FirmwareCategory.SYNTH; "drums" -> FirmwareCategory.DRUM; "dev" -> FirmwareCategory.TOOL; "other" -> FirmwareCategory.FUN; else -> guessCategory(name,e?.about.orEmpty()) }

private fun guessCategory(name: String, about: String): FirmwareCategory {
  val text = (name + " " + about).lowercase()
  return when {
    listOf("drum machine", "drum synth", "drum kit", "drum sequencer", "beat machine", "percussion").any { it in text } -> FirmwareCategory.DRUM
    listOf("midi monitor", "midi router", "utility", "midimon").any { it in text } -> FirmwareCategory.TOOL
    listOf("fun", "toy", "trio", "omni", "jazz", "game", "play").any { it in text } -> FirmwareCategory.FUN
    else -> FirmwareCategory.SYNTH
  }
}

private fun cycleCategory(current: FirmwareCategory, delta: Int): FirmwareCategory {
  val all = FirmwareCategory.entries
  return all[(all.indexOf(current) + delta + all.size) % all.size]
}

private fun cycleTab(current: SourceTab, delta: Int): SourceTab {
  val all = SourceTab.entries
  return all[(all.indexOf(current) + delta + all.size) % all.size]
}

private fun emptyMessage(tab: SourceTab, entries: List<CatalogEntry>?, failure: String?): String = when {
  failure != null -> failure
  tab != SourceTab.INSTALLED && entries == null -> "Katalog lädt…"
  tab == SourceTab.INSTALLED -> "Noch keine installierte Firmware vorhanden. Nutze Entdecken oder Import."
  tab == SourceTab.UPDATES -> "Keine Updates gefunden."
  else -> "Keine passende Firmware gefunden."
}
