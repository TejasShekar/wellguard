package com.wellguard.ui.zen

import android.content.Context
import android.text.format.DateFormat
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellguard.services.ZenSchedule
import com.wellguard.services.ZenTime
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.wellguard.services.PendingChange
import com.wellguard.services.PendingNotifier
import com.wellguard.services.PendingRepository
import com.wellguard.ui.DelayedConfirmDialog
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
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

private val DAY_LABELS = listOf("S", "M", "T", "W", "T", "F", "S")

/** Clock time the way the phone shows it, so 4:00 AM can't be mistaken for 4:00 PM. */
private fun formatMinuteOfDay(context: Context, minuteOfDay: Int): String {
  val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
  return LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    .format(DateTimeFormatter.ofPattern(pattern, Locale.US))
}

/** Same, with the weekday: "Wed 4:00 AM". */
private fun formatDayAndTime(context: Context, epochMs: Long): String {
  val pattern = if (DateFormat.is24HourFormat(context)) "EEE HH:mm" else "EEE h:mm a"
  return SimpleDateFormat(pattern, Locale.US).format(Date(epochMs))
}

@Composable
fun ZenScreen(viewModel: ZenViewModel, onError: (String?) -> Unit) {
  val palette = LocalWgPalette.current
  val saved by viewModel.schedule.collectAsState()
  val zenActive by viewModel.isActive.collectAsState()
  val sessionEndsAt by viewModel.sessionEndsAt.collectAsState()
  val context = LocalContext.current
  val pending by viewModel.pending.collectAsState()
  val profiles by viewModel.profiles.collectAsState()
  val apps by viewModel.apps.collectAsState()
  val loadingApps by viewModel.loadingApps.collectAsState()

  var allowed by remember { mutableStateOf<Set<String>>(emptySet()) }
  var startMinute by remember { mutableIntStateOf(23 * 60) }
  var endMinute by remember { mutableIntStateOf(9 * 60) }
  var days by remember { mutableStateOf<Set<Int>>(emptySet()) }
  var allowBrowser by remember { mutableStateOf(false) }
  var isActive by remember { mutableStateOf(false) }
  var loadedProfileId by remember { mutableStateOf<String?>(null) }
  var profileId by remember { mutableStateOf<String?>(null) }
  var profileName by remember { mutableStateOf("") }
  var confirmCreate by remember { mutableStateOf(false) }
  var confirmSwitchFor by remember { mutableStateOf<ZenSchedule?>(null) }
  var confirmDeleteFor by remember { mutableStateOf<ZenSchedule?>(null) }
  var showStartPicker by remember { mutableStateOf(false) }
  var showEndPicker by remember { mutableStateOf(false) }
  var confirmSave by remember { mutableStateOf(false) }
  var confirmClear by remember { mutableStateOf(false) }
  var confirmEnd by remember { mutableStateOf(false) }
  var queuedSchedule by remember { mutableStateOf<ZenSchedule?>(null) }

  LaunchedEffect(saved) {
    val schedule = saved
    if (schedule != null && schedule.id != loadedProfileId) {
      allowed = schedule.allowedPackages.toSet()
      startMinute = schedule.startMinuteOfDay
      endMinute = schedule.endMinuteOfDay
      days = schedule.daysOfWeek.toSet()
      allowBrowser = schedule.allowBrowser
      isActive = schedule.isActive
      profileId = schedule.id
      profileName = schedule.name
      loadedProfileId = schedule.id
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
      id = profileId ?: "default",
      name = profileName.ifBlank { "Default" },
    )
  }

  fun startNewProfile() {
    profileId = java.util.UUID.randomUUID().toString()
    profileName = "Profile ${profiles.size + 1}"
    allowed = emptySet()
    days = emptySet()
    allowBrowser = false
    isActive = false
    startMinute = 23 * 60
    endMinute = 9 * 60
    queuedSchedule = null
    confirmSave = false
    confirmCreate = false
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
        SectionLabel("Profiles")
        if (profiles.isEmpty()) {
          WgHint("No profiles yet. Save a schedule below to create your first one.")
        }
        profiles.forEach { profile ->
          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                WgBody(profile.name, fontWeight = FontWeight.SemiBold)
                WgMono(
                  (if (profile.isActive) "enabled · " else "inactive · ") +
                    "${profile.allowedPackages.size} allowed",
                )
              }
              if (saved?.id == profile.id) {
                WgPill(label = "active", on = true)
              } else {
                WgButton(
                  label = "Switch",
                  onClick = { confirmSwitchFor = profile },
                  variant = WgButtonVariant.Ghost,
                )
              }
            }
            TextButton(onClick = { confirmDeleteFor = profile }) {
              Text("Delete profile", color = LocalWgPalette.current.danger)
            }
          }
        }
        WgButton(
          label = "+  New profile",
          onClick = { startNewProfile() },
          modifier = Modifier.fillMaxWidth(),
          variant = WgButtonVariant.Ghost,
        )
        WgHint("Your first profile saves instantly. Creating, switching, deleting and editing profiles take effect after a 7-day delay.")
      }
    }
    item {
      WgCard {
        SectionLabel("Profile name")
        OutlinedTextField(
          value = profileName,
          onValueChange = { profileName = it },
          modifier = Modifier.fillMaxWidth(),
          placeholder = { Text("Profile name", color = palette.textFaint) },
          singleLine = true,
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
    }
    val zenPending = pending.filter {
      it.type == PendingChange.Type.SAVE_ZEN ||
        it.type == PendingChange.Type.CLEAR_ZEN ||
        it.type == PendingChange.Type.END_ZEN_NOW ||
        it.type == PendingChange.Type.CREATE_PROFILE ||
        it.type == PendingChange.Type.SWITCH_PROFILE ||
        it.type == PendingChange.Type.DELETE_PROFILE
    }
    if (zenPending.isNotEmpty()) {
      item {
        WgCard {
          SectionLabel("Queued changes")
          zenPending.forEach { change ->
            WgHint("${PendingNotifier.describe(change)} · takes effect ${formatDelayDate(change.effectiveAt)}")
          }
          WgHint("Queued changes cannot be cancelled.")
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
                text = formatMinuteOfDay(context, startMinute),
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
                text = formatMinuteOfDay(context, endMinute),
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
          val built = buildSchedule()
          if (built != null) {
            val isNewProfile = profiles.none { it.id == built.id }
            if (profiles.isEmpty() && saved == null) {
              viewModel.saveSchedule(built) { onError(it) }
            } else if (isNewProfile) {
              queuedSchedule = built
              confirmCreate = true
            } else {
              queuedSchedule = built
              confirmSave = true
            }
          }
        },
        modifier = Modifier.fillMaxWidth(),
      )
    }
    item {
      val endsAt = sessionEndsAt
      val schedule = saved
      WgHint(
        when {
          zenActive && endsAt != null ->
            "Zen is on until ${formatDayAndTime(context, endsAt)}. Frozen apps are grey on the home screen."
          schedule == null -> "Zen is off. Save a schedule first."
          !schedule.isActive -> "Zen is off, and the saved schedule is not enabled."
          else -> {
            val next = ZenTime.nextStartMillis(schedule, System.currentTimeMillis())
            "Zen is off now. Next start: ${formatDayAndTime(context, next)}."
          }
        },
      )
    }
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
        WgButton(
          label = "Test: start 1 min",
          onClick = {
            onError(null)
            viewModel.testStart { onError(it) }
          },
          modifier = Modifier.weight(1f),
          variant = WgButtonVariant.Ghost,
        )
        WgButton(
          label = "End now",
          onClick = {
            onError(null)
            confirmEnd = true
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
          if (saved != null) {
            confirmClear = true
          }
        },
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Danger,
      )
    }
  }

  if (confirmSave) {
    DelayedConfirmDialog(
      title = "Queue Zen change?",
      body = "Changes to an existing schedule take effect after 7 days, on ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. The current schedule stays in force until then. This cannot be cancelled.",
      confirmLabel = "Queue change",
      onDismiss = { confirmSave = false },
      onConfirm = {
        queuedSchedule?.let { schedule -> viewModel.saveSchedule(schedule) { onError(it) } }
        queuedSchedule = null
        confirmSave = false
      },
    )
  }

  if (confirmClear) {
    DelayedConfirmDialog(
      title = "Queue clearing Zen?",
      body = "Clearing the schedule is queued for 7 days, until ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. Zen stays armed until then. This cannot be cancelled.",
      confirmLabel = "Queue clear",
      onDismiss = { confirmClear = false },
      onConfirm = {
        viewModel.clearSchedule { onError(it) }
        allowed = emptySet()
        days = emptySet()
        isActive = false
        allowBrowser = false
        confirmClear = false
      },
    )
  }

  if (confirmEnd) {
    DelayedConfirmDialog(
      title = "Queue ending Zen?",
      body = "Ending the current Zen session is queued for 7 days, until ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. This session will end on its own long before then; the queued end applies to whatever session is active when it takes effect.",
      confirmLabel = "Queue end",
      onDismiss = { confirmEnd = false },
      onConfirm = {
        viewModel.endZenNow { onError(it) }
        confirmEnd = false
      },
    )
  }

  if (confirmCreate) {
    DelayedConfirmDialog(
      title = "Queue new profile?",
      body = "The new profile will be created and activated after 7 days, on ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. Your current profile stays in force until then. This cannot be cancelled.",
      confirmLabel = "Queue profile",
      onDismiss = { confirmCreate = false },
      onConfirm = {
        queuedSchedule?.let { schedule -> viewModel.createProfile(schedule) { onError(it) } }
        queuedSchedule = null
        confirmCreate = false
      },
    )
  }

  confirmSwitchFor?.let { profile ->
    DelayedConfirmDialog(
      title = "Queue switch to ${profile.name}?",
      body = "Switching profiles takes effect after 7 days, on ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. The current profile stays active until then. This cannot be cancelled.",
      confirmLabel = "Queue switch",
      onDismiss = { confirmSwitchFor = null },
      onConfirm = {
        viewModel.switchProfile(profile.id) { onError(it) }
        confirmSwitchFor = null
      },
    )
  }

  confirmDeleteFor?.let { profile ->
    DelayedConfirmDialog(
      title = "Queue deleting ${profile.name}?",
      body = "Deleting this profile takes effect after 7 days, on ${formatDelayDate(System.currentTimeMillis() + PendingRepository.DELAY_MS)}. If it is the active profile, Zen turns off then. This cannot be cancelled.",
      confirmLabel = "Queue delete",
      onDismiss = { confirmDeleteFor = null },
      onConfirm = {
        viewModel.deleteProfile(profile.id) { onError(it) }
        confirmDeleteFor = null
      },
    )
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
    is24Hour = DateFormat.is24HourFormat(LocalContext.current),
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

private fun formatDelayDate(epochMs: Long): String =
  SimpleDateFormat("d MMM", Locale.US).format(Date(epochMs))
