package com.wellguard.services

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import com.wellguard.receivers.DeviceAdminReceiver

/**
 * The only class that suspends or unsuspends apps through DPM. Failures are
 * always reported to the caller, never swallowed.
 */
class PackageSuspender(context: Context) {

  private val appContext = context.applicationContext
  private val dpm =
    appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
  private val admin = ComponentName(appContext, DeviceAdminReceiver::class.java)

  /**
   * Apps we must never suspend: WellGuard, and Settings. Android lets us suspend
   * Settings, but it also hosts the temporary home screen used while booting. If
   * it is suspended then, the "blocked by admin" dialog takes the home task and
   * later taps on suspended apps show the last used app instead of the dialog.
   */
  fun neverSuspended(): Set<String> = setOfNotNull(
    appContext.packageName,
    appContext.packageManager
      .resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo?.packageName,
  )

  /**
   * Returns the packages that were refused, by DPM or by [neverSuspended].
   * If the DPM call itself throws, that is all of them.
   */
  fun setSuspended(packages: Collection<String>, suspended: Boolean): Set<String> {
    val protected = if (suspended) neverSuspended().intersect(packages.toSet()) else emptySet()
    val targets = packages - protected
    val refused = if (targets.isEmpty()) protected else protected + runCatching {
      dpm.setPackagesSuspended(admin, targets.toTypedArray(), suspended).toSet()
    }.getOrElse {
      Log.e(TAG, "setPackagesSuspended($suspended) threw: ${it.message}")
      targets.toSet()
    }
    if (refused.isNotEmpty()) Log.w(TAG, "suspended=$suspended refused for $refused")
    return refused
  }

  /** The system's own answer; false if unknown (app uninstalled, or not Device Owner). */
  fun isSuspended(packageName: String): Boolean =
    runCatching { dpm.isPackageSuspended(admin, packageName) }.getOrDefault(false)

  fun launchablePackages(): List<String> {
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return appContext.packageManager.queryIntentActivities(query, 0)
      .map { it.activityInfo.packageName }
      .distinct()
  }

  private companion object {
    const val TAG = "WellGuardSuspend"
  }
}
