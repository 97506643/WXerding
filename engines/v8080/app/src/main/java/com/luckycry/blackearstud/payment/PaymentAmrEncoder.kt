package com.luckycry.blackearstud.payment

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Looper
import android.os.SystemClock
import java.io.ByteArrayOutputStream

/** Bounded platform PCM16/8kHz/mono -> AMR-NB import conversion, not a SILK codec.
 * The caller supplies whole padded20ms PCM frames and performs document/account ownership checks.
 * No native-library fallback or guessed vendor framing/duration is accepted.
 * Device codec availability and behavior require device validation; this code is not such a test.
 */
internal object PaymentAmrEncoder {
    private const val PCM_FRAME_BYTES = 320 // 160 mono PCM16 samples,20ms at8kHz.
    private const val FRAME_US = 20_000L
    private const val TIMEOUT_US = 10_000L
    private const val DEADLINE_MS = 30_000L
    private const val MAX_CODEC_BUFFER_BYTES = 1_048_576
    private const val MAX_OUTPUT_CHUNK_BYTES = 65_536
    private const val MAX_CYCLES = 20_000
    private val header = "#!AMR\n".toByteArray(Charsets.US_ASCII)

    /** Throws on cancellation, unsupported codec/framing, timeout or nonexact encoded duration.
     * No Android codec is instantiated on the main thread. Returned bytes are AMR storage format.
     */
    fun encode(pcm8kMono16: ByteArray, isCurrent: () -> Boolean): ByteArray {
        check(Looper.myLooper() !== Looper.getMainLooper()) { "Audio import encoding requires IO" }
        require(pcm8kMono16.isNotEmpty() && pcm8kMono16.size <= 960_000 &&
            pcm8kMono16.size % PCM_FRAME_BYTES == 0) { "Expected1..3000 whole PCM20ms frames" }
        val frames = pcm8kMono16.size / PCM_FRAME_BYTES
        require(frames in 1..3000)
        val startedAt = SystemClock.elapsedRealtime()
        fun current() {
            check(!Thread.currentThread().isInterrupted && isCurrent()) { "Audio import cancelled" }
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            check(elapsed in 0L until DEADLINE_MS) { "Audio import encoder timed out" }
        }
        current()
        val codec = MediaCodec.createEncoderByType("audio/3gpp")
        var started = false
        var primary: Throwable? = null
        try {
            current()
            val format = MediaFormat.createAudioFormat("audio/3gpp", 8000, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 12_200)
                setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_16BIT)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, PCM_FRAME_BYTES)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            current()
            codec.start()
            started = true
            current()
            val output = ByteArrayOutputStream(minOf(PaymentAmrNb.MAX_BYTES, header.size + frames * 32))
            output.write(header)
            val info = MediaCodec.BufferInfo()
            var inputFrame = 0
            var eos = false
            var cycles = 0
            var checkedFormat = false
            while (!eos) {
                current()
                check(++cycles <= MAX_CYCLES) { "Audio encoder exceeded progress bound" }
                if (inputFrame < frames) {
                    val index = codec.dequeueInputBuffer(TIMEOUT_US)
                    current()
                    if (index >= 0) {
                        val input = codec.getInputBuffer(index) ?: error("Missing encoder input buffer")
                        check(input.capacity() in PCM_FRAME_BYTES..MAX_CODEC_BUFFER_BYTES) { "Unexpected encoder input capacity" }
                        input.clear()
                        check(input.remaining() >= PCM_FRAME_BYTES)
                        input.put(pcm8kMono16, inputFrame * PCM_FRAME_BYTES, PCM_FRAME_BYTES)
                        val flags = if (inputFrame == frames - 1) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                        current()
                        codec.queueInputBuffer(index, 0, PCM_FRAME_BYTES, inputFrame * FRAME_US, flags)
                        inputFrame++
                    } else check(index == MediaCodec.INFO_TRY_AGAIN_LATER) { "Unexpected input buffer status" }
                }
                val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                current()
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        checkFormat(codec.outputFormat)
                        checkedFormat = true
                    }
                    index == MediaCodec.INFO_TRY_AGAIN_LATER || index == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    index >= 0 -> {
                        var bufferFailure: Throwable? = null
                        try {
                            if (!checkedFormat) {
                                checkFormat(codec.outputFormat)
                                checkedFormat = true
                            }
                            require(info.offset >= 0 && info.size in 0..MAX_OUTPUT_CHUNK_BYTES) { "Unexpected encoder output range" }
                            // Config data is not an AMR access unit. EOS is still honored below.
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                                check(output.size().toLong() + info.size <= PaymentAmrNb.MAX_BYTES) { "Encoded AMR exceeds import limit" }
                                val buffer = codec.getOutputBuffer(index) ?: error("Missing encoder output buffer")
                                check(buffer.capacity() <= MAX_CODEC_BUFFER_BYTES &&
                                    info.offset.toLong() + info.size <= buffer.capacity().toLong()) { "Encoder output buffer bounds mismatch" }
                                val chunk = ByteArray(info.size)
                                buffer.duplicate().apply { clear(); position(info.offset); limit(info.offset + info.size) }.get(chunk)
                                current()
                                output.write(chunk)
                            }
                            eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        } catch (error: Throwable) {
                            bufferFailure = error
                            throw error
                        } finally {
                            try { codec.releaseOutputBuffer(index, false) }
                            catch (error: Throwable) {
                                val original = bufferFailure
                                if (original != null) original.addSuppressed(error) else throw error
                            }
                        }
                    }
                    else -> error("Unexpected encoder output status")
                }
            }
            current()
            check(inputFrame == frames && checkedFormat) { "Encoder ended before all PCM frames" }
            val encoded = output.toByteArray()
            check(PaymentAmrNb.durationMillis(encoded) == frames * 20) { "Encoded AMR duration or storage framing mismatch" }
            check12200Storage(encoded)
            current()
            return encoded
        } catch (error: Throwable) {
            primary = error
            throw error
        } finally {
            // configure/start failures still release. Never call stop before start succeeded,
            // and never replace the original conversion/cancellation error with cleanup failure.
            var cleanup: Throwable? = null
            if (started) try { codec.stop() } catch (error: Throwable) { cleanup = error }
            try { codec.release() } catch (error: Throwable) {
                val earlier = cleanup
                if (earlier == null) cleanup = error else earlier.addSuppressed(error)
            }
            val error = cleanup
            if (error != null) {
                val original = primary
                if (original != null) original.addSuppressed(error) else throw error
            }
        }
    }

    private fun checkFormat(format: MediaFormat) {
        check(format.getString(MediaFormat.KEY_MIME) == "audio/3gpp" &&
            format.containsKey(MediaFormat.KEY_SAMPLE_RATE) && format.getInteger(MediaFormat.KEY_SAMPLE_RATE) == 8000 &&
            format.containsKey(MediaFormat.KEY_CHANNEL_COUNT) && format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 1) {
            "Encoder output is not AMR-NB8kHz mono"
        }
        if (format.containsKey(MediaFormat.KEY_BIT_RATE)) check(format.getInteger(MediaFormat.KEY_BIT_RATE) == 12_200) {
            "Encoder output bitrate differs from requested AMR mode"
        }
    }

    /** Only standard12200 speech storage frames (FT7), SID (FT8) and no-data (FT15).
     * Reject a vendor AMR file header inside access units, RTP/IF2 framing, other speech modes,
     * truncated frames or codec-delay frame counts instead of rewriting bytes or inventing time.
     */
    private fun check12200Storage(encoded: ByteArray) {
        var offset = header.size
        while (offset < encoded.size) {
            val toc = encoded[offset++].toInt() and 255
            check(toc and 0x83 == 0)
            val type = (toc ushr 3) and 15
            val size = when (type) { 7 -> 31; 8 -> 5; 15 -> 0; else -> error("Unexpected AMR speech mode/framing") }
            check(offset + size <= encoded.size)
            if (type == 7) check(toc and 4 != 0) { "Invalid AMR speech quality flag" }
            offset += size
        }
        check(offset == encoded.size)
    }
}
