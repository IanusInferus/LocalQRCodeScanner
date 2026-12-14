package org.localqrcodescanner

import android.content.Context
import android.content.res.Configuration
import android.widget.FrameLayout
import kotlin.math.roundToInt

/** Size the preview from its width and the upright image's actual proportions. */
internal class CameraFrame(context: Context) : FrameLayout(context) {
    var aspectRatio = if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        4f / 3f else 3f / 4f
        set(value) {
            require(value.isFinite() && value > 0f)
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = (width / aspectRatio).roundToInt()
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }
}
