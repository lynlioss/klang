package app.lynli.klang.playback

import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.*
import org.junit.Test

class SourceRangeReaderTest {
    @Test fun truncatedResponseResumesAtTheFirstMissingByte() {
        val reader = SourceRangeReader(12, resume = true)
        assertEquals(5, reader.read(5, { 5 }) { _, _ -> fail("Unexpected reopen") })
        var closedEarly = true
        assertEquals(7, reader.read(16, { if (closedEarly) -1 else it }) { offset, error ->
            assertEquals(5L, offset)
            assertTrue(error is EOFException)
            closedEarly = false
        })
        assertEquals(-1, reader.read(16, { error("Read beyond the range") }) { _, _ -> fail("Unexpected reopen") })
    }

    @Test fun aSecondInterruptionEscalatesInsteadOfLooping() {
        val reader = SourceRangeReader(100, resume = true)
        var reopens = 0
        assertThrows(SourceRangeInterrupted::class.java) {
            reader.read(10, { throw SocketTimeoutException() }) { _, _ -> reopens++ }
        }
        assertEquals(1, reopens)
    }

    @Test fun aBrokenSpeculativeReadCannotStartAnotherNetworkRequest() {
        val reader = SourceRangeReader(100, resume = false)
        assertThrows(SourceRangeInterrupted::class.java) {
            reader.read(5, { -1 }) { _, _ -> fail("Speculation should yield") }
        }
    }

    @Test fun aNewEncodingCannotBeAppendedDuringRecovery() {
        val reader = SourceRangeReader(100, resume = true)
        assertThrows(SourceEncodingChanged::class.java) {
            reader.read(10, { -1 }) { _, _ -> throw SourceEncodingChanged() }
        }
    }

    @Test fun aShortRangeDoesNotBecomeTheLengthOfTheSong() {
        val headers = mapOf("content-range" to listOf("bytes 25-39/100"), "Content-Length" to listOf("15"))
        assertEquals(75L, sourceRangeLength(25, -1, 15, headers))
        assertEquals(30L, sourceRangeLength(25, 30, 30, headers))
        assertThrows(IOException::class.java) { sourceRangeLength(26, -1, 15, headers) }
        assertEquals(100L, sourceRangeLength(0, 192, 192, mapOf("Content-Length" to listOf("100"))))
        assertEquals(0L, sourceRangeLength(100, -1, 0, mapOf("Content-Range" to listOf("bytes */100"))))
    }
}
