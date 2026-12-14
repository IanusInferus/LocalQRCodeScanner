package org.localqrcodescanner

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.markusfisch.android.zxingcpp.ZxingCpp
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QrEngineTest {
    @Test fun unicodeRoundTrip() {
        val text = "Hello QR — 日本語 😀\nhttps://example.com/?a=1&b=2"
        val bitmap = QrEngine.generate(text)
        try { assertEquals(text, QrEngine.scan(bitmap)) } finally { bitmap.recycle() }
    }

    @Test fun rejectsOtherBarcodeFormats() {
        val bitmap = ZxingCpp.encodeAsBitmap("1234567890", ZxingCpp.BarcodeFormat.Code128, 1024, 256, true)
        try { assertNull(QrEngine.scan(bitmap)) } finally { bitmap.recycle() }
    }

    @Test fun oversizedInputFailsCleanly() {
        assertTrue(runCatching { QrEngine.generate("X".repeat(10000)) }.isFailure)
    }
}
