package org.localqrcodescanner

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Surface
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {
    private val scanFrame by viewModels<ScanFrame>()
    private val analyzer = Executors.newSingleThreadExecutor()
    private val framePending = AtomicBoolean(false)
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var cameraEpoch = 0
    private var cameraWanted = false
    private var zoomRatio = 1f
    private var zoomDragging = false
    private var generating = false
    private var resultText: String? = null
    private var inputText = ""
    private var qrBitmap: Bitmap? = null
    private var generatedText: String? = null
    private var pendingExport: Bitmap? = null
    private var pendingExportText: String? = null
    private var busy = false
    private var pendingImport: Uri? = null
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private var preview: PreviewView? = null
    private var cameraArea: CameraFrame? = null
    private var cameraButton: Button? = null
    private var torchButton: Button? = null
    private var zoomSlider: SeekBar? = null
    private var zoomLabel: TextView? = null

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && !generating) startCamera() else if (!generating) status.setText(R.string.camera_denied)
    }
    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importImage(uri)
    }
    private val savePicker = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val bitmap = pendingExport
        val exportText = pendingExportText
        pendingExport = null
        pendingExportText = null
        if (uri != null && (bitmap != null || exportText != null)) lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val image = bitmap ?: QrEngine.generate(exportText!!)
                    contentResolver.openOutputStream(uri)?.use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        ?: error("No output stream")
                }.isSuccess
            }
            toast(if (saved) R.string.saved else R.string.file_error)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        generating = state?.getBoolean("generating") ?: false
        inputText = state?.getString("input") ?: ""
        resultText = state?.getString("result")
        pendingExportText = state?.getString("exportText")
        generatedText = state?.getString("generatedText")
        zoomRatio = state?.getFloat("zoomRatio", 1f) ?: 1f
        drawScreen()
        if (generating) generatedText?.let { generate(it) }
        else if (state != null) state.getString("pendingImport")?.let { importImage(it.toUri()) }
        else receiveImage(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_SEND && !busy) {
            if (generating) switchMode(false)
            receiveImage(intent)
        }
    }

    private fun receiveImage(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val uri = runCatching {
            require(intent.type?.startsWith("image/") == true)
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.contentUri()
        }.getOrNull()
        if (uri?.scheme == ContentResolver.SCHEME_CONTENT) importImage(uri)
        else status.setText(R.string.image_error)
    }

    private fun ClipData.contentUri(): Uri? = (0 until itemCount).firstNotNullOfOrNull {
        getItemAt(it).uri?.takeIf { uri -> uri.scheme == ContentResolver.SCHEME_CONTENT }
    }

    internal fun pasteImage(clip: ClipData?) {
        val uri = clip?.contentUri()
        if (uri != null) importImage(uri) else toast(R.string.no_clipboard_image)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingImport", pendingImport?.toString())
        outState.putBoolean("generating", generating)
        outState.putString("input", inputText)
        outState.putString("result", resultText)
        outState.putString("generatedText", generatedText)
        outState.putString("exportText", pendingExportText)
        outState.putFloat("zoomRatio", zoomRatio)
        super.onSaveInstanceState(outState)
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun label(text: CharSequence, size: Float = 16f) = TextView(this).apply {
        this.text = text; textSize = size; setPadding(0, dp(8), 0, dp(8))
    }
    private fun button(title: Int, action: () -> Unit) = Button(this).apply {
        setText(title); setOnClickListener { if (!busy) action() }
    }
    private fun LinearLayout.addButton(title: Int, action: () -> Unit): Button = button(title, action).also { addView(it) }

    private fun LinearLayout.addCameraButton(title: Int, action: () -> Unit): Button = button(title, action).also {
        it.minWidth = 0
        it.minimumWidth = 0
        it.setSingleLine()
        it.setPadding(dp(4), 0, dp(4), 0)
        addView(it, LinearLayout.LayoutParams(0, -1, 1f))
    }

    private fun drawScreen() {
        root = column().apply { setPadding(dp(16), dp(12), dp(16), dp(12)) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(dp(16) + bars.left, dp(12) + bars.top, dp(16) + bars.right, dp(12) + bars.bottom)
            insets
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label(getString(R.string.app_name), 20f).apply {
            setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button(R.string.about) { AlertDialog.Builder(this).setTitle(R.string.about)
            .setMessage(getString(R.string.about_text) + "\n\n" +
                assets.open("LICENSE").bufferedReader().use { it.readText() } + "\n\n" +
                assets.open("THIRD_PARTY_NOTICES.md").bufferedReader().use { it.readText() } + "\n\n" +
                assets.open("Apache-2.0.txt").bufferedReader().use { it.readText() })
            .setPositiveButton(android.R.string.ok, null).show() })
        root.addView(header)
        val tabs = LinearLayout(this)
        tabs.addView(button(R.string.scan) { switchMode(false) }, LinearLayout.LayoutParams(0, -2, 1f))
        tabs.addView(button(R.string.generate) { switchMode(true) }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(tabs)
        body = column()
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        if (generating) drawGenerator() else drawScanner()
    }

    private fun switchMode(mode: Boolean) {
        stopCamera()
        generating = mode
        drawScreen()
    }

    private fun drawScanner() {
        val frozen = scanFrame.bitmap
        status = label(getString(when {
            frozen == null -> R.string.camera_hint
            scanFrame.imported -> R.string.image_loaded
            else -> R.string.scan_captured
        }))
        body.addView(status)
        preview = PreviewView(this).apply {
            id = R.id.camera_preview
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            visibility = View.INVISIBLE
            enablePinchZoom(this)
        }
        val frame = CameraFrame(this).apply {
            id = R.id.camera_area
            setBackgroundColor(Color.BLACK)
            frozen?.let { aspectRatio = it.width.toFloat() / it.height }
        }
        cameraArea = frame
        frame.addView(preview, FrameLayout.LayoutParams(-1, -1))
        frozen?.let { bitmap ->
            frame.addView(ImageView(this).apply {
                contentDescription = getString(if (scanFrame.imported) R.string.imported_frame else R.string.captured_frame)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(bitmap)
            }, FrameLayout.LayoutParams(-1, -1))
        }
        body.addView(frame, LinearLayout.LayoutParams(-1, -2))
        val zoomRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        zoomLabel = label(getString(R.string.zoom_ratio, zoomRatio)).also {
            it.labelFor = R.id.camera_zoom
            it.setSingleLine()
            it.setPadding(0, 0, dp(8), 0)
            zoomRow.addView(it, LinearLayout.LayoutParams(-2, -2))
        }
        zoomSlider = SeekBar(this).apply {
            id = R.id.camera_zoom
            contentDescription = getString(R.string.camera_zoom)
            max = 1000
            isEnabled = false
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser) camera?.cameraControl?.setLinearZoom(progress / 1000f)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar) { zoomDragging = true }
                override fun onStopTrackingTouch(seekBar: SeekBar) { zoomDragging = false }
            })
        }.also { zoomRow.addView(it, LinearLayout.LayoutParams(0, -1, 1f)) }
        body.addView(zoomRow, LinearLayout.LayoutParams(-1, dp(48)))
        val cameraButtons = LinearLayout(this)
        cameraButton = cameraButtons.addCameraButton(R.string.start_camera) {
            if (cameraWanted) {
                stopCamera()
                status.setText(R.string.camera_hint)
            } else {
                resultText = null
                scanFrame.bitmap = null
                drawScreen()
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
                else permission.launch(Manifest.permission.CAMERA)
            }
        }.apply { contentDescription = getString(R.string.start_camera_description) }
        torchButton = cameraButtons.addCameraButton(R.string.torch) {
            camera?.let { it.cameraControl.enableTorch(it.cameraInfo.torchState.value != TorchState.ON) }
        }.apply {
            isEnabled = false
            contentDescription = getString(R.string.torch_description)
        }
        body.addView(cameraButtons, LinearLayout.LayoutParams(-1, dp(48)))
        val imageButtons = LinearLayout(this)
        imageButtons.addCameraButton(R.string.import_image) {
            stopCamera()
            try { imagePicker.launch(arrayOf("image/*")) } catch (_: ActivityNotFoundException) { toast(R.string.image_error) }
        }.apply { contentDescription = getString(R.string.import_image_description) }
        imageButtons.addCameraButton(R.string.paste_image) {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            pasteImage(runCatching { clipboard.primaryClip }.getOrNull())
        }.apply { contentDescription = getString(R.string.paste_image_description) }
        body.addView(imageButtons, LinearLayout.LayoutParams(-1, dp(48)))
        resultText?.let { text ->
            body.addButton(R.string.view_result) { openResult(text) }.id = R.id.result_open
        }
    }

    private fun enablePinchZoom(view: PreviewView) {
        var requestedZoom = 1f
        var scaled = false
        val detector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                val state = camera?.cameraInfo?.zoomState?.value ?: return false
                if (state.maxZoomRatio <= state.minZoomRatio) return false
                requestedZoom = state.zoomRatio
                scaled = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val activeCamera = camera ?: return false
                val state = activeCamera.cameraInfo.zoomState.value ?: return false
                requestedZoom = (requestedZoom * detector.scaleFactor)
                    .coerceIn(state.minZoomRatio, state.maxZoomRatio)
                activeCamera.cameraControl.setZoomRatio(requestedZoom)
                return true
            }
        }).apply { isQuickScaleEnabled = false }
        view.setOnTouchListener { touched, event ->
            if (camera == null) return@setOnTouchListener false
            if (event.actionMasked == MotionEvent.ACTION_DOWN) scaled = false
            if (event.pointerCount >= 2) touched.parent.requestDisallowInterceptTouchEvent(true)
            detector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                touched.parent.requestDisallowInterceptTouchEvent(false)
                if (event.actionMasked == MotionEvent.ACTION_UP && !scaled) touched.performClick()
            }
            true
        }
    }

    private fun startCamera() {
        stopCamera()
        cameraWanted = true
        cameraButton?.setText(R.string.stop_camera)
        cameraButton?.contentDescription = getString(R.string.stop_camera_description)
        val epoch = cameraEpoch
        val targetPreview = preview ?: return
        status.setText(R.string.scanning)
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (epoch != cameraEpoch || !cameraWanted || generating || isDestroyed) return@addListener
            try {
                provider = future.get()
                val useFrontCamera = !provider!!.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                val selector = if (!useFrontCamera)
                    CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val resolution = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
                val rotation = targetPreview.display?.rotation ?: Surface.ROTATION_0
                val live = Preview.Builder().setResolutionSelector(resolution).setTargetRotation(rotation)
                    .build().also { it.setSurfaceProvider(targetPreview.surfaceProvider) }
                val analysis = ImageAnalysis.Builder().setResolutionSelector(resolution).setTargetRotation(rotation)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(analyzer) { image ->
                    try {
                        if (framePending.compareAndSet(false, true)) {
                            val text = QrEngine.scan(image)
                            if (text == null) framePending.set(false)
                            else {
                                val captured = runCatching { image.captureFrame(useFrontCamera) }.getOrNull()
                                runOnUiThread {
                                    if (epoch == cameraEpoch && cameraWanted && !generating && !isDestroyed) {
                                        showCameraResult(text, captured)
                                    } else {
                                        captured?.recycle()
                                    }
                                    framePending.set(false)
                                }
                            }
                        }
                    } finally { image.close() }
                }
                camera = provider!!.bindToLifecycle(this, selector, live, analysis)
                live.resolutionInfo?.let { info ->
                    val crop = info.cropRect
                    cameraArea?.aspectRatio = if (info.rotationDegrees % 180 == 0)
                        crop.width().toFloat() / crop.height() else crop.height().toFloat() / crop.width()
                }
                targetPreview.visibility = View.VISIBLE
                torchButton?.isEnabled = camera!!.cameraInfo.hasFlashUnit()
                val activeCamera = camera!!
                val zoom = activeCamera.cameraInfo.zoomState
                zoom.value?.let { state ->
                    activeCamera.cameraControl.setZoomRatio(zoomRatio.coerceIn(state.minZoomRatio, state.maxZoomRatio))
                }
                zoom.observe(this) { state ->
                    if (camera !== activeCamera) return@observe
                    zoomRatio = state.zoomRatio
                    zoomLabel?.text = getString(R.string.zoom_ratio, state.zoomRatio)
                    zoomSlider?.isEnabled = state.maxZoomRatio > state.minZoomRatio
                    if (!zoomDragging) zoomSlider?.progress = (state.linearZoom * 1000).toInt()
                }
            } catch (_: Exception) {
                stopCamera()
                status.setText(R.string.camera_error)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    internal fun showCameraResult(text: String, captured: Bitmap?) {
        stopCamera()
        scanFrame.bitmap = captured
        scanFrame.imported = false
        resultText = text
        drawScreen()
        openResult(text)
    }

    private fun stopCamera() {
        cameraEpoch++
        cameraWanted = false
        preview?.visibility = View.INVISIBLE
        zoomSlider?.isEnabled = false
        zoomDragging = false
        cameraButton?.setText(R.string.start_camera)
        cameraButton?.contentDescription = getString(R.string.start_camera_description)
        camera?.cameraInfo?.zoomState?.removeObservers(this)
        camera?.cameraControl?.enableTorch(false)
        provider?.unbindAll()
        camera = null
        torchButton?.isEnabled = false
    }

    internal fun importImage(uri: Uri) {
        stopCamera()
        pendingImport = uri
        scanFrame.bitmap = null
        resultText = null
        busy = true
        status.setText(R.string.working)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    require(bounds.outWidth > 0 && bounds.outHeight > 0)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 4096) sample *= 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        ?: error("Invalid image")
                    val decoded = QrEngine.scan(bitmap)
                    val longest = maxOf(bitmap.width, bitmap.height)
                    val retained = if (longest > 2048) {
                        val scale = 2048f / longest
                        Bitmap.createScaledBitmap(bitmap,
                            (bitmap.width * scale).toInt().coerceAtLeast(1),
                            (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                            .also { bitmap.recycle() }
                    } else bitmap
                    Pair(decoded, retained)
                }
            }
            busy = false
            pendingImport = null
            resultText = result.getOrNull()?.first
            scanFrame.bitmap = result.getOrNull()?.second
            scanFrame.imported = true
            drawScreen()
            if (result.isFailure) status.setText(R.string.image_error)
            else if (resultText == null) status.setText(R.string.no_qr)
            else openResult(resultText!!)
        }
    }

    private fun openResult(text: String) {
        startActivity(Intent(this, ResultActivity::class.java).putExtra(Intent.EXTRA_TEXT, text))
    }

    private fun drawGenerator() {
        status = label("")
        val countLabel = label(textCount(inputText), 14f)
        val input = EditText(this).apply {
            id = View.generateViewId()
            hint = getString(R.string.input_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3; maxLines = 8
            filters = arrayOf(android.text.InputFilter.LengthFilter(8000))
            setText(inputText)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    inputText = s.toString()
                    countLabel.text = textCount(inputText)
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        body.addView(input)
        body.addView(countLabel)
        body.addButton(R.string.generate) { generate(input.text.toString()) }
        body.addView(status)
        qrBitmap?.let { bitmap ->
            body.addView(ImageView(this).apply {
                contentDescription = getString(R.string.qr_preview)
                setImageBitmap(bitmap); adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(-1, dp(320)))
            body.addButton(R.string.save_png) {
                pendingExport = bitmap
                pendingExportText = generatedText
                try { savePicker.launch("qr-code.png") } catch (_: ActivityNotFoundException) { pendingExport = null; toast(R.string.file_error) }
            }
            body.addButton(R.string.share) { sharePng(bitmap) }
        }
    }

    private fun textCount(text: String) = getString(R.string.text_count,
        text.toByteArray(Charsets.UTF_8).size, QrEngine.MAX_BYTE_CAPACITY)

    private fun generate(text: String) {
        if (text.isEmpty()) { status.setText(R.string.empty_input); return }
        busy = true
        status.setText(R.string.working)
        lifecycleScope.launch {
            val encoded = withContext(Dispatchers.Default) { runCatching { QrEngine.generate(text) } }
            busy = false
            qrBitmap = encoded.getOrNull()
            generatedText = if (encoded.isSuccess) text else null
            drawScreen()
            if (encoded.isFailure) status.text = getString(R.string.encode_error, textCount(text))
        }
    }

    private fun sharePng(bitmap: Bitmap) {
        busy = true
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val directory = File(cacheDir, "shared").apply { mkdirs() }
                    File(directory, "qr-code.png").also { target ->
                        target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    }
                }.getOrNull()
            }
            busy = false
            if (file == null) toast(R.string.file_error)
            else {
                val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("QR", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, getString(R.string.share)))
            }
        }
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    override fun onStop() { stopCamera(); super.onStop() }
    override fun onDestroy() { stopCamera(); analyzer.shutdown(); super.onDestroy() }
}
