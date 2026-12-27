package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.OutboundTrafficStat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrafficHistoryManagerTest {
    @Test
    fun aggregateSeparatesProxyDirectAndIgnoresBlockedOrInvalidValues() {
        val interval = aggregateTrafficStats(
            listOf(
                OutboundTrafficStat("proxy", AppConfig.DOWNLINK, 100L),
                OutboundTrafficStat("proxy", AppConfig.UPLINK, 40L),
                OutboundTrafficStat(AppConfig.TAG_DIRECT, AppConfig.DOWNLINK, 20L),
                OutboundTrafficStat(AppConfig.TAG_DIRECT, AppConfig.UPLINK, 10L),
                OutboundTrafficStat(AppConfig.TAG_BLOCKED, AppConfig.DOWNLINK, 999L),
                OutboundTrafficStat("proxy", AppConfig.UPLINK, -1L),
            )
        )

        assertEquals(100L, interval.proxyDownloadBytes)
        assertEquals(40L, interval.proxyUploadBytes)
        assertEquals(20L, interval.directDownloadBytes)
        assertEquals(10L, interval.directUploadBytes)
        assertEquals(120L, interval.downloadBytes)
        assertEquals(50L, interval.uploadBytes)
    }

    @Test
    fun dailyUsageAccumulatesByDateAndKeepsNewestRetentionWindow() {
        val history = (1..90).map { day ->
            DailyTrafficUsage("2026-01-%02d".format(day), day.toLong(), day.toLong())
        }
        val updated = appendDailyTrafficUsage(
            history = history,
            date = "2026-01-01",
            interval = TrafficInterval(proxyDownloadBytes = 5L, proxyUploadBytes = 7L),
        )

        assertEquals(90, updated.size)
        assertEquals("2026-01-30", updated.first().date)
        assertEquals(6L, updated.last().downloadBytes)
        assertEquals(8L, updated.last().uploadBytes)
        assertTrue(updated.none { it.date == "2026-01-31" })
    }
}
