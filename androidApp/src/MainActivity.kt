package com.github.angusholder.appstop

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.*

fun Context.usageAllowed(): Boolean =
    getSystemService(AppOpsManager::class.java)
        .checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            packageName,
        ) == AppOpsManager.MODE_ALLOWED

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) {
            /* Monitoring remains available when notification permission is declined. */
        }

    private fun requestNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        val preferences = getPreferences(MODE_PRIVATE)
        if (preferences.getBoolean("askedForNotifications", false)) return
        if (
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
            return
        preferences.edit().putBoolean("askedForNotifications", true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private var resume by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resume++
        if (usageAllowed() && Settings.canDrawOverlays(this)) {
            requestNotificationsOnce()
            updateMonitoringService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue)) {
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xffa6bdf6),
                                    Color(0xffebf0fc),
                                    Color(0xffebf0fc),
                                ),
                            ),
                        )
                        .safeDrawingPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp),
                ) {
                    val usage = remember(resume) { usageAllowed() }
                    val overlay = remember(resume) { Settings.canDrawOverlays(this@MainActivity) }
                    if (usage && overlay) Home() else Permissions(usage, overlay, resume)
                }
            }
        }
    }
}

private val Blue = Color(0xff3195ff)
private val Muted = Color(0xff76767d)
private val Pale = Color(0xffefefef)
private val gap = Arrangement.spacedBy(14.dp)
private val wide = Modifier.fillMaxWidth()
private val card = wide.background(Color.White, RoundedCornerShape(25.dp))

private fun DayOfWeek.displayName(): String = getDisplayName(TextStyle.FULL, Locale.ENGLISH)

private data class Entry(val info: ResolveInfo, val label: String) {
    val pkg: String
        get() = info.activityInfo.packageName
}

@Composable
private fun Label(value: String) =
    Text(value, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)

