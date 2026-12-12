package com.criapix.fm1droid.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
fun LibrarySheet(emu: Emu, pad: Gamepad, onDismiss: () -> Unit) {
  val state by emu.state.collectAsState()
  val scope = rememberCoroutineScope()

  var tab by remember { mutableStateOf(if (state.installed.isEmpty()) SourceTab.DISCOVER else SourceTab.INSTALLED) }
  var category by remember { mutableStateOf(FirmwareCategory.ALL) }
  var message by remember { mutableStateOf<String?>(null) }
  var query by remember { mutableStateOf("") }
  var selected by remember { mutableIntStateOf(0) }
  var entries by remember { mutableStateOf<List<CatalogEntry>?>(null) }
  var failure by remember { mutableStateOf<String?>(null) }
  var refresh by remember { mutableIntStateOf(0) }
  var busyId by remember { mutableStateOf<String?>(null) }

  val singlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) scope.launch {
      message = emu.importUri(uri)
      if (message == null) onDismiss()
    }
  }
  val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
    if (uris.isNotEmpty()) scope.launch {
      var lastErr: String? = null
      uris.forEach { uri -> emu.importUri(uri)?.let { err -> lastErr = err } }
      message = lastErr ?: "${uris.size} Firmware-Datei(en) importiert."
      if (lastErr == null) onDismiss()
    }
  }

  LaunchedEffect(refresh) {
    failure = null; entries = null
    try { entries = Catalog.fetch() } catch (e: Exception) { failure = "Katalog nicht erreichbar: ${e.message}" }
  }

  val cards = remember(state.installed, entries, tab, category, query) {
    buildCards(state.installed, entries, tab, category, query, state.current?.id)
  }
  LaunchedEffect(cards.size, tab, category, query) {
    if (selected >= cards.size) selected = (cards.size - 1).coerceAtLeast(0)
    if (cards.isEmpty()) selected = 0
  }

  DisposableEffect(pad, cards, tab, category, selected) {
    pad.libraryMode = true
    pad.libraryMove = { delta -> if (cards.isNotEmpty()) selected = (selected + delta).coerceIn(0, cards.lastIndex) }
    pad.libraryFilter = { delta -> category = cycleCategory(category, delta) }
    pad.libraryTab = { delta -> tab = cycleTab(tab, delta) }
    pad.libraryAccept = {
      cards.getOrNull(selected)?.let { card ->
        scope.launch {
          message = activateCard(emu, card)
          if (message == null) onDismiss()
        }
      }
    }
    pad.libraryBack = onDismiss
    onDispose {
      pad.libraryMode = false
      pad.libraryMove = {}
      pad.libraryFilter = {}
      pad.libraryTab = {}
      pad.libraryAccept = {}
      pad.libraryBack = {}
    }
  }

  Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF101114)) {
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 14.dp)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column {
          Text("Firmware-Bibliothek", style = MaterialTheme.typography.headlineSmall, color = Color(0xFFE8F3DF), fontWeight = FontWeight.Bold)
          Text("M300-Modus · Links/Rechts wählen · L1/R1 Kategorie · Hoch/Runter Bereiche", color = Color(0xFFAFC9A0), style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(onClick = onDismiss) { Text("Schließen") }
      }
      Spacer(Modifier.height(14.dp))
      SourceTabs(tab = tab, onSelect = { tab = it })
      Spacer(Modifier.height(10.dp))
      CategoryTabs(category = category, onSelect = { category = it })
      Spacer(Modifier.height(12.dp))
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { singlePicker.launch(arrayOf("*/*")) }) { Text("1 Datei") }
        OutlinedButton(onClick = { multiPicker.launch(arrayOf("*/*")) }) { Text("Mehrere laden") }
        if (tab != SourceTab.INSTALLED) {
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            label = { Text("Suche") },
            modifier = Modifier.weight(1f),
          )
          OutlinedButton(enabled = busyId == null, onClick = { refresh++ }) { Text("Aktualisieren") }
        } else {
          Spacer(Modifier.weight(1f))
        }
      }
      message?.let { Text(it, color = Color(0xFFFFB4AB), modifier = Modifier.padding(top = 8.dp)) }
      failure?.let { Text(it, color = Color(0xFFFFB4AB), modifier = Modifier.padding(top = 8.dp)) }
      Spacer(Modifier.height(12.dp))

      if (cards.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Text(emptyMessage(tab, entries, failure), color = Color.LightGray, style = MaterialTheme.typography.titleMedium)
        }
      } else {
        val card = cards[selected]
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
          PreviewRail(
            cards = cards,
            selected = selected,
            onSelect = { selected = it },
            modifier = Modifier.width(280.dp).fillMaxSize(),
          )
          MainCard(
            card = card,
            busy = busyId == card.id,
            onPrev = { selected = (selected - 1).coerceAtLeast(0) },
            onNext = { selected = (selected + 1).coerceAtMost(cards.lastIndex) },
            onAction = {
              scope.launch {
                busyId = card.id
                message = activateCard(emu, card)
                busyId = null
                if (message == null) onDismiss()
              }
            },
            indexText = "${selected + 1} / ${cards.size}",
            modifier = Modifier.weight(1f).fillMaxSize(),
          )
        }
      }
    }
  }
}

