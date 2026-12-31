#!/usr/bin/env python3
"""Compile the real profile-ID runtime with JVM Android/API/WeChat substitutes; no Gradle/phone."""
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
    'android/content/Context.java': '''package android.content;
public class Context {
 public static final String CLIPBOARD_SERVICE="clipboard";
 public ClipboardManager clipboard=new ClipboardManager(); public int serviceReads; public boolean missingService;
 public Object getSystemService(String name){serviceReads++;if(!CLIPBOARD_SERVICE.equals(name))throw new AssertionError();return missingService?null:clipboard;}
}''',
    'android/content/SharedPreferences.java': '''package android.content;
public interface SharedPreferences { boolean getBoolean(String key,boolean fallback); }''',
    'android/content/Intent.java': '''package android.content; import java.util.*;
public class Intent {
 public final Map<String,String> extras=new HashMap<>(); public boolean failRead;
 public Intent putExtra(String key,String value){extras.put(key,value);return this;}
 public String getStringExtra(String key){if(failRead)throw new IllegalArgumentException("PRIVATE_ID content://PRIVATE_URI");return extras.get(key);}
}''',
    'android/content/ClipData.java': '''package android.content;
public class ClipData {
 public final CharSequence label,text; private ClipData(CharSequence l,CharSequence t){label=l;text=t;}
 public static ClipData newPlainText(CharSequence label,CharSequence text){return new ClipData(label,text);}
}''',
    'android/content/ClipboardManager.java': '''package android.content; import java.util.*;
public class ClipboardManager {
 public final List<ClipData> writes=new ArrayList<>(); public boolean fail;
 public void setPrimaryClip(ClipData value){if(fail)throw new SecurityException("PRIVATE_ID content://PRIVATE_URI");writes.add(value);}
}''',
    'android/app/Activity.java': '''package android.app; import android.content.*;
public class Activity extends Context {
 public Intent intent=new Intent(); public int launches; public Intent getIntent(){return intent;}
 public void startActivity(Intent value){launches++;throw new AssertionError("Profile ID must not launch");}
}''',
    'android/widget/Toast.java': '''package android.widget; import android.content.*;
public class Toast {
 public static final int LENGTH_SHORT=0; public static int shown;
 public static Toast makeText(Context context,CharSequence text,int duration){return new Toast();}
 public void show(){shown++;}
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
public final class FeatureOptions { public static final String KEY_PROFILE_ID="profile_id_enabled"; }''',
    'com/tencent/mm/ui/base/preference/Preference.java': '''package com.tencent.mm.ui.base.preference;
public class Preference {
 public String q; public CharSequence title,summary; public final android.content.Context context;
 public Preference(android.content.Context context){this.context=context;}
 public void H(String key){q=key;} public void R(CharSequence value){title=value;}
 public void N(CharSequence value){summary=value;}
}''',
    'com/tencent/mm/ui/base/preference/q.java': 'package com.tencent.mm.ui.base.preference; public interface q {}',
    'com/tencent/mm/ui/base/preference/g0.java': '''package com.tencent.mm.ui.base.preference; import java.util.*;
public class g0 implements q {
 public final List<Preference> rows=new ArrayList<>(); public boolean failFind,failAdd; public int refreshes;
 public final Map<String,CharSequence> rendered=new HashMap<>();
 public void notifyDataSetChanged(){refreshes++;for(Preference row:rows)rendered.put(row.q,row.summary);}
 public Preference h(String key){if(failFind)throw new IllegalStateException("PRIVATE_ID content://PRIVATE_URI");
  for(Preference row:rows)if(key.equals(row.q))return row;return null;}
 public void d(Preference row,int index){if(failAdd)throw new IllegalStateException("PRIVATE_ID");rows.add(index,row);notifyDataSetChanged();}
 public int getCount(){return rows.size();}
}''',
    'com/tencent/mm/ui/base/preference/MMPreference.java': '''package com.tencent.mm.ui.base.preference;
public class MMPreference extends android.app.Activity {
 public g0 screen=new g0(); public int initCalls,resumeCalls,clickCalls; public boolean nativeClick;
 public q getPreferenceScreen(){return screen;}
}''',
}
for page in ('com/tencent/mm/plugin/profile/ui/ContactInfoUI', 'com/tencent/mm/chatroom/ui/ChatroomInfoUI'):
    package, name = page.rsplit('/', 1)
    stubs[page + '.java'] = '''package %s; import com.tencent.mm.ui.base.preference.*;
public class %s extends MMPreference {
 public void initView(){initCalls++;} public void onResume(){resumeCalls++;}
 public boolean onPreferenceTreeClick(q screen,Preference row){clickCalls++;return nativeClick;}
}''' % (package.replace('/', '.'), name)

