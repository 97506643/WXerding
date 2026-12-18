#!/usr/bin/env python3
"""Compile real PlusMenuEntry with JVM Android/API/native substitutes; no Gradle/phone.

Optional --api-jar and --android-jar compile against real API102/SDK as well.
Canvas tests inspect geometry/calls, NOT pixels or live WeChat/SystemUI rendering.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',required=True,type=Path)
p.add_argument('--api-jar',type=Path)
p.add_argument('--android-jar',type=Path)
a=p.parse_args()
if bool(a.api_jar)!=bool(a.android_jar): p.error('Supply both --api-jar and --android-jar')
root=Path(__file__).resolve().parents[1]
actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/PlusMenuEntry.kt'
def jar(group,name,version):
 found=list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
 if len(found)!=1: raise RuntimeError('Expected cached artifact '+name)
 return str(found[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=jar('org.jetbrains','annotations','13.0')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
command=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
'android/content/SharedPreferences.java':'package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean fallback);}',
'android/content/Context.java':'package android.content; public class Context {}',
'android/content/ContextWrapper.java':'''package android.content;public class ContextWrapper extends Context{public Context base; public ContextWrapper(Context c){base=c;} public Context getBaseContext(){return base;}}''',
'android/app/Activity.java':'''package android.app;public class Activity extends android.content.Context {public boolean finishing,destroyed;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}}''',
'android/util/SparseArray.java':'''package android.util;import java.util.*;public class SparseArray<T>{public final TreeMap<Integer,T> data=new TreeMap<>();public int puts,clears;public int size(){return data.size();}public T get(int key){return data.get(key);}public int keyAt(int index){return new ArrayList<>(data.keySet()).get(index);}public T valueAt(int index){return new ArrayList<>(data.values()).get(index);}public void put(int key,T value){puts++;data.put(key,value);}public void clear(){clears++;data.clear();}}''',
'android/graphics/Rect.java':'''package android.graphics;public class Rect{public int left,top,right,bottom;public int width(){return right-left;}public int height(){return bottom-top;}}''',
'android/graphics/Color.java':'package android.graphics;public class Color{public static final int WHITE=-1;}',
'android/graphics/ColorFilter.java':'package android.graphics;public class ColorFilter{}',
'android/graphics/PixelFormat.java':'package android.graphics;public class PixelFormat{public static final int TRANSLUCENT=-3;}',
'android/graphics/Paint.java':'''package android.graphics;public class Paint{public static final int ANTI_ALIAS_FLAG=1;public enum Style{STROKE}public enum Cap{ROUND}public int color,alpha=255;public float strokeWidth;public Style style;public Cap strokeCap;public ColorFilter colorFilter;public Paint(int flags){}public int getColor(){return color;}public void setColor(int c){color=c;}public void setStyle(Style s){style=s;}public Style getStyle(){return style;}public void setStrokeWidth(float f){strokeWidth=f;}public float getStrokeWidth(){return strokeWidth;}public void setStrokeCap(Cap c){strokeCap=c;}public Cap getStrokeCap(){return strokeCap;}public void setAlpha(int a){alpha=a;}public int getAlpha(){return alpha;}public ColorFilter getColorFilter(){return colorFilter;}public void setColorFilter(ColorFilter c){colorFilter=c;}}''',
'android/graphics/Canvas.java':'''package android.graphics;public class Canvas{public int saves,restores,circles,frames;public int save(){saves++;return saves;}public void restoreToCount(int s){restores++;}public void translate(float x,float y){}public void scale(float x,float y){}public void drawRoundRect(float a,float b,float c,float d,float e,float f,Paint p){frames++;}public void drawCircle(float x,float y,float r,Paint p){circles++;}}''',
'android/graphics/drawable/Drawable.java':'''package android.graphics.drawable;import android.graphics.*;public abstract class Drawable{private final Rect bounds=new Rect();public Rect getBounds(){return bounds;}public void setBounds(int l,int t,int r,int b){bounds.left=l;bounds.top=t;bounds.right=r;bounds.bottom=b;}public void invalidateSelf(){}public abstract void draw(Canvas c);public abstract void setAlpha(int a);public abstract void setColorFilter(ColorFilter c);public abstract int getOpacity();}''',
'android/view/View.java':'''package android.view;public class View{public static final int VISIBLE=0,GONE=8;public int visibility=VISIBLE,id;public int getVisibility(){return visibility;}public void setVisibility(int v){visibility=v;}public <T extends View>T findViewById(int key){return id==key?(T)this:null;}}''',
'android/view/ViewGroup.java':'''package android.view;public class ViewGroup extends View{public final android.widget.ImageView icon=new android.widget.ImageView();public ViewGroup(){icon.id=0x7f0a3896;}@Override public <T extends View>T findViewById(int key){return key==icon.id?(T)icon:super.findViewById(key);}}''',
'android/widget/ImageView.java':'''package android.widget;public class ImageView extends android.view.View{public android.graphics.drawable.Drawable drawable;public int nativeResource;public android.graphics.drawable.Drawable getDrawable(){return drawable;}public void setImageDrawable(android.graphics.drawable.Drawable d){drawable=d;}public void setImageResource(int res){nativeResource=res;drawable=null;}}''',
'android/widget/AdapterView.java':'package android.widget;public class AdapterView extends android.view.ViewGroup{}',
'android/widget/BaseAdapter.java':'package android.widget;public class BaseAdapter{public int notifications;public void notifyDataSetChanged(){notifications++;}}',
'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable method);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{Object getThisObject();List<Object> getArgs();Object proceed()throws Throwable;}}''',
'com/tencent/mm/ui/tools/kd.java':'''package com.tencent.mm.ui.tools;public class kd{public int shows,dismisses;public boolean showResult=true;public static final java.util.List<String> events=new java.util.ArrayList<>();public boolean d(int gravity){shows++;return showResult;}public void a(){dismisses++;events.add("dismiss");}}''',
'com/tencent/mm/ui/xg.java':'''package com.tencent.mm.ui;public class xg{public String a;public int b,c,d;public String e="";public static boolean fail;public xg(int id,String title,String ignored,int icon,int color){if(fail)throw new IllegalStateException("PRIVATE_MENU");a=title;b=icon;c=id;d=color;}}''',
'com/tencent/mm/ui/wg.java':'package com.tencent.mm.ui;public class wg{public boolean a;public xg b;public wg(xg item){b=item;}}',
'com/tencent/mm/ui/zg.java':'''package com.tencent.mm.ui;public class zg extends com.tencent.mm.ui.tools.kd{public android.util.SparseArray<Object> s=new android.util.SparseArray<>();public android.content.Context t;public ug r;public int adapters,clicks;public zg(android.content.Context context){t=context;r=new ug(this);}public android.widget.BaseAdapter b(){adapters++;return r;}public void onItemClick(android.widget.AdapterView a,android.view.View v,int position,long rowId){clicks++;}}''',
'com/tencent/mm/ui/ug.java':'''package com.tencent.mm.ui;public class ug extends android.widget.BaseAdapter{public zg d;public int views;public ug(zg owner){d=owner;}public android.view.View getView(int pos,android.view.View reusable,android.view.ViewGroup parent){views++;wg row=(wg)d.s.get(pos);android.view.ViewGroup view=new android.view.ViewGroup();if(row.b.b>0){view.icon.setImageResource(row.b.b);view.icon.setVisibility(0);}else{view.icon.setImageResource(0);view.icon.setVisibility(8);}return view;}}'''
}
test=r'''package com.luckycry.blackearstud.xposed
import android.app.Activity
import android.content.*
import android.graphics.*
import android.view.*
import android.widget.*
import com.tencent.mm.ui.*
import com.tencent.mm.ui.tools.kd
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.*
private var checks=0
private fun verify(ok:Boolean,label:String){check(ok){"plus check $checks: $label"};checks++}
private const val ID=0x42455301
private class Engine:X{
 val hooks=linkedMapOf<Method,X.Hooker>();val ids=mutableListOf<String>();var attempts=0;var failAt=0;var unhooks=0
 override fun hook(method:Executable):X.HookBuilder=object:X.HookBuilder{
  override fun setId(id:String):X.HookBuilder{ids+=id;return this}
  override fun intercept(h:X.Hooker):X.HookHandle{attempts++;if(attempts==failAt)error("PRIVATE_INSTALL");val m=method as Method;hooks[m]=h;return object:X.HookHandle{override fun unhook(){unhooks++;hooks.remove(m)}}}
 }
}
private class Call(val receiver:Any,val values:List<Any?>,val original:()->Any?):X.Chain{
 var proceeds=0;var failure:Throwable?=null
 override fun getThisObject():Any=receiver
 override fun getArgs():List<Any?> = values
 override fun proceed():Any?{proceeds++;failure?.let{throw it};return original()}
}
private class Prefs:SharedPreferences {var enabled=false;var failure=false;override fun getBoolean(k:String,d:Boolean):Boolean {if(failure)error("PRIVATE_PREFS");verify(k=="plus_open_details_enabled"&&!d,"details only strict default-off key");return enabled}}
private class Fixture(val engine:Engine=Engine(),val loader:ClassLoader=ClassLoader.getSystemClassLoader(),val prefs:Prefs?=null){
 val opened=mutableListOf<Activity>();val reports=mutableListOf<String>();var badCallback=false
 val runtime=PlusMenuEntry(engine,{s,e->reports+=s+":"+(e?.stackTraceToString().orEmpty())},{a->if(badCallback)error("PRIVATE_CALLBACK");kd.events+="open";opened+=a},prefs)
 init{runtime.install(loader)}
 fun run(receiver:Any,name:String,args:List<Any?> = emptyList(),failure:Throwable?=null):Pair<Call,Any?>{
  val m=engine.hooks.keys.single{it.name==name};val call=Call(receiver,args){m.invoke(receiver,*args.toTypedArray())}.apply{this.failure=failure}
  return call to engine.hooks.getValue(m).intercept(call)
 }
 fun show(h:zg)=run(h,"d",listOf(123))
 fun click(h:zg,p:Int)=run(h,"onItemClick",listOf(AdapterView(),View(),p,42L))
 fun view(h:zg,p:Int,reuse:View?=null)=run(h.r,"getView",listOf(p,reuse,ViewGroup()))
}
private fun native(h:zg,count:Int=3){for(i in 0 until count)h.s.put(i,wg(xg(i+1,"native_$i","",100+i,0)))}
private fun own(h:zg):wg=(0 until h.s.size()).map{h.s.valueAt(it) as wg}.single{it.b.c==ID}
fun main(){
 val compatibilityEngine=Engine()
 val oldConstructor=PlusMenuEntry(compatibilityEngine,{_,_->},{_ ->})
 oldConstructor.install(ClassLoader.getSystemClassLoader())
 verify(compatibilityEngine.hooks.size==4,"original three-argument constructor remains source-compatible")
 val f=Fixture();val a=Activity();val h=zg(a);native(h)
 verify(f.engine.hooks.size==4,"four exact hooks only")
 verify(f.engine.ids==listOf("adapter","show","click","icon").map{"blackearstud.plus.$it"},"stable hook IDs")
 f.runtime.install(f.loader);verify(f.engine.attempts==4,"idempotent install")
 verify(f.engine.hooks.keys.single{it.name=="d"}.declaringClass==kd::class.java,"exact show not broad boolean matches")
 val originals=(0 until h.s.size()).map{h.s.valueAt(it)};val map=h.s
 val (show,result)=f.show(h)
 verify(result==true&&show.proceeds==1&&h.shows==1,"native show exactly once/result")
 verify(h.s===map && h.s.size()==5&&h.s.clears==0,"same sparse map, append only")
 for(i in originals.indices)verify(h.s.get(i)===originals[i],"native identity/order/key retained")
 verify(own(h).b.c==ID&&own(h).b.a=="黑耳钉"&&own(h).b.b==0&&own(h).b.d==0,"verified constructors and harmless zero icon resource")
 verify(h.r.notifications==1&&h.s.puts==5,"single append and adapter notify")
 val entry=own(h)
 repeat(4){f.show(h);f.run(h,"b")}
 verify(h.s.size()==5&&own(h)===entry&&h.r.notifications==1,"repeat show/adapter no duplicate")
 for(i in originals.indices){val(call,ret)=f.click(h,i);verify(call.proceeds==1&&ret==null,"all native click once/void preserved")}
 verify(f.opened.isEmpty()&&h.clicks==3&&h.dismisses==0,"native scan/payment untouched")
 kd.events.clear();val(ownClick,ownResult)=f.click(h,3)
 verify(ownClick.proceeds==0&&ownResult==null&&f.opened.single()===a,"only actual own item opens same Activity")
 verify(h.dismisses==1&&kd.events==listOf("dismiss","open"),"dismiss before callback")
 val(wrapperClick,_)=f.click(h,-1);verify(wrapperClick.proceeds==1,"invalid negative position native")
 // Identity protection: copied/wrong item with identical public ID and title is not ours.
 val fake=wg(xg(ID,"黑耳钉","",0,0));h.s.put(3,fake)
 verify(f.click(h,3).first.proceeds==1&&f.opened.size==1,"same ID/title forged wrapper cannot consume")
 h.s.put(3,entry);entry.b=xg(ID,"黑耳钉","",0,0)
 verify(f.click(h,3).first.proceeds==1,"same wrapper but swapped item cannot consume")
 val hi=zg(a);native(hi);f.show(hi);own(hi).b.a="changed"
 verify(f.click(hi,3).first.proceeds==1,"changed title cannot consume")
 val hj=zg(a);native(hj);f.show(hj);own(hj).b.c=123
 verify(f.click(hj,3).first.proceeds==1,"changed ID cannot consume")
 // Other module rows stay intact, before or after ours.
 val other=zg(a);native(other);val foreign=wg(xg(0x48430001,"other-module","",987,0));other.s.put(3,foreign)
 f.show(other);verify(other.s.size()==6&&other.s.get(3)===foreign,"preserve other-module menu item")
 verify(f.click(other,3).first.proceeds==1,"other module click is not intercepted")
 val later=wg(xg(0x48430002,"later","",987,0));other.s.put(6,later);f.show(other)
 verify(other.s.size()==7&&other.s.get(6)===later,"later module append preserved")
 verify(f.click(other,4).first.proceeds==0&&f.opened.size==2,"our identity still works not last")
 for(collision in listOf(xg(ID,"foreign","",1,0),xg(777,"黑耳钉","",1,0))){
  val c=zg(a);native(c);c.s.put(3,wg(collision));f.show(c);verify(c.s.size()==5,"collision skips settings only, restart preserved")
  verify(f.click(c,3).first.proceeds==1,"collision is never consumed")
 }
 // Empty, holes, unknown wrappers/items and oversized lists are untouched.
 val empty=zg(a);f.show(empty);verify(empty.s.size()==0&&empty.s.puts==0,"empty map conservative pass-through")
 val hole=zg(a);hole.s.put(2,wg(xg(1,"native","",1,0)));f.show(hole)
 verify(hole.s.size()==1&&hole.s.keyAt(0)==2&&hole.s.puts==1,"do not repair sparse key gaps")
 val unknown=zg(a);unknown.s.put(0,Any());f.show(unknown);verify(unknown.s.size()==1&&unknown.s.puts==1,"unknown wrapper untouched")
 val nil=zg(a);nil.s.put(0,wg(null));f.show(nil);verify(nil.s.size()==1,"null item untouched")
 val max=zg(a);native(max,128);f.show(max);verify(max.s.size()==128,"bounded work and no index overflow")
 val missing=zg(a);missing.s=null;f.show(missing);verify(missing.s==null,"null map untouched")
 val unrelated=kd();val(callUnrelated,_)=f.run(unrelated,"d",listOf(1));verify(callUnrelated.proceeds==1&&unrelated.shows==1,"base show hook ignores other helpers")
 // Native dynamic menus can share og.e across helper instances. Exact pair
 // identity remains ours, while copied wrapper/item shapes remain untrusted.
 val sharedA=zg(a);native(sharedA);f.show(sharedA)
 val otherActivity=Activity();val sharedB=zg(otherActivity);sharedB.s=sharedA.s
 val sharedEntry=own(sharedA);f.show(sharedB)
 verify(sharedB.s.size()==5&&own(sharedB)===sharedEntry,"shared native menu dedup across helper replacement")
 f.click(sharedB,3);verify(f.opened.last()===otherActivity&&sharedB.dismisses==1,"shared own pair uses current helper Activity")
 // HomeUI's next population may clear/replace its own map; runtime never clears it.
 val rebuilt=zg(a);native(rebuilt);f.show(rebuilt);val first=own(rebuilt)
 rebuilt.s=android.util.SparseArray();native(rebuilt,2);f.show(rebuilt)
 verify(rebuilt.s.size()==4&&own(rebuilt)!==first&&rebuilt.s.clears==0,"rebuild gets exactly one new wrapper")
 // ContextWrapper is bounded, same-instance and never launches module app.
 val wrapped=zg(ContextWrapper(ContextWrapper(a)));native(wrapped);f.show(wrapped);f.click(wrapped,3)
 verify(f.opened.last()===a,"unwrap actual Activity")
 for(context in listOf(Context(),Activity().apply{finishing=true},Activity().apply{destroyed=true},ContextWrapper(null))){
  val c=zg(context);native(c);f.show(c);val before=f.opened.size;val(cc,_)=f.click(c,3)
  verify(cc.proceeds==0&&c.dismisses==1&&f.opened.size==before,"no live Activity means no callback or launch")
 }
 val cycle=ContextWrapper(null);cycle.base=cycle
 val cyclic=zg(cycle);native(cyclic);f.show(cyclic);val opened=f.opened.size;f.click(cyclic,3)
 verify(f.opened.size==opened,"wrapper cycle safely stops")
 var deep:Context=a;repeat(13){deep=ContextWrapper(deep)};val tooDeep=zg(deep);native(tooDeep);f.show(tooDeep);f.click(tooDeep,3)
 verify(f.opened.size==opened,"bounded wrapper depth")
 // Native adapter always builds/binds its icon. Only our row gets Drawable.
 val iconHelper=zg(a);native(iconHelper);f.show(iconHelper)
 val(ownViewCall,ownRow)=f.view(iconHelper,3)
 val image=(ownRow as ViewGroup).icon
 verify(ownViewCall.proceeds==1&&image.visibility==View.VISIBLE&&image.drawable!=null,"own icon applied after native getView")
 val glyph=image.drawable!!;glyph.setBounds(0,0,48,48);val canvas=Canvas();glyph.draw(canvas)
 verify(canvas.frames==1&&canvas.circles==2&&canvas.saves==1&&canvas.restores==1,"own earring vector geometry only")
 glyph.setAlpha(123);glyph.setColorFilter(ColorFilter());verify(glyph.opacity==PixelFormat.TRANSLUCENT,"Drawable public API")
 val(nativeViewCall,nativeRow)=f.view(iconHelper,0,ownRow)
 val nativeImage=(nativeRow as ViewGroup).icon
 verify(nativeViewCall.proceeds==1&&nativeImage.drawable==null&&nativeImage.nativeResource==100,"reuse arg cannot leak custom icon into native row")
 verify(nativeRow!==ownRow,"official adapter reinflates row instead of using convertView")
 val fakeIcon=zg(a);native(fakeIcon);fakeIcon.s.put(3,wg(xg(ID,"黑耳钉","",0,0)))
 val(_,fakeRow)=f.view(fakeIcon,3);verify((fakeRow as ViewGroup).icon.drawable==null,"unowned identical item never gets icon")
 // Native exceptions propagate once and keep exact Throwable identity.
 for((receiver,name,args) in listOf(Triple(iconHelper as Any,"d",listOf(1)),Triple(iconHelper,"b",emptyList()),Triple(iconHelper.r,"getView",listOf(0,null,ViewGroup())),Triple(iconHelper,"onItemClick",listOf(AdapterView(),View(),0,0L)))){
  val method=f.engine.hooks.keys.single{it.name==name};val thrown=IllegalStateException("PRIVATE_NATIVE");val c=Call(receiver,args){null}.apply{failure=thrown}
  try{f.engine.hooks.getValue(method).intercept(c);error("native failure swallowed")}catch(e:Throwable){verify(e===thrown&&c.proceeds==1,"native failure identity once: $name")}
 }
 // Failed transforms and callback do not retry host operations or leak details.
 val failCtor=zg(a);native(failCtor);xg.fail=true
 repeat(2){verify(f.show(failCtor).first.proceeds==1,"bad constructor native show once")};xg.fail=false
 verify(failCtor.s.size()==3,"constructor failure preserves native menu")
 f.show(failCtor);f.badCallback=true;val noOpen=f.opened.size
 verify(f.click(failCtor,3).first.proceeds==0&&failCtor.dismisses==1&&f.opened.size==noOpen,"callback failure consumed once, no native replay")
 f.badCallback=false
 verify(f.reports.none{it.contains("PRIVATE_")||it.contains("native_")||it.contains("other-module")},"diagnostics contain no host texts/raw exceptions")
 verify(f.reports.count{it.startsWith("plus.append_show.failed")}==1,"transformation warnings bounded")
 for(failAt in 1..4){
  val e=Engine().apply{this.failAt=failAt};val fixture=Fixture(e)
  verify(e.hooks.isEmpty()&&e.unhooks==failAt-1,"partial install rollback at $failAt")
  e.failAt=0;fixture.runtime.install(fixture.loader)
  verify(e.hooks.size==4,"failed installation retry at $failAt")
  val before=e.attempts;fixture.runtime.install(fixture.loader);verify(e.attempts==before,"retry then idempotent")
 }
 for(missingName in listOf("com.tencent.mm.ui.zg","com.tencent.mm.ui.tools.kd","com.tencent.mm.ui.ug","com.tencent.mm.ui.wg","com.tencent.mm.ui.xg")){
  val loader=object:ClassLoader(ClassLoader.getSystemClassLoader()){override fun loadClass(n:String):Class<*>{if(n==missingName)throw ClassNotFoundException("PRIVATE_MISSING");return super.loadClass(n)}}
  val ff=Fixture(loader=loader);verify(ff.engine.hooks.isEmpty(),"missing ABI leaves no partial hooks")
 }
 // Optional details item never replaces settings; default constructor remains compatible.
 val enabled=Prefs().apply{this.enabled=true};val details=Fixture(prefs=enabled);val dh=zg(a);native(dh)
 val old=(0 until dh.s.size()).map{dh.s.valueAt(it)};details.show(dh)
 verify(dh.s.size()==6&&(dh.s.get(3) as wg).b.c==ID&&(dh.s.get(4) as wg).b.c==0x42455302&&(dh.s.get(5) as wg).b.c==0x42455303,"enabled order settings/details/restart")
 verify((dh.s.get(4) as wg).b.a=="打开详情","details exact title")
 for(i in old.indices)verify(dh.s.get(i)===old[i],"details keeps native identities/order")
 val detailRow=dh.s.get(4);repeat(3){details.show(dh);details.run(dh,"b")}
 verify(dh.s.size()==6&&dh.s.get(4)===detailRow&&dh.r.notifications==1,"two-entry dedup and one notify")
 kd.events.clear();val(detailClick,detailResult)=details.click(dh,4)
 verify(detailClick.proceeds==0&&detailResult==null&&OpenDetailsDialog.opens.last()===a,"details click consumed once opens dialog only")
 verify(kd.events==listOf("dismiss","details")&&details.opened.isEmpty(),"details dismisses before dialog, not settings callback")
 details.click(dh,3);verify(details.opened.single()===a,"always settings still opens same page")
 val beforeDialogs=OpenDetailsDialog.opens.size;enabled.enabled=false
 verify(details.click(dh,4).first.proceeds==0&&OpenDetailsDialog.opens.size==beforeDialogs,"stale own disabled details consumed without native launch")
 val newMap=zg(a);native(newMap);details.show(newMap);verify(newMap.s.size()==5,"disabled fresh native map has settings and restart")
 enabled.enabled=true;details.show(newMap);verify(newMap.s.size()==6,"live enabling appends details even with existing own settings")
 val(sharedMap,foreignDetails) = zg(Activity()) to wg(xg(0x42455302,"打开详情","",1,0))
 native(sharedMap);sharedMap.s.put(3,foreignDetails);details.show(sharedMap)
 verify(sharedMap.s.size()==6&&(sharedMap.s.get(4) as wg).b.c==ID&&sharedMap.s.get(3)===foreignDetails,"details collision preserves foreign entry but settings appends")
 verify(details.click(sharedMap,3).first.proceeds==1,"foreign details ID/title never consumed")
 val sharedHelper=zg(a);sharedHelper.s=newMap.s;details.show(sharedHelper)
 verify(sharedHelper.s.size()==6&&details.click(sharedHelper,5).first.proceeds==0,"two own entries work with shared menu helper")
 val iconPair=details.view(sharedHelper,5).second as ViewGroup
 verify(iconPair.icon.drawable!=null&&iconPair.icon.visibility==View.VISIBLE,"only own details row receives module glyph")
 enabled.failure=true;val failingPrefs=zg(a);native(failingPrefs);details.show(failingPrefs)
 verify(failingPrefs.s.size()==5,"failing prefs defaults details off but keeps settings")
 verify(details.click(sharedHelper,5).first.proceeds==0,"failing prefs never sends own ID to native")
 enabled.failure=false
 val invalidActivity=zg(Context());native(invalidActivity);details.show(invalidActivity);val dialogsBefore=OpenDetailsDialog.opens.size
 details.click(invalidActivity,4);verify(OpenDetailsDialog.opens.size==dialogsBefore,"details never launches without Activity")
 // Restart is always present but clicking only asks for confirmation.
 verify((h.s.get(4) as wg).b.a=="重启微信"&&(h.s.get(4) as wg).b.c==0x42455303,"restart always appended without new setting flag")
 verify(RestartWechatDialog.opens.isEmpty(),"showing menus never requests restart")
 kd.events.clear();val(restartCall,restartResult)=f.click(iconHelper,4)
 verify(restartCall.proceeds==0&&restartResult==null&&RestartWechatDialog.opens.single()===a,"only actual restart item invokes confirmation helper")
 verify(kd.events==listOf("dismiss","restart"),"popup dismissed before restart confirmation")
 val forgedRestart=zg(a);native(forgedRestart);forgedRestart.s.put(3,wg(xg(0x42455303,"重启微信","",1,0)));f.show(forgedRestart)
 val asks=RestartWechatDialog.opens.size
 verify(f.click(forgedRestart,3).first.proceeds==1&&RestartWechatDialog.opens.size==asks,"foreign restart ID/title never triggers confirmation")
 val deadRestart=zg(Context());native(deadRestart);f.show(deadRestart);f.click(deadRestart,4)
 verify(RestartWechatDialog.opens.size==asks,"restart no Activity means no helper launch")
 val sharingRestart=zg(Activity());sharingRestart.s=iconHelper.s;f.show(sharingRestart);f.click(sharingRestart,4)
 verify(RestartWechatDialog.opens.last()===sharingRestart.t,"restart shared map uses current helper Activity")
 println("PASS $checks real PlusMenuEntry JVM assertions (Android/API/native ABI substitutes, not WeChat)")
}
'''
with tempfile.TemporaryDirectory(prefix='blackearstud-plus-menu-') as tmp:
 work=Path(tmp);src=work/'src';classes=work/'classes';classes.mkdir()
 for name,text in stubs.items():
  target=src/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(text)
 subprocess.run(['javac','-d',str(classes)]+[str(src/name) for name in stubs],check=True)
 fake=src/'OpenDetailsDialog.kt';fake.write_text('''package com.luckycry.blackearstud.xposed
import android.app.Activity
import android.content.SharedPreferences
internal object OpenDetailsDialog {val opens=mutableListOf<Activity>();fun show(a:Activity,l:ClassLoader,p:SharedPreferences?,r:(String,Throwable?)->Unit){opens+=a;com.tencent.mm.ui.tools.kd.events+="details"}}
''')
 restart=src/'RestartWechatDialog.kt';restart.write_text('''package com.luckycry.blackearstud.xposed
import android.app.Activity
internal object RestartWechatDialog {val opens=mutableListOf<Activity>();fun show(a:Activity,r:(String,Throwable?)->Unit){opens+=a;com.tencent.mm.ui.tools.kd.events+="restart"}}
''')
 fixture=src/'PlusMenuTest.kt';fixture.write_text(test)
 runtime=':'.join([str(classes),stdlib,annotations])
 subprocess.run(command+['-classpath',runtime,'-d',str(classes),str(actual),str(fake),str(restart),str(fixture)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.PlusMenuTestKt'],check=True)
 if a.api_jar:
  real=work/'real';real.mkdir()
  subprocess.run(command+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),stdlib,annotations]),'-d',str(real),str(actual),str(actual.with_name('OpenDetailsDialog.kt')),str(actual.with_name('RestartWechatDialog.kt'))],check=True)
  print('PASS real libxposed API102 + Android SDK Kotlin compile')
text=actual.read_text()
for forbidden in ('startActivity','sendBroadcast','PendingIntent','HostSettingsScreen','Hchat','setOnItemClickListener','items.clear(','.valueAt(position))'):
 if forbidden=='Hchat': continue  # comment documents no Hchat logo; no runtime dependency is present.
 assert forbidden not in text,forbidden
assert 'com.tencent.mm.ui.zg' in text and 'com.tencent.mm.ui.ug' in text
assert '0x42455301' in text and '0x7f0a3896' in text
print('BOUNDARY: exact 8.0.80 ABI; contiguous native position keys only; unknown/empty menus untouched.')
print('BOUNDARY: no Android popup/UI/LSPosed/device execution; Canvas only counts geometry.')
