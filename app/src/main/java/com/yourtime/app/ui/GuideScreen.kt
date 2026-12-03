package com.yourtime.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yourtime.app.R
import kotlinx.coroutines.delay

/*
 * Setup guide v2 (2026-11-22). 16 pages in two parts: Part 1 = permissions, Part 2 = how to use every feature.
 * Text of each page lives in one string-array (strings.xml in res/values and res/values-hi, guide_p0..guide_p15):
 *   item 0 = title, item 1 = intro, item 2 = tip (may be empty), items 3.. = numbered steps.
 * Each page has an animated mini-demo (Demo*) that loops while the page is open.
 * If you add or reorder a page: update PAGES, PAGE_ARRAYS, chapterOf() and the "step N" mentions in guide_p5.
 */
private const val PAGES = 16

private val PAGE_ARRAYS = intArrayOf(
    R.array.guide_p0, R.array.guide_p1, R.array.guide_p2, R.array.guide_p3,
    R.array.guide_p4, R.array.guide_p5, R.array.guide_p6, R.array.guide_p7,
    R.array.guide_p8, R.array.guide_p9, R.array.guide_p10, R.array.guide_p11,
    R.array.guide_p12, R.array.guide_p13, R.array.guide_p14, R.array.guide_p15,
)

private fun chapterOf(p: Int) = when {
    p <= 4 -> R.string.chapter_setup
    p <= 14 -> R.string.chapter_learn
    else -> R.string.chapter_done
}

@Composable
fun GuideScreen(onFinish: () -> Unit) {
    val perms = rememberPerms()
    var step by rememberSaveable { mutableIntStateOf(0) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { UiTick.resume.intValue++ }
    val cs = MaterialTheme.colorScheme

    val missing = when (step) {
        1 -> !perms.accessibility
        2 -> !perms.overlay
        3 -> !perms.notifications
        4 -> !perms.battery
        else -> false
    }

    Column(
        Modifier.fillMaxSize().background(cs.background)
            .windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(chapterOf(step)), color = cs.primary, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.guide_step_fmt, step + 1, PAGES), color = cs.onSurfaceVariant)
            }
            TextButton(onClick = onFinish) { Text(stringResource(R.string.guide_close)) }
        }

        // one bar per page: filled up to the current page, tap to jump
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(PAGES) { i ->
                val c by animateColorAsState(if (i <= step) cs.primary else cs.surfaceVariant, tween(300), label = "seg")
                Box(Modifier.weight(1f).height(20.dp).clickable { step = i }, contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(c))
                }
            }
        }

        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                val fwd = targetState > initialState
                (slideInHorizontally(tween(320)) { if (fwd) it / 4 else -it / 4 } + fadeIn(tween(320))) togetherWith
                    (slideOutHorizontally(tween(260)) { if (fwd) -it / 4 else it / 4 } + fadeOut(tween(200)))
            },
            label = "page",
        ) { p -> Page(p, perms, notifLauncher) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) TextButton(onClick = { step-- }) { Text(stringResource(R.string.back)) } else Spacer(Modifier.size(1.dp))
            if (step < PAGES - 1) {
                Button(onClick = { step++ }) {
                    Text(stringResource(when {
                        step == 0 -> R.string.start
                        missing -> R.string.skip_for_now
                        else -> R.string.next
                    }))
                }
            } else Button(onClick = onFinish) { Text(stringResource(R.string.finish)) }
        }
    }
}

// ------------------------------------------------------------------------------------------------ one page

