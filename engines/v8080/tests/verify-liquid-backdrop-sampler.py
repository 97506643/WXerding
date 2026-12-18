#!/usr/bin/env python3
"""Compile actual Sampler/Region against synthetic Android raster/lifecycle substitutes; no device/GPU proof."""
from pathlib import Path
import argparse
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True)
a = p.parse_args()
r = Path(__file__).resolve().parents[1]
w = Path(tempfile.mkdtemp(prefix='blackearstud-backdrop-sampler-'))
out = w / 'classes'
out.mkdir()

def jar(group, name, version):
    matches = list((a.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    assert len(matches) == 1, (name, matches)
    return str(matches[0])

def put(name, text):
    target = w / name
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(text)
    return str(target)

files = []
files.append(put('Graphics.kt', r'''package android.graphics
import kotlin.math.ceil
import kotlin.math.floor
object Color {const val TRANSPARENT=0;const val WHITE=-1;fun alpha(c:Int)=c ushr 24}
class Matrix {var isIdentity=true}
class Rect(var left:Int=0,var top:Int=0,var right:Int=0,var bottom:Int=0) {
 fun set(l:Int,t:Int,r:Int,b:Int){left=l;top=t;right=r;bottom=b}
}
class Bitmap private constructor(val width:Int,val height:Int) {
 enum class Config {ARGB_8888}
 val pixels=IntArray(width*height);var isRecycled=false;var eraseCalls=0;var recycleCalls=0
 fun eraseColor(color:Int){check(!isRecycled);eraseCalls++;pixels.fill(color)}
 fun getPixel(x:Int,y:Int):Int {check(!isRecycled);return pixels[y*width+x]}
 fun recycle(){recycleCalls++;isRecycled=true}
 companion object {val all=mutableListOf<Bitmap>();fun createBitmap(w:Int,h:Int,c:Config):Bitmap {
  require(w>0&&h>0);return Bitmap(w,h).also{all+=it}
 }}
}
class Canvas(val bitmap:Bitmap) {
 val width get()=bitmap.width;val height get()=bitmap.height
 var sx=1f;var sy=1f;var tx=0f;var ty=0f
 var clipLeft=0f;var clipTop=0f;var clipRight=width.toFloat();var clipBottom=height.toFloat()
 val translations=mutableListOf<Pair<Float,Float>>()
 private data class State(val sx:Float,val sy:Float,val tx:Float,val ty:Float,val l:Float,val t:Float,val r:Float,val b:Float)
 private val states=mutableListOf<State>()
 fun scale(x:Float,y:Float){sx*=x;sy*=y}
 fun translate(x:Float,y:Float){tx+=sx*x;ty+=sy*y;translations+=x to y}
 fun clipRect(l:Int,t:Int,r:Int,b:Int):Boolean=clipRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat())
 fun clipRect(l:Float,t:Float,r:Float,b:Float):Boolean {
  clipLeft=maxOf(clipLeft,tx+sx*l);clipTop=maxOf(clipTop,ty+sy*t)
  clipRight=minOf(clipRight,tx+sx*r);clipBottom=minOf(clipBottom,ty+sy*b)
  return clipLeft<clipRight&&clipTop<clipBottom
 }
 fun save():Int {states+=State(sx,sy,tx,ty,clipLeft,clipTop,clipRight,clipBottom);return states.size}
 fun restoreToCount(n:Int){val s=states[n-1];sx=s.sx;sy=s.sy;tx=s.tx;ty=s.ty;clipLeft=s.l;clipTop=s.t;clipRight=s.r;clipBottom=s.b;while(states.size>=n)states.removeAt(states.lastIndex)}
 fun drawRect(l:Int,t:Int,r:Int,b:Int,color:Int){val n=save();clipRect(l,t,r,b);drawColor(color);restoreToCount(n)}
 fun drawColor(color:Int){
  val x0=floor(clipLeft).toInt().coerceIn(0,width);val y0=floor(clipTop).toInt().coerceIn(0,height)
  val x1=ceil(clipRight).toInt().coerceIn(0,width);val y1=ceil(clipBottom).toInt().coerceIn(0,height)
  for(y in y0 until y1)for(x in x0 until x1)bitmap.pixels[y*width+x]=color
 }
}'''))
files.append(put('Os.kt', r'''package android.os
object Build {object VERSION {var SDK_INT=33}}
object SystemClock {var now=1000L;fun uptimeMillis()=now}
class Looper {companion object {private val main=Looper();fun getMainLooper()=main}}
class Handler(looper:Looper) {
 fun postDelayed(r:Runnable,delay:Long):Boolean {queue+=Entry(this,r,SystemClock.now+delay);return true}
 fun removeCallbacks(r:Runnable){queue.removeAll{it.handler===this&&it.r===r}}
 companion object {
  private data class Entry(val handler:Handler,val r:Runnable,val due:Long)
  private val queue=mutableListOf<Entry>();val pending get()=queue.size
  fun reset(){queue.clear()}
  fun dispatch(){while(true){val e=queue.filter{it.due<=SystemClock.now}.minByOrNull{it.due}?:break;queue.remove(e);e.r.run()}}
 }
}
'''))
files.append(put('Views.kt', r'''package android.view
import android.graphics.*
open class View {
 var id=0;var width=1080;var height=1920;var scrollX=0;var scrollY=0
 var xInWindow=0;var yInWindow=0
 var isAttachedToWindow=true;var isShown=true;var windowToken:Any?=Any();var parent:Any?=null
 var alpha=1f;val matrix=Matrix();var background:Any?=null;var visible=true
 val visibleRect=Rect(0,0,1080,1920)
 var drawCount=0;var onDraw:((Canvas)->Unit)?=null
 fun getLocationInWindow(out:IntArray){out[0]=xInWindow;out[1]=yInWindow}
 fun getLocalVisibleRect(out:Rect):Boolean {out.set(visibleRect.left+scrollX,visibleRect.top+scrollY,visibleRect.right+scrollX,visibleRect.bottom+scrollY);return visible}
 open fun draw(canvas:Canvas){drawCount++;onDraw?.invoke(canvas)?:canvas.drawColor(Color.WHITE)}
}
open class ViewGroup:View() {
 val children=mutableListOf<View>();val childCount get()=children.size
 fun getChildAt(i:Int)=children[i]
 fun addView(v:View){children+=v;v.parent=this}
 fun removeView(v:View){children.remove(v);if(v.parent===this)v.parent=null}
}
class SurfaceView:View()
class TextureView:View()
class Window {val attributes=WindowManager.LayoutParams();val decorView=ViewGroup()}
object WindowManager {class LayoutParams {var flags=0;companion object {const val FLAG_SECURE=0x2000}}}
'''))
files.append(put('WebView.kt', 'package android.webkit\nclass WebView:android.view.View()\n'))
files.append(put('Activity.kt', r'''package android.app
import android.view.Window
class Activity {var window:Window?=Window();var isFinishing=false;var isDestroyed=false;var focused=true;fun hasWindowFocus()=focused}
'''))
files.append(put('Pager.kt', 'package com.tencent.mm.ui.base\nclass CustomViewPager:android.view.ViewGroup()\n'))
files.append(put('Lens.kt', r'''package com.luckycry.blackearstud.xposed
import android.graphics.Bitmap
class LiquidGlassBottomBarDrawable {
 var wantsBackdrop=true;var canUseBackdrop=true;private var current:Bitmap?=null;val backdrop get()=current
 val history=mutableListOf<Bitmap?>()
 fun setBackdrop(value:Bitmap?){current=value;history+=value}
}
'''))
files.append(put('Test.kt', r'''package com.luckycry.blackearstud.xposed
import android.app.Activity
import android.graphics.*
import android.os.*
import android.view.*
import android.webkit.WebView
import com.tencent.mm.ui.base.CustomViewPager
import com.luckycry.blackearstud.core.LiquidBackdropRegion as R
import kotlin.math.abs
var checks=0
fun ok(value:Boolean,message:String){checks++;check(value){"assertion $checks: $message"}}
fun near(a:Float,b:Float)=abs(a-b)<.001f
fun allClear(bitmap:Bitmap)=bitmap.pixels.all{it==Color.TRANSPARENT}
internal class Fixture {
 val activity=Activity();val root=activity.window!!.decorView;val bar=ViewGroup();val panel=View();val pager=CustomViewPager()
 val lens=LiquidGlassBottomBarDrawable();val sampler:LiquidBackdropSampler;val canvases=mutableListOf<Canvas>()
 init {
  Build.VERSION.SDK_INT=33;SystemClock.now=1000;Handler.reset()
  val token=Any();root.windowToken=token;bar.windowToken=token;panel.windowToken=token;pager.windowToken=token
  root.width=1200;root.height=2200;root.addView(pager);root.addView(bar);bar.addView(panel)
  pager.id=0x7f0a4faf;pager.xInWindow=20;pager.yInWindow=30;pager.width=1080;pager.height=2100
  pager.visibleRect.set(0,0,1080,2100)
  panel.xInWindow=70;panel.yInWindow=1800;panel.width=1000;panel.height=240;panel.background=lens
  pager.onDraw={canvas->canvases+=canvas;canvas.drawColor(Color.WHITE)}
  sampler=LiquidBackdropSampler(activity,bar,panel)
 }
 fun capture(){sampler.capture(pager,lens)}
 fun advance(ms:Long=100){SystemClock.now+=ms;Handler.dispatch()}
}
internal fun rejected(label:String,change:(Fixture)->Unit){
 val f=Fixture();f.capture();val previous=f.lens.backdrop!!;val count=f.pager.drawCount
 change(f);f.advance();f.capture()
 ok(f.lens.backdrop==null,"$label clears lens")
 ok(f.pager.drawCount==count,"$label refuses pager replay")
 ok(allClear(previous),"$label erases previously captured pixels")
}
fun main(){
 val normal=Fixture();normal.capture();val a=normal.lens.backdrop!!;val canvas=normal.canvases.single()
 ok(normal.pager.drawCount==1,"normal full intersection replays exact pager")
 ok(normal.bar.drawCount==0&&normal.panel.drawCount==0&&normal.root.drawCount==0,"bar, panel and decor never draw")
 ok(a.width==480&&a.height==116,"actual region bounds output to 480x116")
 ok(a.width<=480&&a.height<=128&&a.width*a.height<=61_440,"capture target has bounded raster size")
 ok(near(canvas.sx,.48f)&&near(canvas.sy,116f/240f),"Canvas scale uses strip-to-output ratio")
 ok(near(canvas.tx,-50f*canvas.sx)&&near(canvas.ty,-1770f*canvas.sy),"Canvas source is panel position relative to pager")
 ok(near(canvas.clipLeft,0f)&&near(canvas.clipTop,0f)&&near(canvas.clipRight,480f)&&near(canvas.clipBottom,116f),"clip covers only target strip")
 ok(a.pixels.all{Color.alpha(it)==255},"opaque actual replay accepted")
 val changes=normal.lens.history.size
 normal.advance(99);normal.capture()
 ok(normal.pager.drawCount==1&&normal.lens.history.size==changes,"capture within 99ms is throttled without mutation")
 normal.advance(1);normal.capture();val b=normal.lens.backdrop!!
 ok(normal.pager.drawCount==2&&b!==a,"100ms boundary captures into second buffer")
 normal.advance();normal.capture()
 ok(normal.lens.backdrop===a,"third capture alternates back to first buffer")
 ok(normal.canvases.map{it.bitmap}.toSet().size==2,"stable geometry uses exactly two capture buffers")
 val erasedA=a.eraseCalls;val erasedB=b.eraseCalls;normal.sampler.clear(normal.lens)
 ok(normal.lens.backdrop==null&&normal.lens.history.last()==null,"clear detaches lens backdrop")
 ok(a.eraseCalls==erasedA+1&&b.eraseCalls==erasedB+1&&allClear(a)&&allClear(b),"clear erases both front and spare")
 ok(!a.isRecycled&&!b.isRecycled&&a.recycleCalls==0&&b.recycleCalls==0,"renderer-retained frames are never recycled")
 normal.sampler.clear(normal.lens);normal.sampler.clear(null)
 ok(!normal.sampler.isReplaying,"repeated nullable clear is safe")
 normal.advance();normal.capture()
 ok(normal.lens.backdrop!==a&&normal.lens.backdrop!==b,"clear releases sampler buffer references")
 val resized=normal.lens.backdrop!!;normal.panel.width=800;normal.advance();normal.capture()
 ok(normal.lens.backdrop!==resized&&!resized.isRecycled,"new-size shader bitmap leaves old renderer-retained bitmap unrecycled")
 val afterResize=normal.lens.backdrop!!;normal.advance();normal.capture()
 ok(normal.lens.backdrop!==resized&&normal.lens.backdrop!==afterResize&&!resized.isRecycled,"mismatched spare replaced without recycling renderer-retained bitmap")

 rejected("API below 33"){Build.VERSION.SDK_INT=32}
 rejected("secure window"){it.activity.window!!.attributes.flags=WindowManager.LayoutParams.FLAG_SECURE}
 rejected("window focus lost"){it.activity.focused=false}
 rejected("finishing activity"){it.activity.isFinishing=true}
 rejected("destroyed activity"){it.activity.isDestroyed=true}
 rejected("missing window"){it.activity.window=null}
 rejected("motion/backdrop disabled"){it.lens.wantsBackdrop=false}
 rejected("renderer backdrop unavailable"){it.lens.canUseBackdrop=false}
 rejected("hidden panel"){it.panel.isShown=false}
 rejected("hidden pager"){it.pager.isShown=false}
 rejected("detached panel"){it.panel.isAttachedToWindow=false}
 rejected("detached pager"){it.pager.isAttachedToWindow=false}
 rejected("different window token"){it.panel.windowToken=Any()}
 rejected("panel not under bar"){it.panel.parent=it.root}
 rejected("pager not bar sibling"){it.pager.parent=ViewGroup()}
 rejected("pager wrong id"){it.pager.id=42}
 rejected("panel background replaced"){it.panel.background=Any()}
 rejected("transformed panel"){it.panel.matrix.isIdentity=false}
 rejected("translucent ancestor"){it.root.alpha=.5f}
 rejected("pager invisible rect"){it.pager.visible=false}
 rejected("page geometry incomplete"){it.pager.height=1900}
 rejected("visible geometry incomplete"){it.pager.visibleRect.bottom=1900}
 rejected("decor geometry incomplete"){it.root.height=1900}
 rejected("empty strip"){it.panel.width=0}
 rejected("oversized strip"){it.panel.height=513}

 val wrong=Fixture();val other=View().apply{id=0x7f0a4faf;parent=wrong.root;windowToken=wrong.pager.windowToken}
 wrong.sampler.capture(other,wrong.lens)
 ok(other.drawCount==0&&wrong.lens.backdrop==null,"wrong pager runtime class refused")
 val noMotion=Fixture();val beforeNoMotion=Bitmap.all.size;noMotion.lens.wantsBackdrop=false;noMotion.capture()
 ok(noMotion.pager.drawCount==0&&noMotion.lens.backdrop==null&&Bitmap.all.size==beforeNoMotion,"no-motion cold start refuses allocation/replay")
 val unavailable=Fixture();val beforeUnavailable=Bitmap.all.size;unavailable.lens.canUseBackdrop=false;unavailable.capture()
 ok(unavailable.pager.drawCount==0&&Bitmap.all.size==beforeUnavailable,"unavailable renderer cold start refuses allocation/replay")
 val immediate=Fixture();immediate.capture();immediate.lens.wantsBackdrop=false;immediate.advance(1);immediate.capture()
 ok(immediate.lens.backdrop==null,"no-motion clears even inside throttle window")

 val types=listOf<( )->View>({SurfaceView()},{TextureView()},{WebView()},{View().apply{id=0x7f0a3dd1}})
 for((i,make) in types.withIndex()){
  val f=Fixture();val nested=ViewGroup();nested.addView(make());f.pager.addView(nested);f.capture()
  ok(f.pager.drawCount==0&&f.lens.backdrop==null,"special surface/browser/video $i refused recursively")
 }
 val changed=Fixture();changed.capture();changed.pager.addView(SurfaceView());changed.advance(1);changed.capture()
 ok(changed.pager.drawCount==1&&changed.lens.backdrop==null,"every capture revalidates changed special-surface tree before throttle")
 val tooWide=Fixture();repeat(1025){tooWide.pager.addView(View())};tooWide.capture()
 ok(tooWide.pager.drawCount==0&&tooWide.lens.backdrop==null,"oversized source tree fails closed")
 val tooDeep=Fixture();var parent:ViewGroup=tooDeep.pager;repeat(1025){val child=ViewGroup();parent.addView(child);parent=child};tooDeep.capture()
 ok(tooDeep.pager.drawCount==0&&tooDeep.lens.backdrop==null,"tree traversal total node bound fails closed")

 val reentrant=Fixture();var guarded=false
 reentrant.pager.onDraw={c->guarded=reentrant.sampler.isReplaying;reentrant.capture();c.drawColor(Color.WHITE)}
 reentrant.capture()
 ok(guarded&&reentrant.pager.drawCount==1&&reentrant.lens.history.count{it!=null}==1,"one reentrant recapture blocked during pager draw")
 ok(!reentrant.sampler.isReplaying,"replaying resets after success")
 val focusDuring=Fixture();focusDuring.pager.onDraw={c->c.drawColor(Color.WHITE);focusDuring.activity.focused=false};focusDuring.capture()
 ok(focusDuring.lens.backdrop==null&&focusDuring.lens.history.none{it!=null},"focus lost during replay cannot publish pixels")
 ok(!focusDuring.sampler.isReplaying,"replaying resets after post-draw refusal")
 val during=listOf<Pair<String,(Fixture)->Unit>>(
  "secure flag" to {f->f.activity.window!!.attributes.flags=WindowManager.LayoutParams.FLAG_SECURE},
  "finishing" to {f->f.activity.isFinishing=true},
  "destroyed" to {f->f.activity.isDestroyed=true},
  "background replacement" to {f->f.panel.background=Any()},
  "panel detach" to {f->f.panel.isAttachedToWindow=false},
  "pager detach" to {f->f.pager.isAttachedToWindow=false},
  "new protected surface" to {f->f.pager.addView(SurfaceView())})
 for((label,change) in during){
  val f=Fixture();var target:Bitmap?=null
  f.pager.onDraw={c->target=c.bitmap;c.drawColor(Color.WHITE);change(f)};f.capture()
  ok(f.lens.history.none{it!=null}&&f.lens.backdrop==null,"$label during replay cannot publish pixels")
  ok(target!=null&&allClear(target!!)&&!f.sampler.isReplaying,"$label during replay erases temporary pixels and resets guard")
 }

 val transparent=Fixture();transparent.pager.onDraw={};transparent.capture()
 ok(transparent.lens.backdrop==null&&transparent.pager.drawCount==1,"transparent replay fails opaque coverage")
 transparent.advance();transparent.capture()
 ok(transparent.pager.drawCount==2,"transparent source rejection is not a permanent renderer failure")
 val translucent=Fixture();translucent.pager.onDraw={it.drawColor(0xEFFFFFFF.toInt())};translucent.capture()
 ok(translucent.lens.backdrop==null,"alpha 239 rejected by opaque coverage")
 val accepted=Fixture();accepted.pager.onDraw={it.drawColor(0xF0FFFFFF.toInt())};accepted.capture()
 ok(accepted.lens.backdrop!=null,"alpha 240 coverage threshold accepted")
 val partial=Fixture();partial.pager.onDraw={c->c.drawColor(Color.WHITE);c.bitmap.pixels[c.bitmap.pixels.lastIndex]=0};partial.capture()
 ok(partial.lens.backdrop==null,"sampled transparent corner rejects partially covered replay")
 val failure=Fixture();failure.capture();val retained=failure.lens.backdrop!!
 failure.advance();failure.pager.onDraw={throw IllegalStateException("synthetic replay failure")};failure.capture()
 val attempts=failure.pager.drawCount;failure.advance(1000);failure.pager.onDraw={it.drawColor(Color.WHITE)};failure.capture()
 ok(failure.lens.backdrop==null&&allClear(retained),"draw exception clears lens and old pixels")
 ok(failure.pager.drawCount==attempts&&!failure.sampler.isReplaying,"exception fallback disables retries and resets replaying")
 failure.sampler.clear(failure.lens);failure.advance();failure.capture()
 ok(failure.pager.drawCount==attempts,"explicit clear does not reactivate failed sampler")

 val scroll=Fixture();scroll.pager.scrollX=37;scroll.pager.scrollY=23
 scroll.pager.onDraw={c->scroll.canvases+=c;c.drawRect(87,1793,1087,2033,Color.WHITE)};scroll.capture()
 val sc=scroll.canvases.single()
 ok(near(sc.tx,-(50f+37)*sc.sx)&&near(sc.ty,-(1770f+23)*sc.sy),"replay translation includes negative pager scrollX/Y")
 ok(scroll.lens.backdrop!=null&&near(sc.clipRight,sc.width.toFloat())&&near(sc.clipBottom,sc.height.toFloat()),"nonzero scroll preserves complete target coverage")

 val expiry=Fixture();expiry.capture();val expiring=expiry.lens.backdrop!!
 ok(Handler.pending==1,"published capture schedules one expiry")
 expiry.advance(399);ok(expiry.lens.backdrop===expiring,"backdrop remains until 400ms expiry")
 expiry.advance(1);ok(expiry.lens.backdrop==null&&allClear(expiring)&&Handler.pending==0,"400ms expiry erases frame and detaches lens")
 val renew=Fixture();renew.capture();renew.advance();renew.capture();val renewed=renew.lens.backdrop!!
 ok(Handler.pending==1,"new capture replaces old expiry callback")
 renew.advance(300);ok(renew.lens.backdrop===renewed,"cancelled first expiry cannot erase newer capture")
 renew.advance(100);ok(renew.lens.backdrop==null,"renewed capture expires after own 400ms")
 val cancel=Fixture();cancel.capture();cancel.sampler.clear(cancel.lens)
 ok(Handler.pending==0,"explicit clear cancels scheduled expiry")

 val plan=R.plan(R.Box(100,200,1100,440),R.Box(20,30,1200,2000),R.Box(20,30,1200,2000),R.Box(0,0,1200,2200))!!
 ok(plan.source==R.Box(80,170,1080,410)&&plan.width==480&&plan.height==116,"actual Region returns pager-local bounded plan")
 ok(R.plan(R.Box(0,0,1,1),R.Box(0,0,1,1),R.Box(0,0,1,1),R.Box(0,0,1,1))?.width==1,"minimum one-pixel region works")
 ok(R.plan(R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,1),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,2),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,2),R.Box(Int.MIN_VALUE,0,Int.MAX_VALUE,2))==null,"region extent arithmetic does not overflow Int")
 ok(Bitmap.all.all{!it.isRecycled&&it.recycleCalls==0},"all synthetic renderer-retained bitmaps remain unrecycled")
 println("PASS $checks actual Sampler/Region assertions; synthetic Android Bitmap/Canvas/View/Activity/Window/SystemClock and lens stub")
 println("NOT PROVEN: Android GPU/display-list/shader output, platform FLAG_SECURE enforcement, real window focus/visibility/attachment, real SurfaceView/TextureView/WebView behavior; no device, build, screen or chat access")
}'''))
stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
ann = jar('org.jetbrains', 'annotations', '13.0')
compiler = [jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib, ann,
            jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
            jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]
actual = [r / 'app/src/main/java/com/luckycry/blackearstud/xposed/LiquidBackdropSampler.kt',
          r / 'app/src/main/java/com/luckycry/blackearstud/core/LiquidBackdropRegion.kt']
subprocess.run(['java', '-cp', ':'.join(compiler), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '21', '-classpath', f'{stdlib}:{ann}',
                '-d', str(out), *files, *map(str, actual)], check=True)
subprocess.run(['java', '-cp', f'{out}:{stdlib}:{ann}', 'com.luckycry.blackearstud.xposed.TestKt'], check=True)
print('Compiled actual Sampler and Region:', w)
