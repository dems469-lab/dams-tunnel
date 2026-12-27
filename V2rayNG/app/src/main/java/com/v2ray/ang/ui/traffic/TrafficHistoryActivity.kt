package com.v2ray.ang.ui.traffic

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.lifecycle.lifecycleScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.handler.DailyTrafficUsage
import com.v2ray.ang.handler.TrafficHistoryManager
import com.v2ray.ang.ui.base.HelperBaseComponentActivity
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

class TrafficHistoryActivity : HelperBaseComponentActivity() {
    @Composable
    override fun ScreenContent() {
        TrafficHistoryScreen(
            onBackClick = { finish() },
            onRefresh = { TrafficHistoryManager.refresh() },
            onExport = { launchCreateDocument("dams-tunnel-traffic.csv", ::exportCsv) },
        )
    }

    private fun exportCsv(uri: android.net.Uri?) {
        if (uri == null) return
        val rows = TrafficHistoryManager.snapshot.value.daily
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                    writer.appendLine("date,download_bytes,upload_bytes,total_bytes")
                    rows.sortedByDescending { it.date }.forEach { row ->
                        writer.appendLine("${row.date},${row.downloadBytes},${row.uploadBytes},${row.downloadBytes + row.uploadBytes}")
                    }
                } ?: error("Unable to open export destination")
            }.onFailure { error ->
                LogUtil.e(AppConfig.TAG, "Failed to export traffic history", error)
                launch(Dispatchers.Main) { toastError(R.string.toast_failure) }
            }
        }
    }
}
