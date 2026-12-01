package app.lynli.klang.playback

import java.io.EOFException
import java.io.IOException

internal class SourceRangeInterrupted(cause: IOException) : IOException("The audio stream was interrupted.", cause)

/** Retry a broken HTTP body at the first unread byte without feeding a gap to the decoder or cache. */
internal class SourceRangeReader(private val length: Long, private val resume: Boolean) {
    private var consumed = 0L
    private var retried = false

    fun read(requested: Int, read: (Int) -> Int, reopen: (Long, IOException) -> Unit): Int {
        if (requested == 0) return 0
        val remaining = if (length < 0) requested else minOf(requested.toLong(), length - consumed).toInt()
        if (remaining == 0) return -1
        while (true) {
            val failure = try {
                val count = read(remaining)
                if (count >= 0) consumed += count
                if (count != -1 || length < 0) return count
                EOFException("The audio response ended before its advertised length.")
            } catch (error: IOException) {
                error
            }
            if (Thread.currentThread().isInterrupted) throw failure
            if (!resume || retried) throw SourceRangeInterrupted(failure)
            retried = true
            try { reopen(consumed, failure) }
            catch (error: SourceEncodingChanged) { throw error }
            catch (error: IOException) { throw SourceRangeInterrupted(error) }
        }
    }
}

private val contentRange = Regex("bytes (?:([0-9]+)-[0-9]+|\\*)/([0-9]+)", RegexOption.IGNORE_CASE)

/** A partial HTTP response can advertise a short chunk of a much longer file. Keep the full extent. */
internal fun sourceRangeLength(position: Long, requested: Long, opened: Long, headers: Map<String, List<String>>): Long {
    fun header(name: String) = headers.entries.firstOrNull { name.equals(it.key, ignoreCase = true) }?.value?.firstOrNull()
    val range = header("Content-Range")?.let(contentRange::matchEntire)
    val rangeStart = range?.groups?.get(1)?.value?.toLongOrNull()
    if (rangeStart != null && rangeStart != position) throw IOException("The audio server returned the wrong byte range.")
    val documentLength = range?.groups?.get(2)?.value?.toLongOrNull() ?: if (range == null &&
        header("Content-Range") == null && header("Content-Encoding")?.equals("gzip", true) != true) {
        header("Content-Length")?.toLongOrNull()
    } else null
    val available = documentLength?.let { (it - position).coerceAtLeast(0) } ?: opened
    return when {
        requested < 0 -> available
        available < 0 -> requested
        else -> minOf(requested, available)
    }
}
