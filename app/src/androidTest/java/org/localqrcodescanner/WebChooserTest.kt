package org.localqrcodescanner

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@Suppress("DEPRECATION")
@RunWith(AndroidJUnit4::class)
class WebChooserTest {
    private val pm get() = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
    private val extra get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
        Intent.EXTRA_ALTERNATE_INTENTS else Intent.EXTRA_INITIAL_INTENTS

    @Test fun includesAllDynamicHandlersAsExplicitChoices() {
        val url = "https://example.com/chooser-test"
        val flags = PackageManager.MATCH_DEFAULT_ONLY or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PackageManager.MATCH_ALL else 0
        val concrete = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        val generic = Intent(concrete).setData(Uri.parse("https://"))
        val expected = (pm.queryIntentActivities(concrete, flags) + pm.queryIntentActivities(generic, flags))
            .filter { it.activityInfo.exported }
            .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }.toSet()
        val chooser = webChooser(pm, url, "Open in browser")
        if (expected.isEmpty()) { assertNull(chooser); return }
        assertNotNull(chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser!!.action)
        val main = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        val others = chooser.getParcelableArrayExtra(extra).orEmpty().map { it as Intent }
        val choices = listOf(main) + others
        assertEquals(expected, choices.map { it.component }.toSet())
        assertEquals(expected.size, choices.size)
        assertEquals(others.map { it.component }, chooser.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)
            .orEmpty().map { (it as Intent).component })
        choices.forEach {
            assertNotNull("Every choice must bypass OEM default-only resolution", it.component)
            assertEquals(url, it.dataString)
            assertEquals(Intent.ACTION_VIEW, it.action)
            assertTrue(it.hasCategory(Intent.CATEGORY_BROWSABLE))
        }
    }

    @Test fun defaultBrowserIsTheFirstSuggestedChoice() {
        val url = "https://example.com/chooser-test"
        val chooser = webChooser(pm, url, "Open in browser") ?: return
        val default = pm.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://"))
            .addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            ?.let { ComponentName(it.packageName, it.name) }
        val main = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        val initial = chooser.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS).orEmpty().map { it as Intent }
        val displayed = initial + main
        if (displayed.any { it.component == default }) assertEquals(default, displayed.first().component)
    }
}
