package com.criapix.fm1droid.ui
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.criapix.fm1droid.Gamepad
@Composable fun GamepadScreen(pad: Gamepad, close: () -> Unit) {
  BackHandler { close() }
  var play by remember { mutableStateOf(true) }
  Surface(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(8.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Text("Controller · ${pad.connected}",Modifier.weight(1f)); TextButton(onClick=close){Text("Fertig")}
      }
      Row { Button(onClick={play=true},enabled=!play){Text("Spiel")}; Spacer(Modifier.width(6.dp)); Button(onClick={play=false},enabled=play){Text("Steuerung")}; TextButton(onClick=pad::reset){Text("Reset")}}
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        if(play) Row { TextButton(onClick={pad.profile(false)}){Text("8 Töne")}; TextButton(onClick={pad.profile(true)}){Text("10 Töne")}}
        val map=if(play) pad.playMap else pad.controlMap
        Gamepad.BUTTONS.forEach { code ->
          MappingRow(Gamepad.name(code),Gamepad.ACTIONS[map[code] ?: -1] ?: "Aus",Gamepad.ACTIONS.toList()){pad.bindMode(play,code,it)}
          if((map[code] ?: -1) in 0..13){val triggers=if(play)pad.playTriggers else pad.controlTriggers;val types=listOf(0 to "Halten",1 to "Antippen (100 ms)",2 to "Virtuell halten / lösen");MappingRow("  Auslösung",types[triggers[code] ?: 0].second,types){pad.bindTrigger(play,code,it)}}
        }
        val axes=if(play) pad.playAxes else pad.controlAxes
        axes.forEachIndexed { i,a -> MappingRow(Gamepad.AXIS_NAMES[i],Gamepad.ENCS.getOrNull(a) ?: "Aus",listOf(-1 to "Aus")+Gamepad.ENCS.mapIndexed{j,n->j to n}){pad.bindAxis(play,i,it)} }
        Text("SELECT: nur Moduswechsel · L3: Firmware · R3: Mapping. REC sendet Drücken/Loslassen; Aufnahmeverhalten bestimmt die Firmware.")
      }
    }
  }
}
@Composable private fun MappingRow(name:String,value:String,options:List<Pair<Int,String>>,change:(Int)->Unit){
  var open by remember { mutableStateOf(false) }
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(name,Modifier.weight(1f));Box{TextButton(onClick={open=true}){Text(value)};DropdownMenu(expanded=open,onDismissRequest={open=false}){options.forEach{(id,label)->DropdownMenuItem(text={Text(label)},onClick={change(id);open=false})}}}}
}
