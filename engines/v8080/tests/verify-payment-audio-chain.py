#!/usr/bin/env python3
"""Compile four REAL audio preparation sources as one offline data chain.
Generated Android substitutes emit synthetic PCM/AMR, NOT real decoding/encoding/audio/device tests.
No SoundPicker/URI authorization, APK/JNI, host, WeChat, phone, network or financial API runs.
"""
from pathlib import Path
import argparse, ast, hashlib, json, os, subprocess, tempfile


def literal_stubs(path):
    # Read dictionary constants only: do not import/execute either existing test launcher.
    tree=ast.parse(path.read_text())
    found=[n.value for n in ast.walk(tree) if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='stubs' for t in n.targets)]
    assert len(found)==1
    return ast.literal_eval(found[0])


def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True)
    args=p.parse_args();root=Path(__file__).resolve().parents[1]
    production=root/'app/src/main/java/com/luckycry/blackearstud/payment'
    names=['PaymentAudioDecode80.kt','PaymentPcmWave.kt','PaymentAmrEncoder.kt','PaymentAmrNb.kt']
    before={n:hashlib.sha256((production/n).read_bytes()).hexdigest() for n in names}
    dec=literal_stubs(root/'tests/verify-payment-audio-decode.py')
    enc=literal_stubs(root/'tests/verify-payment-amr-encoder.py')
    stubs={k:v for k,v in dec.items() if k!='android/media/MediaCodec.java'}
    # Reuse the reviewed fake state machines under distinct names, with an explicit facade
    # selecting createDecoderByType vs createEncoderByType. No production class is substituted.
    decoder=dec['android/media/MediaCodec.java'].replace('MediaCodec','DecoderCodec')
    old='for(int j=0;j<n;j++)output.put(j+3,(byte)(packet*17+j));'
    assert old in decoder
    decoder=decoder.replace(old,'for(int j=0;j<n;j++){int ch=(j/2)%Math.max(channels,1);int value=channels==1?1234:(ch==0?3000:-1000);output.put(j+3,(byte)((j%2)==0?value:(value>>8)));}')
    encoder=enc['android/media/MediaCodec.java'].replace('MediaCodec','EncoderCodec')
    encoder=encoder.replace('public final ArrayList<Long> pts=', 'public final java.io.ByteArrayOutputStream receivedPcm=new java.io.ByteArrayOutputStream();private ByteBuffer lastInput; public final ArrayList<Long> pts=')
    old='public ByteBuffer getInputBuffer(int i){if(mode.equals("missingInput"))return null;return ByteBuffer.allocate(mode.equals("smallInput")?319:mode.equals("hugeInput")?1048577:320);}'
    assert old in encoder
    encoder=encoder.replace(old,'public ByteBuffer getInputBuffer(int i){if(mode.equals("missingInput"))return null;return lastInput=ByteBuffer.allocate(mode.equals("smallInput")?319:mode.equals("hugeInput")?1048577:320);}')
    old='pts.add(time);queued++;queue.add(flags);'
    assert old in encoder
    encoder=encoder.replace(old,'receivedPcm.write(lastInput.array(),0,size);pts.add(time);queued++;queue.add(flags);')
    stubs['android/media/DecoderCodec.java']=decoder
    stubs['android/media/EncoderCodec.java']=encoder
    fmt=stubs['android/media/MediaFormat.java']
    fmt=fmt.replace('public static final String KEY_MIME=', 'public static final String KEY_BIT_RATE="bitrate",KEY_MAX_INPUT_SIZE="max-input-size";public static final String KEY_MIME=')
    stubs['android/media/MediaFormat.java']=fmt
    # HE-AAC-like metadata/output-rate mismatch, only synthetic PCM, not an AAC decoder.
    stubs['android/media/MediaExtractor.java']=stubs['android/media/MediaExtractor.java'].replace('createAudioFormat(mime,44100,2)','createAudioFormat(mime,22050,2)')
    stubs['android/media/MediaCodec.java']='''package android.media;import java.nio.*;public final class MediaCodec {
 public static final int CONFIGURE_FLAG_ENCODE=1,BUFFER_FLAG_END_OF_STREAM=4,BUFFER_FLAG_CODEC_CONFIG=2,INFO_TRY_AGAIN_LATER=-1,INFO_OUTPUT_FORMAT_CHANGED=-2,INFO_OUTPUT_BUFFERS_CHANGED=-3;
 public static void verify(boolean b,String s){DecoderCodec.verify(b,s);}private DecoderCodec d;private EncoderCodec e;
 public static MediaCodec createDecoderByType(String m){MediaCodec c=new MediaCodec();c.d=DecoderCodec.createDecoderByType(m);return c;}
 public static MediaCodec createEncoderByType(String m){MediaCodec c=new MediaCodec();c.e=EncoderCodec.createEncoderByType(m);return c;}
 public void configure(MediaFormat f,Object s,Object x,int flags){if(d!=null)d.configure(f,s,x,flags);else e.configure(f,s,x,flags);}
 public void start(){if(d!=null)d.start();else e.start();}public int dequeueInputBuffer(long t){return d!=null?d.dequeueInputBuffer(t):e.dequeueInputBuffer(t);}
 public ByteBuffer getInputBuffer(int i){return d!=null?d.getInputBuffer(i):e.getInputBuffer(i);}
 public void queueInputBuffer(int i,int o,int n,long p,int f){if(d!=null)d.queueInputBuffer(i,o,n,p,f);else e.queueInputBuffer(i,o,n,p,f);}
 public MediaFormat getOutputFormat(){return d!=null?d.getOutputFormat():e.getOutputFormat();}
 public int dequeueOutputBuffer(BufferInfo i,long t){int n;if(d!=null){DecoderCodec.BufferInfo b=new DecoderCodec.BufferInfo();n=d.dequeueOutputBuffer(b,t);i.offset=b.offset;i.size=b.size;i.flags=b.flags;i.presentationTimeUs=b.presentationTimeUs;}else{EncoderCodec.BufferInfo b=new EncoderCodec.BufferInfo();n=e.dequeueOutputBuffer(b,t);i.offset=b.offset;i.size=b.size;i.flags=b.flags;i.presentationTimeUs=b.presentationTimeUs;}return n;}
 public ByteBuffer getOutputBuffer(int i){return d!=null?d.getOutputBuffer(i):e.getOutputBuffer(i);}
 public void releaseOutputBuffer(int i,boolean r){if(d!=null)d.releaseOutputBuffer(i,r);else e.releaseOutputBuffer(i,r);}
 public void stop(){if(d!=null)d.stop();else e.stop();}public void release(){if(d!=null)d.release();else e.release();}
 public static final class BufferInfo{public int offset,size,flags;public long presentationTimeUs;}
}'''
    def artifact(group,name,version):
        hits=list((args.cache/group/name/version).glob(f'*/{name}-{version}.jar'));assert len(hits)==1
        return str(hits[0])
    std=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
    ann=artifact('org.jetbrains','annotations','13.0')
    compiler=os.pathsep.join([artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')])
    with tempfile.TemporaryDirectory(prefix='blackearstud-audio-chain-') as tmp:
        work=Path(tmp);classes=work/'classes';classes.mkdir();java=[]
        for name,text in stubs.items():
            f=work/'src'/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);java.append(str(f))
        subprocess.run(['javac','-d',str(classes),*java],check=True,timeout=120)
        cp=os.pathsep.join([str(classes),std,ann])
        subprocess.run(['java','-Xmx512m','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(classes),*[str(production/n) for n in names],str(root/'tests/payment-audio-chain.test.kt')],check=True,timeout=180)
        subprocess.run(['java','-Xmx512m','-cp',cp,'com.luckycry.blackearstud.payment.Payment_audio_chain_testKt'],check=True,timeout=120)
    assert before=={n:hashlib.sha256((production/n).read_bytes()).hexdigest() for n in names}
    print('REAL decoder -> PCM resampler -> AMR encoder -> framing parser compiled together; synthetic Android substitutes, NOT actual codec/audio/device/financial verification. Production sources unchanged.')

if __name__=='__main__':main()