test = r'''package com.luckycry.blackearstud.xposed
import android.app.Activity
import android.content.*
import android.widget.Toast
import com.tencent.mm.plugin.profile.ui.ContactInfoUI as Friend
import com.tencent.mm.chatroom.ui.ChatroomInfoUI as Room
import com.tencent.mm.ui.base.preference.*
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.*

private const val KEY="blackearstud.profile.real_id.v1"
private var checks=0
private fun verify(ok:Boolean,label:String){check(ok){"profile-ID check $checks: $label"};checks++}
private class Prefs:SharedPreferences {
    var enabled=false; var fail=false
    override fun getBoolean(key:String,fallback:Boolean):Boolean {
        verify(key=="profile_id_enabled" && !fallback,"profile-ID flag only, default false")
        if(fail)error("PRIVATE_ID content://PRIVATE_URI")
        return enabled
    }
}
private class Engine:X {
    val callbacks=linkedMapOf<Method,X.Hooker>(); val ids=mutableListOf<String>()
    var attempts=0;var failAt=0;var unhooks=0
    override fun hook(method:Executable):X.HookBuilder=object:X.HookBuilder {
        override fun setId(id:String):X.HookBuilder {ids+=id;return this}
        override fun intercept(callback:X.Hooker):X.HookHandle {
            attempts++;if(attempts==failAt)error("PRIVATE_INSTALL_ID")
            callbacks[method as Method]=callback
            return object:X.HookHandle {override fun unhook(){unhooks++;callbacks.remove(method)}}
        }
    }
}
private class Call(val receiver:Any?,val values:List<Any?>,val original:()->Any?):X.Chain {
    var proceeds=0;var failure:Throwable?=null
    override fun getThisObject():Any?=receiver
    override fun getArgs():List<Any?> = values
    override fun proceed():Any? {proceeds++;failure?.let{throw it};return original()}
}
private class Fixture(val prefs:Prefs?=Prefs(),val engine:Engine=Engine(),val loader:ClassLoader=ClassLoader.getSystemClassLoader()) {
    val reports=mutableListOf<String>()
    val runtime=ProfileIdRuntime(engine,prefs){stage,error->reports+="$stage ${error?.stackTraceToString().orEmpty()}"}
    init {runtime.install(loader)}
    fun invoke(p:MMPreference,name:String,row:Preference?=null,screen:Any?=p.screen):Pair<Call,Any?> {
        val method=engine.callbacks.keys.single{it.declaringClass==p.javaClass && it.name==name}
        val marker=Any()
        val call=Call(p,if(name=="onPreferenceTreeClick")listOf(screen,row)else emptyList()) {
            val result=if(name=="onPreferenceTreeClick")method.invoke(p,p.screen,row)else method.invoke(p)
            if(name=="onPreferenceTreeClick")result else marker
        }
        val result=engine.callbacks.getValue(method).intercept(call)
        verify(if(name=="onPreferenceTreeClick")result is Boolean else result===marker,"native result preserved")
        return call to result
    }
}
private fun friend(value:String?="PRIVATE_ID"):Friend=Friend().apply {
    intent=Intent().apply {if(value!=null)putExtra("Contact_User",value)}
}
private fun room(value:String?="PRIVATE_ID@chatroom"):Room=Room().apply {
    intent=Intent().apply {if(value!=null)putExtra("RoomInfo_Id",value)}
}
private fun own(p:MMPreference)=Preference(p).apply {H(KEY)}
private fun noWrites(p:MMPreference)=p.clipboard.writes.isEmpty() && p.serviceReads==0 && p.launches==0
fun main(){
    val f=Fixture();val a=friend();val b=room()
    verify(f.engine.callbacks.size==6,"three independent hooks per confirmed page")
    for(method in f.engine.callbacks.keys){
        verify(method.declaringClass in listOf(Friend::class.java,Room::class.java) && !Modifier.isStatic(method.modifiers),"exact native instance page")
        verify(if(method.name=="onPreferenceTreeClick")method.parameterTypes.toList()==listOf(q::class.java,Preference::class.java)
            && method.returnType==Boolean::class.javaPrimitiveType else method.name in listOf("initView","onResume")
            && method.parameterCount==0 && method.returnType==Void.TYPE,"exact method ABI")
    }
    verify(f.engine.ids==listOf("contact","room").flatMap{stage->listOf("initView","onResume","copy").map{"blackearstud.profile.id.$stage.$it"}},"stable hook IDs")
    f.runtime.install(f.loader);verify(f.engine.attempts==6,"install idempotent")
    for(p in listOf(a,b)){
        for(name in listOf("initView","onResume"))verify(f.invoke(p,name).first.proceeds==1,"disabled native once")
        verify(f.invoke(p,"onPreferenceTreeClick",own(p)).first.proceeds==1,"disabled click stays native")
        verify(p.screen.rows.isEmpty() && noWrites(p),"default off no injection/copy/launch")
    }
    f.prefs!!.enabled=true
    for(p in listOf(a,b)){
        f.invoke(p,"initView");f.invoke(p,"onResume");f.invoke(p,"initView")
        verify(p.screen.rows.size==1 && p.initCalls==3 && p.resumeCalls==2,"reentry stable-key dedup")
        val row=p.screen.rows.single()
        verify(row.q==KEY && row.context===p && row.title==(if(p is Friend)"微信 ID" else "群聊 ID"),"same-Activity native row/title")
        verify(row.summary==(if(p is Friend)"PRIVATE_ID" else "PRIVATE_ID@chatroom") && noWrites(p),"exact real summary and never auto-copy")
        for(value in listOf(false,true)){
            p.nativeClick=value
            val (call,result)=f.invoke(p,"onPreferenceTreeClick",Preference(p).apply{H("unrelated")})
            verify(call.proceeds==1 && result==value && noWrites(p),"unrelated native boolean/calls unchanged")
        }
        val forged=own(p)
        verify(f.invoke(p,"onPreferenceTreeClick",forged).first.proceeds==1 && noWrites(p),"stable key alone cannot spoof inserted row")
        verify(f.invoke(p,"onPreferenceTreeClick",row,g0()).first.proceeds==1 && noWrites(p),"wrong screen cannot copy")
        val (call,result)=f.invoke(p,"onPreferenceTreeClick",row)
        verify(call.proceeds==0 && result==true && p.clipboard.writes.size==1,"explicit own click only, single write")
        verify(p.clipboard.writes.single().text==row.summary && p.clipboard.writes.single().label==row.title && p.launches==0,"clipboard exact current ID/label and no launch")
    }
    verify(Toast.shown==2,"local toast on successful explicit copies")
    a.intent.putExtra("Contact_User","UPDATED_ID")
    f.invoke(a,"onResume")
    verify(a.screen.rows.single().summary=="UPDATED_ID" && a.clipboard.writes.size==1,"resume rebind current ID without copy")
    verify(a.screen.rendered[KEY]=="UPDATED_ID" && a.screen.refreshes==4,"native adapter refresh publishes existing-row summary (setters alone do not refresh)")
    a.intent.putExtra("Contact_User","CURRENT_ID")
    f.invoke(a,"onPreferenceTreeClick",a.screen.rows.single())
    verify(a.clipboard.writes.last().text=="CURRENT_ID","click re-resolves current Intent, not stale summary/global talker")
    f.prefs.enabled=false
    verify(f.invoke(a,"onPreferenceTreeClick",a.screen.rows.single()).first.proceeds==1 && a.clipboard.writes.size==2,"switch off disables existing row copy")
    f.prefs.enabled=true
    for(value in listOf(null,"","  ","nickname name","昵称","x\ny","x\u0000y","x\u007fy","x".repeat(513),"room@chatroom","room@im.chatroom")){
        val p=friend(value).apply {intent.putExtra("Contact_Username","FALLBACK").putExtra("nickname","FALLBACK").putExtra("RoomInfo_Id","OTHER@chatroom")}
        f.invoke(p,"initView");f.invoke(p,"onResume")
        verify(f.invoke(p,"onPreferenceTreeClick",own(p)).first.proceeds==1 && p.screen.rows.isEmpty() && noWrites(p),"invalid/missing friend ID never fallback")
    }
    for(value in listOf(null,""," ","nickname","Room@CHATROOM","@chatroom\n","x\u0000@chatroom","x".repeat(513)+"@chatroom")){
        val p=room(value).apply {intent.putExtra("Chat_User","FALLBACK@chatroom").putExtra("Contact_User","FALLBACK@chatroom").putExtra("Contact_ChatRoomId","FALLBACK@chatroom")}
        f.invoke(p,"initView")
        verify(f.invoke(p,"onPreferenceTreeClick",own(p)).first.proceeds==1 && p.screen.rows.isEmpty() && noWrites(p),"invalid/missing room ID ignores other extras")
    }
    for(p in listOf(friend("x".repeat(512)),friend("old-user_1.2@openim"),room("123@im.chatroom"))){
        f.invoke(p,"initView");f.invoke(p,"onPreferenceTreeClick",p.screen.rows.single())
        verify(p.clipboard.writes.single().text==p.screen.rows.single().summary,"valid boundary usernames retain exact value")
    }
    val existing=friend().apply {screen.d(own(this),0)}
    f.invoke(existing,"initView");verify(existing.screen.rows.size==1 && existing.screen.rows.single().summary=="PRIVATE_ID","existing stable key rebound, not duplicated")
    for(prefs in listOf(null,Prefs().apply{enabled=true;fail=true})){
        val closed=Fixture(prefs);val p=friend();closed.invoke(p,"initView")
        verify(closed.invoke(p,"onPreferenceTreeClick",own(p)).first.proceeds==1 && p.screen.rows.isEmpty() && noWrites(p),"null/throwing prefs default closed")
    }
    for(p in listOf(friend().apply{screen.failFind=true},friend().apply{screen.failAdd=true},friend().apply{intent.failRead=true})){
        f.invoke(p,"initView");f.invoke(p,"onResume")
        verify(p.screen.rows.isEmpty() && noWrites(p),"host reflection/Intent faults fail open")
    }
    val noClip=friend().apply{clipboard.fail=true};f.invoke(noClip,"initView")
    verify(f.invoke(noClip,"onPreferenceTreeClick",noClip.screen.rows.single()).second==true && noClip.clipboard.writes.isEmpty(),"clipboard failure consumed without launch/native replay")
    val absentClip=room().apply{missingService=true};f.invoke(absentClip,"initView")
    verify(f.invoke(absentClip,"onPreferenceTreeClick",absentClip.screen.rows.single()).second==true && absentClip.clipboard.writes.isEmpty(),"missing clipboard service safely no-op")
    for(method in f.engine.callbacks.keys){
        val failure=IllegalStateException("PRIVATE_NATIVE_ID")
        val p=if(method.declaringClass==Friend::class.java)friend()else room()
        val call=Call(p,if(method.name=="onPreferenceTreeClick")listOf(p.screen,Preference(p))else emptyList()){error("unreachable")}.apply{this.failure=failure}
        try{f.engine.callbacks.getValue(method).intercept(call);error("native exception swallowed")}
        catch(error:IllegalStateException){verify(error===failure && call.proceeds==1,"original exception propagates once")}
    }
    val wrong=Activity()
    for(method in f.engine.callbacks.keys){
        val marker=Any();val call=Call(wrong,if(method.name=="onPreferenceTreeClick")listOf(g0(),Preference(wrong))else emptyList()){marker}
        verify(f.engine.callbacks.getValue(method).intercept(call)===marker && call.proceeds==1 && wrong.serviceReads==0,"wrong page untouched")
    }
    val unavailable=object:ClassLoader(f.loader){override fun loadClass(name:String):Class<*> =
        if(name==Room::class.java.name)throw ClassNotFoundException("PRIVATE_ROOM_ID")else super.loadClass(name)}
    val onlyFriend=Fixture(loader=unavailable).apply{prefs!!.enabled=true};val present=friend()
    onlyFriend.invoke(present,"initView")
    verify(onlyFriend.engine.callbacks.size==3 && present.screen.rows.size==1,"missing room does not break friend")
    for(failAt in 1..6){
        val broken=Fixture(engine=Engine().apply{this.failAt=failAt})
        verify(broken.engine.callbacks.size==3 && broken.engine.unhooks==(failAt-1)%3,"partial failing stage rolls back, other stage survives")
        broken.engine.failAt=0;broken.runtime.install(broken.loader)
        verify(broken.engine.callbacks.size==6,"failed stage retries without duplicating surviving stage")
        verify(broken.reports.none{it.contains("PRIVATE_") || it.contains("content://")},"install errors fully sanitized")
    }
    val notActivity=object:ClassLoader(f.loader){override fun loadClass(name:String):Class<*> =
        if(name==Room::class.java.name)String::class.java else super.loadClass(name)}
    verify(Fixture(loader=notActivity).engine.callbacks.size==3,"wrong room ABI rejected before hooking")
    val invalidAbi=object:ClassLoader(f.loader){override fun loadClass(name:String):Class<*> =
        if(name==Preference::class.java.name)String::class.java else super.loadClass(name)}
    verify(Fixture(loader=invalidAbi).engine.callbacks.isEmpty(),"invalid preference ABI fail open")
    verify(f.reports.count{it.startsWith("profile_id.contact.bind.failed") }==1,"fixed-stage bind failure report once")
    verify((f.reports+onlyFriend.reports).none{it.contains("PRIVATE_") || it.contains("content://")},"no raw exception message/cause or user ID in reports")
    val throwingReport=ProfileIdRuntime(Engine(),Prefs()){_,_->error("REPORT_FAILURE")}
    throwingReport.install(f.loader)
    println("PASS $checks real ProfileIdRuntime JVM assertions (Android/API/host substitutes, not WeChat)")
}
'''

