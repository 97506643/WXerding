#!/usr/bin/env python3
"""Real invitation source JVM tests; reuses only host ABI fixture data, no Gradle/phone."""
from pathlib import Path
import argparse,ast,os,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',required=True,type=Path);a=p.parse_args()
root=Path(__file__).resolve().parents[1]
work=Path(tempfile.mkdtemp(prefix='blackearstud-invite-'));src=work/'src';classes=work/'classes';classes.mkdir()
def put(n,s):
 f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);return f
def jar(g,n,v):
 paths=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(paths)==1;(p,)=paths;return str(p)
# Test fixture data, not execution/import of the other feature's tests.
fixture=ast.parse((root/'tests/verify-group-monitor.py').read_text())
stubs=ast.literal_eval(next(n.value for n in fixture.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='stubs' for t in n.targets)))
stubs['android/content/MemoryPrefs.java']=stubs['android/content/MemoryPrefs.java'].replace('group_member_monitor_enabled','group_invite_details_enabled')
stubs.update({
 'android/content/Intent.java':'''package android.content;import java.util.*;public class Intent{public final Class<?> target;public final Map<String,String> extras=new HashMap<>();public Intent(){target=null;}public Intent(Context c,Class<?> t){target=t;}public Intent putExtra(String k,String v){extras.put(k,v);return this;}public String getStringExtra(String k){return extras.get(k);}}''',
 'android/app/Activity.java':'''package android.app;import android.content.*;import java.util.*;public class Activity extends Context{public Intent intent=new Intent();public final List<Intent> opened=new ArrayList<>();public boolean finishing,destroyed;public Intent getIntent(){return intent;}public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public void startActivity(Intent i){opened.add(i);}}''',
 'android/app/AlertDialog.java':'''package android.app;import android.content.Context;public class AlertDialog{public static AlertDialog last;public String title,message;public AlertDialog(String t,String m){title=t;message=m;}public static class Builder{private String title,message;public Builder(Context c){}public Builder setTitle(CharSequence t){title=t.toString();return this;}public Builder setMessage(CharSequence m){message=m.toString();return this;}public Builder setPositiveButton(CharSequence t,Object listener){return this;}public AlertDialog show(){last=new AlertDialog(title,message);return last;}}}''',
 'com/tencent/mm/ui/base/preference/Preference.java':'''package com.tencent.mm.ui.base.preference;public class Preference{public String q;public CharSequence title;public final android.content.Context context;public Preference(android.content.Context c){context=c;}public void H(String k){q=k;}public void R(CharSequence t){title=t;}}''',
 'com/tencent/mm/ui/base/preference/q.java':'package com.tencent.mm.ui.base.preference;public interface q{}',
 'com/tencent/mm/ui/base/preference/g0.java':'''package com.tencent.mm.ui.base.preference;import java.util.*;public class g0 implements q{public final List<Preference> rows=new ArrayList<>();public Preference h(String k){for(Preference p:rows)if(k.equals(p.q))return p;return null;}public void d(Preference p,int i){rows.add(i,p);}public int getCount(){return rows.size();}}''',
 'com/tencent/mm/plugin/profile/ui/ContactInfoUI.java':'''package com.tencent.mm.plugin.profile.ui;import com.tencent.mm.ui.base.preference.*;public class ContactInfoUI extends android.app.Activity{public final g0 screen=new g0();public int initCalls,resumeCalls,clickCalls;public boolean nativeClick;public q getPreferenceScreen(){return screen;}public void initView(){initCalls++;}public void onResume(){resumeCalls++;}public boolean onPreferenceTreeClick(q s,Preference p){clickCalls++;return nativeClick;}}''',
})
for n,s in stubs.items():put(n,s)
subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
test=put('InviteTest.kt',r'''package com.luckycry.blackearstud.xposed
import com.luckycry.blackearstud.core.InviteDetailsRules as R
import io.github.libxposed.api.XposedInterface as X
import android.app.*
import android.content.*
import com.tencent.mm.plugin.profile.ui.ContactInfoUI as Profile
import com.tencent.mm.ui.base.preference.Preference
import android.view.*
import android.widget.*
import android.text.Spanned
import android.text.style.ClickableSpan
import com.tencent.mm.storage.*
import java.lang.reflect.Executable
import java.util.concurrent.ThreadPoolExecutor
private var checks=0
private fun ck(v:Boolean,label:String){check(v){"case $checks $label"};checks++}
private class Engine:X {val hooks=linkedMapOf<String,X.Hooker>();override fun hook(e:Executable):X.HookBuilder=object:X.HookBuilder{var id="";override fun setId(s:String):X.HookBuilder{id=s;return this};override fun intercept(h:X.Hooker):X.HookHandle{hooks[id]=h;return object:X.HookHandle{override fun unhook(){hooks.remove(id)}}}}}
private class Call(val arguments:List<Any?>,val owner:Any?,val action:()->Any?):X.Chain{var calls=0;override fun getArgs()=arguments;override fun getThisObject()=owner;override fun proceed():Any?{calls++;return action()};override fun proceed(a:Array<Any?>)=proceed()}
private fun xml(a:String="a",b:String="b",extra:String="")="""<sysmsg type="sysmsgtemplate"><sysmsgtemplate><content_template type="tmpl_type_chatroom_sys"><template>${'$'}inviter${'$'}邀请${'$'}names${'$'}加入了群聊</template><link_list><link name="names" type="link_profile"><memberlist><member><username>$b</username><nickname>Display not ID</nickname></member>$extra</memberlist></link><link name="inviter" type="link_profile"><memberlist><member><username>$a</username><nickname>Other display</nickname></member></memberlist></link></link_list></content_template></sysmsgtemplate></sysmsg>"""
private fun drain(r:InviteDetailsRuntime){val f=r.javaClass.getDeclaredField("worker").apply{isAccessible=true};(f.get(r) as ThreadPoolExecutor).submit{}.get()}
fun main(){
 val good=xml();val parsed=R.parse(good);ck(parsed?.inviter=="a"&&parsed.invitees==listOf("b"),"link name roles not link order")
 ck(R.parse(xml(extra="<member><username>c</username><nickname>Third</nickname></member>"))?.invitees==listOf("b","c"),"multiple invitees")
 ck(R.parse(good.replace("<username>b</username>","<nickname>b</nickname>"))==null,"nickname never used as username")
 for(bad in listOf("",good.replace("邀请","移出了"),good.replace("邀请","通过二维码邀请"),good.replace("sysmsgtemplate\"","other\""),good.replace("link_profile","link_url"),xml("a","a"),xml("a","bad id"),good.replace("加入了群聊","加入了群聊，随后移出"),"<!DOCTYPE x [<!ENTITY t SYSTEM 'file:///etc/passwd'>]>"+good,good.replace("<username>b</username>","<username>&xx;</username>"),"x".repeat(65537))) ck(R.parse(bad)==null,"strict reject")
 for(quoted in listOf("“${'$'}inviter${'$'}”邀请“${'$'}names${'$'}”加入了群聊", "&quot;${'$'}inviter${'$'}&quot;邀请&quot;${'$'}names${'$'}&quot;加入群聊。"))ck(R.parse(good.replace("${'$'}inviter${'$'}邀请${'$'}names${'$'}加入了群聊",quoted))?.inviter=="a","explicit quoted variable grammar")
 val multi=xml(extra="<member><username>b</username></member>");ck(R.parse(multi)==null,"duplicate members rejected")
 for(v in listOf("a","wxid_123","test-name@openim"))ck(R.id(v),"valid native ID")
 for(v in listOf("","你","A B","<evil>","a|b","a,b","\n"))ck(!R.id(v),"non ID rejected")
 val e=Engine();val host=Application();val prefs=MemoryPrefs();val logs=mutableListOf<String>();val runtime=InviteDetailsRuntime(e,host,prefs){s,t->logs+=s+":"+t?.message};runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader());drain(runtime)
  ck(e.hooks.size==5,"idempotent invite observer/chat row/member profile hooks")
  ck(e.hooks.keys.containsAll(listOf("blackearstud.invite_details.profile.initView","blackearstud.invite_details.profile.onResume","blackearstud.invite_details.profile.open")),"stable member profile hook IDs")
 val observe=e.hooks.getValue("blackearstud.invite_details.insert_observer");val db=jr0.i1.service.db
 fun event(id:Long,body:String=good,created:Long=System.currentTimeMillis(),server:Long=id,type:Int=10000,send:Int=0,room:String="group@chatroom",result:Long=50):Call{
  val msg=i9().apply{field_msgId=50;field_msgSvrId=server;field_createTime=created;field_type=type;field_isSend=send;field_talker=room;field_content=body}
  val c=Call(listOf(msg),db){result};ck(observe.intercept(c)==result&&c.calls==1,"native insert once unchanged");drain(runtime);return c
 }
 event(1);ck(db.calls==0,"default off no local insert")
  prefs.toggle(true);event(2);ck(db.calls==1&&"累计邀请 1 次" in db.inserted.last().field_content,"new invitation event counts once")
  event(2);ck(db.calls==1,"server event dedup")
  event(3,xml(extra="<member><username>c</username></member>"));ck(db.calls==2&&"累计邀请 2 次" in db.inserted.last().field_content,"a second batch invitation increments once, not by invitee count")
  fun profile(room:String="group@chatroom",user:String="b")=Profile().apply{intent=Intent().putExtra("Contact_ChatRoomId",room).putExtra("Contact_User",user)}
  fun invokeProfile(name:String,p:Profile,row:Preference?=null):Pair<Call,Any?>{
   val args=if(name=="open")listOf(p.screen,row) else emptyList()
   val c=Call(args,p){when(name){"initView"->p.initView();"onResume"->p.onResume();else->p.onPreferenceTreeClick(p.screen,row)}}
   val result=e.hooks.getValue("blackearstud.invite_details.profile.$name").intercept(c)
   return c to result
  }
  val memberProfile=profile();for(name in listOf("initView","onResume")){val (call,_)=invokeProfile(name,memberProfile);ck(call.calls==1,"profile $name proceeds once")}
  val inviteRow=memberProfile.screen.rows.single();ck(inviteRow.title=="邀请详情"&&inviteRow.context===memberProfile,"enabled group member profile gets one native invite row")
  invokeProfile("onResume",memberProfile);ck(memberProfile.screen.rows.size==1,"profile lifecycle never duplicates invite row")
  val (openCall,openResult)=invokeProfile("open",memberProfile,inviteRow);ck(openCall.calls==0&&openResult==true,"own invitation row is consumed")
  val profileDialog=AlertDialog.last;ck(profileDialog?.title=="邀请详情"&&"邀请者：a" in profileDialog.message&&"被邀请者：b、c" in profileDialog.message&&"该成员身份：被邀请者" in profileDialog.message,"profile shows exact same-room inviter/invitees and member role")
  val inviterProfile=profile(user="a");invokeProfile("initView",inviterProfile);invokeProfile("open",inviterProfile,inviterProfile.screen.rows.single())
  ck("该成员身份：邀请者" in AlertDialog.last!!.message,"inviter profile is identified as inviter")
  val unrelatedProfile=profile("other@chatroom","b");invokeProfile("initView",unrelatedProfile);invokeProfile("open",unrelatedProfile,unrelatedProfile.screen.rows.single())
  ck("未保存该成员在本群" in AlertDialog.last!!.message,"profile detail is scoped to the current room")
  val invalidProfile=Profile().apply{intent=Intent().putExtra("Contact_User","b")};val (invalidCall,_)=invokeProfile("initView",invalidProfile)
  ck(invalidCall.calls==1&&invalidProfile.screen.rows.isEmpty(),"non-group profile does not get invite entry")
  val nativeProfile=profile();nativeProfile.nativeClick=true;val other=Preference(nativeProfile).apply{H("unrelated")};val (nativeCall,nativeResult)=invokeProfile("open",nativeProfile,other)
  val priorDialog=AlertDialog.last;ck(nativeCall.calls==1&&nativeResult==true&&AlertDialog.last===priorDialog,"unrelated profile preference preserves native click")
  val before=db.calls
 event(4,created=1);event(5,server=0);event(6,type=1);event(7,send=1);event(8,room="friend");event(9,body=good.replace("邀请","移出"));event(10,result=-1)
 ck(db.calls==before,"historical/local/noninvite/failed native inserts ignored")
 val throwing=Call(listOf(i9()),db){throw IllegalStateException("native")};try{observe.intercept(throwing);error("swallowed")}catch(t:IllegalStateException){ck(t.message=="native"&&throwing.calls==1,"native exception unchanged once")}
 val tip=db.inserted.first();ck(tip.field_type==10000&&tip.field_msgSvrId==0L&&tip.field_isSend==0,"local system only")
  val activity=Activity();val row=ViewGroup(activity);val label=TextView(activity);row.addView(label);val outer=ViewGroup(activity).apply{tag=com.tencent.mm.ui.chatting.viewitems.h0().apply{convertView=row}};val holder=p16.s0().apply{itemView=outer};val wrap=nr5.d().apply{d=us5.a()}
 val bind=e.hooks.getValue("blackearstud.invite_details.own_row")
 fun binding(msg:i9=tip){wrap.d.b=msg;label.text=msg.field_content;val c=Call(listOf(holder,wrap,0,0,false,emptyList<Any>()),kr5.g()){null};bind.intercept(c);ck(c.calls==1,"native binder once")}
 binding();val spans=(label.text as Spanned).getSpans(0,label.text.length,ClickableSpan::class.java);ck(spans.size==2,"both wxids clickable")
 spans[0].onClick(label);spans[1].onClick(label);ck(activity.opened.map{it.extras["Contact_User"]}==listOf("a","b"),"explicit correct profiles")
  o61.z1.account="other";spans[0].onClick(label);ck(activity.opened.size==2,"old span rejects account switch");o61.z1.account="me"
  prefs.toggle(false);spans[0].onClick(label);ck(activity.opened.size==2,"disabled span inert")
  val priorInviteDialog=AlertDialog.last;val (disabledProfileClick,_)=invokeProfile("open",memberProfile,inviteRow)
  ck(disabledProfileClick.calls==1&&AlertDialog.last===priorInviteDialog,"disabled profile row falls through to native handler");prefs.toggle(true)
  val forged=i9().apply{field_msgId=999;field_type=10000;field_content=tip.field_content;field_talker=tip.field_talker};binding(forged);ck(label.text !is Spanned,"prefix is not ownership")
 host.disk.fail=true;event(11);ck(db.calls==before,"failed dedup/counter commit inserts nothing");host.disk.fail=false;event(11);ck(db.calls==before+1,"confirmed failed transaction may later retry exactly once")
 db.fail=true;event(12);val failed=db.calls;db.fail=false;event(12);ck(db.calls==failed,"ambiguous local insert never replayed")
 ck(logs.none{"secret-id-name" in it},"sanitized errors")
 val runtime2=InviteDetailsRuntime(Engine(),host,prefs){_,_->};runtime2.install(ClassLoader.getSystemClassLoader());drain(runtime2)
 ck(host.disk.values.keys.any{it.startsWith("s:")}&&host.disk.values.keys.any{it.startsWith("c:")},"bounded dedup and totals persisted")
 event(2,xml("changed","roles"));ck(db.calls==failed,"same server different content cannot increment")
 var plainDuringInsert=false
 db.onInsert=java.util.function.Consumer { inserted -> binding(inserted);plainDuringInsert=label.text !is Spanned }
 event(13);db.onInsert=null
 ck(plainDuringInsert&&label.text is Spanned,"unconfirmed synchronous row plain then pending ID becomes clickable after success")
 val newSpans=(label.text as Spanned).getSpans(0,label.text.length,ClickableSpan::class.java)
 ck(newSpans.size==2,"confirmed pending multi-ID spans")
 prefs.toggle(false);val previous=db.calls;event(14);ck(db.calls==previous,"off new event no insert")
 val restartEngine=Engine();prefs.toggle(true);val restarted=InviteDetailsRuntime(restartEngine,host,prefs){_,_->};restarted.install(ClassLoader.getSystemClassLoader());drain(restarted)
  val newMsg=i9().apply{field_type=10000;field_isSend=0;field_msgSvrId=2;field_createTime=System.currentTimeMillis();field_talker="group@chatroom";field_content=good}
 val replay=Call(listOf(newMsg),db){90L};restartEngine.hooks.getValue("blackearstud.invite_details.insert_observer").intercept(replay);drain(restarted)
 ck(db.calls==previous&&replay.calls==1,"persistent event dedup survives restart")
  val event15=i9().apply{field_type=10000;field_isSend=0;field_msgSvrId=15;field_createTime=System.currentTimeMillis();field_talker="group@chatroom";field_content=good}
 val next=Call(listOf(event15),db){91L};restartEngine.hooks.getValue("blackearstud.invite_details.insert_observer").intercept(next);drain(restarted)
 ck(db.calls==previous+1&&"累计邀请 6 次" in db.inserted.last().field_content,"persistent totals count new events after restart, including ambiguous previous notice")
 println("PASS $checks real InviteDetailsRules/Runtime JVM assertions (Android/API/host substitutes)")
}''')
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
actual=[root/'app/src/main/java/com/luckycry/blackearstud/core/InviteDetailsRules.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/InviteDetailsRuntime.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/RuntimeDiagnostics.kt']
cmd=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
runtime=':'.join([str(classes),stdlib,annotations]);subprocess.run(cmd+['-classpath',runtime,'-d',str(classes)]+list(map(str,actual))+[str(test)],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.InviteTestKt'],check=True)
real=work/'real';real.mkdir();sdk=Path(os.environ.get('ANDROID_HOME','/root/workspace/blackearstud-build-env/android-sdk'))/'platforms/android-37.0/android.jar'
apis=list((a.cache.parents[1]/'9.7.1/transforms').glob('*/transformed/api-102.0.0-api.jar'));assert len(apis)==1,apis;api=apis[0]
subprocess.run(cmd+['-classpath',':'.join([str(sdk),str(api),stdlib,annotations]),'-d',str(real)]+list(map(str,actual)),check=True)
print('PASS real API102/SDK compilation; NOT Android insertion, rendering, storage, or invitation-server verification')
