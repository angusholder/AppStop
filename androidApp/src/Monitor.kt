package com.github.angusholder.appstop

import android.app.*
import android.app.usage.*
import android.content.*
import android.graphics.PixelFormat
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.core.content.ContextCompat
import java.util.Calendar

fun Context.monitor() {
    val intent = Intent(this, Monitor::class.java)
    if (rules().any { it.enabled }) ContextCompat.startForegroundService(this, intent)
    else stopService(intent)
}

class Monitor : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val usage by lazy { getSystemService(UsageStatsManager::class.java) }
    private var schedules = listOf<Rule>()
    private var since = 0L
    private var foreground = ""
    private var covered = ""
    private var panel: View? = null
    private lateinit var counter: TextView
    private val wake =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                tick()
            }
        }

    override fun onBind(intent: Intent?) = null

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
        if (Build.VERSION.SDK_INT >= 26)
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(
                    NotificationChannel(channel, "Monitoring", NotificationManager.IMPORTANCE_LOW),
                )
        startForeground(1, notification.build())
        registerReceiver(
            wake,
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
        schedules = rules()
        since = 0
        tick()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        Usage.flush(this)
        unregisterReceiver(wake)
        hide()
        super.onDestroy()
    }

    private fun tick() {
        handler.removeCallbacksAndMessages(null)
        val c = Calendar.getInstance()
        val now = c.timeInMillis
        if (
            !getSystemService(PowerManager::class.java).isInteractive ||
                getSystemService(KeyguardManager::class.java).isKeyguardLocked
        ) {
            Usage.flush(this)
            since = 0
            hide()
            return
        }
        val active = schedules.filter { it.active(c) }
        if (active.isEmpty()) {
            hide()
            Usage.flush(this)
            since = 0
            handler.postDelayed(::tick, 60000 - now % 60000)
            return
        }
        if (!usageAllowed() || !Settings.canDrawOverlays(this)) {
            hide()
            stopSelf()
            return
        }
        // Bootstrap foreground state only. Never bill time before monitoring started.
        val initial = since == 0L || since > now
        var cursor = if (initial) now else since
        val events = usage.queryEvents(if (initial) now - 86400000L else since, now)
        val event = UsageEvents.Event()
        fun charge(until: Long) {
            val elapsed = until - cursor
            cursor = until
            if (initial || elapsed <= 0 || panel != null) return
            val r = active.find { foreground in it.apps } ?: return
            val amount = minOf(elapsed, remaining(r, c))
            if (amount == 0L) return
            Usage.add(this, r, c, amount)
        }
        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    charge(event.timeStamp)
                    foreground = event.packageName
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND ->
                    if (event.packageName == foreground) {
                        charge(event.timeStamp)
                        Usage.flush(this)
                        foreground = ""
                    }
            }
        }
        charge(now)
        since = now
        val rule = active.find { foreground in it.apps }
        if (rule != null && remaining(rule, c) == 0L) {
            show(foreground, rule.boundary(c, true) - now)
        } else hide()
        handler.postDelayed(::tick, minOf(500L, 60000 - now % 60000))
    }

    private fun hide() {
        panel?.let { windows.removeViewImmediate(it) }
        panel = null
        covered = ""
    }

    private fun home() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun show(pkg: String, left: Long) {
        if (covered != pkg) {
            hide()
            val app =
                try {
                    packageManager.getApplicationInfo(pkg, 0)
                } catch (_: Exception) {
                    return
                }
            val size = (80 * resources.displayMetrics.density).toInt()
            val layout =
                object : LinearLayout(this) {
                    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                        if (event.keyCode != KeyEvent.KEYCODE_BACK)
                            return super.dispatchKeyEvent(event)
                        if (event.action == KeyEvent.ACTION_UP) home()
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
            fun label(sp: Float) =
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
                    setOnClickListener { home() }
                },
                size * 3,
                size * 2 / 3,
            )
            val type =
                if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else WindowManager.LayoutParams.TYPE_PHONE
            windows.addView(layout, WindowManager.LayoutParams(-1, -1, type, 0, PixelFormat.OPAQUE))
            panel = layout
            covered = pkg
        }
        counter.text = "Block ends in " + duration(left)
    }
}
