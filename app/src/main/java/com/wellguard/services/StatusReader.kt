package com.wellguard.services

import android.content.Context

/** Reads the current [Status] from the stores, and asks Android which freezes are real. */
class StatusReader(context: Context) {

  private val appContext = context.applicationContext
  private val cycles = CycleStateStore(appContext)
  private val schedules = ZenScheduleStore(appContext)
  private val zenState = ZenStateStore(appContext)
  private val pending = PendingChangeStore(appContext)
  private val suspender = PackageSuspender(appContext)
  private val appNames = mutableMapOf<String, String>()

  fun read(): Status {
    val active = cycles.allActive()
    val session = zenState.load()
    return Status(
      now = System.currentTimeMillis(),
      zenOn = zenState.isActive(),
      zenEndsAt = session?.sessionEndsAt,
      zenHeld = session?.suspendedByZen?.toSet().orEmpty(),
      schedule = schedules.load(),
      cycles = active,
      notFrozen = active
        .filter { it.phase == CycleState.Phase.FREEZE && !suspender.isSuspended(it.packageName) }
        .map { it.packageName }
        .toSet(),
      zenIsTest = session?.isTest == true,
      undoLeftMs = schedules.undoLeftMs(),
      opens = OpenCounts.latest,
    )
  }

  /** Built per use, because the user can change the 12/24-hour setting at any time. */
  fun text() = StatusText(ClockText.of(appContext), ::appName, ::profileName)

  @Synchronized
  fun appName(packageName: String): String = appNames.getOrPut(packageName) {
    runCatching {
      val pm = appContext.packageManager
      pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)
  }

  /** Also finds a profile that is itself still waiting to be created. */
  private fun profileName(id: String): String? =
    schedules.loadById(id)?.name
      ?: pending.all()
        .filter { it.type == PendingChange.Type.CREATE_PROFILE }
        .firstNotNullOfOrNull { it.profileFromPayload?.takeIf { p -> p.id == id }?.name }
}
