package com.wellguard.services

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ZenRepository(context: Context) {

  private val appContext = context.applicationContext
  private val scheduleStore = ZenScheduleStore(appContext)
  private val stateStore = ZenStateStore(appContext)

  private val _schedule = MutableStateFlow(scheduleStore.load())
  val schedule: StateFlow<ZenSchedule?> = _schedule.asStateFlow()

  private val _profiles = MutableStateFlow(scheduleStore.allProfiles())
  val profiles: StateFlow<List<ZenSchedule>> = _profiles.asStateFlow()

  private val _isActive = MutableStateFlow(stateStore.isActive())
  val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

  private val scheduleListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
    _schedule.value = scheduleStore.load()
    _profiles.value = scheduleStore.allProfiles()
  }

  private val stateListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
    _isActive.value = stateStore.isActive()
  }

  init {
    scheduleStore.addChangeListener(scheduleListener)
    stateStore.addChangeListener(stateListener)
  }

  fun setSchedule(schedule: ZenSchedule) {
    scheduleStore.save(schedule)
    scheduleStore.setActiveId(schedule.id)
    _schedule.value = schedule
    _profiles.value = scheduleStore.allProfiles()
    sendServiceAction(TimerForegroundService.ACTION_ZEN_ARM)
  }

  fun saveProfile(schedule: ZenSchedule) {
    scheduleStore.save(schedule)
    _profiles.value = scheduleStore.allProfiles()
    if (scheduleStore.activeId() == schedule.id) {
      _schedule.value = schedule
      sendServiceAction(TimerForegroundService.ACTION_ZEN_ARM)
    }
  }

  fun setActiveProfile(id: String) {
    scheduleStore.setActiveId(id)
    _schedule.value = scheduleStore.load()
    _profiles.value = scheduleStore.allProfiles()
    sendServiceAction(TimerForegroundService.ACTION_ZEN_ARM)
  }

  fun deleteProfile(id: String) {
    scheduleStore.delete(id)
    _schedule.value = scheduleStore.load()
    _profiles.value = scheduleStore.allProfiles()
    sendServiceAction(TimerForegroundService.ACTION_ZEN_ARM)
  }

  fun clearSchedule() {
    scheduleStore.clear()
    _schedule.value = null
    _profiles.value = emptyList()
    sendServiceAction(TimerForegroundService.ACTION_ZEN_ARM)
  }

  fun startZenNow(durationMinutes: Double) {
    val intent = serviceIntent(TimerForegroundService.ACTION_ZEN_START_NOW).apply {
      putExtra(TimerForegroundService.EXTRA_DURATION_MINUTES, durationMinutes)
    }
    ContextCompat.startForegroundService(appContext, intent)
  }

  fun endZenNow() {
    sendServiceAction(TimerForegroundService.ACTION_ZEN_END)
  }

  fun defaultBrowserPackage(): String? = ZenController(appContext).resolveDefaultBrowser()

  private fun serviceIntent(action: String) =
    Intent(appContext, TimerForegroundService::class.java).apply {
      putExtra(TimerForegroundService.EXTRA_ACTION, action)
    }

  private fun sendServiceAction(action: String) {
    ContextCompat.startForegroundService(appContext, serviceIntent(action))
  }
}
