#!/usr/bin/env python3
"""Real Moments notifier Kotlin + Android/host substitutes, NOT actual WeChat/notifications."""
from pathlib import Path
import argparse,ast,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',required=True,type=Path);p.add_argument('--api-jar',type=Path);p.add_argument('--android-jar',type=Path);a=p.parse_args()
if bool(a.api_jar)!=bool(a.android_jar):p.error('supply both --api-jar and --android-jar')
root=Path(__file__).resolve().parents[1];actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/MomentsPostNotifyRuntime.kt'
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');ann=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cmd=['java','-cp',':'.join([compiler,stdlib,coroutines,ann,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
# Reuse only literal Java interface fixtures, not execution or fake production behavior.
tree=ast.parse((root/'tests/verify-local-settings.py').read_text());shared=next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='stubs' for t in n.targets))
stubs={k:shared[k] for k in ('android/content/SharedPreferences.java','android/content/FakePreferences.java','android/os/Bundle.java')}
stubs['android/content/FakePreferences.java']=stubs['android/content/FakePreferences.java'].replace('public int writes,','public int writes,') if False else stubs['android/content/FakePreferences.java']
stubs.update({
'android/content/pm/ApplicationInfo.java':'package android.content.pm;public class ApplicationInfo{public int icon=7;}',
'android/content/pm/PackageManager.java':'package android.content.pm;public class PackageManager{public static final int PERMISSION_GRANTED=0;}',
'android/content/Context.java':'''package android.content;import java.util.*;public class Context{public static final int MODE_PRIVATE=0;public static final String NOTIFICATION_SERVICE="notification";public final FakePreferences disk=new FakePreferences();public final android.app.NotificationManager manager=new android.app.NotificationManager();public final android.content.pm.ApplicationInfo info=new android.content.pm.ApplicationInfo();public int permission=0;public SharedPreferences getSharedPreferences(String n,int m){return disk;}public Object getSystemService(String n){return manager;}public android.content.pm.ApplicationInfo getApplicationInfo(){return info;}public int checkSelfPermission(String p){return permission;}}''',
'android/app/Activity.java':'package android.app;public class Activity extends android.content.Context{public boolean finishing,destroyed;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}}',
'android/app/Application.java':'''package android.app;import android.os.Bundle;public class Application extends android.content.Context{public ActivityLifecycleCallbacks callback;public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){callback=c;}public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){callback=null;}public interface ActivityLifecycleCallbacks{void onActivityCreated(Activity a,Bundle b);void onActivityStarted(Activity a);void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityStopped(Activity a);void onActivityDestroyed(Activity a);void onActivitySaveInstanceState(Activity a,Bundle b);}}''',
'android/os/Build.java':'package android.os;public class Build{public static class VERSION{public static int SDK_INT=33;}}',
'android/os/Looper.java':'package android.os;public class Looper{public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java':'package android.os;public class Handler{public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}}',
'android/widget/Toast.java':'''package android.widget;import java.util.*;public class Toast{public static final int LENGTH_SHORT=0;public static final List<String> shown=new ArrayList<>();String text;public static Toast makeText(android.content.Context c,CharSequence t,int n){Toast x=new Toast();x.text=t.toString();return x;}public void show(){shown.add(text);}}''',
'android/app/NotificationChannel.java':'package android.app;public class NotificationChannel{public int importance;public NotificationChannel(String id,CharSequence name,int i){importance=i;}public int getImportance(){return importance;}}',
'android/app/NotificationManager.java':'''package android.app;import java.util.*;public class NotificationManager{public static final int IMPORTANCE_DEFAULT=3,IMPORTANCE_NONE=0;public boolean enabled=true,fail;public NotificationChannel channel;public final List<Notification> sent=new ArrayList<>();public boolean areNotificationsEnabled(){return enabled;}public NotificationChannel getNotificationChannel(String id){return channel;}public void createNotificationChannel(NotificationChannel c){channel=c;}public void notify(String tag,int id,Notification n){if(fail)throw new SecurityException("PRIVATE_BODY");sent.add(n);}}''',
'android/app/Notification.java':'''package android.app;public class Notification{public static final int VISIBILITY_PRIVATE=0;public static final String CATEGORY_SOCIAL="social";public String title,text;public int icon;public static class BigTextStyle{public BigTextStyle bigText(CharSequence t){return this;}}public static class Builder{Notification n=new Notification();public Builder(android.content.Context c,String channel){}public Builder setSmallIcon(int i){n.icon=i;return this;}public Builder setContentTitle(CharSequence v){n.title=v.toString();return this;}public Builder setContentText(CharSequence v){n.text=v.toString();return this;}public Builder setStyle(BigTextStyle s){return this;}public Builder setAutoCancel(boolean b){return this;}public Builder setVisibility(int i){return this;}public Builder setCategory(String s){return this;}public Notification build(){return n;}}}''',
'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String s);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[] a)throws Throwable;}}''',
'lm/ua.java':'package lm;public class ua{public long field_snsId;public int field_type=1,field_createTime;public String field_userName;}',
'gd5/na0.java':'package gd5;public class na0{}',
'com/tencent/mm/protocal/protobuf/TimeLineObject.java':'package com.tencent.mm.protocal.protobuf;public class TimeLineObject{public String UserName,Id,ContentDesc;public int CreateTime;public gd5.na0 ContentObj=new gd5.na0();}',
'com/tencent/mm/plugin/sns/storage/SnsInfo.java':'''package com.tencent.mm.plugin.sns.storage;public class SnsInfo extends lm.ua{public boolean ad;public com.tencent.mm.protocal.protobuf.TimeLineObject line=new com.tencent.mm.protocal.protobuf.TimeLineObject();public String getUserName(){return field_userName;}public int getCreateTime(){return field_createTime;}public boolean isAd(){return ad;}public com.tencent.mm.protocal.protobuf.TimeLineObject getTimeLine(){return line;}}''',
'com/tencent/mm/plugin/sns/storage/f2.java':'''package com.tencent.mm.plugin.sns.storage;import java.util.*;public class f2{public Set<Long> ids=new HashSet<>();public int writes,reads;public boolean result=true;public RuntimeException failure,readFailure;public boolean c5(long id){reads++;if(readFailure!=null)throw readFailure;return ids.contains(id);}public boolean l5(long id,SnsInfo info){writes++;if(failure!=null)throw failure;if(result)ids.add(id);return result;}}''',
'w41/z1.java':'package w41;public class z1{public static String current="self";public static String u(){return current;}}',
'com/tencent/mm/protocal/protobuf/SnsObject.java':'''package com.tencent.mm.protocal.protobuf;public class SnsObject{public long Id;public String Username;public int CreateTime,DeleteFlag,NoChange,WeiShangFeedType;}''',
'com/tencent/mm/plugin/sns/model/z2.java':'''package com.tencent.mm.plugin.sns.model;public class z2 implements Runnable{public com.tencent.mm.protocal.protobuf.SnsObject d;public int calls;public RuntimeException failure;public void run(){calls++;if(failure!=null)throw failure;}}'''
})
with tempfile.TemporaryDirectory(prefix='blackearstud-moments-notify-') as d:
 work=Path(d);src=work/'src';classes=work/'classes';classes.mkdir()
 def put(n,t):
  f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(t);return f
 for n,t in stubs.items():put(n,t)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 test=put('MomentsNotifyTest.kt',r'''package com.luckycry.blackearstud.xposed
import android.app.*
import android.content.*
import android.widget.Toast
import com.tencent.mm.plugin.sns.storage.*
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.util.concurrent.ThreadPoolExecutor
private var checks=0
private fun ck(v:Boolean,label:String=""){check(v){"notify case $checks $label"};checks++}
private class Engine:X{val callbacks=mutableMapOf<String,X.Hooker>();val cb get()=callbacks.getValue("l5");var hooks=0;var id="";override fun hook(e:Executable):X.HookBuilder{ck(e.name=="l5"||e.name=="run");return object:X.HookBuilder{override fun setId(s:String):X.HookBuilder{id=s;return this};override fun intercept(h:X.Hooker):X.HookHandle{hooks++;callbacks[e.name]=h;return object:X.HookHandle{override fun unhook(){callbacks.remove(e.name)}}}}}}
private class Call(val owner:f2,val row:SnsInfo):X.Chain{var n=0;override fun getArgs()=listOf(row.field_snsId,row);override fun getThisObject()=owner;override fun proceed():Any{n++;return owner.l5(row.field_snsId,row)};override fun proceed(a:Array<Any?>)=proceed()}
private class Fixture(val app:Application=Application()){
 val prefs=FakePreferences().apply{seed("moments_post_notify_enabled",true);seed("moments_notify_users","friend");seed("moments_notify_system",true);seed("moments_notify_toast",true)}
 val engine=Engine();val logs=mutableListOf<String>();val runtime=MomentsPostNotifyRuntime(engine,app,prefs){s,e->ck(e==null);logs+=s};val db=f2()
 init{w41.z1.current="self";runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader());ck(engine.hooks==2);app.callback.onActivityResumed(Activity())}
 fun drain(){val f=runtime.javaClass.getDeclaredField("worker").apply{isAccessible=true};(f.get(runtime) as ThreadPoolExecutor).submit{}.get()}
 fun post(id:Long=1,author:String="friend",old:Boolean=false):SnsInfo=SnsInfo().apply{field_snsId=id;field_userName=author;field_createTime=((System.currentTimeMillis()+(if(old)-120000 else 2000))/1000).toInt();line.UserName=author;line.Id=java.lang.Long.toUnsignedString(id);line.CreateTime=field_createTime;line.ContentDesc="PRIVATE_BODY {发布者ID}"}
 fun send(row:SnsInfo):Call{val c=Call(db,row);engine.cb.intercept(c);ck(c.n==1);drain();return c}
 fun restart():Fixture{val next=Application();app.disk.disk.forEach{(k,v)->next.disk.seed(k,v)};return Fixture(next)}
}
fun main(){
 val f=Fixture();f.send(f.post());ck(f.app.manager.sent.size==1);ck(Toast.shown.size==1);ck(f.app.manager.sent[0].icon==7);ck(f.app.manager.sent[0].text.contains("friend"));ck(f.app.manager.sent[0].text.contains("{发布者ID}"),"body tokens not recursively expanded")
 f.send(f.post());ck(f.app.manager.sent.size==1,"update ignored");f.db.ids.clear();f.send(f.post());ck(f.app.manager.sent.size==1,"dedup despite new storage event")
 f.send(f.post(22).apply{field_type=0});f.send(f.post(23).apply{field_type=-1});f.send(f.post(24).apply{field_type=99999})
 f.send(f.post(2,"other"));f.send(f.post(3,"self"));f.send(f.post(4,old=true));f.send(f.post(5).apply{ad=true});f.send(f.post(6).apply{line.UserName="wrong"});f.send(f.post(7).apply{line.Id="99"});f.send(f.post(8).apply{line.ContentObj=null});ck(f.app.manager.sent.size==1,"filtered metadata/ads/self/history")
 f.prefs.seed("moments_post_notify_enabled",false);val before=f.db.reads;f.send(f.post(9));ck(f.db.reads==before,"off no existence query");ck(f.app.manager.sent.size==1)
 f.prefs.seed("moments_post_notify_enabled",true);f.db.failure=IllegalStateException("PRIVATE_THROW");val c=Call(f.db,f.post(10));try{f.engine.cb.intercept(c);error("native throw hidden")}catch(e:IllegalStateException){ck(e===f.db.failure)};ck(c.n==1);f.db.failure=null
 val restored=f.restart();restored.send(restored.post());ck(restored.app.manager.sent.isEmpty(),"persisted dedup survives runtime restart")
 val denied=Fixture();denied.app.permission=-1;denied.send(denied.post());ck(denied.app.manager.sent.isEmpty());ck(denied.logs.any{it.contains("permission_denied")})
 val channel=Fixture();channel.app.manager.channel=NotificationChannel("x","x",0);channel.send(channel.post());ck(channel.app.manager.sent.isEmpty());ck(channel.logs.any{it.contains("channel_disabled")})
 val disabled=Fixture();disabled.app.manager.enabled=false;disabled.send(disabled.post());ck(disabled.app.manager.sent.isEmpty())
 val fail=Fixture();fail.app.manager.fail=true;fail.send(fail.post());ck(fail.logs.any{it.contains("system_notification_failed")});ck(fail.logs.none{it.contains("PRIVATE")})
 val history=Fixture();history.db.readFailure=IllegalStateException("PRIVATE");history.send(history.post());ck(history.app.manager.sent.isEmpty());ck(history.db.writes==1)
 val malformed=Fixture();malformed.prefs.seed("moments_notify_users","bad id");malformed.send(malformed.post());ck(malformed.app.manager.sent.isEmpty());malformed.prefs.seed("moments_notify_users","friend");malformed.prefs.seed("moments_notify_title","x".repeat(2049));malformed.send(malformed.post(2));ck(malformed.app.manager.sent.isEmpty())
 val swapped=Fixture();w41.z1.current="otherSelf";swapped.send(swapped.post(old=true));ck(swapped.app.manager.sent.isEmpty());swapped.send(swapped.post(2));ck(swapped.app.manager.sent.size==1)
 val rate=Fixture();for(i in 1L..4L)rate.send(rate.post(i));ck(rate.app.manager.sent.size==2);ck(rate.logs.any{it.contains("rate_limited")})
 val bothOff=Fixture();bothOff.prefs.seed("moments_notify_system",false);bothOff.prefs.seed("moments_notify_toast",false);val bothToast=Toast.shown.size;bothOff.send(bothOff.post());ck(bothOff.app.manager.sent.isEmpty()&&Toast.shown.size==bothToast)
 val template=Fixture();template.prefs.seed("moments_notify_title","{发布者ID}新动态");template.prefs.seed("moments_notify_content","{内容}/{时间}");template.send(template.post());ck(template.app.manager.sent.single().title=="friend新动态");ck(template.app.manager.sent.single().text.startsWith("PRIVATE_BODY"))
 val rejected=Fixture();rejected.db.result=false;rejected.send(rejected.post());ck(rejected.app.manager.sent.isEmpty())
 val listener=Fixture();listener.prefs.seed("moments_post_notify_enabled",false);val field=listener.runtime.javaClass.getDeclaredField("listener").apply{isAccessible=true};val change=field.get(listener.runtime) as SharedPreferences.OnSharedPreferenceChangeListener;change.onSharedPreferenceChanged(listener.prefs,"moments_post_notify_enabled");listener.send(listener.post());ck(listener.app.manager.sent.isEmpty());listener.prefs.seed("moments_post_notify_enabled",true);change.onSharedPreferenceChanged(listener.prefs,"moments_post_notify_enabled");listener.send(listener.post(2));ck(listener.app.manager.sent.size==1)
 val failedDisk=Fixture();failedDisk.app.disk.throwAll=true;failedDisk.send(failedDisk.post());ck(failedDisk.app.manager.sent.isEmpty());failedDisk.app.disk.throwAll=false;failedDisk.send(failedDisk.post(2));ck(failedDisk.app.manager.sent.size==1)
 val noForeground=Fixture();noForeground.app.callback.onActivityPaused(Activity()); // identity differs; explicitly clear actual active set
 val active=noForeground.runtime.javaClass.getDeclaredField("active").apply{isAccessible=true}.get(noForeground.runtime) as MutableSet<*>;active.clear();val toastBefore=Toast.shown.size;noForeground.send(noForeground.post());ck(Toast.shown.size==toastBefore)
 for(t in listOf(0L,-1L,100L)){ck(!MomentsPostNoticeRules.recent(t,System.currentTimeMillis(),System.currentTimeMillis()))}
 for(s in listOf("","bad id","a\nb","中文","a".repeat(257)))ck(!MomentsPostNoticeRules.id(s))
 val p=MomentsPostNoticeRules.Post(4,"friend",1,1,"{发布者} BODY")
 ck(MomentsPostNoticeRules.render("{发布者}/{发布者ID}/{内容}/{时间}",p,"TIME","",200)=="friend/friend/{发布者} BODY/TIME")
 ck(MomentsPostNoticeRules.render("x".repeat(2048),p,"T","",128).length==128)
 ck(MomentsPostNoticeRules.hash("self\u00001").matches(Regex("[a-f0-9]{64}")))
 // Original cache/notification guards remain above; add metadata-only sync cases.
 ck(checks>=139,"original checks retained")
 fun sync(f:Fixture,row:SnsInfo,mutate:((com.tencent.mm.plugin.sns.model.z2)->Unit)?=null):com.tencent.mm.plugin.sns.model.z2 {
  val native=com.tencent.mm.plugin.sns.model.z2().apply{d=com.tencent.mm.protocal.protobuf.SnsObject().apply{Id=row.field_snsId;Username=row.field_userName;CreateTime=row.field_createTime}}
  val c=object:X.Chain{override fun getArgs()=emptyList<Any?>();override fun getThisObject()=native;override fun proceed():Any?{native.run();mutate?.invoke(native);return null};override fun proceed(a:Array<Any?>)=proceed()}
  f.engine.callbacks.getValue("run").intercept(c);ck(native.calls==1,"sync native once");f.drain();return native
 }
 fun background(f:Fixture){(f.runtime.javaClass.getDeclaredField("active").apply{isAccessible=true}.get(f.runtime) as MutableSet<*>).clear()}
 val bg=Fixture();background(bg);val bgToast=Toast.shown.size
 sync(bg,bg.post(101));ck(bg.app.manager.sent.size==1,"sync sends without resumed Activity or timeline body")
 ck(Toast.shown.size==bgToast,"background sync cannot Toast")
 ck(bg.app.manager.sent.single().text.contains("正文待同步"));ck(bg.app.manager.sent.single().text.contains("内容待同步"))
 bg.send(bg.post(101));ck(bg.app.manager.sent.size==1,"later timeline write shares sync dedup")
 sync(bg,bg.post(101));ck(bg.app.manager.sent.size==1,"repeated sync dedup")
 val feedFirst=Fixture();feedFirst.send(feedFirst.post(102));sync(feedFirst,feedFirst.post(102));ck(feedFirst.app.manager.sent.size==1,"cache then sync dedup")
 val changed=Fixture();sync(changed,changed.post(103)){it.d.Username="other";it.d.Id=999};ck(changed.app.manager.sent.size==1,"primitive snapshot survives native mutation")
 val badSync=Fixture()
 for(mode in 0..6){
  val n=com.tencent.mm.plugin.sns.model.z2().apply{d=com.tencent.mm.protocal.protobuf.SnsObject().apply{Id=200L+mode;Username="friend";CreateTime=badSync.post().field_createTime}}
  when(mode){0->n.d.DeleteFlag=1;1->n.d.NoChange=1;2->n.d.WeiShangFeedType=1;3->n.d.Username="self";4->n.d.Username="other";5->n.d.CreateTime=1;6->n.d.Id=0}
  val c=object:X.Chain{override fun getArgs()=emptyList<Any?>();override fun getThisObject()=n;override fun proceed():Any?{n.run();return null};override fun proceed(a:Array<Any?>)=proceed()}
  badSync.engine.callbacks.getValue("run").intercept(c);ck(n.calls==1)
 };badSync.drain();ck(badSync.app.manager.sent.isEmpty(),"deleted/unchanged/WS/self/unselected/history/zero rejected")
 val thrown=Fixture();val n=com.tencent.mm.plugin.sns.model.z2().apply{d=com.tencent.mm.protocal.protobuf.SnsObject().apply{Id=777;Username="friend";CreateTime=thrown.post().field_createTime};failure=IllegalArgumentException("PRIVATE")}
 val c2=object:X.Chain{override fun getArgs()=emptyList<Any?>();override fun getThisObject()=n;override fun proceed():Any?{n.run();return null};override fun proceed(a:Array<Any?>)=proceed()}
 try{thrown.engine.callbacks.getValue("run").intercept(c2);error("sync native throw swallowed")}catch(e:IllegalArgumentException){ck(e===n.failure)};ck(n.calls==1);thrown.drain();ck(thrown.app.manager.sent.isEmpty())
 val nativeBoundary=Fixture();sync(nativeBoundary,nativeBoundary.post(104)){
   ck(nativeBoundary.app.manager.sent.isEmpty(),"no effect until native run returns successfully")
   it.d=null
  };ck(nativeBoundary.app.manager.sent.size==1,"snapshot does not retain mutable host proto")
  val switchedDuring=Fixture();sync(switchedDuring,switchedDuring.post(105)){w41.z1.current="newAccount"};ck(switchedDuring.app.manager.sent.isEmpty(),"switch during native callback rejected")
  val closedDuring=Fixture();sync(closedDuring,closedDuring.post(106)){closedDuring.prefs.seed("moments_post_notify_enabled",false)};ck(closedDuring.app.manager.sent.isEmpty(),"disable during native callback rejected")
  val syncOff=Fixture();syncOff.prefs.seed("moments_post_notify_enabled",false);sync(syncOff,syncOff.post(107));ck(syncOff.app.manager.sent.isEmpty(),"disabled sync stays native")
  val syncBlocked=Fixture();syncBlocked.app.permission=-1;sync(syncBlocked,syncBlocked.post(108));ck(syncBlocked.app.manager.sent.isEmpty());ck(syncBlocked.logs.any{it.contains("notification_permission_denied")})
  val persisted=bg.restart();sync(persisted,persisted.post(101));ck(persisted.app.manager.sent.isEmpty(),"sync dedup survives restart")
  val optionalApp=Application();val optionalEngine=Engine();val optionalPrefs=FakePreferences().apply{seed("moments_post_notify_enabled",true)};val optionalLogs=mutableListOf<String>();w41.z1.current="self"
  val optional=MomentsPostNotifyRuntime(optionalEngine,optionalApp,optionalPrefs){s,e->optionalLogs+=s}
  optional.install(object:ClassLoader(ClassLoader.getSystemClassLoader()){override fun loadClass(name:String):Class<*>{if(name=="com.tencent.mm.plugin.sns.model.z2")throw ClassNotFoundException("PRIVATE");return super.loadClass(name)}})
  ck(optionalEngine.hooks==1&&optionalEngine.callbacks.containsKey("l5"),"unknown sync ABI preserves cache observer")
  ck(optionalLogs.any{it.contains("sync_install_failed")}&&optionalLogs.none{it.contains("PRIVATE")},"optional failure sanitized")
  ck(RuntimeDiagnostics.count("sns_notify.sync_entered")>0);ck(RuntimeDiagnostics.count("sns_notify.system_sent")>0)
  ck(RuntimeDiagnostics.count("sns_notify.duplicate")>0);ck(RuntimeDiagnostics.count("sns_notify.sync_invalid")>0)
  ck(RuntimeDiagnostics.count("sns_notify.system_blocked")>0);ck(RuntimeDiagnostics.count("sns_notify.toast_no_foreground")>0)
 println("PASS $checks real MomentsPostNotifyRuntime/rules JVM assertions (not device, disk or actual notifications)")
}''')
 runtime=':'.join([str(classes),stdlib,ann]);subprocess.run(cmd+['-classpath',runtime,'-d',str(classes),str(actual),str(root/'app/src/main/java/com/luckycry/blackearstud/xposed/RuntimeDiagnostics.kt'),str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.MomentsNotifyTestKt'],check=True)
 if a.api_jar:
  real=work/'real';real.mkdir();subprocess.run(cmd+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),stdlib,ann]),'-d',str(real),str(actual),str(root/'app/src/main/java/com/luckycry/blackearstud/xposed/RuntimeDiagnostics.kt')],check=True);print('PASS actual API102/SDK Kotlin compilation')
text=actual.read_text()
for banned in ('HttpURLConnection(', 'import java.net.', 'PendingIntent.', '.startActivity(', '.requestPermissions(', '.sendMessage(', '.queryHistory(', 'URL('):assert banned not in text,banned
print('PASS no-network/no-post/no-permission-prompt source boundaries; no phone/Gradle invoked')
