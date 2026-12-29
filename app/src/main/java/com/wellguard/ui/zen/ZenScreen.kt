package com.wellguard.ui.zen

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.wellguard.policy.EssentialApps
import com.wellguard.services.ClockText
import com.wellguard.services.PendingChange
import com.wellguard.services.Status
import com.wellguard.services.StatusText
import com.wellguard.ui.QueuedChangesCard
import com.wellguard.ui.home.StatusViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wellguard.services.PendingRepository
import com.wellguard.ui.DelayedConfirmDialog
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

@Composable
fun ZenScreen(viewModel: ZenViewModel, statusViewModel: StatusViewModel, onError: (String?) -> Unit) {
  val palette = LocalWgPalette.current
  val saved by viewModel.schedule.collectAsState()
  val status by statusViewModel.status.collectAsStateWithLifecycle()
  val zenOn = status?.zenOn == true
  val text = statusViewModel.text()
  val clock = ClockText.of(LocalContext.current)
  val delayedUntil = clock.date(System.currentTimeMillis() + PendingRepository.DELAY_MS)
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
  var loaded by remember { mutableStateOf<ZenSchedule?>(null) }
  var profileId by remember { mutableStateOf<String?>(null) }
  var profileName by remember { mutableStateOf("") }
  var confirmCreate by remember { mutableStateOf(false) }
  var confirmSwitchFor by remember { mutableStateOf<ZenSchedule?>(null) }
  var confirmDeleteFor by remember { mutableStateOf<ZenSchedule?>(null) }
  var showStartPicker by remember { mutableStateOf(false) }
  var showEndPicker by remember { mutableStateOf(false) }
  var confirmSave by remember { mutableStateOf(false) }
  var confirmClear by remember { mutableStateOf(false) }
  var confirmFirst by remember { mutableStateOf(false) }
  var queuedSchedule by remember { mutableStateOf<ZenSchedule?>(null) }

  fun draft() = ZenSchedule(
    startMinuteOfDay = startMinute,
    endMinuteOfDay = endMinute,
    daysOfWeek = days.sorted(),
    allowedPackages = allowed.sorted(),
    allowBrowser = allowBrowser,
    isActive = isActive,
    id = profileId ?: "default",
    name = profileName.ifBlank { "Default" },
  )

  fun ZenSchedule.sorted() =
    copy(daysOfWeek = daysOfWeek.sorted(), allowedPackages = allowedPackages.sorted())

  fun loadForm(schedule: ZenSchedule) {
    allowed = schedule.allowedPackages.toSet()
    startMinute = schedule.startMinuteOfDay
    endMinute = schedule.endMinuteOfDay
    days = schedule.daysOfWeek.toSet()
    allowBrowser = schedule.allowBrowser
    isActive = schedule.isActive
    profileId = schedule.id
    profileName = schedule.name
    loaded = schedule
  }

  val unsaved = loaded.let { it != null && draft() != it.sorted() }

  LaunchedEffect(saved) {
    // Show the saved schedule, but never overwrite edits the user has not saved.
    val schedule = saved ?: viewModel.undone
    if (schedule != null && (loaded == null || (!unsaved && schedule != loaded))) loadForm(schedule)
  }

  LaunchedEffect(Unit) {
    viewModel.loadAppsIfEmpty { onError(it) }
  }

  val suggested = apps.filter { it.role?.preselect == true && !it.alwaysOpen }.map { it.packageName }.toSet()
  val alwaysOpen = apps.filter { it.alwaysOpen }.map { it.packageName }.toSet()
  val clockApp = apps.firstOrNull { it.role == EssentialApps.Role.CLOCK }
  val alarmWarning = if (clockApp != null && clockApp.packageName !in allowed + alwaysOpen) {
    "${clockApp.appName} will be frozen, so your alarm may not ring."
  } else {
    null
  }

  LaunchedEffect(apps) {
    // Very first setup: start with the apps most people need, so nobody forgets the alarm.
    if (saved == null && loaded == null && viewModel.undone == null && allowed.isEmpty()) allowed = suggested
  }

  fun buildSchedule(): ZenSchedule? {
    if (draft().isTooLong) {
      onError("Zen can last 16 hours at most. Start and end can't be the same time.")
      return null
    }
    return draft()
  }

  fun startNewProfile() {
    profileId = java.util.UUID.randomUUID().toString()
    profileName = "Profile ${profiles.size + 1}"
    allowed = suggested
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
        WgPill(label = if (zenOn) "On now" else "Off now", on = zenOn)
      }
    }
    item {
      WgHint("Zen freezes every app except the ones you choose, at the times you choose.")
    }
    item {
      ZenNowCard(
        status = status,
        text = text,
        appName = statusViewModel::appName,
        alwaysOpen = alwaysOpen,
        onTest = {
          onError(null)
          viewModel.testStart { onError(it) }
        },
        onStopTest = {
          onError(null)
          viewModel.stopTest { onError(it) }
        },
        onUndo = {
          onError(null)
          viewModel.undoFirstSave { onError(it) }
        },
      )
    }
    val zenPending = pending.filter {
      it.isAboutZen
    }
    if (zenPending.isNotEmpty()) {
      item { QueuedChangesCard(zenPending, status?.now ?: System.currentTimeMillis(), text) }
    }
    item {
      WgCard {
        SectionLabel("Profiles")
        if (profiles.isEmpty()) {
          WgHint("No profiles yet. Save a schedule below to create your first one.")
        }
        val clearing = pending.firstOrNull { it.type == PendingChange.Type.CLEAR_ZEN }
        profiles.forEach { profile ->
          val switching = pending.any {
            it.type == PendingChange.Type.SWITCH_PROFILE && it.profileId == profile.id
          }
          val deleting = pending.firstOrNull {
            it.type == PendingChange.Type.DELETE_PROFILE && it.profileId == profile.id
          } ?: clearing
          Column {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                WgBody(profile.name, fontWeight = FontWeight.SemiBold)
                WgHint(text.window(profile))
                if (!profile.isActive) WgHint("Its schedule is turned off.")
              }
              if (saved?.id == profile.id) {
                WgPill(label = "In use", on = true)
              } else {
                WgButton(
                  label = if (switching) "Switch waiting" else "Switch",
                  onClick = { confirmSwitchFor = profile },
                  enabled = !switching,
                  variant = WgButtonVariant.Ghost,
                )
              }
            }
            if (deleting != null) {
              WgHint("Will be deleted ${clock.date(deleting.effectiveAt)}.")
            } else {
              TextButton(onClick = { confirmDeleteFor = profile }) {
                Text("Delete profile", color = LocalWgPalette.current.danger)
              }
            }
          }
        }
        WgButton(
          label = "+  New profile",
          onClick = { startNewProfile() },
          modifier = Modifier.fillMaxWidth(),
          variant = WgButtonVariant.Ghost,
        )
        if (profiles.size > 1 && clearing == null) {
          TextButton(
            onClick = {
              onError(null)
              confirmClear = true
            },
          ) {
            Text("Delete all profiles", color = LocalWgPalette.current.danger)
          }
        }
        WgHint("Your first profile works at once. Adding, switching, editing and deleting profiles take 7 days.")
      }
    }
    item {
      WgCard {
        SectionLabel(if (profiles.any { it.id == profileId }) "Edit profile" else "New profile")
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
    item {
      WgCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          SectionLabel("Turn schedule on")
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
        WgHint(
          if (isActive) "On: Zen starts by itself at the times below." else "Off: Zen will not start by itself.",
        )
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
                text = clock.minuteOfDay(startMinute),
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
                text = clock.minuteOfDay(endMinute),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontSize = 15.sp,
                color = palette.text,
              )
            }
          }
        }
        if (draft().isTooLong) {
          WgHint("Zen can last 16 hours at most, so you always have some free time. Choose a shorter time.")
        } else if (endMinute <= startMinute) {
          WgHint("The end is before the start, so Zen ends the next day.")
        }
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
        SectionLabel("Apps that stay open (${(allowed - alwaysOpen).size} selected)")
        WgHint("Choose what you need. Phone, Settings and your home screen always stay open, so you can always call.")
        alarmWarning?.let { WgBody(it, fontWeight = FontWeight.SemiBold) }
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
          // Essential apps first; the list is long, and these matter most.
          apps.sortedBy { if (it.alwaysOpen) 0 else if (it.role != null) 1 else 2 }.forEach { app ->
            val on = app.alwaysOpen || app.packageName in allowed
            Column {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable(enabled = !app.alwaysOpen) {
                    allowed = if (on) allowed - app.packageName else allowed + app.packageName
                  }
                  .padding(vertical = WgSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(
                  checked = on,
                  enabled = !app.alwaysOpen,
                  onCheckedChange = {
                    allowed = if (on) allowed - app.packageName else allowed + app.packageName
                  },
                )
                Column(modifier = Modifier.weight(1f)) {
                  WgBody(app.appName)
                  WgMono(app.packageName)
                }
                val tag = if (app.alwaysOpen) "Always open" else app.role?.label
                if (tag != null) SectionLabel(tag)
              }
              HorizontalDivider(color = palette.border, thickness = 0.5.dp)
            }
          }
        }
      }
    }
    item {
      val waitingEdit = pending.firstOrNull {
        it.type == PendingChange.Type.SAVE_ZEN && it.profileId == profileId
      }
      Column(verticalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
        if (unsaved) {
          WgHint("You have changes that are not saved. The schedule at the top stays in use.")
        }
        if (waitingEdit != null) {
          WgHint("A change to this profile already waits until ${clock.date(waitingEdit.effectiveAt)}. Saving again replaces it and starts a new 7-day wait.")
        }
        WgButton(
          label = "Save schedule",
          onClick = {
            onError(null)
            queuedSchedule = buildSchedule()
            when {
              queuedSchedule == null -> Unit
              profiles.isEmpty() && saved == null -> confirmFirst = true
              profiles.none { it.id == queuedSchedule?.id } -> confirmCreate = true
              else -> confirmSave = true
            }
          },
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }

  if (confirmFirst) {
    DelayedConfirmDialog(
      title = if (isActive) "Start this schedule?" else "Save with the schedule turned off?",
      body = if (isActive) {
        "Zen will run: ${text.window(draft())}. ${(allowed + alwaysOpen).size} apps stay open. " +
          alarmWarning?.let { "$it " }.orEmpty() +
          "It works at once. You can undo it for 10 minutes. After that, changes take 7 days."
      } else {
        "Zen will not start by itself, because \"Turn schedule on\" is off. After 10 minutes, turning it on takes 7 days."
      },
      confirmLabel = if (isActive) "Start" else "Save anyway",
      onDismiss = { confirmFirst = false },
      onConfirm = {
        queuedSchedule?.let { schedule ->
          viewModel.saveSchedule(schedule) { onError(it) }
          loadForm(schedule)
        }
        queuedSchedule = null
        confirmFirst = false
      },
    )
  }

  if (confirmSave) {
    DelayedConfirmDialog(
      title = "Change this profile in 7 days?",
      body = "Changes to an existing schedule take effect after 7 days, on $delayedUntil. The current schedule stays in force until then. This cannot be cancelled.",
      confirmLabel = "Queue change",
      onDismiss = { confirmSave = false },
      onConfirm = {
        queuedSchedule?.let { schedule -> viewModel.saveSchedule(schedule) { onError(it) } }
        queuedSchedule = null
        saved?.let { loadForm(it) } // the saved schedule is still the one in use
        confirmSave = false
      },
    )
  }

  if (confirmClear) {
    DelayedConfirmDialog(
      title = "Delete all profiles in 7 days?",
      body = "All profiles are deleted on $delayedUntil. Until then Zen keeps running on its schedule. This cannot be cancelled.",
      confirmLabel = "Queue clear",
      onDismiss = { confirmClear = false },
      onConfirm = {
        viewModel.clearSchedule { onError(it) }
        confirmClear = false
      },
    )
  }

  if (confirmCreate) {
    DelayedConfirmDialog(
      title = "Add this profile in 7 days?",
      body = "The new profile will be created and activated after 7 days, on $delayedUntil. Your current profile stays in force until then. This cannot be cancelled.",
      confirmLabel = "Queue profile",
      onDismiss = { confirmCreate = false },
      onConfirm = {
        queuedSchedule?.let { schedule -> viewModel.createProfile(schedule) { onError(it) } }
        queuedSchedule = null
        saved?.let { loadForm(it) }
        confirmCreate = false
      },
    )
  }

  confirmSwitchFor?.let { profile ->
    DelayedConfirmDialog(
      title = "Switch to ${profile.name} in 7 days?",
      body = "Switching profiles takes effect after 7 days, on $delayedUntil. The current profile stays active until then. This cannot be cancelled.",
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
      title = "Delete ${profile.name} in 7 days?",
      body = "This profile is deleted on $delayedUntil. Until then it keeps running on its schedule. This cannot be cancelled.",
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

/** What is saved and running now. The form below it is only a draft. */
@Composable
private fun ZenNowCard(
  status: Status?,
  text: StatusText,
  appName: (String) -> String,
  alwaysOpen: Set<String>,
  onTest: () -> Unit,
  onStopTest: () -> Unit,
  onUndo: () -> Unit,
) {
  WgCard {
    SectionLabel("Now")
    if (status == null) return@WgCard
    WgBody(
      if (status.zenOn) text.zenTitle(status) else text.nextZen(status),
      fontWeight = FontWeight.SemiBold,
    )
    val schedule = status.schedule
    if (schedule != null) {
      WgHint("Schedule \"${schedule.name}\": ${text.window(schedule)}.")
      val open = (schedule.allowedPackages - alwaysOpen).map(appName) +
        (if (schedule.allowBrowser) listOf("your browser") else emptyList()) +
        "Phone, Settings and your home screen"
      WgHint("Stays open in Zen: ${open.distinct().joinToString()}.")
    }
    if (schedule != null && status.undoLeftMs > 0) {
      WgHint("Made a mistake? You can undo this schedule for ${ClockText.duration(status.undoLeftMs)}. Your settings below stay, so you can fix them and save again.")
      WgButton(
        label = "Undo this schedule",
        onClick = onUndo,
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Danger,
      )
    }
    if (status.zenIsTest) {
      WgButton(
        label = "Stop test",
        onClick = onStopTest,
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Ghost,
      )
    } else if (status.zenOn) {
      if (status.undoLeftMs <= 0) WgHint("Zen can't be ended early. It ends by itself.")
    } else {
      WgButton(
        label = "Test: start 1 min",
        onClick = onTest,
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Ghost,
        enabled = schedule != null,
      )
    }
  }
}
