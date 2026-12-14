package org.localqrcodescanner

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

/** Explicit dynamic targets keep OEM choosers from opening only the default app. */
internal fun webChooser(packageManager: PackageManager, url: String, title: CharSequence): Intent? {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme()).addCategory(Intent.CATEGORY_BROWSABLE)
    val generic = Intent(view).setData(Uri.parse("${view.data!!.scheme}://"))
    val default = packageManager.resolveActivity(generic, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        ?.let { ComponentName(it.packageName, it.name) }
    val flags = PackageManager.MATCH_DEFAULT_ONLY or
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PackageManager.MATCH_ALL else 0
    // Some devices return only the default browser for a concrete URL, even
    // with MATCH_ALL. Include general web handlers to keep alternatives visible.
    val handlers = packageManager.queryIntentActivities(view, flags) + packageManager.queryIntentActivities(generic, flags)
    val targets = handlers
        .filter { it.activityInfo.exported }
        .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
        .distinct()
        .sortedBy { if (it == default) 0 else 1 }
        .map { Intent(view).setComponent(it) }
    if (targets.isEmpty()) return null
    // Offer the default first among initial choices. Native pickers can still
    // re-sort entries according to device-specific ranking.
    return Intent.createChooser(targets.last(), title).apply {
        if (targets.size > 1) {
            val alternatives = targets.dropLast(1).toTypedArray()
            // OEM icon pickers can ignore ALTERNATE_INTENTS. Standard Android
            // caps initial suggestions, so supply both supported paths.
            putExtra(Intent.EXTRA_INITIAL_INTENTS, alternatives)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                putExtra(Intent.EXTRA_ALTERNATE_INTENTS, alternatives)
        }
    }
}
