package com.wellguard.services

import com.wellguard.data.AppEvent
import com.wellguard.data.UsageStatsRepository

/** The newest counts, for the UI and notifications. Null while usage access is missing. */
object OpenCounts {
  @Volatile
  var latest: Map<String, Int>? = emptyMap()
}

/** Counts how often guarded apps were opened, from Android's own usage events. */
class OpenCounter(private val usage: UsageStatsRepository) {

  private var guards: List<CycleState> = emptyList()
  private var counts: Map<String, Int> = emptyMap()
  private var lookedAt = 0L
  private var countedAt = 0L

  /**
   * Opens per app, or null without usage access. Called every few seconds, so it
   * first looks only at what is new, and reads the whole time window again only
   * if a guarded app was opened, or once a minute because old opens expire.
   */
  fun look(watching: List<CycleState>, now: Long): Map<String, Int>? {
    if (!usage.hasUsageStatsPermission()) {
      guards = emptyList()
      return null
    }
    val packages = watching.map { it.packageName }.toSet()
    val stale = watching != guards || now < lookedAt || now - countedAt >= RECOUNT_MS ||
      usage.appEvents(lookedAt - OVERLAP_MS, now).any { it.opened && it.packageName in packages }
    lookedAt = now
    if (stale) {
      val from = watching.minOf { it.countsOpensSince(now) } - SAME_VISIT_MS
      val events = usage.appEvents(from, now).groupBy { it.packageName }
      counts = watching.associate {
        it.packageName to visits(events[it.packageName].orEmpty(), it.countsOpensSince(now))
      }
      guards = watching
      countedAt = now
    }
    return counts
  }

  companion object {
    /** Coming back this soon is the same visit: a quick look at a message, or a switch between two apps. */
    const val SAME_VISIT_MS = 30_000L
    private const val RECOUNT_MS = 60_000L
    private const val OVERLAP_MS = 5_000L

    /**
     * Visits that began at or after [since]. [events] are of one app, oldest first.
     * Moving between screens inside an app also closes one and opens another, so
     * only a longer pause before an open makes it a new visit.
     */
    fun visits(events: List<AppEvent>, since: Long): Int {
      var visits = 0
      var last: AppEvent? = null
      for (event in events) {
        val before = last
        val newVisit = event.opened &&
          (before == null || (!before.opened && event.time - before.time > SAME_VISIT_MS))
        if (newVisit && event.time >= since) visits++
        last = event
      }
      return visits
    }
  }
}
