package com.wellguard.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.wellguard.MainActivity
import com.wellguard.R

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
    val text = StatusReader(context).text()
    val clock = ClockText.of(context)
    val lines = pending.map { "${text.describe(it)}: ${clock.date(it.effectiveAt)}" }
    val style = NotificationCompat.InboxStyle().setSummaryText("Changes wait 7 days")
    lines.forEach(style::addLine)
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setContentTitle(if (pending.size == 1) "1 change is waiting" else "${pending.size} changes are waiting")
      .setContentText(lines.first())
      .setStyle(style)
      .setSmallIcon(R.drawable.ic_stat_wellguard)
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setContentIntent(openApp(context))
      .build()
    context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
  }

  /** Tapping any WellGuard notification opens the app. */
  fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    9301,
    Intent(context, MainActivity::class.java),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
  )

  fun cancel(context: Context) {
    context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
  }
}
