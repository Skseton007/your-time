package com.yourtime.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.yourtime.app.data.ReelMode
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yourtime.app.R
import com.yourtime.app.data.Repo

private const val STORE_URL = "https://coursewala-official.vercel.app/"

@Composable
fun HomeScreen(goApps: () -> Unit, openGuide: () -> Unit) {
    val d by Repo.data.collectAsState()
    val ctx = LocalContext.current
    val perms = rememberPerms()
    val s = d.settings
    val total = Repo.todayTotal(d)
    val today = d.stats[Repo.dayKey(d = d)] ?: emptyMap()
    val masterPending = d.pending.any { it.kind == "MASTER_OFF" }
    val focusPending = d.pending.any { it.kind == "FOCUS_OFF" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            // "Our Store": opens the same store page as OnlyFlow, in the browser.
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(STORE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.ShoppingCart, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.our_store), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))

        if (!perms.core) {
            SoftCard {
                Text(stringResource(R.string.setup_needed), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.setup_needed_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!perms.accessibility) Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                        Text(stringResource(R.string.open_accessibility))
                    }
                    if (!perms.overlay) Button(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                    }) { Text(stringResource(R.string.open_overlay)) }
                }
                OutlinedButton(onClick = openGuide, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.run_guide)) }
            }
            Spacer(Modifier.height(12.dp))
        }

        // Self-check: every problem gets a card with the one step that fixes it (never fail quietly).
        val tick = UiTick.resume.intValue
        val issues = remember(tick, s.master) { com.yourtime.app.service.SelfCheck.issues(ctx) }
        if (issues.isNotEmpty()) {
            AttentionCard(issues)
            Spacer(Modifier.height(12.dp))
        }

        // master switch
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.master_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(when {
                            masterPending -> R.string.master_turning_off
                            s.master -> R.string.master_on
                            else -> R.string.master_off
                        }),
                        color = if (s.master) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.master, onCheckedChange = { Repo.setMaster(it) })
            }
            if (s.master) Text(stringResource(R.string.thirty_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))

        // focus mode
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.focus_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(when {
                            focusPending -> R.string.master_turning_off
                            s.focusActive -> R.string.focus_on
                            Repo.scheduleActive(d) -> R.string.focus_schedule_on
                            else -> R.string.focus_off
                        }),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.focusActive, onCheckedChange = { Repo.setFocus(it) })
            }
            if (s.master && (s.focusActive || Repo.scheduleActive(d))) Text(
                stringResource(if (s.focusActive) R.string.override_focus else R.string.override_schedule),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(12.dp))

        // global reels mode: sets every app at once
        SoftCard {
            val modes = d.apps.map { it.mode ?: s.globalMode }.toSet()
            var menu by remember { mutableStateOf(false) }
            Text(stringResource(R.string.global_mode), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.global_mode_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (modes.size > 1) stringResource(R.string.mode_mixed) else modeLabel(modes.firstOrNull() ?: s.globalMode))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    ReelMode.values().forEach { m ->
                        DropdownMenuItem(text = { Text(modeLabel(m)) }, onClick = { menu = false; Repo.setGlobalMode(m) })
                    }
                }
            }
            val canRestore = s.prevModes.isNotEmpty() && d.apps.any { a -> s.prevModes[a.pkg]?.let { it != (a.mode ?: s.globalMode).name } == true }
            if (canRestore) OutlinedButton(onClick = { Repo.restorePrevModes() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.restore_modes))
            }
        }
        Spacer(Modifier.height(12.dp))

        // today
        SoftCard {
            Text(stringResource(R.string.today_total), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(total.toString(), fontSize = 56.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.reels_watched), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (today.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                today.entries.sortedByDescending { it.value }.forEach { (pkg, n) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(d.apps.firstOrNull { it.pkg == pkg }?.label ?: pkg, modifier = Modifier.weight(1f))
                        Text(n.toString(), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        SectionTitle(stringResource(R.string.your_apps))
        if (d.apps.isEmpty()) {
            SoftCard {
                Text(stringResource(R.string.no_apps_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = goApps, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.add_app)) }
            }
        } else {
            d.apps.forEach { a ->
                val eff = Repo.effectiveMode(a, d)
                SoftCard(Modifier.padding(bottom = 8.dp).clickable { goApps() }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(a.pkg, 36.dp)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(a.label, fontWeight = FontWeight.SemiBold)
                            Text(
                                modeLabel(a.mode ?: s.globalMode),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (eff != (a.mode ?: s.globalMode)) {
                            Text(modeLabel(eff), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun AttentionCard(issues: List<com.yourtime.app.service.SelfCheck.Issue>) {
    val ctx = LocalContext.current
    SoftCard {
        Text(stringResource(R.string.attn_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.error)
        issues.forEach { issue ->
            Spacer(Modifier.height(8.dp))
            when (issue) {
                com.yourtime.app.service.SelfCheck.Issue.GRANT_MISSING -> {
                    val cmd = com.yourtime.app.service.PaymentGuard.GRANT_COMMAND
                    Text(stringResource(R.string.attn_grant), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(cmd, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    OutlinedButton(onClick = {
                        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("adb", cmd))
                        android.widget.Toast.makeText(ctx, R.string.attn_copied, android.widget.Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.padding(top = 6.dp)) { Text(stringResource(R.string.attn_copy)) }
                }
                com.yourtime.app.service.SelfCheck.Issue.USAGE_MISSING -> {
                    Text(stringResource(R.string.attn_usage), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, modifier = Modifier.padding(top = 6.dp)) { Text(stringResource(R.string.pay_usage_btn)) }
                }
                com.yourtime.app.service.SelfCheck.Issue.BATTERY -> {
                    Text(stringResource(R.string.attn_battery), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = {
                        runCatching {
                            @android.annotation.SuppressLint("BatteryLife")
                            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                            ctx.startActivity(i)
                        }.onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                    }, modifier = Modifier.padding(top = 6.dp)) { Text(stringResource(R.string.attn_battery_btn)) }
                }
                com.yourtime.app.service.SelfCheck.Issue.BLOCKED -> {
                    Text(stringResource(R.string.attn_blocked), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (com.yourtime.app.service.SelfCheck.advancedProtection(ctx) == true)
                        Text(stringResource(R.string.attn_aapm_on), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                    OutlinedButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }, modifier = Modifier.padding(top = 6.dp)) { Text(stringResource(R.string.attn_security_btn)) }
                }
            }
        }
    }
}
