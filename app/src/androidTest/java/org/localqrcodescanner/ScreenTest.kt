package org.localqrcodescanner

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenTest {
    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    @Test fun generatorWorksWithoutCameraAndSurvivesRotation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val views = descendants(activity.window.decorView)
                views.filterIsInstance<Button>().first { it.text == activity.getString(R.string.generate) }.performClick()
                descendants(activity.window.decorView).filterIsInstance<EditText>().single().setText("日本語 QR test")
                descendants(activity.window.decorView).filterIsInstance<Button>()
                    .last { it.text == activity.getString(R.string.generate) }.performClick()
            }
            waitForPreview(scenario)
            scenario.recreate()
            waitForPreview(scenario)
            scenario.onActivity { activity ->
                assertEquals("日本語 QR test", descendants(activity.window.decorView)
                    .filterIsInstance<EditText>().single().text.toString())
            }
        }
    }

    private fun waitForPreview(scenario: ActivityScenario<MainActivity>) {
        var found = false
        repeat(100) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                found = descendants(activity.window.decorView).filterIsInstance<ImageView>()
                    .any { it.contentDescription == activity.getString(R.string.qr_preview) && it.drawable != null }
            }
            if (found) return
            Thread.sleep(100)
        }
        assertTrue("QR preview did not appear", found)
    }
}
