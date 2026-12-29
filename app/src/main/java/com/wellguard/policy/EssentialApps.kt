package com.wellguard.policy

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager

/** Finds this phone's own Phone, Clock, Messages, ... apps, whatever their names are. */
class EssentialApps(context: Context) {

  /** [preselect]: ticked for the user in a new Zen profile, not only labelled. */
  enum class Role(val label: String, val preselect: Boolean) {
    CLOCK("Alarm clock", true),
    MESSAGES("Messages", true),
    MAPS("Maps", true),

    // Not ticked: chat and shopping apps can pay too, and those are what Zen should stop.
    PAYMENTS("Can pay (UPI)", false),
  }

  private val appContext = context.applicationContext
  private val pm = appContext.packageManager

  /** Without these the phone can't be used or can't call for help, so nothing may freeze them. */
  fun alwaysOpen(): Set<String> = setOfNotNull(
    appContext.packageName,
    defaultFor(Intent(Settings.ACTION_SETTINGS)),
    appContext.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
  ) + homeScreens()

  fun roles(): Map<String, Role> = buildMap {
    // The most important role is added last, because it replaces the others.
    handlers(Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay"))).forEach { put(it.packageName, Role.PAYMENTS) }
    val maps = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))
    (defaultFor(maps) ?: preinstalled(maps))?.let { put(it, Role.MAPS) }
    Telephony.Sms.getDefaultSmsPackage(appContext)?.let { put(it, Role.MESSAGES) }
    val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
    (defaultFor(alarms) ?: preinstalled(alarms))?.let { put(it, Role.CLOCK) }
  }

  /** The default home app, or all of them while the user has not chosen one. */
  private fun homeScreens(): Set<String> {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return defaultFor(home)?.let { setOf(it) } ?: handlers(home).map { it.packageName }.toSet()
  }

  /** Null if there is none, or if Android would ask the user to choose ("android"). */
  private fun defaultFor(intent: Intent): String? =
    pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
      ?.activityInfo?.packageName?.takeIf { it != "android" }

  private fun preinstalled(intent: Intent): String? =
    handlers(intent).firstOrNull { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 }?.packageName

  private fun handlers(intent: Intent): List<ApplicationInfo> =
    pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.applicationInfo }
}
