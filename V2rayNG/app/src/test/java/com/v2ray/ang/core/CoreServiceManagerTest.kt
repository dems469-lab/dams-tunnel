package com.v2ray.ang.core

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CoreServiceManagerTest {
    @Test
    fun handoverReloadRequiresOwnedMonitorAndRunningCore() {
        assertTrue(CoreServiceManager.shouldReloadAfterHandover(ownedMonitor = true, coreRunning = true))
        assertFalse(CoreServiceManager.shouldReloadAfterHandover(ownedMonitor = false, coreRunning = true))
        assertFalse(CoreServiceManager.shouldReloadAfterHandover(ownedMonitor = true, coreRunning = false))
    }
}
