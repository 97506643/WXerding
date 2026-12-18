#!/usr/bin/env python3
"""Compile REAL AMR encoder against Android substitutes. Not codec/audio/device tests.
The fake MediaCodec emits synthetic FT7 bytes; no Android, JNI or host is executed.
"""
from pathlib import Path
import argparse, subprocess, tempfile, os
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
work=Path(tempfile.mkdtemp(prefix='blackearstud-amr-encoder-'));src=work/'src';classes=work/'classes';classes.mkdir()
def put(name,text):
 q=src/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(text);return q
def artifact(group,name,version):
 q=list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
 if len(q)!=1:raise RuntimeError(f'Expected one cached {name} {version}')
 return str(q[0])
stubs={
'android/os/Looper.java':'''package android.os; public final class Looper {
 private static final Looper MAIN=new Looper(); public static boolean onMain;
 public static Looper getMainLooper(){return MAIN;} public static Looper myLooper(){return onMain?MAIN:null;}
}''',
'android/os/SystemClock.java':'''package android.os; public final class SystemClock {
 public static long now,step;public static long elapsedRealtime(){long n=now;now+=step;return n;}
}''',
'android/media/AudioFormat.java':'package android.media; public final class AudioFormat {public static final int ENCODING_PCM_16BIT=2;}',
'android/media/MediaFormat.java':'''package android.media;import java.util.*; public final class MediaFormat {
 public static final String KEY_BIT_RATE="bitrate",KEY_PCM_ENCODING="pcm-encoding",KEY_MAX_INPUT_SIZE="max-input-size",KEY_MIME="mime",KEY_SAMPLE_RATE="sample-rate",KEY_CHANNEL_COUNT="channel-count";
 private final Map<String,Object> v=new HashMap<>();public static MediaFormat createAudioFormat(String m,int rate,int channels){MediaFormat f=new MediaFormat();f.setString(KEY_MIME,m);f.setInteger(KEY_SAMPLE_RATE,rate);f.setInteger(KEY_CHANNEL_COUNT,channels);return f;}
 public void setInteger(String k,int x){v.put(k,x);}public void setString(String k,String x){v.put(k,x);}public int getInteger(String k){return (Integer)v.get(k);}public String getString(String k){return (String)v.get(k);}public boolean containsKey(String k){return v.containsKey(k);}
}''',
'android/media/MediaCodec.java':'''package android.media;import java.nio.*;import java.util.*; public final class MediaCodec {
 public static final int CONFIGURE_FLAG_ENCODE=1,BUFFER_FLAG_END_OF_STREAM=4,BUFFER_FLAG_CODEC_CONFIG=2,INFO_TRY_AGAIN_LATER=-1,INFO_OUTPUT_FORMAT_CHANGED=-2,INFO_OUTPUT_BUFFERS_CHANGED=-3;
 public static String mode="normal";public static boolean failStop,failRelease,failOutputRelease;public static int created;public static MediaCodec last;
 public int configured,starts,stops,releases,outputReleases,queued,returned;public boolean formatEvent,configEvent;public MediaFormat configuredFormat;
 public final ArrayList<Long> pts=new ArrayList<>();private final ArrayDeque<Integer> queue=new ArrayDeque<>();private ByteBuffer output;
 public static void reset(){mode="normal";failStop=false;failRelease=false;failOutputRelease=false;created=0;last=null;android.os.SystemClock.now=0;android.os.SystemClock.step=0;android.os.Looper.onMain=false;}
 public static MediaCodec createEncoderByType(String mime){if(!mime.equals("audio/3gpp"))throw new AssertionError("wrong MIME");if(mode.equals("createFail"))throw new IllegalStateException("create-primary");created++;return last=new MediaCodec();}
 public void configure(MediaFormat f,Object surface,Object crypto,int flags){configured++;configuredFormat=f;if(mode.equals("configureFail"))throw new IllegalStateException("configure-primary");if(flags!=1||f.getInteger(MediaFormat.KEY_BIT_RATE)!=12200||f.getInteger(MediaFormat.KEY_SAMPLE_RATE)!=8000||f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)!=1||f.getInteger(MediaFormat.KEY_PCM_ENCODING)!=2)throw new AssertionError("input format");}
 public void start(){starts++;if(mode.equals("startFail"))throw new IllegalStateException("start-primary");}
 public int dequeueInputBuffer(long timeout){if(timeout!=10000)throw new AssertionError("unbounded dequeue");if(mode.equals("dequeueFail"))throw new IllegalStateException("dequeue-primary");return mode.equals("inputStatus")?-99:0;}
 public ByteBuffer getInputBuffer(int i){if(mode.equals("missingInput"))return null;return ByteBuffer.allocate(mode.equals("smallInput")?319:mode.equals("hugeInput")?1048577:320);}
 public void queueInputBuffer(int i,int offset,int size,long time,int flags){if(offset!=0||size!=320)throw new AssertionError("frame not320bytes");pts.add(time);queued++;queue.add(flags);}
 public MediaFormat getOutputFormat(){MediaFormat f=MediaFormat.createAudioFormat(mode.equals("wrongMime")?"audio/wrong":"audio/3gpp",mode.equals("wrongRate")?16000:8000,mode.equals("wrongChannels")?2:1);f.setInteger(MediaFormat.KEY_BIT_RATE,mode.equals("wrongBitrate")?7950:12200);return f;}
 public int dequeueOutputBuffer(BufferInfo info,long timeout){if(timeout!=10000)throw new AssertionError("unbounded dequeue");if(!formatEvent&&!mode.equals("noFormatEvent")){formatEvent=true;return INFO_OUTPUT_FORMAT_CHANGED;}
 if(mode.equals("outputStatus"))return -99;if(mode.equals("noEOS")||mode.equals("timeout"))return INFO_TRY_AGAIN_LATER;
 if(mode.equals("config")&&!configEvent){configEvent=true;info.offset=0;info.size=3;info.flags=BUFFER_FLAG_CODEC_CONFIG;output=ByteBuffer.wrap(new byte[]{99,98,97});returned++;return 0;}
 if(queue.isEmpty())return INFO_TRY_AGAIN_LATER;int flags=queue.remove();byte[] bytes=new byte[32];bytes[0]=0x3c;
 if(mode.equals("badFrame"))bytes[0]=0x7f;if(mode.equals("differentMode")){bytes=new byte[13];bytes[0]=4;}
 if(mode.equals("truncated"))bytes=new byte[]{0x3c};if(mode.equals("extraFrame"))bytes=new byte[64];if(mode.equals("extraFrame")){bytes[0]=0x3c;bytes[32]=0x3c;}
 if(mode.equals("overflow"))bytes=new byte[65536];if(mode.equals("bigChunk"))bytes=new byte[65537];
 info.offset=mode.equals("badOffset")?1:0;info.size=mode.equals("negativeSize")?-1:bytes.length;info.flags=mode.equals("earlyEOS")?BUFFER_FLAG_END_OF_STREAM:flags;output=ByteBuffer.wrap(bytes);returned++;return 0;}
 public ByteBuffer getOutputBuffer(int i){if(mode.equals("missingOutput"))return null;return mode.equals("hugeOutput")?ByteBuffer.allocate(1048577):output;}
 public void releaseOutputBuffer(int i,boolean render){outputReleases++;if(render)throw new AssertionError("audio rendered");if(failOutputRelease)throw new IllegalStateException("output-release-cleanup");}
 public void stop(){stops++;if(failStop)throw new IllegalStateException("stop-cleanup");}
 public void release(){releases++;if(failRelease)throw new IllegalStateException("release-cleanup");}
 public static final class BufferInfo {public int offset,size,flags;public long presentationTimeUs;}
}'''}
java=[put(n,t) for n,t in stubs.items()];subprocess.run(['javac','-d',str(classes)]+list(map(str,java)),check=True)
compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=artifact('org.jetbrains','annotations','13.0');reflect=artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cp=os.pathsep.join([str(classes),stdlib,annotations]);payment=root/'app/src/main/java/com/luckycry/blackearstud/payment'
subprocess.run(['java','-cp',os.pathsep.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(classes),str(payment/'PaymentAmrEncoder.kt'),str(payment/'PaymentAmrNb.kt'),str(root/'tests/payment-amr-encoder.test.kt')],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_amr_encoder_testKt'],check=True)
print('Actual encoder source compiled against Android substitutes; NOT codec/audio/device validation. Fixtures:',work)
