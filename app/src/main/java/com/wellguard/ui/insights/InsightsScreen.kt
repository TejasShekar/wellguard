package com.wellguard.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellguard.ui.SectionLabel
import com.wellguard.ui.WgBody
import com.wellguard.ui.WgButton
import com.wellguard.ui.WgCard
import com.wellguard.ui.WgHint
import com.wellguard.ui.WgMono
import com.wellguard.ui.WgTitle
import com.wellguard.ui.theme.LocalWgPalette
import com.wellguard.ui.theme.WgRadius
import com.wellguard.ui.theme.WgSpace

@Composable
fun InsightsScreen(
  viewModel: InsightsViewModel,
  onOpenUsageSettings: () -> Unit,
) {
  val palette = LocalWgPalette.current
  val range by viewModel.range.collectAsState()
  val rows by viewModel.rows.collectAsState()
  val loading by viewModel.loading.collectAsState()
  val hasPermission by viewModel.hasPermission.collectAsState()
  val error by viewModel.error.collectAsState()

  val maxTotal = rows.maxOfOrNull { it.totalMs } ?: 1L

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.bg),
    contentPadding = PaddingValues(WgSpace.lg),
    verticalArrangement = Arrangement.spacedBy(WgSpace.md),
  ) {
    item { WgTitle("Insights") }
    item { WgHint("Foreground time per app. The top of this list is where the day actually went.") }

    item {
      Row(horizontalArrangement = Arrangement.spacedBy(WgSpace.sm)) {
        InsightsRange.entries.forEach { option ->
          FilterChip(
            selected = range == option,
            onClick = { viewModel.selectRange(option) },
            label = { Text(option.label) },
          )
        }
      }
    }

    if (error != null) {
      item {
        Text(
          text = error!!,
          fontSize = 13.sp,
          color = palette.danger,
        )
      }
    }

    if (!hasPermission) {
      item {
        WgCard {
          SectionLabel("Usage access needed")
          WgHint("WellGuard needs usage access to rank your apps by foreground time.")
          WgButton(
            label = "Open Settings",
            onClick = onOpenUsageSettings,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    } else if (loading) {
      item {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = WgSpace.xl),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(color = palette.textMuted)
        }
      }
    } else if (rows.isEmpty()) {
      item {
        WgCard {
          WgHint("No foreground usage recorded in this window yet.")
        }
      }
    } else {
      items(rows, key = { it.packageName }) { row ->
        WgCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              WgBody(row.appName, fontWeight = FontWeight.SemiBold)
              WgMono(row.packageName)
            }
            Text(
              text = formatDuration(row.totalMs),
              fontSize = 15.sp,
              fontWeight = FontWeight.SemiBold,
              color = palette.text,
            )
          }
          LinearProgressIndicator(
            progress = { (row.totalMs.toFloat() / maxTotal.toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(WgRadius.sm)),
            color = palette.fill,
            trackColor = palette.surfaceAlt,
          )
          if (row.isSystem) {
            SectionLabel("system")
          }
        }
      }
    }
  }
}

private fun formatDuration(totalMs: Long): String {
  val seconds = totalMs / 1000
  val minutes = seconds / 60
  val hours = minutes / 60
  return when {
    hours > 0 -> "${hours}h ${minutes % 60}m"
    minutes > 0 -> "${minutes}m"
    else -> "${seconds}s"
  }
}
