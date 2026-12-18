#!/usr/bin/env python3
"""Real runtime compilation/JVM substitute tests, not Android network/UI/LSPosed validation."""
from pathlib import Path
import argparse,subprocess,tempfile,sys
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',required=True,type=Path)
p.add_argument('--android-jar',type=Path)
p.add_argument('--api-jar',type=Path)
p.add_argument('--only-typing',action='store_true')
a=p.parse_args();root=Path(__file__).resolve().parents[1]
base=root/'app/src/main/java/com/luckycry/blackearstud/xposed'
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
compilecmd=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
sources=[base/'NoTypingStatusRuntime.kt'] if a.only_typing else [base/'AutoOriginalImageRuntime.kt',base/'NoTypingStatusRuntime.kt']
if bool(a.api_jar)!=bool(a.android_jar):p.error('supply --api-jar and --android-jar together')
with tempfile.TemporaryDirectory(prefix='blackearstud-original-typing-') as d:
 work=Path(d);src=work/'src';classes=work/'classes';classes.mkdir()
 def put(n,s):
  f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);return f
 if a.api_jar:
  real=work/'real';real.mkdir();subprocess.run(compilecmd+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),stdlib,annotations]),'-d',str(real)]+list(map(str,sources)),check=True)
  print('PASS actual libxposed API102/SDK compilation')
 stubs={
 'android/content/SharedPreferences.java':'package android.content; public interface SharedPreferences { boolean getBoolean(String k,boolean d); }',
 'android/app/Application.java':'package android.app; public class Application {}',
 'android/app/Activity.java':'''package android.app; import android.view.View; public class Activity {public boolean finishing,destroyed,focus=true;public View found;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public boolean hasWindowFocus(){return focus;}@SuppressWarnings("unchecked")public <T extends View>T findViewById(int id){return found!=null&&found.id==id?(T)found:null;}}''',
 'android/view/View.java':'''package android.view;public class View {public int id,width=100,height=50;public boolean attached=true,shown=true,enabled=true,listener=true;public float alpha=1f;public int getId(){return id;}public int getWidth(){return width;}public int getHeight(){return height;}public float getAlpha(){return alpha;}public boolean isAttachedToWindow(){return attached;}public boolean isShown(){return shown;}public boolean isEnabled(){return enabled;}public boolean hasOnClickListeners(){return listener;}}''',
 'android/widget/Button.java':'package android.widget;public class Button extends android.view.View {}',
 'android/os/Looper.java':'package android.os;public class Looper {static Looper main=new Looper();public static boolean onMain=true;public static Looper getMainLooper(){return main;}public static Looper myLooper(){return onMain?main:null;}}',
 'android/os/Handler.java':'''package android.os;import java.util.*;public class Handler {static final List<Runnable> tasks=new ArrayList<>();public Handler(Looper l){}public boolean post(Runnable r){tasks.add(r);return true;}public void removeCallbacks(Runnable r){tasks.remove(r);}public static void flush(){int n=0;while(!tasks.isEmpty()){if(n++>100)throw new AssertionError("loop");tasks.remove(0).run();}}public static void clear(){tasks.clear();}}''',
 'lm/d8.java':'package lm;public class d8 {public int type=3;public long localId=1;public String talker="friend";public int getType(){return type;}public long getMsgId(){return localId;}public String O0(){return talker;}}',
 'com/tencent/mm/storage/f9.java':'package com.tencent.mm.storage;public class f9 extends lm.d8 {}',
 'w41/z1.java':'package w41;public class z1 {public static String account="account";public static String u(){return account;}}',
 'com/tencent/mm/ui/chatting/gallery/u1.java':'package com.tencent.mm.ui.chatting.gallery;public class u1 {public com.tencent.mm.storage.f9 value=new com.tencent.mm.storage.f9();public com.tencent.mm.storage.f9 v(){return value;}}',
 'com/tencent/mm/ui/chatting/gallery/ImageGalleryUI.java':'''package com.tencent.mm.ui.chatting.gallery;import android.widget.Button;import android.view.View;public class ImageGalleryUI extends android.app.Activity {public u1 g=new u1();public Button O1=new Button();public int nativeCalls,clicks;public RuntimeException fail,clickFail;public ImageGalleryUI(){O1.id=0x7f0a17c4;found=O1;}public void onResume(){nativeCalls++;if(fail!=null)throw fail;}public void onPause(){nativeCalls++;}public void onDestroy(){nativeCalls++;}public void aa(){nativeCalls++;if(fail!=null)throw fail;}public void onClick(View v){if(v!=O1)throw new AssertionError();clicks++;if(clickFail!=null)throw clickFail;}}''',
 'com/tencent/mm/ui/chatting/component/nn.java':'package com.tencent.mm.ui.chatting.component;public class nn {public int calls,last;public RuntimeException fail;public void u0(int status){calls++;last=status;if(fail!=null)throw fail;}public void sendText(){calls+=100;}public void onTextChanged(){calls+=1000;}}',
 'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface {HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[] args)throws Throwable;}}'''
 }
 for n,s in stubs.items():put(n,s)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 test=put('RuntimeTest.kt',r'''package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.tencent.mm.ui.chatting.gallery.ImageGalleryUI
import com.tencent.mm.ui.chatting.component.nn
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.InvocationTargetException
private var checks=0
private fun test(ok:Boolean,label:String){check(ok){"case $checks: $label"};checks++}
private class Prefs:SharedPreferences {var on=false;var fail=false;override fun getBoolean(k:String,d:Boolean):Boolean{if(fail)throw ClassCastException("secret");return on}}
private class Engine: XposedInterface {
 val hooks=linkedMapOf<Method,XposedInterface.Hooker>();var installs=0;var proceed=0;var failAt=-1
 override fun hook(e:Executable):XposedInterface.HookBuilder=object:XposedInterface.HookBuilder{
  override fun setId(id:String)=this
  override fun intercept(h:XposedInterface.Hooker):XposedInterface.HookHandle {if(installs==failAt)throw IllegalStateException("install");hooks[e as Method]=h;installs++;return object:XposedInterface.HookHandle{override fun unhook(){hooks.remove(e)}}}
 }
 fun call(receiver:Any,name:String,vararg args:Any?):Any?{
  val method=hooks.keys.first{it.declaringClass.isInstance(receiver)&&it.name==name}
  return hooks.getValue(method).intercept(object:XposedInterface.Chain{
   override fun getThisObject()=receiver
   override fun getArgs()=args.toList()
   override fun proceed():Any?{proceed++;try{return method.invoke(receiver,*args)}catch(e:InvocationTargetException){throw e.targetException}}
   override fun proceed(args:Array<out Any?>):Any?=error("args must remain native")
  })
 }
}
fun main(args:Array<String>){
 val loader=ClassLoader.getSystemClassLoader()
 val engine=Engine();val prefs=Prefs();val component=nn();val reports=mutableListOf<String>()
 NoTypingStatusRuntime(engine,Application(),prefs){s,e->reports+=s+(e?.message?:"")}.apply{install(loader);install(loader)}
 test(engine.installs==1,"only one exact signalling hook")
 test(engine.hooks.keys.single().name=="u0"&&engine.hooks.keys.single().parameterTypes.toList()==listOf(Int::class.javaPrimitiveType),"exact status ABI")
 for(status in -2..8){engine.call(component,"u0",status);test(component.last==status,"disabled passes every status")}
 val before=component.calls;prefs.on=true
 engine.call(component,"u0",1);test(component.calls==before,"text-start blocked before native request split")
 engine.call(component,"u0",3);test(component.calls==before,"voice-start blocked before native request split")
 for(status in listOf(-1,0,2,4,5,100)){val old=component.calls;engine.call(component,"u0",status);test(component.calls==old+1&&component.last==status,"text/voice stop and unknown remain native")}
 prefs.fail=true;val old=component.calls;engine.call(component,"u0",1);test(component.calls==old+1,"bad prefs fail open")
 val oldVoice=component.calls;engine.call(component,"u0",3);test(component.calls==oldVoice+1&&component.last==3,"failed prefs voice start passes once")
 prefs.fail=false;prefs.on=false;val boom=IllegalStateException("native");component.fail=boom;val count=component.calls
 try{engine.call(component,"u0",1);error("expected native throw")}catch(e:IllegalStateException){test(e===boom&&component.calls==count+1,"native exception once identity")};component.fail=null
 val blank=Engine();NoTypingStatusRuntime(blank,Application(),null){_,_->}.install(loader);blank.call(component,"u0",1);test(component.last==1,"null preferences native")
 test(engine.hooks.keys.none{it.name in listOf("sendText","onTextChanged")},"no message/UI hook")
 val failEngine=Engine().apply{failAt=0};val retryTyping=NoTypingStatusRuntime(failEngine,Application(),prefs){_,_->}
 try{retryTyping.install(loader);error("expected install failure")}catch(_:IllegalStateException){test(failEngine.hooks.isEmpty(),"typing failed installation inactive")}
 failEngine.failAt=-1;retryTyping.install(loader);test(failEngine.hooks.size==1,"typing install retry permitted")
 test(reports.none{it.contains("secret")},"sanitized diagnostics")
 println("PASS $checks real NoTypingStatusRuntime JVM assertions (not protocol/device verification)")
 if(args.firstOrNull()=="typing")return
 val e=Engine();val p=Prefs();val logs=mutableListOf<String>();val runtime=AutoOriginalImageRuntime(e,Application(),p){s,t->logs+=s+(t?.message?:"")}
 runtime.install(loader);runtime.install(loader);test(e.installs==4,"four exact gallery lifecycle/availability hooks")
 fun gallery()=ImageGalleryUI()
 fun run(g:ImageGalleryUI){e.call(g,"onResume");Handler.flush()}
 var g=gallery();run(g);test(g.clicks==0,"default disabled no photo request")
 p.on=true;g=gallery();e.call(g,"aa");Handler.flush();test(g.clicks==0,"availability before user resume not request")
 run(g);test(g.clicks==1,"resumed native visible original gets one dispatch")
 repeat(3){e.call(g,"aa");run(g)};test(g.clicks==1,"same identity no retry")
 g.g.value.localId=2;e.call(g,"aa");Handler.flush();test(g.clicks==2,"next currently viewed image may request")
 g=gallery();e.call(g,"onResume");e.call(g,"onPause");Handler.flush();test(g.clicks==0,"pause cancels pending")
 run(g);test(g.clicks==1,"resume may process unattempted pending photo")
 g=gallery();e.call(g,"onResume");e.call(g,"onDestroy");Handler.flush();test(g.clicks==0,"destroy cancels")
 g=gallery();e.call(g,"onResume");g.g.value.localId=99;Handler.flush();test(g.clicks==0,"page identity change cancels old pending")
 e.call(g,"aa");Handler.flush();test(g.clicks==1,"new identity separately available")
 for(type in listOf(0,1,34,43,47,49,10000)){g=gallery();g.g.value.type=type;run(g);test(g.clicks==0,"non-photo excluded")}
 for(case in 0..13){
  g=gallery()
  when(case){0->g.finishing=true;1->g.destroyed=true;2->g.focus=false;3->g.O1.attached=false;4->g.O1.shown=false;5->g.O1.enabled=false;6->g.O1.listener=false;7->g.O1.width=0;8->g.O1.height=0;9->g.O1.alpha=0f;10->g.O1.id=7;11->g.found=null;12->g.g.value.localId=0;13->g.g.value.talker=""}
  run(g);test(g.clicks==0,"native availability/live guard $case")
 }
 g=gallery();e.call(g,"onResume");p.on=false;Handler.flush();test(g.clicks==0,"off before pending means no request")
 p.on=true;g=gallery();e.call(g,"onResume");w41.z1.account="other";Handler.flush();test(g.clicks==0,"account mismatch cancels")
 w41.z1.account="account";g=gallery();g.clickFail=IllegalStateException("secret");run(g);e.call(g,"aa");Handler.flush();test(g.clicks==1,"unknown native action failure never retries")
 test(logs.none{it.contains("secret")||it.contains("friend")},"no identities/error messages logged")
 g=gallery();g.fail=boom;try{e.call(g,"onResume");error("expected")}catch(t:IllegalStateException){test(t===boom&&g.nativeCalls==1,"native lifecycle throw once")}
 Looper.onMain=false;g=gallery();e.call(g,"onResume");Looper.onMain=true;Handler.flush();test(g.clicks==0,"off-main event ignored")
 p.fail=true;g=gallery();run(g);test(g.clicks==0,"failed preferences do not request")
 test(e.hooks.keys.none{it.name in listOf("onClick","b0","sendText")},"no generic network or action replacement")
 p.fail=false;g=gallery();e.call(g,"onResume");g.O1=android.widget.Button().apply{id=0x7f0a17c4};g.found=g.O1;Handler.flush();test(g.clicks==0,"stale button replaced before dispatch")
 val subclass=object:ImageGalleryUI(){};run(subclass);test(subclass.clicks==0,"other gallery subclass not eligible")
 for(stage in 0..3){val failing=Engine().apply{failAt=stage};val hook=AutoOriginalImageRuntime(failing,Application(),p){_,_->}
  try{hook.install(loader);error("expected install failure")}catch(_:IllegalStateException){test(failing.hooks.isEmpty(),"gallery partial hooks rollback stage $stage")}
  failing.failAt=-1;hook.install(loader);test(failing.hooks.size==4,"gallery installation retry $stage")
 }
 println("PASS $checks total real photo/typing JVM assertions (Android/host substitutes, no network or device)")
}''')
 if a.only_typing:
  text=test.read_text();start=text.index(' val e=Engine();');text=text[:start]+'}\n';test.write_text(text)
 runtime=':'.join([str(classes),stdlib,annotations])
 subprocess.run(compilecmd+['-classpath',runtime,'-d',str(classes)]+list(map(str,sources))+[str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.RuntimeTestKt']+(['typing'] if a.only_typing else []),check=True)
