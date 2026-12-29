package com.wellguard.services

import android.content.Context
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Times in words, in the phone's 12/24-hour style, so 4:00 AM can't be read as 4:00 PM. */
class ClockText(private val is24Hour: Boolean) {

  private val timePattern = if (is24Hour) "HH:mm" else "h:mm a"

  fun minuteOfDay(minute: Int): String =
    LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern(timePattern, Locale.US))

  /** "5:00 PM" today, "tomorrow 4:30 PM", "Fri 4:30 PM" this week, else the full date. */
  fun at(epochMs: Long, now: Long): String = when (daysBetween(now, epochMs)) {
    0 -> format(timePattern, epochMs)
    1 -> "tomorrow ${format(timePattern, epochMs)}"
    in 2..6 -> format("EEE $timePattern", epochMs)
    else -> date(epochMs)
  }

  /** "5 Jan, 4:55 PM" */
  fun date(epochMs: Long): String = format("d MMM, $timePattern", epochMs)

  private fun format(pattern: String, epochMs: Long) =
    SimpleDateFormat(pattern, Locale.US).format(Date(epochMs))

  private fun daysBetween(from: Long, to: Long): Int {
    fun noon(ms: Long) = Calendar.getInstance().apply {
      timeInMillis = ms
      set(Calendar.HOUR_OF_DAY, 12)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    // Rounded, because a day is 23 or 25 hours long when the clock changes.
    return Math.round((noon(to) - noon(from)) / DAY_MS.toDouble()).toInt()
  }

  companion object {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS

    fun of(context: Context) = ClockText(DateFormat.is24HourFormat(context))

    /** "7 days", "3 h 5 min", "24 min", "less than 1 min". */
    fun duration(ms: Long): String {
      val hours = ms / HOUR_MS
      val minutes = ms % HOUR_MS / MINUTE_MS
      return when {
        ms >= 2 * DAY_MS -> "${(ms + DAY_MS / 2) / DAY_MS} days"
        hours > 0 && minutes > 0 -> "$hours h $minutes min"
        hours > 0 -> "$hours h"
        minutes > 0 -> "$minutes min"
        else -> "less than 1 min"
      }
    }
  }
}
