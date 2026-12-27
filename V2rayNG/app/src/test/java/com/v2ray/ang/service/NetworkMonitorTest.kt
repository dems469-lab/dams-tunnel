package com.v2ray.ang.service

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NetworkMonitorTest {

    @Test
    fun handoverRunsOnlyForCurrentRegistration() {
        assertTrue(NetworkMonitor.shouldDispatchHandover(true, 4L, 4L))
        assertFalse(NetworkMonitor.shouldDispatchHandover(false, 4L, 4L))
        assertFalse(NetworkMonitor.shouldDispatchHandover(true, 3L, 4L))
    }
}