@Composable
private fun Page(p: Int, perms: Perms, notif: ManagedActivityResultLauncher<String, Boolean>) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val lines = stringArrayResource(PAGE_ARRAYS[p]).toList()
    val steps = lines.drop(3)
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(p) { shown = 0; repeat(steps.size) { delay(150); shown++ } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(lines[0], style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
        if (lines[1].isNotBlank()) Text(lines[1], color = cs.onSurfaceVariant)
        Demo(p)

        when (p) {
            1 -> {
                Status(R.string.status_accessibility, perms.accessibility)
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                    Text(stringResource(R.string.open_accessibility))
                }
            }
            2 -> {
                Status(R.string.status_overlay, perms.overlay)
                Button(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) { Text(stringResource(R.string.open_overlay)) }
            }
            3 -> {
                Status(R.string.status_notifications, perms.notifications)
                if (Build.VERSION.SDK_INT >= 33 && !perms.notifications) {
                    Button(onClick = { notif.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                        Text(stringResource(R.string.allow_notifications))
                    }
                }
            }
            4 -> {
                Status(R.string.status_battery, perms.battery)
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                    Text(stringResource(R.string.open_battery))
                }
            }
            15 -> {
                Status(R.string.status_accessibility, perms.accessibility)
                Status(R.string.status_overlay, perms.overlay)
                Status(R.string.status_notifications, perms.notifications)
                Status(R.string.status_battery, perms.battery)
                Spacer(Modifier.height(8.dp))
            }
        }

        StepList(steps, shown)

        if (p == 1 && Build.VERSION.SDK_INT >= 33) {
            val r = stringArrayResource(R.array.guide_restricted).toList()
            Spacer(Modifier.height(10.dp))
            SoftCard {
                Text(r[0], fontWeight = FontWeight.SemiBold)
                r.drop(1).forEachIndexed { i, s -> Text("${i + 1}. $s", modifier = Modifier.padding(top = 4.dp)) }
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.open_app_info)) }
            }
        }

        if (p == 4) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.guide4_brand_title), fontWeight = FontWeight.SemiBold)
            val brand = Build.MANUFACTURER.lowercase()
            Text(stringResource(when {
                brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> R.string.brand_xiaomi
                brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") -> R.string.brand_oppo
                brand.contains("vivo") || brand.contains("iqoo") -> R.string.brand_vivo
                brand.contains("samsung") -> R.string.brand_samsung
                brand.contains("huawei") || brand.contains("honor") -> R.string.brand_huawei
                else -> R.string.brand_generic
            }), modifier = Modifier.padding(vertical = 4.dp))
        }

        if (lines[2].isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.primaryContainer).padding(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text("💡", modifier = Modifier.padding(end = 10.dp))
                Text(lines[2], color = cs.onPrimaryContainer, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Numbered steps that slide in one after the other. */
@Composable
private fun StepList(steps: List<String>, shown: Int) {
    val cs = MaterialTheme.colorScheme
    steps.forEachIndexed { i, s ->
        AnimatedVisibility(visible = shown > i, enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 2 }) {
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(26.dp).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = cs.onPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.width(12.dp))
                Text(s, modifier = Modifier.weight(1f).padding(top = 2.dp), color = cs.onSurface)
            }
        }
    }
}

@Composable
private fun Status(label: Int, ok: Boolean) {
    val cs = MaterialTheme.colorScheme
    val color by animateColorAsState(if (ok) cs.primary else cs.error, tween(400), label = "status")
    val s by animateFloatAsState(if (ok) 1f else 0.85f, spring(Spring.DampingRatioMediumBouncy), label = "statusScale")
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).scale(s).background(color.copy(alpha = 0.15f), CircleShape), contentAlignment = Alignment.Center) {
            Text(if (ok) "✓" else "✗", color = color, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(stringResource(label), fontWeight = FontWeight.SemiBold)
        Text("  " + stringResource(if (ok) R.string.status_ok else R.string.status_missing), color = cs.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------------------------------------ demo helpers

/** AnimatedVisibility without the Column/Box scope receiver (two nested scopes make the call ambiguous). */
@Composable
private fun Reveal(visible: Boolean, enter: EnterTransition = fadeIn(), content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = enter, exit = fadeOut()) { content() }
}

@Composable
private fun tickState(ms: Long): State<Int> = produceState(0, ms) { while (true) { delay(ms); value += 1 } }

@Composable
private fun pulse(): Float {
    val t = rememberInfiniteTransition(label = "pulse")
    val v by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "pulseV")
    return v
}

/** A row of the pretend phone screen. [hl] = pulsing highlight ring around it ("tap here"). */
@Composable
private fun MockRow(text: String, hl: Boolean, trailing: @Composable () -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    val a = if (hl) pulse() else 0f
    val bg by animateColorAsState(if (hl) cs.primary.copy(alpha = 0.12f) else cs.surface, label = "mockBg")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
            .border(2.dp, cs.primary.copy(alpha = a), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium, color = cs.onSurface)
        trailing()
    }
}

@Composable
private fun MockSwitch(on: Boolean) {
    val cs = MaterialTheme.colorScheme
    val track by animateColorAsState(if (on) cs.primary else cs.outline, tween(250), label = "track")
    val x by animateDpAsState(if (on) 20.dp else 2.dp, tween(250), label = "knob")
    Box(Modifier.size(42.dp, 24.dp).clip(CircleShape).background(track)) {
        Box(Modifier.offset(x, 2.dp).size(20.dp).background(Color.White, CircleShape))
    }
}

