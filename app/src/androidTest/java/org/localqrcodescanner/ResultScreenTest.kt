package org.localqrcodescanner

import android.content.Intent
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResultScreenTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun webResultHasBrowserActionAndSurvivesRecreation() {
        val text = "https://example.com/result-test"
        val intent = Intent(instrumentation.targetContext, ResultActivity::class.java).putExtra(Intent.EXTRA_TEXT, text)
        ActivityScenario.launch<ResultActivity>(intent).use { scenario ->
            scenario.recreate()
            scenario.onActivity { activity ->
                assertEquals(text, activity.findViewById<TextView>(R.id.result_text).text.toString())
                assertNotNull(activity.findViewById<View>(R.id.result_browser))
                assertEquals("OPEN", activity.findViewById<TextView>(R.id.result_browser).text.toString())
                assertEquals("OPEN WITH", activity.findViewById<TextView>(R.id.result_open_with).text.toString())
                assertNull(activity.findViewById<View>(R.id.camera_area))
            }
        }
    }

    @Test fun ordinaryTextHasNoBrowserAction() {
        val intent = Intent(instrumentation.targetContext, ResultActivity::class.java)
            .putExtra(Intent.EXTRA_TEXT, "plain text result")
        ActivityScenario.launch<ResultActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals("plain text result", activity.findViewById<TextView>(R.id.result_text).text.toString())
                assertNull(activity.findViewById<View>(R.id.result_browser))
                assertNull(activity.findViewById<View>(R.id.result_open_with))
            }
        }
    }


    @Test fun backReturnsToCapturedFrameAndResultCanBeReopened() {
        val text = "https://example.com/camera-result"
        val bitmap = QrEngine.generate(text)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var monitor = instrumentation.addMonitor(ResultActivity::class.java.name, null, false)
            try {
                scenario.onActivity { it.showCameraResult(text, bitmap) }
                val result = instrumentation.waitForMonitorWithTimeout(monitor, 5000)
                assertNotNull("Scanning should open the result screen", result)
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    assertEquals(text, result.findViewById<TextView>(R.id.result_text).text.toString())
                    result.findViewById<View>(R.id.result_back).performClick()
                }
                instrumentation.waitForIdleSync()
                instrumentation.removeMonitor(monitor)
                monitor = instrumentation.addMonitor(ResultActivity::class.java.name, null, false)
                scenario.onActivity { activity ->
                    val image = descendants(activity.window.decorView).filterIsInstance<ImageView>()
                        .single { it.contentDescription == activity.getString(R.string.captured_frame) }
                    assertTrue(bitmap.sameAs((image.drawable as BitmapDrawable).bitmap))
                    assertNull(activity.findViewById<View>(R.id.result_text))
                    activity.findViewById<View>(R.id.result_open).performClick()
                }
                val reopened = instrumentation.waitForMonitorWithTimeout(monitor, 5000)
                assertNotNull("RESULT should reopen the result screen", reopened)
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    assertEquals(text, reopened.findViewById<TextView>(R.id.result_text).text.toString())
                    reopened.finish()
                }
            } finally { instrumentation.removeMonitor(monitor) }
        }
    }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
}
