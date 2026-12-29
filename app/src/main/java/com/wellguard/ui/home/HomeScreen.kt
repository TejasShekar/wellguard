package com.wellguard.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wellguard.services.ClockText
import com.wellguard.services.Status
import com.wellguard.services.StatusText
import com.wellguard.ui.QueuedChangesCard
import com.wellguard.ui.SectionLabel
import com.wellguard.ui.WgBody
import com.wellguard.ui.WgButton
import com.wellguard.ui.WgButtonVariant
import com.wellguard.ui.WgCard
import com.wellguard.ui.WgHint
import com.wellguard.ui.WgPill
import com.wellguard.ui.WgTitle
import com.wellguard.ui.theme.LocalWgPalette
import com.wellguard.ui.theme.WgRadius
import com.wellguard.ui.theme.WgSpace

/** Answers "what is WellGuard doing now, and what happens next?" on one screen. */
@Composable
fun HomeScreen(viewModel: StatusViewModel, onOpenGuards: () -> Unit, onOpenZen: () -> Unit) {
  val palette = LocalWgPalette.current
  val current by viewModel.status.collectAsStateWithLifecycle()
  val pending by viewModel.pending.collectAsStateWithLifecycle()
  val status = current ?: return
  val text = viewModel.text()

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg)
      .verticalScroll(rememberScrollState())
      .padding(WgSpace.lg),
    verticalArrangement = Arrangement.spacedBy(WgSpace.md),
  ) {
    WgTitle("WellGuard")
    NowCard(status, text)
    if (pending.isNotEmpty()) QueuedChangesCard(pending, status.now, text)

    WgCard {
      CardHeader("Zen", if (status.zenOn) "On now" else "Off now", status.zenOn)
      val schedule = status.schedule
      if (schedule == null) {
        WgHint("No schedule yet. Zen freezes every app except the ones you choose, at set times.")
      } else {
        WgBody(text.window(schedule))
        WgHint("Schedule \"${schedule.name}\" is turned ${if (schedule.isActive) "on" else "off"}.")
      }
      WgButton(
        label = if (schedule == null) "Set up Zen" else "Open Zen",
        onClick = onOpenZen,
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Ghost,
      )
    }

    WgCard {
      val running = status.cycles.size
      CardHeader("Guards", if (running == 0) "None running" else "$running running", running > 0)
      if (running == 0) {
        WgHint("A guard freezes one app for a while: on a timer, or when you open it too often.")
      }
      status.cycles.sortedBy { viewModel.appName(it.packageName).lowercase() }.forEach { cycle ->
        Column {
          WgBody(viewModel.appName(cycle.packageName), fontWeight = FontWeight.SemiBold)
          WgHint(text.guardState(cycle, status).replaceFirstChar(Char::uppercase))
        }
      }
      WgButton(
        label = "Open Guards",
        onClick = onOpenGuards,
        modifier = Modifier.fillMaxWidth(),
        variant = WgButtonVariant.Ghost,
      )
    }

    if (pending.isEmpty()) QueuedChangesCard(pending, status.now, text)
  }
}

/** Filled while something is frozen, plain when nothing is, so one look is enough. */
@Composable
private fun NowCard(status: Status, text: StatusText) {
  val palette = LocalWgPalette.current
  val blocking = status.frozenCount > 0
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(if (blocking) palette.fill else palette.surfaceAlt, RoundedCornerShape(WgRadius.md))
      .padding(WgSpace.lg),
    verticalArrangement = Arrangement.spacedBy(WgSpace.xs),
  ) {
    val color = if (blocking) palette.onFill else palette.text
    Text(text = text.title(status), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color)
    val endsAt = status.zenEndsAt
      ?: status.frozenGuards.singleOrNull()?.phaseEndsAt
    if (endsAt != null && endsAt > status.now) {
      Text("${ClockText.duration(endsAt - status.now)} left", fontSize = 15.sp, color = color)
    }
    text.details(status).forEach { Text(it, fontSize = 15.sp, lineHeight = 21.sp, color = color) }
    if (status.zenOn) {
      Text(
        "Frozen apps are grey on the home screen. Zen ends by itself.",
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = color,
      )
    }
  }
}

@Composable
private fun CardHeader(title: String, state: String, on: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    SectionLabel(title)
    WgPill(label = state, on = on)
  }
}
