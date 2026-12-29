package com.wellguard.services

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * In-flight state for an ACTIVE Zen session. Written by the native controller,
 * read on resume/boot. suspendedByZen records EXACTLY which packages Zen
 * suspended, so on exit we restore precisely (an app a cycle wants kept frozen
 * is not blanket-unsuspended).
 */
data class ZenState(
  val sessionStartedAt: Long,
  val sessionEndsAt: Long,
  val suspendedByZen: List<String>,
  /** A 1-minute test, which the user may stop. A real session can't be stopped. */
  val isTest: Boolean = false,
) {
  fun toJson(): String = JSONObject().apply {
    put("sessionStartedAt", sessionStartedAt)
    put("sessionEndsAt", sessionEndsAt)
    put("suspendedByZen", JSONArray(suspendedByZen))
    put("isTest", isTest)
  }.toString()

  companion object {
    fun fromJson(raw: String): ZenState {
      val o = JSONObject(raw)
      val arr = o.getJSONArray("suspendedByZen")
      return ZenState(
        sessionStartedAt = o.getLong("sessionStartedAt"),
        sessionEndsAt = o.getLong("sessionEndsAt"),
        suspendedByZen = (0 until arr.length()).map { arr.getString(it) },
        isTest = o.optBoolean("isTest", false),
      )
    }
  }
}

class ZenStateStore(context: Context) {
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun save(state: ZenState) {
    prefs.edit().putString(KEY, state.toJson()).apply()
  }

  fun load(): ZenState? =
    prefs.getString(KEY, null)?.let { runCatching { ZenState.fromJson(it) }.getOrNull() }

  fun clear() {
    prefs.edit().remove(KEY).apply()
  }

  fun isActive(): Boolean = prefs.contains(KEY)

  fun addChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.registerOnSharedPreferenceChangeListener(listener)
  }

  fun removeChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.unregisterOnSharedPreferenceChangeListener(listener)
  }

  private companion object {
    const val PREFS_NAME = "wellguard.zen.state"
    const val KEY = "state"
  }
}
