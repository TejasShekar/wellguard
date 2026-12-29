package com.wellguard.services

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log

/**
 * Enforces Zen mode: during a window, suspend EVERYTHING except the allowlist
 * (the inverse of the cycle engine's block-a-named-set). Pure enforcement — no
 * scheduling here; the foreground service drives engage()/disengage() via alarms.
 *
 * DPM refuses to suspend system-critical packages and reports them back, so an
 * over-aggressive allowlist cannot brick the phone.
 */
class ZenController(private val context: Context) {

  private val pm: PackageManager get() = context.packageManager
  private val suspender by lazy { PackageSuspender(context) }
  private val stateStore by lazy { ZenStateStore(context) }
  private val cycleStore by lazy { CycleStateStore(context) }

  fun isActive(): Boolean = stateStore.isActive()

  /** Apps the live session holds suspended; empty when Zen is off. */
  fun heldPackages(): Set<String> = stateStore.load()?.suspendedByZen?.toSet().orEmpty()

  fun sessionEndsAt(): Long? = stateStore.load()?.sessionEndsAt

  fun isTest(): Boolean = stateStore.load()?.isTest == true

  /**
   * Engage Zen: suspend all launchable packages outside the allowlist, and
   * release apps an earlier engage held that are allowed now. Records exactly
   * what Zen holds; if DPM refused everything, no session is recorded, so nothing
   * claims Zen is on.
   */
  fun engage(schedule: ZenSchedule, sessionEndsAt: Long, isTest: Boolean = false) {
    val allow = HashSet(schedule.allowedPackages)
    allow.addAll(suspender.neverSuspended())
    if (schedule.allowBrowser) resolveDefaultBrowser()?.let { allow.add(it) }

    val plan = SuspensionPlan.zenEngage(
      launchable = suspender.launchablePackages(),
      allowed = allow,
      previouslyHeld = heldPackages(),
      frozenByCycles = cycleStore.frozenPackages(),
    )
    if (plan.suspend.isEmpty()) {
      Log.w(TAG, "engage: nothing to suspend (allowlist covers everything?)")
    }

    val refused = suspender.setSuspended(plan.suspend, true)
    val stuck = suspender.setSuspended(plan.release, false)
    val held = plan.heldAfter(refused, stuck)
    if (held.isEmpty() && plan.suspend.isNotEmpty()) {
      Log.e(TAG, "Zen could not engage: all ${plan.suspend.size} suspensions refused")
      stateStore.clear()
      return
    }

    stateStore.save(
      ZenState(
        sessionStartedAt = System.currentTimeMillis(),
        sessionEndsAt = sessionEndsAt,
        suspendedByZen = held.toList(),
        isTest = isTest,
      )
    )
    Log.i(TAG, "Zen engaged: suspended=${held.size} failed=${refused.size} released=${plan.release.size - stuck.size} endsAt=$sessionEndsAt")
  }

  /**
   * Disengage Zen: release every app except those whose cycle is mid-FREEZE.
   * Also works when the saved state is damaged, because the system is asked
   * which apps are suspended.
   */
  fun disengage() {
    release(recorded = heldPackages(), stillHeld = emptySet())
    stateStore.clear()
    Log.i(TAG, "Zen disengaged")
  }

  /**
   * Release suspended apps that neither Zen nor a cycle owns any more, such as
   * after a failed unsuspend or a damaged record. Safe to call at any time.
   */
  fun releaseOrphans() = release(recorded = emptySet(), stillHeld = heldPackages())

  private fun release(recorded: Set<String>, stillHeld: Set<String>) {
    val suspended = recorded + suspender.launchablePackages().filter(suspender::isSuspended)
    val orphans = SuspensionPlan.orphans(suspended, cycleStore.frozenPackages(), stillHeld)
    if (orphans.isEmpty()) return
    val refused = suspender.setSuspended(orphans, false)
    Log.i(TAG, "released=${orphans.size - refused.size} refused=${refused.size}")
  }

  fun resolveDefaultBrowser(): String? {
    val browse = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))
    val info = pm.resolveActivity(browse, PackageManager.MATCH_DEFAULT_ONLY)
    val pkg = info?.activityInfo?.packageName
    return if (pkg == null || pkg == "android") null else pkg
  }

  private companion object {
    const val TAG = "WellGuardZen"
  }
}
