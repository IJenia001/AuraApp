package com.gargalyk.aura

import android.graphics.PointF
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import androidx.camera.view.PreviewView
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.ImageProxyTransformFactory
import com.google.mlkit.vision.pose.Pose
import com.google.mlkit.vision.pose.PoseLandmark
import kotlin.math.max

/**
 * Переводит позу ML Kit в координаты превью и в показатели кадра.
 * Духовные схемы сюда не входят: здесь только геометрия и качество обнаружения.
 */
class PoseEstimator(
    private val transformFactory: ImageProxyTransformFactory
) {
    private var lastShoulder: PointF? = null

    fun reset() {
        lastShoulder = null
    }

    fun estimate(
        pose: Pose,
        imageProxy: ImageProxy,
        previewView: PreviewView,
        signals: FrameSignals
    ): FieldReading {
        val target = previewView.outputTransform
        val mapper = if (target == null) {
            null
        } else {
            try {
                CoordinateTransform(transformFactory.getOutputTransform(imageProxy), target)
            } catch (_: Exception) {
                null
            }
        }

        val seen = JOINTS.map { joint ->
            val mark = pose.getPoseLandmark(joint.type)
            val likelihood = mark?.inFrameLikelihood ?: 0f
            val point = if (mapper != null && mark != null && likelihood >= joint.minLikelihood) {
                val xy = floatArrayOf(mark.position.x, mark.position.y)
                mapper.mapPoints(xy)
                PointF(xy[0], xy[1])
            } else {
                null
            }
            SeenJoint(joint.label, likelihood, point)
        }
        val detected = seen.filter { it.point != null }.map { it.label }
        val missing = seen.filter { it.point == null }.map { it.label }
        val poseScore = seen.map { it.likelihood.coerceIn(0f, 1f) }.average().toFloat()

        val leftShoulder = seen.point("Левое плечо")
        val rightShoulder = seen.point("Правое плечо")
        if (leftShoulder == null || rightShoulder == null) {
            lastShoulder = null
            return blank(signals, poseScore, detected, missing)
        }

        val shoulder = PoseGeometry.mid(leftShoulder, rightShoulder)
        val stability = stabilityAgainst(shoulder)
        lastShoulder = PointF(shoulder.x, shoulder.y)

        val shoulderWidth = PoseGeometry.dist(leftShoulder, rightShoulder).coerceAtLeast(40f)
        val leftHipSeen = seen.point("Левое бедро")
        val rightHipSeen = seen.point("Правое бедро")
        val hipLeft: PointF
        val hipRight: PointF
        if (leftHipSeen != null && rightHipSeen != null) {
            hipLeft = leftHipSeen
            hipRight = rightHipSeen
        } else {
            val drop = shoulderWidth * 1.45f
            hipLeft = PointF(shoulder.x - shoulderWidth * 0.28f, shoulder.y + drop)
            hipRight = PointF(shoulder.x + shoulderWidth * 0.28f, shoulder.y + drop)
        }
        val hip = PoseGeometry.mid(hipLeft, hipRight)
        val nose = seen.point("Нос")
        val head = nose ?: PointF(shoulder.x, shoulder.y - shoulderWidth * 0.7f)
        val leftEye = seen.point("Левый глаз")
        val rightEye = seen.point("Правый глаз")
        val eye = if (leftEye != null && rightEye != null) {
            PoseGeometry.mid(leftEye, rightEye)
        } else {
            PointF(head.x, head.y - shoulderWidth * 0.08f)
        }
        val crown = PoseGeometry.crown(shoulder, head)
        val anchors = PoseGeometry.chakraAnchors(hip, shoulder, head, eye, crown).toMutableMap()
        anchors[Anchor.NOSE] = head
        anchors[Anchor.L_SHOULDER] = leftShoulder
        anchors[Anchor.R_SHOULDER] = rightShoulder
        anchors[Anchor.L_HIP] = hipLeft
        anchors[Anchor.R_HIP] = hipRight
        seen.point("Левое колено")?.let { anchors[Anchor.L_KNEE] = it }
        seen.point("Правое колено")?.let { anchors[Anchor.R_KNEE] = it }

        return FieldReading(
            present = true,
            anchors = anchors,
            body = PoseGeometry.bodyRect(
                leftShoulder, rightShoulder, hipLeft, hipRight, head, crown,
                seen.point("Левое колено"), seen.point("Правое колено"),
                shoulderWidth, hip
            ),
            brightness = signals.brightness.coerceIn(0.05f, 1f),
            hue = signals.hue,
            activity = (signals.lightChange * 6f).coerceIn(0f, 1f),
            poseScore = poseScore,
            stability = stability,
            detectedJoints = detected,
            missingJoints = missing
        )
    }

    private fun stabilityAgainst(shoulder: PointF): Float {
        val previous = lastShoulder ?: return 1f
        val shift = PoseGeometry.dist(previous, shoulder)
        return (1f - shift / 90f).coerceIn(0f, 1f)
    }

    private fun blank(
        signals: FrameSignals,
        poseScore: Float,
        detected: List<String>,
        missing: List<String>
    ) = FieldReading(
        present = false,
        anchors = emptyMap(),
        body = null,
        brightness = signals.brightness.coerceIn(0.05f, 1f),
        hue = signals.hue,
        activity = (signals.lightChange * 6f).coerceIn(0f, 1f),
        poseScore = poseScore,
        stability = 0f,
        detectedJoints = detected,
        missingJoints = missing
    )

    private fun List<SeenJoint>.point(label: String) = firstOrNull { it.label == label }?.point

    private data class SeenJoint(val label: String, val likelihood: Float, val point: PointF?)

    private data class Joint(val type: Int, val label: String, val minLikelihood: Float)

    companion object {
        private val JOINTS = listOf(
            Joint(PoseLandmark.NOSE, "Нос", 0.30f),
            Joint(PoseLandmark.LEFT_EYE, "Левый глаз", 0.25f),
            Joint(PoseLandmark.RIGHT_EYE, "Правый глаз", 0.25f),
            Joint(PoseLandmark.LEFT_SHOULDER, "Левое плечо", 0.35f),
            Joint(PoseLandmark.RIGHT_SHOULDER, "Правое плечо", 0.35f),
            Joint(PoseLandmark.LEFT_HIP, "Левое бедро", 0.35f),
            Joint(PoseLandmark.RIGHT_HIP, "Правое бедро", 0.35f),
            Joint(PoseLandmark.LEFT_KNEE, "Левое колено", 0.30f),
            Joint(PoseLandmark.RIGHT_KNEE, "Правое колено", 0.30f)
        )
    }
}

