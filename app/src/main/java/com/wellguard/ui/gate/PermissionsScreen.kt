package com.wellguard.ui.gate

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.wellguard.ui.WgButton
import com.wellguard.ui.WgButtonVariant
import com.wellguard.ui.WgCard
import com.wellguard.ui.WgHint
import com.wellguard.ui.theme.LocalWgPalette
import com.wellguard.ui.theme.WgRadius
import com.wellguard.ui.theme.WgSpace
import com.wellguard.ui.WgTitle

const val ADB_DO_CMD =
  "adb shell dpm set-device-owner com.wellguard/.receivers.DeviceAdminReceiver"

val DO_PREREQS = listOf(
  "No Google accounts signed in (Settings → Passwords & accounts)",
  "No work profile (employer MDM)",
  "No guest user, private space, or cloned app profile",
)

@Composable
fun PermissionsScreen(gate: GateState, viewModel: GateViewModel) {
  val palette = LocalWgPalette.current
  val notifLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) {
    viewModel.refresh()
  }
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg)
      .verticalScroll(rememberScrollState())
      .padding(WgSpace.lg),
    verticalArrangement = Arrangement.spacedBy(WgSpace.md),
  ) {
    WgTitle("Setup")
    WgHint("WellGuard needs these before enforcement can run.")

    WgCard {
      GateRow(
        granted = gate.deviceOwner,
        title = "Device Owner",
        hint = "Run the ADB command below once from your computer. It will fail if any of these exist — remove them first:",
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(WgSpace.xs)) {
          DO_PREREQS.forEach { item -> WgHint("• $item") }
        }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceAlt, RoundedCornerShape(WgRadius.sm))
            .padding(WgSpace.md),
        ) {
          SelectionContainer {
            Text(
              text = ADB_DO_CMD,
              fontFamily = FontFamily.Monospace,
              fontSize = 12.sp,
              color = palette.text,
            )
          }
        }
        WgButton(
          label = "Re-check",
          onClick = { viewModel.refresh() },
          modifier = Modifier.fillMaxWidth(),
          variant = WgButtonVariant.Ghost,
        )
      }
    }

    WgCard {
      GateRow(
        granted = gate.postNotifications,
        title = "Notifications",
        hint = "For the cycle foreground notification + pre-freeze warnings.",
      ) {
        WgButton(
          label = "Grant",
          onClick = {
            if (Build.VERSION.SDK_INT >= 33) {
              notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
          },
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    WgCard {
      GateRow(
        granted = gate.usageStats,
        title = "Usage Access",
        hint = "Reads per-app foreground time (used by insights later).",
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
          WgButton(
            label = "Open Settings",
            onClick = { viewModel.openUsageSettings() },
            modifier = Modifier.weight(1f),
          )
          WgButton(
            label = "Re-check",
            onClick = { viewModel.refresh() },
            modifier = Modifier.weight(1f),
            variant = WgButtonVariant.Ghost,
          )
        }
      }
    }

    WgCard {
      GateRow(
        granted = gate.batteryOptIgnored,
        title = "Battery Optimization",
        hint = "Unrestricted power keeps enforcement alive through Doze. Aggressive OEMs (OnePlus, Xiaomi, Samsung) need extra per-device steps.",
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
          WgButton(
            label = "Whitelist",
            onClick = { viewModel.requestBatteryOpt() },
            modifier = Modifier.weight(1f),
          )
          WgButton(
            label = "OEM steps",
            onClick = { viewModel.openDontKillMyApp() },
            modifier = Modifier.weight(1f),
            variant = WgButtonVariant.Ghost,
          )
        }
        WgButton(
          label = "Re-check",
          onClick = { viewModel.refresh() },
          modifier = Modifier.fillMaxWidth(),
          variant = WgButtonVariant.Ghost,
        )
      }
    }
  }
}

@Composable
private fun GateRow(
  granted: Boolean,
  title: String,
  hint: String,
  content: @Composable () -> Unit,
) {
  val palette = LocalWgPalette.current
  Column(verticalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
    Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
      Text(
        text = if (granted) "✓" else "○",
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = if (granted) palette.text else palette.textFaint,
      )
      Text(
        text = title,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.text,
      )
    }
    if (!granted) {
      WgHint(hint)
      content()
    }
  }
}
