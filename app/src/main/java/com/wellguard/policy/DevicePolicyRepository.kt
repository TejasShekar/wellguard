package com.wellguard.policy

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.app.admin.DevicePolicyManager
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import com.wellguard.receivers.DeviceAdminReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(
  val packageName: String,
  val appName: String,
  val isSystem: Boolean,
  /** Never frozen, whatever the user chooses. */
  val alwaysOpen: Boolean = false,
  val role: EssentialApps.Role? = null,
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

  /**
   * Rules and waiting changes use the clock, so setting the date forward would skip
   * the 7 days. While locked, the user can't change date, time or time zone; the
   * phone sets them itself, so nobody is stuck with a wrong clock.
   */
  fun setClockLocked(locked: Boolean) {
    if (!isDeviceOwner() || locked == isClockLocked()) return
    runCatching {
      if (locked) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          dpm.setAutoTimeEnabled(admin, true)
          dpm.setAutoTimeZoneEnabled(admin, true)
        } else {
          dpm.setGlobalSetting(admin, Settings.Global.AUTO_TIME, "1")
          dpm.setGlobalSetting(admin, Settings.Global.AUTO_TIME_ZONE, "1")
        }
        dpm.addUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME)
      } else {
        dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME)
      }
      Log.i(TAG, "clock locked=$locked")
    }.onFailure { Log.e(TAG, "setClockLocked($locked) failed: ${it.message}") }
  }

  private fun isClockLocked(): Boolean =
    runCatching { dpm.getUserRestrictions(admin).getBoolean(UserManager.DISALLOW_CONFIG_DATE_TIME) }
      .getOrDefault(false)

  /**
   * Gives the phone back: no locks, no messages, no Device Owner. Only for a due
   * REMOVE_APP change, and only after every app is free: later we have no right
   * to free them any more.
   */
  @Suppress("DEPRECATION") // clearDeviceOwnerApp has no replacement for an app that removes itself
  fun giveUpDeviceOwner() {
    if (!isDeviceOwner()) return // already removed, for example with ADB
    setClockLocked(false)
    dpm.setShortSupportMessage(admin, null)
    dpm.setLongSupportMessage(admin, null)
    dpm.setOrganizationName(admin, null)
    dpm.clearDeviceOwnerApp(appContext.packageName)
    check(!isDeviceOwner()) { "still Device Owner" }
  }

  suspend fun getInstalledUserApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
    val pm = appContext.packageManager
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(query, 0)
    val selfPackage = appContext.packageName
    val essentials = EssentialApps(appContext)
    val alwaysOpen = essentials.alwaysOpen()
    val roles = essentials.roles()
    val seen = HashSet<String>()
    val out = ArrayList<InstalledApp>()
    for (info in resolved) {
      val pkg = info.activityInfo.packageName
      if (pkg == selfPackage) continue
      if (!seen.add(pkg)) continue
      val appInfo = info.activityInfo.applicationInfo
      val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
      out.add(InstalledApp(pkg, info.loadLabel(pm).toString(), isSystem, pkg in alwaysOpen, roles[pkg]))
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
