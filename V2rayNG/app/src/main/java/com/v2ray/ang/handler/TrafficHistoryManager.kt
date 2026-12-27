package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.OutboundTrafficStat
import com.v2ray.ang.extension.delay
import com.v2ray.ang.util.JsonUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

data class DailyTrafficUsage(
    val date: String,
    val downloadBytes: Long,
    val uploadBytes: Long,
)

data class TrafficInterval(
    val proxyDownloadBytes: Long = 0L,
    val proxyUploadBytes: Long = 0L,
    val directDownloadBytes: Long = 0L,
    val directUploadBytes: Long = 0L,
    val durationMillis: Long = 0L,
) {
    val downloadBytes: Long get() = proxyDownloadBytes + directDownloadBytes
    val uploadBytes: Long get() = proxyUploadBytes + directUploadBytes
}

data class TrafficHistorySnapshot(
    val daily: List<DailyTrafficUsage> = emptyList(),
    val sessionStartedAt: Long? = null,
)

internal const val TRAFFIC_HISTORY_RETENTION_DAYS = 90

internal fun aggregateTrafficStats(stats: List<OutboundTrafficStat>): TrafficInterval {
    var proxyDownload = 0L
    var proxyUpload = 0L
    var directDownload = 0L
    var directUpload = 0L

    stats.forEach { stat ->
        if (stat.tag == AppConfig.TAG_BLOCKED || stat.value <= 0L) return@forEach
        when (stat.direction) {
            AppConfig.DOWNLINK -> if (stat.tag == AppConfig.TAG_DIRECT) {
                directDownload += stat.value
            } else {
                proxyDownload += stat.value
            }

            AppConfig.UPLINK -> if (stat.tag == AppConfig.TAG_DIRECT) {
                directUpload += stat.value
            } else {
                proxyUpload += stat.value
            }
        }
    }
    return TrafficInterval(
        proxyDownloadBytes = proxyDownload,
        proxyUploadBytes = proxyUpload,
        directDownloadBytes = directDownload,
        directUploadBytes = directUpload,
    )
}

internal fun appendDailyTrafficUsage(
    history: List<DailyTrafficUsage>,
    date: String,
    interval: TrafficInterval,
    retentionDays: Int = TRAFFIC_HISTORY_RETENTION_DAYS,
): List<DailyTrafficUsage> {
    val updated = history.toMutableList()
    val index = updated.indexOfFirst { it.date == date }
    val current = if (index >= 0) updated[index] else DailyTrafficUsage(date, 0L, 0L)
    val replacement = current.copy(
        downloadBytes = current.downloadBytes + interval.downloadBytes,
        uploadBytes = current.uploadBytes + interval.uploadBytes,
    )
    if (index >= 0) updated[index] = replacement else updated.add(replacement)
    return updated
        .sortedByDescending { it.date }
        .take(retentionDays.coerceAtLeast(1))
}

/**
 * Owns the single polling loop for native traffic counters.
 * CoreServiceManager.queryAllOutboundTrafficStats() resets the native counters, so no other
 * consumer may query them independently while this manager is active.
 */
object TrafficHistoryManager {
    private const val POLL_INTERVAL_MS = 3_000L

    private val _snapshot = MutableStateFlow(loadSnapshot())
    private val _latestInterval = MutableStateFlow(TrafficInterval())
    private var collectorJob: Job? = null

    val snapshot: StateFlow<TrafficHistorySnapshot> = _snapshot.asStateFlow()
    val latestInterval: StateFlow<TrafficInterval> = _latestInterval.asStateFlow()

    fun refresh() {
        if (collectorJob?.isActive != true) _snapshot.value = loadSnapshot()
    }

    internal fun aggregate(stats: List<OutboundTrafficStat>): TrafficInterval {
        return aggregateTrafficStats(stats)
    }

    internal fun appendDailyUsage(
        history: List<DailyTrafficUsage>,
        date: String,
        interval: TrafficInterval,
        retentionDays: Int = TRAFFIC_HISTORY_RETENTION_DAYS,
    ): List<DailyTrafficUsage> {
        return appendDailyTrafficUsage(history, date, interval, retentionDays)
    }

    fun start(scope: CoroutineScope, queryStats: () -> List<OutboundTrafficStat>) {
        if (collectorJob?.isActive == true) return

        val startedAt = System.currentTimeMillis()
        val current = _snapshot.value.copy(sessionStartedAt = startedAt)
        _snapshot.value = current
        persistSnapshot(current)

        collectorJob = scope.launch(Dispatchers.IO) {
            var previousSampleAt = System.currentTimeMillis()
            while (isActive) {
                val sampleAt = System.currentTimeMillis()
                val interval = runCatching { aggregate(queryStats()) }
                    .getOrElse { TrafficInterval() }
                    .copy(durationMillis = (sampleAt - previousSampleAt).coerceAtLeast(1L))
                _latestInterval.value = interval
                if (interval.downloadBytes > 0L || interval.uploadBytes > 0L) {
                    val updated = appendDailyUsage(
                        history = _snapshot.value.daily,
                        date = LocalDate.now().toString(),
                        interval = interval,
                    )
                    val next = _snapshot.value.copy(daily = updated)
                    _snapshot.value = next
                    persistSnapshot(next)
                }
                previousSampleAt = sampleAt
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun stop() {
        collectorJob?.cancel()
        collectorJob = null
        _latestInterval.value = TrafficInterval()
        val next = _snapshot.value.copy(sessionStartedAt = null)
        _snapshot.value = next
        persistSnapshot(next)
    }

    private fun loadSnapshot(): TrafficHistorySnapshot {
        val historyJson = MmkvManager.decodeSettingsString(AppConfig.PREF_TRAFFIC_HISTORY)
        val history = historyJson
            ?.let { JsonUtil.fromJsonSafe(it, Array<DailyTrafficUsage>::class.java)?.toList() }
            .orEmpty()
            .sortedByDescending { it.date }
            .take(TRAFFIC_HISTORY_RETENTION_DAYS)
        return TrafficHistorySnapshot(
            daily = history,
            sessionStartedAt = MmkvManager.decodeSettingsLong(
                AppConfig.PREF_TRAFFIC_SESSION_STARTED_AT,
                0L,
            ).takeIf { it > 0L },
        )
    }

    private fun persistSnapshot(snapshot: TrafficHistorySnapshot) {
        MmkvManager.encodeSettings(
            AppConfig.PREF_TRAFFIC_HISTORY,
            JsonUtil.toJson(snapshot.daily),
        )
        MmkvManager.encodeSettings(
            AppConfig.PREF_TRAFFIC_SESSION_STARTED_AT,
            snapshot.sessionStartedAt ?: 0L,
        )
    }
}
