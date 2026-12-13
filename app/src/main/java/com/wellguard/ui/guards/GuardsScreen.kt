package com.wellguard.ui.guards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellguard.data.AppConfig
import com.wellguard.policy.InstalledApp
import com.wellguard.services.PendingChange
import com.wellguard.services.PendingNotifier
import com.wellguard.services.PendingRepository
import com.wellguard.ui.DelayedConfirmDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.wellguard.ui.SectionLabel
import com.wellguard.ui.WgBody
import com.wellguard.ui.WgButton
import com.wellguard.ui.WgButtonVariant
import com.wellguard.ui.WgCard
import com.wellguard.ui.WgHint
import com.wellguard.ui.WgMono
import com.wellguard.ui.WgPill
import com.wellguard.ui.WgTitle
import com.wellguard.ui.theme.LocalWgPalette
import com.wellguard.ui.theme.WgSpace

@Composable
fun GuardsScreen(viewModel: GuardsViewModel, onError: (String?) -> Unit) {
  val palette = LocalWgPalette.current
  val configs by viewModel.configs.collectAsState()
  val running by viewModel.runningPackages.collectAsState()
  var pickerOpen by rememberSaveable { mutableStateOf(false) }
  val pending by viewModel.pending.collectAsState()
  var confirmStopFor by remember { mutableStateOf<AppConfig?>(null) }
  var confirmRemoveFor by remember { mutableStateOf<AppConfig?>(null) }

  if (pickerOpen) {
    AddAppScreen(
      viewModel = viewModel,
      existingPackages = configs.map { it.packageName }.toSet(),
      onClose = { pickerOpen = false },
      onError = onError,
    )
    return
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg),
    contentPadding = PaddingValues(WgSpace.lg),
    verticalArrangement = Arrangement.spacedBy(WgSpace.md),
  ) {
    item { WgTitle("Guards") }
    item {
      WgHint("Each guarded app runs a use → freeze cycle. During freeze it's blocked at the OS level and can't be opened.")
    }
    val guardPending = pending.filter {
      it.type == PendingChange.Type.STOP_CYCLE || it.type == PendingChange.Type.REMOVE_GUARD
    }
    if (guardPending.isNotEmpty()) {
      item {
        WgCard {
          SectionLabel("Queued changes")
          guardPending.forEach { change ->
            WgHint("${PendingNotifier.describe(change)} · takes effect ${formatDelayDate(change.effectiveAt)}")
          }
          WgHint("Queued changes cannot be cancelled.")
        }
      }
    }
    if (configs.isEmpty()) {
      item {
        WgCard {
          SectionLabel("No apps guarded")
          WgHint("Add an app to set its use and freeze windows.")
        }
      }
    }
    items(configs, key = { it.packageName }) { config ->
      ConfigRow(
        config = config,
        running = running.contains(config.packageName),
        onStart = { viewModel.startCycle(config) { onError(it) } },
        onStop = { confirmStopFor = config },
        onRemove = { confirmRemoveFor = config },
        pendingStop = pending.firstOrNull {
          it.type == PendingChange.Type.STOP_CYCLE && it.packageName == config.packageName
        },
        pendingRemove = pending.firstOrNull {
          it.type == PendingChange.Type.REMOVE_GUARD && it.packageName == config.packageName
        },
      )
    }
    item {
      WgButton(
        label = "+  Add app",
        onClick = { pickerOpen = true },
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
  confirmStopFor?.let { config ->
    DelayedConfirmDialog(
      title = "Delay stopping ${config.appName}?",
      body = "Stopping is queued for 7 days, until ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. The cycle keeps running until then. This cannot be cancelled.",
      confirmLabel = "Queue stop",
      onDismiss = { confirmStopFor = null },
      onConfirm = {
        viewModel.requestStop(config) { onError(it) }
        confirmStopFor = null
      },
    )
  }

  confirmRemoveFor?.let { config ->
    DelayedConfirmDialog(
      title = "Delay removing ${config.appName}?",
      body = "Removal is queued for 7 days, until ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. The guard and any running cycle stay in place until then. This cannot be cancelled.",
      confirmLabel = "Queue removal",
      onDismiss = { confirmRemoveFor = null },
      onConfirm = {
        viewModel.requestRemove(config) { onError(it) }
        confirmRemoveFor = null
      },
    )
  }
}

@Composable
private fun ConfigRow(
  config: AppConfig,
  running: Boolean,
  pendingStop: PendingChange?,
  pendingRemove: PendingChange?,
  onStart: () -> Unit,
  onStop: () -> Unit,
  onRemove: () -> Unit,
) {
  WgCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        WgBody(config.appName, fontWeight = FontWeight.SemiBold)
        WgMono(config.packageName)
      }
      WgPill(label = if (running) "running" else "stopped", on = running)
    }
    WgHint("use ${formatMinutes(config.useWindowMinutes)}m · freeze ${formatMinutes(config.freezeWindowMinutes)}m")
    if (pendingStop != null) {
      WgHint("Stop queued · takes effect ${formatDelayDate(pendingStop.effectiveAt)}")
    }
    if (pendingRemove != null) {
      WgHint("Removal queued · takes effect ${formatDelayDate(pendingRemove.effectiveAt)}")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
      if (running) {
        WgButton(
          label = "Stop",
          onClick = onStop,
          modifier = Modifier.weight(1f),
          variant = WgButtonVariant.Ghost,
        )
      } else {
        WgButton(
          label = "Start",
          onClick = onStart,
          modifier = Modifier.weight(1f),
        )
      }
      WgButton(
        label = "Remove",
        onClick = onRemove,
        modifier = Modifier.weight(1f),
        variant = WgButtonVariant.Danger,
      )
    }
  }
}

