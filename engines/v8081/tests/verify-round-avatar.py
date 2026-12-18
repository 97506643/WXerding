#!/usr/bin/env python3
"""Compile/test real RoundAvatarRuntime with JVM substitutes; NOT Android visual/device validation.

Uses the same cached Kotlin 2.4.20 compiler technique as verify-camera-scan.py.
Pass --api-jar and --android-jar together for an additional real API102/SDK compile.
No Gradle, APK installation, network access, phone operations or source changes.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', required=True, type=Path, help='Gradle modules-2/files-2.1 directory')
p.add_argument('--api-jar', type=Path)
p.add_argument('--android-jar', type=Path)
a = p.parse_args()
if bool(a.api_jar) != bool(a.android_jar):
    p.error('--api-jar and --android-jar must be supplied together')
root = Path(__file__).resolve().parents[1]
actual = root/'app/src/main/java/com/luckycry/blackearstud/xposed/RoundAvatarRuntime.kt'
diagnostics = root/'app/src/main/java/com/luckycry/blackearstud/xposed/RuntimeDiagnostics.kt'
source = actual.read_text()
for forbidden in ('ViewOutlineProvider', 'clipToOutline', 'setImageBitmap', 'setImageDrawable', 'ImageView::class.java.getDeclaredMethod("onDraw"', 'Canvas::class.java.getDeclaredMethod'):
    assert forbidden not in source, 'Must not mutate broad image/view state: '+forbidden
assert 'private const val RADIUS = 0.5f' in source
assert 'drawable.javaClass.name !in AVATAR_DRAWABLES' in source
assert 'finally {' in source and 'canvas.restoreToCount(saved)' in source
assert 'drawCircle(width / 2f, height / 2f, radius, paint)' in source
print('PASS narrow avatar-only hooks and no persistent View state mutations', flush=True)
work = Path(tempfile.mkdtemp(prefix='blackearstud-avatar-test-'))
src, classes = work/'src', work/'classes'
classes.mkdir()


def put(name, text):
    f = src/name
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(text)
    return f


def jar(group, name, version):
    found = list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
    if len(found) != 1:
        raise RuntimeError('Expected cached artifact: '+name+' '+version)
    return str(found[0])


compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
annotations = jar('org.jetbrains', 'annotations', '13.0')
reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
compiler_cmd = ['java', '-cp', ':'.join([compiler, stdlib, coroutines, annotations, reflect]),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
if a.api_jar:
    real_classes = work/'real-api-classes'
    real_classes.mkdir()
    subprocess.run(compiler_cmd+['-classpath', ':'.join([str(a.api_jar), str(a.android_jar), stdlib, annotations]),
                                '-d', str(real_classes), str(actual), str(diagnostics)], check=True)
    print('PASS real source compile against supplied API/Android jars (not a device runtime test)', flush=True)
else:
    print('SKIP real API102/SDK compile: no --api-jar/--android-jar supplied', flush=True)

stubs = {
 'android/app/Application.java': 'package android.app; public class Application {}',
 'android/content/SharedPreferences.java': '''package android.content; public interface SharedPreferences {
    boolean getBoolean(String key,boolean fallback); }''',
 'android/widget/ImageView.java': 'package android.widget; public class ImageView {}',
 'android/os/Build.java': 'package android.os; public class Build { public static class VERSION { public static int SDK_INT=37; } }',
 'android/graphics/Rect.java': '''package android.graphics;public class Rect{public int left,top,right,bottom;public Rect(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}public int width(){return right-left;}public int height(){return bottom-top;}}''',
 'android/graphics/Path.java': '''package android.graphics;public class Path{public enum Direction{CW,CCW} public float x,y,r;public void reset(){x=y=r=0;}public void addCircle(float x,float y,float r,Direction d){this.x=x;this.y=y;this.r=r;}}''',
 'android/graphics/drawable/Drawable.java': '''package android.graphics.drawable; public class Drawable {
  public android.graphics.Rect bounds=new android.graphics.Rect(0,0,0,0);public int boundReads=0;
  public android.graphics.Rect getBounds(){boundReads++;return bounds;}
  public void draw(android.graphics.Canvas canvas){}
 }''',
 'android/graphics/drawable/BitmapDrawable.java': '''package android.graphics.drawable; public class BitmapDrawable extends Drawable {
  private android.graphics.Bitmap bitmap;
  public BitmapDrawable() {} public BitmapDrawable(android.graphics.Bitmap bitmap) {this.bitmap=bitmap;}
  public android.graphics.Bitmap getBitmap() {return bitmap;}
 }''',
 'android/graphics/drawable/Icon.java': '''package android.graphics.drawable; public class Icon {
  public static final int TYPE_BITMAP=1,TYPE_RESOURCE=2,TYPE_DATA=3,TYPE_URI=4,TYPE_ADAPTIVE_BITMAP=5,TYPE_URI_ADAPTIVE_BITMAP=6;
  public int type=TYPE_RESOURCE,typeReads=0,loads=0;public boolean failType=false,failLoad=false;
  public static boolean failCreate=false; public Drawable drawable;
  public int getType() {typeReads++;if(failType)throw new IllegalStateException("PRIVATE_TYPE_DATA");return type;}
  public Drawable loadDrawable(android.app.Application host) {loads++;if(failLoad)throw new IllegalStateException("PRIVATE_LOAD_URI");return drawable;}
  public static Icon createWithBitmap(android.graphics.Bitmap bitmap) {
   if(failCreate)throw new IllegalStateException("PRIVATE_ICON_CREATE");
   Icon i=new Icon();i.type=TYPE_BITMAP;i.drawable=new BitmapDrawable(bitmap);return i;
  }
 }''',
 'android/app/Notification.java': '''package android.app; public class Notification {
  public static class Builder {
   public Builder setLargeIcon(android.graphics.Bitmap bitmap) { return this; }
   public Builder setLargeIcon(android.graphics.drawable.Icon icon) { return this; }
   public Builder setSmallIcon(int resource) { return this; }
  }
 }''',
 'android/graphics/Bitmap.java': '''package android.graphics; public class Bitmap {
  public enum Config { ARGB_8888 }
  public static int allocations=0, recycles=0; public static boolean failCreate=false;
  public int width,height,reads=0; public boolean recycled=false; private int density=0;
  public Config config;
  public Bitmap(int w,int h) { width=w;height=h; }
  public int getWidth() { reads++; return width; }
  public int getHeight() { reads++; return height; }
  public boolean isRecycled() { return recycled; }
  public int getDensity() { return density; }
  public void setDensity(int value) { density=value; }
  public void recycle() { recycles++;recycled=true; }
  public static Bitmap createBitmap(int w,int h,Config config) {
   if(failCreate)throw new OutOfMemoryError("PRIVATE_BITMAP_METADATA");
   allocations++; Bitmap b=new Bitmap(w,h); b.config=config;return b;
  }
 }''',
 'android/graphics/Shader.java': 'package android.graphics; public class Shader { public enum TileMode { CLAMP, REPEAT } }',
 'android/graphics/BitmapShader.java': '''package android.graphics; public class BitmapShader extends Shader {
  public Bitmap bitmap; public TileMode x,y;
  public BitmapShader(Bitmap bitmap,TileMode x,TileMode y) { this.bitmap=bitmap;this.x=x;this.y=y; }
 }''',
 'android/graphics/Paint.java': '''package android.graphics; public class Paint {
  public static final int ANTI_ALIAS_FLAG=1,FILTER_BITMAP_FLAG=2; public int flags; private Shader shader;
  public Paint(int flags) { this.flags=flags; }
  public Shader getShader() { return shader; } public void setShader(Shader value) { shader=value; }
 }''',
 'android/graphics/Canvas.java': '''package android.graphics; public class Canvas {
   public static int draws=0; public static boolean failDraw=false;
   public static Bitmap output;public static Paint paint;public static float left,top,right,bottom,rx,ry;
   public int saves=0,restores=0,depth=0,clips=0;public boolean failSave=false,failClip=false,failRestore=false;
   public float circleX,circleY,circleRadius;
   public Canvas(){ }public Canvas(Bitmap bitmap){output=bitmap;}
   public int save(){if(failSave)throw new IllegalStateException("PRIVATE_SAVE");saves++;return ++depth;}
   public boolean clipPath(Path p){if(failClip)throw new IllegalStateException("PRIVATE_CLIP");clips++;circleX=p.x;circleY=p.y;circleRadius=p.r;return true;}
   public void restoreToCount(int n){restores++;depth=n-1;if(failRestore)throw new IllegalStateException("PRIVATE_RESTORE");}
   public void drawCircle(float x,float y,float radius,Paint p){
    if(failDraw)throw new IllegalArgumentException("PRIVATE_DRAW_USERNAME");
    draws++;left=x-radius;top=y-radius;right=x+radius;bottom=y+radius;rx=radius;ry=radius;paint=p;
   }
  }''',
 'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;
 import java.lang.reflect.Executable; import java.util.List;
 public interface XposedInterface {
  HookBuilder hook(Executable executable);
  interface HookBuilder { HookBuilder setId(String id); HookHandle intercept(Hooker hooker); }
  interface HookHandle {}
  interface Hooker { Object intercept(Chain chain) throws Throwable; }
  interface Chain { Object getThisObject(); List<Object> getArgs(); Object proceed() throws Throwable; Object proceed(Object[] args) throws Throwable; }
 }''',
 'com/tencent/mm/sdk/coroutines/LifecycleScope.java': 'package com.tencent.mm.sdk.coroutines; public class LifecycleScope {}',
 'kotlin/jvm/internal/j.java': 'package kotlin.jvm.internal; public class j {}',
 'com/tencent/mm/pluginsdk/ui/u.java': '''package com.tencent.mm.pluginsdk.ui; public class u {
  public static void b(android.widget.ImageView image,String name,float radius,boolean flag) {}
  public static void b(android.widget.ImageView image,String name,int radius,boolean flag) {}
 }''',
 'com/tencent/mm/pluginsdk/ui/o1.java': '''package com.tencent.mm.pluginsdk.ui;public class o1 extends android.graphics.drawable.Drawable {public void draw(android.graphics.Canvas c){}}''',
 'com/tencent/mm/pluginsdk/ui/v.java': '''package com.tencent.mm.pluginsdk.ui;public class v extends o1 {}''',
 'com/tencent/mm/pluginsdk/ui/z.java': '''package com.tencent.mm.pluginsdk.ui;public class z extends o1 {}''',
 'com/tencent/mm/pluginsdk/ui/x.java': '''package com.tencent.mm.pluginsdk.ui;public class x extends v {public void draw(android.graphics.Canvas c){}}''',
 'unknown/UnverifiedAvatar.java': '''package unknown;public class UnverifiedAvatar extends com.tencent.mm.pluginsdk.ui.o1 {}''',
 'at1/e.java': '''package at1; public class e extends android.graphics.drawable.BitmapDrawable {
  public e(com.tencent.mm.sdk.coroutines.LifecycleScope scope,String name,float radius,boolean flag,String other,int mask,kotlin.jvm.internal.j marker) {}
  public e(com.tencent.mm.sdk.coroutines.LifecycleScope scope,String name,float radius,boolean flag,String other,int mask,Object wrongMarker) {}
  public static void c(e self,com.tencent.mm.sdk.coroutines.LifecycleScope scope,String name,float radius,boolean flag,String other,int mask,Object marker) {}
  public static void c(e self,com.tencent.mm.sdk.coroutines.LifecycleScope scope,String name,double wrong,boolean flag,String other,int mask,Object marker) {}
   public void draw(android.graphics.Canvas canvas) {}
 }''',
}
for name, text in stubs.items():
    put(name, text)
subprocess.run(['javac', '-d', str(classes)]+[str(src/n) for n in stubs], check=True)

test = put('RoundAvatarRuntimeTest.kt', r'''package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import android.graphics.*
import android.widget.ImageView
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import com.tencent.mm.sdk.coroutines.LifecycleScope

private var checks=0
private fun verify(value:Boolean, label:String="") { if(!value)error("avatar check $checks: $label");checks++ }
private class Prefs:SharedPreferences {
 var enabled=false;var fail=false;var reads=0
 override fun getBoolean(key:String,fallback:Boolean):Boolean {
  reads++;verify(key=="round_avatar_enabled" && !fallback,"literal switch and default")
  if(fail)throw IllegalStateException("PRIVATE_PREF_USERNAME")
  return enabled
 }
}
private class Engine(private val rejected:String?=null):X {
 val hooks=linkedMapOf<String,X.Hooker>();val targets=linkedMapOf<String,Executable>()
 override fun hook(executable:Executable):X.HookBuilder = object:X.HookBuilder {
  var id=""
  override fun setId(value:String):X.HookBuilder {id=value;return this}
  override fun intercept(h:X.Hooker):X.HookHandle {
   if(id==rejected)throw IllegalStateException("PRIVATE_INSTALL_USERNAME")
   verify(id !in hooks,"no duplicate install");hooks[id]=h;targets[id]=executable
   return object:X.HookHandle{}
  }
 }
}
private class Call(private val input:List<Any?>,val fail:Boolean=false,val self:Any?=null,val action:(()->Unit)?=null):X.Chain {
  override fun getThisObject():Any?=self
 var calls=0;var replacement:Array<Any?>?=null;val marker=Any()
 override fun getArgs():List<Any?> = input
 override fun proceed():Any {calls++;action?.invoke();if(fail)throw IllegalArgumentException("DOWNSTREAM_THROW");return marker}
 override fun proceed(args:Array<Any?>):Any {replacement=args;return proceed()}
}
private const val prefix="blackearstud.avatar."
private val ids=listOf("legacy","worker_constructor","worker_update","notification_bitmap","notification_icon_bitmap","draw.o1","draw.x","draw.e")
private fun nativeArgs(kind:String):MutableList<Any?> {
 val scope=LifecycleScope();val name=String(charArrayOf('s','e','c','r','e','t'));val other=Any().toString()
 return when(kind) {
  "legacy" -> mutableListOf(ImageView(),name,.7f,true)
  "worker_constructor" -> mutableListOf(scope,name,.7f,true,other,0x7f,kotlin.jvm.internal.j())
  else -> mutableListOf(null,scope,name,.7f,true,other,0x7f,Any())
 }
}
private fun invoke(h:X.Hooker,args:List<Any?>,changed:Boolean,fail:Boolean=false):Call {
 val before=args.toTypedArray();val call=Call(args,fail)
 if(fail) {
  try {h.intercept(call);error("downstream exception swallowed")}
  catch(e:IllegalArgumentException){verify(e.message=="DOWNSTREAM_THROW","original downstream exception")}
 } else verify(h.intercept(call)===call.marker,"result identity")
 verify(call.calls==1,"exactly once proceed")
 verify((call.replacement!=null)==changed,"copy only if changed")
 for(i in args.indices)verify(args[i]===before[i],"input object untouched $i")
 return call
}
fun main() {
 val prefs=Prefs();val engine=Engine();val logs=mutableListOf<String>()
 val runtime=RoundAvatarRuntime(engine,Application(),prefs){message,error->verify(error==null,"no raw host throwable");logs+=message}
 val loader=ClassLoader.getSystemClassLoader()
 runtime.install(loader);runtime.install(loader)
 verify(engine.hooks.keys==ids.map{prefix+it}.toSet(),"all eight exact hooks")
 verify(engine.targets[prefix+"worker_constructor"]!!.parameterTypes.last().name=="kotlin.jvm.internal.j","actual complete dex marker")
 verify(engine.targets[prefix+"worker_update"]!!.parameterTypes.map{it.name}==listOf("at1.e","com.tencent.mm.sdk.coroutines.LifecycleScope","java.lang.String","float","boolean","java.lang.String","int","java.lang.Object"),"complete update ABI")
 verify(engine.targets[prefix+"notification_bitmap"]!!.parameterTypes.single()==Bitmap::class.java,"only Bitmap setter")
 for(kind in ids.take(3))invoke(engine.hooks.getValue(prefix+kind),nativeArgs(kind),false)
 val disabledBitmap=Bitmap(80,40)
 val drawsBefore=Canvas.draws
 invoke(engine.hooks.getValue(prefix+"notification_bitmap"),listOf(disabledBitmap),false)
 verify(disabledBitmap.reads==0 && Bitmap.allocations==0 && Canvas.draws==drawsBefore,"disabled avoids bitmap inspection/drawing")
 prefs.enabled=true
 for(kind in ids.take(3)) {
  val h=engine.hooks.getValue(prefix+kind)
  val ri=if(kind=="worker_update")3 else 2
  val mi=when(kind){"worker_constructor"->5;"worker_update"->6;else->-1}
  for(mask in listOf(0,4,0x7f,-1,Int.MIN_VALUE)) {
   val args=nativeArgs(kind);if(mi>=0)args[mi]=mask
   val out=invoke(h,args,true).replacement!!
   verify(out[ri]==.5f,"normalized radius")
   if(mi>=0)verify(out[mi]==(mask and 4.inv()),"only default bit four cleared")
   for(i in args.indices)if(i!=ri && i!=mi)verify(out[i]===args[i],"other native param identity")
  }
  invoke(h,nativeArgs(kind),true,true)
  invoke(h,nativeArgs(kind).also{it[ri]=.7},false)
  invoke(h,nativeArgs(kind).dropLast(1),false)
  if(mi>=0)invoke(h,nativeArgs(kind).also{it[mi]=4L},false)
 }
 val bitmapHook=engine.hooks.getValue(prefix+"notification_bitmap")
 val source=Bitmap(100,50).apply{density=320}
 val rendered=invoke(bitmapHook,listOf(source),true).replacement!![0] as Bitmap
 verify(rendered!==source && rendered.width==100 && rendered.height==50,"new bitmap retains rectangular dimensions")
 verify(rendered.config==Bitmap.Config.ARGB_8888 && rendered.density==320,"ARGB8888 and density")
 verify(Canvas.output===rendered && Canvas.left==25f && Canvas.top==0f && Canvas.right==75f && Canvas.bottom==50f,"canvas bounds")
 verify(kotlin.math.abs(Canvas.rx-25f)<.00001f && Canvas.ry==Canvas.rx,"radius .5 and true circle, not pill")
 val shader=Canvas.paint.shader as BitmapShader
 verify(shader.bitmap===source && shader.x==Shader.TileMode.CLAMP && shader.y==Shader.TileMode.CLAMP,"source shader CLAMP")
 verify(Canvas.paint.flags==(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),"render flags")
 val cachedDraws=Canvas.draws
 verify(invoke(bitmapHook,listOf(source),true).replacement!![0]===rendered,"same live source uses weak cache")
 invoke(bitmapHook,listOf(rendered),false)
 verify(Canvas.draws==cachedDraws,"no redundant rounding of source/output")
 invoke(bitmapHook,listOf(source),true,true)
 invoke(bitmapHook,listOf(null),false)
 invoke(bitmapHook,listOf(android.graphics.drawable.Icon()),false)
 for(pair in listOf(4097 to 1,1 to 4097,4096 to 4096,2000 to 2001,Int.MAX_VALUE to Int.MAX_VALUE,0 to 20,20 to 0,-1 to 20)) {
  val before=Bitmap.allocations
  invoke(bitmapHook,listOf(Bitmap(pair.first,pair.second)),false)
  verify(Bitmap.allocations==before,"dimension/pixel guard before allocation")
 }
 invoke(bitmapHook,listOf(Bitmap(4096,1)),true)
 invoke(bitmapHook,listOf(Bitmap(2000,2000)),true)
 val recycled=Bitmap(30,40).apply{this.recycled=true}
 invoke(bitmapHook,listOf(recycled),false)
 verify(recycled.reads==0,"recycled checked before dimensions")
 Bitmap.failCreate=true
 repeat(3){invoke(bitmapHook,listOf(Bitmap(44,55)),false)}
 Bitmap.failCreate=false
 Canvas.failDraw=true
 invoke(bitmapHook,listOf(Bitmap(44,55)),false)
 Canvas.failDraw=false
 verify(logs.count{it.startsWith("avatar.notification_bitmap_failed") }==1,"bounded bitmap failure reports")
 val kept=mutableListOf<Bitmap>()
 repeat(40) { val input=Bitmap(32+it,24);kept+=input;kept+=invoke(bitmapHook,listOf(input),true).replacement!![0] as Bitmap }
 val cacheField=runtime.javaClass.getDeclaredField("cache").apply{isAccessible=true}
 verify((cacheField.get(runtime) as Map<*,*>).size<=24,"weak cache bounded despite live sources")
 verify(Bitmap.recycles==0,"never recycle original or cached caller-owned output")
 // Public API28+ Icon path: only owned Bitmap pixels, never URI/resource I/O.
 val iconHook=engine.hooks.getValue(prefix+"notification_icon_bitmap")
 verify(engine.targets[prefix+"notification_icon_bitmap"]!!.parameterTypes.single()==android.graphics.drawable.Icon::class.java,"exact Icon setter")
 val iconSourceBitmap=Bitmap(96,64)
 val iconSource=android.graphics.drawable.Icon.createWithBitmap(iconSourceBitmap)
 prefs.enabled=false
 invoke(iconHook,listOf(iconSource),false)
 verify(iconSource.typeReads==0 && iconSource.loads==0,"disabled Icon does not even read type/load")
 prefs.enabled=true
 val beforeIconDraws=Canvas.draws
 val iconOutput=invoke(iconHook,listOf(iconSource),true).replacement!![0] as android.graphics.drawable.Icon
 verify(iconOutput!==iconSource && iconSource.loads==1,"Icon copied once Bitmap-only drawable loaded")
 verify((iconSource.drawable as android.graphics.drawable.BitmapDrawable).bitmap===iconSourceBitmap,"source Icon bitmap identity unchanged")
 val iconOutputBitmap=(iconOutput.drawable as android.graphics.drawable.BitmapDrawable).bitmap
 verify(iconOutputBitmap!==iconSourceBitmap && Canvas.draws==beforeIconDraws+1,"Icon Bitmap newly rounded")
 val cachedIcon=invoke(iconHook,listOf(iconSource),true).replacement!![0] as android.graphics.drawable.Icon
 verify((cachedIcon.drawable as android.graphics.drawable.BitmapDrawable).bitmap===iconOutputBitmap,"Icon shares weak bitmap cache output")
 invoke(iconHook,listOf(iconOutput),false)
 verify(Canvas.draws==beforeIconDraws+1,"Icon output not rounded again")
 invoke(iconHook,listOf(iconSource),true,true)
 invoke(iconHook,listOf(null),false)
 for(type in listOf(2,3,4,5,6,999)) {
  val untouched=android.graphics.drawable.Icon().apply{this.type=type;failLoad=true}
  invoke(iconHook,listOf(untouched),false)
  verify(untouched.loads==0 && untouched.type==type,"all other Icon types pass without external loads")
 }
 invoke(iconHook,listOf(android.graphics.drawable.Icon().apply{type=1;drawable=android.graphics.drawable.Drawable()}),false)
 invoke(iconHook,listOf(android.graphics.drawable.Icon().apply{type=1;drawable=null}),false)
 invoke(iconHook,listOf(android.graphics.drawable.Icon.createWithBitmap(Bitmap(4097,1))),false)
 repeat(2){invoke(iconHook,listOf(android.graphics.drawable.Icon().apply{failType=true}),false)}
 repeat(2){invoke(iconHook,listOf(android.graphics.drawable.Icon().apply{type=1;failLoad=true}),false)}
 android.graphics.drawable.Icon.failCreate=true
 invoke(iconHook,listOf(iconSource),false)
 android.graphics.drawable.Icon.failCreate=false
 verify(logs.count{it.startsWith("avatar.notification_icon_bitmap_failed")}==1,"bounded sanitized Icon failures")
 verify(logs.none{it.contains("PRIVATE_")},"Icon failures do not leak host data")
 android.os.Build.VERSION.SDK_INT=27
 val oldEngine=Engine()
 RoundAvatarRuntime(oldEngine,Application(),prefs){_,_->}.install(loader)
 verify(prefix+"notification_icon_bitmap" !in oldEngine.hooks && oldEngine.hooks.size==ids.size-1,"API27 omits Icon type hook")
 val oldIcon=android.graphics.drawable.Icon.createWithBitmap(Bitmap(12,12))
 invoke(iconHook,listOf(oldIcon),false)
 verify(oldIcon.typeReads==0 && oldIcon.loads==0,"API27 runtime body also guards public getType")
 android.os.Build.VERSION.SDK_INT=28
 val api28Engine=Engine()
 RoundAvatarRuntime(api28Engine,Application(),prefs){_,_->}.install(loader)
 verify(prefix+"notification_icon_bitmap" in api28Engine.hooks,"API28 enables public type hook")
 android.os.Build.VERSION.SDK_INT=37
 verify(Bitmap.recycles==0,"Icon branch never recycles caller pixels")
 prefs.fail=true
 repeat(3){invoke(bitmapHook,listOf(source),false)}
 prefs.fail=false
 verify(logs.count{it.startsWith("avatar.preferences_failed")}==1,"bounded preference failures")
 verify(logs.none{it.contains("PRIVATE_") || it.contains("secret")},"no host content in reports")
 prefs.enabled=false
 val beforeDisabled=Canvas.draws
 invoke(bitmapHook,listOf(source),false)
 verify(Canvas.draws==beforeDisabled,"live disable does not render cached source")
 val nullEngine=Engine()
 RoundAvatarRuntime(nullEngine,Application(),null){_,_->}.install(loader)
 invoke(nullEngine.hooks.getValue(prefix+"legacy"),nativeArgs("legacy"),false)
 val absentWorker=object:ClassLoader(loader) {
  override fun loadClass(name:String):Class<*> {if(name=="at1.e")throw ClassNotFoundException("PRIVATE_CLASS_DATA");return super.loadClass(name)}
 }
 val partial=Engine();val partialLogs=mutableListOf<String>()
 RoundAvatarRuntime(partial,Application(),prefs){m,_->partialLogs+=m}.install(absentWorker)
 verify(partial.hooks.keys==ids.filter{it !in setOf("worker_constructor","worker_update","draw.e")}.map{prefix+it}.toSet(),"worker missing leaves unrelated hooks available")
 verify(partialLogs.count{it.contains("install_failed") }==3 && partialLogs.none{it.contains("PRIVATE_")},"real sanitized worker failures")
 for(rejected in ids) {
  val one=Engine(prefix+rejected);val errors=mutableListOf<String>()
  RoundAvatarRuntime(one,Application(),prefs){m,_->errors+=m}.install(loader)
  verify(one.hooks.size==ids.size-1 && prefix+rejected !in one.hooks,"each hook installation fails independently")
  verify(errors.count{it.contains("install_failed") }==1,"hook rejection reported")
 }
 val wrongMarker=object:ClassLoader(loader) {
  override fun loadClass(name:String):Class<*> = if(name=="kotlin.jvm.internal.j") Any::class.java else super.loadClass(name)
 }
 val strict=Engine()
 RoundAvatarRuntime(strict,Application(),prefs){_,_->}.install(wrongMarker)
 verify(prefix+"worker_constructor" !in strict.hooks && strict.hooks.size==ids.size-1,"reject short/suffix/full-name mismatch")
 val throwingReporter=Engine();prefs.enabled=true
 RoundAvatarRuntime(throwingReporter,Application(),prefs){_,_->throw IllegalStateException("sink")}.install(loader)
 invoke(throwingReporter.hooks.getValue(prefix+"legacy"),nativeArgs("legacy"),true)
 // Final draw is strict and state-local; never a global image/Canvas transform.
 val drawCases=listOf("draw.o1" to com.tencent.mm.pluginsdk.ui.o1(),
  "draw.x" to com.tencent.mm.pluginsdk.ui.x(),
  "draw.e" to at1.e(LifecycleScope(),"unused",.1f,false,"",0,kotlin.jvm.internal.j()))
 for((id,drawable) in drawCases) {
  val h=engine.hooks.getValue(prefix+id)
  verify(engine.targets.getValue(prefix+id).declaringClass.name==drawable.javaClass.name,"exact native draw owner")
  drawable.bounds=Rect(10,20,110,80)
  prefs.enabled=false
  val disabledCanvas=Canvas();val beforeReads=drawable.boundReads
  val disabledCall=Call(listOf(disabledCanvas),self=drawable)
  verify(h.intercept(disabledCall)===disabledCall.marker && disabledCall.calls==1,"disabled native once")
  verify(disabledCanvas.saves==0 && disabledCanvas.clips==0 && drawable.boundReads==beforeReads,"disabled zero Canvas/bounds inspection")
  prefs.enabled=true
  val canvas=Canvas()
  val call=Call(listOf(canvas),self=drawable,action={verify(canvas.depth==1 && canvas.clips==1,"native enclosed by circle")})
  verify(h.intercept(call)===call.marker && call.calls==1 && call.replacement==null,"draw arguments/result preserved")
  verify(canvas.circleX==60f && canvas.circleY==50f && canvas.circleRadius==30f,"nonzero drawable bounds, not whole Canvas")
  verify(canvas.saves==1 && canvas.restores==1 && canvas.depth==0,"restore before sibling dots/background")
  val ec=Canvas();val failing=Call(listOf(ec),true,drawable)
  try{h.intercept(failing);error("native throw swallowed")}
  catch(e:IllegalArgumentException){verify(e.message=="DOWNSTREAM_THROW","native exception unchanged")}
  verify(failing.calls==1 && ec.restores==1 && ec.depth==0,"throw restores, no replay")
  for(rect in listOf(Rect(0,0,0,5),Rect(3,3,1,1),Rect(0,0,5000,2))) {
   drawable.bounds=rect;val c=Canvas();val bad=Call(listOf(c),self=drawable);h.intercept(bad)
   verify(bad.calls==1 && c.saves==0 && c.clips==0,"bad/empty/oversize fail open before save")
  }
  drawable.bounds=Rect(0,0,48,48)
  for(mode in listOf("save","clip","restore")) {
   val c=Canvas().apply{failSave=mode=="save";failClip=mode=="clip";failRestore=mode=="restore"}
   val bad=Call(listOf(c),self=drawable)
   verify(h.intercept(bad)===bad.marker && bad.calls==1,"clip/restore failure native once")
   verify(c.depth==0,"Canvas recovery on transform failure")
  }
 }
 val baseHook=engine.hooks.getValue(prefix+"draw.o1")
 for(unknown in listOf(android.graphics.drawable.BitmapDrawable(),unknown.UnverifiedAvatar(),Any())) {
  val c=Canvas();val call=Call(listOf(c),self=unknown)
  verify(baseHook.intercept(call)===call.marker && call.calls==1,"unknown receiver passed native")
  verify(c.saves==0 && c.clips==0,"generic media/QR/unknown subclass not clipped")
 }
 val base=com.tencent.mm.pluginsdk.ui.v().apply{bounds=Rect(0,0,64,64)}
 val c=Canvas();baseHook.intercept(Call(listOf(c),self=base))
 verify(c.clips==1 && c.depth==0,"verified v inherited path")
 val z=com.tencent.mm.pluginsdk.ui.z().apply{bounds=Rect(0,0,64,64)}
 val zc=Canvas();baseHook.intercept(Call(listOf(zc),self=z))
 verify(zc.clips==1 && zc.depth==0,"verified z inherited path")
 val nc=Canvas();val x=com.tencent.mm.pluginsdk.ui.x().apply{bounds=Rect(0,0,64,64)}
 val inner=Call(listOf(nc),self=base)
 val outer=Call(listOf(nc),self=x,action={baseHook.intercept(inner);verify(nc.depth==1,"inner restores outer clip")})
 engine.hooks.getValue(prefix+"draw.x").intercept(outer)
 verify(outer.calls==1 && inner.calls==1 && nc.saves==2 && nc.restores==2 && nc.depth==0,"nested stack restored")
 prefs.enabled=false
 val off=Canvas();baseHook.intercept(Call(listOf(off),self=base))
 verify(off.clips==0 && off.saves==0,"same instance disabled has no permanent clipping state")
 verify(RuntimeDiagnostics.count("avatar.draw.applied")>0,"content-free draw hit counter")
 verify(logs.none{it.contains("PRIVATE_")},"draw diagnostics sanitized")
 println("PASS $checks real-RoundAvatarRuntime JVM assertions (Android/API/native ABI substitutes)")
 println("BOUNDARY: Canvas geometry/counts only; NOT Android pixels, SystemUI, actual WeChat or LSPosed execution.")
 println("BOUNDARY: Builder largeIcon Bitmap and API28+ TYPE_BITMAP Icon only; other Icons/notify/Person/RemoteViews stay native.")
}
''')
runtime = ':'.join([str(classes), stdlib, coroutines, annotations])
subprocess.run(compiler_cmd+['-classpath', runtime, '-d', str(classes), str(actual), str(diagnostics), str(test)], check=True)
subprocess.run(['java', '-cp', runtime, 'com.luckycry.blackearstud.xposed.RoundAvatarRuntimeTestKt'], check=True)
print('Temporary JVM substitute output:', work)
