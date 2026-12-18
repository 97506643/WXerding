#!/usr/bin/env python3
"""Actual runtime with JVM Android/native substitutes; never requests a real voice service."""
from pathlib import Path
import argparse, subprocess, tempfile, hashlib, json
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',required=True,type=Path)
p.add_argument('--android-jar',type=Path)
p.add_argument('--api-jar',type=Path)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/AutoVoiceTextRuntime.kt'
before_hash=hashlib.sha256(actual.read_bytes()).hexdigest()
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cmd=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
with tempfile.TemporaryDirectory(prefix='blackearstud-auto-voice-') as d:
 w=Path(d);src=w/'src';classes=w/'classes';classes.mkdir()
 def put(n,t):
  f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(t);return f
 stubs={
 'android/content/SharedPreferences.java':'''package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean d);void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}}''',
 'android/app/Application.java':'package android.app;public class Application{}',
 'android/app/Activity.java':'''package android.app;public class Activity{public boolean finishing,destroyed,focus=true;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public boolean hasWindowFocus(){return focus;}}''',
 'android/view/View.java':'''package android.view;public class View{public boolean attached=true,shown=true;public boolean isAttachedToWindow(){return attached;}public boolean isShown(){return shown;}}''',
 'android/os/Looper.java':'''package android.os;public class Looper{static final Looper MAIN=new Looper();public static boolean off;public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return off?new Looper():MAIN;}}''',
 'android/os/Handler.java':'''package android.os;import java.util.*;public class Handler{static final List<Runnable> jobs=new ArrayList<>();public Handler(Looper l){}public boolean postDelayed(Runnable r,long t){jobs.add(r);return true;}public static void drain(){List<Runnable> c=new ArrayList<>(jobs);jobs.clear();for(Runnable r:c)r.run();}public static int pending(){return jobs.size();}}''',
 'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String s);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object proceed()throws Throwable;}}''',
 'lm/d8.java':'''package lm;public class d8{public long id=1;public String talker="room@chatroom";public int type=34;public long getMsgId(){return id;}public String O0(){return talker;}public int getType(){return type;}}''',
 'com/tencent/mm/storage/f9.java':'''package com.tencent.mm.storage;public class f9 extends lm.d8{public boolean showing,revoked,ready=true;public boolean a2(){return showing;}public boolean U2(){return revoked;}}''',
 'xn5/a.java':'package xn5;public class a{public com.tencent.mm.storage.f9 b;}',
 'qm5/d.java':'package qm5;public class d{public xn5.a d;}',
 'ho/e.java':'package ho;public interface e{}',
 'qk5/n2.java':'package qk5;public interface n2 extends ho.e{}',
 'com/tencent/mm/ui/chatting/component/gp.java':'''package com.tencent.mm.ui.chatting.component;public class gp implements qk5.n2{public boolean queued;public boolean y0(long n){return queued;}}''',
 'com/tencent/mm/ui/chatting/manager/c.java':'''package com.tencent.mm.ui.chatting.manager;public class c{public ho.e component=new com.tencent.mm.ui.chatting.component.gp();public ho.e a(Class<?> c){return component;}}''',
 'wk5/d.java':'''package wk5;public class d{public com.tencent.mm.ui.chatting.manager.c c=new com.tencent.mm.ui.chatting.manager.c();public android.app.Activity activity=new android.app.Activity();public String room="room@chatroom";public android.app.Activity g(){return activity;}public String x(){return room;}}''',
 'w41/z1.java':'''package w41;public class z1{public static String account="self";public static String u(){return account;}}''',
 'com/tencent/mm/ui/chatting/viewitems/h0.java':'''package com.tencent.mm.ui.chatting.viewitems;public class h0{public android.view.View convertView=new android.view.View();public int pos=7;public int getAdapterPosition(){return pos;}}''',
 'com/tencent/mm/ui/chatting/viewitems/gq.java':'''package com.tencent.mm.ui.chatting.viewitems;public class gq{public void n(h0 h,wk5.d p,qm5.d w,String s){}}''',
 'com/tencent/mm/ui/chatting/viewitems/nq.java':'''package com.tencent.mm.ui.chatting.viewitems;public class nq{public void n(h0 h,wk5.d p,qm5.d w,String s){}}''',
 'com/tencent/mm/ui/chatting/viewitems/sq.java':'''package com.tencent.mm.ui.chatting.viewitems;public class sq{public static int calls,position,source,readyCalls;public static boolean mark,fail;public static Object page,msg,component;public static boolean p(com.tencent.mm.storage.f9 m){readyCalls++;return m.ready;}public static boolean c(int n,wk5.d p,com.tencent.mm.storage.f9 m,qk5.n2 t,boolean b,int s){calls++;position=n;page=p;msg=m;component=t;mark=b;source=s;if(fail)throw new IllegalStateException("SECRET_VOICE_PATH");return true;}}'''
 }
 for n,t in stubs.items():put(n,t)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 test=put('Test.kt',r'''package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import io.github.libxposed.api.XposedInterface as API
import java.lang.reflect.Executable
import com.tencent.mm.ui.chatting.viewitems.*
private var checks=0
private fun test(b:Boolean){check(b){"case $checks"};checks++}
class Prefs:SharedPreferences{var enabled=true;var fail=false;var listener:SharedPreferences.OnSharedPreferenceChangeListener?=null
 override fun getBoolean(k:String,d:Boolean):Boolean{test(k=="auto_voice_text_enabled");if(fail)error("secret");return enabled}
 override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listener=l}}
class Engine:API{val hooks=linkedMapOf<String,API.Hooker>();var count=0;var failAt=0;var removed=0
 override fun hook(e:Executable):API.HookBuilder{val stage=e.declaringClass.simpleName;return object:API.HookBuilder{
 override fun setId(s:String):API.HookBuilder{test(s.startsWith("blackearstud.voice.auto_text."));return this}
 override fun intercept(h:API.Hooker):API.HookHandle{count++;if(count==failAt)error("install");hooks[stage]=h;return object:API.HookHandle{override fun unhook(){removed++;hooks.remove(stage)}}}}}}
class Call(private val values:List<Any?>):API.Chain{var n=0;var failure:Throwable?=null;val marker=Any()
 override fun getArgs():List<Any?> = values
 override fun proceed():Any{n++;failure?.let{throw it};return marker}}
class Row{val holder=h0();val page=wk5.d();val msg=com.tencent.mm.storage.f9();val wrapper=qm5.d().apply{d=xn5.a().apply{b=msg}}
 fun call()=Call(listOf(holder,page,wrapper,"room@chatroom"))}
fun main(){
 val loader=ClassLoader.getSystemClassLoader();val reports=mutableListOf<String>();val prefs=Prefs();val engine=Engine()
 val runtime=AutoVoiceTextRuntime(engine,Application(),prefs){s,e->reports+=s+":"+e?.message}
 runtime.install(loader);runtime.install(loader);test(engine.hooks.size==2&&engine.count==2)
 fun bind(row:Row,which:String="gq"):Call{val c=row.call();test(engine.hooks.getValue(which).intercept(c)===c.marker);test(c.n==1);return c}
 fun noRequest(config:(Row)->Unit){val row=Row();row.msg.id=100+checks.toLong();config(row);val n=sq.calls;bind(row);Handler.drain();test(sq.calls==n)}
 prefs.enabled=false;noRequest{};prefs.enabled=true
 prefs.fail=true;noRequest{};prefs.fail=false
 noRequest{it.msg.type=1};noRequest{it.msg.id=0};noRequest{it.msg.showing=true};noRequest{it.msg.revoked=true}
 noRequest{it.msg.ready=false};noRequest{(it.page.c.component as com.tencent.mm.ui.chatting.component.gp).queued=true}
 noRequest{it.page.room="another"};noRequest{it.page.activity.focus=false};noRequest{it.page.activity.finishing=true}
 noRequest{it.page.activity.destroyed=true};noRequest{it.holder.convertView.attached=false};noRequest{it.holder.convertView.shown=false}
 noRequest{it.holder.pos=-1};noRequest{it.msg.talker=""}
 // Real bind timing: a holder can be bound before becoming visible/attached/focused.
 var timingId=2000L
 for(which in listOf("gq","nq"))for(mode in 0..2){
  val early=Row();early.msg.id=timingId++;val count=sq.calls
  when(mode){0->early.holder.convertView.attached=false;1->early.page.activity.focus=false;else->early.holder.convertView.shown=false}
  bind(early,which);test(Handler.pending()==1&&sq.calls==count)
  early.holder.convertView.attached=true;early.page.activity.focus=true;early.holder.convertView.shown=true
  Handler.drain();test(sq.calls==count+1&&sq.msg===early.msg&&sq.mark&&sq.source==2)
  bind(early,which);Handler.drain();test(sq.calls==count+1)
 }
 val stillDetached=Row();stillDetached.msg.id=timingId++;stillDetached.holder.convertView.attached=false
 val timingCount=sq.calls;bind(stillDetached);test(Handler.pending()==1);Handler.drain();test(sq.calls==timingCount)
 val stopsBeforeVisible=Row();stopsBeforeVisible.msg.id=timingId++;stopsBeforeVisible.holder.convertView.shown=false
 bind(stopsBeforeVisible);prefs.enabled=false;prefs.listener!!.onSharedPreferenceChanged(prefs,"auto_voice_text_enabled");stopsBeforeVisible.holder.convertView.shown=true
 Handler.drain();test(sq.calls==timingCount);prefs.enabled=true;prefs.listener!!.onSharedPreferenceChanged(prefs,"auto_voice_text_enabled")
 val row=Row();val before=sq.calls;bind(row);test(sq.calls==before);Handler.drain();test(sq.calls==before+1)
 test(sq.position==7&&sq.source==2&&sq.mark);test(sq.page===row.page&&sq.msg===row.msg&&sq.component===row.page.c.component)
 bind(row);Handler.drain();test(sq.calls==before+1)
 val outgoing=Row();outgoing.msg.id=2;bind(outgoing,"nq");Handler.drain();test(sq.calls==before+2)
 val recycled=Row();recycled.msg.id=3;bind(recycled);val replacement=qm5.d().apply{d=xn5.a().apply{b=com.tencent.mm.storage.f9().apply{id=4;type=1}}}
 val c=Call(listOf(recycled.holder,recycled.page,replacement,"room@chatroom"));engine.hooks.getValue("gq").intercept(c);Handler.drain();test(sq.calls==before+2)
 val switch=Row();switch.msg.id=5;bind(switch);w41.z1.account="newself";Handler.drain();test(sq.calls==before+2);w41.z1.account="self"
 val closing=Row();closing.msg.id=6;bind(closing);prefs.enabled=false;prefs.listener!!.onSharedPreferenceChanged(prefs,"auto_voice_text_enabled");prefs.enabled=true;prefs.listener!!.onSharedPreferenceChanged(prefs,"auto_voice_text_enabled");Handler.drain();test(sq.calls==before+2)
 val stale=Row();stale.msg.id=7;bind(stale);stale.holder.convertView=android.view.View();Handler.drain();test(sq.calls==before+2)
 val hidden=Row();hidden.msg.id=71;bind(hidden);hidden.page.activity.focus=false;Handler.drain();test(sq.calls==before+2)
 val changed=Row();changed.msg.id=72;bind(changed);changed.msg.id=73;Handler.drain();test(sq.calls==before+2)
 val queuedLater=Row();queuedLater.msg.id=74;bind(queuedLater);(queuedLater.page.c.component as com.tencent.mm.ui.chatting.component.gp).queued=true;Handler.drain();test(sq.calls==before+2)
 val missing=Call(listOf(null,null,null,""));engine.hooks.getValue("gq").intercept(missing);Handler.drain();test(missing.n==1&&sq.calls==before+2)
 android.os.Looper.off=true;noRequest{};android.os.Looper.off=false
 val failing=Row();failing.msg.id=8;sq.fail=true;bind(failing);Handler.drain();test(sq.calls==before+3);bind(failing);Handler.drain();test(sq.calls==before+3);sq.fail=false
 test(reports.none{it.contains("SECRET")||it.contains("room@chatroom")});test(reports.any{it.contains("request.failed")})
 val native=Row().call();val ex=IllegalArgumentException("native");native.failure=ex
 try{engine.hooks.getValue("gq").intercept(native);error("expected")}catch(e:Throwable){test(e===ex&&native.n==1)}
 val nullEngine=Engine();AutoVoiceTextRuntime(nullEngine,Application(),null){_,_->}.install(loader);val nullCall=Row().call();val n=sq.calls;nullEngine.hooks.getValue("gq").intercept(nullCall);Handler.drain();test(nullCall.n==1&&sq.calls==n)
 val bad=Engine().apply{failAt=2};val retry=AutoVoiceTextRuntime(bad,Application(),prefs){_,_->}
 try{retry.install(loader);error("expected")}catch(_:IllegalStateException){test(bad.removed==1&&bad.hooks.isEmpty())};bad.failAt=0;retry.install(loader);test(bad.hooks.size==2)
 println("PASS $checks real AutoVoiceTextRuntime JVM assertions (Android/API/native substitutes, no voice service)")
}''')
 runtime=':'.join([str(classes),stdlib,annotations])
 subprocess.run(cmd+['-classpath',runtime,'-d',str(classes),str(actual),str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.TestKt'],check=True)
 if a.api_jar and a.android_jar:
  real=w/'real';real.mkdir();subprocess.run(cmd+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),stdlib,annotations]),'-d',str(real),str(actual)],check=True)
  print('PASS actual AutoVoiceTextRuntime compile against API102 and SDK; not device execution')
text=actual.read_text()
for forbidden in ('performClick','startActivity','sendMessage','setText','field_content','execSQL','rawQuery','java.net','getRemotePreferences'):
 assert forbidden not in text,forbidden
print('PASS narrow no-play/no-send/no-DB-scan source boundaries; real native gate may use WeChat services')

after_hash=hashlib.sha256(actual.read_bytes()).hexdigest()
assert before_hash==after_hash,"AutoVoiceTextRuntime changed during test"
print("PASS stable AutoVoiceTextRuntime source SHA256",after_hash)