@Composable
private fun AddAppScreen(
  viewModel: GuardsViewModel,
  existingPackages: Set<String>,
  onClose: () -> Unit,
  onError: (String?) -> Unit,
) {
  val palette = LocalWgPalette.current
  val apps by viewModel.apps.collectAsState()
  val loading by viewModel.loadingApps.collectAsState()
  var picked by remember { mutableStateOf<InstalledApp?>(null) }
  var useMin by rememberSaveable { mutableStateOf("10") }
  var freezeMin by rememberSaveable { mutableStateOf("60") }

  LaunchedEffect(Unit) {
    viewModel.loadAppsIfEmpty { onError(it) }
  }

  fun resetAndClose() {
    picked = null
    useMin = "10"
    freezeMin = "60"
    onClose()
  }

  fun handleSave() {
    val choice = picked ?: return
    val useNum = useMin.toDoubleOrNull()
    if (useNum == null || useNum <= 0) {
      onError("use minutes must be > 0")
      return
    }
    val freezeNum = freezeMin.toDoubleOrNull()
    if (freezeNum == null || freezeNum <= 0) {
      onError("freeze minutes must be > 0")
      return
    }
    viewModel.saveConfig(choice.packageName, choice.appName, useNum, freezeNum) { onError(it) }
    resetAndClose()
  }

  val pickable = apps.filter { it.packageName !in existingPackages }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(WgSpace.lg),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      WgTitle(if (picked == null) "Pick an app" else "Configure cycle")
      Text(
        text = "Cancel",
        fontSize = 15.sp,
        color = palette.textMuted,
        modifier = Modifier.clickable { resetAndClose() },
      )
    }
    HorizontalDivider(color = palette.border, thickness = 0.5.dp)

    if (picked == null) {
      when {
        loading -> BoxHint("loading apps…")
        pickable.isEmpty() -> BoxHint("All launchable apps are already guarded.")
        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
          items(pickable, key = { it.packageName }) { app ->
            Column {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { picked = app }
                  .padding(horizontal = WgSpace.lg, vertical = WgSpace.md),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  WgBody(app.appName, fontWeight = FontWeight.Medium)
                  WgMono(app.packageName)
                }
                if (app.isSystem) {
                  SectionLabel("system")
                }
              }
              HorizontalDivider(color = palette.border, thickness = 0.5.dp)
            }
          }
        }
      }
    } else {
      val choice = picked!!
      Column(
        modifier = Modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(WgSpace.lg),
        verticalArrangement = Arrangement.spacedBy(WgSpace.md),
      ) {
        WgCard {
          WgBody(choice.appName, fontWeight = FontWeight.SemiBold)
          WgMono(choice.packageName)
        }
        WgCard {
          SectionLabel("Use window (minutes)")
          MinutesField(value = useMin, onValueChange = { useMin = it }, placeholder = "10")
          WgHint("How long the app stays usable each cycle. Decimals OK (0.333 ≈ 20s).")
        }
        WgCard {
          SectionLabel("Freeze window (minutes)")
          MinutesField(value = freezeMin, onValueChange = { freezeMin = it }, placeholder = "60")
          WgHint("How long the app is blocked between use windows.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
          WgButton(
            label = "Back",
            onClick = { picked = null },
            modifier = Modifier.weight(1f),
            variant = WgButtonVariant.Ghost,
          )
          WgButton(
            label = "Save",
            onClick = { handleSave() },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun BoxHint(text: String) {
  androidx.compose.foundation.layout.Box(modifier = Modifier.padding(WgSpace.lg)) {
    WgHint(text)
  }
}

@Composable
private fun MinutesField(value: String, onValueChange: (String) -> Unit, placeholder: String) {
  val palette = LocalWgPalette.current
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = Modifier.fillMaxWidth(),
    placeholder = { Text(placeholder, color = palette.textFaint) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    colors = OutlinedTextFieldDefaults.colors(
      focusedBorderColor = palette.border,
      unfocusedBorderColor = palette.border,
      focusedContainerColor = palette.surfaceAlt,
      unfocusedContainerColor = palette.surfaceAlt,
      focusedTextColor = palette.text,
      unfocusedTextColor = palette.text,
    ),
  )
}

private fun formatMinutes(value: Double): String =
  if (value == value.toInt().toDouble()) value.toInt().toString() else value.toString()

private fun formatDelayDate(epochMs: Long): String =
  SimpleDateFormat("d MMM", Locale.US).format(Date(epochMs))
