#!/usr/bin/env python3
"""Actual title options/runtime compiled with API/Android substitutes; not device/pixel/role certification."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path)
p.add_argument('--api-jar',type=Path)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
def jar(g,n,v):
 fs=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(fs)==1,(n,fs);return str(fs[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cmd=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
actual=[root/'app/src/main/java/com/luckycry/blackearstud/config/MemberTitleOptions.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/MemberTitleRuntime.kt']
stubs={
'android/content/SharedPreferences.java':'''package android.content;import java.util.*;public interface SharedPreferences {Map<String,?> getAll();boolean getBoolean(String k,boolean d);void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}}''',
'android/content/Context.java':'''package android.content;public class Context{public android.content.res.Resources getResources(){return new android.content.res.Resources();}}''',
'android/app/Application.java':'package android.app;public class Application extends android.content.Context {}',
'android/content/res/Resources.java':'package android.content.res;public class Resources{public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}}',
'android/util/DisplayMetrics.java':'package android.util;public class DisplayMetrics {public float density=1,scaledDensity=1;}',
'android/os/Bundle.java':'''package android.os;import java.util.*;public class Bundle{public Map<String,Object> data=new HashMap<>();public void putString(String k,String v){data.put(k,v);}public void putBoolean(String k,boolean v){data.put(k,v);}public void putInt(String k,int v){data.put(k,v);}public void putFloat(String k,float v){data.put(k,v);}public Object get(String k){return data.get(k);}public boolean containsKey(String k){return data.containsKey(k);}public Set<String> keySet(){return data.keySet();}}''',
'android/os/Looper.java':'package android.os;public class Looper{private static final Looper MAIN=new Looper();public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return MAIN;}}',
'android/os/Handler.java':'''package android.os;public class Handler{public static final java.util.Queue<Runnable> tasks=new java.util.concurrent.ConcurrentLinkedQueue<>();public Handler(Looper l){}public boolean post(Runnable r){tasks.add(r);return true;}public static void drain(){Runnable r;while((r=tasks.poll())!=null)r.run();}}''',
'android/view/View.java':'package android.view;public class View{public static final int VISIBLE=0,GONE=8;public int visibility=0;public int getVisibility(){return visibility;}}',
'android/widget/TextView.java':'package android.widget;public class TextView extends android.view.View{public CharSequence text="";public CharSequence getText(){return text;}public void setText(CharSequence s){text=s;}}',
'android/graphics/Shader.java':'package android.graphics;public class Shader{public enum TileMode{CLAMP}}',
'android/graphics/LinearGradient.java':'package android.graphics;public class LinearGradient extends Shader{public LinearGradient(float x,float y,float x2,float y2,int c,int c2,TileMode m){}}',
'android/graphics/Color.java':'package android.graphics;public class Color{public static int parseColor(String s){return (int)Long.parseLong(s.substring(1),16);}}',
'android/graphics/Paint.java':'''package android.graphics;public class Paint{public float textSize;public boolean isAntiAlias;public Shader shader;public int color;public Paint(){}public Paint(Paint p){textSize=p.textSize;}public float measureText(String s){return s.length()*textSize/2;}public void setTextSize(float v){textSize=v;}public void setAntiAlias(boolean v){isAntiAlias=v;}public void setShader(Shader s){shader=s;}public Shader getShader(){return shader;}public void setColor(int c){color=c;}public int getColor(){return color;}public FontMetricsInt getFontMetricsInt(){return new FontMetricsInt();}public FontMetrics getFontMetrics(){return new FontMetrics();}public static class FontMetricsInt{public int ascent=-12,descent=3,top=-12,bottom=3;}public static class FontMetrics{public float ascent=-12,descent=3;}}''',
'android/graphics/Canvas.java':'package android.graphics;public class Canvas{public int boxes,texts;public void drawRoundRect(float l,float t,float r,float b,float x,float y,Paint p){boxes++;}public void drawText(String s,float x,float y,Paint p){texts++;}}',
'android/text/Spanned.java':'package android.text;public interface Spanned extends CharSequence{int SPAN_EXCLUSIVE_EXCLUSIVE=33;<T>T[] getSpans(int s,int e,Class<T> c);int getSpanStart(Object o);int getSpanEnd(Object o);}',
'android/text/SpannableStringBuilder.java':'''package android.text;import java.util.*;public class SpannableStringBuilder implements Spanned{private StringBuilder text;private final Map<Object,int[]> spans=new LinkedHashMap<>();public SpannableStringBuilder(CharSequence s){text=new StringBuilder(s);if(s instanceof Spanned){Spanned p=(Spanned)s;for(Object x:p.getSpans(0,s.length(),Object.class))spans.put(x,new int[]{p.getSpanStart(x),p.getSpanEnd(x)});}}public SpannableStringBuilder append(CharSequence s){int pos=length();text.append(s);if(s instanceof Spanned){Spanned p=(Spanned)s;for(Object x:p.getSpans(0,s.length(),Object.class))spans.put(x,new int[]{pos+p.getSpanStart(x),pos+p.getSpanEnd(x)});}return this;}public void setSpan(Object x,int s,int e,int flags){spans.put(x,new int[]{s,e});}public void removeSpan(Object x){spans.remove(x);}public SpannableStringBuilder delete(int s,int e){text.delete(s,e);for(int[] b:spans.values()){if(b[0]>=e){b[0]-=e-s;b[1]-=e-s;}}return this;}public int length(){return text.length();}public char charAt(int i){return text.charAt(i);}public CharSequence subSequence(int s,int e){return text.subSequence(s,e);}public String toString(){return text.toString();}public int getSpanStart(Object x){return spans.containsKey(x)?spans.get(x)[0]:-1;}public int getSpanEnd(Object x){return spans.containsKey(x)?spans.get(x)[1]:-1;}@SuppressWarnings("unchecked")public <T>T[] getSpans(int s,int e,Class<T> c){List<T> out=new ArrayList<>();for(Object x:spans.keySet())if(c.isInstance(x))out.add((T)x);return out.toArray((T[])java.lang.reflect.Array.newInstance(c,out.size()));}}''',
'android/text/style/ReplacementSpan.java':'package android.text.style;public abstract class ReplacementSpan {public abstract int getSize(android.graphics.Paint p,CharSequence t,int s,int e,android.graphics.Paint.FontMetricsInt f);public abstract void draw(android.graphics.Canvas c,CharSequence t,int s,int e,float x,int top,int y,int bottom,android.graphics.Paint p);}',
'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object>getArgs();Object proceed()throws Throwable;}}''',
'com/tencent/mm/ui/chatting/viewitems/h0.java':'package com.tencent.mm.ui.chatting.viewitems;public class h0{public android.widget.TextView userTV;}',
'com/tencent/mm/ui/chatting/viewitems/b0.java':'package com.tencent.mm.ui.chatting.viewitems;public class b0{public void p(h0 h,wk5.d d,com.tencent.mm.storage.f9 f,String s){}}',
'com/tencent/mm/storage/f9.java':'package com.tencent.mm.storage;public class f9{}',
'wk5/d.java':'package wk5;public class d{public String room="room@chatroom";public String x(){return room;}}',
'w41/z1.java':'package w41;public class z1{public static String account="self";public static String u(){return account;}}',
'lm/y1.java':'package lm;public class y1{public String field_roomowner="owner",field_memberlist="owner;admin;member;self";public byte[] field_roomdata=new byte[]{1};}',
'com/tencent/mm/storage/a3.java':'package com.tencent.mm.storage;public class a3 extends lm.y1{}',
'com/tencent/mm/storage/b3.java':'package com.tencent.mm.storage;public class b3{public static a3 row=new a3();public static int reads;public a3 I1(String room){reads++;return row;}}',
'w12/a.java':'package w12;public class a{public com.tencent.mm.storage.b3 a(){return new com.tencent.mm.storage.b3();}}',
'com/tencent/mm/protobuf/f.java':'package com.tencent.mm.protobuf;public class f{public f parseFrom(byte[] b){return this;}}',
'vo/b.java':'package vo;public class b{public String d;public int f;public b(String d,int f){this.d=d;this.f=f;}}',
'vo/a.java':'package vo;public class a extends com.tencent.mm.protobuf.f{public java.util.LinkedList<b>d=new java.util.LinkedList<>();public a(){d.add(new b("owner",0));d.add(new b("admin",0x800));d.add(new b("member",0));d.add(new b("self",0));}}',
}
with tempfile.TemporaryDirectory(prefix='blackearstud-member-title-') as d:
 work=Path(d);src=work/'src';classes=work/'classes';classes.mkdir()
 for name,text in stubs.items():
  f=src/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 test=src/'TitleTest.kt';test.write_text(r'''package com.luckycry.blackearstud.xposed
import android.os.Bundle
import android.widget.TextView
import android.text.Spanned
import android.text.SpannableStringBuilder
import android.text.style.ReplacementSpan
import android.content.SharedPreferences
import com.luckycry.blackearstud.config.MemberTitleOptions as O
import io.github.libxposed.api.XposedInterface as API
private var checks=0
private fun ok(b:Boolean){check(b){"title case $checks"};checks++}
private class Prefs:SharedPreferences {val values=mutableMapOf<String,Any>();var listener:SharedPreferences.OnSharedPreferenceChangeListener?=null;override fun getAll()=values;override fun getBoolean(k:String,d:Boolean)=values[k] as? Boolean ?: d;override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listener=l}}
private class Engine:API {var hooks=0;lateinit var callback:API.Hooker;override fun hook(e:java.lang.reflect.Executable):API.HookBuilder{ok(e.name=="p");hooks++;return object:API.HookBuilder{override fun setId(id:String)=this;override fun intercept(h:API.Hooker):API.HookHandle{callback=h;return object:API.HookHandle{}}}}}
private class Call(val argsValue:List<Any>,val action:()->Unit):API.Chain{var calls=0;override fun getArgs()=argsValue;override fun proceed():Any {calls++;action();return this}}
fun main(){
 val defaults=O();ok(defaults.validated());ok(O.allowedKeys.size==19);ok(O.booleanKeys.size==1);ok(O.floatKeys.size==1);ok(O.intKeys.size==5);ok(O.stringKeys.size==12)
 val b=Bundle();defaults.writeTo(b);ok(O.fromBundle(b)==defaults);ok(defaults.preferenceMap().keys==O.allowedKeys)
 for(key in O.allowedKeys){val wrong=Bundle();if(key in O.stringKeys)wrong.putInt(key,9) else wrong.putString(key,"wrong");try{val out=O.fromBundle(wrong);ok(!out.validated())}catch(_:IllegalArgumentException){ok(true)}}
 for(n in listOf(8f,10f,16f))ok(defaults.copy(textSize=n).validated())
 for(n in listOf(7f,17f,Float.NaN,Float.POSITIVE_INFINITY))ok(!defaults.copy(textSize=n).validated())
 for(n in listOf(-1,13))ok(!defaults.copy(cornerRadius=n).validated())
 for(n in listOf(-1,13))ok(!defaults.copy(paddingHorizontal=n).validated())
 for(n in listOf(-1,7))ok(!defaults.copy(paddingVertical=n).validated())
 for(n in listOf(-1,17))ok(!defaults.copy(gap=n).validated())
 for(n in listOf(-9,9))ok(!defaults.copy(offsetY=n).validated())
 for(c in listOf("#123456","#80123456","#123456,#87654321"))ok(defaults.copy(ownerBackground=c).validated())
 for(c in listOf("red","#fff","#123456,","#123456,#123456,#123456"," #123456"))ok(!defaults.copy(ownerBackground=c).validated())
 ok(defaults.copy(ownerName="😀😀😀😀😀😀😀😀").validated());ok(!defaults.copy(ownerName="123456789").validated());ok(!defaults.copy(ownerName="x\ny").validated())
 val rules="room@chatroom|member=测试\nother@chatroom|member=另一群"
 val styled=defaults.copy(customRules=rules);ok(styled.validated());ok(styled.customTitle("room@chatroom","member")=="测试");ok(styled.customTitle("else@chatroom","member")==null)
 for(r in listOf("room|member=bad","room@chatroom|bad\n=title","room@chatroom|member=123456789","room@chatroom|member=a\nroom@chatroom|member=b"))ok(!defaults.copy(customRules=r).validated())
 ok(MemberTitleRuntime.select(styled,0,"自定义")?.first=="群主");ok(MemberTitleRuntime.select(styled,1,"自定义")?.first=="管理员")
 ok(MemberTitleRuntime.select(styled,2,"自定义")?.first=="自定义");ok(MemberTitleRuntime.select(styled.copy(showMembers=false),2,null)==null);ok(MemberTitleRuntime.select(styled,9,null)==null)
 val prefs=Prefs();ok(O.fromPreferences(prefs)==defaults);prefs.values.putAll(styled.preferenceMap());ok(O.fromPreferences(prefs)==styled);prefs.values[O.KEY_TEXT_SIZE]="bad";ok(O.fromPreferences(prefs)==defaults);prefs.values.clear()
 val engine=Engine();val reports=mutableListOf<String>();val runtime=MemberTitleRuntime(engine,android.app.Application(),prefs){s,e->reports+=s+":"+e?.message}
 runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader());ok(engine.hooks==1)
 val tv=TextView();val holder=com.tencent.mm.ui.chatting.viewitems.h0();holder.userTV=tv;val ctx=wk5.d()
 fun bind(sender:String,name:CharSequence="昵称",visible:Int=0):Call {val c=Call(listOf(holder,ctx,com.tencent.mm.storage.f9(),sender)){tv.text=name;tv.visibility=visible};val result=engine.callback.intercept(c);ok(c.calls==1 && result===c);return c}
 fun drain(){val f=MemberTitleRuntime::class.java.getDeclaredField("worker");f.isAccessible=true;val pool=f.get(runtime) as java.util.concurrent.ThreadPoolExecutor;pool.submit{}.get();android.os.Handler.drain()}
 bind("member");drain();ok(tv.text.toString()=="昵称");ok(com.tencent.mm.storage.b3.reads==0)
 prefs.values["group_member_title_enabled"]=true
 val native=SpannableStringBuilder("昵称");val nativeSpan=Any();native.setSpan(nativeSpan,0,1,33)
 bind("owner",native);drain();ok(tv.text.toString()=="\uFFFC昵称");ok((tv.text as Spanned).getSpans(0,tv.text.length,Any::class.java).contains(nativeSpan));ok(com.tencent.mm.storage.b3.reads==1)
 val replacement=(tv.text as Spanned).getSpans(0,tv.text.length,ReplacementSpan::class.java).single();val label=replacement.javaClass.getDeclaredField("label");label.isAccessible=true;ok(label.get(replacement)=="群主")
 val paint=android.graphics.Paint();val fm=android.graphics.Paint.FontMetricsInt();ok(replacement.getSize(paint,tv.text,0,1,fm)>0);val canvas=android.graphics.Canvas();replacement.draw(canvas,tv.text,0,1,0f,0,20,40,paint);ok(canvas.boxes==1 && canvas.texts==1)
 bind("admin");drain();ok(label.get((tv.text as Spanned).getSpans(0,tv.text.length,ReplacementSpan::class.java).single())=="管理员");ok(com.tencent.mm.storage.b3.reads==1)
 prefs.values.putAll(styled.preferenceMap());bind("member");drain();ok(label.get((tv.text as Spanned).getSpans(0,tv.text.length,ReplacementSpan::class.java).single())=="测试")
 bind("member");drain();ok(tv.text.toString().count{it=='\uFFFC'}==1)
 bind("unknown");drain();ok(tv.text.toString()=="昵称")
 bind("member",visible=8);drain();ok(tv.visibility==8 && tv.text.toString()=="昵称")
 ctx.room="friend";bind("member");drain();ok(tv.text.toString()=="昵称");ctx.room="room@chatroom"
 prefs.values["group_member_title_enabled"]=false;bind("member");drain();ok(tv.text.toString()=="昵称")
 val error=IllegalStateException("PRIVATE_NATIVE");val fail=Call(listOf(holder,ctx,com.tencent.mm.storage.f9(),"member")){throw error};try{engine.callback.intercept(fail);error("not thrown")}catch(e:IllegalStateException){ok(e===error && fail.calls==1)}
 prefs.values["group_member_title_enabled"]=true
 // Queued result cannot decorate a reused label or an account that changed meanwhile.
 val ef=MemberTitleRuntime::class.java.getDeclaredField("worker");ef.isAccessible=true;val pool=ef.get(runtime) as java.util.concurrent.ThreadPoolExecutor
 var gate=java.util.concurrent.CountDownLatch(1);val start=java.util.concurrent.CountDownLatch(1)
 pool.execute{start.countDown();gate.await()};start.await();ctx.room="second@chatroom";bind("member");tv.text="复用后的昵称";gate.countDown();drain();ok(tv.text.toString()=="复用后的昵称")
 gate=java.util.concurrent.CountDownLatch(1);val start2=java.util.concurrent.CountDownLatch(1)
 pool.execute{start2.countDown();gate.await()};start2.await();ctx.room="third@chatroom";bind("member");w41.z1.account="other";gate.countDown();drain();ok(tv.text.toString()=="昵称")
 // Account refresh must not reuse the old account's role cache or provider.
 com.tencent.mm.storage.b3.row=null;bind("member");drain();ok(tv.text.toString()=="昵称");val misses=com.tencent.mm.storage.b3.reads
 bind("member");drain();ok(tv.text.toString()=="昵称");ok(com.tencent.mm.storage.b3.reads==misses)
 // Colors may be gradients; drawing remains isolated in a copied Paint.
 w41.z1.account="self";ctx.room="fourth@chatroom";com.tencent.mm.storage.b3.row=com.tencent.mm.storage.a3()
 prefs.values.putAll(styled.copy(customBackground="#123456,#654321",customText="#FFFFFF,#AAAAAA").preferenceMap());bind("member");drain()
 val gradient=(tv.text as Spanned).getSpans(0,tv.text.length,ReplacementSpan::class.java).single();val gp=android.graphics.Paint();gp.color=123
 val gc=android.graphics.Canvas();gradient.draw(gc,tv.text,0,1,3f,0,20,40,gp);ok(gc.boxes==1&&gc.texts==1&&gp.color==123&&gp.shader==null)
 prefs.values["group_member_title_enabled"]=false;prefs.listener!!.onSharedPreferenceChanged(prefs,"group_member_title_enabled");android.os.Handler.drain();ok(tv.text.toString()=="昵称")
 ok(reports.none{it.contains("room@chatroom")||it.contains("PRIVATE_NATIVE")})
 println("PASS $checks real member-title options/runtime JVM assertions (substitutes, not device)")
}
''')
 runtime=':'.join([str(classes),stdlib,annotations])
 subprocess.run(cmd+['-classpath',runtime,'-d',str(classes)]+[str(f) for f in actual]+[str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.TitleTestKt'],check=True)
 if a.android_jar and a.api_jar:
  real=work/'real';real.mkdir();subprocess.run(cmd+['-classpath',':'.join([str(a.android_jar),str(a.api_jar),stdlib,annotations]),'-d',str(real)]+[str(f) for f in actual],check=True)
  print('PASS actual member-title API102/SDK compilation')
 else:print('SKIP additional API102/SDK compile; provide --api-jar and --android-jar')
print('BOUNDARY: roles/canvas/text use substitutes; no real WeChat, Android rendering, database or LSPosed run')
