package com.v2ray.ang.ui.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.handler.TrafficHistoryManager
import java.util.Locale

@Composable
fun MainUsageCard(onClick: () -> Unit) {
    val snapshot by TrafficHistoryManager.snapshot.collectAsStateWithLifecycle()
    val used = snapshot.daily.sumOf { it.downloadBytes + it.uploadBytes }
    val today = snapshot.daily.firstOrNull()?.let { it.downloadBytes + it.uploadBytes } ?: 0L
    val duration = snapshot.sessionStartedAt?.let { ((System.currentTimeMillis() - it) / 1000).coerceAtLeast(0) }
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(stringResource(R.string.traffic_title), style = MaterialTheme.typography.labelLarge)
                Text("${formatBytes(used)}  ·  ${formatBytes(today)} ${stringResource(R.string.traffic_today)}", fontWeight = FontWeight.Bold)
            }
            Column {
                Text(stringResource(R.string.traffic_session), style = MaterialTheme.typography.labelLarge)
                Text(duration?.let(::formatDuration) ?: "—", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "—"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble(); var index = 0
    while (value >= 1024 && index < units.lastIndex) { value /= 1024; index++ }
    return if (index == 0) "${value.toLong()} ${units[index]}" else "%.1f %s".format(Locale.US, value, units[index])
}

private fun formatDuration(seconds: Long): String = "%02d:%02d:%02d".format(Locale.US, seconds / 3600, (seconds / 60) % 60, seconds % 60)
