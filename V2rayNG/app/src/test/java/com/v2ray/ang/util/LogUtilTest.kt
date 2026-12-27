package com.v2ray.ang.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class LogUtilTest {

    @Test
    fun redactUrlRemovesCredentialsQueryAndFragment() {
        val redacted = LogUtil.redactUrl(
            "https://alice:secret@example.com:8443/path?token=private#config"
        )

        assertEquals("https://example.com:8443", redacted)
        assertFalse(redacted.contains("alice"))
        assertFalse(redacted.contains("secret"))
        assertFalse(redacted.contains("token"))
        assertFalse(redacted.contains("config"))
    }

    @Test
    fun redactUrlKeepsOnlySafeEndpointForSchemeImport() {
        assertEquals(
            "v2rayng://install-config",
            LogUtil.redactUrl("v2rayng://install-config?url=https%3A%2F%2Fsecret.example")
        )
    }

    @Test
    fun redactUrlDoesNotReturnMalformedInput() {
        assertEquals("<redacted-url>", LogUtil.redactUrl("not a URL with password=secret"))
        assertEquals("<empty-url>", LogUtil.redactUrl("  "))
    }
}