private suspend fun activateCard(emu: Emu, card: FirmwareCard): String? =
  when {
    card.installed != null -> { emu.boot(card.installed); null }
    card.catalog != null -> emu.installFromCatalog(card.catalog)
    else -> "Keine Firmware auswählbar"
  }

@Composable
private fun SourceTabs(tab: SourceTab, onSelect: (SourceTab) -> Unit) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    SourceTab.entries.forEach { item ->
      val active = item == tab
      Box(
        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (active) Color(0xFF2E4635) else Color(0xFF1A1D21))
          .border(1.dp, if (active) Color(0xFF9CDC91) else Color(0xFF30353C), RoundedCornerShape(14.dp))
          .clickable { onSelect(item) }.padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(item.label, color = if (active) Color(0xFFE7F4DF) else Color(0xFFBFC7C2), style = MaterialTheme.typography.titleMedium)
      }
    }
  }
}

@Composable
private fun CategoryTabs(category: FirmwareCategory, onSelect: (FirmwareCategory) -> Unit) {
  LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    itemsIndexed(FirmwareCategory.entries) { _, item ->
      val active = item == category
      Box(
        Modifier.clip(RoundedCornerShape(12.dp)).background(if (active) Color(0xFF8ABF72) else Color(0xFF181B1E))
          .border(1.dp, if (active) Color(0xFFBCE8A5) else Color(0xFF2E3338), RoundedCornerShape(12.dp))
          .clickable { onSelect(item) }.padding(horizontal = 14.dp, vertical = 10.dp),
      ) { Text(item.label, color = if (active) Color(0xFF142015) else Color(0xFFD0D5D1), style = MaterialTheme.typography.titleSmall) }
    }
  }
}

