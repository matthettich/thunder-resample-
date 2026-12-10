package xyz.matthettich.resample.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class RetroBufferTest {
    @Test
    fun emptyBufferYieldsNothing() {
        val rb = RetroBuffer(16, 2)
        val out = FloatArray(32)
        assertEquals(0, rb.availableFrames())
        assertEquals(0, rb.copyLast(16, out))
    }

    @Test
    fun copiesWhatExistsBeforeFull() {
        val rb = RetroBuffer(8, 1)
        rb.write(floatArrayOf(1f, 2f, 3f), 0, 3)
        val out = FloatArray(8)
        assertEquals(3, rb.copyLast(8, out))
        assertArrayEquals(floatArrayOf(1f, 2f, 3f), out.copyOf(3), 0f)
    }

    @Test
    fun copiesOnlyTheLastFrames() {
        val rb = RetroBuffer(8, 1)
        rb.write(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f), 0, 6)
        val out = FloatArray(8)
        assertEquals(2, rb.copyLast(2, out))
        assertArrayEquals(floatArrayOf(5f, 6f), out.copyOf(2), 0f)
    }

    @Test
    fun wrapsAndKeepsOrder() {
        val rb = RetroBuffer(4, 1)
        rb.write(floatArrayOf(1f, 2f, 3f), 0, 3)
        rb.write(floatArrayOf(4f, 5f, 6f), 0, 3)
        assertEquals(4, rb.availableFrames())
        val out = FloatArray(4)
        assertEquals(4, rb.copyLast(4, out))
        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f), out, 0f)
    }

    @Test
    fun blockBiggerThanWindowKeepsTail() {
        val rb = RetroBuffer(4, 1)
        rb.write(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f), 0, 7)
        val out = FloatArray(4)
        assertEquals(4, rb.copyLast(4, out))
        assertArrayEquals(floatArrayOf(4f, 5f, 6f, 7f), out, 0f)
    }

    @Test
    fun stereoStaysInterleaved() {
        val rb = RetroBuffer(2, 2)
        // Two frames: L=0.1 R=-0.1, then L=0.2 R=-0.2
        rb.write(floatArrayOf(0.1f, -0.1f, 0.2f, -0.2f), 0, 4)
        val out = FloatArray(4)
        assertEquals(4, rb.copyLast(2, out))
        assertArrayEquals(floatArrayOf(0.1f, -0.1f, 0.2f, -0.2f), out, 0f)
    }

    @Test
    fun grabsAcrossABlockBoundary() {
        val rb = RetroBuffer(6, 1)
        rb.write(floatArrayOf(1f, 2f, 3f, 4f), 0, 4)
        rb.write(floatArrayOf(5f, 6f, 7f, 8f), 0, 4)
        val out = FloatArray(6)
        assertEquals(6, rb.copyLast(6, out))
        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f, 7f, 8f), out, 0f)
    }

    @Test
    fun partialBlocksAndOffsets() {
        val rb = RetroBuffer(8, 2)
        val src = floatArrayOf(9f, 9f, 1f, -1f, 2f, -2f, 9f, 9f)
        rb.write(src, 2, 4)
        val out = FloatArray(4)
        assertEquals(4, rb.copyLast(2, out))
        assertArrayEquals(floatArrayOf(1f, -1f, 2f, -2f), out, 0f)
    }

    @Test
    fun ignoresOddsAndEndsSamples() {
        val rb = RetroBuffer(8, 2)
        rb.write(floatArrayOf(1f, 2f, 3f), 0, 3) // 1.5 frames: only the full frame counts
        assertEquals(1, rb.availableFrames())
    }
}
