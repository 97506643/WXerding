package com.luckycry.blackearstud.payment

import android.media.DecoderCodec
import android.media.EncoderCodec
import android.media.MediaExtractor

/** Actual four-stage lower-level import data chain, NOT SoundPicker/URI or real codec/audio. */
fun main(){
    var cases=0;var assertions=0
    fun verify(ok:Boolean,label:String){assertions++;check(ok){"Audio chain ${cases+1}: $label"}}
    fun reset(){DecoderCodec.reset();EncoderCodec.reset()}
    fun input()=ByteArray(32){(it+1).toByte()}
    fun finish(decoded:PaymentAudioDecode80.Decoded,pcmGuard:()->Boolean={true},encodeGuard:()->Boolean={true}):Pair<PaymentPcmWave.Prepared,ByteArray>{
        val prepared=PaymentPcmWave.preparePcm16(decoded.pcm16,decoded.sampleRate,decoded.channels,pcmGuard)
        return prepared to PaymentAmrEncoder.encode(prepared.pcm8kMono16,encodeGuard)
    }
    fun cleaned(){
        DecoderCodec.last?.let{verify(it.releases==1&&it.stops==1,"decoder released after stage");verify(it.returned==it.outputReleases,"decoder buffers released")}
        MediaExtractor.last?.let{verify(it.releases==1,"extractor released")}
        EncoderCodec.last?.let{verify(it.releases==1&&it.stops==1&&it.returned==it.outputReleases,"encoder handles/buffers released")}
    }
    fun sample(bytes:ByteArray,i:Int)=((bytes[2*i].toInt() and 255) or ((bytes[2*i+1].toInt() and 255) shl 8)).toShort().toInt()
    // Metadata22.05k/stereo, actual decoded44.1k/stereo: using metadata would double duration.
    reset();DecoderCodec.rate=44100;DecoderCodec.channels=2;DecoderCodec.pcmBytes=441*4;MediaExtractor.mime="audio/mp4a-latm"
    val decoded=PaymentAudioDecode80.decode(input()){true}!!
    verify(decoded.sampleRate==44100&&MediaExtractor.last.track.getInteger("sample-rate")==22050,"actual output rate differs from compressed metadata")
    val (pcm,amr)=finish(decoded)
    verify(pcm.durationMillis==20&&pcm.sourceFrames==882&&pcm.pcm8kMono16.size==320,"actual-rate resample duration20ms")
    verify((0 until 160).all{sample(pcm.pcm8kMono16,it)==1000},"stereo3000/-1000 mixed to1000 through real resampler")
    verify(EncoderCodec.last.receivedPcm.toByteArray().contentEquals(pcm.pcm8kMono16),"actual prepared PCM delivered unchanged to encoder")
    verify(PaymentAmrNb.durationMillis(amr)==pcm.durationMillis&&amr.size==38,"real AMR parser matches prepared frame count")
    cleaned();cases++
    // 482 samples at48k is10.042ms. Real preparation pads to one20ms frame.
    reset();DecoderCodec.rate=48000;DecoderCodec.channels=2;DecoderCodec.pcmBytes=241*4
    val short=PaymentAudioDecode80.decode(input()){true}!!;val (pad,one)=finish(short)
    verify(short.durationMillis==11&&pad.durationMillis==20&&pad.pcm8kMono16.size==320,"sub20ms input pads, not an invented compressed duration")
    verify(PaymentAmrNb.durationMillis(one)==20,"encoded framing duration from real parser")
    verify((82 until 160).all{sample(pad.pcm8kMono16,it)==0},"padding is zero after actual samples")
    cleaned();cases++
    reset();DecoderCodec.rate=16000;DecoderCodec.channels=1;DecoderCodec.pcmBytes=320
    val mono=PaymentAudioDecode80.decode(input()){true}!!;val (monoPcm,monoAmr)=finish(mono)
    verify((0 until 160).all{sample(monoPcm.pcm8kMono16,it)==1234},"mono constant preserved through real converter")
    verify(PaymentAmrNb.durationMillis(monoAmr)==20,"mono full datachain")
    cleaned();cases++
    reset();MediaExtractor.mode="drm"
    val bad=PaymentAudioDecode80.decode(input()){true}
    if(bad!=null)finish(bad)
    verify(bad==null&&EncoderCodec.created==0,"invalid decode stops before encoder allocation")
    cleaned();cases++
    reset();MediaExtractor.ptsStep=60_000_000
    val sparse=PaymentAudioDecode80.decode(input()){true}
    if(sparse!=null)finish(sparse)
    verify(sparse==null&&EncoderCodec.created==0,"RC9 long input span/short PCM blocked before downstream stages")
    cleaned();cases++
    reset()
    val stopped=PaymentAudioDecode80.decode(input()){(DecoderCodec.last?.returned?:0)==0}
    verify(stopped==null&&EncoderCodec.created==0,"cancel decode stops full chain")
    cleaned();cases++
    reset();val toResample=PaymentAudioDecode80.decode(input()){true}!!
    var pcmCalls=0
    val resample=runCatching{finish(toResample,pcmGuard={++pcmCalls<2})}
    verify(resample.isFailure&&pcmCalls==2&&EncoderCodec.created==0,"cancel actual resampler before encoder")
    cleaned();cases++
    reset();val toEncode=PaymentAudioDecode80.decode(input()){true}!!
    val encode=runCatching{finish(toEncode,encodeGuard={(EncoderCodec.last?.queued?:0)==0})}
    verify(encode.isFailure&&EncoderCodec.last.queued==1,"cancel after encoder input fails instead of publishing AMR")
    cleaned();cases++
    reset();EncoderCodec.mode="extraFrame";val mismatch=PaymentAudioDecode80.decode(input()){true}!!
    verify(runCatching{finish(mismatch)}.isFailure,"extra synthetic AMR frame fails actual output duration validation")
    verify(EncoderCodec.last.queued==1,"one real prepared20ms input, no alternate retry")
    cleaned();cases++
    println("PASS $cases lower-level audio import chain scenarios / $assertions assertions; REAL decoder/PCM/encoder/AMR parser with generated Android substitutes, NOT SoundPicker/URI authorization or actual codec/audio/device/financial verification")
}
