package com.mochyy.mochymusic.playback.audio

import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicLong

/**
 * A bounded, non-blocking copy of the final PCM output for MochyCast.
 *
 * The audio render thread only copies bytes into a small queue. Encoding and
 * network I/O must happen on a separate worker that polls [poll].
 */
object MochyCastPcmTap {
    private const val MAX_QUEUED_BUFFERS = 6
    private val buffers = ArrayBlockingQueue<ByteArray>(MAX_QUEUED_BUFFERS)
    private val dropped = AtomicLong(0)

    @Volatile
    var enabled: Boolean = false

    /** Called from the audio render thread. Never waits for a consumer. */
    fun offer(source: ByteBuffer) {
        if (!enabled || !source.hasRemaining()) return

        val view = source.duplicate()
        val copy = ByteArray(view.remaining())
        view.get(copy)

        if (!buffers.offer(copy)) {
            // Prefer the newest audio over stale audio when the consumer falls behind.
            val discarded = buffers.poll()
            if (discarded != null) dropped.incrementAndGet()
            if (!buffers.offer(copy)) dropped.incrementAndGet()
        }
    }

    /** Returns the next owned PCM buffer, or null when no audio is queued. */
    fun poll(): ByteArray? = buffers.poll()

    /** Number of PCM buffers discarded because the consumer could not keep up. */
    fun droppedBufferCount(): Long = dropped.get()

    /** Clear queued audio when streaming stops or restarts. */
    fun clear() {
        buffers.clear()
        dropped.set(0)
    }
}
