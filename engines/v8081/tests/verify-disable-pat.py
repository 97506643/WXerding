#!/usr/bin/env python3
"""Compile/test real DisablePatRuntime; Android/API/native ABI substitutes, not device tests.

Optional --api-jar + --android-jar additionally compile against real API102/SDK.
Native dispatch substitutes model the decoded false=fallback, true=consumed contract;
they do not prove Android gesture timing or a live WeChat page.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--api-jar',type=Path)
p.add_argument('--android-jar',type=Path)
a=p.parse_args()
if bool(a.api_jar)!=bool(a.android_jar):p.error('supply --api-jar and --android-jar together')
root=Path(__file__).resolve().parents[1]
actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/DisablePatRuntime.kt'
def jar(group,name,version):
 found=list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
 assert len(found)==1,(name,found)
 return str(found[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=jar('org.jetbrains','annotations','13.0')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
command=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
with tempfile.TemporaryDirectory(prefix='blackearstud-disable-pat-') as tmp:
 work=Path(tmp);src=work/'src';classes=work/'classes';classes.mkdir()
 def put(name,text):
  f=src/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);return f
 stubs={
 'android/content/SharedPreferences.java':'''package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean fallback);}''',
 'android/view/View.java':'''package android.view;public class View{public Object tag;public int tagReads;public Object getTag(){tagReads++;return tag;}public interface OnClickListener{void onClick(View v);}public interface OnLongClickListener{boolean onLongClick(View v);}}''',
 'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String s);HookHandle intercept(Hooker h);}interface HookHandle{}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[] a)throws Throwable;}}''',
 'nw3/k.java':'''package nw3;public interface k{boolean a(android.view.View v);}''',
 'com/tencent/mm/ui/chatting/b6.java':'''package com.tencent.mm.ui.chatting;public class b6 implements nw3.k{public int nativeCalls,directSends;public boolean result=false;public RuntimeException failure;public boolean a(android.view.View v){nativeCalls++;if(failure!=null)throw failure;directSends++;return result;}public boolean a(String other){return false;}public void unrelated(android.view.View v){}}''',
 'com/tencent/mm/ui/chatting/a6.java':'''package com.tencent.mm.ui.chatting;public class a6 implements android.view.View.OnClickListener{public int calls;public void onClick(android.view.View v){calls++;}}''',
 'com/tencent/mm/ui/chatting/c6.java':'''package com.tencent.mm.ui.chatting;public class c6 implements android.view.View.OnLongClickListener{public int calls;public boolean onLongClick(android.view.View v){calls++;return true;}}''',
 'bad/Static.java':'''package bad;public class Static{public static boolean a(android.view.View v){return false;}}''',
 'bad/WrongArgument.java':'''package bad;public class WrongArgument{public boolean a(String s){return false;}}''',
 'bad/Abstract.java':'''package bad;public abstract class Abstract implements nw3.k{public abstract boolean a(android.view.View v);}''',
 'bad/Inherited.java':'''package bad;public class Inherited extends com.tencent.mm.ui.chatting.b6{}''',
 'bad/Contract.java':'''package bad;public interface Contract{String a(android.view.View v);}''',
 'bad/WrongReturn.java':'''package bad;public class WrongReturn implements Contract{public String a(android.view.View v){return "x";}}''',
 'bad/NotInterface.java':'''package bad;public class NotInterface{public boolean a(android.view.View v){return false;}}'''
 }
 for name,text in stubs.items():put(name,text)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 feature=put('FeatureOptions.kt','''package com.luckycry.blackearstud.config
object FeatureOptions {const val KEY_DISABLE_PAT="disable_pat_enabled"}
''')
 test=put('DisablePatRuntimeTest.kt',r'''package com.luckycry.blackearstud.xposed
import android.content.SharedPreferences
import android.view.View
import com.tencent.mm.ui.chatting.b6
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.InvocationTargetException
private var checks=0
private fun checkCase(ok:Boolean,label:String=""){check(ok){"pat case $checks: $label"};checks++}
private class Prefs:SharedPreferences{
 var enabled=false;var failure:RuntimeException?=null;var reads=0
 override fun getBoolean(k:String,fallback:Boolean):Boolean{
  checkCase(k=="disable_pat_enabled" && !fallback,"fixed default-off key");reads++
  failure?.let{throw it};return enabled
 }
}
private class Engine:X{
 var builderCalls=0;var registrations=0;var target:Executable?=null;var callback:X.Hooker?=null;var id="";var stage=""
 override fun hook(e:Executable):X.HookBuilder{
  builderCalls++;if(stage=="hook")throw IllegalStateException("PRIVATE_WXID_HOOK")
  target=e
  return object:X.HookBuilder{
   override fun setId(value:String):X.HookBuilder{id=value;if(stage=="id")throw IllegalStateException("PRIVATE_WXID_ID");return this}
   override fun intercept(h:X.Hooker):X.HookHandle{
    if(stage=="intercept")throw IllegalStateException("PRIVATE_WXID_INTERCEPT")
    registrations++;callback=h;return object:X.HookHandle{}
   }
  }
 }
}
private class Call(private val owner:Any?,private val values:List<Any?>,private val native:()->Any?):X.Chain{
 var calls=0;var rewritten=false
 override fun getArgs()=values
 override fun getThisObject()=owner
 override fun proceed():Any?{calls++;return native()}
 override fun proceed(args:Array<Any?>):Any?{rewritten=true;return proceed()}
}
private val loader=ClassLoader.getSystemClassLoader()
private fun fixture(prefs:SharedPreferences?):Pair<Engine,MutableList<String>>{
 val engine=Engine();val logs=mutableListOf<String>()
 val runtime=DisablePatRuntime(engine,prefs){s,t->checkCase(t==null,"no raw throwable");logs+=s}
 runtime.install(loader);runtime.install(loader)
 checkCase(engine.registrations==1 && engine.builderCalls==1,"idempotent install")
 checkCase((engine.target as Method).declaringClass==b6::class.java && engine.target!!.name=="a","one precise chat listener")
 checkCase((engine.target as Method).parameterTypes.contentEquals(arrayOf(View::class.java)),"View only")
 checkCase((engine.target as Method).returnType==Boolean::class.javaPrimitiveType,"primitive boolean ABI")
 checkCase(engine.id=="blackearstud.chat.disable_pat.avatar_double_click","stable hook id")
 return engine to logs
}
private fun nativeCall(engine:Engine,owner:b6,view:View):Call=Call(owner,listOf(view)){owner.a(view)}
fun main(){
 val prefs=Prefs();val (engine,logs)=fixture(prefs);val owner=b6();val other=View().apply{tag="PRIVATE_WXID_OTHER"};val self=View().apply{tag="PRIVATE_WXID_SELF"}
 // Disabled preserves BOTH native return choices and original invocation identity.
 for(result in listOf(false,true)){
  owner.result=result;val before=owner.nativeCalls;val call=nativeCall(engine,owner,other)
  checkCase(engine.callback!!.intercept(call)==result,"native return unchanged")
  checkCase(call.calls==1 && !call.rewritten && owner.nativeCalls==before+1,"native once, args untouched")
 }
 // Model actual caller: false invokes qw3.j.d fallback; true skips it.
 var fallbackSends=0
 fun doubleTap(view:View):Call{
  val call=nativeCall(engine,owner,view)
  if(engine.callback!!.intercept(call)==false)fallbackSends++
  return call
 }
 owner.result=false;doubleTap(other);checkCase(fallbackSends==1,"native caller fallback false")
 prefs.enabled=true
 for(view in listOf(other,self,View())){
  val beforeNative=owner.nativeCalls;val beforeDirect=owner.directSends;val beforeFallback=fallbackSends
  val call=doubleTap(view)
  checkCase(call.calls==0 && !call.rewritten,"pat consumes without proceeding")
  checkCase(owner.nativeCalls==beforeNative && owner.directSends==beforeDirect && fallbackSends==beforeFallback,"both sender branches blocked")
  checkCase(view.tagReads==0,"no usernames or avatar tags read")
 }
 val single=com.tencent.mm.ui.chatting.a6();val long=com.tencent.mm.ui.chatting.c6()
 single.onClick(other);checkCase(single.calls==1,"single click profile remains native")
 checkCase(long.onLongClick(self) && long.calls==1,"long click menu remains native")
 checkCase(engine.registrations==1,"no single/long/global hook installed")
 // Unexpected arguments/receiver fail open without reading user data.
 for(values in listOf(emptyList(),listOf(null),listOf("PRIVATE_WXID_BAD"),listOf(other,self))){
  val marker=Any();val call=Call(owner,values){marker}
  checkCase(engine.callback!!.intercept(call)===marker && call.calls==1 && !call.rewritten,"wrong args pass through")
 }
 for(receiver in listOf(null,Any(),single)){
  val marker=Any();val call=Call(receiver,listOf(other)){marker}
  checkCase(engine.callback!!.intercept(call)===marker && call.calls==1,"wrong receiver passes through")
 }
 // Read errors and wrong preference type never enable a block or expose raw exception.
 for(error in listOf(IllegalStateException("PRIVATE_WXID_PREF"),ClassCastException("PRIVATE_WXID_TYPE"))){
  prefs.failure=error
  repeat(2){val call=nativeCall(engine,owner,other);engine.callback!!.intercept(call);checkCase(call.calls==1,"preferences fail open")}
 }
 checkCase(logs.count{it.contains("preferences_failed")}==1,"bounded diagnostics")
 prefs.failure=null;prefs.enabled=false
 val nativeError=IllegalStateException("PRIVATE_WXID_NATIVE");owner.failure=nativeError
 val failed=nativeCall(engine,owner,other)
 try{engine.callback!!.intercept(failed);error("native throw expected")}catch(error:IllegalStateException){checkCase(error===nativeError,"same native exception")}
 checkCase(failed.calls==1,"native exception never replays")
 prefs.enabled=true
 val blocked=nativeCall(engine,owner,other);checkCase(engine.callback!!.intercept(blocked)==true && blocked.calls==0,"enabled never touches downstream")
 owner.failure=null
 val (noPrefs,_)=fixture(null);val noPrefCall=nativeCall(noPrefs,b6(),other)
 noPrefs.callback!!.intercept(noPrefCall);checkCase(noPrefCall.calls==1,"null preferences default off")
 // Failure at any builder stage leaves no installed flag; retry succeeds once.
 for(stage in listOf("hook","id","intercept")){
  val broken=Engine().apply{this.stage=stage};val reports=mutableListOf<String>()
  val runtime=DisablePatRuntime(broken,prefs){s,t->checkCase(t==null);reports+=s}
  runtime.install(loader);runtime.install(loader)
  checkCase(broken.registrations==0,"failed builder has no callback")
  checkCase(reports.count{it.contains("install_failed")}==1,"install failure bounded")
  broken.stage="";runtime.install(loader);runtime.install(loader)
  checkCase(broken.registrations==1,"retry success then idempotent")
  checkCase(reports.none{it.contains("PRIVATE_WXID")},"no raw host errors")
 }
 // Mapping loaders simulate missing/changed exact ABI: fail closed on installation,
 // but fail open for native behavior because no broad or partial hook is registered.
 for(candidate in listOf(bad.Static::class.java,bad.WrongArgument::class.java,bad.Abstract::class.java,bad.Inherited::class.java,bad.WrongReturn::class.java)){
  val changed=object:ClassLoader(loader){override fun loadClass(name:String):Class<*> = when(name){
   "com.tencent.mm.ui.chatting.b6"->candidate
   "nw3.k"->if(candidate==bad.WrongReturn::class.java)bad.Contract::class.java else super.loadClass(name)
   else->super.loadClass(name)
  }}
  val broken=Engine();val reports=mutableListOf<String>()
  DisablePatRuntime(broken,prefs){s,t->checkCase(t==null);reports+=s}.install(changed)
  checkCase(broken.registrations==0 && reports.single().contains("install_failed"),"reject changed ABI")
 }
 for(mode in listOf("missing","notinterface")){
  val changed=object:ClassLoader(loader){override fun loadClass(name:String):Class<*> {
   if(name=="com.tencent.mm.ui.chatting.b6" && mode=="missing")throw ClassNotFoundException("PRIVATE_WXID_MISSING")
   if(name=="nw3.k" && mode=="notinterface")return bad.NotInterface::class.java
   return super.loadClass(name)
  }}
  val broken=Engine();val reports=mutableListOf<String>();DisablePatRuntime(broken,prefs){s,_->reports+=s}.install(changed)
  checkCase(broken.registrations==0 && reports.none{it.contains("PRIVATE_WXID")},"missing class safe")
 }
 val throwingReporter=Engine();DisablePatRuntime(throwingReporter,prefs){_,_->throw IllegalStateException("sink")}.install(loader)
 val loggerCall=nativeCall(throwingReporter,owner,other)
 checkCase(throwingReporter.callback!!.intercept(loggerCall)==true && loggerCall.calls==0,"reporter cannot break host")
 checkCase(logs.none{it.contains("PRIVATE_WXID")},"no ids in any stage logs")
 println("PASS $checks real DisablePatRuntime JVM assertions (Android/API/native ABI substitutes; not WeChat)")
}
''')
 runtime=':'.join([str(classes),stdlib,annotations])
 subprocess.run(command+['-classpath',runtime,'-d',str(classes),str(actual),str(feature),str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.DisablePatRuntimeTestKt'],check=True)
 if a.api_jar:
  real=work/'real';real.mkdir()
  cp=':'.join([str(a.api_jar),str(a.android_jar),stdlib,annotations])
  subprocess.run(command+['-classpath',cp,'-d',str(real),str(actual),str(root/'app/src/main/java/com/luckycry/blackearstud/config/FeatureOptions.kt')],check=True)
  print('PASS real API102/SDK compilation (not framework execution)')
 else:print('SKIP optional real API102/SDK compilation: no --api-jar/--android-jar')
 source=actual.read_text()
 for forbidden in ('GestureDetector','setOnClickListener','setOnLongClickListener','getTag()', 'getStringExtra', 'mw3.l','qw3.j'):
  # The explanatory KDoc is not an executable hook surface.
  code=source[source.index('internal class DisablePatRuntime'):]
  assert forbidden not in code,forbidden
 assert source.count('api.hook(')==1
 print('PASS narrow single-hook source boundaries; no global gestures, sender or avatar single/long-click changes')
 print('BOUNDARY: known chatting avatar listener only; profile pat and unrelated/unverified entrypoints remain native.')
