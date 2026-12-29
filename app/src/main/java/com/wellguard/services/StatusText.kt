package com.wellguard.services

/** What WellGuard is doing right now. */
data class Status(
  val now: Long,
  val zenOn: Boolean,
  /** Null when Zen is off, or on with a damaged record. */
  val zenEndsAt: Long?,
  val zenHeld: Set<String>,
  val schedule: ZenSchedule?,
  val cycles: List<CycleState>,
  /** Apps that should be frozen but, according to Android, are not. */
  val notFrozen: Set<String>,
  val zenIsTest: Boolean = false,
  /** Time left to undo the first Zen schedule, or 0. */
  val undoLeftMs: Long = 0,
  /** Opens so far, for guards that count them. Null when usage access is missing. */
  val opens: Map<String, Int>? = emptyMap(),
) {
  val frozenGuards: List<CycleState>
    get() = cycles.filter { it.phase == CycleState.Phase.FREEZE && it.packageName !in notFrozen }

  val frozenCount: Int
    get() = (zenHeld + frozenGuards.map { it.packageName }).size
}

/**
 * Turns [Status] and queued changes into words. The app, the notifications and
 * the "Can't open this app" message all use it, so they can't disagree.
 */
class StatusText(
  private val clock: ClockText,
  private val appName: (String) -> String,
  private val profileName: (String) -> String?,
) {

  fun title(s: Status): String {
    val frozen = s.frozenGuards
    return when {
      s.notFrozen.size == 1 -> "An app could not be frozen"
      s.notFrozen.isNotEmpty() -> "${s.notFrozen.size} apps could not be frozen"
      s.zenOn -> zenTitle(s)
      frozen.size == 1 ->
        "${appName(frozen[0].packageName)} is frozen until ${clock.at(frozen[0].phaseEndsAt, s.now)}"
      frozen.isNotEmpty() -> "${frozen.size} apps are frozen"
      else -> "Nothing is frozen now"
    }
  }

  fun zenTitle(s: Status): String =
    (if (s.zenIsTest) "Zen test is on" else "Zen is on") +
      (s.zenEndsAt?.let { " until ${clock.at(it, s.now)}" }.orEmpty())

  /** One fact per line, most useful first. */
  fun details(s: Status): List<String> = buildList {
    if (s.zenOn) add("${apps(s.zenHeld.size)} frozen by Zen.")
    s.cycles
      .sortedBy { if (it.isWatching) Long.MAX_VALUE else it.phaseEndsAt }
      .filter { it.packageName !in s.zenHeld || it.packageName in s.notFrozen }
      .forEach { add("${appName(it.packageName)}: ${guardState(it, s)}.") }
    if (!s.zenOn) add(nextZen(s))
  }

  fun nextZen(s: Status): String = when {
    s.schedule == null -> "Zen has no schedule."
    !s.schedule.isActive -> "The Zen schedule is turned off."
    else -> "Zen starts ${clock.at(ZenTime.nextStartMillis(s.schedule, s.now), s.now)}."
  }

  /** "frozen until 5:20 PM", "open, freezes 5:10 PM", ... */
  fun guardState(cycle: CycleState, s: Status): String {
    val pkg = cycle.packageName
    val phaseEnd = clock.at(cycle.phaseEndsAt, s.now)
    val frozenByGuard = cycle.phase == CycleState.Phase.FREEZE
    return when {
      pkg in s.notFrozen -> "could not be frozen"
      pkg in s.zenHeld && !(frozenByGuard && cycle.phaseEndsAt > (s.zenEndsAt ?: 0)) ->
        if (s.zenEndsAt != null) "frozen by Zen until ${clock.at(s.zenEndsAt, s.now)}" else "frozen by Zen"
      frozenByGuard -> "frozen until $phaseEnd"
      cycle.isWatching -> watching(cycle, s.opens)
      else -> "open, freezes $phaseEnd"
    }
  }

  private fun watching(cycle: CycleState, opens: Map<String, Int>?): String {
    if (opens == null) return "open, but opens can't be counted. Allow usage access in Android settings"
    val count = opens[cycle.packageName] ?: 0
    return "open, opened $count of ${cycle.openLimit} times in ${span(cycle.useWindowMinutes)}"
  }

  /** The rule of a guard, in one or two sentences. */
  fun rule(openLimit: Int, useMinutes: Double, freezeMinutes: Double): String =
    if (openLimit > 0) {
      "You can open it ${times(openLimit)} in ${span(useMinutes)}. One more open freezes it for ${span(freezeMinutes)}."
    } else {
      "Use ${span(useMinutes)}, then frozen ${span(freezeMinutes)}, again and again."
    }

  fun lastOpenTitle(app: String) = "$app: that was your last open"

  fun lastOpenBody(cycle: CycleState) =
    "You opened it ${times(cycle.openLimit)} in ${span(cycle.useWindowMinutes)}. One more open freezes it for ${span(cycle.freezeWindowMinutes)}."

  fun tooManyOpens(cycle: CycleState, now: Long) =
    "You opened it more than ${times(cycle.openLimit)} in ${span(cycle.useWindowMinutes)}. It opens again ${clock.at(cycle.phaseEndsAt, now)}."

  private fun times(count: Int) = if (count == 1) "1 time" else "$count times"

  /** "30 min", "1 h", and "0.5 min" for very short test guards. */
  private fun span(minutes: Double): String =
    if (minutes % 1.0 == 0.0) ClockText.duration((minutes * 60_000).toLong()) else "$minutes min"

  /** "Every day, 4:30 PM – 5:00 PM" */
  fun window(schedule: ZenSchedule): String {
    val days = schedule.daysOfWeek.distinct().sorted()
    val dayText = if (days.isEmpty() || days.size == 7) "Every day" else days.joinToString { DAYS[it] }
    val nextDay = if (schedule.wrapsMidnight) " the next day" else ""
    return "$dayText, ${clock.minuteOfDay(schedule.startMinuteOfDay)} – ${clock.minuteOfDay(schedule.endMinuteOfDay)}$nextDay"
  }

  /** Shown by Android when a frozen app is tapped. It is one text for all apps, 200 characters at most. */
  fun blocked(s: Status): String {
    val frozen = s.frozenGuards
    // Nothing is frozen, so the only thing we block is the clock.
    if (!s.zenOn && frozen.isEmpty()) return "WellGuard locks the clock while you have a rule or a waiting change."
    return "WellGuard froze this app. " + when {
      s.zenOn && s.zenEndsAt != null && frozen.isEmpty() ->
        "Zen is on until ${clock.at(s.zenEndsAt, s.now)}."
      !s.zenOn && frozen.size == 1 ->
        "It opens again at ${clock.at(frozen[0].phaseEndsAt, s.now)}."
      else -> "Open WellGuard to see when it opens again."
    }
  }

  fun describe(change: PendingChange): String {
    val app = change.packageName?.let(appName) ?: "app"
    val profile = change.profileId?.let(profileName) ?: change.profileFromPayload?.name
    val named = profile?.let { " \"$it\"" }.orEmpty()
    return when (change.type) {
      PendingChange.Type.STOP_CYCLE -> "Stop the $app guard"
      PendingChange.Type.REMOVE_GUARD -> "Remove the $app guard"
      PendingChange.Type.SAVE_ZEN -> "Change Zen profile$named"
      PendingChange.Type.CLEAR_ZEN -> "Delete all Zen profiles"
      PendingChange.Type.END_ZEN_NOW -> "End Zen, if it is on at that time"
      PendingChange.Type.CREATE_PROFILE -> "Add Zen profile$named"
      PendingChange.Type.SWITCH_PROFILE -> "Switch to Zen profile$named"
      PendingChange.Type.DELETE_PROFILE -> "Delete Zen profile$named"
      PendingChange.Type.REMOVE_APP -> "Remove WellGuard"
    }
  }

  private fun apps(count: Int) = if (count == 1) "1 app is" else "$count apps are"

  private companion object {
    val DAYS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
  }
}
