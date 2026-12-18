#!/usr/bin/env python3
"""Compile real RestartWechatDialog with inert JVM Alarm/PendingIntent/Process substitutes.

Every scenario uses a fresh JVM: no Android process is killed, no real alarm is set.
No Gradle, installation, phone or external command/channel operations.
"""
from pathlib import Path
import argparse,ast,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/RestartWechatDialog.kt'
# Reuse only literal UI substitutes, not the sibling script's execution/test body.
tree=ast.parse((Path(__file__).with_name('verify-open-details.py')).read_text())
stubs=ast.literal_eval(next(n.value for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='stubs' for t in n.targets)))
stubs['android/content/Context.java']='''package android.content;public class Context{public static final String ALARM_SERVICE="alarm";public String packageName="com.tencent.mm";public android.app.AlarmManager alarm=new android.app.AlarmManager();public boolean missingAlarm;public android.content.pm.PackageManager pm=new android.content.pm.PackageManager();private final android.content.res.Resources resources=new android.content.res.Resources();public String getPackageName(){return packageName;}public Context getApplicationContext(){return this;}public android.content.pm.PackageManager getPackageManager(){return pm;}public Object getSystemService(String key){return missingAlarm?null:alarm;}public android.content.res.Resources getResources(){return resources;}}'''
stubs['android/content/ComponentName.java']='''package android.content;public class ComponentName{public final String pkg,cls;public ComponentName(String p,String c){pkg=p;cls=c;}public String getPackageName(){return pkg;}public String getClassName(){return cls;}}'''
stubs['android/content/Intent.java']='''package android.content;import java.util.*;public class Intent{public static final int FLAG_ACTIVITY_NEW_TASK=0x10000000,FLAG_ACTIVITY_CLEAR_TOP=0x04000000;public ComponentName component;public String pkg;public int flags;public Object selector,data;public Map<String,String> extras=new HashMap<>();public Intent(){}public Intent setComponent(ComponentName c){component=c;return this;}public ComponentName getComponent(){return component;}public String getPackage(){return pkg;}public Intent addFlags(int f){flags|=f;return this;}}'''
stubs['android/content/pm/PackageManager.java']='''package android.content.pm;public class PackageManager{public android.content.Intent launch=new android.content.Intent().setComponent(new android.content.ComponentName("com.tencent.mm","com.tencent.mm.ui.LauncherUI"));public int reads;public boolean fail;public android.content.Intent getLaunchIntentForPackage(String name){reads++;if(fail)throw new SecurityException("PRIVATE_PM");return launch;}}'''
stubs['android/app/Activity.java']='''package android.app;public class Activity extends android.content.Context{public final Application app=new Application();public boolean finishing,destroyed;public Application getApplication(){return app;}@Override public android.content.Context getApplicationContext(){return app;}public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}}'''
stubs['android/view/View.java']=stubs['android/view/View.java'].replace('public int visibility=VISIBLE;','public int visibility=VISIBLE;public boolean attached=true,focus=true;public boolean isAttachedToWindow(){return attached;}public boolean hasWindowFocus(){return focus;}')
stubs['android/view/Window.java']='''package android.view;public class Window{public android.graphics.drawable.Drawable background;public final View decor=new View(new android.content.Context());public View getDecorView(){return decor;}public void setBackgroundDrawable(android.graphics.drawable.Drawable d){background=d;}}'''
stubs['android/app/AlertDialog.java']=stubs['android/app/AlertDialog.java'].replace('public CharSequence title;','public CharSequence title,message;').replace('public Builder setView(View v)', 'public Builder setMessage(CharSequence s){dialog.message=s;return this;}public Builder setView(View v)')
stubs['android/app/AlarmManager.java']='''package android.app;public class AlarmManager{public static final int ELAPSED_REALTIME=3;public int calls,type;public long when;public PendingIntent operation;public boolean fail;public void set(int t,long w,PendingIntent p){calls++;type=t;when=w;operation=p;android.os.Process.events.add("alarm");if(fail)throw new SecurityException("PRIVATE_ALARM");}}'''
stubs['android/app/PendingIntent.java']='''package android.app;public class PendingIntent{public static final int FLAG_CANCEL_CURRENT=0x10000000,FLAG_IMMUTABLE=0x04000000;public static int creates;public static boolean fail;public final android.content.Context context;public final int request,flags;public final android.content.Intent intent;public PendingIntent(android.content.Context c,int r,android.content.Intent i,int f){context=c;request=r;intent=i;flags=f;}public static PendingIntent getActivity(android.content.Context c,int r,android.content.Intent i,int f){creates++;if(fail)throw new SecurityException("PRIVATE_PI");return new PendingIntent(c,r,i,f);}}'''
stubs['android/os/SystemClock.java']='''package android.os;public class SystemClock{public static long elapsedRealtime(){return 7000L;}}'''
stubs['android/os/Process.java']='''package android.os;import java.util.*;public class Process{public static final List<String> events=new ArrayList<>();public static int pid=2468,kills,killedPid;public static boolean failKill;public static int myPid(){return pid;}public static void killProcess(int p){kills++;killedPid=p;events.add("kill");if(failKill)throw new SecurityException("PRIVATE_KILL");}}'''
def jar(g,n,v):
 found=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(found)==1,(n,found);return str(found[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');annotations=jar('org.jetbrains','annotations','13.0');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
command=['java','-cp',':'.join([compiler,stdlib,annotations,coroutines,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
test=r'''package com.luckycry.blackearstud.xposed
import android.app.*
import android.content.*
import android.os.Process
private var checks=0
private fun verify(ok:Boolean,label:String){check(ok){"restart check $checks: $label"};checks++}
private fun yes(d:AlertDialog)=d.getButton(AlertDialog.BUTTON_POSITIVE)
fun main(args:Array<String>){
 val mode=args.single();val owner=Activity();val reports=mutableListOf<String>();val sink:(String,Throwable?)->Unit={s,e->reports+=s+":"+(e?.stackTraceToString().orEmpty())}
 if(mode=="wronghost")owner.packageName="other"
 if(mode=="deadbefore")owner.destroyed=true
 if(mode in listOf("wronghost","deadbefore")){
  RestartWechatDialog.show(owner,sink)
  verify(AlertDialog.shows==0&&PendingIntent.creates==0&&Process.kills==0,"invalid host/owner no side effects")
  println("PASS $checks restart assertions: $mode");return
 }
 RestartWechatDialog.show(owner,sink);val d=AlertDialog.latest
 verify(d.isShowing&&d.title=="重启微信","confirmation is shown")
 verify(d.message.toString().contains("可能丢失未发送内容")&&d.message.toString().contains("仅重启当前微信实例")&&d.message.toString().contains("系统可能阻止自动拉起"),"warning discloses loss/current instance/OS restrictions")
 verify(PendingIntent.creates==0&&owner.app.alarm.calls==0&&Process.kills==0,"menu/dialog open never schedules or kills")
 verify(owner.app.callbacks.size==1,"one dialog lifecycle observer")
 val shows=AlertDialog.shows;RestartWechatDialog.show(owner,sink);verify(AlertDialog.shows==shows,"dedup showing confirmation")
 if(mode=="cancel"){
  d.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();yes(d).performClick()
  verify(owner.app.alarm.calls==0&&Process.kills==0&&!d.isShowing&&owner.app.callbacks.isEmpty(),"cancel and stale click harmless")
 }else if(mode in listOf("stopped","destroyed","finishing","detached","unfocused","deferred")){
  when(mode){
   "stopped"->owner.app.stop(owner)
   "destroyed"->owner.destroyed=true
   "finishing"->owner.finishing=true
   "detached"->d.window.decor.attached=false
   "unfocused"->d.window.decor.focus=false
   else->{d.deferDismiss=true;d.dismiss()}
  }
  yes(d).performClick();verify(owner.app.alarm.calls==0&&Process.kills==0,"stale/hidden/unfocused owner never schedules")
  if(mode=="deferred")d.flushDismiss()
  verify(!d.isShowing&&owner.app.callbacks.isEmpty(),"owner loss cleans dialog")
 }else{
  val context=owner.app;val launch=context.pm.launch
  when(mode){
   "wrongapp"->context.packageName="other"
   "nolaunch"->context.pm.launch=null
   "implicit"->launch.component=null
   "othercomponent"->launch.component=ComponentName("other","other.Main")
   "otherpackage"->launch.pkg="other"
   "missingalarm"->context.missingAlarm=true
   "pmthrows"->context.pm.fail=true
   "pendingthrows"->PendingIntent.fail=true
   "alarmthrows"->context.alarm.fail=true
   "invalidpid"->Process.pid=0
   "killthrows"->Process.failKill=true
   "success"->{launch.flags=-1;launch.extras["private"]="PRIVATE";launch.data=Any();launch.selector=Any()}
  }
  yes(d).performClick();yes(d).performClick()
  if(mode in listOf("success","killthrows")){
   verify(context.alarm.calls==1&&Process.kills==1&&Process.killedPid==2468,"schedule then only current main PID once")
   verify(Process.events==listOf("alarm","kill"),"alarm returns before kill")
   verify(context.alarm.type==AlarmManager.ELAPSED_REALTIME&&context.alarm.`when`==8200L,"ordinary elapsed alarm, 1200ms nominal delay")
   val pi=context.alarm.operation
   verify(pi.context===context&&pi.request==0x42455303,"same host application context and fixed request code")
   verify(pi.flags==PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,"fixed immutable/cancel-current PendingIntent")
   verify(pi.intent!==launch&&pi.intent.component===launch.component&&pi.intent.component.packageName=="com.tencent.mm","reconstructed explicit same-package launcher")
   verify(pi.intent.flags==Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP,"only launch task flags")
   verify(pi.intent.extras.isEmpty()&&pi.intent.data==null&&pi.intent.selector==null,"no caller launch extras/data/selector/grants forwarded")
  }else{
   verify(Process.kills==0,"failed prerequisites/scheduling never kill")
   verify(context.alarm.calls==if(mode=="alarmthrows")1 else 0,"no schedule before prerequisites validated")
  }
  verify(!d.isShowing&&owner.app.callbacks.isEmpty(),"confirmed attempt closes and cleans")
  if(mode in listOf("alarmthrows","success","killthrows")){
   val count=AlertDialog.shows;RestartWechatDialog.show(owner,sink)
   verify(AlertDialog.shows==count&&context.alarm.calls==1,"scheduled/uncertain result is never auto-replayed via a new tap")
  }
  verify(reports.size==if(mode=="success")0 else 1,"failure stage reported once, never pretend success")
  verify(reports.none{it.contains("PRIVATE")||it.contains("content://")},"no raw host exception/data leakage")
 }
 println("PASS $checks restart assertions: $mode")
}
'''
scenarios=['wronghost','deadbefore','cancel','stopped','destroyed','finishing','detached','unfocused','deferred','wrongapp','nolaunch','implicit','othercomponent','otherpackage','missingalarm','pmthrows','pendingthrows','invalidpid','alarmthrows','killthrows','success']
with tempfile.TemporaryDirectory(prefix='blackearstud-restart-') as tmp:
 work=Path(tmp);src=work/'src';classes=work/'classes';classes.mkdir()
 for n,text in stubs.items():
  target=src/n;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(text)
 subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 fixture=src/'RestartTest.kt';fixture.write_text(test)
 runtime=':'.join([str(classes),stdlib,annotations])
 subprocess.run(command+['-classpath',runtime,'-d',str(classes),str(actual),str(fixture)],check=True)
 total=0
 for scenario in scenarios:
  result=subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.RestartTestKt',scenario],check=True,capture_output=True,text=True)
  print(result.stdout.strip());total+=int(result.stdout.split()[1])
 if a.android_jar:
  real=work/'real';real.mkdir()
  subprocess.run(command+['-classpath',':'.join([str(a.android_jar),stdlib,annotations]),'-d',str(real),str(actual)],check=True)
  print('PASS real Android SDK RestartWechatDialog Kotlin compile')
text=actual.read_text()
for forbidden in ('setExact','setAndAllowWhileIdle','Runtime.getRuntime','"force-stop"','asUser','killBackgroundProcesses','clearApplicationUserData','startActivity('):assert forbidden not in text,forbidden
assert text.count('Process.killProcess(pid)')==1
assert text.index('alarm.set(')<text.index('Process.killProcess(pid)')
print(f'PASS {total} real RestartWechatDialog JVM assertions across {len(scenarios)} isolated fake-process scenarios')
print('BOUNDARY: fake Alarm/PendingIntent/Process only; no actual kill, alarm, UI, OEM restart or phone execution.')
