package com.wellguard.services

import com.wellguard.data.AppConfig
import com.wellguard.data.AppEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCounterTest {

  private val second = 1_000L
  private val minute = 60 * second

  /** "+10" opens at second 10, "-15" leaves at second 15. */
  private fun visits(vararg events: Int, since: Int = 0): Int =
    OpenCounter.visits(
      events.map { AppEvent("chat", Math.abs(it) * second, opened = it > 0) },
      since * second,
    )

  @Test
  fun eachReturnAfterALongerPauseIsAVisit() {
    assertEquals(0, visits())
    assertEquals(1, visits(10))
    assertEquals(3, visits(10, -20, 100, -110, 200, -210))
  }

  @Test
  fun comingBackWithin30SecondsIsTheSameVisit() {
    assertEquals(1, visits(10, -20, 50, -60, 80))
    assertEquals(2, visits(10, -20, 51))
  }

  @Test
  fun movingBetweenScreensInsideTheAppIsOneVisit() {
    // The new screen opens before, or just after, the old one closes.
    assertEquals(1, visits(10, 100, -101, -200, 201, -400, 400))
  }

  @Test
  fun visitsThatBeganEarlierDoNotCount() {
    assertEquals(0, visits(10, -20, 40, since = 30))
    assertEquals(1, visits(10, -20, 100, since = 30))
    assertEquals("only the end of an older visit", 0, visits(-35, 40, since = 30))
  }

  private val guard = CycleState("chat", CycleState.Phase.USE, 0, 0, 60.0, 30.0, openLimit = 5)

  @Test
  fun countingHasNoEndTimeButAFreezeHas() {
    val now = 500 * minute
    val watching = guard.entering(CycleState.Phase.USE, now)
    assertTrue(watching.isWatching)
    assertEquals(now, watching.countsOpensSince(now + 10 * minute))
    assertEquals(now + 40 * minute, watching.countsOpensSince(now + 100 * minute))
    assertEquals(watching, watching.fixedForClock(now + 1000 * minute))
    assertEquals("clock moved back", now - minute, watching.fixedForClock(now - minute).phaseStartedAt)

    val frozen = watching.entering(CycleState.Phase.FREEZE, now)
    assertFalse(frozen.isWatching)
    assertEquals(now + 30 * minute, frozen.phaseEndsAt)
  }

  @Test
  fun timerGuardsWorkAsBefore() {
    val timer = guard.copy(openLimit = 0)
    assertFalse(timer.isWatching)
    assertEquals(60 * minute, timer.entering(CycleState.Phase.USE, 0).phaseEndsAt)
  }

  @Test
  fun oldRecordsAreTimerGuards() {
    assertEquals(guard, CycleState.fromJson(guard.toJson()))
    val oldCycle = JSONObject(guard.toJson()).apply { remove("openLimit") }.toString()
    assertEquals(0, CycleState.fromJson(oldCycle).openLimit)
    val config = AppConfig("chat", "Chat", 60.0, 30.0, 1, 2, openLimit = 5)
    assertEquals(config, AppConfig.fromJsonObject(config.toJsonObject()))
    assertEquals(0, AppConfig.fromJsonObject(config.toJsonObject().apply { remove("openLimit") }).openLimit)
  }
}
