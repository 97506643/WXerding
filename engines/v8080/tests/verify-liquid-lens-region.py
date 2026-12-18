#!/usr/bin/env python3
"""Compile and property-test the actual contour/backdrop ROI pure cores; no Android/view/capture."""
from pathlib import Path
import argparse, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
root=Path(__file__).resolve().parents[1];work=Path(tempfile.mkdtemp(prefix='blackearstud-lens-region-'));out=work/'classes';out.mkdir()
def jar(group,name,version):
 hits=list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
 if len(hits)!=1:raise RuntimeError(f'Expected one {name}-{version} jar, found {hits}')
 return str(hits[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
compiler=':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,ann,
 jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')])
test=work/'LensRegionTest.kt';test.write_text(r'''import com.luckycry.blackearstud.core.LiquidLensContour as C
import com.luckycry.blackearstud.core.LiquidBackdropRegion as R
import kotlin.math.abs
private var checks=0
private fun ck(v:Boolean,m:String){checks++;kotlin.check(v){m}}
private fun bez(c:C.Cubic,t:Float):C.Point {val u=1f-t;val a=u*u*u;val b=3*u*u*t;val d=3*u*t*t;val e=t*t*t;return C.Point(a*c.from.x+b*c.c1.x+d*c.c2.x+e*c.to.x,a*c.from.y+b*c.c1.y+d*c.c2.y+e*c.to.y)}
private fun tangent(c:C.Cubic,end:Boolean):C.Point=if(end)C.Point(c.to.x-c.c2.x,c.to.y-c.c2.y)else C.Point(c.c1.x-c.from.x,c.c1.y-c.from.y)
fun main(){
 val rects=listOf(1f to 60f,2f to 44f,14f to 48f,30f to 64f,180f to 64f,400f to 120f,900f to 240f)
 for((w,h) in rects)for(bend in listOf(-1f,-.75f,-.2f,0f,.25f,.9f,1f)){
  val cs=C.segments(17f,23f,17f+w,23f+h,bend);ck(cs.size==8,"capsule has all 8 cubic arcs/lines")
  ck(cs.first().from==cs.last().to,"contour closes exactly")
  for(i in cs.indices){
   val c=cs[i];ck(c.from.x in 17f..17f+w&&c.from.y in 23f..23f+h&&c.c1.x in 17f..17f+w&&c.c1.y in 23f..23f+h&&c.c2.x in 17f..17f+w&&c.c2.y in 23f..23f+h&&c.to.x in 17f..17f+w&&c.to.y in 23f..23f+h,"control bounds $w x $h bend=$bend")
   for(k in 0..32){val q=bez(c,k/32f);ck(q.x>=17f-.002&&q.x<=17f+w+.002&&q.y>=23f-.002&&q.y<=23f+h+.002,"sample curve in lens box")}
   val n=cs[(i+1)%cs.size];ck(c.to==n.from,"joined endpoint")
   val a=tangent(c,true);val z=tangent(n,false);val al=a.x*a.x+a.y*a.y;val zl=z.x*z.x+z.y*z.y
   // Degenerate straights are expected for a circular capsule; neighboring nonzero tangents must not reverse/cusp.
   if(al>1e-7f&&zl>1e-7f){val cross=abs(a.x*z.y-a.y*z.x);val dot=a.x*z.x+a.y*z.y;ck(cross<=maxOf(al,zl)*.08f&&dot>=-1e-6f,"C1 tangent direction at seam")}
  }
 }
 val symmetric=C.segments(0f,0f,120f,50f,0f)
 val points=symmetric.flatMap{listOf(it.from,it.c1,it.c2,it.to)}
 for(p in points){
  ck(points.any{abs(it.x-(120f-p.x))<.002f&&abs(it.y-p.y)<.002f},"horizontal reflection symmetry")
  ck(points.any{abs(it.y-(50f-p.y))<.002f&&abs(it.x-p.x)<.002f},"vertical reflection symmetry")
 }
 // Correct source ROI is an exact, complete visible strip. It must never stretch a clipped partial intersection.
 val strip=R.Box(100,2200,1100,2300);val page=R.Box(0,100,1200,2400);val visible=R.Box(0,0,1200,2560);val decor=visible
 val exact=R.plan(strip,page,visible,decor)!!;ck(exact.source==R.Box(100,2100,1100,2200),"window coordinates translate to page-local crop")
 ck(exact.width<=480&&exact.height<=128&&exact.width.toLong()*exact.height<=61440,"destination side/pixel budget")
 ck(R.plan(strip,R.Box(101,100,1200,2400),visible,decor)==null,"partial page coverage rejected")
 ck(R.plan(strip,page,R.Box(100,2201,1100,2400),decor)==null,"partial visible-window coverage rejected")
 ck(R.plan(strip,page,visible,R.Box(0,0,1099,2560))==null,"partial decor coverage rejected")
 ck(R.plan(R.Box(-100,100,300,200),R.Box(-150,0,500,300),R.Box(-150,0,500,300),R.Box(-150,0,500,300))?.source==R.Box(50,100,450,200),"negative window origin is valid when exact crop is fully covered")
 ck(R.plan(R.Box(0,0,4097,10),R.Box(0,0,5000,20),R.Box(0,0,5000,20),R.Box(0,0,5000,20))==null,"source width limit")
 ck(R.plan(R.Box(0,0,100,513),R.Box(0,0,200,600),R.Box(0,0,200,600),R.Box(0,0,200,600))==null,"source height limit")
 ck(R.plan(R.Box(0,0,2000,800),R.Box(0,0,3000,1000),R.Box(0,0,3000,1000),R.Box(0,0,3000,1000))==null,"source pixel budget")
 ck(R.plan(R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,1),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,10),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,10),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,10))==null,"long source width checked before allocation")
 ck(R.plan(R.Box(Int.MAX_VALUE-2,0,Int.MAX_VALUE,10),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,20),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,20),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,20))==null,"relative source coordinate overflow rejected")
 ck(R.plan(R.Box(1,1,1,2),R.Box(0,0,20,20),R.Box(0,0,20,20),R.Box(0,0,20,20))==null,"zero-width crop rejected")
   ck(R.plan(R.Box(0,0,4096,512),R.Box(0,0,4096,512),R.Box(0,0,4096,512),R.Box(0,0,4096,512))==null,"area budget independently rejects otherwise valid side limits")
  for(d in listOf(1f,2f,3.5f))for(b in listOf(-1f,0f,1f)){
   val width=120f*d;val height=64f*d;val inset=4f*d
   for(c in C.segments(inset,inset,width-inset,height-inset,b))for(k in 0..32){
    val q=bez(c,k/32f)
    ck(q.y-0.625f*d>=0f&&q.y+2f*d+0.625f*d<height,"stroke plus shifted shadow stays inside navigation clip")
   }
  }
  val random=kotlin.random.Random(20)
  repeat(500){
   val width=random.nextInt(1,4097);val height=random.nextInt(1,513)
   val x=random.nextInt(-2000,2000);val y=random.nextInt(-2000,2000)
   val strip=R.Box(x,y,x+width,y+height);val plan=R.plan(strip,strip,strip,strip)
   if(width.toLong()*height>1_572_864)ck(plan==null,"random source area bounded")
   else {ck(plan!=null,"random exact covered region accepted");plan!!
    ck(plan.width in 1..480&&plan.height in 1..128&&plan.width.toLong()*plan.height<=61_440,"random output allocation bounded")
    ck(plan.source==R.Box(0,0,width,height),"random negative/nonzero origins map to exact source")
   }
  }
  println("PASS $checks actual contour/ROI geometry assertions; no Android Views, PixelCopy, page pixels, user data or rendering")
}''')
subprocess.run(['java','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',f'{stdlib}:{ann}','-d',str(out),str(root/'app/src/main/java/com/luckycry/blackearstud/core/LiquidLensContour.kt'),str(root/'app/src/main/java/com/luckycry/blackearstud/core/LiquidBackdropRegion.kt'),str(test)],check=True)
subprocess.run(['java','-cp',f'{out}:{stdlib}:{ann}','LensRegionTestKt'],check=True)
print('Compiled the actual LiquidLensContour.kt and LiquidBackdropRegion.kt in',work)
