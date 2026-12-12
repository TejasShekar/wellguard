package com.wellguard.services

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class CycleController(context: Context) {

  private val appContext = context.applicationContext
  private val store = CycleStateStore(appContext)

  private fun computeRunning(): Set<String> = store.allActive().map { it.packageName }.toSet()

  private val _runningPackages = MutableStateFlow(computeRunning())
  val runningPackages: StateFlow<Set<String>> = _runningPackages.asStateFlow()

  private val changeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
    _runningPackages.value = computeRunning()
  }

  init {
    store.addChangeListener(changeListener)
  }

  fun startCycle(packageName: String, useMinutes: Double, freezeMinutes: Double) {
    val intent = Intent(appContext, TimerForegroundService::class.java).apply {
      putExtra(TimerForegroundService.EXTRA_ACTION, TimerForegroundService.ACTION_START)
      putExtra(TimerForegroundService.EXTRA_PACKAGE_NAME, packageName)
      putExtra(TimerForegroundService.EXTRA_USE_MINUTES, useMinutes)
      putExtra(TimerForegroundService.EXTRA_FREEZE_MINUTES, freezeMinutes)
    }
    ContextCompat.startForegroundService(appContext, intent)
  }

  fun stopCycle(packageName: String) {
    val intent = Intent(appContext, TimerForegroundService::class.java).apply {
      putExtra(TimerForegroundService.EXTRA_ACTION, TimerForegroundService.ACTION_STOP)
      putExtra(TimerForegroundService.EXTRA_PACKAGE_NAME, packageName)
    }
    ContextCompat.startForegroundService(appContext, intent)
  }

  fun isRunning(packageName: String): Boolean {
    val state = store.load(packageName)
    return state != null && state.phase != CycleState.Phase.IDLE
  }

  fun isIgnoringBatteryOptimizations(): Boolean {
    val powerManager =
      appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    return powerManager.isIgnoringBatteryOptimizations(appContext.packageName)
  }

  fun requestIgnoreBatteryOptimizations() {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
      data = Uri.parse("package:${appContext.packageName}")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    appContext.startActivity(intent)
  }
}
