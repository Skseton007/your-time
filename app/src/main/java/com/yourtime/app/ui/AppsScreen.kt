package com.yourtime.app.ui

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.yourtime.app.R
import com.yourtime.app.data.AppRule
import com.yourtime.app.data.ReelMode
import com.yourtime.app.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppIcon(pkg: String, size: Dp) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }
    }
    bmp?.let { Image(it, null, Modifier.size(size)) } ?: Box(Modifier.size(size))
}

private data class Installed(val pkg: String, val label: String)

@Composable
fun AppsScreen() {
    val d by Repo.data.collectAsState()
    var picking by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tab_apps), style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = { picking = true }) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(R.string.add_app))
            }
        }
        Text(stringResource(R.string.apps_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))

        // Focus mode / a schedule overrides every per-app mode: say so loudly, or it looks like the choice "does nothing".
        val focus = d.settings.master && d.settings.focusActive
        val sched = d.settings.master && !focus && Repo.scheduleActive(d)
        if (focus || sched) {
            SoftCard {
                Text(stringResource(if (focus) R.string.override_focus else R.string.override_schedule),
                    color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                if (focus && d.pending.none { it.kind == "FOCUS_OFF" }) {
                    Button(onClick = { Repo.setFocus(false) }, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.turn_off_focus))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (d.apps.isEmpty()) SoftCard { Text(stringResource(R.string.no_apps_yet), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        d.apps.forEach { a -> AppCard(a, d.settings.globalMode, Repo.effectiveMode(a, d)); Spacer(Modifier.height(10.dp)) }
    }
    if (picking) AppPicker(onDismiss = { picking = false }, already = d.apps.map { it.pkg }.toSet())
}

@Composable
private fun AppCard(a: AppRule, global: ReelMode, effective: ReelMode) {
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(a.pkg, 40.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(a.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(a.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { confirmRemove = true }) { Icon(Icons.Default.Delete, stringResource(R.string.remove)) }
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.reels_mode), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box {
            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                Text(modeLabel(a.mode ?: global))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                ReelMode.values().forEach { m ->
                    DropdownMenuItem(text = { Text(modeLabel(m)) }, onClick = { menu = false; Repo.setAppMode(a.pkg, m) })
                }
            }
        }
        Text(modeHelp(a.mode ?: global), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        if (effective != (a.mode ?: global)) {
            Text(stringResource(R.string.right_now_fmt, modeLabel(effective)), color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        }
        // Why nothing would ever show up in this app, said here instead of failing quietly.
        val ctx = LocalContext.current
        val enabled = remember(a.pkg, UiTick.resume.intValue) {
            runCatching { ctx.packageManager.getApplicationInfo(a.pkg, 0).enabled }.getOrDefault(false)
        }
        val why = when {
            !enabled -> R.string.app_disabled
            com.yourtime.app.service.PaymentGuard.isPayment(a.pkg) -> R.string.app_in_payment
            Repo.dailyLimitReached(a.pkg) -> R.string.app_daily_reached
            else -> null
        }
        if (why != null) Text(stringResource(why), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
            Text(stringResource(R.string.keyword_filter), modifier = Modifier.weight(1f))
            Switch(checked = a.keywordFilter, onCheckedChange = { Repo.setKeywordFilter(a.pkg, it) })
        }
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text(stringResource(R.string.remove_app_title, a.label)) },
        text = { Text(stringResource(R.string.remove_app_body)) },
        confirmButton = { TextButton(onClick = { confirmRemove = false; Repo.removeApp(a.pkg) }) { Text(stringResource(R.string.remove)) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun modeHelp(m: ReelMode): String = stringResource(when (m) {
    ReelMode.BLOCKED -> R.string.help_blocked
    ReelMode.COUNTER -> R.string.help_counter
    ReelMode.UNRESTRICTED -> R.string.help_unrestricted
})

@Composable
private fun AppPicker(onDismiss: () -> Unit, already: Set<String>) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val apps by produceState(emptyList<Installed>()) {
        value = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
                .map { Installed(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                .distinctBy { it.pkg }
                .filter { it.pkg != ctx.packageName }
                .sortedWith(compareByDescending<Installed> { it.pkg == "com.google.android.youtube" || it.pkg == "com.instagram.android" }
                    .thenBy { it.label.lowercase() })
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pick_app)) },
        text = {
            Column {
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.search)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(340.dp)) {
                    items(apps.filter { it.label.contains(query, true) || it.pkg.contains(query, true) }, key = { it.pkg }) { a ->
                        val added = a.pkg in already
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !added) { Repo.addApp(a.pkg, a.label); onDismiss() }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AppIcon(a.pkg, 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(a.label, fontWeight = FontWeight.Medium)
                                Text(a.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (added) Text(stringResource(R.string.added), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