@Composable
private fun MockChip(text: String, selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.primary else cs.surfaceVariant, tween(250), label = "chipBg")
    val fg by animateColorAsState(if (selected) cs.onPrimary else cs.onSurfaceVariant, tween(250), label = "chipFg")
    Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 12.dp, vertical = 6.dp))
}

// ------------------------------------------------------------------------------------------------ demos

@Composable
private fun Demo(p: Int) {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 14.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (p) {
            0 -> DemoWelcome()
            1 -> DemoAccessibility()
            2 -> DemoOverlay()
            3 -> DemoNotification()
            4 -> DemoBattery()
            5 -> DemoHome()
            6 -> DemoAddApp()
            7 -> DemoModes()
            8 -> DemoGlobal()
            9 -> DemoFocus()
            10 -> DemoSchedule()
            11 -> DemoKeyword()
            12 -> DemoCounter()
            13 -> DemoCountdown()
            14 -> DemoStats()
            else -> DemoDone()
        }
    }
}

@Composable
private fun DemoWelcome() {
    val t = rememberInfiniteTransition(label = "logo")
    val s by t.animateFloat(1f, 1.1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "logoScale")
    Image(painterResource(R.drawable.logo), null, Modifier.size(96.dp).scale(s))
}

@Composable
private fun DemoAccessibility() {
    val tick by tickState(1300L)
    val ph = tick % 4
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Accessibility › Installed apps", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MockRow("Screen reader", false) { MockSwitch(false) }
        MockRow("Your Time", ph in 1..2) {
            if (ph == 3) Text("✓", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
            MockSwitch(ph >= 2)
        }
    }
}

