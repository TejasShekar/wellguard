package com.wellguard.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockoutSafetyTest {

  private val minute = 60_000L
  private val hour = 60 * minute
  private val now = 1_800_000_000_000L

  private fun schedule(start: Int, end: Int) =
    ZenSchedule(start, end, emptyList(), listOf("phone"), allowBrowser = false, isActive = true)

  @Test
  fun sameStartAndEndIsAFullDayAndGetsCut() {
    val allDay = schedule(990, 990)
    assertEquals(1440, allDay.lengthMinutes)
    assertTrue(allDay.isTooLong)
    val saved = ZenSchedule.fromJson(allDay.toJson())
    assertEquals(ZenSchedule.MAX_LENGTH_MINUTES, saved.lengthMinutes)
    // 4:30 PM + 16 h = 8:30 AM: outside the window at 9 AM.
    assertEquals(510, saved.endMinuteOfDay)
  }

  @Test
  fun normalNightsAreNotChanged() {
    val night = schedule(23 * 60, 9 * 60)
    assertEquals(600, night.lengthMinutes)
    assertEquals(night, ZenSchedule.fromJson(night.toJson()))
    val longest = schedule(0, ZenSchedule.MAX_LENGTH_MINUTES)
    assertFalse(longest.isTooLong)
    assertTrue(schedule(0, ZenSchedule.MAX_LENGTH_MINUTES + 1).isTooLong)
  }

  @Test
  fun undoWorksForTenMinutesOfTheSameBoot() {
    val save = FirstSave(bootCount = 5, elapsedMs = hour)
    assertEquals(10 * minute, save.undoLeftMs(5, hour))
    assertEquals(minute, save.undoLeftMs(5, hour + 9 * minute))
    assertEquals(0, save.undoLeftMs(5, hour + 10 * minute))
    assertEquals(0, save.undoLeftMs(6, hour + minute))
    assertEquals(0, save.undoLeftMs(5, 0))
  }

  @Test
  fun overdueOrImpossibleEndsCountAsOver() {
    assertTrue(SuspensionPlan.isOver(now, hour, now))
    assertFalse(SuspensionPlan.isOver(now + hour, hour, now))
    assertTrue("clock was a year ahead", SuspensionPlan.isOver(now + 365 * 24 * hour, hour, now))
  }

  @Test
  fun freezeStartedWithAWrongClockIsShortened() {
    val state = CycleState("chrome", CycleState.Phase.FREEZE, now, now + 400 * hour, 10.0, 60.0)
    assertEquals(now + hour, state.fixedForClock(now).phaseEndsAt)
    val normal = state.copy(phaseEndsAt = now + hour)
    assertEquals(normal, normal.fixedForClock(now))
  }

  @Test
  fun guardMinutesHaveLimits() {
    assertTrue(CycleState.isValidWindow(0.333))
    assertTrue(CycleState.isValidWindow(1440.0))
    listOf(null, 0.0, -1.0, 1441.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
      assertFalse("$it", CycleState.isValidWindow(it))
    }
  }

  @Test
  fun oldZenStateWithoutTestFlagIsARealSession() {
    val old = ZenState.fromJson("""{"sessionStartedAt":1,"sessionEndsAt":2,"suspendedByZen":["a"]}""")
    assertFalse(old.isTest)
    assertTrue(ZenState.fromJson(old.copy(isTest = true).toJson()).isTest)
  }
}
