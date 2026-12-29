package com.wellguard.services

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject

/**
 * The recurring rule that defines a Zen window (allowlist morning-block).
 * Configured by JS (ZenModule) and persisted locally so the native controller
 * can enforce it even when the JS layer is dead.
 *
 * A window may cross midnight (endMinuteOfDay <= startMinuteOfDay), e.g.
 * 23:00 -> 09:00. daysOfWeek lists the START days (0=Sun..6=Sat; empty=every day).
 */
data class ZenSchedule(
  val startMinuteOfDay: Int,
  val endMinuteOfDay: Int,
  val daysOfWeek: List<Int>,
  val allowedPackages: List<String>,
  val allowBrowser: Boolean,
  val isActive: Boolean,
  val id: String = "default",
  val name: String = "Default",
) {
  /** True when [end] is at or before [start] on the clock, i.e. the window spans midnight. */
  val wrapsMidnight: Boolean get() = endMinuteOfDay <= startMinuteOfDay

  /** 1..1440. The same start and end time means a full day. */
  val lengthMinutes: Int
    get() = (endMinuteOfDay - startMinuteOfDay).mod(MINUTES_PER_DAY).let { if (it == 0) MINUTES_PER_DAY else it }

  val isTooLong: Boolean get() = lengthMinutes > MAX_LENGTH_MINUTES

  /** Ends a too long window early, so every day has some free time and no mistake locks the phone for good. */
  fun capped(): ZenSchedule =
    if (isTooLong) copy(endMinuteOfDay = (startMinuteOfDay + MAX_LENGTH_MINUTES) % MINUTES_PER_DAY) else this

  fun toJson(): String = JSONObject().apply {
    put("startMinuteOfDay", startMinuteOfDay)
    put("endMinuteOfDay", endMinuteOfDay)
    put("daysOfWeek", JSONArray(daysOfWeek))
    put("allowedPackages", JSONArray(allowedPackages))
    put("allowBrowser", allowBrowser)
    put("isActive", isActive)
    put("id", id)
    put("name", name)
  }.toString()

  companion object {
    const val MAX_LENGTH_MINUTES = 16 * 60
    private const val MINUTES_PER_DAY = 24 * 60

    /** Every saved schedule passes here, so the length limit also covers old and queued ones. */
    fun fromJson(raw: String): ZenSchedule {
      val o = JSONObject(raw)
      return ZenSchedule(
        startMinuteOfDay = o.getInt("startMinuteOfDay"),
        endMinuteOfDay = o.getInt("endMinuteOfDay"),
        daysOfWeek = o.getJSONArray("daysOfWeek").toIntList(),
        allowedPackages = o.getJSONArray("allowedPackages").toStringList(),
        allowBrowser = o.optBoolean("allowBrowser", false),
        isActive = o.optBoolean("isActive", false),
        id = o.optString("id", "default"),
        name = o.optString("name", "Default"),
      ).capped()
    }

    private fun JSONArray.toIntList(): List<Int> = (0 until length()).map { getInt(it) }
    private fun JSONArray.toStringList(): List<String> = (0 until length()).map { getString(it) }
  }
}

/**
 * When the first schedule was saved, in time since boot. The wall clock is not
 * used: setting the date back would bring the undo back. A reboot ends it.
 */
data class FirstSave(val bootCount: Int, val elapsedMs: Long) {

  /** Time left to undo, or 0. */
  fun undoLeftMs(bootCountNow: Int, elapsedNow: Long): Long {
    if (bootCount != bootCountNow || elapsedNow < elapsedMs) return 0
    return (elapsedMs + UNDO_MS - elapsedNow).coerceAtLeast(0)
  }

  companion object {
    const val UNDO_MS = 10 * 60_000L
  }
}

class ZenScheduleStore(context: Context) {
  private val resolver = context.applicationContext.contentResolver
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun save(schedule: ZenSchedule) {
    prefs.edit().putString(key(schedule.id), schedule.toJson()).apply()
  }

  /** Saves the very first schedule and opens its undo time. */
  fun saveFirst(schedule: ZenSchedule) {
    prefs.edit()
      .putString(key(schedule.id), schedule.toJson())
      .putString(KEY_ACTIVE_ID, schedule.id)
      .putInt(KEY_FIRST_BOOT, bootCount())
      .putLong(KEY_FIRST_ELAPSED, SystemClock.elapsedRealtime())
      .apply()
  }

  /** Time left to undo the first save; 0 when there is nothing to undo. */
  fun undoLeftMs(): Long {
    if (!prefs.contains(KEY_FIRST_ELAPSED)) return 0
    return FirstSave(prefs.getInt(KEY_FIRST_BOOT, -1), prefs.getLong(KEY_FIRST_ELAPSED, 0))
      .undoLeftMs(bootCount(), SystemClock.elapsedRealtime())
  }

