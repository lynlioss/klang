package app.lynli.klang.playback

import androidx.media3.common.PlaybackException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Retry only source/network failures, bounded per song and reset after stable playback. */
internal class SourcePlaybackRecovery {
    private var identity: String? = null
    private var attempts = 0
    private var retriedCache = false
    fun song(id: String?) { if (identity != id) { identity = id; attempts = 0; retriedCache = false } }

    fun discardBadCache(id: String?, playing: Boolean, errorCode: Int): Boolean {
        song(id)
        if (!playing || retriedCache || id?.startsWith("klang-source:") != true ||
            errorCode !in setOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)) return false
        retriedCache = true
        return true
    }
    fun stable() { attempts = 0 }
    fun retry(id: String?, playWhenReady: Boolean, errorCode: Int): Long? {
        song(id)
        if (id?.startsWith("klang-source:") != true || !playWhenReady || attempts >= 2 ||
            errorCode !in setOf(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED)) return null
        return if (++attempts == 1) 300L else 1_000L
    }
}


/** The user sees an error after recovery stops, while a retry is free to keep buffering. */
internal object SourcePlaybackNotices {
    private val mutableFailures = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 4)
    val failures = mutableFailures.asSharedFlow()
    fun emit(id: String, message: String) {
        mutableFailures.tryEmit(id to message)
    }
}
