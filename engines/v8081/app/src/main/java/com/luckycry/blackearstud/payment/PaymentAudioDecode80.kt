package com.luckycry.blackearstud.payment

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Import-only platform decoding, NOT a SILK codec or a sender. No URI/network reopening,
 * temporary source file, bundled SO, alternate decoder retries or guessed duration.
 * Actual decoder availability/quality and vendor behavior require device validation.
 */
internal object PaymentAudioDecode80 {
    private const val MAX_BYTES = 25 * 1024 * 1024
    private const val MAX_PCM_BYTES = 48_000 * 2 * 2 * 60
    private const val MAX_BUFFER_BYTES = 1_048_576
    private const val MAX_US = 60_000_000L
    private const val PTS_TOLERANCE_US = 100_000L
    private const val TIMEOUT_US = 10_000L
    private const val DEADLINE_MS = 30_000L
    private const val MAX_CYCLES = 40_000
    private val mimeTypes = setOf("audio/mpeg", "audio/mp4a-latm", "audio/vorbis", "audio/opus", "audio/flac")
    data class Decoded(val pcm16: ByteArray, val sampleRate: Int, val channels: Int, val durationMillis: Int)
    private data class PcmFormat(val rate: Int, val channels: Int)

    /** SDK28+ is required for bounded complete access-unit reads via sampleSize. The module's
     * minSdk26 is unchanged: AMR/WAV imports remain usable there, compressed imports reject.
     * Software deadline only; it cannot force-interrupt blocked vendor synchronous native calls.
     */
    fun decode(bytes: ByteArray, isCurrent: () -> Boolean): Decoded? = runCatching {
        check(Looper.myLooper() !== Looper.getMainLooper()) { "Audio decode requires IO" }
        require(Build.VERSION.SDK_INT >= 28) { "Compressed import requires Android28+" }
        require(bytes.size in 1..MAX_BYTES)
        val startedAt = SystemClock.elapsedRealtime()
        fun current() {
            check(!Thread.currentThread().isInterrupted && isCurrent()) { "Audio decode cancelled" }
            check(SystemClock.elapsedRealtime() - startedAt in 0L until DEADLINE_MS) { "Audio decode timed out" }
        }
        current()
        val source = ByteArraySource(bytes)
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var started = false
        var primary: Throwable? = null
        try {
            val reader = MediaExtractor().also { extractor = it }
            reader.setDataSource(source); current()
            require(reader.trackCount == 1) { "Only one audio track is supported" }
            require(reader.psshInfo.isNullOrEmpty()) { "Protected media is unsupported" }
            val inputFormat = reader.getTrackFormat(0)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            require(mime in mimeTypes) { "Unsupported compressed audio track" }
            if (inputFormat.containsKey(MediaFormat.KEY_DURATION))
                require(inputFormat.getLong(MediaFormat.KEY_DURATION) in 1L..MAX_US) { "Track exceeds60s" }
            // Preserve all actual CSD/profile metadata; request16bit but verify actual output.
            inputFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            reader.selectTrack(0)
            val decoder = MediaCodec.createDecoderByType(mime).also { codec = it }
            current(); decoder.configure(inputFormat, null, null, 0); current()
            decoder.start(); started = true; current()
            val output = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputEos = false; var outputEos = false
            var format: PcmFormat? = null
            var cycles = 0; var formatEvents = 0; var samples = 0
            var inputStart = -1L; var lastInput = -1L; var outputStart = -1L; var lastOutput = -1L
            fun outputFormat(): PcmFormat {
                val raw = decoder.outputFormat
                require(raw.getString(MediaFormat.KEY_MIME) == "audio/raw")
                val rate = raw.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val channels = raw.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                require(rate in 8_000..48_000 && channels in 1..2)
                // Android raw audio defaults to signed16bit when this optional field is absent.
                if (raw.containsKey(MediaFormat.KEY_PCM_ENCODING))
                    require(raw.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                val next = PcmFormat(rate, channels)
                if (output.size() > 0) require(next == format) { "PCM format changed after output" }
                return next
            }
            while (!outputEos) {
                current(); check(++cycles <= MAX_CYCLES) { "Decoder exceeded progress bound" }
                if (!inputEos) {
                    val index = decoder.dequeueInputBuffer(TIMEOUT_US); current()
                    if (index >= 0) {
                        val input = decoder.getInputBuffer(index) ?: error("Missing decoder input")
                        require(input.capacity() in 1..MAX_BUFFER_BYTES)
                        input.clear()
                        val size = reader.sampleSize
                        if (size < 0L) {
                            decoder.queueInputBuffer(index, 0, 0, lastInput.coerceAtLeast(0L), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEos = true
                        } else {
                            require(reader.sampleTrackIndex == 0 && ++samples <= 40_000)
                            require(size in 1L..MAX_BUFFER_BYTES.toLong() && size <= input.remaining().toLong())
                            // Extractor flag2/4 mean encrypted/partial, NOT codec config/EOS.
                            require(reader.sampleFlags in 0..MediaExtractor.SAMPLE_FLAG_SYNC)
                            val pts = reader.sampleTime
                            require(pts >= 0L && (lastInput < 0L || pts >= lastInput))
                            if (inputStart < 0L) inputStart = pts
                            require(pts - inputStart <= MAX_US)
                            val sample = ByteArray(size.toInt())
                            require(reader.readSampleData(ByteBuffer.wrap(sample), 0) == size.toInt()) { "Partial compressed sample read" }
                            current(); input.put(sample)
                            decoder.queueInputBuffer(index, 0, sample.size, pts, 0)
                            lastInput = pts
                            reader.advance(); current()
                        }
                    } else check(index == MediaCodec.INFO_TRY_AGAIN_LATER)
                }
                val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                // A dequeued output buffer must always be released, including cancellation.
                if (index >= 0) {
                    var failure: Throwable? = null
                    try {
                        current()
                        if (format == null) format = outputFormat()
                        val pcm = checkNotNull(format)
                        require(info.offset >= 0 && info.size in 0..MAX_BUFFER_BYTES)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                            require(info.size % (pcm.channels * 2) == 0)
                            require(output.size().toLong() + info.size <= MAX_PCM_BYTES)
                            val framesBefore = output.size().toLong() / (pcm.channels * 2)
                            val framesAfter = framesBefore + info.size / (pcm.channels * 2)
                            require(framesAfter <= pcm.rate.toLong() * 60L)
                            val pts = info.presentationTimeUs
                            require(pts >= 0L && (lastOutput < 0L || pts >= lastOutput))
                            lastOutput = pts
                            if (outputStart < 0L) outputStart = pts
                            val expected = framesBefore * 1_000_000L / pcm.rate
                            val relative = pts - outputStart
                            require(relative >= 0L && kotlin.math.abs(relative - expected) <= PTS_TOLERANCE_US) { "Discontinuous decoded timestamps" }
                            require(relative + info.size.toLong() / (pcm.channels * 2) * 1_000_000L / pcm.rate <= MAX_US)
                            val buffer = decoder.getOutputBuffer(index) ?: error("Missing decoder output")
                            require(buffer.capacity() <= MAX_BUFFER_BYTES && info.offset.toLong() + info.size <= buffer.capacity())
                            val chunk = ByteArray(info.size)
                            buffer.duplicate().apply { clear(); position(info.offset); limit(info.offset + info.size) }.get(chunk)
                            current(); output.write(chunk)
                        }
                        outputEos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    } catch (error: Throwable) { failure = error; throw error }
                    finally {
                        try { decoder.releaseOutputBuffer(index, false) }
                        catch (error: Throwable) { if (failure != null) failure.addSuppressed(error) else throw error }
                    }
                } else {
                    current()
                    when (index) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { require(++formatEvents <= 8); format = outputFormat() }
                        MediaCodec.INFO_TRY_AGAIN_LATER, MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                        else -> error("Unexpected decoder output status")
                    }
                }
            }
            current(); require(inputEos && samples > 0 && outputEos && output.size() > 0)
            val pcm = checkNotNull(format)
            val bytesOut = output.toByteArray()
            val frames = bytesOut.size.toLong() / (pcm.channels * 2)
            val pcmDurationUs = frames * 1_000_000L / pcm.rate
            // Independently bounded input/output timelines can still disagree: a sparse input
            // must not silently become a much shorter contiguous voice. Refuse, never pad or
            // truncate. This is only a conservative lower-bound check: the last compressed
            // access unit's own duration and sub-tolerance loss are not independently proven.
            require(lastInput - inputStart <= pcmDurationUs + PTS_TOLERANCE_US) { "Input timeline exceeds decoded PCM duration" }
            val duration = ((frames * 1000L + pcm.rate - 1L) / pcm.rate).toInt()
            require(duration in 1..60_000)
            Decoded(bytesOut, pcm.rate, pcm.channels, duration)
        } catch (error: Throwable) { primary = error; throw error }
        finally {
            var cleanup: Throwable? = null
            fun clean(action: () -> Unit) {
                try { action() } catch (error: Throwable) {
                    val previous = cleanup
                    if (previous == null) cleanup = error else previous.addSuppressed(error)
                }
            }
            if (started) clean { codec?.stop() }
            clean { codec?.release() }; clean { extractor?.release() }; clean { source.close() }
            val error = cleanup
            if (error != null) { val original = primary; if (original != null) original.addSuppressed(error) else throw error }
        }
    }.getOrNull()

    private class ByteArraySource(private val data: ByteArray) : MediaDataSource() {
        private var closed = false
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            check(!closed)
            require(position >= 0L && offset >= 0 && size >= 0 && offset.toLong() + size <= buffer.size)
            if (size == 0) return 0
            if (position >= data.size.toLong()) return -1
            val count = minOf(size.toLong(), data.size.toLong() - position).toInt()
            data.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
            return count
        }
        override fun getSize(): Long { check(!closed); return data.size.toLong() }
        override fun close() { closed = true }
    }
}