  private fun bootCount() = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0)

  fun loadById(id: String): ZenSchedule? =
    prefs.getString(key(id), null)
      ?.let { runCatching { ZenSchedule.fromJson(it) }.getOrNull() }
      ?: legacySchedule()?.takeIf { it.id == id }

  fun loadActive(): ZenSchedule? {
    val activeId = prefs.getString(KEY_ACTIVE_ID, null)
    if (activeId != null) {
      loadById(activeId)?.let { return it }
    }
    return loadById("default") ?: legacySchedule()
  }

  fun load(): ZenSchedule? = loadActive()

  fun allProfiles(): List<ZenSchedule> {
    val profiles = prefs.all.entries
      .filter { it.key.startsWith(KEY_PREFIX) && it.value is String }
      .mapNotNull { runCatching { ZenSchedule.fromJson(it.value as String) }.getOrNull() }
      .toMutableList()
    if (profiles.none { it.id == "default" }) {
      legacySchedule()?.let { profiles.add(it) }
    }
    return profiles.sortedBy { it.name.lowercase() }
  }

  fun setActiveId(id: String) {
    if (allProfiles().any { it.id == id }) {
      prefs.edit().putString(KEY_ACTIVE_ID, id).apply()
    }
  }

  fun activeId(): String? = loadActive()?.id

  fun delete(id: String) {
    val editor = prefs.edit().remove(key(id))
    if (id == "default") {
      editor.remove(LEGACY_KEY)
    }
    if (prefs.getString(KEY_ACTIVE_ID, null) == id) {
      editor.remove(KEY_ACTIVE_ID)
    }
    editor.apply()
  }

  fun clear() {
    val editor = prefs.edit()
    prefs.all.keys
      .filter { it.startsWith(KEY_PREFIX) || it in setOf(KEY_ACTIVE_ID, LEGACY_KEY, KEY_FIRST_BOOT, KEY_FIRST_ELAPSED) }
      .forEach { editor.remove(it) }
    editor.apply()
  }

  private fun legacySchedule(): ZenSchedule? =
    prefs.getString(LEGACY_KEY, null)
      ?.let { runCatching { ZenSchedule.fromJson(it) }.getOrNull() }

  private fun key(id: String) = "$KEY_PREFIX$id"

  fun addChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.registerOnSharedPreferenceChangeListener(listener)
  }

  fun removeChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
    prefs.unregisterOnSharedPreferenceChangeListener(listener)
  }

  private companion object {
    const val PREFS_NAME = "wellguard.zen"
    const val KEY_PREFIX = "schedule:"
    const val KEY_ACTIVE_ID = "activeId"
    const val LEGACY_KEY = "schedule"
    const val KEY_FIRST_BOOT = "firstSaveBoot"
    const val KEY_FIRST_ELAPSED = "firstSaveElapsed"
  }
}

/**
 * Pure time math for Zen windows. Kept separate + stateless so the midnight-wrap
 * and day-of-week logic can be reasoned about (and unit-tested) in isolation.
 *
 * Convention: minutes-of-day are local; day-of-week is 0=Sun..6=Sat.
 */
object ZenTime {

  private fun minuteOfDay(cal: Calendar): Int =
    cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

  /** 0=Sun..6=Sat from a Calendar (whose DAY_OF_WEEK is 1=Sun..7=Sat). */
  private fun dayOfWeek(cal: Calendar): Int = cal.get(Calendar.DAY_OF_WEEK) - 1

  private fun atMinuteOfDay(base: Calendar, minute: Int): Calendar =
    (base.clone() as Calendar).apply {
      set(Calendar.HOUR_OF_DAY, minute / 60)
      set(Calendar.MINUTE, minute % 60)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }

  /** Is [nowMillis] inside an active instance of [schedule] (time band AND start-day match)? */
  fun isWithinWindow(schedule: ZenSchedule, nowMillis: Long): Boolean {
    if (!schedule.isActive) return false
    val now = Calendar.getInstance().apply { timeInMillis = nowMillis }

    val inBand =
      if (!schedule.wrapsMidnight) {
        nowMin(schedule, now)
      } else {
        val nowMin = minuteOfDay(now)
        nowMin >= schedule.startMinuteOfDay || nowMin < schedule.endMinuteOfDay
      }
    if (!inBand) return false

    // Which calendar day did THIS window instance start on? If we are in the
    // post-midnight tail of a wrapping window, the start day was yesterday.
    val startDay = (now.clone() as Calendar)
    if (schedule.wrapsMidnight && minuteOfDay(now) < schedule.endMinuteOfDay) {
      startDay.add(Calendar.DAY_OF_YEAR, -1)
    }
    return schedule.daysOfWeek.isEmpty() || schedule.daysOfWeek.contains(dayOfWeek(startDay))
  }

  private fun nowMin(schedule: ZenSchedule, now: Calendar): Boolean {
    val nowMin = minuteOfDay(now)
    return nowMin >= schedule.startMinuteOfDay && nowMin < schedule.endMinuteOfDay
  }

  /** First future instant (> now) whose clock time equals [minute]. */
  fun nextTimeAtMinute(minute: Int, nowMillis: Long): Long {
    val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val candidate = atMinuteOfDay(now, minute)
    if (candidate.timeInMillis <= nowMillis) candidate.add(Calendar.DAY_OF_YEAR, 1)
    return candidate.timeInMillis
  }

  /** Next window START that is in the future and lands on an allowed day. */
  fun nextStartMillis(schedule: ZenSchedule, nowMillis: Long): Long {
    for (offset in 0..7) {
      val day = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, offset)
      }
      val start = atMinuteOfDay(day, schedule.startMinuteOfDay)
      if (start.timeInMillis <= nowMillis) continue
      if (schedule.daysOfWeek.isEmpty() || schedule.daysOfWeek.contains(dayOfWeek(day))) {
        return start.timeInMillis
      }
    }
    // Fallback (should never hit within a week): tomorrow at start.
    return nextTimeAtMinute(schedule.startMinuteOfDay, nowMillis)
  }

  /** Concrete end of the window that is active now, or the next one's end. */
  fun sessionEndMillis(schedule: ZenSchedule, nowMillis: Long): Long =
    nextTimeAtMinute(schedule.endMinuteOfDay, nowMillis)
}
