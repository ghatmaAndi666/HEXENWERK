package com.criapix.fm1droid

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Android gamepad events, separate from the MIDI and audio engines. Main thread only. */
class Gamepad(context: Context, private val ready: () -> Boolean) : InputManager.InputDeviceListener {
  private val manager = requireNotNull(context.getSystemService(InputManager::class.java))
  private val prefs = context.getSharedPreferences("hexenwerk_gamepad", Context.MODE_PRIVATE)
  private val handler = Handler(Looper.getMainLooper())
  private val held = mutableMapOf<Pair<Int, Int>, Int>()
  private val down = mutableSetOf<Pair<Int, Int>>()
  private val axes = FloatArray(4)
  private val repeat = Array(4) { StickRepeat() }
  private var axisDevice = -1
  private var hatX = 0
  private var hatY = 0
  private var triggers = BooleanArray(2)
  private var lastTick = 0L
  private var running = false
  var enabled = true
    private set
  var connected by mutableStateOf(0)
    private set
  var keyboard by mutableStateOf(true)
    private set
  var selected by mutableStateOf(3)
    private set
  var octave by mutableStateOf(0)
    private set
  var learning by mutableStateOf<Int?>(null)
    private set
  var editMode = false
  var openLibrary: () -> Unit = {}
  var openMapping: () -> Unit = {}
  var openHome: () -> Unit = {}
  var closeMapping: () -> Unit = {}
  var libraryMode = false
  var libraryMove: (Int) -> Unit = {}
  var libraryFilter: (Int) -> Unit = {}
  var libraryTab: (Int) -> Unit = {}
  var libraryAccept: () -> Unit = {}
  var libraryBack: () -> Unit = {}

  var playMap by mutableStateOf(readMap(true))
    private set
  var controlMap by mutableStateOf(readMap(false))
    private set
  var playAxes by mutableStateOf(readAxes(true))
    private set
  var controlAxes by mutableStateOf(readAxes(false))
    private set
  var playTriggers by mutableStateOf(readTriggers(true))
    private set
  var controlTriggers by mutableStateOf(readTriggers(false))
    private set
  private val latched = mutableSetOf<Int>()
  private val pulses = mutableMapOf<Int,Runnable>()
  private val sustained = mutableSetOf<Int>()
  private val holdKeys = mutableSetOf<Pair<Int, Int>>()
  var pressedCodes by mutableStateOf(setOf<Int>())
    private set
  fun touchButton(code:Int, down:Boolean) { if(down) press(-99,code) else up(-99,code) }
  val activeMap get() = if (keyboard) playMap else controlMap
  val activeAxes get() = if (keyboard) playAxes else controlAxes
  private fun readMap(play: Boolean) = BUTTONS.associateWith { code ->
    prefs.getInt("v4_${play}_$code", defaults(play)[code] ?: -1).takeIf { it in ACTIONS } ?: -1
  }
  private fun readTriggers(play:Boolean) = BUTTONS.associateWith { prefs.getInt("trigger_${play}_$it",if(play && it==KeyEvent.KEYCODE_BUTTON_R1)1 else 0).coerceIn(0,2) }
  fun bindTrigger(play:Boolean,code:Int,trigger:Int) {
    releaseAll()
    if(play) playTriggers=playTriggers+(code to trigger) else controlTriggers=controlTriggers+(code to trigger)
    prefs.edit().putInt("trigger_${play}_$code",trigger).apply()
  }
  private fun readAxes(play: Boolean) = (0..3).map { prefs.getInt("axis_${play}_$it", 3+it).coerceIn(-1,6) }
  fun bindMode(play: Boolean, code: Int, id: Int) {
    releaseAll()
    if (play) playMap = playMap + (code to id) else controlMap = controlMap + (code to id)
    prefs.edit().putInt("v4_${play}_$code", id).apply()
  }
  fun bindAxis(play: Boolean, axis: Int, target: Int) {
    releaseAll(); val list = (if (play) playAxes else controlAxes).toMutableList(); list[axis] = target
    if (play) playAxes = list else controlAxes = list
    prefs.edit().putInt("axis_${play}_$axis", target).apply()
  }
  fun profile(ten: Boolean) {
    BUTTONS.forEach { code -> bindMode(true, code, (if (ten) EXTENDED else defaults(true))[code] ?: -1); bindTrigger(true,code,if(!ten && code==KeyEvent.KEYCODE_BUTTON_R1)1 else 0) }
  }
  fun toggleMode() { releaseAll(); keyboard = !keyboard }
  fun labelFor(id: Int) = activeMap.filterValues { it == id }.keys.joinToString("/") { name(it) }
  fun axisLabel(id: Int) = activeAxes.mapIndexedNotNull { i, a -> if (a == id) AXIS_NAMES[i] else null }.joinToString("/")
  fun cancelLearn() { learning = null }
  fun reset() { releaseAll(); prefs.edit().clear().apply(); playMap = readMap(true); controlMap = readMap(false); playAxes = readAxes(true); controlAxes = readAxes(false); playTriggers=readTriggers(true);controlTriggers=readTriggers(false); learning = null }
  fun setPanelEnabled(value: Boolean) { if (enabled != value) { releaseAll(); enabled = value } }
  fun start() {
    if (running) return
    running = true; refresh(); manager.registerInputDeviceListener(this, handler)
    lastTick = SystemClock.uptimeMillis(); handler.post(ticker)
  }
  fun stop() {
    if (running) manager.unregisterInputDeviceListener(this)
    running = false; handler.removeCallbacks(ticker); releaseAll(); learning = null
  }
  private fun refresh() { connected = manager.inputDeviceIds.count { id -> manager.getInputDevice(id)?.let { isPad(it.sources) } == true } }
  override fun onInputDeviceAdded(deviceId: Int) = refresh()
  override fun onInputDeviceChanged(deviceId: Int) { releaseAll(); refresh() }
  override fun onInputDeviceRemoved(deviceId: Int) { releaseAll(); refresh() }
  private fun isPad(source: Int) = source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD || source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
  private fun isPadDevice(event: KeyEvent) = isPad(event.source) || event.device?.let { isPad(it.sources) } == true

