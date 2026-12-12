package com.criapix.fm1droid

enum class PerformanceProfile(val mhz: Int, val fps: Int) {
  ECO(100, 15), BALANCED(160, 30), TURBO(240, 15)
}

object DisplayRate {
  fun ready(last: Long, now: Long, fps: Int): Boolean =
    last == 0L || now - last >= 1_000_000_000L / fps.coerceIn(15, 60) - 1_000_000L
}
