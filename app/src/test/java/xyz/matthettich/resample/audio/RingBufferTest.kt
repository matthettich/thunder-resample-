package xyz.matthettich.resample.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class RingBufferTest {
    @Test
    fun capacityRoundsUpToPowerOfTwo() {
        assertEquals(8, RingBuffer(5).capacity)
        assertEquals(8, RingBuffer(8).capacity)
        assertEquals(16, RingBuffer(9).capacity)
    }

    @Test
    fun wrapsAround() {
        val rb = RingBuffer(8)
        val out = FloatArray(8)
        assertEquals(6, rb.write(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f), 0, 6))
        assertEquals(4, rb.read(out, 0, 4))
        assertEquals(6, rb.write(floatArrayOf(7f, 8f, 9f, 10f, 11f, 12f), 0, 6))
        assertEquals(8, rb.available())
        assertEquals(8, rb.read(out, 0, 8))
        assertArrayEquals(floatArrayOf(5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f), out, 0f)
    }

    @Test
    fun dropsWhatDoesNotFit() {
        val rb = RingBuffer(4)
        assertEquals(4, rb.write(FloatArray(6) { it.toFloat() }, 0, 6))
        assertEquals(0, rb.write(floatArrayOf(9f), 0, 1))
        assertEquals(0, rb.free())
    }

    @Test
    fun producerConsumerKeepOrder() {
        val rb = RingBuffer(1024)
        val total = 2_000_000
        val producer = Thread {
            val block = FloatArray(97)
            var next = 0
            while (next < total) {
                val n = minOf(block.size, total - next)
                for (i in 0 until n) block[i] = (next + i).toFloat()
                var done = 0
                while (done < n) done += rb.write(block, done, n - done)
                next += n
            }
        }
        producer.start()
        val buf = FloatArray(61)
        var expected = 0
        while (expected < total) {
            val n = rb.read(buf, 0, buf.size)
            for (i in 0 until n) {
                // Float holds integers exactly up to 2^24, which covers total.
                assertEquals(expected.toFloat(), buf[i], 0f)
                expected++
            }
        }
        producer.join()
    }
}
