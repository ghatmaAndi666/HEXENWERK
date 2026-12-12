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
  var keyboard by mutableStateOf(false)
    private set
  var selected by mutableStateOf(3)
    private set
  var octave by mutableStateOf(0)
    private set
  var learning by mutableStateOf<Int?>(null)
    private set
  var mapping by mutableStateOf(readMap())
    private set
  var editMode = false
  var openLibrary: () -> Unit = {}
  var openMapping: () -> Unit = {}
  var libraryMode = false
  var libraryMove: (Int) -> Unit = {}
  var libraryFilter: (Int) -> Unit = {}
  var libraryTab: (Int) -> Unit = {}
  var libraryAccept: () -> Unit = {}
  var libraryBack: () -> Unit = {}

  private fun readMap() = DEFAULTS.mapValues { (code, target) -> prefs.getInt("key_$code", target).coerceIn(-1, 13) }
  fun bind(code: Int, id: Int) {
    releaseAll()
    mapping = mapping + (code to id)
    prefs.edit().putInt("key_$code", id).apply()
    learning = null
  }
  fun learn(id: Int) { releaseAll(); learning = id }
  fun cancelLearn() { learning = null }
  fun reset() { releaseAll(); prefs.edit().clear().apply(); mapping = DEFAULTS; learning = null }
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
    if (editMode) {
      if (code in DEFAULTS) learning?.let { bind(code, it) }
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
      KeyEvent.KEYCODE_BUTTON_SELECT -> { releaseAll(); keyboard = !keyboard; return }
      KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_MODE -> { releaseAll(); openLibrary(); return }
      KeyEvent.KEYCODE_BUTTON_THUMBR -> { releaseAll(); openMapping(); return }
    }
    if (!ready()) return
    when (code) {
      KeyEvent.KEYCODE_BUTTON_L2 -> { if (keyboard) octave = (octave - 1).coerceAtLeast(0) else changeSelected(-1); return }
      KeyEvent.KEYCODE_BUTTON_R2 -> { if (keyboard) octave = (octave + 1).coerceAtMost(1) else changeSelected(1); return }
    }
    if (!keyboard && code in DPAD) {
      when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT -> changeSelected(-1)
        KeyEvent.KEYCODE_DPAD_RIGHT -> changeSelected(1)
        KeyEvent.KEYCODE_DPAD_UP -> Native.enc(selected, 1)
        KeyEvent.KEYCODE_DPAD_DOWN -> Native.enc(selected, -1)
      }
      return
    }
    val target = if (keyboard && code in NOTES) 14 + NOTES.getValue(code) + octave * 12 else mapping[code] ?: -1
    if (target !in 0..40) return
    if (target !in held.values) Native.key(target, true, 100)
    held[pair] = target
  }
  private fun up(device: Int, code: Int) {
    val pair = device to code
    down.remove(pair)
    held.remove(pair)?.let { if (it !in held.values) Native.key(it, false, 0) }
  }
  private fun changeSelected(delta: Int) { selected = (selected + delta + 7) % 7; repeat.forEach { it.clear() } }
  fun releaseAll() {
    held.values.toSet().forEach { Native.key(it, false, 0) }
    held.clear(); down.clear(); axes.fill(0f); repeat.forEach { it.clear() }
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
    axes[0] = -axis(MotionEvent.AXIS_Y); axes[1] = axis(MotionEvent.AXIS_X)
    axes[2] = -axis(if (has(MotionEvent.AXIS_RY)) MotionEvent.AXIS_RY else MotionEvent.AXIS_RZ)
    axes[3] = axis(if (has(MotionEvent.AXIS_RX)) MotionEvent.AXIS_RX else MotionEvent.AXIS_Z)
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
          if (n != 0) Native.enc((selected + i) % 7, n)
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
    fun name(code: Int) = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_BUTTON_")
  }
}