  fun key(event: KeyEvent): Boolean {
    if (!isPadDevice(event) || event.keyCode !in HANDLED) return false
    if (!enabled && !editMode && !libraryMode) return false
    if (event.action == KeyEvent.ACTION_DOWN) {
      if (event.repeatCount == 0) press(event.deviceId, event.keyCode)
    } else if (event.action == KeyEvent.ACTION_UP) up(event.deviceId, event.keyCode)
    return true
  }
  private fun press(device: Int, code: Int) {
    val pair = device to code
    if (!down.add(pair)) return
    pressedCodes = down.map { it.second }.toSet()
    if (editMode) {
      if(code==KeyEvent.KEYCODE_BUTTON_B || code==KeyEvent.KEYCODE_BUTTON_THUMBR || code==KeyEvent.KEYCODE_BACK) closeMapping()
      return
    }
    if (!enabled && !libraryMode) return
    if (libraryMode) {
      when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT -> { libraryMove(-1); return }
        KeyEvent.KEYCODE_DPAD_RIGHT -> { libraryMove(1); return }
        KeyEvent.KEYCODE_DPAD_UP -> { libraryTab(-1); return }
        KeyEvent.KEYCODE_DPAD_DOWN -> { libraryTab(1); return }
        KeyEvent.KEYCODE_BUTTON_L1 -> { libraryFilter(-1); return }
        KeyEvent.KEYCODE_BUTTON_R1 -> { libraryFilter(1); return }
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_START -> { libraryAccept(); return }
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK -> { releaseAll(); libraryBack(); return }
      }
      return
    }
    when (code) {
      KeyEvent.KEYCODE_BUTTON_SELECT -> { toggleMode(); return }
      KeyEvent.KEYCODE_BUTTON_THUMBL -> { releaseAll(); openLibrary(); return }
      KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_BACK -> { releaseAll(); openHome(); return }
      KeyEvent.KEYCODE_BUTTON_THUMBR -> { releaseAll(); openMapping(); return }
    }
    if (!ready()) return
    val action = activeMap[code] ?: -1
    when (action) {
      100 -> { octave = (octave-1).coerceAtLeast(0); return }
      101 -> { octave = (octave+1).coerceAtMost(1); return }
      102 -> { holdKeys.add(pair); return }
      in 110..123 -> { val k=action-110; Native.enc(k/2, if(k%2==0) -1 else 1); return }
    }
    val target = if (action in 14..28) action + 12*octave else action
    if (target !in 0..40) return
    val trigger=(if(keyboard)playTriggers else controlTriggers)[code] ?: 0
    // Tap sends a short pulse; toggle maintains the virtual key until the next press.
    if(target < 14 && trigger==1) {
      pulses.remove(target)?.let{ handler.removeCallbacks(it); Native.key(target,false,0) }
      Native.key(target,true,100)
      val off=Runnable{pulses.remove(target);if(target !in held.values && target !in latched) Native.key(target,false,0)}
      pulses[target]=off;handler.postDelayed(off,100);return
    }
    if(target < 14 && trigger==2){
      if(latched.remove(target)){if(target !in held.values && target !in pulses)Native.key(target,false,0)}
      else{if(target !in held.values && target !in pulses)Native.key(target,true,100);latched.add(target)}
      return
    }
    if (target !in held.values && target !in sustained && target !in latched && target !in pulses) Native.key(target, true, 100)
    sustained.remove(target)
    held[pair] = target
  }
  private fun up(device: Int, code: Int) {
    val pair = device to code
    down.remove(pair)
    pressedCodes = down.map { it.second }.toSet()
    if (holdKeys.remove(pair) && holdKeys.isEmpty()) {
      sustained.filter { it !in held.values }.forEach { Native.key(it, false, 0) }; sustained.clear()
    }
    held.remove(pair)?.let { if (it !in held.values) {
      if (it >= 14 && holdKeys.isNotEmpty()) sustained.add(it) else if(it !in latched && it !in pulses) Native.key(it, false, 0)
    } }
  }
  private fun changeSelected(delta: Int) { selected = (selected + delta + 7) % 7; repeat.forEach { it.clear() } }
  fun releaseAll() {
    pulses.values.forEach { handler.removeCallbacks(it) }
    (held.values.toSet() + sustained + latched + pulses.keys).forEach { Native.key(it, false, 0) }
    held.clear(); pulses.clear(); latched.clear(); sustained.clear(); holdKeys.clear(); down.clear(); pressedCodes=emptySet(); axes.fill(0f); repeat.forEach { it.clear() }
    axisDevice = -1; hatX = 0; hatY = 0; triggers.fill(false)
  }
  fun motion(e: MotionEvent): Boolean {
    if (!isPad(e.source) || e.action != MotionEvent.ACTION_MOVE || (!enabled && !editMode && !libraryMode)) return false
    if (axisDevice != e.deviceId) { if (axisDevice != -1) releaseAll(); axisDevice = e.deviceId }
    fun axis(id: Int): Float {
      val v = e.getAxisValue(id)
      val flat = e.device?.getMotionRange(id, e.source)?.flat ?: 0f
      return if (kotlin.math.abs(v) <= flat) 0f else v.coerceIn(-1f, 1f)
    }
    fun has(id: Int) = e.device?.getMotionRange(id, e.source) != null
    axes[0] = axis(MotionEvent.AXIS_X); axes[1] = -axis(MotionEvent.AXIS_Y)
    axes[2] = axis(if (has(MotionEvent.AXIS_RX)) MotionEvent.AXIS_RX else MotionEvent.AXIS_Z)
    axes[3] = -axis(if (has(MotionEvent.AXIS_RY)) MotionEvent.AXIS_RY else MotionEvent.AXIS_RZ)
    fun hat(v: Float) = if (v > .5f) 1 else if (v < -.5f) -1 else 0
    fun handleHat(old: Int, next: Int, neg: Int, pos: Int) {
      if (old == next) return
      if (old != 0) up(e.deviceId, if (old < 0) neg else pos)
      if (next != 0) press(e.deviceId, if (next < 0) neg else pos)
    }
    val x = hat(axis(MotionEvent.AXIS_HAT_X)); val y = hat(axis(MotionEvent.AXIS_HAT_Y))
    handleHat(hatX, x, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
    handleHat(hatY, y, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
    hatX = x; hatY = y
    val tv = floatArrayOf(maxOf(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE)), maxOf(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS)))
    for (i in 0..1) {
      val code = if (i == 0) KeyEvent.KEYCODE_BUTTON_L2 else KeyEvent.KEYCODE_BUTTON_R2
      if (e.device?.hasKeys(code)?.firstOrNull() == true) continue
      val next = if (triggers[i]) tv[i] > .35f else tv[i] > .65f
      if (next != triggers[i]) {
        if (next) press(e.deviceId, code) else up(e.deviceId, code)
        triggers[i] = next
      }
    }
    return true
  }
  private val ticker = object : Runnable {
    override fun run() {
      val now = SystemClock.uptimeMillis(); val dt = (now - lastTick) / 1000f; lastTick = now
      if (enabled && !editMode && ready()) {
        for (i in axes.indices) {
          val n = repeat[i].step(axes[i], dt)
          val target = activeAxes[i]
          if (n != 0 && target >= 0) Native.enc(target, n)
        }
      } else if (!editMode && !libraryMode) releaseAll()
      if (running) handler.postDelayed(this, 40)
    }
  }
  companion object {
    val NAMES = listOf("OCT−", "OCT+", "FX", "SCL", "ENV", "LFO", "EDIT", "GLO", "HOME", "SAVE", "ARP", "SEQ", "PLAY", "REC")
    val ENCS = listOf("SELECT", "PRESETS", "ALGORITHM", "KNOB 1", "KNOB 2", "KNOB 3", "KNOB 4")
    val DEFAULTS = linkedMapOf(KeyEvent.KEYCODE_BUTTON_Y to 6, KeyEvent.KEYCODE_BUTTON_B to 7, KeyEvent.KEYCODE_BUTTON_A to 8, KeyEvent.KEYCODE_BUTTON_X to 9, KeyEvent.KEYCODE_BUTTON_L1 to 2, KeyEvent.KEYCODE_BUTTON_R1 to 3, KeyEvent.KEYCODE_BUTTON_START to 12)
    val DPAD = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
    // Ten ascending pitches; preserve the original pitch set and octave range.
    val NOTES = linkedMapOf(
      KeyEvent.KEYCODE_BUTTON_L1 to 0,
      KeyEvent.KEYCODE_DPAD_UP to 2,
      KeyEvent.KEYCODE_DPAD_LEFT to 4,
      KeyEvent.KEYCODE_DPAD_DOWN to 5,
      KeyEvent.KEYCODE_DPAD_RIGHT to 7,
      KeyEvent.KEYCODE_BUTTON_X to 9,
      KeyEvent.KEYCODE_BUTTON_A to 11,
      KeyEvent.KEYCODE_BUTTON_B to 12,
      KeyEvent.KEYCODE_BUTTON_Y to 13,
      KeyEvent.KEYCODE_BUTTON_R1 to 14,
    )
    val HANDLED = DEFAULTS.keys + DPAD + setOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_BACK)
    val BUTTONS = listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_START)
    val AXIS_NAMES = listOf("L↔", "L↕", "R↔", "R↕")
    val ACTIONS = linkedMapOf(-1 to "Aus").apply {
      NAMES.forEachIndexed { i, n -> put(i,n) }
      (0..14).forEach { put(14+it, "Note +$it") }
      put(100,"Oktave −"); put(101,"Oktave +"); put(102,"HOLD")
      ENCS.forEachIndexed { i,n -> put(110+i*2,"$n −"); put(111+i*2,"$n +") }
    }
    fun defaults(play: Boolean): Map<Int,Int> = if (play) BUTTONS.zip(listOf(14,16,17,19,21,22,24,26,102,13,100,101,12)).toMap() else BUTTONS.zip(listOf(111,110,110,111,6,8,2,8,112,113,114,115,12)).toMap()
    val EXTENDED = NOTES.mapValues { 14+it.value } + mapOf(KeyEvent.KEYCODE_BUTTON_L2 to 100, KeyEvent.KEYCODE_BUTTON_R2 to 101, KeyEvent.KEYCODE_BUTTON_START to 12)
    fun name(code: Int) = when(code) { KeyEvent.KEYCODE_DPAD_UP -> "↑"; KeyEvent.KEYCODE_DPAD_LEFT -> "←"; KeyEvent.KEYCODE_DPAD_DOWN -> "↓"; KeyEvent.KEYCODE_DPAD_RIGHT -> "→"; else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_BUTTON_") }
  }
}
