package com.v2ray.ang.ui.traffic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.handler.DailyTrafficUsage
import com.v2ray.ang.handler.TrafficHistoryManager
import java.time.LocalDate

@Composable
fun TrafficHistoryScreen(onBackClick: () -> Unit, onRefresh: () -> Unit, onExport: () -> Unit) {
    val snapshot by TrafficHistoryManager.snapshot.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    val usageByDate = snapshot.daily.associateBy { it.date }
    fun day(offset: Long) = usageByDate[today.minusDays(offset).toString()] ?: DailyTrafficUsage(today.minusDays(offset).toString(), 0, 0)
    val todayUsage = day(0)
    val yesterdayUsage = day(1)
    val last7 = (0L until 7L).map(::day)
    val last14 = (0L until 14L).map(::day)
    val last30Total = (0L until 30L).sumOf { day(it).downloadBytes + day(it).uploadBytes }
    val total = snapshot.daily.sumOf { it.downloadBytes + it.uploadBytes }

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = onBackClick) { Icon(painterResource(R.drawable.ic_arrow_back_24dp), null) }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.traffic_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.traffic_subtitle), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = onRefresh) { Icon(painterResource(R.drawable.ic_check_update_24dp), stringResource(R.string.traffic_refresh)) }
                }
            }
            item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                DayCard(stringResource(R.string.traffic_today), todayUsage, Modifier.weight(1f))
                DayCard(stringResource(R.string.traffic_yesterday), yesterdayUsage, Modifier.weight(1f))
            } }
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SummaryCard(stringResource(R.string.traffic_last_7_days), last7.sumOf { it.downloadBytes + it.uploadBytes }, Modifier.weight(1f))
                SummaryCard(stringResource(R.string.traffic_last_30_days), last30Total, Modifier.weight(1f))
                SummaryCard(stringResource(R.string.traffic_total), total, Modifier.weight(1f))
            } }
            item { Text(stringResource(R.string.traffic_last_7_days), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(last7, key = { it.date }) { usage -> UsageBar(usage, last7.maxOf { it.downloadBytes + it.uploadBytes }) }
            item { Text(stringResource(R.string.traffic_detail_14_days), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(last14, key = { it.date }) { usage -> DetailRow(usage) }
            item {
                Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.traffic_export_csv)) }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.traffic_retention_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 20.dp))
            }
        }
    }
}

@Composable private fun DayCard(title: String, usage: DailyTrafficUsage, modifier: Modifier) {
    Card(modifier = modifier) { Column(Modifier.padding(12.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(formatBytes(usage.downloadBytes + usage.uploadBytes), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("↓ ${formatBytes(usage.downloadBytes)}", style = MaterialTheme.typography.bodySmall)
        Text("↑ ${formatBytes(usage.uploadBytes)}", style = MaterialTheme.typography.bodySmall)
    } }
}

@Composable private fun SummaryCard(title: String, bytes: Long, modifier: Modifier) {
    Card(modifier = modifier) { Column(Modifier.padding(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall)
        Text(formatBytes(bytes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    } }
}

@Composable private fun UsageBar(usage: DailyTrafficUsage, max: Long) {
    val total = usage.downloadBytes + usage.uploadBytes
    val fraction = if (max > 0) (total.toFloat() / max).coerceIn(0f, 1f) else 0f
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(usage.date, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(78.dp))
        Box(Modifier.weight(1f).height(14.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Row(Modifier.fillMaxWidth(fraction).height(14.dp)) {
                if (total > 0L) {
                    Box(Modifier.weight(usage.downloadBytes.toFloat().coerceAtLeast(0.01f)).height(14.dp).background(MaterialTheme.colorScheme.primary))
                    Box(Modifier.weight(usage.uploadBytes.toFloat().coerceAtLeast(0.01f)).height(14.dp).background(MaterialTheme.colorScheme.secondary))
                }
            }
        }
        Text(formatBytes(total), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable private fun DetailRow(usage: DailyTrafficUsage) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(usage.date, style = MaterialTheme.typography.labelMedium)
            Text(formatBytes(usage.downloadBytes), style = MaterialTheme.typography.labelMedium)
            Text(formatBytes(usage.uploadBytes), style = MaterialTheme.typography.labelMedium)
            Text(formatBytes(usage.downloadBytes + usage.uploadBytes), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
    return if (index == 0) "${value.toLong()} ${units[index]}" else "%.1f %s".format(java.util.Locale.US, value, units[index])
}
