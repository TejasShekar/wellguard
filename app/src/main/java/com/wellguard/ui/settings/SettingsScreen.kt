package com.wellguard.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wellguard.ui.SectionLabel
import com.wellguard.ui.WgBody
import com.wellguard.ui.WgButton
import com.wellguard.ui.WgButtonVariant
import com.wellguard.ui.WgCard
import com.wellguard.ui.WgHint
import com.wellguard.ui.WgMono
import com.wellguard.ui.WgTitle
import com.wellguard.ui.gate.ADB_DO_CMD
import com.wellguard.ui.theme.LocalWgPalette
import com.wellguard.ui.theme.WgSpace
import androidx.compose.ui.text.font.FontWeight

@Composable
fun SettingsScreen(onRefresh: () -> Unit, onOpenDontKillMyApp: () -> Unit) {
  val palette = LocalWgPalette.current
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg)
      .verticalScroll(rememberScrollState())
      .padding(WgSpace.lg),
    verticalArrangement = Arrangement.spacedBy(WgSpace.md),
  ) {
    WgTitle("Settings")

    WgCard {
      SectionLabel("Permissions")
      WgHint("If enforcement stops working, re-check that Device Owner, notifications, usage access and battery optimization are all still granted.")
      WgButton(
        label = "Re-check permissions",
        onClick = onRefresh,
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Ghost,
      )
    }

    WgCard {
      SectionLabel("Keeping it alive")
      WgHint("Aggressive OEMs kill background services. If cycles or Zen stop firing, follow the per-device steps to fully whitelist WellGuard.")
      WgButton(
        label = "Open dontkillmyapp.com",
        onClick = onOpenDontKillMyApp,
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Ghost,
      )
    }

    WgCard {
      SectionLabel("Device Owner command")
      WgHint("For reference — run once from a computer over ADB:")
      WgMono(ADB_DO_CMD)
    }

    WgCard {
      SectionLabel("About")
      WgBody("WellGuard", fontWeight = FontWeight.SemiBold)
      WgHint("A friction-based digital wellbeing tool. Blocks apps at the OS level so the wall can't be walked around — not even by uninstalling. Open source, GPL-3.0.")
      WgMono("alpha")
    }
  }
}
