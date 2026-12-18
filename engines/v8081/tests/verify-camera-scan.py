#!/usr/bin/env python3
"""Compile real CameraScanRuntime against JVM Android/API substitutes, not WeChat or LSPosed."""
from pathlib import Path
import argparse, subprocess, tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', required=True, type=Path)
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
work = Path(tempfile.mkdtemp(prefix='blackearstud-camera-test-'))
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

stubs = {
 'android/app/Activity.java': 'package android.app; public class Activity {}',
 'android/os/Bundle.java': 'package android.os; public class Bundle {}',
 'android/content/SharedPreferences.java': '''package android.content; public interface SharedPreferences {
    boolean getBoolean(String key,boolean fallback); }''',
 'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;
 import java.lang.reflect.Executable; import java.util.List;
 public interface XposedInterface {
  HookBuilder hook(Executable executable);
  interface HookBuilder { HookBuilder setId(String id); HookHandle intercept(Hooker hooker); }
  interface HookHandle {}
  interface Hooker { Object intercept(Chain chain) throws Throwable; }
  interface Chain { List<Object> getArgs(); Object proceed() throws Throwable; Object proceed(Object[] args) throws Throwable; }
 }'''
}
for package, name in [('b84','d'),('com.tencent.mm.plugin.scanner.view','s'),('com.tencent.qbar','ScanIdentifyReportInfo'),('gd5','tc0')]:
    stubs[package.replace('.','/')+'/'+name+'.java'] = f'package {package}; public class {name} {{}}'
params = 'android.app.Activity a,String q,int ui,int source,int scene,String name,int type,int version,b84.d callback,com.tencent.mm.plugin.scanner.view.s view,android.os.Bundle bundle,boolean flag,int extra,boolean other,com.tencent.qbar.ScanIdentifyReportInfo report,gd5.tc0 nativeInfo'
stubs['r84/v.java'] = 'package r84; public class v { public void g('+params+') {} public void g(String unrelated) {} }'
stubs['bad/StaticHandler.java'] = 'package bad; public class StaticHandler { public static void g('+params+') {} }'
stubs['bad/WrongReturn.java'] = 'package bad; public class WrongReturn { public int g('+params+') { return 0; } }'
stubs['bad/WrongCount.java'] = 'package bad; public class WrongCount { public void g(android.app.Activity a,String q,int source,int scene) {} }'
for name, text in stubs.items():
    put(name, text)
subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs], check=True)

test = put('CameraScanRuntimeTest.kt', '''package com.luckycry.blackearstud.xposed
import android.app.Activity
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable

private var checks=0
private fun checkCase(value:Boolean) { if(!value) error("camera check $checks");checks++ }
private class Prefs:SharedPreferences {
 var enabled=false;var fail=false
 override fun getBoolean(key:String, fallback:Boolean):Boolean {
  checkCase(key=="fake_camera_scan_enabled" && !fallback)
  if(fail) throw IllegalStateException("QR_SECRET_MUST_NOT_LOG")
  return enabled
 }
}
private class Engine:X {
 var installs=0;var target:Executable?=null;var action:X.Hooker?=null;var id=""
 override fun hook(executable:Executable):X.HookBuilder {
  target=executable;return object:X.HookBuilder {
   override fun setId(value:String):X.HookBuilder {id=value;return this}
   override fun intercept(h:X.Hooker):X.HookHandle { installs++;action=h;return object:X.HookHandle{} }
  }
 }
}
private class Call(private val original:List<Any?>):X.Chain {
 var calls=0;var replacement:Array<Any?>?=null;var fail=false;val marker=Any()
 override fun getArgs():List<Any?> = original
 override fun proceed():Any {calls++;if(fail)throw IllegalStateException("NATIVE_ERROR");return marker}
 override fun proceed(args:Array<Any?>):Any {replacement=args;return proceed()}
}
private fun args(source:Any?=1,scene:Any?=34)= arrayListOf<Any?>(Activity(),"QR_SECRET_MUST_NOT_LOG",9,source,scene,"untouched",19,3,b84.d(),com.tencent.mm.plugin.scanner.view.s(),android.os.Bundle(),true,123,false,com.tencent.qbar.ScanIdentifyReportInfo(),gd5.tc0())
fun main() {
 val engine=Engine();val prefs=Prefs();val logs=mutableListOf<String>()
 val runtime=CameraScanRuntime(engine,prefs){m,t->checkCase(t==null);logs+=m}
 runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader())
 checkCase(engine.installs==1 && engine.target!!.name=="g")
 checkCase(engine.target!!.parameterCount==16 && engine.id=="blackearstud.other.camera_scan")
 fun run(input:List<Any?>,change:Boolean) {
  val original=input.toTypedArray();val call=Call(input)
  checkCase(engine.action!!.intercept(call)===call.marker && call.calls==1)
  checkCase((call.replacement!=null)==change)
  for(i in input.indices)checkCase(input[i]===original[i])
  if(change) {
   val out=call.replacement!!;checkCase(out[3]==0 && out[4]==4)
   for(i in input.indices)if(i!=3 && i!=4)checkCase(out[i]===input[i])
  }
 }
 run(args(),false);prefs.enabled=true;run(args(),true);run(args(),true)
 for(pair in listOf(0 to 4,4 to 37,1 to 37,2 to 34,-1 to 34,Int.MAX_VALUE to 34,1 to Int.MIN_VALUE)) run(args(pair.first,pair.second),false)
 for(pair in listOf(1L to 34,1.0 to 34,1.toShort() to 34,null to 34,1 to 34L,1 to 34.0,1 to null)) run(args(pair.first,pair.second),false)
 run(args().take(15),false);run(args().apply{add(null)},false)
 run(args().apply{set(0,null)},false);run(args().apply{set(1,StringBuilder("payload"))},false)
 prefs.fail=true;run(args(),false);run(args(),false);prefs.fail=false
 checkCase(logs.none{it.contains("QR_SECRET")})
 checkCase(logs.count{it.contains("source_rewritten")}==1 && logs.count{it.contains("preferences_failed")}==1)
 val call=Call(args()).apply{fail=true}
 try {engine.action!!.intercept(call);error("expected native error")}catch(e:IllegalStateException){checkCase(e.message=="NATIVE_ERROR")}
 checkCase(call.calls==1)
 val noPrefs=Engine();CameraScanRuntime(noPrefs,null){_,_->}.install(ClassLoader.getSystemClassLoader())
 val disabled=Call(args());noPrefs.action!!.intercept(disabled);checkCase(disabled.calls==1 && disabled.replacement==null)
 val silent=Engine();CameraScanRuntime(silent,prefs){_,_->throw IllegalStateException("logger")}.install(ClassLoader.getSystemClassLoader())
 val loggerCall=Call(args());silent.action!!.intercept(loggerCall);checkCase(loggerCall.calls==1 && loggerCall.replacement!=null)
 for(bad in listOf(bad.StaticHandler::class.java,bad.WrongReturn::class.java,bad.WrongCount::class.java)) {
  val invalid=Engine()
  val loader=object:ClassLoader(ClassLoader.getSystemClassLoader()) {
   override fun loadClass(name:String):Class<*> = if(name=="r84.v")bad else super.loadClass(name)
  }
  try {CameraScanRuntime(invalid,prefs){_,_->}.install(loader);error("bad signature accepted")}
  catch(e:IllegalStateException){checkCase(e.message=="camera_scan.method_not_matched_8080")}
  checkCase(invalid.installs==0)
 }
 println("PASS $checks real-CameraScanRuntime JVM assertions (Android/API substitutes, not WeChat)")
}
''')
compiler = jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib = jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines = jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations = jar('org.jetbrains','annotations','13.0')
reflect = jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
runtime = ':'.join([str(classes),stdlib,coroutines,annotations])
actual = root/'app/src/main/java/com/luckycry/blackearstud/xposed/CameraScanRuntime.kt'
subprocess.run(['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21',
 '-classpath',runtime,'-d',str(classes),str(actual),str(test)],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.CameraScanRuntimeTestKt'],check=True)
print('Temporary JVM substitute output:',work)
