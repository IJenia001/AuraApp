package com.gargalyk.aura

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.PointF
import android.graphics.RectF
import android.os.Bundle
import android.util.Size
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var auraOverlay: AuraOverlayView
    private lateinit var statusText: TextView
    private lateinit var cameraExecutor: ExecutorService

    private var lensFacing = CameraSelector.LENS_FACING_FRONT
    private var previousBrightness = 0.5f

    private val poseDetector by lazy {
        val options = PoseDetectorOptions.Builder()
            .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
            .build()
        PoseDetection.getClient(options)
    }

    private val transformFactory = ImageProxyTransformFactory().also {
        it.setUsingRotationDegrees(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        auraOverlay = findViewById(R.id.auraOverlay)
        statusText = findViewById(R.id.statusText)
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER

        cameraExecutor = Executors.newSingleThreadExecutor()

        findViewById<View>(R.id.switchCamera).setOnClickListener {
            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                CameraSelector.LENS_FACING_BACK
            } else {
                CameraSelector.LENS_FACING_FRONT
            }
            startCamera()
        }

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.CAMERA), 10
            )
        }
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

            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                analyze(imageProxy)
            }

            val cameraSelector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, imageAnalysis)
            } catch (e: Exception) {
                Toast.makeText(this, "Ошибка камеры: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val brightness: Float
        val hue: Float
        val motion: Float
        try {
            brightness = planeAverage(imageProxy.planes[0].buffer, 24) / 255f
            val u = planeAverage(imageProxy.planes[1].buffer, 8) - 128f
            val v = planeAverage(imageProxy.planes[2].buffer, 8) - 128f
            hue = ((Math.toDegrees(atan2(v.toDouble(), u.toDouble())) + 360.0) % 360.0).toFloat()
            motion = abs(brightness - previousBrightness).coerceIn(0f, 1f)
            previousBrightness = brightness
        } catch (_: Exception) {
            imageProxy.close()
            return
        }

        val input = InputImage.fromMediaImage(
            mediaImage,
            imageProxy.imageInfo.rotationDegrees
        )
        val main = ContextCompat.getMainExecutor(this)
        poseDetector.process(input)
            .addOnSuccessListener(main) { pose ->
                if (isDestroyed) return@addOnSuccessListener
                val reading = readingFromPose(pose, imageProxy, brightness, hue, motion * 6f)
                auraOverlay.submit(reading)
                statusText.text = auraOverlay.readingCaption()
            }
            .addOnFailureListener(main) {
                if (isDestroyed) return@addOnFailureListener
                auraOverlay.submit(FieldReading.empty(brightness, hue, motion))
                statusText.text = auraOverlay.readingCaption()
            }
            .addOnCompleteListener(main) { imageProxy.close() }
    }

    private fun readingFromPose(
        pose: Pose,
        imageProxy: ImageProxy,
        brightness: Float,
        hue: Float,
        activity: Float
    ): FieldReading {
        val target = previewView.outputTransform
            ?: return FieldReading.empty(brightness, hue, activity)
        val source = try {
            transformFactory.getOutputTransform(imageProxy)
        } catch (_: Exception) {
            return FieldReading.empty(brightness, hue, activity)
        }
        val mapper = CoordinateTransform(source, target)

        fun landmark(type: Int, minLikelihood: Float = 0.35f): PointF? {
            val mark = pose.getPoseLandmark(type) ?: return null
            if (mark.inFrameLikelihood < minLikelihood) return null
            val xy = floatArrayOf(mark.position.x, mark.position.y)
            mapper.mapPoints(xy)
            return PointF(xy[0], xy[1])
        }

        val nose = landmark(PoseLandmark.NOSE, 0.3f)
        val leftShoulder = landmark(PoseLandmark.LEFT_SHOULDER)
        val rightShoulder = landmark(PoseLandmark.RIGHT_SHOULDER)
        val leftHip = landmark(PoseLandmark.LEFT_HIP)
        val rightHip = landmark(PoseLandmark.RIGHT_HIP)
        val leftKnee = landmark(PoseLandmark.LEFT_KNEE, 0.3f)
        val rightKnee = landmark(PoseLandmark.RIGHT_KNEE, 0.3f)
        val leftEye = landmark(PoseLandmark.LEFT_EYE, 0.25f)
        val rightEye = landmark(PoseLandmark.RIGHT_EYE, 0.25f)

        if (leftShoulder == null || rightShoulder == null) {
            return FieldReading.empty(brightness, hue, activity)
        }

        val shoulder = mid(leftShoulder, rightShoulder)
        val shoulderWidth = dist(leftShoulder, rightShoulder).coerceAtLeast(40f)
        val hipLeft: PointF
        val hipRight: PointF
        if (leftHip != null && rightHip != null) {
            hipLeft = leftHip
            hipRight = rightHip
        } else {
            val drop = shoulderWidth * 1.45f
            hipLeft = PointF(shoulder.x - shoulderWidth * 0.28f, shoulder.y + drop)
            hipRight = PointF(shoulder.x + shoulderWidth * 0.28f, shoulder.y + drop)
        }
        val hip = mid(hipLeft, hipRight)
        val head = nose ?: PointF(shoulder.x, shoulder.y - shoulderWidth * 0.7f)
        val eye = when {
            leftEye != null && rightEye != null -> mid(leftEye, rightEye)
            else -> PointF(head.x, head.y - shoulderWidth * 0.08f)
        }
        val upX = head.x - shoulder.x
        val upY = head.y - shoulder.y
        val crown = PointF(head.x + upX * 0.65f, head.y + upY * 0.65f)

        val anchors = linkedMapOf(
            Anchor.NOSE to head,
            Anchor.L_SHOULDER to leftShoulder,
            Anchor.R_SHOULDER to rightShoulder,
            Anchor.L_HIP to hipLeft,
            Anchor.R_HIP to hipRight,
            Anchor.ROOT to pointBetween(hip, shoulder, 0.02f),
            Anchor.SACRAL to pointBetween(hip, shoulder, 0.30f),
            Anchor.SOLAR to pointBetween(hip, shoulder, 0.55f),
            Anchor.HEART to pointBetween(hip, shoulder, 0.80f),
            Anchor.THROAT to pointBetween(shoulder, head, 0.38f),
            Anchor.AJNA to pointBetween(eye, crown, 0.28f),
            Anchor.CROWN to crown
        )
        if (leftKnee != null) anchors[Anchor.L_KNEE] = leftKnee
        if (rightKnee != null) anchors[Anchor.R_KNEE] = rightKnee

        val xs = floatArrayOf(
            leftShoulder.x, rightShoulder.x, hipLeft.x, hipRight.x, head.x, crown.x
        )
        val ys = floatArrayOf(
            leftShoulder.y, rightShoulder.y, hipLeft.y, hipRight.y,
            head.y, crown.y,
            leftKnee?.y ?: hip.y,
            rightKnee?.y ?: hip.y
        )
        var minX = xs.min()
        var maxX = xs.max()
        var minY = ys.min()
        var maxY = ys.max()
        val padX = (maxX - minX) * 0.28f + shoulderWidth * 0.15f
        val padY = (maxY - minY) * 0.06f
        minX -= padX
        maxX += padX
        minY -= padY
        maxY += padY * 0.35f

        return FieldReading(
            present = true,
            anchors = anchors,
            body = RectF(minX, minY, max(maxX, minX + 1f), max(maxY, minY + 1f)),
            brightness = brightness.coerceIn(0.05f, 1f),
            hue = hue,
            activity = activity.coerceIn(0f, 1f)
        )
    }

    private fun planeAverage(buffer: ByteBuffer, step: Int): Float {
        val size = buffer.remaining()
        if (size <= 0) return 0f
        val stride = step.coerceAtLeast(1)
        var sum = 0L
        var count = 0
        var index = 0
        while (index < size) {
            sum += buffer.get(index).toInt() and 0xFF
            count++
            index += stride
        }
        return sum / count.toFloat()
    }

    private fun mid(a: PointF, b: PointF) = PointF((a.x + b.x) / 2f, (a.y + b.y) / 2f)

    private fun pointBetween(a: PointF, b: PointF, t: Float) =
        PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    private fun dist(a: PointF, b: PointF): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return kotlin.math.hypot(dx, dy)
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
