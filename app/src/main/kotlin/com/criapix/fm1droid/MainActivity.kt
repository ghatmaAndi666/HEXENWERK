package com.criapix.fm1droid

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.criapix.fm1droid.ui.InstrumentScreen
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.view.WindowManager
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.SideEffect
import com.criapix.fm1droid.ui.GamepadScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.criapix.fm1droid.midi.MidiInput
import com.criapix.fm1droid.midi.MidiMap
import com.criapix.fm1droid.midi.MidiRouter
import com.criapix.fm1droid.midi.PanelSink
import com.criapix.fm1droid.panel.Haptics
import com.criapix.fm1droid.panel.PanelScreen
import com.criapix.fm1droid.ui.LibrarySheet
import com.criapix.fm1droid.ui.MidiMapSheet
import com.criapix.fm1droid.ui.SettingsSheet
import com.criapix.fm1droid.ui.PerformanceScreen
import kotlinx.coroutines.launch

object BuildInfo { const val VERSION = "0.4.1" }

class MainActivity : ComponentActivity() {
  private val emu: Emu by viewModels()
  private lateinit var midi: MidiInput
  private lateinit var router: MidiRouter
  private lateinit var haptics: Haptics
  private lateinit var pad: Gamepad

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (Build.VERSION.SDK_INT >= 28) {
      window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    val main = Handler(Looper.getMainLooper())
    router = MidiRouter(
      sink = object : PanelSink {
        override fun key(id: Int, down: Boolean, vel: Int) = Native.key(id, down, vel)
        override fun enc(i: Int, clicks: Int) = Native.enc(i, clicks)
        override fun pot(v: Int) = Native.pot(v)
      },
      forward = { data, off, len -> Native.midi(data, off, len) },
      later = { ms, block -> main.postDelayed({ block() }, ms) },
      map = MidiMap.decode(emu.prefs.midiMap),
      onChange = { emu.prefs.midiMap = it.encode() },
    )
    router.unitsPerClick = emu.prefs.midiUnits
    midi = MidiInput(this, router::feed)
    haptics = Haptics(this, emu.prefs)
    pad = Gamepad(this) { val s = emu.state.value; s.current != null && !s.booting && !s.halted }
    lifecycle.addObserver(object : DefaultLifecycleObserver {
      override fun onStart(owner: LifecycleOwner) { emu.onStart(); midi.start(); pad.start() }
      override fun onStop(owner: LifecycleOwner) { pad.stop(); midi.stop(); router.releaseAll(); emu.onStop() }
    })
    setContent { Root(emu, midi, router, haptics, pad) { mode -> requestedOrientation = when(mode) { 1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT; 2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE; else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR } } }
    handleIntent(intent)
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean =
    (this::pad.isInitialized && pad.key(event)) || super.dispatchKeyEvent(event)

  override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
    (this::pad.isInitialized && pad.motion(event)) || super.dispatchGenericMotionEvent(event)

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIntent(intent)
  }

