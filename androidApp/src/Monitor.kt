package com.github.angusholder.appstop

import android.app.*
import android.app.usage.*
import android.content.*
import android.graphics.PixelFormat
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import java.time.Duration
import java.time.ZonedDateTime

fun Context.updateMonitoringService() {
    val serviceIntent = Intent(this, Monitor::class.java)
    val hasEnabledSchedules: Boolean = loadSchedules().any { schedule -> schedule.enabled }
    if (hasEnabledSchedules) {
        startForegroundService(serviceIntent)
    } else {
        stopService(serviceIntent)
    }
}

class Monitor : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager by lazy { getSystemService(WindowManager::class.java) }
    private val usageManager: UsageStatsManager by lazy {
        getSystemService(UsageStatsManager::class.java)
    }
    private var schedules: List<Rule> = emptyList()
    private var lastPollMillis = 0L
    private var foregroundPackage = ""
    private var blockedPackage = ""
    private var panel: View? = null
    private lateinit var counter: TextView
    private val screenAndTimeReceiver: BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                tick()
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = "monitor"
        val notification =
            androidx.core.app.NotificationCompat.Builder(this, channel)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("AppStop")
                .setContentText("Monitoring scheduled app limits")
                .setOngoing(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(channel, "Monitoring", NotificationManager.IMPORTANCE_LOW),
            )
        startForeground(1, notification.build())
        registerReceiver(
            screenAndTimeReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        schedules = loadSchedules()
        lastPollMillis = 0
        tick()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        Usage.flush(this)
        unregisterReceiver(screenAndTimeReceiver)
        hideBlockScreen()
        super.onDestroy()
    }

    private fun tick() {
        handler.removeCallbacksAndMessages(null)
        val now: ZonedDateTime = ZonedDateTime.now()
        val nowMillis: Long = now.toInstant().toEpochMilli()
        val untilNextMinute = 60_000L - nowMillis % 60_000L
        val powerManager: PowerManager = getSystemService(PowerManager::class.java)
        val keyguard: KeyguardManager = getSystemService(KeyguardManager::class.java)
        if (!powerManager.isInteractive || keyguard.isKeyguardLocked) {
            pauseMonitoring()
            return
        }

        val activeSchedules: List<Rule> = schedules.filter { it.isActive(now) }
        if (activeSchedules.isEmpty()) {
            pauseMonitoring()
            handler.postDelayed(::tick, untilNextMinute)
            return
        }
        if (!usageAllowed() || !Settings.canDrawOverlays(this)) {
            hideBlockScreen()
            stopSelf()
            return
        }

        recordUsage(activeSchedules, now)
        val currentRule: Rule? = activeSchedules.find { foregroundPackage in it.apps }
        if (currentRule != null && remainingMillis(currentRule, now) == 0L) {
            val blockDuration = Duration.between(now, currentRule.blockEnd(now))
            showBlockScreen(foregroundPackage, blockDuration.toMillis())
        } else {
            hideBlockScreen()
        }
        handler.postDelayed(::tick, minOf(500L, untilNextMinute))
    }

    private fun pauseMonitoring() {
        Usage.flush(this)
        lastPollMillis = 0
        hideBlockScreen()
    }

    private fun recordUsage(activeSchedules: List<Rule>, now: ZonedDateTime) {
        val nowMillis = now.toInstant().toEpochMilli()
        // Replay recent events to identify the foreground app without charging historical use.
        val initial = lastPollMillis == 0L || lastPollMillis > nowMillis
        val queryStart = if (initial) nowMillis - Duration.ofDays(1).toMillis() else lastPollMillis
        val events: UsageEvents? = usageManager.queryEvents(queryStart, nowMillis)
        val event = UsageEvents.Event()
        var cursor = if (initial) nowMillis else lastPollMillis

        fun chargeUntil(timestamp: Long) {
            val elapsedMillis = timestamp - cursor
            cursor = timestamp
            if (initial || elapsedMillis <= 0 || panel != null) return
            val rule = activeSchedules.find { foregroundPackage in it.apps } ?: return
            val chargedMillis = minOf(elapsedMillis, remainingMillis(rule, now))
            if (chargedMillis > 0) {
                Usage.add(this, rule, now, chargedMillis)
            }
        }

        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    chargeUntil(event.timeStamp)
                    foregroundPackage = event.packageName
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND ->
                    if (event.packageName == foregroundPackage) {
                        chargeUntil(event.timeStamp)
                        Usage.flush(this)
                        foregroundPackage = ""
                    }
            }
        }
        chargeUntil(nowMillis)
        lastPollMillis = nowMillis
    }

    private fun hideBlockScreen() {
        panel?.let { windowManager.removeViewImmediate(it) }
        panel = null
        blockedPackage = ""
    }

    private fun openLauncher() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun showBlockScreen(appPackage: String, remainingBlockMillis: Long) {
        if (blockedPackage != appPackage) {
            hideBlockScreen()
            val app =
                try {
                    packageManager.getApplicationInfo(appPackage, 0)
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                    return
                }
            val size = (80 * resources.displayMetrics.density).toInt()
            val layout =
                object : LinearLayout(this) {
                    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                        if (event.keyCode != KeyEvent.KEYCODE_BACK)
                            return super.dispatchKeyEvent(event)
                        if (event.action == KeyEvent.ACTION_UP) openLauncher()
                        return true
                    }
                }
            layout.orientation = LinearLayout.VERTICAL
            layout.gravity = Gravity.CENTER
            layout.setBackgroundColor(0xffebf0fc.toInt())
            layout.addView(
                ImageView(this).apply { setImageDrawable(app.loadIcon(packageManager)) },
                size,
                size,
            )
            fun label(sp: Float): TextView =
                TextView(this).apply {
                    textSize = sp
                    gravity = Gravity.CENTER
                    setTextColor(0xff172442.toInt())
                    setPadding(20, 32, 20, 32)
                    layout.addView(this)
                }
            label(24f).text = "You've blocked " + app.loadLabel(packageManager)
            counter = label(18f)
            layout.addView(
                Button(this).apply {
                    text = "Okay"
                    setOnClickListener { openLauncher() }
                },
                size * 3,
                size * 2 / 3,
            )
            val params =
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    0,
                    PixelFormat.OPAQUE,
                )
            windowManager.addView(layout, params)
            panel = layout
            blockedPackage = appPackage
        }
        counter.text = "Block ends in " + duration(remainingBlockMillis)
    }
}
