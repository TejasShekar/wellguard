package com.wellguard.ui.guards

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellguard.WellGuardApp
import com.wellguard.data.AppConfig
import com.wellguard.policy.InstalledApp
import com.wellguard.services.PendingChange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GuardsViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as WellGuardApp).container

  val configs: StateFlow<List<AppConfig>> = container.appConfigs.observeConfigs()
    .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

  val runningPackages: StateFlow<Set<String>> = container.cycleController.runningPackages

  val pending: StateFlow<List<PendingChange>> = container.pending.pending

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

  fun startCycle(config: AppConfig, onError: (String) -> Unit) {
    try {
      container.cycleController.startCycle(
        config.packageName,
        config.useWindowMinutes,
        config.freezeWindowMinutes,
      )
    } catch (e: Exception) {
      onError("startCycle failed: ${e.message}")
    }
  }

  fun requestStop(config: AppConfig, onError: (String) -> Unit) {
    try {
      container.pending.requestStopCycle(config.packageName)
    } catch (e: Exception) {
      onError("request stop failed: ${e.message}")
    }
  }

  fun requestRemove(config: AppConfig, onError: (String) -> Unit) {
    try {
      container.pending.requestRemoveGuard(config.packageName)
    } catch (e: Exception) {
      onError("request remove failed: ${e.message}")
    }
  }

  fun saveConfig(
    packageName: String,
    appName: String,
    useMinutes: Double,
    freezeMinutes: Double,
    onError: (String) -> Unit,
  ) {
    viewModelScope.launch {
      try {
        container.appConfigs.upsert(packageName, appName, useMinutes, freezeMinutes)
      } catch (e: Exception) {
        onError("save failed: ${e.message}")
      }
    }
  }
}
