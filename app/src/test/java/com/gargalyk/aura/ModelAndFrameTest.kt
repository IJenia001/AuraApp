package com.gargalyk.aura

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class ModelAndFrameTest {
    @Test
    fun classicSchemeKeepsSevenBodyCenters() {
        val centers = ChakraSystems.classic7
        assertEquals(7, centers.size)
        assertTrue(centers.all { it.bodyAnchor != null })
        assertEquals(Anchor.ROOT, centers.first().bodyAnchor)
        assertEquals(Anchor.CROWN, centers.last().bodyAnchor)
    }

    @Test
    fun authorSchemeIsZeroThroughTwentyOneWithoutBodyMap() {
        val centers = ChakraSystems.gargalyk0to21
        assertEquals((0..21).toList(), centers.map { it.id })
        assertTrue(centers.all { it.bodyAnchor == null })
        assertEquals("Карма", ChakraSystems.find(ChakraScheme.GARGALYK_0_21, 21)?.name)
        assertNull(ChakraSystems.find(ChakraScheme.GARGALYK_0_21, 22))
    }

    @Test
    fun lumaAverageIgnoresRowPadding() {
        val width = 4
        val height = 2
        val rowStride = 8
        val bytes = ByteArray(rowStride * height) { 255.toByte() }
        for (y in 0 until height) {
            for (x in 0 until width) {
                bytes[y * rowStride + x] = 10.toByte()
            }
        }
        val average = YuvSampler.average(bytes, width, height, rowStride, pixelStride = 1, step = 1)
        assertEquals(10f, average, 0.01f)
        val signals = YuvSampler.fromBuffers(
            width, height,
            ByteBuffer.wrap(bytes), rowStride, 1,
            ByteBuffer.wrap(ByteArray(4) { 128.toByte() }), 2, 1,
            ByteBuffer.wrap(ByteArray(4) { 128.toByte() }), 2, 1,
            previousBrightness = 0f
        )
        assertEquals(10f / 255f, signals.brightness, 0.01f)
    }
}
