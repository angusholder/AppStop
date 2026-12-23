package com.github.angusholder.appstop

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.time.Duration

/** Reuse the foreground service notification so there is only one ongoing item. */
internal class MonitorNotification(private val context: Context) {
    companion object {
        const val ID = 1
        private const val CHANNEL = "monitor"
    }

    private val manager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)
    private val labels = mutableMapOf<String, String>()
    private var lastUpdate: Countdown? = null

    private data class Countdown(val app: String, val scheduleId: String, val seconds: Long)

    private val builder =
        Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .apply {
                if (android.os.Build.VERSION.SDK_INT >= 31)
                    setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Monitoring", NotificationManager.IMPORTANCE_LOW),
        )
    }

    fun initial(): Notification =
        builder
            .setStyle(null)
            .setContentTitle("AppStop")
            .setContentText("Monitoring scheduled app limits")
            .build()

    fun clearLabels() {
        labels.clear()
        showMonitoring()
    }

    fun showMonitoring() {
        if (lastUpdate == null) return
        lastUpdate = null
        manager.notify(ID, initial())
    }

    fun showRemaining(app: String, rule: Rule, remaining: Duration) {
        val seconds = remaining.countdownSeconds()
        val update = Countdown(app, rule.id, seconds)
        if (update == lastUpdate || !manager.areNotificationsEnabled()) return
        val scheduleName = rule.name.ifBlank { rule.apps.joinToString(transform = ::appLabel) }
        val hours = if (seconds >= 3600) "${seconds / 3600}h " else ""
        val timeLeft = "$hours${seconds / 60 % 60}m ${seconds % 60}s"
        val message = "$timeLeft left in schedule $scheduleName"
        val notification =
            builder
                .setContentTitle(appLabel(app))
                .setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message))
                .build()
        manager.notify(ID, notification)
        lastUpdate = update
    }

    private fun appLabel(app: String): String =
        labels.getOrPut(app) {
            val packages = context.packageManager
            try {
                packages.getApplicationInfo(app, 0).loadLabel(packages).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                app
            }
        }
}
