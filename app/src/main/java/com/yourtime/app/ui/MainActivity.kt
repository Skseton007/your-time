package com.yourtime.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.yourtime.app.R
import com.yourtime.app.data.ReelMode
import com.yourtime.app.data.Repo
import com.yourtime.app.service.GuardService
import com.yourtime.app.service.Notifier
import com.yourtime.app.util.LocaleUtil
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** produceState for timers: runs only while the screen is visible, so nothing ticks after the app is left. */
@Composable
fun <T> produceWhileVisible(initial: T, key: Any?, block: suspend androidx.compose.runtime.ProduceStateScope<T>.() -> Unit): State<T> {
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    return produceState(initial, key, owner) {
        val scope = this
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { scope.block() }
    }
}

/** Bumped on every onResume so permission checks re-run after returning from system settings. */
object UiTick { val resume = mutableIntStateOf(0) }

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleUtil.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }

    override fun onResume() {
        super.onResume()
        UiTick.resume.intValue++
        Repo.applyDue()
        val s = Repo.data.value.settings
        if (s.guideDone && s.master && !GuardService.armed(this)) Notifier.protectionOff(this)
        com.yourtime.app.service.SelfCheck.run(this, "app opened")
    }
}

data class Perms(val accessibility: Boolean, val overlay: Boolean, val notifications: Boolean, val battery: Boolean) {
    val core get() = accessibility && overlay
}

fun readPerms(ctx: Context): Perms {
    val notif = if (Build.VERSION.SDK_INT >= 33)
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    else true
    val battery = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    return Perms(GuardService.armed(ctx), Settings.canDrawOverlays(ctx), notif, battery)
}

@Composable
fun rememberPerms(): Perms {
    val ctx = LocalContext.current
    val tick = UiTick.resume.intValue
    return remember(tick) { readPerms(ctx) }
}

@Composable
fun rememberNowMs(active: Boolean): State<Long> = produceWhileVisible(System.currentTimeMillis(), active) {
    while (active) { value = System.currentTimeMillis(); delay(500) }
}

@Composable
fun App() {
    val d by Repo.data.collectAsState()
    YourTimeTheme(d.settings.dark) {
        val ctx = LocalContext.current
        val initialLang = remember { d.settings.lang }
        LaunchedEffect(d.settings.lang) { if (d.settings.lang != initialLang) (ctx as? Activity)?.recreate() }
        var showGuide by remember { mutableStateOf(false) }
        androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
            if (!d.settings.guideDone || showGuide) {
                GuideScreen(onFinish = { showGuide = false; Repo.setGuideDone(true) })
            } else {
                MainScaffold(openGuide = { showGuide = true })
            }
        }
    }
}

private data class Tab(val label: Int, val icon: ImageVector)

@Composable
fun MainScaffold(openGuide: () -> Unit) {
    val tabs = listOf(
        Tab(R.string.tab_home, Icons.Default.Home), Tab(R.string.tab_apps, Icons.Default.Menu),
        Tab(R.string.tab_keywords, Icons.Default.Search), Tab(R.string.tab_stats, Icons.Default.DateRange),
        Tab(R.string.tab_settings, Icons.Default.Settings),
    )
    var sel by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = sel == i, onClick = { sel = i },
                        icon = { Icon(t.icon, null) }, label = { Text(stringResource(t.label), maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            PendingBanner()
            when (sel) {
                0 -> HomeScreen(goApps = { sel = 1 }, openGuide = openGuide)
                1 -> AppsScreen()
                2 -> KeywordsScreen()
                3 -> StatsScreen()
                else -> SettingsScreen(openGuide = openGuide)
            }
        }
    }
}

// ---------------------------------------------------------------------------- shared bits

@Composable
fun modeLabel(m: ReelMode?): String = when (m) {
    ReelMode.BLOCKED -> stringResource(R.string.mode_blocked)
    ReelMode.COUNTER -> stringResource(R.string.mode_counter)
    ReelMode.UNRESTRICTED -> stringResource(R.string.mode_unrestricted)
    null -> stringResource(R.string.mode_global)
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
}

@Composable
fun SoftCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

private fun pendingLabelRes(kind: String): Int = when (kind) {
    "MASTER_OFF" -> R.string.pk_master
    "FOCUS_OFF" -> R.string.pk_focus
    "REMOVE_APP" -> R.string.pk_remove_app
    "SET_MODE" -> R.string.pk_relax_mode
    "SET_GLOBAL" -> R.string.pk_global
    "RESTORE_MODES" -> R.string.pk_restore
    "FILTER_OFF" -> R.string.pk_filter_off
    "REMOVE_KEYWORD" -> R.string.pk_remove_kw
    "DAILY_LIMIT" -> R.string.pk_daily
    "PAY_ADD" -> R.string.pk_pay_add
    "SCHED_OFF" -> R.string.pk_sched_off
    else -> R.string.pk_remove_sched
}

/** The 30-second rule: every pending relaxation is listed here with a Cancel button. */
@Composable
fun PendingBanner() {
    val d by Repo.data.collectAsState()
    val now by rememberNowMs(d.pending.isNotEmpty())
    if (d.pending.isEmpty()) return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        d.pending.forEach { p ->
            val secs = ((p.applyAt - now) / 1000 + 1).coerceIn(0, d.settings.countdownSec.toLong())
            val name = when (p.kind) {
                "SET_MODE", "REMOVE_APP", "FILTER_OFF", "PAY_ADD" -> d.apps.firstOrNull { it.pkg.equals(p.key, true) }?.label
                else -> null
            }
            val label = stringResource(pendingLabelRes(p.kind)) + (if (name != null) ": $name" else "")
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.pending_fmt, label, secs.toInt()),
                        color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { Repo.cancelPending(p.id) }) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}
