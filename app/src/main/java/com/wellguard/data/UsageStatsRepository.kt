package com.wellguard.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings

data class UsageRecord(
  val packageName: String,
  val totalTimeInForegroundMs: Long,
  val lastTimeUsed: Long,
)

/** A screen of an app came to the front ([opened]) or left it. */
data class AppEvent(val packageName: String, val time: Long, val opened: Boolean)

class UsageStatsRepository(context: Context) {

  private val appContext = context.applicationContext

  fun getUsageStats(startTimeMs: Long, endTimeMs: Long): List<UsageRecord> {
    val manager =
      appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val stats = manager.queryUsageStats(
      UsageStatsManager.INTERVAL_BEST,
      startTimeMs,
      endTimeMs,
    )
    return stats?.map { usage ->
      UsageRecord(
        packageName = usage.packageName,
        totalTimeInForegroundMs = usage.totalTimeInForeground,
        lastTimeUsed = usage.lastTimeUsed,
      )
    } ?: emptyList()
  }

  /** Oldest first. */
  fun appEvents(startTimeMs: Long, endTimeMs: Long): List<AppEvent> {
    val manager =
      appContext.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val events = manager.queryEvents(startTimeMs, endTimeMs) ?: return emptyList()
    val event = UsageEvents.Event()
    return buildList {
      while (events.getNextEvent(event)) {
        val opened = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
        if (opened || event.eventType == UsageEvents.Event.ACTIVITY_PAUSED) {
          add(AppEvent(event.packageName, event.timeStamp, opened))
        }
      }
    }
  }

  fun hasUsageStatsPermission(): Boolean {
    val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = appOps.unsafeCheckOpNoThrow(
      AppOpsManager.OPSTR_GET_USAGE_STATS,
      Process.myUid(),
      appContext.packageName,
    )
    return mode == AppOpsManager.MODE_ALLOWED
  }

  fun openUsageStatsSettings() {
    val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    appContext.startActivity(intent)
  }
}
