package com.wellguard.services

import android.content.Context
import android.util.Log

/**
 * Last way out if WellGuard is broken. Android keeps apps suspended even when our
 * app crashes every time it starts, so this runs first in every new process and
 * frees apps whose time is over. Keep it small, and keep it independent of the
 * service, the UI and [com.wellguard.AppContainer]: those may be what crashes.
 *
 * It only releases apps. The records stay, so the service can finish the job.
 */
object LockoutFailsafe {

  private const val TAG = "WellGuardFailsafe"

  /** Returns true if something was overdue, which means the service should resume. */
  fun run(context: Context): Boolean = runCatching {
    val now = System.currentTimeMillis()
    val zenStore = ZenStateStore(context)
    val zen = zenStore.load()
    val cycles = CycleStateStore(context).allActive().filter { it.phase == CycleState.Phase.FREEZE }

    val zenOver = zenStore.isActive() && (zen == null || SuspensionPlan.isOver(zen.sessionEndsAt, MAX_ZEN_MS, now))
    val (over, running) = cycles.partition { SuspensionPlan.isOver(it.phaseEndsAt, it.freezeMs, now) }
    if (!zenOver && over.isEmpty()) return@runCatching false

    val suspender = PackageSuspender(context)
    val known = zen?.suspendedByZen.orEmpty() + over.map { it.packageName }
    val free = SuspensionPlan.orphans(
      suspended = known.toSet() + suspender.launchablePackages().filter(suspender::isSuspended),
      frozenByCycles = running.map { it.packageName }.toSet(),
      heldByZen = if (zenOver) emptySet() else zen?.suspendedByZen?.toSet().orEmpty(),
    )
    val refused = suspender.setSuspended(free, false)
    Log.w(TAG, "overdue: zen=$zenOver guards=${over.size}; freed=${free.size - refused.size} refused=${refused.size}")
    true
  }.getOrElse {
    Log.e(TAG, "failsafe failed", it)
    false
  }

  /** Two hours extra, because a session can cross a daylight saving change. */
  private const val MAX_ZEN_MS = (ZenSchedule.MAX_LENGTH_MINUTES + 120) * 60_000L
}