object PoseGeometry {
    fun crown(shoulder: PointF, head: PointF): PointF {
        val upX = head.x - shoulder.x
        val upY = head.y - shoulder.y
        return PointF(head.x + upX * 0.65f, head.y + upY * 0.65f)
    }

    fun chakraAnchors(
        hip: PointF,
        shoulder: PointF,
        head: PointF,
        eye: PointF,
        crown: PointF
    ): Map<Anchor, PointF> = mapOf(
        Anchor.ROOT to pointBetween(hip, shoulder, 0.02f),
        Anchor.SACRAL to pointBetween(hip, shoulder, 0.30f),
        Anchor.SOLAR to pointBetween(hip, shoulder, 0.55f),
        Anchor.HEART to pointBetween(hip, shoulder, 0.80f),
        Anchor.THROAT to pointBetween(shoulder, head, 0.38f),
        Anchor.AJNA to pointBetween(eye, crown, 0.28f),
        Anchor.CROWN to crown
    )

    fun bodyRect(
        leftShoulder: PointF,
        rightShoulder: PointF,
        hipLeft: PointF,
        hipRight: PointF,
        head: PointF,
        crown: PointF,
        leftKnee: PointF?,
        rightKnee: PointF?,
        shoulderWidth: Float,
        hip: PointF
    ): RectF {
        val xs = floatArrayOf(leftShoulder.x, rightShoulder.x, hipLeft.x, hipRight.x, head.x, crown.x)
        val ys = floatArrayOf(
            leftShoulder.y, rightShoulder.y, hipLeft.y, hipRight.y,
            head.y, crown.y, leftKnee?.y ?: hip.y, rightKnee?.y ?: hip.y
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
        return RectF(minX, minY, max(maxX, minX + 1f), max(maxY, minY + 1f))
    }

    fun mid(a: PointF, b: PointF) = PointF((a.x + b.x) / 2f, (a.y + b.y) / 2f)

    fun pointBetween(a: PointF, b: PointF, t: Float) =
        PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    fun dist(a: PointF, b: PointF): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return kotlin.math.hypot(dx, dy)
    }
}
