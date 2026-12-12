package com.wellguard.ui.zen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellguard.services.ZenSchedule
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

private val DAY_LABELS = listOf("S", "M", "T", "W", "T", "F", "S")

private fun formatHHMM(minuteOfDay: Int): String =
  "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)

@Composable
fun ZenScreen(viewModel: ZenViewModel, onError: (String?) -> Unit) {
  val palette = LocalWgPalette.current
  val saved by viewModel.schedule.collectAsState()
  val zenActive by viewModel.isActive.collectAsState()
  val apps by viewModel.apps.collectAsState()
  val loadingApps by viewModel.loadingApps.collectAsState()

  var allowed by remember { mutableStateOf<Set<String>>(emptySet()) }
  var startMinute by remember { mutableIntStateOf(23 * 60) }
  var endMinute by remember { mutableIntStateOf(9 * 60) }
  var days by remember { mutableStateOf<Set<Int>>(emptySet()) }
  var allowBrowser by remember { mutableStateOf(false) }
  var isActive by remember { mutableStateOf(false) }
  var hydrated by remember { mutableStateOf(false) }
  var showStartPicker by remember { mutableStateOf(false) }
  var showEndPicker by remember { mutableStateOf(false) }

  LaunchedEffect(saved) {
    val schedule = saved
    if (schedule != null && !hydrated) {
      allowed = schedule.allowedPackages.toSet()
      startMinute = schedule.startMinuteOfDay
      endMinute = schedule.endMinuteOfDay
      days = schedule.daysOfWeek.toSet()
      allowBrowser = schedule.allowBrowser
      isActive = schedule.isActive
      hydrated = true
    }
  }

  LaunchedEffect(Unit) {
    viewModel.loadAppsIfEmpty { onError(it) }
  }

  fun buildSchedule(): ZenSchedule? {
    if (allowed.isEmpty()) {
      onError("Pick at least one allowed app")
      return null
    }
    return ZenSchedule(
      startMinuteOfDay = startMinute,
      endMinuteOfDay = endMinute,
      daysOfWeek = days.sorted(),
      allowedPackages = allowed.toList(),
      allowBrowser = allowBrowser,
      isActive = isActive,
    )
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg),
    contentPadding = PaddingValues(WgSpace.lg),
    verticalArrangement = Arrangement.spacedBy(WgSpace.md),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        WgTitle("Zen mode")
        WgPill(label = if (zenActive) "active" else "idle", on = zenActive)
      }
    }
    item {
      WgHint("During the window only the apps you allow stay usable — everything else is suspended. Keeps the phone \"basic\" so mornings don't start on a scroll.")
    }
    item {
      WgCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          SectionLabel("Enable schedule")
          Switch(
            checked = isActive,
            onCheckedChange = { isActive = it },
            colors = SwitchDefaults.colors(
              checkedTrackColor = palette.fill,
              checkedThumbColor = palette.surface,
              uncheckedTrackColor = palette.fillMuted,
              uncheckedThumbColor = palette.surface,
              uncheckedBorderColor = palette.border,
            ),
          )
        }
        WgHint("When on, Zen engages automatically during the window below.")
      }
    }
    item {
      WgCard {
        Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
          Column(modifier = Modifier.weight(1f)) {
            SectionLabel("Start")
            OutlinedButton(
              onClick = { showStartPicker = true },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = formatHHMM(startMinute),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontSize = 15.sp,
                color = palette.text,
              )
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            SectionLabel("End")
            OutlinedButton(
              onClick = { showEndPicker = true },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = formatHHMM(endMinute),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontSize = 15.sp,
                color = palette.text,
              )
            }
          }
        }
        WgHint("End before start = crosses midnight.")
      }
    }
    item {
      WgCard {
        SectionLabel("Days (none = every day)")
        Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
          DAY_LABELS.forEachIndexed { index, label ->
            val on = days.contains(index)
            Box(
              modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (on) palette.fill else Color.Transparent)
                .border(
                  width = 0.5.dp,
                  color = if (on) palette.fill else palette.border,
                  shape = CircleShape,
                )
                .clickable {
                  days = if (on) days - index else days + index
                },
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (on) palette.onFill else palette.textMuted,
              )
            }
          }
        }
      }
    }
    item {
      WgCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            SectionLabel("Allow browser")
            WgHint("Off = the browser is blocked too (recommended).")
          }
          Switch(
            checked = allowBrowser,
            onCheckedChange = { allowBrowser = it },
            colors = SwitchDefaults.colors(
              checkedTrackColor = palette.fill,
              checkedThumbColor = palette.surface,
              uncheckedTrackColor = palette.fillMuted,
              uncheckedThumbColor = palette.surface,
              uncheckedBorderColor = palette.border,
            ),
          )
        }
      }
    }
    item {
      WgCard {
        SectionLabel("Allowlist (${allowed.size} selected)")
        WgHint("Pick the apps that stay usable — calls, messages, camera, etc.")
        if (loadingApps) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = WgSpace.sm),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(color = palette.textMuted)
          }
        }
        Column {
          apps.forEach { app ->
            val on = allowed.contains(app.packageName)
            Column {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable {
                    allowed = if (on) allowed - app.packageName else allowed + app.packageName
                  }
                  .padding(vertical = WgSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(
                  checked = on,
                  onCheckedChange = {
                    allowed = if (on) allowed - app.packageName else allowed + app.packageName
                  },
                )
                Column(modifier = Modifier.weight(1f)) {
                  WgBody(app.appName)
                  WgMono(app.packageName)
                }
              }
              HorizontalDivider(color = palette.border, thickness = 0.5.dp)
            }
          }
        }
      }
    }
    item {
      WgButton(
        label = "Save schedule",
        onClick = {
          onError(null)
          buildSchedule()?.let { schedule ->
            viewModel.saveSchedule(schedule) { onError(it) }
          }
        },
        modifier = Modifier.fillMaxWidth(),
      )
    }
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
        WgButton(
          label = "Test: start 1 min",
          onClick = {
            onError(null)
            buildSchedule()?.let { schedule ->
              viewModel.testStart(schedule) { onError(it) }
            }
          },
          modifier = Modifier.weight(1f),
          variant = WgButtonVariant.Ghost,
        )
        WgButton(
          label = "End now",
          onClick = {
            onError(null)
            viewModel.endZenNow { onError(it) }
          },
          modifier = Modifier.weight(1f),
          variant = WgButtonVariant.Ghost,
        )
      }
    }
    item {
      WgButton(
        label = "Clear schedule",
        onClick = {
          onError(null)
          viewModel.clearSchedule { onError(it) }
          allowed = emptySet()
          days = emptySet()
          isActive = false
          allowBrowser = false
        },
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Danger,
      )
    }
  }

  if (showStartPicker) {
    ZenTimePickerDialog(
      initialMinute = startMinute,
      title = "Start",
      onDismiss = { showStartPicker = false },
      onConfirm = { minute ->
        startMinute = minute
        showStartPicker = false
      },
    )
  }

  if (showEndPicker) {
    ZenTimePickerDialog(
      initialMinute = endMinute,
      title = "End",
      onDismiss = { showEndPicker = false },
      onConfirm = { minute ->
        endMinute = minute
        showEndPicker = false
      },
    )
  }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ZenTimePickerDialog(
  initialMinute: Int,
  title: String,
  onDismiss: () -> Unit,
  onConfirm: (Int) -> Unit,
) {
  val state = rememberTimePickerState(
    initialHour = initialMinute / 60,
    initialMinute = initialMinute % 60,
    is24Hour = true,
  )
  AlertDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) {
        Text("OK")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
    title = { Text(title) },
    text = { TimePicker(state = state) },
  )
}
