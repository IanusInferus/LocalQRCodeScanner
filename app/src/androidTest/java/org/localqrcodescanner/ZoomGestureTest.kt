package org.localqrcodescanner

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZoomGestureTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun twoFingerStretchAndPinchChangeCameraZoomAndSlider() {
        val context = instrumentation.targetContext
        assumeTrue("Grant camera permission to run the live camera gesture test",
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                descendants(activity.window.decorView).filterIsInstance<Button>()
                    .single { it.text.toString() == activity.getString(R.string.start_camera) }.performClick()
            }
            waitFor(scenario) {
                it.findViewById<View>(R.id.camera_preview).visibility == View.VISIBLE && it.window.decorView.hasWindowFocus()
            }
            var supported = false
            scenario.onActivity { supported = it.findViewById<SeekBar>(R.id.camera_zoom).isEnabled }
            assumeTrue("Camera does not support zoom", supported)
            val location = IntArray(2)
            var width = 0
            var height = 0
            var before = 0
            var labelBefore = ""
            scenario.onActivity { activity ->
                val preview = activity.findViewById<View>(R.id.camera_preview)
                preview.getLocationOnScreen(location)
                width = preview.width
                height = preview.height
                before = activity.findViewById<SeekBar>(R.id.camera_zoom).progress
                labelBefore = zoomLabel(activity)
            }
            pinch(location[0] + width / 2f, location[1] + height / 2f, width * 0.18f, width * 0.70f)
            waitFor(scenario) { it.findViewById<SeekBar>(R.id.camera_zoom).progress > before }
            var zoomed = 0
            scenario.onActivity { activity ->
                zoomed = activity.findViewById<SeekBar>(R.id.camera_zoom).progress
                assertNotEquals(labelBefore, zoomLabel(activity))
            }
            pinch(location[0] + width / 2f, location[1] + height / 2f, width * 0.70f, width * 0.22f)
            waitFor(scenario) { it.findViewById<SeekBar>(R.id.camera_zoom).progress < zoomed }
            scenario.onActivity { activity ->
                descendants(activity.window.decorView).filterIsInstance<Button>()
                    .single { it.text.toString() == activity.getString(R.string.stop_camera) }.performClick()
                assertFalse(activity.findViewById<SeekBar>(R.id.camera_zoom).isEnabled)
            }
        }
    }

    private fun pinch(cx: Float, cy: Float, startSpan: Float, endSpan: Float) {
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, span: Float, count: Int) {
            val properties = Array(count) { id -> MotionEvent.PointerProperties().apply {
                this.id = id; toolType = MotionEvent.TOOL_TYPE_FINGER
            } }
            val coordinates = Array(count) { id -> MotionEvent.PointerCoords().apply {
                x = cx + if (id == 0) -span / 2 else span / 2
                y = cy; pressure = 1f; size = 0.1f
            } }
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, count,
                properties, coordinates, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) }
            finally { event.recycle() }
            SystemClock.sleep(24)
        }
        send(MotionEvent.ACTION_DOWN, startSpan, 1)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), startSpan, 2)
        for (step in 1..12) send(MotionEvent.ACTION_MOVE, startSpan + (endSpan - startSpan) * step / 12, 2)
        send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), endSpan, 2)
        send(MotionEvent.ACTION_UP, endSpan, 1)
    }

    private fun waitFor(scenario: ActivityScenario<MainActivity>, condition: (MainActivity) -> Boolean) {
        repeat(100) {
            instrumentation.waitForIdleSync()
            var ready = false
            scenario.onActivity { ready = condition(it) }
            if (ready) return
            SystemClock.sleep(50)
        }
        fail("Camera zoom did not reach the expected state")
    }

    private fun zoomLabel(activity: MainActivity) = descendants(activity.window.decorView)
        .filterIsInstance<TextView>().single { it.labelFor == R.id.camera_zoom }.text.toString()

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
}
