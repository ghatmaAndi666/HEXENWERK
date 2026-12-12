package com.criapix.fm1droid.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.criapix.fm1droid.Emu
import com.criapix.fm1droid.PerformanceProfile
import com.criapix.fm1droid.data.Prefs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerformanceScreen(emu: Emu, onDismiss: () -> Unit) {
  val state by emu.state.collectAsState()
  BackHandler(onBack = onDismiss)
  Surface(Modifier.fillMaxSize(), color = Color(0xFF101714)) {
    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("LEISTUNG · M300", Modifier.weight(1f), color = Color(0xFFBCE4A7), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(onClick = onDismiss) { Text("Zurück") }
      }
      Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Leistungsprofile", style = MaterialTheme.typography.titleSmall)
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Eco" to PerformanceProfile.ECO, "Balance" to PerformanceProfile.BALANCED, "Turbo" to PerformanceProfile.TURBO).forEach { (name, p) ->
              OutlinedButton(onClick = { emu.applyPerformanceProfile(p) }, enabled = !state.booting, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) { Text(name) }
            }
          }
          Text("Turbo: 240 MHz Starttakt, JIT, 15 FPS. Alle Profile reduzieren den Takt bei anhaltenden Aussetzern.", style = MaterialTheme.typography.bodySmall)
          Text("Virtueller FM-1-Takt", style = MaterialTheme.typography.titleSmall)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(selected = state.autoClock, onClick = { emu.setAutoClock() }, label = { Text("Auto") }, enabled = !state.booting)
            Prefs.CLOCKS.forEach { mhz ->
              FilterChip(selected = !state.autoClock && state.mhz == mhz, onClick = { emu.setClock(mhz) }, label = { Text("$mhz") }, enabled = !state.booting)
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("JIT-Beschleunigung", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = state.jit, onCheckedChange = emu::setJit, enabled = !state.booting)
          }
          Text("Takt/JIT neu starten die Firmware.", style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text("Live-Messwerte", style = MaterialTheme.typography.titleSmall)
          Text("${state.mhz} MHz  ·  ${"%.2f".format(state.speed)}× Rechenreserve", style = MaterialTheme.typography.titleMedium, color = if (state.speed >= 1f) Color(0xFFBCE4A7) else Color(0xFFFFB4AB))
          Text("Audioaussetzer: ${state.starvedPerSec}/s" + if (state.booting) " · Startet…" else if (state.halted) " · CPU angehalten" else "", color = if (state.starvedPerSec > 0) Color(0xFFFFB4AB) else Color(0xFFBCE4A7))
          Text("Audioreserve: ${"%.1f".format(state.lead * 1000f / 44_100f)} ms", style = MaterialTheme.typography.bodySmall)
          state.audio?.let { a -> Text("${a.rate} Hz · Android-Aussetzer: ${a.xruns}", style = MaterialTheme.typography.bodySmall) }
          Text("Audio-Puffer", style = MaterialTheme.typography.titleSmall)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Auto" to 0, "Niedrig" to 384, "Mittel" to 768, "Hoch" to 1536).forEach { (label, frames) ->
              FilterChip(selected = if (frames == 0) state.autoLead else !state.autoLead && state.lead == frames, onClick = { emu.setLead(frames) }, label = { Text(label) })
            }
          }
          Text("Display-Bildrate", style = MaterialTheme.typography.titleSmall)
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(15, 30, 60).forEach { fps -> FilterChip(selected = state.displayFps == fps, onClick = { emu.setDisplayFps(fps) }, label = { Text("$fps FPS") }) }
          }
          Text("Weniger FPS entlasten nur die Grafik. Beim Spielen oben den Aussetzer-Zähler beobachten.", style = MaterialTheme.typography.bodySmall)
          state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
      }
    }
  }
}