@Composable
private fun PreviewRail(cards: List<FirmwareCard>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
  Column(modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF15181B)).padding(12.dp)) {
    Text("Firmware", color = Color(0xFFE5ECE2), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 10.dp))
    cards.forEachIndexed { index, card ->
      val active = index == selected
      Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (active) Color(0xFF243128) else Color(0xFF101215))
          .border(1.dp, if (active) Color(0xFF9CDC91) else Color(0xFF2A3035), RoundedCornerShape(16.dp))
          .clickable { onSelect(index) }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        PreviewThumb(card, modifier = Modifier.size(width = 72.dp, height = 72.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
          Text(card.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(card.category.label, color = Color(0xFFA9D499), style = MaterialTheme.typography.labelMedium)
          Text(card.version.ifBlank { "ohne Version" }, color = Color(0xFFB8BFBA), style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}

@Composable
private fun MainCard(card: FirmwareCard, busy: Boolean, onPrev: () -> Unit, onNext: () -> Unit, onAction: () -> Unit, indexText: String, modifier: Modifier = Modifier) {
  Column(modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF171A1E)).border(1.dp, Color(0xFF2C343C), RoundedCornerShape(22.dp)).padding(18.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(card.name, color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val meta = buildList<String> {
          add(card.category.label)
          if (card.version.isNotBlank()) add(card.version)
          if (card.author.isNotBlank()) add(card.author)
        }.joinToString(" · ")
        Text(meta, color = Color(0xFFAFC2B1), style = MaterialTheme.typography.titleMedium)
      }
      Text(indexText, color = Color(0xFF9CDC91), style = MaterialTheme.typography.titleMedium)
    }
    Spacer(Modifier.height(16.dp))
    PreviewThumb(card, modifier = Modifier.fillMaxWidth().height(240.dp))
    Spacer(Modifier.height(16.dp))
    if (card.current) {
      Text("Aktiv geladen", color = Color(0xFFBCE8A5), style = MaterialTheme.typography.titleMedium)
      Spacer(Modifier.height(8.dp))
    }
    if (card.updateAvailable) {
      Text("Im Katalog ist eine neuere Version verfügbar.", color = Color(0xFFFFE082), style = MaterialTheme.typography.bodyLarge)
      Spacer(Modifier.height(8.dp))
    }
    Text(card.about.ifBlank { "Keine Beschreibung vorhanden." }, color = Color(0xFFE0E4E0), style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(16.dp))
    HorizontalDivider(color = Color(0xFF2E343A))
    Spacer(Modifier.height(16.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(onClick = onPrev, modifier = Modifier.weight(1f)) { Text("← Links") }
      Button(onClick = onAction, modifier = Modifier.weight(1.3f), enabled = !busy) {
        Text(if (busy) "Lädt…" else if (card.installed != null) "Starten" else if (card.updateAvailable) "Update laden" else "Herunterladen")
      }
      OutlinedButton(onClick = onNext, modifier = Modifier.weight(1f)) { Text("Rechts →") }
    }
    Spacer(Modifier.height(12.dp))
    Text("Controller: ←/→ wählen · L1/R1 Kategorie · ↑/↓ Bereich · A laden · B schließen", color = Color(0xFF98A49E), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
  }
}

@Composable
private fun PreviewThumb(card: FirmwareCard, modifier: Modifier = Modifier) {
  val colors = when (card.category) {
    FirmwareCategory.SYNTH -> listOf(Color(0xFF27361E), Color(0xFF5C8D42), Color(0xFFB1E28B))
    FirmwareCategory.DRUM -> listOf(Color(0xFF35231C), Color(0xFF9F5A3C), Color(0xFFF2B566))
    FirmwareCategory.FUN -> listOf(Color(0xFF2A1E38), Color(0xFF7D5AC2), Color(0xFFD3B9FF))
    FirmwareCategory.TOOL -> listOf(Color(0xFF202B37), Color(0xFF4E7AA5), Color(0xFFB5DAFF))
    FirmwareCategory.ALL -> listOf(Color(0xFF24322B), Color(0xFF567C64), Color(0xFFC3E6C7))
  }
  val symbol = when (card.category) {
    FirmwareCategory.SYNTH -> "SYNTH"
    FirmwareCategory.DRUM -> "DRUM"
    FirmwareCategory.FUN -> "FUN"
    FirmwareCategory.TOOL -> "TOOL"
    FirmwareCategory.ALL -> "FW"
  }
  val initials = card.name.split(' ', '-', '_').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
  Box(modifier.clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(colors)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(22.dp))) {
    Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(symbol, color = Color.White.copy(alpha = .92f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (card.installed != null) Text("LOKAL", color = Color(0xFF12210F), modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFBDE59F)).padding(horizontal = 10.dp, vertical = 4.dp))
      }
      Text(initials, color = Color.White, style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black)
      Text(card.name, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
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
        author = it.author,
        about = "Lokal installiert",
        category = guessCategory(it.name, it.author),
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
        category = guessCategory(it.name, it.about),
        catalog = it,
      )
    }
    SourceTab.UPDATES -> {
      val installedBySource = installed.associateBy { it.source }
      (entries ?: emptyList()).mapNotNull { e ->
        val local = installedBySource["catalog:${e.id}"] ?: return@mapNotNull null
        val newer = e.version.isNotBlank() && local.version != e.version
        if (!newer) return@mapNotNull null
        FirmwareCard(
          id = e.id,
          name = e.name,
          version = e.version,
          author = e.author,
          about = if (e.byo) STOCK_NOTE else e.about,
          category = guessCategory(e.name, e.about),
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

private fun guessCategory(name: String, about: String): FirmwareCategory {
  val text = (name + " " + about).lowercase()
  return when {
    listOf("drum", "beat", "rhythm", "percuss", "sequencer").any { it in text } -> FirmwareCategory.DRUM
    listOf("monitor", "router", "tool", "utility", "midi").any { it in text } -> FirmwareCategory.TOOL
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
  tab == SourceTab.INSTALLED -> "Noch keine installierte Firmware vorhanden. Nutze Entdecken oder Mehrere laden."
  tab == SourceTab.UPDATES -> "Keine Updates gefunden."
  else -> "Keine passende Firmware gefunden."
}
