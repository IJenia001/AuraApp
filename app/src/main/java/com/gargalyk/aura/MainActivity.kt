package com.gargalyk.aura

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Size
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var auraOverlay: AuraOverlayView
    private lateinit var statusText: TextView
    private lateinit var jointsText: TextView
    private lateinit var schemeButton: TextView
    private lateinit var layersButton: TextView
    private lateinit var chakrasButton: TextView
    private lateinit var levelsButton: TextView
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var notes: LevelNotes

    private var lensFacing = CameraSelector.LENS_FACING_FRONT
    private var previousBrightness = 0.5f
    private var scheme = ChakraScheme.CLASSIC_7
    private var showLayers = true
    private var showChakras = true
    private val inferenceBusy = AtomicBoolean(false)

    private val poseDetector by lazy {
        PoseDetection.getClient(
            PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                .build()
        )
    }

    private val poseEstimator by lazy {
        PoseEstimator(ImageProxyTransformFactory().also { it.setUsingRotationDegrees(true) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        auraOverlay = findViewById(R.id.auraOverlay)
        statusText = findViewById(R.id.statusText)
        jointsText = findViewById(R.id.jointsText)
        schemeButton = findViewById(R.id.switchScheme)
        layersButton = findViewById(R.id.toggleLayers)
        chakrasButton = findViewById(R.id.toggleChakras)
        levelsButton = findViewById(R.id.openLevels)
        notes = LevelNotes(this)
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER
        cameraExecutor = Executors.newSingleThreadExecutor()

        auraOverlay.onLevelTapped = { center -> showLevelCard(center) }
        schemeButton.setOnClickListener { toggleScheme() }
        layersButton.setOnClickListener {
            showLayers = !showLayers
            applyVisibility()
        }
        chakrasButton.setOnClickListener {
            showChakras = !showChakras
            applyVisibility()
        }
        levelsButton.setOnClickListener { showLevelList() }
        findViewById<View>(R.id.exportReport).setOnClickListener { shareReport() }
        findViewById<View>(R.id.switchCamera).setOnClickListener {
            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                CameraSelector.LENS_FACING_BACK
            } else {
                CameraSelector.LENS_FACING_FRONT
            }
            poseEstimator.reset()
            startCamera()
        }
        applyVisibility()

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 10)
        }
    }

    private fun toggleScheme() {
        scheme = if (scheme == ChakraScheme.CLASSIC_7) {
            ChakraScheme.GARGALYK_0_21
        } else {
            ChakraScheme.CLASSIC_7
        }
        auraOverlay.setScheme(scheme)
        applyVisibility()
    }

    private fun applyVisibility() {
        auraOverlay.setScheme(scheme)
        auraOverlay.setLayerVisibility(showLayers, showChakras)
        schemeButton.text = if (scheme == ChakraScheme.CLASSIC_7) "Схема: 7" else "Схема: 0–21"
        layersButton.text = if (showLayers) "Слои: вкл" else "Слои: выкл"
        chakrasButton.text = if (showChakras) "Чакры: вкл" else "Чакры: выкл"
        levelsButton.visibility = if (scheme == ChakraScheme.GARGALYK_0_21) View.VISIBLE else View.GONE
    }

    private fun showLevelList() {
        val centers = ChakraSystems.gargalyk0to21
        val items = centers.map { "${it.id}. ${it.name}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Уровни 0–21")
            .setItems(items) { _, which -> showLevelCard(centers[which]) }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun showLevelCard(center: ChakraCenter) {
        val density = resources.displayMetrics.density
        val pad = (12 * density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, 0)
        }
        layout.addView(TextView(this).apply {
            text = center.theme
            textSize = 14f
        })
        val noteInput = labeledInput(layout, "Заметка", notes.note(center.id))
        val practiceInput = labeledInput(layout, "Практика", notes.practice(center.id))
        AlertDialog.Builder(this)
            .setTitle("${center.id}. ${center.name}")
            .setView(layout)
            .setPositiveButton("Сохранить") { _, _ ->
                notes.save(center.id, noteInput.text.toString(), practiceInput.text.toString())
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun labeledInput(parent: LinearLayout, label: String, value: String): EditText {
        parent.addView(TextView(this).apply {
            text = label
            textSize = 13f
            setPadding(0, (10 * resources.displayMetrics.density).toInt(), 0, 0)
        })
        val input = EditText(this).apply {
            setText(value)
            hint = label
            minLines = 2
        }
        parent.addView(input)
        return input
    }

    private fun shareReport() {
        val text = notes.report(auraOverlay.latestReading(), scheme)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Отчёт Аура Поля")
            putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
        startActivity(android.content.Intent.createChooser(send, "Отчёт"))
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val rotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
            val preview = Preview.Builder()
                .setTargetRotation(rotation)
                .build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val imageAnalysis = ImageAnalysis.Builder()
                .setTargetResolution(Size(480, 640))
                .setTargetRotation(rotation)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy -> analyze(imageProxy) }
            val cameraSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis)
            } catch (e: Exception) {
                Toast.makeText(this, "Ошибка камеры: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyze(imageProxy: ImageProxy) {
        if (!inferenceBusy.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        val signals = try {
            val planes = imageProxy.planes
            YuvSampler.fromBuffers(
                imageProxy.width,
                imageProxy.height,
                planes[0].buffer, planes[0].rowStride, planes[0].pixelStride,
                planes[1].buffer, planes[1].rowStride, planes[1].pixelStride,
                planes[2].buffer, planes[2].rowStride, planes[2].pixelStride,
                previousBrightness
            )
        } catch (_: Exception) {
            inferenceBusy.set(false)
            imageProxy.close()
            return
        }
        previousBrightness = signals.brightness
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            inferenceBusy.set(false)
            imageProxy.close()
            return
        }
        val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        val main = ContextCompat.getMainExecutor(this)
        poseDetector.process(input)
            .addOnSuccessListener(main) { pose ->
                if (isDestroyed) return@addOnSuccessListener
                val reading = poseEstimator.estimate(pose, imageProxy, previewView, signals)
                publish(reading)
            }
            .addOnFailureListener(main) {
                if (isDestroyed) return@addOnFailureListener
                publish(FieldReading.empty(signals.brightness, signals.hue, signals.lightChange))
            }
            .addOnCompleteListener(main) {
                imageProxy.close()
                inferenceBusy.set(false)
            }
    }

    private fun publish(reading: FieldReading) {
        auraOverlay.submit(reading)
        statusText.text = auraOverlay.metricsCaption()
        jointsText.text = auraOverlay.jointsCaption()
    }

    private fun allPermissionsGranted() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 && allPermissionsGranted()) {
            startCamera()
        } else {
            Toast.makeText(this, "Нужно разрешение на камеру", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        poseDetector.close()
    }
}
