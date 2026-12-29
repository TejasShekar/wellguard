package com.wellguard.services

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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

  /** Returns the packages DPM refused. If the call itself throws, that is all of them. */
  fun setSuspended(packages: Collection<String>, suspended: Boolean): Set<String> {
    if (packages.isEmpty()) return emptySet()
    val refused = runCatching {
      dpm.setPackagesSuspended(admin, packages.toTypedArray(), suspended).toSet()
    }.getOrElse {
      Log.e(TAG, "setPackagesSuspended($suspended) threw: ${it.message}")
      packages.toSet()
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
