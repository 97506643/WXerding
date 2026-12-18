#!/usr/bin/env python3
"""Offline JVM state-machine tests of the REAL PaymentAudioDecode80.kt.

Uses synthetic Android decoder substitutes, not actual codec/audio/device/financial verification.
No Android runtime, JNI, phone, WeChat, Gradle, downloads or network are used.
All generated Java sources/classes live in an automatically removed test temp directory.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cache', type=Path, required=True,
                        help='Existing Gradle modules-2/files-2.1 cache; never downloads')
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]

    def artifact(group, name, version):
        matches = list((args.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
        if len(matches) != 1:
            raise RuntimeError(f'Expected one cached {group}:{name}:{version}; found {len(matches)}')
        return str(matches[0])

    compiler = artifact('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
    stdlib = artifact('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    coroutines = artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    annotations = artifact('org.jetbrains', 'annotations', '13.0')
    reflect = artifact('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
    stubs = {
        'android/os/Build.java': '''package android.os; public final class Build {
 public static final class VERSION { public static int SDK_INT=28; }
}''',
        'android/os/Looper.java': '''package android.os; public final class Looper {
 private static final Looper MAIN=new Looper(); public static boolean onMain;
 public static Looper getMainLooper(){return MAIN;} public static Looper myLooper(){return onMain?MAIN:null;}
}''',
        'android/os/SystemClock.java': '''package android.os; public final class SystemClock {
 public static long now,step; public static long elapsedRealtime(){long n=now;now+=step;return n;}
}''',
        'android/media/AudioFormat.java': '''package android.media; public final class AudioFormat {
 public static final int ENCODING_PCM_16BIT=2;
}''',
        'android/media/MediaDataSource.java': '''package android.media; public abstract class MediaDataSource implements java.io.Closeable {
 public abstract int readAt(long p,byte[] b,int o,int n) throws java.io.IOException;
 public abstract long getSize() throws java.io.IOException;
 public abstract void close() throws java.io.IOException;
}''',
        'android/media/MediaFormat.java': '''package android.media; import java.nio.*;import java.util.*;
 public final class MediaFormat {
 public static final String KEY_MIME="mime",KEY_SAMPLE_RATE="sample-rate",KEY_CHANNEL_COUNT="channel-count",KEY_DURATION="durationUs",KEY_PCM_ENCODING="pcm-encoding";
 private final Map<String,Object> values=new HashMap<>();
 public static MediaFormat createAudioFormat(String m,int r,int c){MediaFormat f=new MediaFormat();f.setString(KEY_MIME,m);f.setInteger(KEY_SAMPLE_RATE,r);f.setInteger(KEY_CHANNEL_COUNT,c);return f;}
 public void setString(String k,String v){values.put(k,v);} public String getString(String k){return (String)values.get(k);}
 public void setInteger(String k,int v){values.put(k,v);} public int getInteger(String k){return (Integer)values.get(k);}
 public void setLong(String k,long v){values.put(k,v);} public long getLong(String k){return (Long)values.get(k);}
 public void setByteBuffer(String k,ByteBuffer v){values.put(k,v);} public ByteBuffer getByteBuffer(String k){return (ByteBuffer)values.get(k);}
 public boolean containsKey(String k){return values.containsKey(k);} public void removeKey(String k){values.remove(k);}
}''',
        'android/media/MediaExtractor.java': '''package android.media;
 import java.nio.*;import java.util.*;import java.io.*;
 public final class MediaExtractor {
 public static final int SAMPLE_FLAG_SYNC=1;
 public static String mode="normal",mime="audio/mpeg"; public static int tracks=1,sampleCount=2,flags=0,sampleTrack=0,created;
 public static long size=8,firstPts=7000000,ptsStep=10000,duration=20000;
 public static boolean hasDuration=true,failRelease; public static MediaExtractor last;
 public int releases,reads,advances,selected=-1,sourceChecks; public MediaDataSource source; public MediaFormat track;
 public final ByteBuffer csd=ByteBuffer.wrap(new byte[]{19,37,59}); private int sample;
 public static void reset(){mode="normal";mime="audio/mpeg";tracks=1;sampleCount=2;flags=0;sampleTrack=0;created=0;size=8;firstPts=7000000;ptsStep=10000;duration=20000;hasDuration=true;failRelease=false;last=null;}
 public MediaExtractor(){if(mode.equals("constructorFail"))throw new IllegalStateException("extractor constructor");created++;last=this;}
 public void setDataSource(MediaDataSource s)throws IOException {
 source=s;if(mode.equals("sourceFail"))throw new IOException("source failure");
 long n=s.getSize();byte[] b=new byte[12];Arrays.fill(b,(byte)99);
 MediaCodec.verify(n>0,"source length");MediaCodec.verify(s.readAt(1,b,2,3)==3&&b[0]==99&&b[1]==99&&b[2]==2&&b[3]==3&&b[4]==4&&b[5]==99,"source bounded copy");
 MediaCodec.verify(s.readAt(n-1,b,0,3)==1&&s.readAt(n,b,0,1)==-1&&s.readAt(Long.MAX_VALUE,b,0,1)==-1,"source EOF");
 MediaCodec.verify(s.readAt(n,b,0,0)==0,"source zero read");
 boolean bad=false;try{s.readAt(-1,b,0,1);}catch(IllegalArgumentException e){bad=true;}MediaCodec.verify(bad,"source negative position");
 bad=false;try{s.readAt(0,b,-1,1);}catch(IllegalArgumentException e){bad=true;}MediaCodec.verify(bad,"source negative offset");
 bad=false;try{s.readAt(0,b,0,-1);}catch(IllegalArgumentException e){bad=true;}MediaCodec.verify(bad,"source negative size");
 bad=false;try{s.readAt(0,b,Integer.MAX_VALUE,2);}catch(IllegalArgumentException e){bad=true;}MediaCodec.verify(bad,"source offset overflow");sourceChecks=8;
 }
 public int getTrackCount(){return tracks;}
 public Map<UUID,byte[]> getPsshInfo(){return mode.equals("drm")?Collections.singletonMap(new UUID(1,2),new byte[]{1}):mode.equals("nullPssh")?null:Collections.emptyMap();}
 public MediaFormat getTrackFormat(int i){MediaCodec.verify(i==0,"track format index");if(mode.equals("trackFail"))throw new IllegalStateException("track format");track=MediaFormat.createAudioFormat(mime,44100,2);if(hasDuration)track.setLong(MediaFormat.KEY_DURATION,duration);track.setByteBuffer("csd-0",csd);track.setInteger("aac-profile",42);return track;}
 public void selectTrack(int i){selected=i;}
 public long getSampleSize(){return sample>=sampleCount?-1:size;}
 public int getSampleTrackIndex(){return sampleTrack;}
 public int getSampleFlags(){return flags;}
 public long getSampleTime(){return firstPts+sample*ptsStep;}
 public int readSampleData(ByteBuffer b,int offset){reads++;MediaCodec.verify(offset==0&&b.capacity()==size,"bounded complete sample target");if(mode.equals("readFail"))throw new IllegalStateException("read");for(int i=0;i<b.capacity();i++)b.put(i,(byte)(sample+i));return mode.equals("partialRead")?(int)size-1:mode.equals("longRead")?(int)size+1:(int)size;}
 public boolean advance(){advances++;sample++;if(mode.equals("advanceFail"))throw new IllegalStateException("advance");return sample<sampleCount;}
 public void release(){releases++;if(failRelease)throw new IllegalStateException("extractor release");}
}''',
        'android/media/MediaCodec.java': '''package android.media;import java.nio.*;import java.util.*;
 public final class MediaCodec {
 public static final int BUFFER_FLAG_END_OF_STREAM=4,BUFFER_FLAG_CODEC_CONFIG=2,INFO_TRY_AGAIN_LATER=-1,INFO_OUTPUT_FORMAT_CHANGED=-2,INFO_OUTPUT_BUFFERS_CHANGED=-3;
 public static String mode="normal",violation;public static int created,rate=16000,channels=1,encoding=2,pcmBytes=320,inputCapacity=1048576;
 public static boolean hasEncoding=true,failStop,failRelease,failOutputRelease,cancelAfterDequeue;
 public static long outputBase=500000,outputStep=-1;public static MediaCodec last;
 public int configured,starts,stops,releases,returned,outputReleases,queued,eosQueued,formatCalls,outputPolls;public boolean eosSeen;
 public MediaFormat configuredFormat;public String requestedMime; public final ArrayList<Long> inputPts=new ArrayList<>();
 private final ArrayDeque<Integer> packets=new ArrayDeque<>();private ByteBuffer output;private int formatEvents,emitted;private boolean extraEvent;
 public static void verify(boolean ok,String reason){if(!ok){violation=reason;throw new AssertionError(reason);}}
 public static void reset(){mode="normal";violation=null;created=0;rate=16000;channels=1;encoding=2;pcmBytes=320;inputCapacity=1048576;hasEncoding=true;failStop=false;failRelease=false;failOutputRelease=false;cancelAfterDequeue=false;outputBase=500000;outputStep=-1;last=null;MediaExtractor.reset();android.os.Build.VERSION.SDK_INT=28;android.os.Looper.onMain=false;android.os.SystemClock.now=0;android.os.SystemClock.step=0;}
 public static MediaCodec createDecoderByType(String mime){if(mode.equals("createFail"))throw new IllegalStateException("create");created++;last=new MediaCodec();last.requestedMime=mime;return last;}
 public void configure(MediaFormat f,Object surface,Object crypto,int flags){configured++;configuredFormat=f;verify(surface==null&&crypto==null&&flags==0,"decoder configure arguments");verify(f==MediaExtractor.last.track&&f.getByteBuffer("csd-0")==MediaExtractor.last.csd&&f.getInteger("aac-profile")==42,"CSD/profile retained");verify(f.getInteger(MediaFormat.KEY_PCM_ENCODING)==2,"request PCM16");if(mode.equals("configureFail"))throw new IllegalStateException("configure");}
 public void start(){starts++;if(mode.equals("startFail"))throw new IllegalStateException("start");}
 public int dequeueInputBuffer(long t){verify(t==10000,"bounded input timeout");if(mode.equals("dequeueFail"))throw new IllegalStateException("dequeue");return mode.equals("inputStatus")?-99:mode.equals("inputStall")?-1:0;}
 public ByteBuffer getInputBuffer(int i){verify(i==0,"input index");return mode.equals("missingInput")?null:ByteBuffer.allocate(inputCapacity);}
 public void queueInputBuffer(int i,int offset,int n,long pts,int flags){verify(i==0&&offset==0,"input offset/index");if((flags&BUFFER_FLAG_END_OF_STREAM)!=0){verify(n==0&&flags==4,"empty input EOS");eosQueued++;eosSeen=true;packets.add(-1);}else{verify(flags==0&&n==MediaExtractor.size,"extractor flags not forwarded as codec flags");inputPts.add(pts);queued++;packets.add(queued-1);}}
 public MediaFormat getOutputFormat(){formatCalls++;int r=rate;if(mode.equals("formatShift")&&emitted>0)r=rate*2;if(mode.equals("formatBefore")&&formatEvents==1)r=8000;MediaFormat f=MediaFormat.createAudioFormat(mode.equals("wrongMime")?"audio/mpeg":"audio/raw",r,channels);if(hasEncoding)f.setInteger(MediaFormat.KEY_PCM_ENCODING,encoding);if(mode.equals("missingRate"))f.removeKey(MediaFormat.KEY_SAMPLE_RATE);return f;}
 public int dequeueOutputBuffer(BufferInfo info,long t){verify(t==10000,"bounded output timeout");outputPolls++;
 if(mode.equals("outputStatus"))return -99;
 if(mode.equals("formatSpam")&&formatEvents++<9)return -2;
 if(!mode.equals("noFormat")&&formatEvents==0){formatEvents++;return -2;}
 if(mode.equals("formatBefore")&&formatEvents==1){formatEvents++;return -2;}
 if((mode.equals("formatShift")||mode.equals("formatSame"))&&emitted>0&&!extraEvent){extraEvent=true;return -2;}
 if(mode.equals("buffersChanged")&&!extraEvent){extraEvent=true;return -3;}
 if(mode.equals("config")&&!extraEvent){extraEvent=true;info.offset=0;info.size=3;info.flags=2;info.presentationTimeUs=-1;output=ByteBuffer.wrap(new byte[]{99,98,97});returned++;return 0;}
 if(packets.isEmpty())return -1;
 int packet=packets.remove();if(packet<0&&mode.equals("noEOS"))return -1;
 info.offset=mode.equals("negativeOffset")?-1:3;info.flags=packet<0?4:0;
 int n=packet<0?0:pcmBytes;if(mode.equals("empty"))n=0;
 if(mode.equals("earlyEOS"))info.flags=4;
 info.size=mode.equals("negativeSize")?-1:mode.equals("oversize")?1048577:n;
 long step=outputStep>=0?outputStep:(long)pcmBytes/(channels>0?channels*2:2)*1000000/Math.max(rate,1);
 info.presentationTimeUs=mode.equals("negativePTS")?-1:outputBase+(long)emitted*step;
 if(mode.equals("regressPTS")&&emitted>1)info.presentationTimeUs=outputBase+(long)(emitted-1)*step-1;
 if(mode.equals("longOffset"))info.offset=Integer.MAX_VALUE;
 output=ByteBuffer.allocate(Math.max(0,n)+6);for(int j=0;j<n;j++)output.put(j+3,(byte)(packet*17+j));
 // Nonzero position and short limit force production to use a cleared duplicate with info bounds.
 output.position(Math.min(1,output.capacity()));output.limit(Math.min(2,output.capacity()));
 if(packet>=0)emitted++;returned++;if(cancelAfterDequeue)android.os.SystemClock.now=30000;return 0;
 }
 public ByteBuffer getOutputBuffer(int i){verify(i==0,"output index");if(mode.equals("missingOutput"))return null;if(mode.equals("hugeOutput"))return ByteBuffer.allocate(1048577);if(mode.equals("shortOutput"))return ByteBuffer.allocate(2);return output;}
 public void releaseOutputBuffer(int i,boolean render){verify(i==0&&!render,"release without rendering");outputReleases++;if(failOutputRelease)throw new IllegalStateException("output release");}
 public void stop(){stops++;if(failStop)throw new IllegalStateException("stop");}
 public void release(){releases++;if(failRelease)throw new IllegalStateException("codec release");}
 public static final class BufferInfo {public int offset,size,flags;public long presentationTimeUs;}
}''',
    }
    with tempfile.TemporaryDirectory(prefix='blackearstud-audio-decode-') as temp:
        work = Path(temp)
        classes = work / 'classes'
        classes.mkdir()
        java = []
        for name, text in stubs.items():
            path = work / 'src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding='utf-8')
            java.append(str(path))
        subprocess.run(['javac', '-d', str(classes)] + java, check=True, timeout=120)
        cp = os.pathsep.join([str(classes), stdlib, annotations])
        compiler_cp = os.pathsep.join([compiler, stdlib, coroutines, annotations, reflect])
        production = root / 'app/src/main/java/com/luckycry/blackearstud/payment/PaymentAudioDecode80.kt'
        tests = root / 'tests/payment-audio-decode.test.kt'
        subprocess.run(['java', '-Xmx512m', '-cp', compiler_cp,
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(classes),
                        str(production), str(tests)], check=True, timeout=180)
        subprocess.run(['java', '-Xmx512m', '-cp', cp,
                        'com.luckycry.blackearstud.payment.Payment_audio_decode_testKt'],
                       check=True, timeout=120)
    print('REAL PaymentAudioDecode80.kt compiled with Kotlin 2.4.20; '
          'synthetic Android decoder substitutes, not actual codec/audio/device/financial verification')


if __name__ == '__main__':
    main()
