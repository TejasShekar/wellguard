package com.wellguard.policy

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.app.admin.DevicePolicyManager
import android.util.Log
import com.wellguard.receivers.DeviceAdminReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(
  val packageName: String,
  val appName: String,
  val isSystem: Boolean,
)

class DevicePolicyRepository(context: Context) {

  private val appContext = context.applicationContext

  private val dpm: DevicePolicyManager
    get() = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

  private val admin = ComponentName(appContext, DeviceAdminReceiver::class.java)

  fun isDeviceOwner(): Boolean = dpm.isDeviceOwnerApp(appContext.packageName)

  /**
   * A Device Owner phone counts as a company phone, so Android says "This device
   * belongs to your organization". That line cannot be removed, but we can fill
   * in the name: "This device belongs to you (WellGuard)".
   */
  fun describeDevice() {
    if (!isDeviceOwner()) return
    runCatching {
      dpm.setOrganizationName(admin, "you (WellGuard)")
      dpm.setLongSupportMessage(admin, BLOCKED_LONG)
    }.onFailure { Log.w(TAG, "describeDevice failed: ${it.message}") }
  }

  /** Text of the "Can't open this app" dialog; replaces "contact your IT admin". */
  fun setBlockedMessage(message: String) {
    if (!isDeviceOwner()) return
    runCatching { dpm.setShortSupportMessage(admin, message) }
      .onFailure { Log.w(TAG, "setBlockedMessage failed: ${it.message}") }
  }

  fun clearDeviceOwner() {
    dpm.clearDeviceOwnerApp(appContext.packageName)
  }

  suspend fun getInstalledUserApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
    val pm = appContext.packageManager
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(query, 0)
    val selfPackage = appContext.packageName
    val seen = HashSet<String>()
    val out = ArrayList<InstalledApp>()
    for (info in resolved) {
      val pkg = info.activityInfo.packageName
      if (pkg == selfPackage) continue
      if (!seen.add(pkg)) continue
      val appInfo = info.activityInfo.applicationInfo
      val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
      out.add(InstalledApp(pkg, info.loadLabel(pm).toString(), isSystem))
    }
    out.sortBy { it.appName.lowercase() }
    out
  }

  private companion object {
    const val TAG = "WellGuardPolicy"
    const val BLOCKED_LONG =
      "WellGuard froze this app because of rules you set yourself: a guard, or Zen mode. " +
        "Nobody else controls this phone. Open WellGuard to see what is frozen and until when. " +
        "Changes that make blocking weaker wait 7 days."
  }
}
