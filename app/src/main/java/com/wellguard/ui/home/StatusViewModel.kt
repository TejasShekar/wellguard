package com.wellguard.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellguard.WellGuardApp
import com.wellguard.services.PendingChange
import com.wellguard.services.Status
import com.wellguard.services.StatusText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** The live status shown on Home, Guards and Zen. */
class StatusViewModel(application: Application) : AndroidViewModel(application) {

  private val container = (application as WellGuardApp).container

  /** Read again every second while a screen is visible, so times and freezes stay true. */
  val status: StateFlow<Status?> = flow {
    while (true) {
      emit(container.status.read())
      delay(1_000)
    }
  }.flowOn(Dispatchers.IO)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

  val pending: StateFlow<List<PendingChange>> = container.pending.pending

  fun requestRemoveApp(onError: (String) -> Unit) {
    runCatching { container.pending.requestRemoveApp() }
      .onFailure { onError("remove request failed: ${it.message}") }
  }

  fun text(): StatusText = container.status.text()

  fun appName(packageName: String): String = container.status.appName(packageName)
}
