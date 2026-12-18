#!/usr/bin/env python3
"""Compile actual Gift runtime/settings/journal against deterministic JVM substitutes.
No Android/ART, APK/JNI, phone, host, network, account or financial operations run.
The fake w20 task only records calls. No final gift receipt is tested or implied.
"""
from pathlib import Path
import argparse, subprocess, tempfile, os
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True)
p.add_argument('--json-jar',type=Path,help='Real org.json:json:20250517 runtime; defaults to the adjacent local test environment')
a=p.parse_args();root=Path(__file__).resolve().parents[1]
work=Path(tempfile.mkdtemp(prefix='blackearstud-gift-runtime-'));src=work/'src';classes=work/'classes';classes.mkdir()
def put(name,text):
 q=src/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(text);return q
def artifact(group,name,version):
 q=list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
 if len(q)!=1:raise RuntimeError(f'Expected one cached {name} {version}')
 return str(q[0])
jsonjar=a.json_jar or root.parent/'blackearstud-build-env/payment-test/json-20250517.jar'
assert jsonjar.is_file(),'Real org.json test dependency required, not Android SDK stub'
stubs={
'android/content/SharedPreferences.java':'''package android.content;import java.util.*;public interface SharedPreferences {
 Map<String,?> getAll();boolean contains(String k);boolean getBoolean(String k,boolean d);int getInt(String k,int d);long getLong(String k,long d);String getString(String k,String d);Editor edit();void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);
 interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}interface Editor{Editor putBoolean(String k,boolean v);Editor putInt(String k,int v);Editor putLong(String k,long v);Editor putString(String k,String v);boolean commit();void apply();}}
''',
'android/content/FakePreferences.java':'''package android.content;import java.util.*;public final class FakePreferences implements SharedPreferences {
 public final Map<String,Object> data=new LinkedHashMap<>();public final Set<OnSharedPreferenceChangeListener> listeners=new LinkedHashSet<>();public int registrations,unregistrations,writes;public boolean fail,readFail;public Runnable beforeCommit;
 public Map<String,?> getAll(){return new LinkedHashMap<>(data);}public boolean contains(String k){return data.containsKey(k);}public boolean getBoolean(String k,boolean d){return data.containsKey(k)?(Boolean)data.get(k):d;}public int getInt(String k,int d){return data.containsKey(k)?(Integer)data.get(k):d;}public long getLong(String k,long d){return data.containsKey(k)?(Long)data.get(k):d;}public String getString(String k,String d){if(readFail)throw new IllegalStateException("fake-sensitive-pref-read");return data.containsKey(k)?(String)data.get(k):d;}
 public void change(String k,Object v){data.put(k,v);for(OnSharedPreferenceChangeListener l:new ArrayList<>(listeners))l.onSharedPreferenceChanged(this,k);}public void notifyAllKeys(){for(OnSharedPreferenceChangeListener l:new ArrayList<>(listeners))l.onSharedPreferenceChanged(this,null);}
 public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){registrations++;listeners.add(l);}public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){unregistrations++;listeners.remove(l);}public Editor edit(){return new Editor(){final Map<String,Object> pending=new LinkedHashMap<>();public Editor putBoolean(String k,boolean v){pending.put(k,v);return this;}public Editor putInt(String k,int v){pending.put(k,v);return this;}public Editor putLong(String k,long v){pending.put(k,v);return this;}public Editor putString(String k,String v){pending.put(k,v);return this;}public boolean commit(){writes++;if(beforeCommit!=null)beforeCommit.run();if(fail)return false;data.putAll(pending);return true;}public void apply(){commit();}};}
}''',
'android/content/Context.java':'package android.content;public class Context {}',
'android/app/Application.java':'package android.app;public final class Application extends android.content.Context {public final android.content.FakePreferences ledger;public Application(android.content.FakePreferences p){ledger=p;}public android.content.SharedPreferences getSharedPreferences(String n,int m){if(!n.equals("blackearstud.payment.operation-ledger.v1")||m!=0)throw new AssertionError("wrong ledger");return ledger;}}',
'android/text/TextUtils.java':'package android.text;public final class TextUtils {public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}}',
'android/os/SystemClock.java':'package android.os;public final class SystemClock {public static long now;public static long elapsedRealtime(){return now;}}',
'android/os/Looper.java':'package android.os;public final class Looper {}',
'android/os/HandlerThread.java':'package android.os;public final class HandlerThread {public static int starts,quits;private final Looper looper=new Looper();public HandlerThread(String n){}public void start(){starts++;}public Looper getLooper(){return looper;}public boolean quitSafely(){quits++;return true;}}',
'android/os/Handler.java':'''package android.os;import java.util.*;public final class Handler {
 static final class Entry{Handler owner;Runnable run;long when,seq;Entry(Handler h,Runnable r,long w,long s){owner=h;run=r;when=w;seq=s;}}private static final PriorityQueue<Entry> Q=new PriorityQueue<>((a,b)->a.when==b.when?Long.compare(a.seq,b.seq):Long.compare(a.when,b.when));private static long seq;
 public Handler(Looper l){}public boolean post(Runnable r){return postDelayed(r,0);}public boolean postDelayed(Runnable r,long d){Q.add(new Entry(this,r,SystemClock.now+d,seq++));return true;}public void removeCallbacksAndMessages(Object token){Q.removeIf(e->e.owner==this);}public static int pending(){return Q.size();}public static void drain(){int n=0;while(!Q.isEmpty()&&Q.peek().when<=SystemClock.now){if(++n>10000)throw new AssertionError("queue loop");Q.remove().run.run();}}public static void advance(long n){SystemClock.now+=n;drain();}public static void reset(){Q.clear();seq=0;SystemClock.now=0;HandlerThread.starts=HandlerThread.quits=0;}}
''',
'io/github/libxposed/api/XposedInterface.java':'package io.github.libxposed.api;public interface XposedInterface {}',
'com/tencent/mm/storage/f9.java':'package com.tencent.mm.storage;public final class f9 {}',
'fake/Env.java':'''package fake;public final class Env {public static String account="account-a";public static int getters,ctors,runs;public static String mode="";public static Runnable afterGetter,afterCtor;public static void reset(){account="account-a";getters=ctors=runs=0;mode="";afterGetter=afterCtor=null;}}''',
'w20/k1.java':'package w20;public class k1 {}',
'w20/j1.java':'''package w20;public final class j1 {public j1(k1 service,com.tencent.mm.storage.f9 message){fake.Env.ctors++;if(fake.Env.mode.equals("ctorFail"))throw new IllegalStateException("sensitive-order-secret-ctor");if(fake.Env.afterCtor!=null)fake.Env.afterCtor.run();}public void run(){fake.Env.runs++;if(fake.Env.mode.equals("runFail"))throw new IllegalStateException("sensitive-order-secret-run");}}''',
'fi5/n0.java':'''package fi5;public final class n0 {public static Object c(Class<?> type){fake.Env.getters++;if(fake.Env.mode.equals("serviceFail"))throw new IllegalStateException("sensitive-order-secret-service");if(fake.Env.afterGetter!=null)fake.Env.afterGetter.run();return fake.Env.mode.equals("wrongService")?new Object():new w20.k1();}}'''
}
payment=root/'app/src/main/java/com/luckycry/blackearstud/payment'
java=[put(n,t) for n,t in stubs.items()]+[payment/'XmlValueReader.java',payment/'RedPacketParser.java']
subprocess.run(['javac','-d',str(classes)]+list(map(str,java)),check=True)
substitute=put('GiftSubstitutes.kt','''package com.luckycry.blackearstud.payment
internal class PaymentServices80(loader:ClassLoader){fun account():String=fake.Env.account}
internal object GiftBridgeProbe{var listener:((PaymentMessageBridge80.Message)->Unit)?=null;var installed=0;var disposed=0;var active=0;var fail=false;fun reset(){listener=null;installed=0;disposed=0;active=0;fail=false}}
internal class PaymentMessageBridge80(api:io.github.libxposed.api.XposedInterface,report:(String,Throwable?)->Unit){
 data class Message(val content:String,val outgoing:Boolean=false,val account:String="account-a",val host:Any=com.tencent.mm.storage.f9())
 private var live=false
 fun install(loader:ClassLoader,name:String,onMessage:(Message)->Unit){check(name=="gift");if(GiftBridgeProbe.fail)error("synthetic bridge failure");check(!live);live=true;GiftBridgeProbe.installed++;GiftBridgeProbe.active++;GiftBridgeProbe.listener=onMessage}
 fun dispose(){if(live){live=false;GiftBridgeProbe.disposed++;GiftBridgeProbe.active--;GiftBridgeProbe.listener=null}}
}
''')
compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=artifact('org.jetbrains','annotations','13.0');reflect=artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cp=os.pathsep.join([str(classes),stdlib,annotations,str(jsonjar)])
actual=[payment/n for n in ['PaymentGiftRuntime.kt','GiftSettings.kt','PaymentAttemptJournal.kt']]
subprocess.run(['java','-cp',os.pathsep.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(classes)]+list(map(str,actual))+[str(substitute),str(root/'tests/payment-gift-runtime.test.kt')],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_gift_runtime_testKt'],check=True)
print('Actual Gift runtime/settings/journal compiled with Android/host/task substitutes; NOT final receipt, ART, host, network or financial verification. Fixtures:',work)
