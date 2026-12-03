package com.yourtime.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yourtime.app.R
import com.yourtime.app.data.AppData
import com.yourtime.app.data.Repo
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private fun count(d: AppData, day: LocalDate, pkg: String?): Int {
    val m = d.stats[day.toString()] ?: return 0
    return if (pkg == null) m.values.sum() else m[pkg] ?: 0
}

@Composable
fun StatsScreen() {
    val d by Repo.data.collectAsState()
    var period by rememberSaveable { mutableIntStateOf(0) } // 0 today, 1 week, 2 month
    var pkg by remember { mutableStateOf<String?>(null) }
    val today = Repo.today()
    val lang = d.settings.lang

    val days: List<LocalDate> = when (period) {
        0 -> listOf(today)
        1 -> (6 downTo 0).map { today.minusDays(it.toLong()) }
        else -> YearMonth.from(today).let { ym -> (1..ym.lengthOfMonth()).map { ym.atDay(it) } }
    }
    val total = days.sumOf { count(d, it, pkg) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.tab_stats), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.period_today, R.string.period_week, R.string.period_month).forEachIndexed { i, r ->
                FilterChip(selected = period == i, onClick = { period = i }, label = { Text(stringResource(r)) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = pkg == null, onClick = { pkg = null }, label = { Text(stringResource(R.string.all_apps)) })
            d.apps.forEach { a -> FilterChip(selected = pkg == a.pkg, onClick = { pkg = a.pkg }, label = { Text(a.label) }) }
        }
        Spacer(Modifier.height(12.dp))

        SoftCard {
            Text(stringResource(when (period) { 0 -> R.string.today_total; 1 -> R.string.this_week; else -> R.string.this_month }),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(total.toString(), fontSize = 48.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.reels_watched), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (period != 0) {
            SectionTitle(stringResource(if (period == 1) R.string.day_by_day else R.string.days_of_month))
            SoftCard {
                val locale = Locale.forLanguageTag(lang)
                val vals = days.map { count(d, it, pkg) }
                val max = (vals.maxOrNull() ?: 0).coerceAtLeast(1)
                val scroll = if (period == 2) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth()
                Row(scroll.height(170.dp), horizontalArrangement = Arrangement.spacedBy(if (period == 2) 6.dp else 4.dp),
                    verticalAlignment = Alignment.Bottom) {
                    days.forEachIndexed { i, day ->
                        val w: Modifier = if (period == 2) Modifier.width(26.dp) else Modifier.weight(1f)
                        Column(w, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                            Text(vals[i].toString(), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Bar(vals[i].toFloat() / max, day == today)
                            Text(
                                if (period == 1) day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale) else day.dayOfMonth.toString(),
                                fontSize = 10.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (pkg == null && d.apps.isNotEmpty()) {
            SectionTitle(stringResource(R.string.per_app))
            SoftCard {
                val per = d.apps.map { a -> a.label to days.sumOf { count(d, it, a.pkg) } }
                val rest = total - per.sumOf { it.second }
                (per + if (rest > 0) listOf(stringResource(R.string.removed_apps) to rest) else emptyList()).forEach { (name, n) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(name, modifier = Modifier.weight(1f))
                        Text(n.toString(), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Bar(frac: Float, highlight: Boolean) {
    val h: Dp = (110 * frac).coerceAtLeast(2f).dp
    Box(
        Modifier.padding(vertical = 3.dp).fillMaxWidth(0.7f).height(h).clip(RoundedCornerShape(4.dp))
            .background(if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    )
}
