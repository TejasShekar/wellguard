package com.wellguard.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wellguard.services.ClockText
import com.wellguard.services.PendingChange
import com.wellguard.services.StatusText

/** Waiting changes, when each one happens, and why it is not sooner. */
@Composable
fun QueuedChangesCard(changes: List<PendingChange>, now: Long, text: StatusText) {
  val clock = ClockText.of(LocalContext.current)
  var showWhy by rememberSaveable { mutableStateOf(false) }
  WgCard {
    SectionLabel(if (changes.isEmpty()) "Waiting changes" else "Waiting changes (${changes.size})")
    if (changes.isEmpty()) {
      WgHint("None.")
      return@WgCard
    }
    changes.forEach { change ->
      Column {
        WgBody(text.describe(change), fontWeight = FontWeight.SemiBold)
        WgHint("${clock.date(change.effectiveAt)} (in ${ClockText.duration(change.effectiveAt - now)})")
      }
    }
    WgHint("Until then your rules stay the same.")
    if (showWhy) {
      WgHint(
        "Changes that make blocking weaker wait 7 days from the moment you ask, so one weak " +
          "moment can't undo your rules. The end time of today's Zen does not matter, because " +
          "the schedule repeats. A waiting change can't be cancelled.",
      )
    }
    TextButton(onClick = { showWhy = !showWhy }, contentPadding = PaddingValues(0.dp)) {
      Text(if (showWhy) "Hide" else "Why 7 days?")
    }
  }
}
