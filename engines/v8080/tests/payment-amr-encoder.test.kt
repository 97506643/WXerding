package com.luckycry.blackearstud.payment

import android.media.MediaCodec
import android.os.Looper
import android.os.SystemClock

/** Fake codec emits synthetic FT7 bytes. This tests control flow, NOT encoding/audio/device behavior. */
fun main(){
 var checks=0
 fun case(ok:Boolean,label:String){check(ok){"Encoder substitute $checks: $label"};checks++}
 fun attempt(frames:Int=1,guard:()->Boolean={true}):Throwable?=try{PaymentAmrEncoder.encode(ByteArray(frames*320),guard);null}catch(e:Throwable){e}
 fun cleaned(started:Boolean=true){val c=MediaCodec.last!!;case(c.releases==1,"release once");case(c.stops==(if(started)1 else 0),"stop only after successful start")}
 for(frames in listOf(1,3,3000)){
  MediaCodec.reset();val result=PaymentAmrEncoder.encode(ByteArray(frames*320)){true};val c=MediaCodec.last!!
  case(PaymentAmrNb.durationMillis(result)==frames*20,"exact synthetic output duration")
  case(result.size==6+frames*32,"header and access units concatenated")
  case(c.queued==frames&&c.pts.withIndex().all{(i,t)->t==i*20000L},"20ms input frames and PTS")
  case(c.outputReleases==c.returned,"all output buffers released");cleaned()
 }
 for(size in listOf(0,1,319,321,960001,960320)){
  MediaCodec.reset();val e=try{PaymentAmrEncoder.encode(ByteArray(size)){true};null}catch(t:Throwable){t}
  case(e is IllegalArgumentException,"invalid input rejected before codec");case(MediaCodec.created==0,"no allocation invalid PCM")
 }
 MediaCodec.reset();Looper.onMain=true;case(attempt()!=null,"main thread rejected");case(MediaCodec.created==0,"main no codec")
 MediaCodec.reset();case(attempt(guard={false})!=null,"initial guard cancellation");case(MediaCodec.created==0,"cancel before creation")
 MediaCodec.reset();Thread.currentThread().interrupt();case(attempt()!=null,"interrupted rejects");case(MediaCodec.created==0,"interrupted no codec");Thread.interrupted()
 for(mode in listOf("createFail","configureFail","startFail","dequeueFail")){
  MediaCodec.reset();MediaCodec.mode=mode;val e=attempt()
  case(e?.message==mode.removeSuffix("Fail")+"-primary","primary failure $mode")
  if(mode=="createFail")case(MediaCodec.created==0,"unavailable encoder no handle")else cleaned(mode=="dequeueFail")
 }
 for(mode in listOf("inputStatus","missingInput","smallInput","hugeInput","outputStatus","wrongMime","wrongRate","wrongChannels","wrongBitrate","badOffset","negativeSize","missingOutput","hugeOutput","bigChunk","badFrame","truncated","differentMode","extraFrame")){
  MediaCodec.reset();MediaCodec.mode=mode;case(attempt()!=null,"strict failure $mode");cleaned()
  val c=MediaCodec.last!!;case(c.outputReleases==c.returned,"output released on error $mode")
 }
 MediaCodec.reset();MediaCodec.mode="config";val config=PaymentAmrEncoder.encode(ByteArray(640)){true}
 case(config.size==70,"codec config skipped");case(MediaCodec.last!!.configEvent,"config branch exercised");cleaned()
 MediaCodec.reset();MediaCodec.mode="noFormatEvent";case(attempt()==null,"first output format validated without change notification");cleaned()
 MediaCodec.reset();MediaCodec.mode="earlyEOS";case(attempt(10)?.message=="Encoder ended before all PCM frames","early EOS rejected");cleaned()
 MediaCodec.reset();MediaCodec.mode="overflow";case(attempt(10)?.message=="Encoded AMR exceeds import limit","output total bound");cleaned()
 MediaCodec.reset();MediaCodec.mode="timeout";SystemClock.step=1000
 case(attempt()?.message=="Audio import encoder timed out","monotonic30s deadline");cleaned()
 MediaCodec.reset();MediaCodec.mode="noEOS"
 case(attempt()?.message=="Audio encoder exceeded progress bound","missing EOS cannot spin with frozen substitute clock");cleaned()
 MediaCodec.reset();var guards=0
 case(attempt(10){++guards<=10}?.message=="Audio import cancelled","midstream cancellation");case(MediaCodec.last!!.queued>0,"cancel after input started");cleaned()
 MediaCodec.reset();MediaCodec.mode="dequeueFail";MediaCodec.failStop=true;MediaCodec.failRelease=true
 val primary=attempt()!!;case(primary.message=="dequeue-primary","cleanup preserves original")
 case(primary.suppressed.singleOrNull()?.message=="stop-cleanup","stop cleanup suppressed")
 case(primary.suppressed.single().suppressed.singleOrNull()?.message=="release-cleanup","release cleanup suppressed under stop");cleaned()
 MediaCodec.reset();MediaCodec.failStop=true;case(attempt()?.message=="stop-cleanup","cleanup error fails otherwise successful conversion");cleaned()
 MediaCodec.reset();MediaCodec.failRelease=true;case(attempt()?.message=="release-cleanup","release failure propagated");cleaned()
 MediaCodec.reset();MediaCodec.mode="badOffset";MediaCodec.failOutputRelease=true
 val buffer=attempt()!!;case(buffer.message=="Encoder output buffer bounds mismatch","output processing error primary")
 case(buffer.suppressed.singleOrNull()?.message=="output-release-cleanup","buffer release error suppressed");cleaned()
 MediaCodec.reset();MediaCodec.mode="startFail";MediaCodec.failRelease=true
 val start=attempt()!!;case(start.message=="start-primary"&&start.suppressed.singleOrNull()?.message=="release-cleanup","failed start cleaned without stop");cleaned(false)
 println("PASS $checks actual PaymentAmrEncoder state-machine checks with Android substitutes; NOT codec/audio/device tests")
}
