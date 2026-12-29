package com.wellguard.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.wellguard.policy.DevicePolicyRepository
import com.wellguard.services.CycleStateStore
import com.wellguard.services.PendingChangeStore
import com.wellguard.services.TimerForegroundService
import com.wellguard.services.ZenScheduleStore

/**
 * Fires on device reboot, after an app update, and when the clock or time zone
 * changes (all alarms are set by clock time). Restarts TimerForegroundService with ACTION_RESUME so
 * it can replay state and reschedule transitions. As Device Owner it always
 * does, even with nothing saved: apps can still be suspended with no record left
 * (failed release, damaged data, a Zen test cut off by the reboot), and resume
 * releases them. The service stops itself if there is no work.
 */
class BootReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent) {
    val event = intent.action?.substringAfterLast('.')
    if (event !in EVENTS) return

    val activeCycles = CycleStateStore(context).allActive()
    val zenSchedule = ZenScheduleStore(context).load()
    val hasZen = zenSchedule != null && zenSchedule.isActive
    val hasPending = PendingChangeStore(context).all().isNotEmpty()
    Log.i(TAG, "$event — active cycles: ${activeCycles.size}, zen: $hasZen, pending: $hasPending")
    val isDeviceOwner = DevicePolicyRepository(context).isDeviceOwner()
    if (activeCycles.isEmpty() && !hasZen && !hasPending && !isDeviceOwner) return

    // ACTION_RESUME replays cycles AND re-arms Zen (engaging immediately if the
    // current time is inside a Zen window).
    val serviceIntent = Intent(context, TimerForegroundService::class.java).apply {
      putExtra(TimerForegroundService.EXTRA_ACTION, TimerForegroundService.ACTION_RESUME)
    }
    ContextCompat.startForegroundService(context, serviceIntent)
  }

  private companion object {
    const val TAG = "WellGuardBoot"
    val EVENTS = setOf("BOOT_COMPLETED", "MY_PACKAGE_REPLACED", "TIME_SET", "TIMEZONE_CHANGED")
  }
}
