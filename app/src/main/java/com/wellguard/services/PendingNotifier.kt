package com.wellguard.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.wellguard.MainActivity
import com.wellguard.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PendingNotifier {

  const val CHANNEL_ID = "wellguard_changes"
  const val NOTIFICATION_ID = 9300

  fun ensureChannel(context: Context) {
    val mgr = context.getSystemService(NotificationManager::class.java)
    if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
      mgr.createNotificationChannel(
        NotificationChannel(
          CHANNEL_ID,
          "Pending changes",
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = "Ongoing notice while a delayed change is queued"
        },
      )
    }
  }

  fun show(context: Context, pending: List<PendingChange>) {
    if (pending.isEmpty()) {
      cancel(context)
      return
    }
    ensureChannel(context)
    val first = pending.first()
    val dateFormat = SimpleDateFormat("d MMM", Locale.US)
    val extra =
      if (pending.size > 1) " (+${pending.size - 1} more)" else ""
    val text =
      "${describe(first)}$extra · takes effect ${dateFormat.format(Date(first.effectiveAt))} — non-cancellable"
    val openIntent = PendingIntent.getActivity(
      context,
      9301,
      Intent(context, MainActivity::class.java),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setContentTitle("WellGuard change queued")
      .setContentText(text)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setContentIntent(openIntent)
      .build()
    context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
  }

  fun cancel(context: Context) {
    context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
  }

  fun describe(change: PendingChange): String = when (change.type) {
    PendingChange.Type.STOP_CYCLE -> "Stop cycle for ${change.packageName}"
    PendingChange.Type.REMOVE_GUARD -> "Remove guard ${change.packageName}"
    PendingChange.Type.SAVE_ZEN -> "Zen schedule change"
    PendingChange.Type.CLEAR_ZEN -> "Clear Zen schedule"
    PendingChange.Type.END_ZEN_NOW -> "End current Zen session"
    PendingChange.Type.CREATE_PROFILE -> "New Zen profile"
    PendingChange.Type.SWITCH_PROFILE -> "Switch Zen profile"
    PendingChange.Type.DELETE_PROFILE -> "Delete Zen profile"
  }
}
