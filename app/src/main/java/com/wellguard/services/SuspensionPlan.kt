package com.wellguard.services

/**
 * Pure decisions about which apps must be suspended. No Android calls, so every
 * rule here is unit-tested.
 *
 * Two owners can want an app suspended: its cycle (phase FREEZE) and the live
 * Zen session. An app is released only when NEITHER owner wants it.
 */
object SuspensionPlan {

  fun shouldSuspend(
    packageName: String,
    frozenByCycles: Set<String>,
    heldByZen: Set<String>,
  ): Boolean = packageName in frozenByCycles || packageName in heldByZen

  /** What (re-)engaging Zen has to change, given what an earlier engage already holds. */
  data class ZenEngage(
    val suspend: Set<String>,
    val release: Set<String>,
    private val previouslyHeld: Set<String>,
  ) {
    /**
     * What Zen really holds afterwards. A refused app counts only if Zen already
     * held it; an app we failed to release stays recorded so disengage retries it.
     */
    fun heldAfter(refusedSuspend: Set<String>, refusedRelease: Set<String>): Set<String> =
      suspend.filterTo(LinkedHashSet()) { it !in refusedSuspend || it in previouslyHeld } +
        refusedRelease
  }

  fun zenEngage(
    launchable: Collection<String>,
    allowed: Set<String>,
    previouslyHeld: Set<String>,
    frozenByCycles: Set<String>,
  ): ZenEngage {
    val suspend = launchable.filterTo(LinkedHashSet()) { it !in allowed }
    // Held by the earlier engage but allowed now. A mid-FREEZE app passes to its cycle.
    val release = previouslyHeld - suspend - frozenByCycles
    return ZenEngage(suspend, release, previouslyHeld)
  }

  /** Suspended apps that no owner wants suspended. */
  fun orphans(
    suspended: Collection<String>,
    frozenByCycles: Set<String>,
    heldByZen: Set<String>,
  ): Set<String> =
    suspended.filterNotTo(LinkedHashSet()) { shouldSuspend(it, frozenByCycles, heldByZen) }

  /**
   * Is a session or freeze over? Also true when it ends later than it ever could,
   * which happens if the clock was wrong at the start and was corrected since.
   */
  fun isOver(endsAt: Long, maxLengthMs: Long, now: Long): Boolean =
    endsAt <= now || endsAt - now > maxLengthMs + CLOCK_SLOP_MS

  private const val CLOCK_SLOP_MS = 60_000L

  /** A test start may only lengthen Zen: it must never replace a session that ends later. */
  fun testMayStart(liveSessionEndsAt: Long?, testEndsAt: Long): Boolean =
    liveSessionEndsAt == null || liveSessionEndsAt < testEndsAt
}
