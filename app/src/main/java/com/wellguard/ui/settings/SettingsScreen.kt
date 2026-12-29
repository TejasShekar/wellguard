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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wellguard.services.ClockText
import com.wellguard.services.PendingChange
import com.wellguard.services.PendingRepository
import com.wellguard.ui.DelayedConfirmDialog
import com.wellguard.ui.home.StatusViewModel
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
fun SettingsScreen(
  statusViewModel: StatusViewModel,
  onError: (String?) -> Unit,
  onRefresh: () -> Unit,
  onOpenDontKillMyApp: () -> Unit,
) {
  val palette = LocalWgPalette.current
  val pending by statusViewModel.pending.collectAsStateWithLifecycle()
  val removal = pending.firstOrNull { it.type == PendingChange.Type.REMOVE_APP }
  val clock = ClockText.of(LocalContext.current)
  var confirmRemove by remember { mutableStateOf(false) }

  if (confirmRemove) {
    val day = clock.date(System.currentTimeMillis() + PendingRepository.DELAY_MS)
    DelayedConfirmDialog(
      title = "Remove WellGuard in 7 days?",
      body = "On $day all guards and Zen stop, all apps open again, and you can uninstall WellGuard. Your rules stay on until then. This cannot be cancelled.",
      confirmLabel = "Queue removal",
      onDismiss = { confirmRemove = false },
      onConfirm = {
        onError(null)
        statusViewModel.requestRemoveApp { onError(it) }
        confirmRemove = false
      },
    )
  }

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
      SectionLabel("Clock")
      WgHint("While you have a rule or a waiting change, Android's date and time settings are locked and the phone sets the time by itself. Otherwise, moving the date forward would skip the 7 days.")
    }

    WgCard {
      SectionLabel("Remove WellGuard")
      if (removal != null) {
        WgBody("WellGuard will be removed ${clock.date(removal.effectiveAt)}.", fontWeight = FontWeight.SemiBold)
        WgHint("Your rules stay on until then. After that you get a notification to uninstall the app.")
      } else {
        WgHint("Android can't uninstall WellGuard while it controls the phone. Ask here, and after 7 days it frees all apps, gives up control, and lets you uninstall it.")
        WgButton(
          label = "Remove WellGuard",
          onClick = { confirmRemove = true },
          modifier = Modifier.fillMaxWidth(),
          variant = WgButtonVariant.Danger,
        )
      }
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
