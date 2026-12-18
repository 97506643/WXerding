package com.luckycry.blackearstud.payment

/** Data-only PCM16 source and bounded mono8k preparation for AMR-NB.
 * No file I/O, codec, host call or metadata-duration estimate. This is a voice-quality
 * area-average resampler, not a studio/music converter or SILK decoder.
 */
internal object PaymentPcmWave {
    const val MAX_INPUT_BYTES = 25 * 1024 * 1024
    private const val OUTPUT_RATE = 8000
    private const val MAX_SAMPLES = 60 * OUTPUT_RATE
    data class Prepared(val pcm8kMono16:ByteArray,val durationMillis:Int,
        val sourceRate:Int,val sourceChannels:Int,val sourceFrames:Int)

    fun prepare(bytes:ByteArray,isCurrent:()->Boolean = { true }):Prepared? = runCatching {
        require(bytes.size in 44..MAX_INPUT_BYTES)
        require(isCurrent() && !Thread.currentThread().isInterrupted)
        fun tag(at:Int,value:String):Boolean = at>=0 && at+4<=bytes.size &&
            (0..3).all { bytes[at+it].toInt() and 255 == value[it].code }
        fun u16(at:Int):Int {
            require(at>=0 && at+2<=bytes.size)
            return (bytes[at].toInt() and 255) or ((bytes[at+1].toInt() and 255) shl 8)
        }
        fun u32(at:Int):Long = u16(at).toLong() or (u16(at+2).toLong() shl 16)
        require(tag(0,"RIFF") && tag(8,"WAVE") && u32(4)+8L==bytes.size.toLong())
        var position=12;var chunks=0;var rate=0;var channels=0;var alignment=0
        var formatSeen=false;var dataOffset=-1;var dataSize=0
        while(position<bytes.size) {
            require(++chunks<=128 && position<=bytes.size-8)
            val length=u32(position+4);val start=position.toLong()+8L
            val end=start+length;val paddedEnd=end+(length and 1L)
            require(end<=bytes.size && paddedEnd<=bytes.size)
            when {
                tag(position,"fmt ") -> {
                    require(!formatSeen && dataOffset<0 && length in setOf(16L,18L));formatSeen=true
                    val p=start.toInt();require(u16(p)==1)
                    channels=u16(p+2);require(channels in 1..2);rate=u32(p+4).toInt();require(rate in 8000..48000)
                    alignment=u16(p+12);require(u16(p+14)==16&&alignment==channels*2)
                    require(u32(p+8)==rate.toLong()*alignment);if(length==18L)require(u16(p+16)==0)
                }
                tag(position,"data") -> { require(formatSeen&&dataOffset<0&&length>0&&length%alignment==0L);dataOffset=start.toInt();dataSize=length.toInt() }
                else -> require(!tag(position,"wavl")&&!tag(position,"slnt"))
            }
            position=paddedEnd.toInt()
        }
        require(position==bytes.size&&formatSeen&&dataOffset>=0)
        preparePcm16(bytes.copyOfRange(dataOffset,dataOffset+dataSize),rate,channels,isCurrent)
    }.getOrNull()

    /** Prepare decoded PCM16. The decoder must have already verified its actual output format. */
    fun preparePcm16(bytes:ByteArray,sourceRate:Int,sourceChannels:Int,isCurrent:()->Boolean={true}):Prepared {
        require(sourceRate in 8000..48000&&sourceChannels in 1..2&&bytes.isNotEmpty())
        require(bytes.size<=MAX_INPUT_BYTES&&bytes.size%(sourceChannels*2)==0)
        require(isCurrent()&&!Thread.currentThread().isInterrupted)
        val frames=bytes.size/(sourceChannels*2)
        require(frames>0&&frames.toLong()<=sourceRate.toLong()*60L)
        val outputSamples=((frames.toLong()*OUTPUT_RATE+sourceRate-1L)/sourceRate).toInt()
        val paddedSamples=((outputSamples+159)/160)*160
        require(paddedSamples in 160..MAX_SAMPLES)
        fun u16(at:Int):Int=(bytes[at].toInt() and 255) or ((bytes[at+1].toInt() and 255) shl 8)
        fun sample(frame:Int,channel:Int):Int=u16(frame*sourceChannels*2+channel*2).toShort().toInt()
        val output=ByteArray(paddedSamples*2);val denominator=sourceRate.toLong()*sourceChannels
        for(out in 0 until outputSamples) {
            if(out%160==0)require(isCurrent()&&!Thread.currentThread().isInterrupted)
            val begin=out.toLong()*sourceRate;val end=begin+sourceRate;var source=(begin/OUTPUT_RATE).toInt();var sum=0L
            while(source<frames&&source.toLong()*OUTPUT_RATE<end) {
                val weight=minOf(end,(source.toLong()+1L)*OUTPUT_RATE)-maxOf(begin,source.toLong()*OUTPUT_RATE)
                if(weight>0){var value=0;for(channel in 0 until sourceChannels)value+=sample(source,channel);sum+=value.toLong()*weight}
                source++
            }
            val rounded=if(sum>=0)(sum+denominator/2)/denominator else -((-sum+denominator/2)/denominator)
            val value=rounded.coerceIn(-32768L,32767L).toInt();output[out*2]=value.toByte();output[out*2+1]=(value shr 8).toByte()
        }
        require(isCurrent()&&!Thread.currentThread().isInterrupted)
        return Prepared(output,paddedSamples/8,sourceRate,sourceChannels,frames)
    }
}
