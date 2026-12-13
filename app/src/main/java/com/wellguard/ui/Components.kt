package com.wellguard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellguard.ui.theme.LocalWgPalette
import com.wellguard.ui.theme.WgRadius
import com.wellguard.ui.theme.WgSpace

@Composable
fun WgCard(
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val palette = LocalWgPalette.current
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(WgRadius.md),
    colors = CardDefaults.cardColors(containerColor = palette.surface),
    border = BorderStroke(0.5.dp, palette.border),
  ) {
    Column(
      modifier = Modifier.padding(WgSpace.lg),
      verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(WgSpace.sm),
      content = content,
    )
  }
}

@Composable
fun SectionLabel(text: String) {
  val palette = LocalWgPalette.current
  Text(
    text = text.uppercase(),
    fontSize = 12.sp,
    letterSpacing = 0.6.sp,
    color = palette.textFaint,
  )
}

@Composable
fun WgTitle(text: String, modifier: Modifier = Modifier) {
  val palette = LocalWgPalette.current
  Text(
    text = text,
    modifier = modifier,
    fontSize = 20.sp,
    fontWeight = FontWeight.Bold,
    color = palette.text,
  )
}

@Composable
fun WgBody(
  text: String,
  modifier: Modifier = Modifier,
  fontWeight: FontWeight = FontWeight.Normal,
) {
  val palette = LocalWgPalette.current
  Text(
    text = text,
    modifier = modifier,
    fontSize = 15.sp,
    fontWeight = fontWeight,
    color = palette.text,
  )
}

@Composable
fun WgHint(text: String, modifier: Modifier = Modifier) {
  val palette = LocalWgPalette.current
  Text(
    text = text,
    modifier = modifier,
    fontSize = 13.sp,
    lineHeight = 19.sp,
    color = palette.textMuted,
  )
}

@Composable
fun WgMono(text: String, modifier: Modifier = Modifier) {
  val palette = LocalWgPalette.current
  Text(
    text = text,
    modifier = modifier,
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    color = palette.textMuted,
  )
}

enum class WgButtonVariant { Primary, Ghost, Danger }

@Composable
fun WgButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  variant: WgButtonVariant = WgButtonVariant.Primary,
  enabled: Boolean = true,
) {
  val palette = LocalWgPalette.current
  val shape = RoundedCornerShape(WgRadius.sm)
  when (variant) {
    WgButtonVariant.Primary -> Button(
      onClick = onClick,
      modifier = modifier,
      enabled = enabled,
      shape = shape,
      colors = ButtonDefaults.buttonColors(
        containerColor = palette.fill,
        contentColor = palette.onFill,
      ),
    ) {
      Text(text = label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    WgButtonVariant.Ghost -> OutlinedButton(
      onClick = onClick,
      modifier = modifier,
      enabled = enabled,
      shape = shape,
      border = BorderStroke(0.5.dp, palette.border),
      colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.text),
    ) {
      Text(text = label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    WgButtonVariant.Danger -> OutlinedButton(
      onClick = onClick,
      modifier = modifier,
      enabled = enabled,
      shape = shape,
      border = BorderStroke(0.5.dp, palette.danger),
      colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.danger),
    ) {
      Text(text = label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
  }
}

@Composable
fun WgPill(label: String, on: Boolean, modifier: Modifier = Modifier) {
  val palette = LocalWgPalette.current
  Box(
    modifier = modifier
      .background(
        color = if (on) palette.fill else palette.fillMuted,
        shape = CircleShape,
      )
      .padding(horizontal = 10.dp, vertical = 3.dp),
  ) {
    Text(
      text = label,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      color = if (on) palette.onFill else palette.textMuted,
    )
  }
}

@Composable
fun DelayedConfirmDialog(
  title: String,
  body: String,
  confirmLabel: String,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(body) },
    confirmButton = {
      TextButton(onClick = onConfirm) {
        Text(confirmLabel)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}
