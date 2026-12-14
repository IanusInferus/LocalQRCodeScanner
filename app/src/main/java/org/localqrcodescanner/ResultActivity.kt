package org.localqrcodescanner

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class ResultActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: run { finish(); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(dp(16) + bars.left, dp(12) + bars.top, dp(16) + bars.right, dp(12) + bars.bottom)
            insets
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(Button(this).apply {
            id = R.id.result_back
            setText(R.string.back_to_scan)
            setOnClickListener { finish() }
        })
        header.addView(TextView(this).apply { setText(R.string.result_title); textSize = 24f })
        root.addView(header)

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(TextView(this).apply {
            id = R.id.result_text
            this.text = text
            textSize = 18f
            setPadding(0, dp(16), 0, dp(16))
            setTextIsSelectable(true)
        })
        content.addAction(R.string.copy) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText(getString(R.string.result), text))
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
        content.addAction(R.string.share) {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }, getString(R.string.share)))
        }
        browserUrl(text)?.let { url ->
            val links = LinearLayout(this)
            links.addAction(R.string.open_link) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme())
                        .addCategory(Intent.CATEGORY_BROWSABLE))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
                }
            }.apply {
                id = R.id.result_browser
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            }
            links.addAction(R.string.open_with) {
                try {
                    val chooser = webChooser(packageManager, url, getString(R.string.open_with))
                    if (chooser != null) startActivity(chooser)
                    else Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
                }
            }.apply {
                id = R.id.result_open_with
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            }
            content.addView(links, LinearLayout.LayoutParams(-1, dp(48)))
        }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun LinearLayout.addAction(title: Int, action: () -> Unit): Button = Button(this@ResultActivity).apply {
        setText(title)
        setOnClickListener { action() }
        addView(this)
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
