package org.localqrcodescanner

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.content.res.Configuration
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.app.Activity
import android.app.Instrumentation
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.SeekBar
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.After
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PreviewTest {
    private lateinit var resultMonitor: Instrumentation.ActivityMonitor

    @Before fun keepPreviewTestsOnScanner() {
        resultMonitor = InstrumentationRegistry.getInstrumentation().addMonitor(
            ResultActivity::class.java.name, Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
    }

    @After fun removeResultMonitor() {
        InstrumentationRegistry.getInstrumentation().removeMonitor(resultMonitor)
    }
    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    @Test fun emptyStoppedPreviewIsBlackAndZoomIsDisabled() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val area = activity.findViewById<View>(R.id.camera_area)
                val expectedRatio = if (activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
                    4f / 3f else 3f / 4f
                assertEquals(expectedRatio, area.width.toFloat() / area.height, 0.003f)
                val bitmap = Bitmap.createBitmap(area.width, area.height, Bitmap.Config.ARGB_8888)
                try {
                    area.draw(Canvas(bitmap))
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    assertTrue("Empty preview must be entirely black", pixels.all { it == Color.BLACK })
                    assertFalse(activity.findViewById<SeekBar>(R.id.camera_zoom).isEnabled)
                } finally { bitmap.recycle() }
            }
        }
    }

    @Test fun capturedFrameAndResultSurviveRecreation() {
        val bitmap = QrEngine.generate("captured frame")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.showCameraResult("captured frame", bitmap) }
            assertPreview(scenario, R.string.captured_frame, bitmap)
            scenario.recreate()
            assertPreview(scenario, R.string.captured_frame, bitmap)
            scenario.onActivity { activity ->
                assertTrue(descendants(activity.window.decorView).filterIsInstance<TextView>()
                    .any { it.text.toString() == activity.getString(R.string.view_result) })
                assertNull(activity.findViewById<View>(R.id.result_text))
            }
        }
    }

    @Test fun importedQrRemainsVisibleWithResult() {
        val bitmap = QrEngine.generate("https://example.com/import-test")
        importAndCheck(bitmap, "https://example.com/import-test")
    }

    @Test fun importedImageRemainsVisibleWithoutQr() {
        val bitmap = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        importAndCheck(bitmap, null)
    }

    @Test fun pastedImageOpensResult() {
        withQrImage { uri, bitmap ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { it.pasteImage(ClipData.newRawUri("QR", uri)) }
                checkIncomingImage(scenario, bitmap)
            }
        }
    }

    @Test fun sharedImageOpensResultOnce() {
        withQrImage { uri, bitmap ->
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val share = Intent(Intent.ACTION_SEND).apply {
                setPackage(context.packageName)
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            assertEquals(MainActivity::class.java.name, share.resolveActivity(context.packageManager)?.className)
            share.setClass(context, MainActivity::class.java)
            ActivityScenario.launch<MainActivity>(share).use { scenario ->
                checkIncomingImage(scenario, bitmap)
                scenario.recreate()
                assertPreview(scenario, R.string.imported_frame, bitmap)
                assertEquals(1, resultMonitor.hits)
            }
        }
    }

    private fun checkIncomingImage(scenario: ActivityScenario<MainActivity>, bitmap: Bitmap) {
        waitForPreview(scenario)
        assertPreview(scenario, R.string.imported_frame, bitmap)
        assertEquals(1, resultMonitor.hits)
    }

    private fun withQrImage(check: (Uri, Bitmap) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = QrEngine.generate("Incoming QR")
        val file = File(context.cacheDir, "shared/incoming-test.png")
        try {
            file.parentFile!!.mkdirs()
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            check(FileProvider.getUriForFile(context, "${context.packageName}.files", file), bitmap)
        } finally {
            file.delete()
            bitmap.recycle()
        }
    }

    @Test fun rectangularCapturedFrameKeepsItsProportions() {
        val bitmap = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.showCameraResult("portrait capture", bitmap) }
            assertPreview(scenario, R.string.captured_frame, bitmap)
            scenario.recreate()
            assertPreview(scenario, R.string.captured_frame, bitmap)
        }
    }

    private fun importAndCheck(bitmap: Bitmap, result: String?) {
        var file: File? = null
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    file = File(activity.cacheDir, "shared/preview-test.png").apply {
                        parentFile!!.mkdirs()
                        outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    }
                    activity.importImage(FileProvider.getUriForFile(activity, "${activity.packageName}.files", file!!))
                }
                waitForPreview(scenario)
                assertPreview(scenario, R.string.imported_frame, bitmap)
                scenario.onActivity { activity ->
                    val text = descendants(activity.window.decorView).filterIsInstance<TextView>().map { it.text.toString() }
                    assertTrue(if (result != null) text.contains(activity.getString(R.string.view_result))
                        else text.contains(activity.getString(R.string.no_qr)))
                    if (result != null) assertFalse("Result text belongs on its own screen", text.contains(result))
                }
                scenario.recreate()
                assertPreview(scenario, R.string.imported_frame, bitmap)
            }
        } finally {
            file?.delete()
            bitmap.recycle()
        }
    }

    private fun waitForPreview(scenario: ActivityScenario<MainActivity>) {
        repeat(100) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var found = false
            scenario.onActivity { activity -> found = descendants(activity.window.decorView).filterIsInstance<ImageView>()
                .any { it.contentDescription == activity.getString(R.string.imported_frame) && it.drawable != null } }
            if (found) return
            Thread.sleep(100)
        }
        fail("Imported image did not appear")
    }

    private fun assertPreview(scenario: ActivityScenario<MainActivity>, description: Int, expected: Bitmap) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        scenario.onActivity { activity ->
            val image = descendants(activity.window.decorView).filterIsInstance<ImageView>()
                .single { it.contentDescription == activity.getString(description) }
            val actual = (image.drawable as BitmapDrawable).bitmap
            assertTrue("Preview pixels changed", expected.sameAs(actual))
            val area = activity.findViewById<View>(R.id.camera_area)
            // Android can defer layout of replacement views while the display sleeps.
            if (!area.isLaidOut && area.display?.state != android.view.Display.STATE_ON) {
                area.measure(View.MeasureSpec.makeMeasureSpec(activity.resources.displayMetrics.widthPixels,
                    View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            }
            assertEquals("Preview frame must match the image ratio",
                expected.width.toFloat() / expected.height, area.measuredWidth.toFloat() / area.measuredHeight, 0.003f)
            assertEquals(ImageView.ScaleType.FIT_CENTER, image.scaleType)
        }
    }
}