@Composable
private fun DemoOverlay() {
    val tick by tickState(1700L)
    val covered = tick % 2 == 1
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1B1B1F)), contentAlignment = Alignment.Center) {
        Text("▶  Reel", color = Color.White, fontSize = 20.sp)
        AnimatedVisibility(covered, enter = fadeIn(tween(300)) + slideInVertically(tween(400)) { it }, exit = fadeOut(tween(300))) {
            Box(Modifier.fillMaxSize().background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.cover_blocked), color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DemoNotification() {
    val tick by tickState(1800L)
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(90.dp)) {
        AnimatedVisibility(tick % 3 != 0, enter = fadeIn(tween(300)) + slideInVertically(tween(450)) { -it }, exit = fadeOut(tween(300))) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surface).padding(12.dp)) {
                Text("🔔  " + stringResource(R.string.app_name), fontSize = 12.sp, color = cs.onSurfaceVariant)
                Text(stringResource(R.string.notif_off_title), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.notif_off_text), fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DemoBattery() {
    val tick by tickState(1600L)
    val on = tick % 2 == 1
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MockRow("Your Time · Battery", true) { MockChip(if (on) "Unrestricted" else "Optimized", on) }
        Text(if (on) "✓  Runs in the background" else "✗  May be stopped by the system", fontSize = 13.sp,
            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun DemoHome() {
    val tick by tickState(1300L)
    val idx = tick % 5
    val labels = listOf(R.string.master_title, R.string.focus_title, R.string.global_mode, R.string.today_total, R.string.your_apps)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, r ->
            MockRow(stringResource(r), idx == i) {
                if (i == 0) MockSwitch(true)
                if (i == 1) MockSwitch(false)
            }
        }
    }
}

@Composable
private fun DemoAddApp() {
    val tick by tickState(1700L)
    Box(Modifier.fillMaxWidth().height(112.dp)) {
        AnimatedContent(tick % 3, label = "addApp") { ph ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (ph) {
                    0 -> MockRow("+  " + stringResource(R.string.add_app), true)
                    1 -> {
                        MockRow("YouTube", false)
                        MockRow("Instagram", true)
                        MockRow("Facebook", false)
                    }
                    else -> MockRow("Instagram", false) { MockChip(stringResource(R.string.demo_blocked), true) }
                }
            }
        }
    }
}

@Composable
private fun DemoModes() {
    val tick by tickState(2200L)
    val idx = tick % 3
    val names = listOf(R.string.demo_blocked, R.string.demo_counter, R.string.demo_open)
    val help = listOf(R.string.help_blocked, R.string.help_counter, R.string.help_unrestricted)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { names.forEachIndexed { i, r -> MockChip(stringResource(r), idx == i) } }
        Box(Modifier.height(88.dp)) {
            AnimatedContent(idx, label = "modeHelp") { i ->
                Text(stringResource(help[i]), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DemoGlobal() {
    val tick by tickState(1900L)
    val idx = tick % 3
    val full = listOf(R.string.mode_blocked, R.string.mode_counter, R.string.mode_unrestricted)
    val short = listOf(R.string.demo_blocked, R.string.demo_counter, R.string.demo_open)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.global_mode), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MockRow(stringResource(full[idx]) + "  ▾", true)
        listOf("Instagram", "YouTube", "Facebook").forEach { n ->
            MockRow(n, false) { MockChip(stringResource(short[idx]), true) }
        }
    }
}

@Composable
private fun DemoFocus() {
    val tick by tickState(1800L)
    val on = tick % 2 == 1
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MockRow(stringResource(R.string.focus_title), true) { MockSwitch(on) }
        MockRow("Instagram", false) { MockChip(stringResource(if (on) R.string.demo_blocked else R.string.demo_counter), on) }
        MockRow("YouTube", false) { MockChip(stringResource(if (on) R.string.demo_blocked else R.string.demo_open), on) }
    }
}

@Composable
private fun DemoSchedule() {
    val tick by tickState(550L)
    val lit = tick % 10
    val cs = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("22:00 – 07:00", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, d ->
                val on = i < lit
                val bg by animateColorAsState(if (on) cs.primary else cs.surface, tween(200), label = "day")
                Box(Modifier.size(32.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                    Text(d, color = if (on) cs.onPrimary else cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Box(Modifier.height(22.dp)) {
            Reveal(lit >= 7) {
                Text("🔒  " + stringResource(R.string.demo_schedule_block), fontSize = 13.sp, color = cs.primary)
            }
        }
    }
}

@Composable
private fun DemoKeyword() {
    val tick by tickState(1800L)
    val covered = tick % 2 == 1
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.new_keyword) + ":", fontSize = 13.sp, color = cs.onSurfaceVariant)
            MockChip("gta", true)
        }
        Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(14.dp)).background(cs.surface), contentAlignment = Alignment.Center) {
            Text("GTA 6 new trailer 🎮", fontWeight = FontWeight.Medium)
            Reveal(covered, enter = fadeIn(tween(300)) + slideInVertically(tween(400)) { -it }) {
                Box(Modifier.fillMaxSize().background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.cover_kw, "gta"), color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DemoCounter() {
    val tick by tickState(900L)
    val count = (tick % 8).coerceAtMost(5)
    val limit = 5
    val cs = MaterialTheme.colorScheme
    val prog by animateFloatAsState(count / limit.toFloat(), tween(400), label = "count")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$count / $limit", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = if (count >= limit) cs.error else cs.primary)
        LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth())
        Box(Modifier.height(22.dp)) {
            Reveal(count >= limit) {
                Text(stringResource(R.string.banner_limit, limit), color = cs.error, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun DemoCountdown() {
    val tick by tickState(1400L)
    val ph = tick % 5
    val secs = listOf(30, 30, 20, 10, 0)[ph]
    val prog by animateFloatAsState(secs / 30f, tween(500), label = "cd")
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MockRow(stringResource(R.string.master_title), true) { MockSwitch(ph == 0 || ph == 1) }
        Box(Modifier.height(48.dp)) {
            Reveal(ph in 2..3) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.pending_fmt, stringResource(R.string.pk_master), secs), fontSize = 13.sp, color = cs.onSurfaceVariant)
                    LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun DemoStats() {
    val tick by tickState(900L)
    val targets = listOf(0.3f, 0.6f, 0.4f, 0.9f, 0.5f, 0.7f, 0.35f)
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        targets.indices.forEach { i ->
            val h by animateFloatAsState(targets[(i + tick) % targets.size], tween(600), label = "bar")
            Box(Modifier.weight(1f).fillMaxHeight(h).clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).background(cs.primary))
        }
    }
}

@Composable
private fun DemoDone() {
    val cs = MaterialTheme.colorScheme
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(250); go = true }
    val s by animateFloatAsState(if (go) 1f else 0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), label = "done")
    Box(Modifier.size(96.dp).scale(s).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
        Text("✓", color = cs.onPrimary, fontSize = 52.sp, fontWeight = FontWeight.Bold)
    }
}
