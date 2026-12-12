package com.wellguard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import com.wellguard.ui.AppShell
import com.wellguard.ui.gate.GateViewModel
import com.wellguard.ui.guards.GuardsViewModel
import com.wellguard.ui.theme.WellGuardTheme

class MainActivity : ComponentActivity() {

  private lateinit var gateViewModel: GateViewModel
  private lateinit var guardsViewModel: GuardsViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    gateViewModel = ViewModelProvider(this)[GateViewModel::class.java]
    guardsViewModel = ViewModelProvider(this)[GuardsViewModel::class.java]
    setContent {
      WellGuardTheme {
        AppShell(gateViewModel = gateViewModel, guardsViewModel = guardsViewModel)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    if (::gateViewModel.isInitialized) {
      gateViewModel.refresh()
    }
  }
}
