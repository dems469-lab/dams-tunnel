package com.v2ray.ang.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreServiceManagerTest {
    @Test
    fun handoverReloadRequiresOwnedMonitorAndRunningCore() {
        assertTrue(CoreServiceManager.shouldReloadAfterHandover(ownedMonitor = true, coreRunning = true))
        assertFalse(CoreServiceManager.shouldReloadAfterHandover(ownedMonitor = false, coreRunning = true))
        assertFalse(CoreServiceManager.shouldReloadAfterHandover(ownedMonitor = true, coreRunning = false))
    }
}
