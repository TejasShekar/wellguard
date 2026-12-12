package com.wellguard.policy

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.app.admin.DevicePolicyManager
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

  private val adminComponent: ComponentName
    get() = ComponentName(appContext, DeviceAdminReceiver::class.java)

  private val dpm: DevicePolicyManager
    get() = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

  fun isDeviceOwner(): Boolean = dpm.isDeviceOwnerApp(appContext.packageName)

  fun clearDeviceOwner() {
    dpm.clearDeviceOwnerApp(appContext.packageName)
  }

  fun setPackagesSuspended(packageNames: List<String>, suspended: Boolean): List<String> {
    val failed = dpm.setPackagesSuspended(adminComponent, packageNames.toTypedArray(), suspended)
    return failed?.toList() ?: emptyList()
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
}
