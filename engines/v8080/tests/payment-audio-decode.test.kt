package com.luckycry.blackearstud.payment

import android.media.MediaCodec
import android.media.MediaExtractor
import android.os.Build
import android.os.Looper
import android.os.SystemClock

/** Synthetic PCM only: exercises real decoder control flow, never Android/JNI or real audio. */
fun main() {
    var cases = 0
    var assertions = 0
    fun verify(ok: Boolean, label: String) {
        assertions++
        check(ok) { "Decoder substitute case ${cases + 1}: $label" }
    }
    fun test(
        label: String,
        accepted: Boolean = false,
        size: Int = 32,
        guard: () -> Boolean = { true },
        setup: () -> Unit = {},
        inspect: (PaymentAudioDecode80.Decoded?) -> Unit = {}
    ) {
        MediaCodec.reset()
        setup()
        val result = try {
            PaymentAudioDecode80.decode(ByteArray(size) { (it + 1).toByte() }, guard)
        } finally {
            // Interrupted-thread refusal must not poison the rest of this JVM test driver.
            Thread.interrupted()
        }
        verify((result != null) == accepted, "$label: expected ${if (accepted) "PCM" else "null"}")
        verify(MediaCodec.violation == null, "$label: substitute API contract ${MediaCodec.violation}")
        val c = MediaCodec.last
        if (c != null) {
            verify(c.releases == 1, "$label: codec released exactly once")
            val started = c.starts == 1 && MediaCodec.mode != "startFail"
            verify(c.stops == if (started) 1 else 0, "$label: stop only after successful start")
            verify(c.returned == c.outputReleases, "$label: every dequeued output released once")
        }
        val e = MediaExtractor.last
        if (e != null) {
            verify(e.releases == 1, "$label: extractor released exactly once")
            if (e.source != null) {
                verify(runCatching { e.source.getSize() }.isFailure, "$label: source closed (size)")
                verify(runCatching { e.source.readAt(0, ByteArray(1), 0, 1) }.isFailure,
                    "$label: source closed (read)")
                if (MediaExtractor.mode != "sourceFail")
                    verify(e.sourceChecks == 8, "$label: bounded source/EOF/invalid read probes")
            }
        }
        if (accepted) {
            val pcm = checkNotNull(result)
            val frameBytes = MediaCodec.channels * 2
            val frames = pcm.pcm16.size.toLong() / frameBytes
            verify(pcm.sampleRate == MediaCodec.rate && pcm.channels == MediaCodec.channels,
                "$label: actual decoder format, not compressed track metadata")
            verify(pcm.durationMillis == ((frames * 1000 + pcm.sampleRate - 1) / pcm.sampleRate).toInt(),
                "$label: rounded-up PCM duration")
            verify(pcm.pcm16.size == MediaExtractor.sampleCount * MediaCodec.pcmBytes,
                "$label: exact output size, config and EOS excluded")
            verify(pcm.pcm16.indices.all { i ->
                val packet = i / MediaCodec.pcmBytes
                val within = i % MediaCodec.pcmBytes
                pcm.pcm16[i] == (packet * 17 + within).toByte()
            }, "$label: exact synthetic payload copied with nonzero offset and reset buffer limits")
            verify(c!!.eosQueued == 1 && c.queued == MediaExtractor.sampleCount,
                "$label: all complete access units then one empty input EOS")
            verify(c.configuredFormat === e!!.track && c.configuredFormat.getByteBuffer("csd-0") === e.csd &&
                c.configuredFormat.getInteger("aac-profile") == 42,
                "$label: same format object preserves actual CSD/profile")
            verify(e.selected == 0 && e.reads == MediaExtractor.sampleCount && e.advances == e.reads,
                "$label: one selected track, full reads and advances")
        }
        inspect(result)
        cases++
    }

    for (mime in listOf("audio/mpeg", "audio/mp4a-latm", "audio/vorbis", "audio/opus", "audio/flac")) {
        test("supported $mime", accepted = true, setup = { MediaExtractor.mime = mime }) {
            verify(MediaCodec.last!!.requestedMime == mime, "decoder MIME matches actual track")
            verify(MediaCodec.last!!.inputPts == listOf(7_000_000L, 7_010_000L), "absolute extractor PTS retained")
        }
    }
    test("actual 48k stereo, not 44.1k track; submillisecond rounds up", true, setup = {
        MediaCodec.rate = 48_000; MediaCodec.channels = 2; MediaCodec.pcmBytes = 4
        MediaExtractor.sampleCount = 1
    }) { verify(it!!.durationMillis == 1, "one stereo frame rounds up to 1ms") }
    for (mode in listOf("noFormat", "config", "buffersChanged", "formatSame", "formatBefore"))
        test("valid output event $mode", true, setup = { MediaCodec.mode = mode })
    test("missing optional PCM encoding defaults PCM16", true, setup = { MediaCodec.hasEncoding = false })
    test("absent duration and null DRM map", true, setup = {
        MediaExtractor.hasDuration = false; MediaExtractor.mode = "nullPssh"
    })
    test("sync sample flag is not codec config", true, setup = { MediaExtractor.flags = 1 })
    // Both independently bounded timelines are not enough: input60s + output20ms is
    // not a faithful decode. Refuse rather than silently shortening a sparse source.
    test("60-second input span cannot become20ms PCM", setup = { MediaExtractor.ptsStep = 60_000_000 })
    test("input span at decoded duration plus100ms tolerance", true, setup = { MediaExtractor.ptsStep = 120_000 })
    test("input span beyond decoded duration plus100ms tolerance", setup = { MediaExtractor.ptsStep = 120_001 })
    test("missing metadata does not excuse discarded input timeline", setup = {
        MediaExtractor.hasDuration = false; MediaExtractor.ptsStep = 5_000_000
    })
    test("one MiB complete compressed access unit", true, setup = { MediaExtractor.size = 1_048_576 })
    test("PCM exact 60 seconds at lower rate boundary", true, setup = {
        MediaCodec.rate = 8_000; MediaCodec.pcmBytes = 960_000; MediaExtractor.sampleCount = 1
        MediaExtractor.duration = 60_000_000
    }) { verify(it!!.durationMillis == 60_000, "exact 60s accepted") }
    test("output PTS positive tolerance inclusive", true, setup = { MediaCodec.outputStep = 110_000 })

    test("empty bytes", size = 0) { verify(MediaExtractor.created == 0, "no allocation for empty bytes") }
    test("source over 25 MiB", size = 25 * 1024 * 1024 + 1) {
        verify(MediaExtractor.created == 0, "no allocation for oversized source")
    }
    test("main thread refused", setup = { Looper.onMain = true }) {
        verify(MediaExtractor.created == 0, "main thread never reaches extractor")
    }
    test("SDK27 refused", setup = { Build.VERSION.SDK_INT = 27 }) {
        verify(MediaExtractor.created == 0, "pre28 never reaches sampleSize API")
    }
    test("initial stale guard", guard = { false }) { verify(MediaExtractor.created == 0, "no allocation for stale work") }
    test("interrupted thread", setup = { Thread.currentThread().interrupt() }) {
        verify(MediaExtractor.created == 0, "no allocation when interrupted")
    }

    for (mode in listOf("sourceFail", "drm", "partialRead"))
        test("extractor failure $mode", setup = { MediaExtractor.mode = mode })
    test("no track", setup = { MediaExtractor.tracks = 0 })
    test("multiple tracks", setup = { MediaExtractor.tracks = 2 })
    test("unsupported raw track", setup = { MediaExtractor.mime = "audio/raw" })
    test("duration over 60s", setup = { MediaExtractor.duration = 60_000_001 })
    test("sample wrong track", setup = { MediaExtractor.sampleTrack = 1 })
    for (flags in listOf(2, 4))
        test("encrypted/partial/negative extractor flags $flags", setup = { MediaExtractor.flags = flags })
    test("zero sample size", setup = { MediaExtractor.size = 0 })
    test("sample beyond decoder capacity", setup = { MediaCodec.inputCapacity = 7 })
    test("sample over one MiB", setup = { MediaExtractor.size = 1_048_577 })

    for (mode in listOf("createFail", "configureFail", "startFail", "dequeueFail"))
        test("codec lifecycle $mode", setup = { MediaCodec.mode = mode })
    for (mode in listOf("wrongMime", "missingRate", "formatShift", "formatSpam"))
        test("strict PCM format $mode", setup = { MediaCodec.mode = mode })
    test("out of range rate", setup = { MediaCodec.rate = 48_001 })
    test("out of range channel count", setup = { MediaCodec.channels = 3 })
    test("explicit float PCM rejected", setup = { MediaCodec.encoding = 4 })

    for (mode in listOf("inputStatus", "missingInput", "outputStatus", "negativeOffset",
                        "oversize", "missingOutput", "hugeOutput", "shortOutput"))
        test("invalid buffer/status $mode", setup = { MediaCodec.mode = mode })
    test("decoder input capacity exceeds one MiB", setup = { MediaCodec.inputCapacity = 1_048_577 })
    test("nonintegral stereo PCM frame", setup = { MediaCodec.channels = 2; MediaCodec.pcmBytes = 6 })
    test("PCM total hard bound", setup = {
        MediaCodec.rate = 48_000; MediaCodec.channels = 2; MediaCodec.pcmBytes = 1_000_000
        MediaExtractor.sampleCount = 12
    })
    test("no compressed samples", setup = { MediaExtractor.sampleCount = 0 })
    test("empty PCM through EOS", setup = { MediaCodec.mode = "empty" })
    test("premature output EOS", setup = { MediaCodec.mode = "earlyEOS" })
    test("no output EOS bounded with frozen clock", setup = { MediaCodec.mode = "noEOS" }) {
        verify(MediaCodec.last!!.outputPolls == 40_000, "frozen-clock loop has finite cycle bound")
    }
    test("30s deadline inclusive refusal", setup = { MediaCodec.mode = "inputStall"; SystemClock.step = 1000 }) {
        verify(MediaCodec.last!!.outputPolls < 100, "deadline not only cycle guard")
    }
    test("cancel immediately after output dequeue", guard = { (MediaCodec.last?.returned ?: 0) == 0 }) {
        verify(MediaCodec.last!!.returned == 1 && MediaCodec.last!!.outputReleases == 1,
            "cancelled dequeued output still released")
    }
    test("deadline immediately after output dequeue", setup = { MediaCodec.cancelAfterDequeue = true }) {
        verify(MediaCodec.last!!.returned == 1, "post-dequeue deadline branch exercised")
    }
    test("negative input PTS", setup = { MediaExtractor.firstPts = -1 })
    test("regressing input PTS", setup = { MediaExtractor.ptsStep = -1 })
    test("input timestamp exceeds 60s", setup = { MediaExtractor.ptsStep = 60_000_001 })
    test("negative output PTS", setup = { MediaCodec.mode = "negativePTS" })
    test("regressing output PTS still above origin and within tolerance", setup = {
        MediaCodec.mode = "regressPTS"; MediaExtractor.sampleCount = 3
    })
    test("output timestamp end crosses 60 seconds with valid frame count", setup = {
        MediaCodec.rate = 8_000; MediaCodec.pcmBytes = 480_000; MediaCodec.outputStep = 30_000_001
    })
    test("throwing guard maps to null", guard = { error("guard failure") })
    test("output PTS tolerance exceeded by one microsecond", setup = { MediaCodec.outputStep = 110_001 })
    test("PCM frames exceed duration even with valid track", setup = {
        MediaCodec.rate = 8_000; MediaCodec.pcmBytes = 960_002; MediaExtractor.sampleCount = 1
    })
    test("cleanup stop failure invalidates successful PCM", setup = { MediaCodec.failStop = true })
    test("cleanup codec release failure invalidates successful PCM", setup = { MediaCodec.failRelease = true })
    test("cleanup extractor release failure invalidates successful PCM", setup = { MediaExtractor.failRelease = true })
    test("output release failure also cleans all owners", setup = { MediaCodec.failOutputRelease = true })
    test("primary error plus all cleanup errors", setup = {
        MediaCodec.mode = "negativeOffset"; MediaCodec.failOutputRelease = true
        MediaCodec.failStop = true; MediaCodec.failRelease = true; MediaExtractor.failRelease = true
    })
    println("PASS $cases high-value cases / $assertions assertions: REAL PaymentAudioDecode80.kt; " +
        "synthetic Android decoder substitutes, not actual codec/audio/device/financial verification")
}
