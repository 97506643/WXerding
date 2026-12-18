#!/usr/bin/env python3
"""Compile actual animated Drawable/Motion with recording Android substitutes. Not raster/GPU/device tests."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
r=Path(__file__).resolve().parents[1];w=Path(tempfile.mkdtemp(prefix='blackearstud-lens-drawable-'));out=w/'classes';out.mkdir()
def jar(g,n,v):
 x=list((a.cache/g/n/v).glob(f'*/{n}-{v}.jar'));assert len(x)==1,(n,x);return str(x[0])
def put(n,s):
 f=w/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);return str(f)
files=[]
files.append(put('Graphics.kt',r'''package android.graphics
open class Shader {enum class TileMode {CLAMP}}
class LinearGradient(x0:Float,y0:Float,x1:Float,y1:Float,val colors:IntArray,positions:FloatArray?,tileMode:Shader.TileMode):Shader()
class Bitmap
class ColorFilter
object Color {const val WHITE:Int=-1;const val TRANSPARENT:Int=0}
object PixelFormat {const val TRANSLUCENT=-3}
class Paint(flags:Int){companion object{const val ANTI_ALIAS_FLAG=1};enum class Style{STROKE,FILL};var style=Style.FILL;var shader:Shader?=null;var color:Int=0;var strokeWidth=0f;var alpha=255;var colorFilter:ColorFilter?=null}
class Rect(var left:Int=0,var top:Int=0,var right:Int=400,var bottom:Int=60)
class RectF(var left:Float=0f,var top:Float=0f,var right:Float=0f,var bottom:Float=0f){fun set(l:Float,t:Float,r:Float,b:Float){left=l;top=t;right=r;bottom=b};fun width()=right-left;fun height()=bottom-top;fun centerX()=(left+right)*.5f}
class Path {val points=mutableListOf<Float>();fun reset(){points.clear()};fun moveTo(x:Float,y:Float){points+=listOf(x,y)};fun cubicTo(a:Float,b:Float,c:Float,d:Float,e:Float,f:Float){points+=listOf(a,b,c,d,e,f)};fun close(){};fun set(p:Path){points.clear();points.addAll(p.points)};fun offset(x:Float,y:Float){for(i in points.indices)points[i]+=if(i%2==0)x else y}}
class Canvas(val isHardwareAccelerated:Boolean=false){var drawCalls=0;var translated=0;val shaders=mutableListOf<Shader?>();fun save()=1;fun clipRect(r:Rect){};fun translate(x:Float,y:Float){translated++};fun drawRoundRect(r:RectF,rx:Float,ry:Float,p:Paint){drawCalls++;shaders+=p.shader};fun drawPath(path:Path,p:Paint){drawCalls++;shaders+=p.shader};fun drawOval(r:RectF,p:Paint){drawCalls++;shaders+=p.shader};fun clipPath(path:Path){};fun restoreToCount(v:Int){}}
'''))
files.append(put('Drawable.kt',r'''package android.graphics.drawable
import android.graphics.*
abstract class Drawable {val bounds=Rect();var invalidations=0;fun invalidateSelf(){invalidations++};abstract fun draw(c:Canvas);abstract fun setAlpha(a:Int);abstract fun setColorFilter(f:ColorFilter?);abstract fun getOpacity():Int;open fun setVisible(v:Boolean,restart:Boolean)=true}
'''))
files.append(put('Animator.kt',r'''package android.animation
open class Animator
open class AnimatorListenerAdapter {open fun onAnimationEnd(animation:Animator){};open fun onAnimationCancel(animation:Animator){}}
class ValueAnimator:Animator(){var duration=0L;var interpolator:Any?=null;var animatedValue:Any=0f;var cancelled=false;val updates=mutableListOf<(ValueAnimator)->Unit>();val listeners=mutableListOf<AnimatorListenerAdapter>();fun addUpdateListener(f:(ValueAnimator)->Unit){updates+=f};fun addListener(l:AnimatorListenerAdapter){listeners+=l};fun start(){all+=this;advance(0f)};fun advance(v:Float){animatedValue=v;updates.toList().forEach{it(this)};if(v==1f)listeners.toList().forEach{it.onAnimationEnd(this)}};fun removeAllUpdateListeners(){updates.clear()};fun removeAllListeners(){listeners.clear()};fun cancel(){cancelled=true;listeners.toList().forEach{it.onAnimationCancel(this)};listeners.toList().forEach{it.onAnimationEnd(this)}};companion object {val all=mutableListOf<ValueAnimator>();fun ofFloat(a:Float,b:Float)=ValueAnimator()}}
'''))
files.append(put('Interpolator.kt','package android.view.animation\nclass LinearInterpolator'))
files.append(put('Material.kt',r'''package com.luckycry.blackearstud.xposed
import android.graphics.*
interface LiquidGlassMaterial{fun setBackdrop(b:Bitmap?,w:Float,h:Float);fun draw(c:Canvas,p:Path,r:RectF,b:Float,n:Boolean)}
object LiquidGlassMaterials {var fail=false;var calls=0;var frame:Bitmap?=null;fun create():LiquidGlassMaterial?=object:LiquidGlassMaterial{override fun setBackdrop(b:Bitmap?,w:Float,h:Float){frame=b};override fun draw(c:Canvas,p:Path,r:RectF,b:Float,n:Boolean){calls++;if(fail)throw IllegalArgumentException("synthetic GPU failure")}}}
'''))
files.append(put('Test.kt',r'''package com.luckycry.blackearstud.xposed
import android.animation.ValueAnimator
import android.graphics.*
import com.luckycry.blackearstud.core.LiquidLensMotion
import kotlin.math.abs
var checks=0
fun ok(v:Boolean,m:String){checks++;check(v){m}}
fun field(d:Any,n:String):Any?=d.javaClass.getDeclaredField(n).apply{isAccessible=true}.get(d)
private fun pose(d:Any)=field(d,"pose") as LiquidLensMotion.Pose
fun main(){
 val l=floatArrayOf(0f,100f,200f,300f);val r=floatArrayOf(100f,200f,300f,400f)
 val d=LiquidGlassBottomBarDrawable();d.configure(400,60,1f,false,l,r,0)
 val c=Canvas();d.draw(c);ok(c.drawCalls>=9,"first draw renders all visual layers");ok(c.shaders[0]!=null&&c.shaders[2]!=null,"first palette initialized");ok(ValueAnimator.all.isEmpty(),"first appearance must not animate")
 d.configure(400,60,1f,false,l,r,3);val a=ValueAnimator.all.last();ok(a.duration==390L,"bounded transition duration")
 a.advance(.5f);val mid=pose(d);ok(mid.center>50f&&mid.center<350f,"motion crosses intermediate positions");ok(mid.width>100f,"liquid stretch is nonzero")
 d.configure(400,60,1f,false,l,r,1);val b=ValueAnimator.all.last();ok(a.cancelled&&a.updates.isEmpty()&&a.listeners.isEmpty(),"old animator callbacks removed")
 ok(abs(pose(d).center-mid.center)<.001f,"rapid selection starts at displayed pose")
 a.advance(1f);ok(abs(pose(d).center-mid.center)<.001f,"late old frame cannot move new lens")
 b.advance(1f);ok(pose(d)==LiquidLensMotion.Pose(100f,200f),"exact endpoint settles")
 d.configure(400,60,1f,false,l,r,2);val stop=ValueAnimator.all.last();stop.advance(.25f);d.stop();ok(stop.cancelled,"stop cancels animator");ok(pose(d)==LiquidLensMotion.Pose(200f,300f),"stop settles selected slot")
 d.configure(400,60,1f,true,l,r,0);val resize=ValueAnimator.all.last();d.configure(800,120,2f,true,l.map{it*2}.toFloatArray(),r.map{it*2}.toFloatArray(),0);ok(resize.cancelled,"resize cancels old animation");ok(pose(d).right==200f,"resized slot updates")
 d.configure(800,120,2f,true,floatArrayOf(10f,210f,410f,610f),floatArrayOf(210f,410f,610f,800f),0);ok(pose(d).left==10f,"same-index layout change repositions")
 d.configure(800,120,2f,true,l.map{it*2}.toFloatArray(),r.map{it*2}.toFloatArray(),0)
 d.configure(800,120,2f,true,l.map{it*2}.toFloatArray(),r.map{it*2}.toFloatArray(),1);val hide=ValueAnimator.all.last();d.setVisible(false,false);ok(hide.cancelled,"hidden drawable stops animation")
 d.setAlpha(71);val p=field(d,"trackPaint") as Paint;ok(p.alpha==71,"drawable alpha propagated");val f=ColorFilter();d.setColorFilter(f);ok(p.colorFilter===f,"drawable color filter propagated")
 val before=pose(d);d.configure(0,0,1f,false,l,r,0);ok(pose(d)==before,"invalid dimensions ignored")
 val hw=Canvas(true);val initialCalls=LiquidGlassMaterials.calls;d.draw(hw);ok(LiquidGlassMaterials.calls==initialCalls,"alpha/filter suppress material")
 d.setAlpha(255);d.setColorFilter(null);d.draw(hw);ok(LiquidGlassMaterials.calls>initialCalls,"hardware material is actually reached")
 LiquidGlassMaterials.fail=true;d.draw(hw);val calls=LiquidGlassMaterials.calls;d.draw(hw);ok(LiquidGlassMaterials.calls==calls,"material failure disables shader permanently")
 LiquidGlassMaterials.fail=false
 val page=LiquidGlassBottomBarDrawable();page.configure(400,60,1f,false,l,r,0)
 page.configure(400,60,1f,false,l,r,3);val pending=ValueAnimator.all.last()
 page.followPage(0,.5f);ok(pending.cancelled,"native page progress cancels independent timer")
 ok(kotlin.math.abs(pose(page).center-100f)<.001f,"native half-page keeps exact intermediate center")
 ok(page.wantsBackdrop,"scrolling requests transient backdrop")
 val atHalf=pose(page);page.configure(400,60,1f,false,l,r,1)
 ok(pose(page)==atHalf,"selection refresh does not override active page progress")
 page.followPage(1,0f);ok(pose(page)==LiquidLensMotion.Pose(100f,200f)&&!page.wantsBackdrop,"page endpoint settles without timer")
 page.followPage(3,.5f);ok(pose(page)==LiquidLensMotion.Pose(100f,200f),"invalid last-page offset ignored")
 val frame=Bitmap();page.setBackdrop(frame);ok(LiquidGlassMaterials.frame===frame,"transient image forwarded to material")
 var cleared=0;page.onMotionFinished={cleared++};page.stop()
 ok(LiquidGlassMaterials.frame==null&&cleared==1,"stop detaches image and notifies sampler exactly once")
 page.followPage(1,.5f);page.configure(800,120,2f,false,l.map{it*2}.toFloatArray(),r.map{it*2}.toFloatArray(),2)
 ok(!page.wantsBackdrop&&cleared==2&&pose(page).left==400f,"geometry reset clears source and page-follow state")
 println("PASS $checks actual Drawable lifecycle/recording assertions; Android animator/canvas/material substitutes, NOT GPU or device rendering")
}'''))
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0');compiler=[jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]
actual=[r/'app/src/main/java/com/luckycry/blackearstud/core/LiquidLensContour.kt',r/'app/src/main/java/com/luckycry/blackearstud/core/LiquidLensMotion.kt',r/'app/src/main/java/com/luckycry/blackearstud/xposed/LiquidGlassBottomBarDrawable.kt']
subprocess.run(['java','-cp',':'.join(compiler),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-nowarn','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',f'{stdlib}:{ann}','-d',str(out),*files,*map(str,actual)],check=True)
subprocess.run(['java','-cp',f'{out}:{stdlib}:{ann}','com.luckycry.blackearstud.xposed.TestKt'],check=True)
print('Compiled actual Drawable and Motion:',w)
