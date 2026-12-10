package xyz.matthettich.resample.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageTest {

    @Test
    fun aMinuteOfStereoIsAbout22Mb() {
        val perMinute = Storage.bytesPerMinute()
        assertEquals(23_040_000L, perMinute)
        assertEquals("22.0 MB", Storage.size(perMinute))
    }

    @Test
    fun minutesAvailableCountsWholeMinutes() {
        val perMinute = Storage.bytesPerMinute()
        assertEquals(10L, Storage.minutesAvailable(perMinute * 10))
        assertEquals(9L, Storage.minutesAvailable(perMinute * 10 - 1))
        assertEquals(0L, Storage.minutesAvailable(0))
    }

    @Test
    fun minutesAvailableIsZeroForABadFormat() {
        assertEquals(0L, Storage.minutesAvailable(Storage.MB, sampleRate = 0))
    }

    @Test
    fun sizeUsesReadableUnits() {
        assertEquals("0 B", Storage.size(0))
        assertEquals("999 B", Storage.size(999))
        assertEquals("2 kB", Storage.size(2048))
        assertEquals("1.0 MB", Storage.size(Storage.MB))
        assertEquals("2.00 GB", Storage.size(2 * 1024 * Storage.MB))
    }

    @Test
    fun sizeClampsNegative() {
        assertEquals("0 B", Storage.size(-1))
    }

    @Test
    fun refusalBlocksUnderTheReserve() {
        val message = Storage.refusal(Storage.MIN_FREE_BYTES - 1)
        assertNotNull(message)
        assertEquals(
            "Only 200.0 MB free. Recording needs at least 200.0 MB free; delete some takes and try again.",
            message,
        )
    }

    @Test
    fun refusalAllowsExactlyTheReserve() {
        assertNull(Storage.refusal(Storage.MIN_FREE_BYTES))
        assertNull(Storage.refusal(Storage.MIN_FREE_BYTES * 4))
    }

    @Test
    fun refusalMessageGivesTheFreeSpace() {
        val message = Storage.refusal(Storage.MB) ?: ""
        assertTrue(message, message.contains("1.0 MB free"))
    }
}
