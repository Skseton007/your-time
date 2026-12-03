package com.yourtime.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourtime.app.R
import com.yourtime.app.data.AppData
import com.yourtime.app.data.AppRule
import com.yourtime.app.data.Keyword
import com.yourtime.app.data.KwAction
import com.yourtime.app.data.Repo
import com.yourtime.app.engine.KeywordMatcher

@Composable
private fun actionLabel(a: KwAction) = stringResource(when (a) {
    KwAction.DEFAULT -> R.string.kw_action_default
    KwAction.COVER -> R.string.kw_action_cover
    KwAction.SWIPE -> R.string.kw_action_swipe
    KwAction.BLOCK -> R.string.kw_action_block
})

/** Which apps a keyword works in. Nothing picked = all added apps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppChips(all: List<AppRule>, picked: Set<String>, onChange: (Set<String>) -> Unit) {
    Text(stringResource(R.string.kw_apps), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    if (all.isEmpty()) {
        Text(stringResource(R.string.kw_apps_none_added), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = picked.isEmpty(), onClick = { onChange(emptySet()) }, label = { Text(stringResource(R.string.kw_apps_all)) })
        all.forEach { a ->
            FilterChip(selected = a.pkg in picked, label = { Text(a.label) },
                onClick = { onChange(if (a.pkg in picked) picked - a.pkg else picked + a.pkg) })
        }
    }
    Text(stringResource(R.string.kw_apps_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun KeywordsScreen() {
    val d by Repo.data.collectAsState()
    var text by remember { mutableStateOf("") }
    var whole by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf(KwAction.DEFAULT) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var confirmRisky by remember { mutableStateOf(false) }
    val trimmed = text.trim()
    val risky = trimmed.isNotEmpty() && KeywordMatcher.isRisky(trimmed)

    fun add() { Repo.addKeyword(trimmed, whole, action, picked); text = "" }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.tab_keywords), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.keywords_hint), color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))

        SoftCard {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.new_keyword)) },
            )
            if (risky) Text(stringResource(R.string.kw_short_warning), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.whole_word), modifier = Modifier.weight(1f))
                Switch(checked = whole, onCheckedChange = { whole = it })
            }
            Text(stringResource(R.string.kw_action), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KwAction.values().forEach { a ->
                    FilterChip(selected = action == a, onClick = { action = a }, label = { Text(actionLabel(a)) })
                }
            }
            if (action == KwAction.BLOCK) Text(stringResource(R.string.kw_block_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            AppChips(d.apps, picked) { picked = it }
            Button(onClick = { if (risky) confirmRisky = true else add() }, enabled = trimmed.isNotEmpty(),
                modifier = Modifier.padding(top = 10.dp)) { Text(stringResource(R.string.add)) }
        }

        SectionTitle(stringResource(R.string.your_keywords))
        if (d.keywords.isEmpty()) SoftCard { Text(stringResource(R.string.no_keywords), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        d.keywords.forEach { k -> KeywordCard(k, d.apps); Spacer(Modifier.height(8.dp)) }

        SectionTitle(stringResource(R.string.match_log))
        MatchLog(d)
    }

    if (confirmRisky) AlertDialog(
        onDismissRequest = { confirmRisky = false },
        title = { Text(stringResource(R.string.kw_short_title)) },
        text = { Text(stringResource(R.string.kw_short_warning)) },
        confirmButton = { TextButton(onClick = { confirmRisky = false; add() }) { Text(stringResource(R.string.add_anyway)) } },
        dismissButton = { TextButton(onClick = { confirmRisky = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun KeywordCard(k: Keyword, apps: List<AppRule>) {
    var menu by remember { mutableStateOf(false) }
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(k.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = { Repo.removeKeyword(k.id) }) { Icon(Icons.Default.Delete, stringResource(R.string.remove)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.whole_word), modifier = Modifier.weight(1f))
            Switch(checked = k.wholeWord, onCheckedChange = { Repo.updateKeyword(k.copy(wholeWord = it)) })
        }
        Box(Modifier.padding(top = 6.dp)) {
            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(actionLabel(k.action)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                KwAction.values().forEach { a ->
                    DropdownMenuItem(text = { Text(actionLabel(a)) }, onClick = { menu = false; Repo.updateKeyword(k.copy(action = a)) })
                }
            }
        }
        AppChips(apps, k.apps) { Repo.updateKeyword(k.copy(apps = it)) }
    }
}

@Composable
private fun MatchLog(d: AppData) {
    var week by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !week, onClick = { week = false }, label = { Text(stringResource(R.string.period_today)) })
        FilterChip(selected = week, onClick = { week = true }, label = { Text(stringResource(R.string.last_7_days)) })
    }
    val today = Repo.today()
    val days = (0 until (if (week) 7 else 1)).map { today.minusDays(it.toLong()).toString() }
    // package -> keyword -> count
    val agg = HashMap<String, HashMap<String, Int>>()
    days.forEach { day ->
        d.log[day]?.forEach { (pkg, byKw) -> byKw.forEach { (kw, c) -> agg.getOrPut(pkg) { HashMap() }.merge(kw, c, Int::plus) } }
    }
    Spacer(Modifier.height(8.dp))
    if (agg.isEmpty()) {
        SoftCard { Text(stringResource(R.string.no_matches), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        return
    }
    agg.entries.forEach { (pkg, byKw) ->
        SoftCard(Modifier.padding(bottom = 8.dp)) {
            Text(d.apps.firstOrNull { it.pkg == pkg }?.label ?: pkg, fontWeight = FontWeight.SemiBold)
            byKw.entries.sortedByDescending { it.value }.forEach { (kw, c) ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(kw, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.blocked_n, c), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
