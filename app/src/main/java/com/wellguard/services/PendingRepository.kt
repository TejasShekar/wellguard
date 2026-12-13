package com.wellguard.services

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class PendingRepository(context: Context) {

  private val appContext = context.applicationContext
  private val store = PendingChangeStore(appContext)

  private val _pending = MutableStateFlow(store.all())
  val pending: StateFlow<List<PendingChange>> = _pending.asStateFlow()

  private val changeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
    _pending.value = store.all()
  }

  init {
    store.addChangeListener(changeListener)
    PendingNotifier.ensureChannel(appContext)
    if (_pending.value.isNotEmpty()) {
      PendingNotifier.show(appContext, _pending.value)
    }
  }

  fun requestStopCycle(packageName: String) {
    enqueue(PendingChange.Type.STOP_CYCLE, packageName, null)
  }

  fun requestRemoveGuard(packageName: String) {
    enqueue(PendingChange.Type.REMOVE_GUARD, packageName, null)
  }

  fun requestSaveZen(schedule: ZenSchedule) {
    enqueue(PendingChange.Type.SAVE_ZEN, null, schedule.toJson())
  }

  fun requestClearZen() {
    enqueue(PendingChange.Type.CLEAR_ZEN, null, null)
  }

  fun requestEndZenNow() {
    enqueue(PendingChange.Type.END_ZEN_NOW, null, null)
  }

  fun requestCreateProfile(schedule: ZenSchedule) {
    enqueue(PendingChange.Type.CREATE_PROFILE, null, schedule.toJson())
  }

  fun requestSwitchProfile(profileId: String) {
    enqueue(PendingChange.Type.SWITCH_PROFILE, null, profileId)
  }

  fun requestDeleteProfile(profileId: String) {
    enqueue(PendingChange.Type.DELETE_PROFILE, null, profileId)
  }

  fun pendingFor(type: PendingChange.Type, packageName: String?): PendingChange? =
    _pending.value.firstOrNull { it.type == type && it.packageName == packageName }

  private fun enqueue(type: PendingChange.Type, packageName: String?, payload: String?) {
    val now = System.currentTimeMillis()
    val change = PendingChange(
      id = UUID.randomUUID().toString(),
      type = type,
      packageName = packageName,
      payload = payload,
      requestedAt = now,
      effectiveAt = now + DELAY_MS,
    )
    store.save(change)
    _pending.value = store.all()
    PendingNotifier.show(appContext, _pending.value)
    armAlarmInService()
  }

  private fun armAlarmInService() {
    val intent = Intent(appContext, TimerForegroundService::class.java).apply {
      putExtra(TimerForegroundService.EXTRA_ACTION, TimerForegroundService.ACTION_PENDING_ARM)
    }
    ContextCompat.startForegroundService(appContext, intent)
  }

  companion object {
    const val DELAY_MS: Long = 7L * 24 * 60 * 60 * 1000
  }
}
