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
        onStop = { viewModel.stopCycle(config) { onError(it) } },
        onRemove = { viewModel.remove(config) { onError(it) } },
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
}

@Composable
private fun ConfigRow(
  config: AppConfig,
  running: Boolean,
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
