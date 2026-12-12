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
import androidx.compose.ui.unit.dp
import com.criapix.fm1droid.Gamepad

@Composable
fun GamepadScreen(pad: Gamepad, close: () -> Unit) {
  BackHandler { close() }
  Surface(Modifier.fillMaxSize(), color = Color(0xFF151B17)) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("HEXENWERK · Gamepad", style = MaterialTheme.typography.titleMedium)
        Text("${pad.connected} verbunden")
        TextButton(onClick = pad::reset) { Text("Standard") }
        TextButton(onClick = close) { Text("Fertig") }
      }
      Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
          Text("Tastenbelegung", style = MaterialTheme.typography.titleSmall)
          pad.mapping.forEach { (code, id) ->
            var menu by remember(code) { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
              Text(Gamepad.name(code))
              Box {
                TextButton(onClick = { menu = true }) { Text(if (id < 0) "Aus" else "${id} · ${Gamepad.NAMES[id]}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                  (-1..13).forEach { target ->
                    DropdownMenuItem(text = { Text(if (target < 0) "Aus" else "$target · ${Gamepad.NAMES[target]}") }, onClick = { pad.bind(code, target); menu = false })
                  }
                }
              }
            }
          }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
          Text("Gamepad-Learn", style = MaterialTheme.typography.titleSmall)
          var target by remember { mutableStateOf(6) }
          var menu by remember { mutableStateOf(false) }
          Box {
            OutlinedButton(onClick = { menu = true }) { Text("Ziel: $target · ${Gamepad.NAMES[target]}") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
              Gamepad.NAMES.forEachIndexed { i, name -> DropdownMenuItem(text = { Text("$i · $name") }, onClick = { target = i; menu = false }) }
            }
          }
          Button(onClick = { if (pad.learning == null) pad.learn(target) else pad.cancelLearn() }) { Text(if (pad.learning == null) "Taste lernen" else "Jetzt Y/B/A/X/L1/R1/Start drücken · Abbrechen") }
          Text("L2/R2: Regler wählen · Select: Klaviatur/Steuerung · L3: Firmware · R3: Mapping", style = MaterialTheme.typography.bodySmall)
          Spacer(Modifier.height(8.dp))
          Text("Noten: L1 · ↑ · ← · ↓ · → · X · A · B · Y · R1", style = MaterialTheme.typography.bodySmall)
          Text("Sticks: hoch/rechts = mehr, runter/links = weniger. Je weiter ausgelenkt, desto schneller. Klaviatur: L2/R2 ändern Oktave.", style = MaterialTheme.typography.bodySmall)
          Spacer(Modifier.height(8.dp))
          Text("Tasten-Learn gilt im Steuerungsmodus. Die vier Stickachsen steuern den gewählten Encoder und die drei folgenden. Firmware-Menü: Steuerkreuz und LB/RB. Mapping per Touch.", style = MaterialTheme.typography.bodySmall)
        }
      }
    }
  }
}
