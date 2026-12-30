package com.wellguard.services

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusTextTest {

  private val minute = 60_000L
  private val day = 24 * 60 * minute

  /** Tue 29 Dec 2026, 4:37 PM local time. */
  private val now = Calendar.getInstance().apply {
    clear()
    set(2026, Calendar.DECEMBER, 29, 16, 37)
  }.timeInMillis

  private val names = mapOf("chrome" to "Chrome", "mail" to "Mail")
  private val text = StatusText(ClockText(is24Hour = false), { names[it] ?: it }, { if (it == "p2") "Work" else null })

  private val schedule = ZenSchedule(
    startMinuteOfDay = 16 * 60 + 30,
    endMinuteOfDay = 17 * 60,
    daysOfWeek = emptyList(),
    allowedPackages = listOf("phone"),
    allowBrowser = false,
    isActive = true,
  )

  private fun cycle(pkg: String, phase: CycleState.Phase, minutesLeft: Int) =
    CycleState(pkg, phase, now, now + minutesLeft * minute, 10.0, 60.0)

  private fun status(
    zenEndsInMinutes: Int? = null,
    zenHeld: Set<String> = emptySet(),
    schedule: ZenSchedule? = null,
    cycles: List<CycleState> = emptyList(),
    notFrozen: Set<String> = emptySet(),
  ) = Status(
    now = now,
    zenOn = zenEndsInMinutes != null,
    zenEndsAt = zenEndsInMinutes?.let { now + it * minute },
    zenHeld = zenHeld,
    schedule = schedule,
    cycles = cycles,
    notFrozen = notFrozen,
  )

  private fun change(type: PendingChange.Type, pkg: String? = null, payload: String? = null) =
    PendingChange("id", type, pkg, payload, now, now + 7 * day)

  @Test
  fun zenOnSaysUntilWhen() {
    val s = status(zenEndsInMinutes = 23, zenHeld = setOf("chrome", "mail"), schedule = schedule)
    assertEquals("Zen is on until 5:00 PM", text.title(s))
    assertEquals(listOf("2 apps are frozen by Zen."), text.details(s))
    assertEquals("WellGuard froze this app. Zen is on until 5:00 PM.", text.blocked(s))
  }

  @Test
  fun nothingFrozenSaysWhatIsNext() {
    assertEquals("Nothing is frozen now", text.title(status()))
    assertEquals(listOf("Zen has no schedule."), text.details(status()))
    assertEquals("Zen starts tomorrow 4:30 PM.", text.nextZen(status(schedule = schedule)))
    assertEquals("The Zen schedule is turned off.", text.nextZen(status(schedule = schedule.copy(isActive = false))))
  }

  @Test
  fun guardsThatCountOpensShowTheCount() {
    val guard = cycle("chrome", CycleState.Phase.USE, 0).copy(useWindowMinutes = 60.0, freezeWindowMinutes = 30.0, openLimit = 5)
    val s = status(cycles = listOf(guard)).copy(opens = mapOf("chrome" to 2))
    assertEquals("open, opened 2 of 5 times in 1 h", text.guardState(guard, s))
    assertTrue("usage access" in text.guardState(guard, s.copy(opens = null)))
    assertEquals("frozen until 5:07 PM", text.guardState(guard.entering(CycleState.Phase.FREEZE, now), s))
    assertEquals("You can open it 5 times in 1 h. One more open freezes it for 30 min.", text.rule(5, 60.0, 30.0))
    assertEquals("Use 10 min, then frozen 1 h, again and again.", text.rule(0, 10.0, 60.0))
  }

  @Test
  fun guardsShowNamesAndTimes() {
    val s = status(
      cycles = listOf(cycle("chrome", CycleState.Phase.FREEZE, 30), cycle("mail", CycleState.Phase.USE, 5)),
    )
    assertEquals("Chrome is frozen until 5:07 PM", text.title(s))
    assertEquals(
      listOf("Mail: open, freezes 4:42 PM.", "Chrome: frozen until 5:07 PM.", "Zen has no schedule."),
      text.details(s),
    )
    assertEquals("WellGuard froze this app. It opens again at 5:07 PM.", text.blocked(s))
  }

  @Test
  fun appHeldByZenAndGuardShowsTheLaterEnd() {
    val short = cycle("chrome", CycleState.Phase.FREEZE, 10)
    val long = cycle("chrome", CycleState.Phase.FREEZE, 60)
    val s = status(zenEndsInMinutes = 23, zenHeld = setOf("chrome"))
    assertEquals("frozen by Zen until 5:00 PM", text.guardState(short, s))
    assertEquals("frozen until 5:37 PM", text.guardState(long, s))
  }

  @Test
  fun refusedFreezeIsNeverCalledFrozen() {
    val s = status(cycles = listOf(cycle("chrome", CycleState.Phase.FREEZE, 30)), notFrozen = setOf("chrome"))
    assertEquals("An app could not be frozen", text.title(s))
    assertEquals("Chrome: could not be frozen.", text.details(s).first())
    assertEquals(0, s.frozenCount)
  }

  @Test
  fun blockedMessageDoesNotGuessBetweenApps() {
    val two = listOf(cycle("chrome", CycleState.Phase.FREEZE, 30), cycle("mail", CycleState.Phase.FREEZE, 5))
    val message = text.blocked(status(cycles = two))
    assertEquals("WellGuard froze this app. Open WellGuard to see when it opens again.", message)
    assertTrue(message.length <= 200)
  }

  @Test
  fun windowNamesDaysAndNextDay() {
    assertEquals("Every day, 4:30 PM – 5:00 PM", text.window(schedule))
    val night = schedule.copy(startMinuteOfDay = 23 * 60, endMinuteOfDay = 9 * 60, daysOfWeek = listOf(5, 1))
    assertEquals("Mon, Fri, 11:00 PM – 9:00 AM the next day", text.window(night))
  }

  @Test
  fun timesFollowTheClockStyleAndTheDay() {
    val clock = ClockText(is24Hour = true)
    assertEquals("17:00", clock.at(now + 23 * minute, now))
    assertEquals("Thu 16:37", clock.at(now + 2 * day, now))
    assertEquals("5 Jan, 16:37", clock.at(now + 7 * day, now))
    assertEquals("04:00", clock.minuteOfDay(240))
  }

  @Test
  fun durations() {
    assertEquals("less than 1 min", ClockText.duration(59_000))
    assertEquals("23 min", ClockText.duration(23 * minute))
    assertEquals("2 h", ClockText.duration(120 * minute))
    assertEquals("25 h 5 min", ClockText.duration(25 * 60 * minute + 5 * minute))
    assertEquals("7 days", ClockText.duration(7 * day - minute))
  }

  @Test
  fun changesAreNamed() {
    assertEquals("Remove WellGuard", text.describe(change(PendingChange.Type.REMOVE_APP)))
    assertEquals("Remove the Chrome guard", text.describe(change(PendingChange.Type.REMOVE_GUARD, pkg = "chrome")))
    assertEquals("Delete Zen profile \"Work\"", text.describe(change(PendingChange.Type.DELETE_PROFILE, payload = "p2")))
    assertEquals("Switch to Zen profile", text.describe(change(PendingChange.Type.SWITCH_PROFILE, payload = "gone")))
    assertEquals(
      "Change Zen profile \"Default\"",
      text.describe(change(PendingChange.Type.SAVE_ZEN, payload = schedule.toJson())),
    )
    assertEquals("Change Zen profile", text.describe(change(PendingChange.Type.SAVE_ZEN, payload = "{damaged")))
  }

  @Test
  fun changesToDifferentProfilesDoNotReplaceEachOther() {
    val deleteA = change(PendingChange.Type.DELETE_PROFILE, payload = "a")
    assertTrue(deleteA.replaces(deleteA.copy(id = "older")))
    assertFalse(deleteA.replaces(change(PendingChange.Type.DELETE_PROFILE, payload = "b")))
    assertFalse(
      change(PendingChange.Type.SAVE_ZEN, payload = schedule.toJson())
        .replaces(change(PendingChange.Type.SAVE_ZEN, payload = schedule.copy(id = "b").toJson())),
    )
    assertTrue(
      change(PendingChange.Type.SWITCH_PROFILE, payload = "a")
        .replaces(change(PendingChange.Type.SWITCH_PROFILE, payload = "b")),
    )
    assertFalse(
      change(PendingChange.Type.STOP_CYCLE, pkg = "chrome")
        .replaces(change(PendingChange.Type.STOP_CYCLE, pkg = "mail")),
    )
  }
}
