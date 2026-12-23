package com.yourtime.app.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yourtime.app.BuildConfig
import com.yourtime.app.R
import com.yourtime.app.data.LimitAction
import com.yourtime.app.data.ReelMode
import com.yourtime.app.data.Repo
import com.yourtime.app.data.Schedule
import com.yourtime.app.service.GuardService
import com.yourtime.app.util.LocaleUtil
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

private fun fmt(min: Int) = "%02d:%02d".format(min / 60, min % 60)

@Composable
fun SettingsScreen(openGuide: () -> Unit) {
    val d by Repo.data.collectAsState()
    val s = d.settings
    val ctx = LocalContext.current
    var charError by remember { mutableStateOf<Int?>(null) }
    var confirmImport by remember { mutableStateOf(false) }
    var addSchedule by remember { mutableStateOf(false) }
    var resetPicker by remember { mutableStateOf(false) }
    var payList by remember { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(Repo.exportJson().toByteArray()) } }.isSuccess
            Toast.makeText(ctx, if (ok) R.string.backup_saved else R.string.backup_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val raw = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            val err = if (raw == null) "Cannot read file" else Repo.importJson(raw)
            Toast.makeText(ctx, err ?: ctx.getString(R.string.backup_restored), Toast.LENGTH_LONG).show()
        }
    }
    val charLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) charError = CharacterStore.import(ctx, uri)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        // ---------------------------------------------------------------- general
        SectionTitle(stringResource(R.string.set_general))
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dark_theme), modifier = Modifier.weight(1f))
                Switch(checked = s.dark, onCheckedChange = { Repo.setDark(it) })
            }
            var langMenu by remember { mutableStateOf(false) }
            Text(stringResource(R.string.language), modifier = Modifier.padding(top = 10.dp), fontWeight = FontWeight.SemiBold)
            Box(Modifier.padding(top = 4.dp)) {
                OutlinedButton(onClick = { langMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(LocaleUtil.languages.firstOrNull { it.first == s.lang }?.second ?: s.lang)
                }
                DropdownMenu(expanded = langMenu, onDismissRequest = { langMenu = false }) {
                    LocaleUtil.languages.forEach { (code, name) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { langMenu = false; Repo.setLang(code) })
                    }
                }
            }
        }

        // ---------------------------------------------------------------- limits
        SectionTitle(stringResource(R.string.set_limits))
        SoftCard {
            var limitText by remember(s.sessionLimit) { mutableStateOf(s.sessionLimit.toString()) }
            OutlinedTextField(
                value = limitText,
                onValueChange = { v ->
                    limitText = v.filter { it.isDigit() }.take(5)
                    limitText.toIntOrNull()?.takeIf { it >= 1 }?.let { Repo.setLimit(it) }
                },
                label = { Text(stringResource(R.string.session_limit)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.session_limit_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Text(stringResource(R.string.when_limit), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = s.limitAction == LimitAction.WARN, onClick = { Repo.setLimitAction(LimitAction.WARN) },
                    label = { Text(stringResource(R.string.limit_warn)) })
                FilterChip(selected = s.limitAction == LimitAction.CLOSE, onClick = { Repo.setLimitAction(LimitAction.CLOSE) },
                    label = { Text(stringResource(R.string.limit_close)) })
            }
            if (s.limitAction == LimitAction.CLOSE) {
                Text(stringResource(R.string.break_after), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 5, 10).forEach { m ->
                        FilterChip(selected = s.breakMinutes == m, onClick = { Repo.setBreakMinutes(m) },
                            label = { Text(if (m == 0) stringResource(R.string.no_break) else stringResource(R.string.break_min, m)) })
                    }
                }
            }
            Text(stringResource(R.string.daily_limit), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
            Text(stringResource(R.string.daily_limit_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 20, 50, 100, 200).forEach { n ->
                    FilterChip(selected = s.dailyLimit == n, onClick = { Repo.setDailyLimit(n) },
                        label = { Text(if (n == 0) stringResource(R.string.daily_limit_off) else n.toString()) })
                }
            }
            var cdText by remember(s.countdownSec) { mutableStateOf(s.countdownSec.toString()) }
            OutlinedTextField(
                value = cdText,
                onValueChange = { v ->
                    cdText = v.filter { it.isDigit() }.take(4)
                    cdText.toIntOrNull()?.takeIf { it >= 5 }?.let { Repo.setCountdown(it) }
                },
                label = { Text(stringResource(R.string.countdown_label)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            )
            Text(stringResource(R.string.countdown_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Text(stringResource(R.string.daily_reset), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
            Text(stringResource(R.string.daily_reset_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { resetPicker = true }, modifier = Modifier.padding(top = 6.dp)) { Text(fmt(s.resetMinute)) }
        }

        // ---------------------------------------------------------------- schedule
        SectionTitle(stringResource(R.string.set_schedule))
        Text(stringResource(R.string.schedule_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
        d.schedules.forEach { sc ->
            SoftCard(Modifier.padding(bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(sc.name.ifBlank { stringResource(R.string.schedule_unnamed) }, fontWeight = FontWeight.SemiBold)
                        Text("${fmt(sc.startMin)} – ${fmt(sc.endMin)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val loc = Locale.forLanguageTag(s.lang)
                        Text((0..6).filter { (sc.days shr it) and 1 == 1 }.joinToString(" ") { DayOfWeek.of(it + 1).getDisplayName(TextStyle.SHORT, loc) },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = sc.enabled, onCheckedChange = { Repo.setScheduleEnabled(sc.id, it) })
                    IconButton(onClick = { Repo.removeSchedule(sc.id) }) { Icon(Icons.Default.Delete, stringResource(R.string.remove)) }
                }
            }
        }
        OutlinedButton(onClick = { addSchedule = true }) { Text(stringResource(R.string.add_schedule)) }

        // ---------------------------------------------------------------- character
        SectionTitle(stringResource(R.string.set_character))
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CharacterPreview(s.character, 88.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(stringResource(if (s.character == "default") R.string.char_default else R.string.char_custom), fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.char_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { charLauncher.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.char_upload)) }
                if (s.character != "default") OutlinedButton(onClick = { CharacterStore.resetToDefault(ctx) }) { Text(stringResource(R.string.char_use_default)) }
            }
        }

        // ---------------------------------------------------------------- safety
        SectionTitle(stringResource(R.string.set_payment))
        SoftCard {
            val canToggle = com.yourtime.app.service.PaymentGuard.canToggle(ctx)
            val canSee = com.yourtime.app.service.PaymentGuard.canSeeFront(ctx)
            Text(stringResource(if (canToggle && canSee) R.string.pay_ready else R.string.pay_need), style = MaterialTheme.typography.bodyMedium)
            if (!canSee) OutlinedButton(
                onClick = { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text(stringResource(R.string.pay_usage_btn)) }
            if (!canToggle) Text(com.yourtime.app.service.PaymentGuard.GRANT_COMMAND, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            OutlinedButton(onClick = { payList = true }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.pay_list_btn)) }
        }
        SectionTitle(stringResource(R.string.set_safety))
        SoftCard { Text(stringResource(R.string.safety_body), style = MaterialTheme.typography.bodyMedium) }

        // ---------------------------------------------------------------- backup
        SectionTitle(stringResource(R.string.set_backup))
        SoftCard {
            Text(stringResource(R.string.backup_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { exportLauncher.launch("yourtime-backup.json") }) { Text(stringResource(R.string.backup_export)) }
                OutlinedButton(onClick = { confirmImport = true }) { Text(stringResource(R.string.backup_import)) }
            }
        }

        // ---------------------------------------------------------------- guide + about
        SectionTitle(stringResource(R.string.set_help))
        SoftCard {
            Text(stringResource(R.string.guide_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = openGuide, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.run_guide)) }
        }
        SectionTitle(stringResource(R.string.set_about))
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                taps++
                if (taps >= 7 && !s.devUnlocked) {
                    Repo.setDevUnlocked(true)
                    Toast.makeText(ctx, R.string.dev_unlocked, Toast.LENGTH_SHORT).show()
                }
            }) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(56.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.version_fmt, BuildConfig.VERSION_NAME), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.offline_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // ---------------------------------------------------------------- developer (hidden until unlocked)
        if (s.devUnlocked) {
            SectionTitle(stringResource(R.string.set_developer))
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.dev_mode), fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.dev_mode_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = s.devMode, onCheckedChange = { Repo.setDevMode(it) })
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        GuardService.instance?.reloadRules()
                        Toast.makeText(ctx, R.string.dev_rules_reloaded, Toast.LENGTH_SHORT).show()
                    }) { Text(stringResource(R.string.dev_reload_rules)) }
                }
                SwitcherDebug()
                if (s.devMode) {
                    val info by Repo.devInfo.collectAsState()
                    Text(info.ifBlank { stringResource(R.string.dev_waiting) }, fontFamily = FontFamily.Monospace, fontSize = 10.sp,
                        modifier = Modifier.padding(top = 10.dp))
                }
                TextButton(onClick = { Repo.setDevUnlocked(false); taps = 0 }) { Text(stringResource(R.string.dev_hide)) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    // ------------------------------------------------------------------ dialogs
    if (payList) PaymentListDialog(onDismiss = { payList = false })
    if (resetPicker) TimeDialog(s.resetMinute, onDismiss = { resetPicker = false }) { Repo.setResetMinute(it); resetPicker = false }
    if (addSchedule) ScheduleDialog(onDismiss = { addSchedule = false }) { Repo.addSchedule(it); addSchedule = false }
    charError?.let { err ->
        AlertDialog(onDismissRequest = { charError = null }, title = { Text(stringResource(R.string.char_rejected)) },
            text = { Text(stringResource(err)) },
            confirmButton = { TextButton(onClick = { charError = null }) { Text(stringResource(R.string.ok)) } })
    }
    if (confirmImport) AlertDialog(
        onDismissRequest = { confirmImport = false },
        title = { Text(stringResource(R.string.backup_import)) },
        text = { Text(stringResource(R.string.backup_import_warn)) },
        confirmButton = { TextButton(onClick = { confirmImport = false; importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text(stringResource(R.string.continue_label)) } },
        dismissButton = { TextButton(onClick = { confirmImport = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initialMin: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val st = rememberTimePickerState(initialMin / 60, initialMin % 60, true)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = st) },
        confirmButton = { TextButton(onClick = { onPick(st.hour * 60 + st.minute) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ScheduleDialog(onDismiss: () -> Unit, onSave: (Schedule) -> Unit) {
    var name by remember { mutableStateOf("") }
    var days by remember { mutableIntStateOf(0b0011111) }
    var start by remember { mutableIntStateOf(22 * 60) }
    var end by remember { mutableIntStateOf(7 * 60) }
    var pick by remember { mutableIntStateOf(0) } // 1 start, 2 end
    val loc = Locale.forLanguageTag(Repo.data.collectAsState().value.settings.lang)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_schedule)) },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text(stringResource(R.string.schedule_name)) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (0..6).forEach { i ->
                        val on = (days shr i) and 1 == 1
                        Box(
                            Modifier.size(34.dp)
                                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                .clickable { days = days xor (1 shl i) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                DayOfWeek.of(i + 1).getDisplayName(TextStyle.NARROW, loc),
                                color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pick = 1 }) { Text(fmt(start)) }
                    Text("–")
                    OutlinedButton(onClick = { pick = 2 }) { Text(fmt(end)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = days != 0, onClick = { onSave(Schedule(UUID.randomUUID().toString(), name.trim(), days, start, end)) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    if (pick != 0) TimeDialog(if (pick == 1) start else end, onDismiss = { pick = 0 }) { if (pick == 1) start = it else end = it; pick = 0 }
}


/** Payment & bank apps: every launchable app with a tick; ticked = Your Time always stays off while it is open. */
@Composable
private fun PaymentListDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val d by Repo.data.collectAsState()
    val apps = remember {
        val pm = ctx.packageManager
        runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != ctx.packageName }.distinctBy { it.first }
        }.getOrDefault(emptyList())
    }
    // ticked apps first (as they were when the list opened), then by name
    val order = remember { apps.sortedWith(compareBy({ !com.yourtime.app.service.PaymentGuard.isPayment(it.first) }, { it.second.lowercase() })) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pay_list_btn)) },
        text = {
            Column {
                Text(stringResource(R.string.pay_list_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(top = 8.dp).height(420.dp)) {
                    items(order.size) { i ->
                        val (pkg, label) = order[i]
                        d.settings.payExtra.size + d.settings.payRemoved.size     // re-read when the lists change
                        val on = com.yourtime.app.service.PaymentGuard.isPayment(pkg)
                        Row(Modifier.fillMaxWidth().clickable { Repo.setPayment(pkg, !on) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked = on, onCheckedChange = { Repo.setPayment(pkg, it) })
                            Column(Modifier.weight(1f)) {
                                Text(label)
                                Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

/** Developer panel: what the switcher sees right now and the last 50 on/off switches. */
@Composable
private fun SwitcherDebug() {
    val ctx = LocalContext.current
    val now by androidx.compose.runtime.produceState(0L) { while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) } }
    val pg = com.yourtime.app.service.PaymentGuard
    val fmt = remember { java.text.SimpleDateFormat("HH:mm:ss", Locale.US) }
    val text = remember(now) {
        buildString {
            appendLine("Switcher mode: ${pg.switcher(ctx)} (special permission ${pg.canToggle(ctx)}, usage access ${pg.canSeeFront(ctx)})")
            appendLine("Front app: ${com.yourtime.app.service.KeeperService.currentFront ?: "?"}")
            appendLine("Service in Android's list: ${pg.isListed(ctx)}, running: ${GuardService.instance != null}")
            appendLine("Keeper running: ${com.yourtime.app.service.KeeperService.running}")
            appendLine("Told by Android (no polling): ${com.yourtime.app.service.KeeperService.eventDriven}")
            appendLine("Battery unrestricted: ${com.yourtime.app.service.SelfCheck.batteryFree(ctx)}")
            val (kills, last) = com.yourtime.app.service.SelfCheck.kills(ctx)
            appendLine("Killed by the phone, last 24 h: $kills${last?.let { " (last ${fmt.format(java.util.Date(it))})" } ?: ""}")
            appendLine("Advanced Protection: ${com.yourtime.app.service.SelfCheck.advancedProtection(ctx) ?: "unknown"}")
            appendLine("Issues: ${com.yourtime.app.service.SelfCheck.issues(ctx).joinToString().ifEmpty { "none" }}")
            appendLine("--- last switches ---")
            com.yourtime.app.service.SwitchLog.all(ctx).forEach { e ->
                appendLine("${fmt.format(java.util.Date(e.at))} ${if (e.on) "ON " else "OFF"} ${e.why}")
            }
        }
    }
    Text(text, fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp))
}
