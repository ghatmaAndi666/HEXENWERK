package com.criapix.fm1droid

import org.junit.Assert.*
import org.junit.Test

class StickRepeatTest {
  @Test fun deadZoneAndSpeed() {
    fun count(v: Float): Int { val r = StickRepeat(); return (1..25).sumOf { r.step(v, .04f) } }
    assertEquals(0, count(.15f))
    assertTrue(count(1f) >= 19)
    assertTrue(count(.5f) in 2..10)
    assertEquals(-count(1f), count(-1f))
  }
  @Test fun neutralClearsFraction() {
    val r = StickRepeat()
    r.step(1f, .04f); r.step(0f, .04f)
    assertEquals(0, r.step(1f, .04f))
  }
}
