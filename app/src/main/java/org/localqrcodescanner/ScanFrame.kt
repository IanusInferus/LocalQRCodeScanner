package org.localqrcodescanner

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import androidx.lifecycle.ViewModel

/** Keep only the current scan in memory, including across screen rotation. */
class ScanFrame : ViewModel() {
    var bitmap: Bitmap? = null
    var imported = false
}

/** Copy the successful analysis frame before CameraX closes it. */
internal fun ImageProxy.captureFrame(mirrored: Boolean): Bitmap {
    val bitmap = toBitmap()
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0 && !mirrored) return bitmap
    try {
        val transform = Matrix().apply {
            postRotate(rotation.toFloat())
            if (mirrored) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, false)
    } finally {
        bitmap.recycle()
    }
}
