#!/usr/bin/env python3
"""Compile real group-history runtime/diagnostics; JVM substitutes only, no Gradle/phone."""
from pathlib import Path
import argparse
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--cache', required=True, type=Path)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]


def artifact(group, name, version):
    matches = list((args.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    if len(matches) != 1:
        raise RuntimeError(f'Expected one cached artifact: {name} {version}')
    return str(matches[0])


stubs = {
    'android/content/Context.java': 'package android.content; public class Context {}',
    'android/app/Application.java': 'package android.app; public class Application extends android.content.Context {}',
    'android/content/SharedPreferences.java': '''package android.content;
public interface SharedPreferences { boolean getBoolean(String key, boolean fallback); }''',
    'android/content/Intent.java': '''package android.content; import java.util.*;
public class Intent {
 public Context owner; public Class<?> target; public final Map<String,String> extras=new HashMap<>();
 public Intent() {} public Intent(Context owner,Class<?> target){this.owner=owner;this.target=target;}
 public Intent putExtra(String key,String value){extras.put(key,value);return this;}
 public String getStringExtra(String key){return extras.get(key);}
}''',
    'android/app/Activity.java': '''package android.app; import android.content.*; import java.util.*;
public class Activity extends Context {
 public Intent intent=new Intent(); public boolean failLaunch;
 public final List<Intent> started=new ArrayList<>(); public Intent getIntent(){return intent;}
 public Application getApplication(){return new Application();}
 public void startActivity(Intent value){if(failLaunch)throw new IllegalStateException("PRIVATE_ROOM PRIVATE_MEMBER");started.add(value);}
}''',
    'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;
import java.lang.reflect.Executable; import java.util.List;
public interface XposedInterface {
 HookBuilder hook(Executable method);
 interface HookBuilder { HookBuilder setId(String id); HookHandle intercept(Hooker callback); }
 interface HookHandle { void unhook(); }
 interface Hooker { Object intercept(Chain chain) throws Throwable; }
 interface Chain { Object getThisObject(); List<Object> getArgs(); Object proceed() throws Throwable; }
}''',
    'com/luckycry/blackearstud/config/FeatureOptions.java': '''package com.luckycry.blackearstud.config;
public final class FeatureOptions { public static final String KEY_GROUP_HISTORY="group_history_enabled"; }''',
    'com/tencent/mm/ui/base/preference/Preference.java': '''package com.tencent.mm.ui.base.preference;
public class Preference {
 public String q; public CharSequence title; public final android.content.Context context;
 public Preference(android.content.Context context){this.context=context;}
 public void H(String key){q=key;} public void R(CharSequence value){title=value;}
}''',
    'com/tencent/mm/ui/base/preference/q.java': 'package com.tencent.mm.ui.base.preference; public interface q {}',
    'com/tencent/mm/ui/base/preference/g0.java': '''package com.tencent.mm.ui.base.preference; import java.util.*;
public class g0 implements q {
 public final List<Preference> rows=new ArrayList<>(); public boolean failFind;
 public Preference h(String key){if(failFind)throw new IllegalArgumentException("PRIVATE_ROOM PRIVATE_MEMBER");
  for(Preference row:rows)if(key.equals(row.q))return row;return null;}
 public void d(Preference row,int index){rows.add(index,row);} public int getCount(){return rows.size();}
}''',
    'com/tencent/mm/plugin/profile/ui/ContactInfoUI.java': '''package com.tencent.mm.plugin.profile.ui;
import com.tencent.mm.ui.base.preference.*;
public class ContactInfoUI extends android.app.Activity {
 public g0 screen=new g0(); public int initCalls,resumeCalls,clickCalls; public boolean nativeClick;
 public q getPreferenceScreen(){return screen;}
 public void initView(){initCalls++;} public void onResume(){resumeCalls++;}
 public boolean onPreferenceTreeClick(q screen,Preference row){clickCalls++;return nativeClick;}
}''',
    'com/tencent/mm/chatroom/ui/SelectedMemberChattingRecordUI.java': '''package com.tencent.mm.chatroom.ui;
public class SelectedMemberChattingRecordUI extends android.app.Activity {}''',
}

test = r'''package com.luckycry.blackearstud.xposed
import android.content.*
import com.tencent.mm.plugin.profile.ui.ContactInfoUI as Profile
import com.tencent.mm.ui.base.preference.*
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.*

private const val KEY="blackearstud.profile.member_history.v1"
private var checks=0
private fun verify(ok:Boolean,label:String){check(ok){"group-history check $checks: $label"};checks++}
private class Prefs:SharedPreferences {
    var enabled=false; var fail=false
    override fun getBoolean(key:String,fallback:Boolean):Boolean {
        verify(key=="group_history_enabled" && !fallback,"only group-history flag, default off")
        if(fail)error("PRIVATE_ROOM PRIVATE_MEMBER")
        return enabled
    }
}
private class Engine:X {
    val callbacks=linkedMapOf<Method,X.Hooker>(); val ids=mutableListOf<String>()
    var attempts=0; var failAt=0; var unhooks=0
    override fun hook(method:Executable):X.HookBuilder=object:X.HookBuilder {
        override fun setId(id:String):X.HookBuilder {ids+=id;return this}
        override fun intercept(callback:X.Hooker):X.HookHandle {
            attempts++; if(attempts==failAt)error("INSTALL_FAILURE")
            callbacks[method as Method]=callback
            return object:X.HookHandle {override fun unhook(){unhooks++;callbacks.remove(method)}}
        }
    }
}
private class Call(val receiver:Profile,val values:List<Any?>,val native:()->Any?):X.Chain {
    var proceeds=0; var fail:Throwable?=null
    override fun getThisObject():Any=receiver
    override fun getArgs():List<Any?> = values
    override fun proceed():Any? {proceeds++;fail?.let{throw it};return native()}
}
private class Fixture(prefs:Prefs?=Prefs(),val loader:ClassLoader=ClassLoader.getSystemClassLoader()) {
    val prefs=prefs; val engine=Engine(); val reports=mutableListOf<String>()
    val runtime=GroupHistoryRuntime(engine,prefs){message,error->reports+="$message ${error?.stackTraceToString().orEmpty()}"}
    init {runtime.install(loader)}
    fun invoke(profile:Profile,name:String,row:Preference?=null,fail:Throwable?=null):Pair<Call,Any?> {
        val method=engine.callbacks.keys.single{it.name==name}; val marker=Any()
        val call=Call(profile,if(name=="onPreferenceTreeClick")listOf(profile.screen,row) else emptyList()) {
            when(name){"initView"->profile.initView();"onResume"->profile.onResume()
                else->return@Call profile.onPreferenceTreeClick(profile.screen,row)}
            marker
        }.apply{this.fail=fail}
        val result=engine.callbacks.getValue(method).intercept(call)
        verify(if(name=="onPreferenceTreeClick")result is Boolean else result===marker,"native result unchanged")
        return call to result
    }
}
private fun profile(room:String?="PRIVATE_ROOM@chatroom",user:String?="PRIVATE_MEMBER")=Profile().apply {
    intent=Intent().apply{if(room!=null)putExtra("Contact_ChatRoomId",room);if(user!=null)putExtra("Contact_User",user)}
}
private fun row(profile:Profile)=Preference(profile).apply{H(KEY);R("历史发言记录")}
fun main(){
    val f=Fixture(); val p=profile()
    verify(f.engine.callbacks.size==3,"exactly three hooks")
    for(method in f.engine.callbacks.keys){
        verify(method.declaringClass==Profile::class.java && !Modifier.isStatic(method.modifiers),"exact instance host class")
        verify(if(method.name=="onPreferenceTreeClick")method.parameterTypes.toList()==listOf(q::class.java,Preference::class.java)
            && method.returnType==Boolean::class.javaPrimitiveType else method.name in listOf("initView","onResume")
            && method.parameterCount==0 && method.returnType==Void.TYPE,"exact host method ABI")
    }
    verify(f.engine.ids==listOf("blackearstud.group.history.initView","blackearstud.group.history.onResume",
        "blackearstud.group.history.open"),"stable hook IDs")
    f.runtime.install(f.loader);verify(f.engine.attempts==3,"installation idempotent")
    for(name in listOf("initView","onResume"))verify(f.invoke(p,name).first.proceeds==1,"disabled proceeds once")
    verify(p.screen.rows.isEmpty() && p.started.isEmpty() && p.initCalls==1 && p.resumeCalls==1,"disabled adds nothing")
    verify(f.invoke(p,"onPreferenceTreeClick",row(p)).first.proceeds==1 && p.started.isEmpty(),"disabled own click native")
    f.prefs!!.enabled=true
    f.invoke(p,"initView");f.invoke(p,"onResume")
    verify(p.screen.rows.size==1 && p.initCalls==2 && p.resumeCalls==2,"init/resume once, no duplicate")
    val inserted=p.screen.rows.single()
    verify(inserted.q==KEY && inserted.title=="历史发言记录" && inserted.context===p,"stable native row uses same activity")
    val existing=profile().apply{screen.d(row(this),0)};f.invoke(existing,"initView")
    verify(existing.screen.rows.size==1,"existing native key never duplicated")
    for(value in listOf(false,true)){
        p.nativeClick=value;val (call,result)=f.invoke(p,"onPreferenceTreeClick",Preference(p).apply{H("unrelated")})
        verify(call.proceeds==1 && result==value,"unrelated native boolean unchanged")
    }
    for(suffix in listOf("@chatroom","@im.chatroom")){
        val current=profile("OTHER_ROOM$suffix","OTHER_MEMBER")
        f.invoke(current,"onResume");val (call,result)=f.invoke(current,"onPreferenceTreeClick",current.screen.rows.single())
        verify(call.proceeds==0 && result==true && current.started.size==1,"own click consumed, one launch")
        val intent=current.started.single()
        verify(intent.owner===current && intent.target.name=="com.tencent.mm.chatroom.ui.SelectedMemberChattingRecordUI",
            "explicit native history destination, same supplied activity")
        verify(intent.extras==mapOf("RoomInfo_Id" to "OTHER_ROOM$suffix","room_member" to "OTHER_MEMBER","title" to "历史发言记录"),
            "all extras from current activity, never previous/global talker")
    }
    val invalid=listOf(null to "member","" to "member","person" to "member","room@CHATROOM" to "member",
        "room@chatroom" to null,"room@chatroom" to "","room@chatroom" to "  ","room@chatroom" to "room@chatroom",
        "room@chatroom" to "other@chatroom","room@chatroom" to "other@im.chatroom",
        ("x".repeat(513)+"@chatroom") to "member","room@chatroom" to "x".repeat(513))
    for((room,user) in invalid){
        val bad=profile(room,user);f.invoke(bad,"initView");val (call,_)=f.invoke(bad,"onPreferenceTreeClick",row(bad))
        verify(bad.screen.rows.isEmpty() && bad.started.isEmpty() && call.proceeds==1,"invalid/non-group profile stays native")
    }
    for(prefs in listOf(null,Prefs().apply{enabled=true;fail=true})){
        val closed=Fixture(prefs);val current=profile();closed.invoke(current,"initView")
        verify(closed.invoke(current,"onPreferenceTreeClick",row(current)).first.proceeds==1
            && current.screen.rows.isEmpty() && current.started.isEmpty(),"null/throwing preferences fail closed")
    }
    val broken=profile().apply{screen.failFind=true};f.invoke(broken,"initView");f.invoke(broken,"onResume")
    verify(broken.screen.rows.isEmpty() && f.reports.count{it.startsWith("history.profile_failed") }==1,"row failure isolated, reported once")
    val launch=Fixture().apply{prefs!!.enabled=true};val noLaunch=profile().apply{failLaunch=true}
    verify(launch.invoke(noLaunch,"onPreferenceTreeClick",row(noLaunch)).second==true && noLaunch.started.isEmpty(),"launch failure consumed safely")
    verify((f.reports+launch.reports).none{it.contains("PRIVATE_ROOM") || it.contains("PRIVATE_MEMBER")},"reports contain no room/member IDs")
    for(name in listOf("initView","onResume","onPreferenceTreeClick")){
        val failure=IllegalStateException("NATIVE_FAILURE");val method=f.engine.callbacks.keys.single{it.name==name}
        val call=Call(p,if(name=="onPreferenceTreeClick")listOf(p.screen,Preference(p)) else emptyList()){error("unreachable")}.apply{fail=failure}
        try{f.engine.callbacks.getValue(method).intercept(call);error("native throw swallowed")}
        catch(error:IllegalStateException){verify(error===failure && call.proceeds==1,"original exception propagates exactly once")}
    }
    val engine=Engine().apply{failAt=3};val retry=GroupHistoryRuntime(engine,Prefs()){_,_->}
    try{retry.install(f.loader);error("partial install accepted")}catch(error:IllegalStateException){verify(error.message=="INSTALL_FAILURE","install error propagated")}
    verify(engine.unhooks==2 && engine.callbacks.isEmpty(),"partial install unhooks all handles")
    engine.failAt=0;retry.install(f.loader);verify(engine.callbacks.size==3,"retry after cleanup works")
    val badLoader=object:ClassLoader(f.loader){override fun loadClass(name:String):Class<*> =
        if(name=="com.tencent.mm.chatroom.ui.SelectedMemberChattingRecordUI")String::class.java else super.loadClass(name)}
    val invalidEngine=Engine()
    try{GroupHistoryRuntime(invalidEngine,Prefs()){_,_->}.install(badLoader);error("non-Activity destination accepted")}
    catch(error:IllegalStateException){verify(invalidEngine.attempts==0,"invalid host Activity type rejected before hooks")}
    verify(RuntimeDiagnostics.count("history.entry")>=3 && RuntimeDiagnostics.count("history.opened")==2,"real diagnostics counters")
    println("PASS $checks real GroupHistoryRuntime JVM assertions (Android/API/host substitutes, not WeChat)")
}
'''

# The 8.0.81 preference ABI uses E/P where 8.0.80 uses H/R.
stubs['com/tencent/mm/ui/base/preference/Preference.java'] = (
    stubs['com/tencent/mm/ui/base/preference/Preference.java']
    .replace('void H(', 'void E(').replace('void R(', 'void P(')
)
test = test.replace('H(', 'E(').replace('R(', 'P(')

with tempfile.TemporaryDirectory(prefix='blackearstud-group-history-test-') as temporary:
    work = Path(temporary)
    src, classes = work / 'src', work / 'classes'
    classes.mkdir()
    for name, content in stubs.items():
        target = src / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content)
    subprocess.run(['javac', '-d', str(classes)] + [str(src / name) for name in stubs], check=True)
    test_file = src / 'GroupHistoryRuntimeTest.kt'
    test_file.write_text(test)
    compiler = artifact('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
    stdlib = artifact('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    coroutines = artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    annotations = artifact('org.jetbrains', 'annotations', '13.0')
    reflect = artifact('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
    runtime = ':'.join([str(classes), stdlib, coroutines, annotations])
    production = root / 'app/src/main/java/com/luckycry/blackearstud/xposed'
    # Narrow static boundary guard supplements (never replaces) the runtime assertions.
    runtime_source = (production / 'GroupHistoryRuntime.kt').read_text()
    assert not any(token in runtime_source for token in (
        'java.net', 'javax.net', 'okhttp', 'android.database', 'SQLite', 'getWritableDatabase',
        'getReadableDatabase', 'com.tencent.mm.storage')), 'database/network entry point in profile runtime'
    subprocess.run(['java', '-cp', ':'.join([compiler, stdlib, coroutines, annotations, reflect]),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21',
                    '-classpath', runtime, '-d', str(classes), str(production / 'GroupHistoryRuntime.kt'),
                    str(production / 'RuntimeDiagnostics.kt'), str(test_file)], check=True)
    subprocess.run(['java', '-cp', runtime, 'com.luckycry.blackearstud.xposed.GroupHistoryRuntimeTestKt'], check=True)
