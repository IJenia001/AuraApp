package com.gargalyk.aura

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

enum class Anchor {
    NOSE, L_SHOULDER, R_SHOULDER, L_HIP, R_HIP, L_KNEE, R_KNEE,
    ROOT, SACRAL, SOLAR, HEART, THROAT, AJNA, CROWN
}

/**
 * Кадр «зрения»: силуэт уже переведён в координаты превью,
 * цвет и яркость кадра задают оттенок и дыхание биополя.
 */
data class FieldReading(
    val present: Boolean,
    val anchors: Map<Anchor, PointF>,
    val body: RectF?,
    val brightness: Float,
    val hue: Float,
    val activity: Float
) {
    companion object {
        fun empty(brightness: Float, hue: Float, activity: Float) = FieldReading(
            present = false,
            anchors = emptyMap(),
            body = null,
            brightness = brightness,
            hue = hue,
            activity = activity
        )
    }
}

/**
 * Художественная модель ауры поверх камеры:
 * биополе по цвету кадра, пять тонких тел, семь чакр на оси силуэта.
 */
class AuraOverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f * density
        setShadowLayer(4f * density, 0f, 1f, Color.BLACK)
    }
    private val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 10f * density
    }

    private var pending: FieldReading = FieldReading.empty(0.5f, 40f, 0f)
    private val smooth = mutableMapOf<Anchor, PointF>()
    private val body = RectF()
    private var haveBody = false
    private var fade = 0f
    private var brightness = 0.55f
    private var hue = 42f
    private var activity = 0f
    private var phase = 0f

    private val frameLoop = object : Runnable {
        override fun run() {
            tick()
            invalidate()
            postOnAnimation(this)
        }
    }

    fun submit(reading: FieldReading) {
        pending = reading
    }

    fun readingCaption(): String {
        val reading = pending
        if (!reading.present) return "Ищу силуэт — поле встанет на тело"
        val light = when {
            reading.brightness < 0.28f -> "тусклый свет"
            reading.brightness > 0.72f -> "яркий свет"
            else -> "ровный свет"
        }
        return "Биополе ${hueName(reading.hue)} · $light"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postOnAnimation(frameLoop)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameLoop)
        super.onDetachedFromWindow()
    }

    private fun tick() {
        val reading = pending
        phase += 0.028f + activity * 0.18f
        brightness += (reading.brightness - brightness) * 0.18f
        hue = lerpHue(hue, reading.hue, 0.06f)
        activity += (reading.activity - activity) * 0.25f

        if (reading.present && reading.body != null && reading.anchors.size >= 6) {
            fade += (1f - fade) * 0.14f
            val rect = reading.body
            if (!haveBody) {
                body.set(rect)
                haveBody = true
            } else {
                body.left += (rect.left - body.left) * 0.38f
                body.top += (rect.top - body.top) * 0.38f
                body.right += (rect.right - body.right) * 0.38f
                body.bottom += (rect.bottom - body.bottom) * 0.38f
            }
            for ((key, point) in reading.anchors) {
                val current = smooth.getOrPut(key) { PointF(point.x, point.y) }
                current.x += (point.x - current.x) * 0.42f
                current.y += (point.y - current.y) * 0.42f
            }
        } else {
            fade += (0f - fade) * 0.08f
            if (fade < 0.04f) {
                smooth.clear()
                haveBody = false
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 11f * density
        if (fade > 0.05f && haveBody) {
            drawVision(canvas, body, smooth, fade)
        } else {
            val template = templateBody()
            drawVision(canvas, template.first, template.second, 0.72f)
            drawHint(canvas)
        }
        drawLegend(canvas)
    }

    private fun templateBody(): Pair<RectF, Map<Anchor, PointF>> {
        val cx = width / 2f
        val top = height * 0.16f
        val bottom = height * 0.78f
        val halfW = width * 0.16f
        val rect = RectF(cx - halfW, top, cx + halfW, bottom)
        val hipsY = top + (bottom - top) * 0.62f
        val shouldersY = top + (bottom - top) * 0.28f
        val nose = PointF(cx, top + (bottom - top) * 0.08f)
        val crown = PointF(cx, top)
        val shoulders = PointF(cx, shouldersY)
        val hips = PointF(cx, hipsY)
        val anchors = linkedMapOf(
            Anchor.NOSE to nose,
            Anchor.CROWN to crown,
            Anchor.L_SHOULDER to PointF(cx - halfW * 0.85f, shouldersY),
            Anchor.R_SHOULDER to PointF(cx + halfW * 0.85f, shouldersY),
            Anchor.L_HIP to PointF(cx - halfW * 0.55f, hipsY),
            Anchor.R_HIP to PointF(cx + halfW * 0.55f, hipsY),
            Anchor.ROOT to pointBetween(hips, shoulders, 0.02f),
            Anchor.SACRAL to pointBetween(hips, shoulders, 0.28f),
            Anchor.SOLAR to pointBetween(hips, shoulders, 0.55f),
            Anchor.HEART to pointBetween(hips, shoulders, 0.82f),
            Anchor.THROAT to pointBetween(shoulders, nose, 0.42f),
            Anchor.AJNA to pointBetween(nose, crown, 0.45f)
        )
        return rect to anchors
    }

    private fun drawVision(
        canvas: Canvas,
        rect: RectF,
        anchors: Map<Anchor, PointF>,
        alpha: Float
    ) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val rx = rect.width() / 2f
        val ry = rect.height() / 2f
        if (rx < 8f || ry < 8f) return

        drawBiofield(canvas, cx, cy, rx, ry, alpha)
        drawSubtleBodies(canvas, cx, cy, rx, ry, alpha)
        drawEthericShell(canvas, anchors, alpha)
        drawSpine(canvas, anchors, alpha)
        drawChakras(canvas, anchors, rx, alpha)
    }

    private fun drawBiofield(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, alpha: Float) {
        val reach = max(rx, ry)
        for (k in 0 until 5) {
            val ang = phase * 0.45f + k * 1.15f
            val ox = cos(ang) * rx * 0.18f
            val oy = sin(ang * 1.2f) * ry * 0.1f
            val radius = reach * (1.55f + k * 0.22f)
            val layerHue = (hue + k * 18f + sin(phase + k) * 12f + 360f) % 360f
            val a = (34 * alpha * (1f - k * 0.12f)).toInt().coerceIn(0, 255)
            fillPaint.shader = RadialGradient(
                cx + ox, cy + oy, radius,
                Color.HSVToColor(a, floatArrayOf(layerHue, 0.55f, 1f)),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx + ox, cy + oy, radius, fillPaint)
        }
        fillPaint.shader = null

        fillPaint.style = Paint.Style.FILL
        val motes = 36
        for (i in 0 until motes) {
            val seed = i * 1.6180339f
            val spin = phase * (0.55f + activity * 1.4f) + seed
            val wander = 0.95f + (sin(phase * 0.9f + seed) * 0.5f + 0.5f) * 1.25f
            val x = cx + cos(spin) * rx * wander
            val y = cy + sin(spin * 0.92f + seed) * ry * wander * 0.92f
            val a = (150 * alpha * (0.45f + 0.55f * sin(phase * 2f + seed))).toInt().coerceIn(0, 220)
            fillPaint.color = Color.HSVToColor(
                a,
                floatArrayOf((hue + i * 17f) % 360f, 0.42f, 1f)
            )
            canvas.drawCircle(x, y, (2.2f + (i % 3)) * density, fillPaint)
        }
    }

    private fun drawSubtleBodies(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, alpha: Float) {
        for (layer in LAYERS) {
            val pulse = 1f + sin(phase * layer.speed + layer.phase) * 0.025f
            val path = organicPath(
                cx, cy,
                rx * layer.rx * pulse,
                ry * layer.ry * pulse,
                layer.amp,
                phase * layer.speed + layer.phase,
                layer.harmonic
            )
            val color = if (layer.followsFrame) {
                Color.HSVToColor(floatArrayOf(hue, 0.62f, 1f))
            } else {
                layer.color
            }
            val fillAlpha = (layer.fillAlpha * alpha).toInt().coerceIn(0, 255)
            val strokeAlpha = (layer.strokeAlpha * alpha).toInt().coerceIn(0, 255)

            fillPaint.shader = RadialGradient(
                cx, cy, max(rx * layer.rx, ry * layer.ry),
                withAlpha(color, fillAlpha),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            fillPaint.style = Paint.Style.FILL
            canvas.drawPath(path, fillPaint)
            fillPaint.shader = null

            strokePaint.color = withAlpha(color, strokeAlpha)
            strokePaint.strokeWidth = layer.strokeDp * density
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun drawEthericShell(canvas: Canvas, anchors: Map<Anchor, PointF>, alpha: Float) {
        val nose = anchors[Anchor.NOSE] ?: return
        val ls = anchors[Anchor.L_SHOULDER] ?: return
        val rs = anchors[Anchor.R_SHOULDER] ?: return
        val lh = anchors[Anchor.L_HIP] ?: return
        val rh = anchors[Anchor.R_HIP] ?: return
        val crown = anchors[Anchor.CROWN] ?: nose

        val path = Path()
        val outline = arrayOf(crown, ls, lh, rh, rs)
        outline.forEachIndexed { index, point ->
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()

        strokePaint.color = withAlpha(Color.rgb(190, 240, 255), (170 * alpha).toInt())
        strokePaint.strokeWidth = 2.2f * density
        canvas.drawPath(path, strokePaint)

        val head = dist(crown, nose)
        strokePaint.strokeWidth = 2f * density
        canvas.drawCircle(nose.x, (crown.y + nose.y) / 2f, max(head * 0.85f, 18f * density), strokePaint)

        val lk = anchors[Anchor.L_KNEE]
        val rk = anchors[Anchor.R_KNEE]
        strokePaint.strokeWidth = 2f * density
        if (lk != null) canvas.drawLine(lh.x, lh.y, lk.x, lk.y, strokePaint)
        if (rk != null) canvas.drawLine(rh.x, rh.y, rk.x, rk.y, strokePaint)
    }

    private fun drawSpine(canvas: Canvas, anchors: Map<Anchor, PointF>, alpha: Float) {
        val order = listOf(
            Anchor.CROWN, Anchor.AJNA, Anchor.THROAT, Anchor.HEART,
            Anchor.SOLAR, Anchor.SACRAL, Anchor.ROOT
        )
        val path = Path()
        var started = false
        for (key in order) {
            val p = anchors[key] ?: continue
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else {
                path.lineTo(p.x, p.y)
            }
        }
        if (!started) return
        strokePaint.color = withAlpha(Color.rgb(255, 236, 180), (150 * alpha).toInt())
        strokePaint.strokeWidth = 3f * density
        canvas.drawPath(path, strokePaint)
    }

    private fun drawChakras(canvas: Canvas, anchors: Map<Anchor, PointF>, bodyRx: Float, alpha: Float) {
        val base = (bodyRx * 0.11f).coerceIn(14f * density, 34f * density)
        CHAKRAS.forEachIndexed { index, spec ->
            val point = anchors[spec.anchor] ?: return@forEachIndexed
            val pulse = 0.9f + 0.1f * sin(phase * 2.2f + index)
            val radius = base * spec.scale * pulse * (0.82f + brightness * 0.35f)
            drawChakra(canvas, point, radius, spec, index, alpha)
            drawChakraLabel(canvas, point, radius, spec.name, alpha)
        }
    }

    private fun drawChakra(
        canvas: Canvas,
        point: PointF,
        radius: Float,
        spec: ChakraSpec,
        index: Int,
        alpha: Float
    ) {
        val glowAlpha = (120 * alpha).toInt().coerceIn(0, 255)
        fillPaint.shader = RadialGradient(
            point.x, point.y, radius * 2.8f,
            withAlpha(spec.color, glowAlpha),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        fillPaint.style = Paint.Style.FILL
        canvas.drawCircle(point.x, point.y, radius * 2.8f, fillPaint)
        fillPaint.shader = null

        canvas.save()
        canvas.translate(point.x, point.y)
        canvas.rotate((phase * spec.spin * 28f) + index * 12f)
        fillPaint.color = withAlpha(spec.color, (200 * alpha).toInt().coerceIn(0, 255))
        val petals = spec.petals
        for (i in 0 until petals) {
            canvas.save()
            canvas.rotate(i * 360f / petals)
            canvas.drawOval(
                -radius * 0.2f,
                -radius * 1.12f,
                radius * 0.2f,
                -radius * 0.28f,
                fillPaint
            )
            canvas.restore()
        }
        canvas.restore()

        fillPaint.color = withAlpha(spec.color, (230 * alpha).toInt().coerceIn(0, 255))
        canvas.drawCircle(point.x, point.y, radius * 0.48f, fillPaint)
        fillPaint.color = withAlpha(Color.WHITE, (235 * alpha).toInt().coerceIn(0, 255))
        canvas.drawCircle(point.x, point.y, radius * 0.16f, fillPaint)
    }

    private fun drawChakraLabel(canvas: Canvas, point: PointF, radius: Float, name: String, alpha: Float) {
        textPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        val widthText = textPaint.measureText(name)
        val gap = radius + 8f * density
        val preferRight = point.x < width * 0.58f
        var x = if (preferRight) point.x + gap else point.x - gap - widthText
        x = x.coerceIn(6f * density, width - widthText - 6f * density)
        val y = point.y + textPaint.textSize * 0.35f
        canvas.drawText(name, x, y, textPaint)
        textPaint.alpha = 255
    }

    private fun drawHint(canvas: Canvas) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 15f * density
        canvas.drawText("Наведите камеру на человека", width / 2f, height - 92f * density, textPaint)
        textPaint.textSize = 11f * density
        textPaint.textAlign = Paint.Align.LEFT
    }

    private fun drawLegend(canvas: Canvas) {
        val pad = 10f * density
        val rowH = 16f * density
        val top = height - pad - rowH * 2f - 8f * density
        fillPaint.shader = null
        fillPaint.style = Paint.Style.FILL
        fillPaint.color = Color.argb(if (fade > 0.2f) 130 else 150, 0, 0, 0)
        canvas.drawRoundRect(
            pad, top - 6f * density, width - pad, height - 6f * density,
            12f * density, 12f * density, fillPaint
        )

        legendPaint.alpha = 230
        canvas.drawText(
            "Тела: духовное · астральное · ментальное · эмоц. · эфирное",
            pad + 8f * density,
            top + rowH * 0.55f,
            legendPaint
        )

        var x = pad + 8f * density
        val y = top + rowH * 1.55f
        CHAKRAS.forEach { spec ->
            fillPaint.color = spec.color
            canvas.drawCircle(x + 4f * density, y - 3f * density, 4f * density, fillPaint)
            canvas.drawText(spec.short, x + 12f * density, y, legendPaint)
            x += legendPaint.measureText(spec.short) + 22f * density
        }
    }

    private fun organicPath(
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        amp: Float,
        phaseShift: Float,
        harmonic: Float
    ): Path {
        val path = Path()
        val steps = 72
        for (i in 0..steps) {
            val t = i / steps.toFloat() * (PI * 2.0).toFloat()
            val warp = 1f +
                sin(t * harmonic + phaseShift) * amp +
                sin(t * (harmonic + 2f) - phaseShift * 0.65f) * amp * 0.45f
            val x = cx + cos(t) * rx * warp
            val y = cy + sin(t) * ry * warp
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun pointBetween(a: PointF, b: PointF, t: Float) =
        PointF(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

    private fun dist(a: PointF, b: PointF): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return kotlin.math.hypot(dx, dy)
    }

    private fun withAlpha(color: Int, alpha: Int) =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun lerpHue(from: Float, to: Float, t: Float): Float {
        var delta = (to - from) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return (from + delta * t + 360f) % 360f
    }

    private data class Layer(
        val rx: Float,
        val ry: Float,
        val color: Int,
        val fillAlpha: Int,
        val strokeAlpha: Int,
        val strokeDp: Float,
        val amp: Float,
        val harmonic: Float,
        val speed: Float,
        val phase: Float,
        val followsFrame: Boolean
    )

    private data class ChakraSpec(
        val anchor: Anchor,
        val name: String,
        val short: String,
        val color: Int,
        val petals: Int,
        val scale: Float,
        val spin: Float
    )

    companion object {
        private val LAYERS = listOf(
            Layer(2.25f, 1.72f, Color.rgb(214, 186, 255), 42, 150, 5.5f, 0.035f, 3f, 0.65f, 0.4f, false),
            Layer(1.86f, 1.46f, Color.rgb(255, 140, 196), 36, 160, 4.2f, 0.055f, 4f, 0.9f, 1.1f, false),
            Layer(1.55f, 1.26f, Color.rgb(255, 214, 90), 34, 180, 3.4f, 0.03f, 5f, 1.05f, 2.0f, false),
            Layer(1.28f, 1.12f, Color.rgb(120, 210, 255), 48, 200, 3f, 0.07f, 3f, 1.25f, 0.2f, true),
            Layer(1.06f, 1.03f, Color.rgb(186, 240, 255), 30, 210, 2.4f, 0.02f, 6f, 1.5f, 1.6f, false)
        )

        private val CHAKRAS = listOf(
            ChakraSpec(Anchor.ROOT, "корень", "корень", Color.rgb(198, 40, 40), 4, 1f, 0.35f),
            ChakraSpec(Anchor.SACRAL, "сакральная", "сакр.", Color.rgb(239, 108, 0), 6, 0.96f, -0.45f),
            ChakraSpec(Anchor.SOLAR, "солнечное", "солн.", Color.rgb(249, 168, 37), 10, 0.94f, 0.55f),
            ChakraSpec(Anchor.HEART, "сердце", "сердце", Color.rgb(46, 160, 90), 12, 1.08f, -0.4f),
            ChakraSpec(Anchor.THROAT, "горло", "горло", Color.rgb(2, 136, 209), 16, 0.86f, 0.7f),
            ChakraSpec(Anchor.AJNA, "аджна", "аджна", Color.rgb(92, 107, 192), 2, 0.8f, -0.8f),
            ChakraSpec(Anchor.CROWN, "корона", "корона", Color.rgb(171, 71, 188), 24, 0.9f, 0.25f)
        )

        fun hueName(hue: Float): String = when (hue) {
            in 0f..18f, in 345f..360f -> "алое"
            in 18f..45f -> "оранжевое"
            in 45f..70f -> "золотое"
            in 70f..150f -> "зелёное"
            in 150f..195f -> "бирюзовое"
            in 195f..250f -> "синее"
            in 250f..295f -> "фиолетовое"
            else -> "розовое"
        }
    }
}
