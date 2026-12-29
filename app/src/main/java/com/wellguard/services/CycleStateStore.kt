package com.wellguard.services

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

data class CycleState(
  val packageName: String,
  val phase: Phase,
  val phaseStartedAt: Long,
  val phaseEndsAt: Long,
  val useWindowMinutes: Double,
  val freezeWindowMinutes: Double,
) {
  enum class Phase { USE, FREEZE, IDLE }

  val freezeMs: Long get() = (freezeWindowMinutes * 60_000).toLong()

  /**
   * A phase can't have more time left than its full length. If it does, the clock
   * was moved back, and without this the app would stay frozen until the old date.
   */
  fun fixedForClock(now: Long): CycleState {
    val length = if (phase == Phase.FREEZE) freezeMs else (useWindowMinutes * 60_000).toLong()
    return if (phaseEndsAt - now > length) copy(phaseStartedAt = now, phaseEndsAt = now + length) else this
  }

  fun toJson(): String = JSONObject().apply {
    put("packageName", packageName)
    put("phase", phase.name)
    put("phaseStartedAt", phaseStartedAt)
    put("phaseEndsAt", phaseEndsAt)
    put("useWindowMinutes", useWindowMinutes)
    put("freezeWindowMinutes", freezeWindowMinutes)
  }.toString()

  companion object {
    /** Longest use or freeze time. More would be a typing mistake that locks an app for days. */
    const val MAX_WINDOW_MINUTES = 24 * 60.0

    fun isValidWindow(minutes: Double?): Boolean =
      minutes != null && minutes > 0 && minutes <= MAX_WINDOW_MINUTES

    fun fromJson(raw: String): CycleState {
      val obj = JSONObject(raw)
      return CycleState(
        packageName = obj.getString("packageName"),
        phase = Phase.valueOf(obj.getString("phase")),
        phaseStartedAt = obj.getLong("phaseStartedAt"),
        phaseEndsAt = obj.getLong("phaseEndsAt"),
        useWindowMinutes = obj.getDouble("useWindowMinutes"),
        freezeWindowMinutes = obj.getDouble("freezeWindowMinutes"),
      )
    }
  }
}

class CycleStateStore(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun save(state: CycleState) {
    prefs.edit().putString(key(state.packageName), state.toJson()).apply()
  }

  /** Null if there is no cycle or its record is damaged; one bad record must not crash enforcement. */
  fun load(packageName: String): CycleState? =
    prefs.getString(key(packageName), null)
      ?.let { runCatching { CycleState.fromJson(it) }.getOrNull() }

  fun clear(packageName: String) {
    prefs.edit().remove(key(packageName)).apply()
  }

  /** All cycles not in IDLE phase — used by BootReceiver to resume. */
  fun allActive(): List<CycleState> =
    prefs.all.entries
      .filter { it.key.startsWith(KEY_PREFIX) && it.value is String }
      .mapNotNull { runCatching { CycleState.fromJson(it.value as String) }.getOrNull() }
      .filter { it.phase != CycleState.Phase.IDLE }

  /** Apps whose cycle wants them suspended right now. */
  fun frozenPackages(): Set<String> =
    allActive().filter { it.phase == CycleState.Phase.FREEZE }.map { it.packageName }.toSet()

  fun addChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.registerOnSharedPreferenceChangeListener(listener)
  }

  fun removeChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.unregisterOnSharedPreferenceChangeListener(listener)
  }

  private fun key(packageName: String) = "$KEY_PREFIX$packageName"

  private companion object {
    const val PREFS_NAME = "wellguard.cycle"
    const val KEY_PREFIX = "cycle:"
  }
}