  /** "Open with" on a .fwsc: validate, install and boot it. */
  private fun handleIntent(i: Intent?) {
    val uri = i?.data ?: return
    if (i.action != Intent.ACTION_VIEW) return
    lifecycleScope.launch { emu.importUri(uri)?.let { err -> emu.reportError(err) } }
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (!hasFocus && this::pad.isInitialized) pad.releaseAll()
    if (hasFocus) WindowInsetsControllerCompat(window, window.decorView).apply {
      hide(WindowInsetsCompat.Type.systemBars())
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
  }
}

@Composable
private fun Root(emu: Emu, midi: MidiInput, router: MidiRouter, haptics: Haptics, pad: Gamepad, orient:(Int)->Unit) {
  MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFB8DBA3),surface=Color(0xFF18211B),background=Color(0xFF111714))) {
    val state by emu.state.collectAsState(); val devices by midi.count.collectAsState()
    var page by remember { mutableStateOf("home") }
    var returnPage by remember { mutableStateOf("home") }
    var settings by remember { mutableStateOf(false) }; var midiMap by remember { mutableStateOf(false) }
    var orientation by remember { mutableIntStateOf(emu.prefs.orientation) }
    var design by remember { mutableIntStateOf(emu.prefs.design) }
    var menuIndex by remember { mutableIntStateOf(0) }
    val items=listOf("Spielen","Firmware","Controller","Downloads","Performance","Design","MIDI","System")
    fun go(dest:String){returnPage=if(page=="instrument")"instrument" else "home";page=dest}
    fun activate(i:Int){when(i){0->if(state.current!=null)page="instrument" else go("library");1->go("library");2->go("mapping");3->go("downloads");4->go("performance");5->go("design");6->midiMap=true;7->settings=true}}
    LaunchedEffect(orientation){orient(orientation)}
    BackHandler(enabled=page=="instrument" || page=="design"){page="home"}
    SideEffect {
      pad.openLibrary={go("library")};pad.openMapping={go("mapping")};pad.openHome={page="home"};pad.closeMapping={page=returnPage};pad.editMode=page=="mapping"
      pad.setPanelEnabled(page=="instrument" && !settings && !midiMap)
    }
    val homeActive=page=="home" && !settings && !midiMap
    val latestActivate by rememberUpdatedState<(Int)->Unit>({activate(it)})
    val latestIndex by rememberUpdatedState(menuIndex)
    val latestCurrent by rememberUpdatedState(state.current)
    val homeCols=if(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp > androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp)4 else 2
    val latestCols by rememberUpdatedState(homeCols)
    DisposableEffect(homeActive){
      if(homeActive){pad.releaseAll();pad.libraryMode=true;pad.libraryMove={d->menuIndex=(menuIndex+d+items.size)%items.size};pad.libraryTab={d->menuIndex=(menuIndex+d*latestCols+items.size)%items.size};pad.libraryFilter={d->menuIndex=(menuIndex+d+items.size)%items.size};pad.libraryAccept={latestActivate(latestIndex)};pad.libraryBack={if(latestCurrent!=null)page="instrument"}}
      onDispose{if(homeActive){pad.releaseAll();pad.libraryMode=false;pad.libraryMove={};pad.libraryTab={};pad.libraryFilter={};pad.libraryAccept={};pad.libraryBack={}}}
    }
    Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout),color=Color(0xFF111714)){
      when(page){
        "library","downloads"->LibrarySheet(emu,pad,discoverFirst=page=="downloads",onLaunch={page="instrument"}){page=returnPage}
        "mapping"->GamepadScreen(pad){pad.cancelLearn();page=returnPage}
        "performance"->PerformanceScreen(emu){page=returnPage}
        "design"->Column(Modifier.fillMaxSize().padding(10.dp)){
          Text("Design",style=MaterialTheme.typography.titleLarge)
          Row{listOf("Auto","Hoch","Quer").forEachIndexed{i,n->TextButton(onClick={orientation=i;emu.prefs.orientation=i}){Text(if(orientation==i)"● $n" else n)}}}
          listOf("HEXENWERK","Originalpanel","Nur Display").forEachIndexed{i,n->TextButton(onClick={design=i;emu.prefs.design=i}){Text(if(design==i)"● $n" else n)}}
          TextButton(onClick={page=returnPage}){Text("Fertig")}
        }
        "instrument"->Column(Modifier.fillMaxSize()){
          Row(Modifier.fillMaxWidth().padding(3.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            Text("HW",Modifier.clickable{page="home"}.padding(4.dp),color=Color(0xFFB8DBA3))
            Text(if(pad.keyboard)"SPIEL · Okt ${pad.octave+1}" else "STEUERUNG",Modifier.clickable{pad.toggleMode()}.padding(3.dp),style=MaterialTheme.typography.labelSmall,color=Color(0xFFB8DBA3))
            Text("${state.mhz}MHz",Modifier.clickable{go("performance")},style=MaterialTheme.typography.labelSmall)
            Text("FW",Modifier.clickable{go("library")}.padding(4.dp))
            Text("PAD",Modifier.clickable{go("mapping")}.padding(4.dp))
          }
          Box(Modifier.weight(1f).fillMaxWidth()){
            if(design==1)PanelScreen(displayFps=state.displayFps,previewId=state.current?.id?.takeUnless{state.booting},initialPot=emu.prefs.pot.toFloat(),onPot=emu::savePot,haptics=haptics)
            else InstrumentScreen(emu,pad,Modifier.fillMaxSize(),lcdOnly=design==2)
            if(state.booting)Text("Firmware startet…",Modifier.align(Alignment.Center))
            state.autoNotice?.let{Text(it,Modifier.align(Alignment.BottomCenter).background(Color(0xDD000000)).clickable{emu.clearNotice()}.padding(4.dp),color=Color(0xFFFFE082),style=MaterialTheme.typography.labelSmall)}
            state.error?.let{Text(it,Modifier.align(Alignment.BottomCenter).background(Color(0xDD000000)).clickable{emu.clearError()}.padding(4.dp),color=Color(0xFFFFB4AB))}
          }
        }
        else -> BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)){
          val cols=if(maxWidth>maxHeight) 4 else 2
          Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Text("HEXENWERK FM",color=Color(0xFFB8DBA3),style=MaterialTheme.typography.titleLarge)
            Text("M300 · ${pad.connected} Gamepad · ${state.current?.name ?: "Keine Firmware"}",style=MaterialTheme.typography.labelSmall,maxLines=1)
            items.chunked(cols).forEachIndexed{r,row->Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
              row.forEachIndexed{c,item->val i=r*cols+c;Box(Modifier.weight(1f).fillMaxHeight().clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).background(if(i==menuIndex)Color(0xFF38553C) else Color(0xFF202A24)).clickable{menuIndex=i;activate(i)},contentAlignment=Alignment.Center){Text(item,style=MaterialTheme.typography.titleSmall)}}
            }}
            Text("← → ↑ ↓ wählen · A öffnen",style=MaterialTheme.typography.labelSmall,color=Color(0xFFB8DBA3))
          }
        }
      }
    }
    if(settings)SettingsSheet(emu){settings=false}
    if(midiMap)MidiMapSheet(router,emu.prefs,devices){midiMap=false}
  }
}
