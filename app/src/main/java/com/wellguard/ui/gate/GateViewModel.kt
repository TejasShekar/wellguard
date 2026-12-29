package com.wellguard.ui.gate

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellguard.WellGuardApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GateState(
  val deviceOwner: Boolean,
  val postNotifications: Boolean,
  val usageStats: Boolean,
  val batteryOptIgnored: Boolean,
) {
  val allGranted: Boolean
    get() = deviceOwner && postNotifications && usageStats && batteryOptIgnored
}

class GateViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as WellGuardApp).container

  private val _gate = MutableStateFlow<GateState?>(null)
  val gate: StateFlow<GateState?> = _gate.asStateFlow()

  fun refresh() {
    viewModelScope.launch {
      _gate.value = withContext(Dispatchers.IO) { computeGate() }
    }
  }

  private fun computeGate(): GateState {
    val app = getApplication<Application>()
    val postNotifications =
      if (Build.VERSION.SDK_INT < 33) {
        true
      } else {
        ContextCompat.checkSelfPermission(
          app,
          Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
      }
    container.devicePolicy.describeDevice() // Device Owner may have been set just now
    return GateState(
      deviceOwner = container.devicePolicy.isDeviceOwner(),
      postNotifications = postNotifications,
      usageStats = container.usageStats.hasUsageStatsPermission(),
      batteryOptIgnored = container.cycleController.isIgnoringBatteryOptimizations(),
    )
  }

  fun openUsageSettings() {
    container.usageStats.openUsageStatsSettings()
  }

  fun requestBatteryOpt() {
    container.cycleController.requestIgnoreBatteryOptimizations()
  }

  fun openDontKillMyApp() {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DONT_KILL_MY_APP_URL)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    getApplication<Application>().startActivity(intent)
  }

  companion object {
    const val DONT_KILL_MY_APP_URL = "https://dontkillmyapp.com"
  }
}
