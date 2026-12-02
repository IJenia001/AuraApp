package com.gargalyk.aura

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.atan2

/** Свет и оттенок кадра. Это свойства изображения, не состояние ауры. */
data class FrameSignals(
    val brightness: Float,
    val hue: Float,
    val lightChange: Float
)

/**
 * Среднее по плоскости YUV с учётом rowStride и pixelStride,
 * чтобы дополнение строки камеры не попадало в яркость и цвет.
 */
object YuvSampler {
    fun read(width: Int, height: Int, planes: List<PlaneView>, previousBrightness: Float): FrameSignals {
        val luma = planes[0]
        val brightness = average(
            luma.bytes, width, height, luma.rowStride, luma.pixelStride, step = 8
        ) / 255f
        val chromaW = (width / 2).coerceAtLeast(1)
        val chromaH = (height / 2).coerceAtLeast(1)
        val u = average(planes[1].bytes, chromaW, chromaH, planes[1].rowStride, planes[1].pixelStride, step = 4) - 128f
        val v = average(planes[2].bytes, chromaW, chromaH, planes[2].rowStride, planes[2].pixelStride, step = 4) - 128f
        val hue = ((Math.toDegrees(atan2(v.toDouble(), u.toDouble())) + 360.0) % 360.0).toFloat()
        val lightChange = abs(brightness - previousBrightness).coerceIn(0f, 1f)
        return FrameSignals(
            brightness = brightness.coerceIn(0f, 1f),
            hue = hue,
            lightChange = lightChange
        )
    }

    fun fromBuffers(
        width: Int,
        height: Int,
        y: ByteBuffer, yRow: Int, yPixel: Int,
        u: ByteBuffer, uRow: Int, uPixel: Int,
        v: ByteBuffer, vRow: Int, vPixel: Int,
        previousBrightness: Float
    ): FrameSignals = read(
        width,
        height,
        listOf(
            PlaneView(copy(y), yRow, yPixel),
            PlaneView(copy(u), uRow, uPixel),
            PlaneView(copy(v), vRow, vPixel)
        ),
        previousBrightness
    )

    fun average(data: ByteArray, width: Int, height: Int, rowStride: Int, pixelStride: Int, step: Int): Float {
        if (width <= 0 || height <= 0 || data.isEmpty()) return 0f
        val px = pixelStride.coerceAtLeast(1)
        val row = rowStride.coerceAtLeast(width * px)
        val jump = step.coerceAtLeast(1)
        var sum = 0L
        var count = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val index = y * row + x * px
                if (index >= data.size) return if (count == 0) 0f else sum / count.toFloat()
                sum += data[index].toInt() and 0xFF
                count++
                x += jump
            }
            y += jump
        }
        return if (count == 0) 0f else sum / count.toFloat()
    }

    private fun copy(buffer: ByteBuffer): ByteArray {
        val duplicate = buffer.duplicate()
        duplicate.rewind()
        val data = ByteArray(duplicate.remaining())
        duplicate.get(data)
        return data
    }
}

data class PlaneView(
    val bytes: ByteArray,
    val rowStride: Int,
    val pixelStride: Int
)
