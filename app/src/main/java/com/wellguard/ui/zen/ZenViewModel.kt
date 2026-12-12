package com.wellguard.ui.zen

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellguard.WellGuardApp
import com.wellguard.policy.InstalledApp
import com.wellguard.services.ZenSchedule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ZenViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as WellGuardApp).container

  val schedule: StateFlow<ZenSchedule?> = container.zen.schedule
  val isActive: StateFlow<Boolean> = container.zen.isActive

  private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
  val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

  private val _loadingApps = MutableStateFlow(false)
  val loadingApps: StateFlow<Boolean> = _loadingApps.asStateFlow()

  fun loadAppsIfEmpty(onError: (String) -> Unit) {
    if (_apps.value.isNotEmpty() || _loadingApps.value) return
    viewModelScope.launch {
      _loadingApps.value = true
      try {
        _apps.value = container.devicePolicy.getInstalledUserApps()
      } catch (e: Exception) {
        onError("getInstalledUserApps failed: ${e.message}")
      } finally {
        _loadingApps.value = false
      }
    }
  }

  fun saveSchedule(schedule: ZenSchedule, onError: (String) -> Unit) {
    try {
      container.zen.setSchedule(schedule)
    } catch (e: Exception) {
      onError("save Zen schedule failed: ${e.message}")
    }
  }

  fun clearSchedule(onError: (String) -> Unit) {
    try {
      container.zen.clearSchedule()
    } catch (e: Exception) {
      onError("clear Zen schedule failed: ${e.message}")
    }
  }

  fun testStart(schedule: ZenSchedule, onError: (String) -> Unit) {
    try {
      container.zen.setSchedule(schedule)
      container.zen.startZenNow(1.0)
    } catch (e: Exception) {
      onError("start Zen now failed: ${e.message}")
    }
  }

  fun endZenNow(onError: (String) -> Unit) {
    try {
      container.zen.endZenNow()
    } catch (e: Exception) {
      onError("end Zen now failed: ${e.message}")
    }
  }
}
