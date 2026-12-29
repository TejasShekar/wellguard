package com.wellguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellguard.ui.gate.GateViewModel
import com.wellguard.ui.gate.PermissionsScreen
import com.wellguard.ui.guards.GuardsScreen
import com.wellguard.ui.guards.GuardsViewModel
import com.wellguard.ui.home.HomeScreen
import com.wellguard.ui.home.StatusViewModel
import com.wellguard.ui.zen.ZenScreen
import com.wellguard.ui.zen.ZenViewModel
import com.wellguard.ui.insights.InsightsScreen
import com.wellguard.ui.insights.InsightsViewModel
import com.wellguard.ui.settings.SettingsScreen
import com.wellguard.ui.theme.LocalWgPalette
import com.wellguard.ui.theme.WgSpace

private enum class Tab { Home, Guards, Zen, Insights, Settings }

@Composable
fun AppShell(gateViewModel: GateViewModel, statusViewModel: StatusViewModel, guardsViewModel: GuardsViewModel, zenViewModel: ZenViewModel, insightsViewModel: InsightsViewModel) {
  val palette = LocalWgPalette.current
  val gate by gateViewModel.gate.collectAsState()
  var error by rememberSaveable { mutableStateOf<String?>(null) }
  var tab by rememberSaveable { mutableStateOf(Tab.Home) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg)
      // Android 15+ draws apps behind the system bars; on older versions this adds nothing.
      .systemBarsPadding(),
  ) {
    Box(modifier = Modifier.weight(1f)) {
      when {
        gate == null -> Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(color = palette.textMuted)
        }
        gate?.allGranted == false -> PermissionsScreen(gate!!, gateViewModel)
        else -> when (tab) {
          Tab.Home -> HomeScreen(
            viewModel = statusViewModel,
            onOpenGuards = { tab = Tab.Guards },
            onOpenZen = { tab = Tab.Zen },
          )
          Tab.Guards -> GuardsScreen(viewModel = guardsViewModel, statusViewModel = statusViewModel, onError = { error = it })
          Tab.Zen -> ZenScreen(viewModel = zenViewModel, statusViewModel = statusViewModel, onError = { error = it })
          Tab.Insights -> InsightsScreen(
            viewModel = insightsViewModel,
            onOpenUsageSettings = { gateViewModel.openUsageSettings() },
          )
          Tab.Settings -> SettingsScreen(
            statusViewModel = statusViewModel,
            onError = { error = it },
            onRefresh = { gateViewModel.refresh() },
            onOpenDontKillMyApp = { gateViewModel.openDontKillMyApp() },
          )
        }
      }
    }

    if (error != null && gate?.allGranted == true) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .padding(WgSpace.md)
          .border(0.5.dp, palette.danger)
          .clickable { error = null }
          .padding(WgSpace.md),
      ) {
        Text(
          text = error!!,
          fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
          fontSize = 12.sp,
          color = palette.danger,
        )
      }
    }

    if (gate?.allGranted == true) {
      TabBar(tab = tab, onChange = { tab = it })
    }
  }
}

@Composable
private fun TabBar(tab: Tab, onChange: (Tab) -> Unit) {
  val palette = LocalWgPalette.current
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .background(palette.surface)
      .border(width = 0.5.dp, color = palette.border),
  ) {
    Tab.entries.forEach { entry ->
      val selected = entry == tab
      Box(
        modifier = Modifier
          .weight(1f)
          .clickable { onChange(entry) }
          .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = entry.name,
          fontSize = 13.sp,
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
          color = if (selected) palette.text else palette.textFaint,
        )
      }
    }
  }
}


