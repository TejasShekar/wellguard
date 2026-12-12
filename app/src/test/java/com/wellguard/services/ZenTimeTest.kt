package com.wellguard.services

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZenTimeTest {

  private fun at(dayOffset: Int, hour: Int, minute: Int): Long {
    val cal = Calendar.getInstance().apply {
      set(2024, Calendar.JANUARY, 1, hour, minute, 0)
      set(Calendar.MILLISECOND, 0)
      add(Calendar.DAY_OF_YEAR, dayOffset)
    }
    return cal.timeInMillis
  }

  private fun schedule(
    start: Int,
    end: Int,
    days: List<Int> = emptyList(),
    active: Boolean = true,
  ): ZenSchedule = ZenSchedule(
    startMinuteOfDay = start,
    endMinuteOfDay = end,
    daysOfWeek = days,
    allowedPackages = listOf("com.example"),
    allowBrowser = false,
    isActive = active,
  )

  @Test
  fun nonWrappingWindowBounds() {
    val s = schedule(9 * 60, 17 * 60)
    assertTrue(ZenTime.isWithinWindow(s, at(0, 10, 0)))
    assertTrue(ZenTime.isWithinWindow(s, at(0, 9, 0)))
    assertFalse(ZenTime.isWithinWindow(s, at(0, 8, 59)))
    assertFalse(ZenTime.isWithinWindow(s, at(0, 17, 0)))
    assertFalse(ZenTime.isWithinWindow(s, at(0, 18, 0)))
  }

  @Test
  fun inactiveScheduleNeverWithinWindow() {
    val s = schedule(9 * 60, 17 * 60, active = false)
    assertFalse(ZenTime.isWithinWindow(s, at(0, 10, 0)))
  }

  @Test
  fun wrappingWindowSpansMidnight() {
    val s = schedule(23 * 60, 9 * 60)
    assertTrue(ZenTime.isWithinWindow(s, at(0, 23, 30)))
    assertTrue(ZenTime.isWithinWindow(s, at(1, 0, 30)))
    assertTrue(ZenTime.isWithinWindow(s, at(1, 8, 59)))
    assertFalse(ZenTime.isWithinWindow(s, at(1, 9, 0)))
    assertFalse(ZenTime.isWithinWindow(s, at(0, 12, 0)))
  }

  @Test
  fun wrappingWindowUsesStartDayForDayOfWeek() {
    val s = schedule(23 * 60, 9 * 60, days = listOf(1))
    assertTrue(ZenTime.isWithinWindow(s, at(0, 23, 30)))
    assertTrue(ZenTime.isWithinWindow(s, at(1, 1, 0)))
    assertFalse(ZenTime.isWithinWindow(s, at(2, 1, 0)))
    assertFalse(ZenTime.isWithinWindow(s, at(1, 23, 30)))
  }

  @Test
  fun nonWrappingWindowRespectsDaysOfWeek() {
    val s = schedule(9 * 60, 17 * 60, days = listOf(2))
    assertFalse(ZenTime.isWithinWindow(s, at(0, 10, 0)))
    assertTrue(ZenTime.isWithinWindow(s, at(1, 10, 0)))
  }

  @Test
  fun nextStartIsTodayWhenStartStillAhead() {
    val s = schedule(9 * 60, 17 * 60)
    assertEquals(at(0, 9, 0), ZenTime.nextStartMillis(s, at(0, 8, 0)))
  }

  @Test
  fun nextStartRollsToTomorrowWhenStartPassed() {
    val s = schedule(9 * 60, 17 * 60)
    assertEquals(at(1, 9, 0), ZenTime.nextStartMillis(s, at(0, 10, 0)))
  }

  @Test
  fun nextStartSkipsDisallowedDays() {
    val s = schedule(9 * 60, 17 * 60, days = listOf(2))
    assertEquals(at(1, 9, 0), ZenTime.nextStartMillis(s, at(0, 10, 0)))
  }

  @Test
  fun sessionEndForNonWrappingWindowIsToday() {
    val s = schedule(9 * 60, 17 * 60)
    assertEquals(at(0, 17, 0), ZenTime.sessionEndMillis(s, at(0, 10, 0)))
  }

  @Test
  fun sessionEndForWrappingWindowIsTomorrowMorning() {
    val s = schedule(23 * 60, 9 * 60)
    assertEquals(at(1, 9, 0), ZenTime.sessionEndMillis(s, at(0, 23, 30)))
  }

  @Test
  fun wrapsMidnightProperty() {
    assertTrue(schedule(23 * 60, 9 * 60).wrapsMidnight)
    assertFalse(schedule(9 * 60, 17 * 60).wrapsMidnight)
  }
}
