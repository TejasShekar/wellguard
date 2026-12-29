package com.wellguard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.wellguard.services.LockoutFailsafe
import com.wellguard.services.TimerForegroundService
import com.wellguard.ui.AppShell
import com.wellguard.ui.gate.GateViewModel
import com.wellguard.ui.guards.GuardsViewModel
import com.wellguard.ui.home.StatusViewModel
import com.wellguard.ui.zen.ZenViewModel
import com.wellguard.ui.insights.InsightsViewModel
import com.wellguard.ui.theme.WellGuardTheme

class MainActivity : ComponentActivity() {

  private lateinit var gateViewModel: GateViewModel
  private lateinit var statusViewModel: StatusViewModel
  private lateinit var guardsViewModel: GuardsViewModel
  private lateinit var zenViewModel: ZenViewModel
  private lateinit var insightsViewModel: InsightsViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    gateViewModel = ViewModelProvider(this)[GateViewModel::class.java]
    statusViewModel = ViewModelProvider(this)[StatusViewModel::class.java]
    guardsViewModel = ViewModelProvider(this)[GuardsViewModel::class.java]
    zenViewModel = ViewModelProvider(this)[ZenViewModel::class.java]
    insightsViewModel = ViewModelProvider(this)[InsightsViewModel::class.java]
    setContent {
      WellGuardTheme {
        AppShell(gateViewModel = gateViewModel, statusViewModel = statusViewModel, guardsViewModel = guardsViewModel, zenViewModel = zenViewModel, insightsViewModel = insightsViewModel)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    if (LockoutFailsafe.run(this)) {
      // Enforcement stopped at some point; let the service catch up.
      val resume = Intent(this, TimerForegroundService::class.java)
        .putExtra(TimerForegroundService.EXTRA_ACTION, TimerForegroundService.ACTION_RESUME)
      ContextCompat.startForegroundService(this, resume)
    }
    if (::gateViewModel.isInitialized) {
      gateViewModel.refresh()
    }
  }
}
