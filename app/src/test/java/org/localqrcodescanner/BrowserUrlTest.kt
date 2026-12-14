package org.localqrcodescanner

import org.junit.Assert.*
import org.junit.Test

class BrowserUrlTest {
    @Test fun acceptsExplicitWebUrls() {
        assertEquals("https://example.com/a?q=1", browserUrl(" https://example.com/a?q=1\n"))
        assertEquals("HTTP://example.com", browserUrl("HTTP://example.com"))
    }

    @Test fun rejectsActionSchemesAndMalformedUrls() {
        for (value in listOf("javascript:alert(1)", "intent://scan", "file:///etc/passwd", "tel:123",
            "WIFI:T:WPA;S:test;;", "example.com", "https://", "https://a b.com", "https://user:pass@example.com")) {
            assertNull(value, browserUrl(value))
        }
    }
}
