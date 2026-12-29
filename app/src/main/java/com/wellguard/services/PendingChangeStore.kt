package com.wellguard.services

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

data class PendingChange(
  val id: String,
  val type: Type,
  val packageName: String?,
  val payload: String?,
  val requestedAt: Long,
  val effectiveAt: Long,
) {

  enum class Type { STOP_CYCLE, REMOVE_GUARD, SAVE_ZEN, CLEAR_ZEN, END_ZEN_NOW, CREATE_PROFILE, SWITCH_PROFILE, DELETE_PROFILE, REMOVE_APP }

  fun isDue(now: Long): Boolean = effectiveAt <= now

  /** The full profile carried by SAVE_ZEN and CREATE_PROFILE. */
  val profileFromPayload: ZenSchedule?
    get() = when (type) {
      Type.SAVE_ZEN, Type.CREATE_PROFILE ->
        payload?.let { runCatching { ZenSchedule.fromJson(it) }.getOrNull() }
      else -> null
    }

  val isAboutZen: Boolean
    get() = type != Type.STOP_CYCLE && type != Type.REMOVE_GUARD && type != Type.REMOVE_APP

  /** The Zen profile this change is about, if any. */
  val profileId: String?
    get() = when (type) {
      Type.SWITCH_PROFILE, Type.DELETE_PROFILE -> payload
      else -> profileFromPayload?.id
    }

  /**
   * Is this the same request as [other], made again? Changes to two different
   * profiles are two requests. Only one switch can wait, so the last one wins.
   */
  fun replaces(other: PendingChange): Boolean =
    type == other.type && packageName == other.packageName &&
      (type == Type.SWITCH_PROFILE || profileId == other.profileId)

  fun toJson(): String = JSONObject().apply {
    put("id", id)
    put("type", type.name)
    if (packageName != null) put("packageName", packageName)
    if (payload != null) put("payload", payload)
    put("requestedAt", requestedAt)
    put("effectiveAt", effectiveAt)
  }.toString()

  companion object {
    fun fromJson(raw: String): PendingChange {
      val obj = JSONObject(raw)
      return PendingChange(
        id = obj.getString("id"),
        type = Type.valueOf(obj.getString("type")),
        packageName = if (obj.has("packageName")) obj.getString("packageName") else null,
        payload = if (obj.has("payload")) obj.getString("payload") else null,
        requestedAt = obj.getLong("requestedAt"),
        effectiveAt = obj.getLong("effectiveAt"),
      )
    }
  }
}

class PendingChangeStore(context: Context) {

  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun save(change: PendingChange) {
    all()
      .filter { change.replaces(it) }
      .forEach { remove(it.id) }
    prefs.edit().putString(key(change.id), change.toJson()).apply()
  }

  fun remove(id: String) {
    prefs.edit().remove(key(id)).apply()
  }

  fun all(): List<PendingChange> =
    prefs.all.entries
      .filter { it.key.startsWith(KEY_PREFIX) && it.value is String }
      .mapNotNull { runCatching { PendingChange.fromJson(it.value as String) }.getOrNull() }
      .sortedBy { it.effectiveAt }

  fun due(now: Long): List<PendingChange> = all().filter { it.isDue(now) }

  fun nextEffectiveAt(): Long? = all().minOfOrNull { it.effectiveAt }

  fun addChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.registerOnSharedPreferenceChangeListener(listener)
  }

  fun removeChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.unregisterOnSharedPreferenceChangeListener(listener)
  }

  private fun key(id: String) = "$KEY_PREFIX$id"

  private companion object {
    const val PREFS_NAME = "wellguard.pending"
    const val KEY_PREFIX = "pending:"
  }
}
