package org.localqrcodescanner

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.camera.core.ImageProxy
import de.markusfisch.android.zxingcpp.ZxingCpp
import java.net.URI

/** The same QR-only options are used for camera frames and imported images. */
object QrEngine {
    // Version 40, correction level M, byte-mode payload capacity.
    const val MAX_BYTE_CAPACITY = 2331

    private fun options() = ZxingCpp.ReaderOptions(
        formats = setOf(ZxingCpp.BarcodeFormat.QRCode),
        tryHarder = true, tryRotate = true, tryInvert = true,
        tryDownscale = true, maxNumberOfSymbols = 1,
        textMode = ZxingCpp.TextMode.PLAIN
    )

    fun scan(image: ImageProxy): String? = try {
        ZxingCpp.readYBuffer(
            image.planes[0].buffer, image.planes[0].rowStride,
            Rect(0, 0, image.width, image.height), image.imageInfo.rotationDegrees,
            options()
        )?.firstOrNull()?.text
    } catch (_: RuntimeException) { null }

    fun scan(bitmap: Bitmap): String? {
        val options = options()
        for (binarizer in listOf(ZxingCpp.Binarizer.LOCAL_AVERAGE, ZxingCpp.Binarizer.GLOBAL_HISTOGRAM)) {
            options.binarizer = binarizer
            val result = try {
                ZxingCpp.readBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, 0, options)
                    ?.firstOrNull()?.text
            } catch (_: RuntimeException) { null }
            if (result != null) return result
        }
        return null
    }

    fun generate(text: String): Bitmap {
        require(text.isNotEmpty())
        return ZxingCpp.encodeAsBitmap(text, ZxingCpp.BarcodeFormat.QRCode,
            1024, 1024, true, 4, setColor = android.graphics.Color.BLACK,
            unsetColor = android.graphics.Color.WHITE)
    }
}

/** Only ordinary web URLs are offered to the browser; QR payloads stay inert. */
fun browserUrl(text: String): String? = try {
    val value = text.trim()
    val uri = URI(value)
    if ((uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
        !uri.host.isNullOrEmpty() && uri.rawUserInfo == null) value else null
} catch (_: Exception) { null }