# The 8.0.81 preference ABI uses E/P/L where 8.0.80 uses H/R/N.
stubs['com/tencent/mm/ui/base/preference/Preference.java'] = (
    stubs['com/tencent/mm/ui/base/preference/Preference.java']
    .replace('void H(', 'void E(').replace('void R(', 'void P(').replace('void N(', 'void L(')
)
test = test.replace('H(', 'E(').replace('R(', 'P(').replace('N(', 'L(')

with tempfile.TemporaryDirectory(prefix='blackearstud-profile-id-test-') as temporary:
    work = Path(temporary)
    src, classes = work / 'src', work / 'classes'
    classes.mkdir()
    for name, content in stubs.items():
        target = src / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content)
    subprocess.run(['javac', '-d', str(classes)] + [str(src / name) for name in stubs], check=True)
    test_file = src / 'ProfileIdRuntimeTest.kt'
    test_file.write_text(test)
    compiler = artifact('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
    stdlib = artifact('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    coroutines = artifact('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    annotations = artifact('org.jetbrains', 'annotations', '13.0')
    reflect = artifact('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
    runtime = ':'.join([str(classes), stdlib, coroutines, annotations])
    production = root / 'app/src/main/java/com/luckycry/blackearstud/xposed/ProfileIdRuntime.kt'
    source = production.read_text()
    assert not any(token in source for token in (
        'java.net', 'javax.net', 'okhttp', 'android.database', 'SQLite', 'getWritableDatabase',
        'getReadableDatabase', 'com.tencent.mm.storage', 'startActivity(', 'getPrimaryClip',
        'Contact_Username', 'Contact_ChatRoomId', 'keySet(', 'toUri(')), 'forbidden lookup/network/launch/fallback'
    assert source.count('setPrimaryClip(') == 1, 'clipboard writes must have one explicit-click site'
    subprocess.run(['java', '-cp', ':'.join([compiler, stdlib, coroutines, annotations, reflect]),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21',
                    '-classpath', runtime, '-d', str(classes), str(production), str(test_file)], check=True)
    subprocess.run(['java', '-cp', runtime, 'com.luckycry.blackearstud.xposed.ProfileIdRuntimeTestKt'], check=True)
