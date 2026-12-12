package com.criapix.fm1droid

import kotlin.math.abs
import kotlin.math.sign

/** Pure repeat accumulator: 2–20 encoder detents/sec outside the dead zone. */
class StickRepeat {
  private var fraction = 0f
  fun clear() { fraction = 0f }
  fun step(value: Float, seconds: Float): Int {
    val a = abs(value.coerceIn(-1f, 1f))
    if (a <= 0.22f) { clear(); return 0 }
    if (fraction * value < 0f) clear()
    val t = (a - 0.22f) / 0.78f
    fraction += sign(value) * (2f + 18f * t * t) * seconds.coerceIn(0f, 0.1f)
    val n = fraction.toInt()
    fraction -= n
    return n
  }
}
