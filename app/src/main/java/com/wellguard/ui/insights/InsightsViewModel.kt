package com.wellguard.ui.insights

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellguard.WellGuardApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class InsightsRange(val label: String, val windowMs: Long) {
  TODAY("Today", 24L * 60 * 60 * 1000),
  WEEK("7 days", 7L * 24 * 60 * 60 * 1000),
}

data class UsageRow(
  val packageName: String,
  val appName: String,
  val totalMs: Long,
  val isSystem: Boolean,
)

class InsightsViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as WellGuardApp).container

  private val _range = MutableStateFlow(InsightsRange.TODAY)
  val range: StateFlow<InsightsRange> = _range.asStateFlow()

  private val _rows = MutableStateFlow<List<UsageRow>>(emptyList())
  val rows: StateFlow<List<UsageRow>> = _rows.asStateFlow()

  private val _loading = MutableStateFlow(true)
  val loading: StateFlow<Boolean> = _loading.asStateFlow()

  private val _hasPermission = MutableStateFlow(true)
  val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

  private val _error = MutableStateFlow<String?>(null)
  val error: StateFlow<String?> = _error.asStateFlow()

  init {
    load()
  }

  fun selectRange(range: InsightsRange) {
    _range.value = range
    load()
  }

  fun load() {
    viewModelScope.launch {
      _loading.value = true
      _error.value = null
      try {
        val has = withContext(Dispatchers.IO) {
          container.usageStats.hasUsageStatsPermission()
        }
        _hasPermission.value = has
        if (!has) {
          _rows.value = emptyList()
          _loading.value = false
          return@launch
        }
        val now = System.currentTimeMillis()
        val from = now - _range.value.windowMs
        val records = withContext(Dispatchers.IO) {
          container.usageStats.getUsageStats(from, now)
        }
        val appsByPackage = withContext(Dispatchers.IO) {
          container.devicePolicy.getInstalledUserApps().associateBy { it.packageName }
        }
        val totals = records
          .filter { it.totalTimeInForegroundMs > 0 }
          .groupBy { it.packageName }
          .mapValues { (_, list) -> list.sumOf { it.totalTimeInForegroundMs } }
        _rows.value = totals.entries
          .sortedByDescending { it.value }
          .take(20)
          .map { (pkg, total) ->
            val app = appsByPackage[pkg]
            UsageRow(
              packageName = pkg,
              appName = app?.appName ?: pkg.substringAfterLast('.'),
              totalMs = total,
              isSystem = app?.isSystem ?: true,
            )
          }
      } catch (e: Exception) {
        _error.value = "usage stats failed: ${e.message}"
      } finally {
        _loading.value = false
      }
    }
  }
}