@Composable
private fun Action(value: String, run: () -> Unit) {
    Button(run, wide.height(56.dp)) { Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun Line(mod: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        card.then(mod).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun IconFor(entry: Entry, size: Int = 32) {
    val pm = LocalContext.current.packageManager
    val icon by
        produceState<ImageBitmap?>(null, entry.pkg) {
            value =
                withContext(Dispatchers.IO) {
                    entry.info.loadIcon(pm).toBitmap(108, 108).asImageBitmap()
                }
        }
    Box(Modifier.size(size.dp)) { icon?.let { Image(it, entry.label, Modifier.fillMaxSize()) } }
}

@Composable
private fun Permissions(usage: Boolean, overlay: Boolean, resume: Int) {
    val context = LocalContext.current
    var requested by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(resume) {
        error =
            requested == "Usage access" && !usage ||
                requested == "Display over other apps" && !overlay
    }
    fun open() {
        requested = if (!usage) "Usage access" else "Display over other apps"
        val intent =
            Intent(
                if (!usage) Settings.ACTION_USAGE_ACCESS_SETTINGS
                else Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + context.packageName),
            )
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(intent.action))
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Column(card.padding(22.dp), verticalArrangement = gap) {
            Text("AppStop", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Label(if (!usage) "Usage access" else "Display over other apps")
            Text(
                if (!usage) "Allow AppStop to measure screen time for your selected apps."
                else "Allow AppStop to show a block screen when your time runs out.",
            )
            Action("Open settings") { open() }
        }
    }
    if (error)
        AlertDialog(
            { error = false },
            title = { Label("Permission required") },
            text = { Text("Enable $requested for AppStop in Settings to enforce your schedules.") },
            confirmButton = {
                TextButton({
                    error = false
                    open()
                }) {
                    Text("Retry")
                }
            },
        )
}

@Composable
private fun Home() {
    val context = LocalContext.current
    val entries by
        produceState<List<Entry>?>(null) {
            value =
                withContext(Dispatchers.IO) {
                    val launcherIntent =
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val packageManager = context.packageManager
                    packageManager
                        .queryIntentActivities(launcherIntent, 0)
                        .distinctBy { it.activityInfo.packageName }
                        .map { activity ->
                            Entry(activity, activity.loadLabel(packageManager).toString())
                        }
                        .sortedBy { it.label.lowercase() }
                }
        }
    var rules by remember { mutableStateOf(context.loadSchedules()) }
    var draft by remember { mutableStateOf<Rule?>(null) }
    var picker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val rule = draft
    val apps = entries.orEmpty()
    fun save(list: List<Rule>) {
        rules = list
        context.saveSchedules(list)
        context.updateMonitoringService()
        draft = null
    }
    if (rule == null) {
        var now by remember { mutableStateOf(ZonedDateTime.now()) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(1000)
                now = ZonedDateTime.now()
            }
        }
        Column(Modifier.fillMaxSize().padding(vertical = 12.dp), verticalArrangement = gap) {
            Text("Schedules", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f), verticalArrangement = gap) {
                if (rules.isEmpty())
                    item { Line { Text("Tap + Add to set a shared time limit for your apps.") } }
                items(rules, key = { it.id }) { schedule ->
                    val selected = apps.filter { it.pkg in schedule.apps }
                    val active = schedule.isActive(now)
                    val remainingMillis = context.remainingMillis(schedule, now)
                    Column(
                        card
                            .clickable {
                                draft = schedule
                                error = ""
                            }
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Label(
                            schedule.name.ifBlank {
                                selected.title().ifBlank { schedule.apps.joinToString() }
                            },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            selected.take(6).forEach { IconFor(it) }
                        }
                        Text(
                            when {
                                !schedule.enabled -> "○ Disabled"
                                !active -> "○ Inactive"
                                else ->
                                    "● Active until " +
                                        schedule
                                            .rangeEnd(now)
                                            .format(DateTimeFormatter.ofPattern("HH:mm"))
                            },
                            color = if (active) Color(0xff0864b9) else Muted,
                        )
                        Text(
                            (if (schedule.daily) "Daily" else "Hourly") +
                                " · " +
                                when {
                                    !active -> "${schedule.limit.toMinutes()} min"
                                    remainingMillis == 0L -> "Blocked"
                                    else -> duration(remainingMillis) + " remaining"
                                },
                        )
                    }
                }
            }
            Action("+ Add") {
                draft = Rule()
                error = ""
            }
        }
        return
    }
    fun back() {
        if (picker) picker = false else draft = null
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().padding(vertical = 8.dp), verticalArrangement = gap) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                { back() },
                Modifier.size(44.dp)
                    .background(Color.Black.copy(alpha = .06f), CircleShape)
                    .semantics {
                        contentDescription = "Back"
                    },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text("‹", fontSize = 32.sp, color = Color.Black)
            }
            if (picker) Text("  Apps", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        if (picker) {
            if (entries == null) CircularProgressIndicator()
            var query by remember { mutableStateOf("") }
            TextField(
                query,
                { query = it },
                wide,
                placeholder = { Text("Search apps") },
                singleLine = true,
                shape = CircleShape,
                colors =
                    TextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
            )
            val matches =
                remember(apps, query) {
                    apps.filter { it.label.contains(query, true) || it.pkg.contains(query, true) }
                }
            val duplicates = remember(apps) { apps.groupingBy { it.label }.eachCount() }
            LazyColumn(card.weight(1f)) {
                items(matches, key = { it.pkg }) { app ->
                    val checked = app.pkg in rule.apps
                    Row(
                        wide
                            .clickable {
                                draft =
                                    rule.copy(
                                        apps =
                                            if (checked) rule.apps - app.pkg
                                            else rule.apps + app.pkg,
                                    )
                                error = ""
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconFor(app, 40)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(app.label)
                            if (duplicates[app.label]!! > 1)
                                Text(app.pkg, fontSize = 12.sp, color = Muted)
                        }
                        Checkbox(checked, null)
                    }
                }
            }
        } else {
            Editor(
                rule,
                apps.filter { it.pkg in rule.apps },
                {
                    draft = it
                    error = ""
                },
                { picker = true },
                if (rules.any { it.id == rule.id }) ({ save(rules.filterNot { it.id == rule.id }) })
                else null,
            )
            if (error.isNotEmpty()) Text(error, color = Color(0xffa42020))
            Action("Continue") {
                val conflict = rules.find { it.conflicts(rule) }
                error =
                    when {
                        rule.apps.isEmpty() -> "Select at least one app."
                        rule.days.isEmpty() -> "Select at least one day."
                        !rule.all && rule.start == rule.end ->
                            "Choose different start and end times."
                        conflict != null ->
                            "Overlaps with " +
                                conflict.name.ifBlank {
                                    apps.filter { it.pkg in conflict.apps }.title()
                                }
                        else -> {
                            save(rules.filterNot { it.id == rule.id } + rule)
                            ""
                        }
                    }
            }
        }
    }
}

private fun List<Entry>.title(): String = joinToString { it.label }

