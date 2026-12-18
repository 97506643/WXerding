package com.luckycry.blackearstud.payment

/** AMR-NB single-channel storage framing (RFC4867 section8). Not an audio decoder.
 * No SILK duration guess: a SILK packet may contain more than one 20ms frame.
 */
internal object PaymentAmrNb {
    const val MAX_BYTES = 459_999
    const val MAX_MILLIS = 60_000
    private val header = "#!AMR\n".toByteArray(Charsets.US_ASCII)
    private val payloadBytes = intArrayOf(12,13,15,17,19,20,26,31,5,-1,-1,-1,-1,-1,-1,0)
    fun durationMillis(bytes: ByteArray): Int? {
        if (bytes.size !in 7..MAX_BYTES || !bytes.copyOfRange(0,6).contentEquals(header)) return null
        var offset = 6; var frames = 0; var speech = false
        while (offset < bytes.size) {
            val toc = bytes[offset++].toInt() and 255
            // Storage TOC: padding/F=0, FT4bits, Q, padding2bits=00.
            if (toc and 0x83 != 0) return null
            val type = (toc ushr 3) and 15
            val size = payloadBytes[type]
            if (size < 0 || offset + size > bytes.size || ++frames > MAX_MILLIS/20) return null
            if (type <= 7) { if (toc and 4 == 0) return null; speech = true }
            offset += size
        }
        return (frames*20).takeIf { speech && it in 20..MAX_MILLIS }
    }
}
