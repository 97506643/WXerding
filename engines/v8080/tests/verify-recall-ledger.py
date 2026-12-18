#!/usr/bin/env python3
"""Real recall marker ledger with JVM Android/JSON substitutes, not device/disk-format validation."""
from pathlib import Path
import argparse, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
root=Path(__file__).resolve().parents[1];work=Path(tempfile.mkdtemp(prefix='blackearstud-ledger-'));src=work/'src';out=work/'classes';out.mkdir()
def put(name,text):
 f=src/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);return f
def jar(group,name,version):
 matches=list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
 if len(matches)!=1:raise RuntimeError('Missing cached '+name)
 return str(matches[0])
stubs={
'android/content/SharedPreferences.java':'''package android.content;public interface SharedPreferences {
 String getString(String key,String value); Editor edit(); interface Editor {Editor putString(String k,String v);boolean commit();}}
''',
'android/content/Context.java':'''package android.content;public class Context {
 public SharedPreferences preferences;public Context getApplicationContext(){return this;}
 public SharedPreferences getSharedPreferences(String n,int m){if(!n.equals("blackearstud.recall.markers.v1"))throw new AssertionError(n);return preferences;}}
''',
'android/app/Application.java':'package android.app;public class Application extends android.content.Context {}',
'android/os/Looper.java':'package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java':'package android.os;public class Handler {public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}}',
'org/json/JSONObject.java':'''package org.json;import java.util.*;import java.util.concurrent.*;
public class JSONObject {
 private Map<String,Object> map=new HashMap<>();private static final Map<String,Map<String,Object>> snapshots=new ConcurrentHashMap<>();
 private static int sequence;public JSONObject(){}public JSONObject(String value){if(value.equals("{}"))return;
  Map<String,Object> stored=snapshots.get(value);if(stored==null)throw new IllegalArgumentException("PRIVATE_NICKNAME");map=new HashMap<>(stored);}
 public Iterator<String> keys(){return map.keySet().iterator();}public JSONObject put(String key,Object value){map.put(key,value);return this;}
 public JSONObject optJSONObject(String key){Object v=map.get(key);return v instanceof JSONObject?(JSONObject)v:null;}
 public long optLong(String key,long value){Object v=map.get(key);return v instanceof Number?((Number)v).longValue():value;}
 public String optString(String key,String value){Object v=map.get(key);return v instanceof String?(String)v:value;}
 public String toString(){String key="snapshot-"+java.util.UUID.randomUUID();snapshots.put(key,new HashMap<>(map));return key;}
}'''}
for name,text in stubs.items():put(name,text)
subprocess.run(['javac','-d',str(out),*[str(src/n) for n in stubs]],check=True)
test=put('LedgerTest.kt','''package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
private var checks=0
private fun verify(ok:Boolean){check(ok){"Ledger case $checks"};checks++}
private class MemoryPrefs:SharedPreferences {
 @Volatile var stored="{}";val attempts=AtomicInteger();@Volatile var failures=0
 @Volatile var done=CountDownLatch(1);val reads=AtomicInteger()
 override fun getString(k:String,d:String):String{reads.incrementAndGet();return stored}
 override fun edit():SharedPreferences.Editor=object:SharedPreferences.Editor {
  var value="";override fun putString(k:String,v:String):SharedPreferences.Editor{check(k=="records");value=v;return this}
  override fun commit():Boolean {attempts.incrementAndGet();if(failures>0){failures--;return false};stored=value;done.countDown();return true}
 }
}
private fun executor(ledger:RecallLedger):ScheduledThreadPoolExecutor {
 val f=ledger.javaClass.getDeclaredField("io");f.isAccessible=true;return f.get(ledger) as ScheduledThreadPoolExecutor
}
private fun load(ledger:RecallLedger){executor(ledger).submit{}.get(4,TimeUnit.SECONDS)}
@Suppress("UNCHECKED_CAST")
fun main(){
 val prefs=MemoryPrefs();val app=Application();app.preferences=prefs
 val reports=java.util.Collections.synchronizedList(mutableListOf<String>())
 val ledger=RecallLedger(app,{it as? String}){code,error->reports.add(code+":"+(error?.message?:""))};load(ledger)
 val first="a".repeat(64);val second="b".repeat(64)
 verify(ledger.actorFor(first)==null)
 prefs.failures=2
 ledger.record(first,"  测试\\n昵称  ")
 verify(ledger.actorFor(first)=="测试 昵称")
 verify(prefs.done.await(8,TimeUnit.SECONDS));verify(prefs.attempts.get()==3)
 verify(reports.count{it.startsWith("recall.markers_write_failed")}==2)
 val reads=prefs.reads.get();repeat(20){verify(ledger.actorFor(first)=="测试 昵称")};verify(prefs.reads.get()==reads)
 val restored=RecallLedger(app,{it as? String}){_,_->};load(restored);verify(restored.actorFor(first)=="测试 昵称")
 ledger.record(second," ");verify(ledger.actorFor(second)=="有人")
 val mapField=ledger.javaClass.getDeclaredField("marks").apply{isAccessible=true}
 val marks=mapField.get(ledger) as ConcurrentHashMap<String,Any>
 val sample=marks[first]!!;val ctor=sample.javaClass.declaredConstructors.first{it.parameterCount==2}.apply{isAccessible=true}
 marks[first]=ctor.newInstance("expired",System.currentTimeMillis()-91L*24*60*60*1000)
 verify(ledger.actorFor(first)==null);verify(!marks.containsKey(first))
 marks[first]=ctor.newInstance("future",System.currentTimeMillis()+24L*60*60*1000)
 verify(ledger.actorFor(first)==null)
 ledger.record(first,"长".repeat(120));verify(ledger.actorFor(first)?.length==80)
 try{ledger.record(Any(),"bad");error("invalid identity accepted")}catch(_:IllegalStateException){checks++}
 val bad=MemoryPrefs().apply{stored="corrupt"};val app2=Application().apply{preferences=bad}
 val corrupt=RecallLedger(app2,{it as? String}){code,error->reports.add(code+":"+error?.message)};load(corrupt)
 verify(corrupt.actorFor(first)==null);verify(reports.none{it.contains("PRIVATE_NICKNAME")})
 executor(ledger).shutdownNow();executor(restored).shutdownNow();executor(corrupt).shutdownNow()
 println("PASS $checks real RecallLedger JVM assertions (Android/JSON substitutes, not disk/Android tests)")
}
''')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10');annotations=jar('org.jetbrains','annotations','13.0');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
cp=':'.join([str(out),stdlib,annotations]);compiler_cp=':'.join([compiler,stdlib,reflect,annotations,coroutines])
subprocess.run(['java','-cp',compiler_cp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',cp,'-d',str(out),str(root/'app/src/main/java/com/luckycry/blackearstud/xposed/RecallLedger.kt'),str(test)],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.LedgerTestKt'],check=True)
print('Temporary test output:',work)
