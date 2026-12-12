package com.criapix.fm1droid

import org.junit.Assert.*
import org.junit.Test

class PerformanceProfileTest {
  @Test fun turboUsesFullVirtualClockAndReducedGraphics() {
    assertEquals(240, PerformanceProfile.TURBO.mhz)
    assertEquals(15, PerformanceProfile.TURBO.fps)
  }
  @Test fun displayRateLimitsRedraws() {
    assertTrue(DisplayRate.ready(0, 1000000, 30))
    assertFalse(DisplayRate.ready(1000000, 17000000, 30))
    assertTrue(DisplayRate.ready(1000000, 34333333, 30))
    assertFalse(DisplayRate.ready(1000000, 34333333, 15))
    assertTrue(DisplayRate.ready(1000000, 67666667, 15))
  }
}
