#!/usr/bin/env python3
"""Execute real friend-date UI/runtime/rules with native/Android/source substitutes.
The source spy tests only Runtime->read identity/timing. Actual native source has its own suite.
Optional real API/SDK compilation includes the actual FriendAddedTimeSource, never the spy.
"""
from pathlib import Path
import argparse, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--api-jar',type=Path)
p.add_argument('--android-jar',type=Path)
a=p.parse_args()
if bool(a.api_jar)!=bool(a.android_jar):p.error('Supply API and Android jars together')
root=Path(__file__).resolve().parents[1];base=root/'app/src/main/java/com/luckycry/blackearstud'
actual=[base/'xposed/FriendAddedTimeRuntime.kt',base/'core/FriendAddedTimeRules.kt']
def jar(g,n,v):
 paths=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(paths)==1,(n,paths);return str(paths[0])
std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');cor=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');ref=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
command=['java','-cp',':'.join([compiler,std,ann,cor,ref]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
'android/content/Context.java':'package android.content;public class Context {}',
'android/content/Intent.java':'package android.content;public class Intent {public String user;public int reads;public boolean fail;public String getStringExtra(String key){reads++;if(fail)throw new IllegalStateException("PRIVATE-INTENT");if(!key.equals("Contact_User"))throw new AssertionError(key);return user;}}',
'android/content/SharedPreferences.java':'package android.content;public interface SharedPreferences {boolean getBoolean(String key,boolean fallback);void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String key);}}',
'android/app/Application.java':'package android.app;public class Application extends android.content.Context {}',
'android/app/Activity.java':'package android.app;public class Activity extends android.content.Context {public boolean finishing,destroyed;public android.content.Intent intent=new android.content.Intent();public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public android.content.Intent getIntent(){return intent;}}',
'android/os/Looper.java':'package android.os;public class Looper {private static final Thread MAIN=Thread.currentThread();private static final Looper L=new Looper();public static Looper getMainLooper(){return L;}public static Looper myLooper(){return Thread.currentThread()==MAIN?L:null;}}',
'android/os/Handler.java':'package android.os;import java.util.concurrent.*;public class Handler {private static final ConcurrentLinkedQueue<Runnable> Q=new ConcurrentLinkedQueue<>();public static boolean reject,fail;public static int posts;public Handler(Looper l){}public boolean post(Runnable r){posts++;if(fail)throw new IllegalStateException("PRIVATE-HANDLER");if(reject)return false;Q.add(r);return true;}public static void drain(){if(Looper.myLooper()!=Looper.getMainLooper())throw new AssertionError("not main");Runnable r;int count=0;while((r=Q.poll())!=null){if(++count>10000)throw new AssertionError("queue loop");r.run();}}}',
'io/github/libxposed/api/XposedInterface.java':'package io.github.libxposed.api;import java.lang.reflect.*;import java.util.*;public interface XposedInterface {HookBuilder hook(Executable m);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{Object getThisObject();List<Object>getArgs();Object proceed()throws Throwable;}}',
'com/luckycry/blackearstud/config/FeatureOptions.java':'package com.luckycry.blackearstud.config;public class FeatureOptions {public static final String KEY_FRIEND_ADDED_TIME="friend_added_time_enabled";}',
'com/tencent/mm/ui/base/preference/q.java':'package com.tencent.mm.ui.base.preference;public interface q {}',
'com/tencent/mm/ui/base/preference/Preference.java':'package com.tencent.mm.ui.base.preference;public class Preference {public String q;public CharSequence title,summary;public boolean enabled=true;public final android.content.Context context;public Preference(android.content.Context c){context=c;}public void H(String value){q=value;}public void R(CharSequence value){title=value;}public void N(CharSequence value){summary=value;}public void B(boolean value){enabled=value;}}',
'com/tencent/mm/ui/base/preference/g0.java':'package com.tencent.mm.ui.base.preference;import java.util.*;public class g0 implements q {public final List<Preference> rows=new ArrayList<>();public final Map<String,CharSequence>rendered=new HashMap<>();public int removed,refreshes;public boolean failAdd,failRefresh;public Preference h(String key){for(Preference row:rows)if(key.equals(row.q))return row;return null;}public void d(Preference row,int at){if(failAdd)throw new IllegalStateException("PRIVATE-ADD");rows.add(at,row);notifyDataSetChanged();}public boolean u(Preference row){removed++;boolean result=rows.remove(row);notifyDataSetChanged();return result;}public int getCount(){return rows.size();}public void notifyDataSetChanged(){refreshes++;if(failRefresh)throw new IllegalStateException("PRIVATE-REFRESH");rendered.clear();for(Preference row:rows)rendered.put(row.q,row.summary);}}',
'com/tencent/mm/ui/base/preference/MMPreference.java':'package com.tencent.mm.ui.base.preference;public class MMPreference extends android.app.Activity {public g0 screen=new g0();public q getPreferenceScreen(){return screen;}}',
'lm/f2.java':'package lm;public class f2 {public String username="friend";public int reads;public String a1(){reads++;return username;}}',
'com/tencent/mm/contact/s.java':'package com.tencent.mm.contact;public class s extends lm.f2 {public boolean friend=true,biz,special;public boolean r2(){reads++;return friend;}public boolean k2(){reads++;return biz;}public boolean l2(){reads++;return special;}}',
'com/tencent/mm/storage/z3.java':'package com.tencent.mm.storage;public class z3 extends com.tencent.mm.contact.s {}',
'com/tencent/mm/plugin/profile/ui/ContactInfoUI.java':'package com.tencent.mm.plugin.profile.ui;public class ContactInfoUI extends com.tencent.mm.ui.base.preference.MMPreference {public com.tencent.mm.storage.z3 n=new com.tencent.mm.storage.z3();public int nativeCalls;public void initView(){nativeCalls++;}public void onResume(){nativeCalls++;}public void onPause(){nativeCalls++;}public void onDestroy(){nativeCalls++;}}',
'w41/z1.java':'package w41;public class z1 {public static volatile String account="self";public static int reads;public static String u(){reads++;return account;}}'
}
with tempfile.TemporaryDirectory(prefix='blackearstud-friend-date-') as tmp:
 work=Path(tmp);src=work/'src';classes=work/'classes';classes.mkdir()
 def put(name,text):
  f=src/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);return f
 for n,t in stubs.items():put(n,t)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 spy=put('FriendAddedTimeSource.kt',r'''package com.luckycry.blackearstud.xposed
internal class FriendAddedTimeSource(loader:ClassLoader){
 companion object {val reads=java.util.concurrent.CopyOnWriteArrayList<String>();var value:Long?=1_577_836_800L;var fail=false;var action:(()->Unit)?=null}
 fun read(user:String):Long?{check(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper());reads.add(user);action?.invoke();if(fail)error("PRIVATE-SOURCE-$user");return value}
}
''')
 test=put('FriendDateTest.kt',r'''package com.luckycry.blackearstud.xposed
import android.app.*
import android.content.SharedPreferences
import android.os.Handler
import com.luckycry.blackearstud.core.FriendAddedTimeRules as R
import com.tencent.mm.plugin.profile.ui.ContactInfoUI as Page
import com.tencent.mm.ui.base.preference.*
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.*
import java.util.concurrent.*
private const val KEY="blackearstud.profile.friend_added_time.v1"
private const val UNKNOWN="未知"
private var checks=0
private fun t(ok:Boolean,why:String){check(ok){"friend-date $checks: $why"};checks++}
private class Prefs:SharedPreferences {var enabled=false;var fail=false;var listener:SharedPreferences.OnSharedPreferenceChangeListener?=null
 override fun getBoolean(key:String,fallback:Boolean):Boolean {check(key=="friend_added_time_enabled"&&!fallback);if(fail)error("PRIVATE-PREF");return enabled}
 override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listener=l}
}
private class Engine:X {val hooks=linkedMapOf<Method,X.Hooker>();var attempts=0;var failAt=0
 override fun hook(m:Executable):X.HookBuilder=object:X.HookBuilder{
  override fun setId(id:String):X.HookBuilder{check(id.startsWith("blackearstud.friend_added_time."));return this}
  override fun intercept(h:X.Hooker):X.HookHandle{attempts++;if(attempts==failAt)error("PRIVATE-INSTALL");hooks[m as Method]=h;return object:X.HookHandle{override fun unhook(){hooks.remove(m)}}}
 }
}
private class Call(val page:Any,val action:()->Any?):X.Chain {var calls=0;override fun getThisObject()=page;override fun getArgs()=emptyList<Any>();override fun proceed():Any?{calls++;return action()}}
private class Fixture(enabled:Boolean=true,engine:Engine=Engine()){
 val prefs=Prefs().apply{this.enabled=enabled};val e=engine;val reports=mutableListOf<String>();val runtime=FriendAddedTimeRuntime(e,Application(),prefs){s,t->reports+=s+":"+t?.stackTraceToString()}
 val page=Page().apply{intent.user="friend"}
 init{Handler.fail=false;Handler.reject=false;w41.z1.account="self";FriendAddedTimeSource.value=1_577_836_800L;FriendAddedTimeSource.fail=false;FriendAddedTimeSource.action=null;runtime.install(ClassLoader.getSystemClassLoader())}
 fun fire(name:String="onResume",p:Page=page,action:(()->Any?)?=null):Call{
  val method=e.hooks.keys.single{it.name==name};val marker=Any();val c=Call(p,action?:{method.invoke(p);marker})
  val result=e.hooks.getValue(method).intercept(c);t(result===marker||action!=null,"native lifecycle return retained");t(c.calls==1,"native lifecycle once");return c
 }
 fun row()=page.screen.h(KEY)
 fun gate():CountDownLatch{val worker=runtime.javaClass.getDeclaredField("worker").apply{isAccessible=true}.get(runtime)as Executor;val started=CountDownLatch(1);val release=CountDownLatch(1);worker.execute{started.countDown();check(release.await(5,TimeUnit.SECONDS))};check(started.await(5,TimeUnit.SECONDS));return release}
 fun flush(){val worker=runtime.javaClass.getDeclaredField("worker").apply{isAccessible=true}.get(runtime)as Executor;val end=CountDownLatch(1);worker.execute{end.countDown()};check(end.await(5,TimeUnit.SECONDS));Handler.drain()}
 fun off(){prefs.enabled=false;prefs.listener!!.onSharedPreferenceChanged(prefs,"friend_added_time_enabled");Handler.drain()}
}
private fun rules(){
 for(name in listOf("friend","wxid_abc-1.2","x".repeat(256)))t(R.ordinaryUsername(name),"ordinary exact username")
 for(name in listOf(null,""," ","a b","好友","x\ny","gh_service","x@chatroom","x@im.chatroom","x@openim","x@stranger","x".repeat(257)))t(!R.ordinaryUsername(name),"unsupported username is not guessed")
 val utc=java.util.TimeZone.getTimeZone("UTC");val now=1_800_000_000_000L
 t(R.display(1_577_836_800L,now,utc)=="2020-01-01 00:00:00","native seconds preserve hours minutes and seconds")
 t(R.display(1_577_836_800L,now,java.util.TimeZone.getTimeZone("GMT-08:00"))=="2019-12-31 16:00:00","explicit zone preserves second-resolution instant")
 for(value in listOf<Long?>(null,0,-1,1_293_753_599,Long.MAX_VALUE,1_800_000_001,1_577_836_800_000))t(R.display(value,now,utc)==R.UNKNOWN,"absent/corrupt/future/millisecond input never invents date")
 t(R.display(1_577_836_800L,0,utc)==R.UNKNOWN,"invalid clock is unknown")
 t(R.display(1_577_836_800L,now)=="2020-01-01 08:00:00","reference default uses Asia/Shanghai")
 t(R.display(1_577_836_861L,now)=="2020-01-01 08:01:01","seconds are not truncated or rounded")
}
fun main(){
 rules();var f=Fixture(false);val start=FriendAddedTimeSource.reads.size;val accounts=w41.z1.reads
 f.fire("initView");f.fire();f.flush()
 t(f.e.hooks.size==4&&f.row()==null,"four exact lifecycle hooks, no default-off row")
 t(FriendAddedTimeSource.reads.size==start&&w41.z1.reads==accounts&&f.page.n.reads==0&&f.page.intent.reads==0,"default-off reads neither account, target, contact nor time source")
 f.runtime.install(ClassLoader.getSystemClassLoader());t(f.e.attempts==4,"install idempotent")
 f.prefs.enabled=true;f.fire("initView");f.flush();var row=checkNotNull(f.row())
 t(row.q==KEY&&row.title=="添加好友时间"&&!row.enabled&&row.context===f.page,"independent native disabled preference in exact Activity")
 val date=R.display(1_577_836_800L)
 t(row.summary==date&&date=="2020-01-01 08:00:00","valid timestamp displays directly in reference Asia/Shanghai format")
 t(f.page.screen.rendered[KEY]==row.summary&&FriendAddedTimeSource.reads.last()=="friend","source gets only canonical exact current username and adapter publishes summary")
 repeat(3){f.fire();f.flush();t(f.page.screen.rows.count{it.q==KEY}==1,"resume reinjection deduplicates own row")}
 val idRow=Preference(f.page).apply{H("blackearstud.profile.real_id.v1");N("friend")};f.page.screen.d(idRow,0)
 f.fire();f.flush();t(f.page.screen.rows.size==2&&f.page.screen.rows.contains(idRow)&&idRow.summary=="friend","ID row and native preferences coexist untouched")
 f.off();t(f.row()==null&&f.page.screen.rows.single()===idRow,"feature-off removes only owned date row immediately")
 val offReads=FriendAddedTimeSource.reads.size;f.fire();f.flush();t(FriendAddedTimeSource.reads.size==offReads,"disabled resume never schedules source query")
 for(mode in 0..8){
  f=Fixture();when(mode){0->f.page.n.friend=false;1->f.page.n.biz=true;2->f.page.n.special=true;3->{f.page.intent.user="self";f.page.n.username="self"};4->{f.page.intent.user="room@chatroom";f.page.n.username="room@chatroom"};5->{f.page.intent.user="gh_official";f.page.n.username="gh_official"};6->f.page.n.username="different";7->f.page.intent.user=null;8->w41.z1.account=""}
  val before=FriendAddedTimeSource.reads.size;f.fire();f.flush();t(f.row()==null&&FriendAddedTimeSource.reads.size==before,"nonfriend/biz/self/room/unknown/mismatched page mode $mode has no source read or row")
 }
 f=Fixture();f.page.finishing=true;val beforeFin=FriendAddedTimeSource.reads.size;f.fire();f.flush();t(f.row()==null&&FriendAddedTimeSource.reads.size==beforeFin,"finishing page stays native")
 f=Fixture();f.page.destroyed=true;f.fire();f.flush();t(f.row()==null,"destroyed page has no new row")
 f=Fixture();val foreign=Preference(f.page).apply{H(KEY);N("foreign owner")};f.page.screen.d(foreign,0);val beforeForeign=FriendAddedTimeSource.reads.size
 f.fire();f.off();f.flush();t(f.page.screen.h(KEY)===foreign&&foreign.summary=="foreign owner"&&FriendAddedTimeSource.reads.size==beforeForeign,"foreign key collision never replaced or removed")
 // Queue invalidation before source work begins.
 for(end in listOf("onPause","onDestroy","off")){
  f=Fixture();val gate=f.gate();val before=FriendAddedTimeSource.reads.size;f.fire();if(end=="off")f.off()else f.fire(end);gate.countDown();f.flush()
  t(f.row()==null&&FriendAddedTimeSource.reads.size==before,"$end invalidates queued read and removes own row")
 }
 // Late result after the read but before queued-main publication must never reach a reused target.
 f=Fixture();f.fire();val workerEnd=CountDownLatch(1)
 (f.runtime.javaClass.getDeclaredField("worker").apply{isAccessible=true}.get(f.runtime)as Executor).execute{workerEnd.countDown()};check(workerEnd.await(5,TimeUnit.SECONDS))
 f.page.intent.user="second";f.page.n.username="second";Handler.drain();t(f.row()==null,"changed Intent/contact identity discards late result and removes row")
 f.fire();f.flush();t(FriendAddedTimeSource.reads.last()=="second"&&f.row()!=null,"same Activity can safely bind another verified friend")
 f=Fixture();val gate=f.gate();f.fire();w41.z1.account="switched";gate.countDown();f.flush();t(f.row()?.summary==UNKNOWN,"account switch cannot publish old-account date")
 f.fire();f.flush();t(f.row()?.summary==R.display(FriendAddedTimeSource.value),"subsequent current-account resume uses fresh validated identity")
 f=Fixture();f.fire();f.flush();row=checkNotNull(f.row());f.page.screen.rows.remove(row);val replacement=Preference(f.page).apply{H(KEY);N("replacement")};f.page.screen.d(replacement,0);f.off();t(f.page.screen.h(KEY)===replacement,"ownership check protects replacement row with identical key")
 f=Fixture();val oldScreen=f.page.screen;val hold=f.gate();f.fire();f.page.screen=g0();hold.countDown();f.flush();t(oldScreen.h(KEY)==null&&f.page.screen.rows.isEmpty(),"screen reuse drops late result and removes only old owned row")
 for(value in listOf<Long?>(null,0,-1,Long.MAX_VALUE,System.currentTimeMillis()/1000+86400)){
  f=Fixture();FriendAddedTimeSource.value=value;f.fire();f.flush();t(f.row()?.summary==UNKNOWN,"unsupported/absent creation record shows honest unknown")
 }
 f=Fixture();FriendAddedTimeSource.fail=true;f.fire();f.flush();t(f.row()?.summary==UNKNOWN,"native source failure does not fabricate a friendship date")
 t(f.reports.none{it.contains("PRIVATE")||it.contains("friend\n")},"read diagnostics expose class names only")
 f=Fixture();f.prefs.fail=true;val noRead=FriendAddedTimeSource.reads.size;f.fire();f.flush();t(f.row()==null&&FriendAddedTimeSource.reads.size==noRead,"preference failure fails closed without time reads")
 f=Fixture();f.page.intent.fail=true;f.fire();f.flush();t(f.row()==null&&f.reports.none{it.contains("PRIVATE")},"Intent failure stays native and sanitized")
 f=Fixture();f.page.screen.failAdd=true;f.fire();f.flush();t(f.row()==null,"failed native add has no orphan or source request")
 for(name in listOf("initView","onResume","onPause","onDestroy")){
  f=Fixture();val failure=IllegalStateException("PRIVATE-NATIVE");val c=Call(f.page){throw failure};val hook=f.e.hooks.entries.single{it.key.name==name}.value
  try{hook.intercept(c);error("must throw")}catch(error:Throwable){t(error===failure&&c.calls==1,"native lifecycle $name exception propagated once")}
 }
 for(at in 1..4){val e=Engine().apply{failAt=at};f=Fixture(engine=e);t(e.hooks.isEmpty(),"partial install rollback leaves native lifecycle intact");e.failAt=0;f.runtime.install(ClassLoader.getSystemClassLoader());t(e.hooks.size==4,"independent retry installs once after rollback")}
 for(fault in listOf("reject","throw")){
  f=Fixture();val previousPosts=Handler.posts;val previousReads=FriendAddedTimeSource.reads.size
  if(fault=="reject")Handler.reject=true else Handler.fail=true
  f.fire();f.flush()
  t(f.row()?.summary==UNKNOWN&&FriendAddedTimeSource.reads.size==previousReads+1,"$fault main result post keeps unknown without source replay")
  t(Handler.posts==previousPosts+1,"$fault post has one attempt, never an automatic retry")
  t(f.reports.none{it.contains("PRIVATE")},"$fault handler diagnostics omit native messages")
  Handler.fail=false;Handler.reject=false;f.fire();f.flush();t(f.row()?.summary==R.display(FriendAddedTimeSource.value),"fresh resume works after independently failed main delivery")
  val readsAfter=FriendAddedTimeSource.reads.size;if(fault=="reject")Handler.reject=true else Handler.fail=true
  f.off();t(FriendAddedTimeSource.reads.size==readsAfter,"$fault preference-listener post does not crash or query")
  Handler.fail=false;Handler.reject=false;f.fire();f.flush();t(f.row()==null,"next native off resume removes row if a prior cleanup post was rejected")
 }
 f=Fixture();val pauseGate=f.gate();f.fire();val paused=Call(f.page){throw IllegalStateException("PRIVATE-PAUSE")};val pauseHook=f.e.hooks.entries.single{it.key.name=="onPause"}.value
 try{pauseHook.intercept(paused);error("missing native failure")}catch(error:Throwable){t(paused.calls==1&&error.message=="PRIVATE-PAUSE","pause native exception remains exactly once while cleanup runs in finally")}
 pauseGate.countDown();f.flush();t(f.row()==null,"native pause failure still invalidates pending date publication")
 println("PASS $checks real FriendAddedTimeRuntime/Rules JVM assertions (source spy, queued-main/native/Android substitutes; not device)")
}
''')
 cp=':'.join([str(classes),std,ann])
 subprocess.run(command+['-classpath',cp,'-d',str(classes)]+[str(x)for x in actual]+[str(spy),str(test)],check=True)
 subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.FriendDateTestKt'],check=True)
 if a.api_jar:
  real=work/'real';real.mkdir()
  feature=base/'config/FeatureOptions.kt'
  # Runtime uses one existing compile-time key; actual source and rules compile against real SDK/API.
  constants=put('FeatureKey.kt','package com.luckycry.blackearstud.config\nobject FeatureOptions {const val KEY_FRIEND_ADDED_TIME="friend_added_time_enabled"}\n')
  subprocess.run(command+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),std,ann]),'-d',str(real)]+[str(x)for x in actual]+[str(base/'xposed/FriendAddedTimeSource.kt'),str(constants)],check=True)
  print('PASS actual FriendAddedTime Runtime/Rules/Source API102/SDK compilation (one key constant substituted)')
print('BOUNDARY: no actual contact/DB/phone/network read; calendar creation record is not a proven friendship/add date.')
