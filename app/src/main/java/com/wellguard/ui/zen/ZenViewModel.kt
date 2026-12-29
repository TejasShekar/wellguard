package com.wellguard.ui.zen

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellguard.WellGuardApp
import com.wellguard.policy.InstalledApp
import com.wellguard.services.ZenSchedule
import com.wellguard.services.PendingChange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ZenViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as WellGuardApp).container

  val schedule: StateFlow<ZenSchedule?> = container.zen.schedule
  val pending: StateFlow<List<PendingChange>> = container.pending.pending
  val profiles: StateFlow<List<ZenSchedule>> = container.zen.profiles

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
      if (profiles.value.isEmpty()) {
        container.zen.saveFirstSchedule(schedule)
      } else {
        container.pending.requestSaveZen(schedule)
      }
    } catch (e: Exception) {
      onError("save Zen schedule failed: ${e.message}")
    }
  }

  fun clearSchedule(onError: (String) -> Unit) {
    try {
      if (this.schedule.value != null) {
        container.pending.requestClearZen()
      }
    } catch (e: Exception) {
      onError("clear Zen schedule failed: ${e.message}")
    }
  }

  fun testStart(onError: (String) -> Unit) {
    if (schedule.value == null) {
      onError("Save a Zen schedule first")
      return
    }
    try {
      if (!container.zen.startZenNow(1.0)) {
        onError("Zen is already on, so the test was skipped")
      }
    } catch (e: Exception) {
      onError("start Zen now failed: ${e.message}")
    }
  }

  fun stopTest(onError: (String) -> Unit) {
    runCatching { container.zen.stopTest() }.onFailure { onError("stop test failed: ${it.message}") }
  }

  /** The schedule that was just undone, so the form can offer it again to fix. */
  var undone: ZenSchedule? = null
    private set

  fun undoFirstSave(onError: (String) -> Unit) {
    undone = schedule.value
    runCatching { container.zen.undoFirstSave() }.onFailure { onError("undo failed: ${it.message}") }
  }

  fun createProfile(schedule: ZenSchedule, onError: (String) -> Unit) {
    try {
      if (profiles.value.isEmpty()) {
        container.zen.saveFirstSchedule(schedule)
      } else {
        container.pending.requestCreateProfile(schedule)
        container.pending.requestSwitchProfile(schedule.id)
      }
    } catch (e: Exception) {
      onError("queue Zen profile failed: ${e.message}")
    }
  }

  fun switchProfile(profileId: String, onError: (String) -> Unit) {
    try {
      container.pending.requestSwitchProfile(profileId)
    } catch (e: Exception) {
      onError("queue profile switch failed: ${e.message}")
    }
  }

  fun deleteProfile(profileId: String, onError: (String) -> Unit) {
    try {
      container.pending.requestDeleteProfile(profileId)
    } catch (e: Exception) {
      onError("queue profile delete failed: ${e.message}")
    }
  }
}
