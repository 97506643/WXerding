#!/usr/bin/env python3
"""Compile and exercise the real pure liquid-lens motion core on JVM samples only."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
root=Path(__file__).resolve().parents[1];work=Path(tempfile.mkdtemp(prefix='blackearstud-lens-motion-'));out=work/'classes';out.mkdir()
def jar(group,name,version):
 hits=list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
 if len(hits)!=1:raise RuntimeError(f'Expected one cached {name}-{version} jar')
 return str(hits[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
test=work/'LensMotionTest.kt'
test.write_text(r'''import com.luckycry.blackearstud.core.LiquidLensMotion as Motion
import kotlin.math.abs
private var checks=0
private fun check(v:Boolean,m:String){checks++;kotlin.check(v){m}}
fun main(){
 val width=400f;val a=Motion.Pose(25f,75f);val b=Motion.Pose(225f,275f)
 val start=Motion.sample(a,b,0f,width);check(start.pose==a && start.bend==0f,"start endpoint must be exact")
 val end=Motion.sample(a,b,1f,width);check(end.pose==b && end.bend==0f,"end endpoint must be exact")
 var sawBend=false;var previous=Float.NEGATIVE_INFINITY
 for(i in 0..100){
  val f=Motion.sample(a,b,i/100f,width);val p=f.pose
  check(p.left>=-0.001f && p.right<=width+.001f && p.width>0f,"forward lens remains bounded")
  check(p.width<=width+0.001f,"lens width cannot exceed strip")
  if(i in 1..99 && abs(f.bend)>.001f)sawBend=true
  check(p.center+.001f>=previous,"monotonic forward movement");previous=p.center
 }
 check(sawBend,"tab movement should deform the liquid lens mid-transition")
 val backwards=Motion.sample(Motion.Pose(325f,375f),Motion.Pose(25f,75f),.5f,width)
 check(backwards.pose.left>=0f && backwards.pose.right<=width && backwards.bend<0f,"reverse movement bends in opposite direction")
 check(runCatching{Motion.sample(a,b,Float.NaN,width)}.isFailure,"NaN progress is rejected")
 check(runCatching{Motion.safe(Motion.Pose(Float.NaN,1f),width)}.isFailure,"non-finite geometry is rejected")
 check(runCatching{Motion.safe(a,0f)}.isFailure,"zero-size track is rejected")
 for(w in listOf(176f,400f,1200f))for(i in 0..3)for(j in 0..3){
   val slot=w/4;val begin=Motion.Pose(i*slot,(i+1)*slot);val finish=Motion.Pose(j*slot,(j+1)*slot)
   check(Motion.sample(begin,finish,0f,w).pose==begin,"exact start")
   check(Motion.sample(begin,finish,1f,w).pose==finish,"exact end")
   for(k in 0..100){val state=Motion.sample(begin,finish,k/100f,w)
    check(state.pose.left>=-.001f&&state.pose.right<=w+.001f&&state.pose.width>0,"all routes bounded")
    check(state.bend.isFinite()&&abs(state.bend)<=1f,"bounded bend")
   }
  }
  check(runCatching{Motion.safe(Motion.Pose(-Float.MAX_VALUE,Float.MAX_VALUE),width)}.isFailure,"overflow width rejected")
  println("PASS $checks actual liquid lens geometry assertions; pure JVM only, NOT Android/GPU/device rendering")
}''')
cp=f'{stdlib}:{ann}'
subprocess.run(['java','-cp',':'.join([compiler,stdlib,coroutines,ann,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',cp,'-d',str(out),str(root/'app/src/main/java/com/luckycry/blackearstud/core/LiquidLensMotion.kt'),str(test)],check=True)
subprocess.run(['java','-cp',f'{out}:{stdlib}:{ann}','LensMotionTestKt'],check=True)
print('Compiled actual LiquidLensMotion.kt in',work)