@Composable
private fun ColumnScope.Editor(
    schedule: Rule,
    selected: List<Entry>,
    update: (Rule) -> Unit,
    pick: () -> Unit,
    delete: (() -> Unit)?,
) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = gap) {
        var name by
            remember(selected.map { it.pkg }) {
                mutableStateOf(schedule.name.ifBlank { selected.title() })
            }
        TextField(
            name,
            {
                name = it
                update(schedule.copy(name = it.trim()))
            },
            wide,
            label = { Text("Schedule name") },
            singleLine = true,
            shape = RoundedCornerShape(25.dp),
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
        )
        Line(Modifier.clickable(onClick = pick)) {
            Label("Apps")
            Spacer(Modifier.weight(1f))
            if (selected.isEmpty()) Text("Select apps", color = Muted)
            selected.take(4).forEach { IconFor(it, 26) }
            if (selected.size > 4) Text("+${selected.size-4}")
            Text("›", fontSize = 26.sp, color = Muted)
        }
        Column(card.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(wide.background(Pale, CircleShape).padding(4.dp)) {
                listOf("Daily", "Hourly").forEach { mode ->
                    val daily = mode == "Daily"
                    val on = daily == schedule.daily
                    Box(
                        Modifier.weight(1f)
                            .height(36.dp)
                            .background(if (on) Blue else Color.Transparent, CircleShape)
                            .clickable {
                                update(
                                    schedule.copy(
                                        daily = daily,
                                        limit =
                                            if (daily) schedule.limit
                                            else
                                                schedule.limit.coerceAtMost(Duration.ofMinutes(59)),
                                    ),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            mode,
                            color = if (on) Color.White else Color.Black,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Box(wide.height(270.dp), contentAlignment = Alignment.Center) {
                Spacer(wide.height(32.dp).background(Pale, RoundedCornerShape(8.dp)))
                key(schedule.daily) {
                    Row {
                        val hours = schedule.limit.toHours()
                        val minutes = schedule.limit.minusHours(hours).toMinutes()
                        if (schedule.daily) {
                            Wheel(hours.toInt(), 24, "h") { selectedHours ->
                                val limit =
                                    Duration.ofHours(selectedHours.toLong()).plusMinutes(minutes)
                                update(schedule.copy(limit = limit))
                            }
                        }
                        Wheel(minutes.toInt(), 60, "min") { selectedMinutes ->
                            val limit =
                                Duration.ofHours(hours).plusMinutes(selectedMinutes.toLong())
                            update(schedule.copy(limit = limit))
                        }
                    }
                }
            }
            Text(if (schedule.daily) "per day" else "per hour", color = Muted)
        }
        Column(card.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(wide, verticalAlignment = Alignment.CenterVertically) {
                Label("Times")
                Spacer(Modifier.weight(1f))
                Text("All day long  ", color = Muted)
                Switch(schedule.all, { update(schedule.copy(all = it)) })
            }
            if (!schedule.all)
                Row(wide, horizontalArrangement = Arrangement.SpaceBetween) {
                    TimeButton("Start", schedule.start) { update(schedule.copy(start = it)) }
                    TimeButton("End", schedule.end) { update(schedule.copy(end = it)) }
                }
        }
        Column(card.padding(16.dp), verticalArrangement = gap) {
            val days = schedule.days
            Row(wide, horizontalArrangement = Arrangement.SpaceBetween) {
                Label("Days")
                Text(
                    when (days.size) {
                        7 -> "Every day"
                        1 -> "Every " + days.single().displayName()
                        else -> "${days.size} days"
                    },
                    color = Muted,
                )
            }
            Row(wide, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DayOfWeek.entries.forEach { day ->
                    val on = day in days
                    Box(
                        Modifier.weight(1f)
                            .aspectRatio(1f)
                            .background(if (on) Blue else Pale, CircleShape)
                            .semantics {
                                contentDescription = day.displayName()
                                this.selected = on
                            }
                            .clickable {
                                update(schedule.copy(days = if (on) days - day else days + day))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            day.displayName().take(1),
                            color = if (on) Color.White else Muted,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        Line {
            Label("Enabled")
            Spacer(Modifier.weight(1f))
            Switch(schedule.enabled, { update(schedule.copy(enabled = it)) })
        }
        if (delete != null) TextButton(delete, wide) { Text("Delete schedule", color = Color.Red) }
    }
}

@Composable
private fun RowScope.Wheel(value: Int, count: Int, unit: String, change: (Int) -> Unit) {
    val state = rememberLazyListState(value)
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(change)
    LaunchedEffect(state) {
        snapshotFlow { if (state.isScrollInProgress) null else state.firstVisibleItemIndex }
            .collect { if (it != null) current(it) }
    }
    LazyColumn(
        Modifier.weight(1f).height(210.dp),
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
    ) {
        items(count + 6) { index ->
            val n = index - 3
            val distance = kotlin.math.abs(n - state.firstVisibleItemIndex)
            Box(
                wide.height(30.dp).clickable(enabled = n in 0 until count) {
                    scope.launch { state.animateScrollToItem(n) }
                },
                contentAlignment = Alignment.Center,
            ) {
                if (n in 0 until count)
                    Text(
                        if (distance == 0) "$n $unit" else "$n",
                        fontSize = (21 - distance.coerceAtMost(3) * 2).sp,
                        fontWeight = if (distance == 0) FontWeight.Bold else FontWeight.Normal,
                        color = Color.Black.copy(alpha = 1f - distance.coerceAtMost(4) * .22f),
                    )
            }
        }
    }
}

@Composable
private fun TimeButton(label: String, time: LocalTime, onChange: (LocalTime) -> Unit) {
    val context = LocalContext.current
    TextButton(
        onClick = {
            TimePickerDialog(
                    context,
                    { _, hour, minute -> onChange(LocalTime.of(hour, minute)) },
                    time.hour,
                    time.minute,
                    true,
                )
                .show()
        },
    ) {
        Text("$label $time")
    }
}
