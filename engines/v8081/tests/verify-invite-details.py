#!/usr/bin/env python3
"""Real invitation source JVM tests; reuses only host ABI fixture data, no Gradle/phone."""
from pathlib import Path
import argparse,ast,subprocess,tempfile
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
stubs['android/content/Intent.java']=stubs['android/content/Intent.java'].replace('public class Intent{','public class Intent{public Intent(){target=null;}public String getStringExtra(String k){return extras.get(k);}')
stubs['android/app/Activity.java']=stubs['android/app/Activity.java'].replace('public class Activity extends android.content.Context{','public class Activity extends android.content.Context{public android.content.Intent intent=new android.content.Intent();')
stubs['android/os/Handler.java']='''package android.os;public class Handler{
 public Handler(Looper l){} private static final java.util.Queue<Runnable> queue=new java.util.concurrent.ConcurrentLinkedQueue<>();
 public boolean post(Runnable r){queue.add(r);return true;}
 public static void dispatch(){Runnable r;while((r=queue.poll())!=null)r.run();}
}'''
stubs['android/util/DisplayMetrics.java']='package android.util;public class DisplayMetrics{public float density=2.5f;}'
stubs['android/content/res/Resources.java']='package android.content.res;public class Resources{public android.util.DisplayMetrics getDisplayMetrics(){return new android.util.DisplayMetrics();}}'
stubs['android/content/res/ColorStateList.java']='package android.content.res;public class ColorStateList{public int getDefaultColor(){return 0xff576b95;}}'
stubs['android/content/Context.java']=stubs['android/content/Context.java'].replace('public class Context{','public class Context{public android.content.res.Resources getResources(){return new android.content.res.Resources();}')
stubs['android/app/Activity.java']=stubs['android/app/Activity.java'].replace('opened.add(i);','if(failOpen)throw new IllegalStateException("PRIVATE_OPEN");opened.add(i);').replace('boolean finishing','boolean failOpen,finishing')
stubs['android/view/Gravity.java']='package android.view;public class Gravity{public static final int CENTER_VERTICAL=16;}'
stubs['android/view/View.java']=stubs['android/view/View.java'].replace('public Object tag;', '''public Object tag;
 public interface OnClickListener{void onClick(View v);}private OnClickListener listener;
 public void setOnClickListener(OnClickListener l){listener=l;}public boolean performClick(){if(listener==null)return false;listener.onClick(this);return true;}
 boolean focusable;public boolean isFocusable(){return focusable;}public void setFocusable(boolean v){focusable=v;}
 public void setPadding(int l,int t,int r,int b){}''')
stubs['android/view/ViewGroup.java']=stubs['android/view/ViewGroup.java'].replace('public void addView(View v)', '''public static class LayoutParams{public static final int WRAP_CONTENT=-2;}
 public void addView(View v, LayoutParams p){addView(v);}public void addView(View v)''')
stubs['android/widget/LinearLayout.java']='''package android.widget;public class LinearLayout extends android.view.ViewGroup{
 public static final int HORIZONTAL=0;public LinearLayout(android.content.Context c){super(c);}
 public int getOrientation(){return 0;}public void setOrientation(int v){}public int getGravity(){return 0;}public void setGravity(int v){}
 public static class LayoutParams extends android.view.ViewGroup.LayoutParams{public LayoutParams(int w,int h){}public LayoutParams(int w,int h,float weight){}}
}'''
stubs['android/widget/TextView.java']=stubs['android/widget/TextView.java'].replace('public enum BufferType', '''public void setTextSize(float sz){}public void setLineSpacing(float a,float b){}
 public android.content.res.ColorStateList getLinkTextColors(){return new android.content.res.ColorStateList();}public enum BufferType''')
stubs['android/text/style/ForegroundColorSpan.java']='package android.text.style; public class ForegroundColorSpan{public ForegroundColorSpan(int c){}}'
stubs['android/text/style/RelativeSizeSpan.java']='package android.text.style; public class RelativeSizeSpan{public RelativeSizeSpan(float f){}}'
stubs['android/app/AlertDialog.java']='''package android.app; public class AlertDialog {
 public static AlertDialog last;public static int shown;public final String title,message,button;public final android.view.View view;private boolean showing=true;
 private AlertDialog(Builder b){title=b.title;message=b.message;button=b.button;view=b.view;}
 public boolean isShowing(){return showing;}public void dismiss(){showing=false;}
 public static class Builder{String title="",message="",button="";android.view.View view;final android.content.Context context;
 public Builder(android.content.Context c){context=c;}public android.content.Context getContext(){return context;}
 public Builder setTitle(CharSequence v){title=v.toString();return this;}public Builder setMessage(CharSequence v){message=v.toString();return this;}
 public Builder setView(android.view.View v){view=v;return this;}public Builder setPositiveButton(CharSequence s,Object l){button=s.toString();return this;}
 public AlertDialog show(){last=new AlertDialog(this);shown++;return last;}}
}'''
stubs['android/database/Cursor.java']='package android.database; public interface Cursor extends java.io.Closeable{boolean moveToFirst();int getColumnIndexOrThrow(String c);byte[] getBlob(int i);String getString(int i);void close();}'
stubs['com/tencent/mm/ui/base/preference/Preference.java']='''package com.tencent.mm.ui.base.preference; public class Preference{public String q;public CharSequence title,summary;public final android.content.Context context;public Preference(android.content.Context c){context=c;}public void H(String v){q=v;}public void R(CharSequence v){title=v;}public void N(CharSequence v){summary=v;}}'''
stubs['com/tencent/mm/ui/base/preference/q.java']='package com.tencent.mm.ui.base.preference; public interface q{}'
stubs['com/tencent/mm/ui/base/preference/g0.java']='''package com.tencent.mm.ui.base.preference; public class g0 implements q{public final java.util.List<Preference> rows=new java.util.ArrayList<>();public int refreshes;public Preference h(String k){for(Preference p:rows)if(k.equals(p.q))return p;return null;}public void d(Preference p,int i){rows.add(i,p);}public int getCount(){return rows.size();}public void notifyDataSetChanged(){refreshes++;}}'''
stubs['com/tencent/mm/plugin/profile/ui/ContactInfoUI.java']='''package com.tencent.mm.plugin.profile.ui; public class ContactInfoUI extends android.app.Activity{public final com.tencent.mm.ui.base.preference.g0 screen=new com.tencent.mm.ui.base.preference.g0();public int initCalls,resumeCalls,clickCalls;public boolean failScreen;public void initView(){initCalls++;}public void onResume(){resumeCalls++;}public com.tencent.mm.ui.base.preference.q getPreferenceScreen(){if(failScreen)throw new IllegalStateException("PRIVATE_PROFILE");return screen;}public boolean onPreferenceTreeClick(com.tencent.mm.ui.base.preference.q s,com.tencent.mm.ui.base.preference.Preference p){clickCalls++;return false;}}'''
stubs['com/tencent/mm/ui/base/preference/Preference.java']=stubs['com/tencent/mm/ui/base/preference/Preference.java'].replace('void H(', 'void E(').replace('void R(', 'void P(').replace('void N(', 'void L(')
for n,s in stubs.items():put(n,s)
subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
test_source=r'''package com.luckycry.blackearstud.xposed
import com.luckycry.blackearstud.core.InviteDetailsRules as R
import io.github.libxposed.api.XposedInterface as X
import android.app.*
import android.content.*
import android.view.*
import android.widget.*
import android.text.Spanned
import android.text.style.ClickableSpan
import com.tencent.mm.storage.*
import com.tencent.mm.ui.base.preference.Preference
import java.lang.reflect.Executable
import java.util.concurrent.ThreadPoolExecutor
private var checks=0
private fun ck(v:Boolean,label:String){check(v){"case $checks $label"};checks++}
private class Engine:X {val hooks=linkedMapOf<String,X.Hooker>();override fun hook(e:Executable):X.HookBuilder=object:X.HookBuilder{var id="";override fun setId(s:String):X.HookBuilder{id=s;return this};override fun intercept(h:X.Hooker):X.HookHandle{hooks[id]=h;return object:X.HookHandle{override fun unhook(){hooks.remove(id)}}}}}
private class Call(val arguments:List<Any?>,val owner:Any?,val action:()->Any?):X.Chain{var calls=0;override fun getArgs()=arguments;override fun getThisObject()=owner;override fun proceed():Any?{calls++;return action()};override fun proceed(a:Array<Any?>)=proceed()}
private fun xml(a:String="a",b:String="b",extra:String="")="""<sysmsg type="sysmsgtemplate"><sysmsgtemplate><content_template type="tmpl_type_chatroom_sys"><template>${'$'}inviter${'$'}邀请${'$'}names${'$'}加入了群聊</template><link_list><link name="names" type="link_profile"><memberlist><member><username>$b</username><nickname>Display not ID</nickname></member>$extra</memberlist></link><link name="inviter" type="link_profile"><memberlist><member><username>$a</username><nickname>Other display</nickname></member></memberlist></link></link_list></content_template></sysmsgtemplate></sysmsg>"""
private fun varint(value:Int):ByteArray{var v=value;val out=java.io.ByteArrayOutputStream();while(v and -128!=0){out.write((v and 127) or 128);v=v ushr 7};out.write(v);return out.toByteArray()}
private fun join(vararg parts:ByteArray)=parts.fold(java.io.ByteArrayOutputStream()){out,part->out.write(part);out}.toByteArray()
private fun bytesField(field:Int,value:ByteArray)=join(varint((field shl 3) or 2),varint(value.size),value)
private fun textField(field:Int,value:String)=bytesField(field,value.toByteArray(Charsets.UTF_8))
private fun drain(r:InviteDetailsRuntime){val f=r.javaClass.getDeclaredField("worker").apply{isAccessible=true};(f.get(r) as ThreadPoolExecutor).submit{}.get();android.os.Handler.dispatch()}
fun main(){
  val good=xml();val parsed=R.parse(good);ck(parsed?.inviter=="a"&&parsed.invitees==listOf("b"),"link name roles not link order")
  val wrapped=good.replace("${'$'}inviter${'$'}邀请${'$'}names${'$'}加入了群聊","${'$'}{${'$'}inviter${'$'}}邀请${'$'}{${'$'}names${'$'}}加入了群聊")
  ck(R.parse(wrapped)?.invitees==listOf("b"),"wrapped WeChat template variables")
  val ampersand=R.parseDetailed(good.replace("Display not ID","Display & Name"))
  ck(ampersand.invite?.invitees==listOf("b")&&ampersand.repaired,"bare ampersand in display-only XML text is safely normalized")
  val control=R.parseDetailed(good.replace("Display not ID","Display\u0001Name"))
  ck(control.invite?.invitees==listOf("b")&&control.repaired,"XML 1.0 control character in display-only text is safely normalized")
  ck(R.parse(xml(extra="<member><username>c</username><nickname>Third</nickname></member>"))?.invitees==listOf("b","c"),"multiple invitees")
 ck(R.parse(good.replace("<username>b</username>","<nickname>b</nickname>"))==null,"nickname never used as username")
 for(bad in listOf("",good.replace("邀请","移出了"),good.replace("邀请","通过二维码邀请"),good.replace("sysmsgtemplate\"","other\""),good.replace("link_profile","link_url"),xml("a","a"),xml("a","bad id"),good.replace("加入了群聊","加入了群聊，随后移出"),"<!DOCTYPE x [<!ENTITY t SYSTEM 'file:///etc/passwd'>]>"+good,good.replace("<username>b</username>","<username>&xx;</username>"),"x".repeat(65537))) ck(R.parse(bad)==null,"strict reject")
 for(quoted in listOf("“${'$'}inviter${'$'}”邀请“${'$'}names${'$'}”加入了群聊", "&quot;${'$'}inviter${'$'}&quot;邀请&quot;${'$'}names${'$'}&quot;加入群聊。"))ck(R.parse(good.replace("${'$'}inviter${'$'}邀请${'$'}names${'$'}加入了群聊",quoted))?.inviter=="a","explicit quoted variable grammar")
 val multi=xml(extra="<member><username>b</username></member>");ck(R.parse(multi)==null,"duplicate members rejected")
  for(v in listOf("a","wxid_123","test-name@openim"))ck(R.id(v),"valid native ID")
  for(v in listOf("","你","A B","<evil>","a|b","a,b","\n"))ck(!R.id(v),"non ID rejected")
  val alice=join(textField(1,"a"),textField(2,"Alice profile"),textField(4,"a"));val bob=join(textField(1,"b"),textField(2,"Bob group"),textField(4,"a"))
  val roomdata=join(bytesField(1,alice),bytesField(1,bob),varint(24),varint(7))
  val roomMembers=R.roomMembers(roomdata);ck(roomMembers?.singleOrNull{it.wxId=="b"}?.let{it.displayName=="Bob group"&&it.inviterWxId=="a"}==true,"current group roomdata yields member inviter independently from display name")
  ck(roomMembers?.singleOrNull{it.wxId=="a"}?.inviterWxId=="a","self-join marker is preserved")
  ck(R.roomMembers(join(bytesField(1,join(textField(1,"c"),textField(2,"No inviter")))))?.single()?.inviterWxId=="","missing inviter remains explicitly empty")
  ck(R.roomMembers(roomdata.copyOf(roomdata.size-1))==null&&R.roomMembers(ByteArray(2_000_001))==null,"truncated and oversized roomdata rejected")
  ck(R.roomMembers(join(bytesField(1,bob),bytesField(1,bob)))==null,"duplicate member rows are rejected as ambiguous")
  val e=Engine();val host=Application();val prefs=MemoryPrefs();val logs=mutableListOf<String>();val lookupArgs=mutableListOf<Pair<String,String>>();val runtime=InviteDetailsRuntime(e,host,prefs,{room,id->lookupArgs+=room to id;when(id){"b"->R.RoomMember("b","Bob group","a","Alice contact","Alice group");"c"->R.RoomMember("c","Carol group","")
       "self"->R.RoomMember(id,"",id);"invalid"->R.RoomMember(id,"","bad@chatroom");"error"->error("test")
       "mismatch"->R.RoomMember("someone","","u");"alias"->R.RoomMember(id,"","wxid_user","wxid_user","群里小王")
       "same"->R.RoomMember(id,"","wxid_user","小王","小王");"raw"->R.RoomMember(id,"","wxid_user");else->null}}){s,t->logs+=s+":"+t?.message};runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader());drain(runtime)
  ck(e.hooks.size==5,"idempotent observer/row and profile-entry hooks")
 val observe=e.hooks.getValue("blackearstud.invite_details.insert_observer");val db=zp0.j1.service.db
 fun event(id:Long,body:String=good,created:Long=System.currentTimeMillis(),server:Long=id,type:Int=10000,send:Int=0,room:String="group@chatroom",result:Long=50):Call{
   val msg=f9().apply{field_msgId=50;field_msgSvrId=server;field_createTime=created;field_type=type;field_isSend=send;field_talker=room;field_content=body}
   val c=Call(listOf(msg),db){result};ck(observe.intercept(c)==result&&c.calls==1,"native insert once unchanged");drain(runtime);return c
  }
  val memberProfile=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User","b").putExtra("Contact_ChatRoomId","group@chatroom")}
  fun profileCall(id:String,p:com.tencent.mm.plugin.profile.ui.ContactInfoUI=memberProfile,args:List<Any?> = emptyList(),action:()->Any?={null}):Call{val c=Call(args,p,action);e.hooks.getValue(id).intercept(c);return c}
  event(1);ck(db.calls==0,"default off no local insert")
  profileCall("blackearstud.invite_details.profile.onResume",action={memberProfile.onResume();null})
  ck(memberProfile.screen.rows.isEmpty(),"profile row stays absent while feature disabled")
  prefs.toggle(true);event(2);ck(db.calls==1&&"累计邀请 1 次" in db.inserted.last().field_content,"new invitation event counts once")
  profileCall("blackearstud.invite_details.profile.initView",action={memberProfile.initView();null})
  profileCall("blackearstud.invite_details.profile.onResume",action={memberProfile.onResume();null})
   ck(memberProfile.screen.rows.size==2&&memberProfile.screen.rows.first().title=="查看进群邀请者"&&memberProfile.screen.rows.first().summary=="查询当前群资料记录的邀请者"&&memberProfile.screen.rows.last().title=="本机邀请通知"&&"1 条" in memberProfile.screen.rows.last().summary.toString(),"profile separates inviter dialog from local observed notices")
   val inviteRow=memberProfile.screen.rows.first()
   fun openInviter(p:com.tencent.mm.plugin.profile.ui.ContactInfoUI=memberProfile):AlertDialog {
       val r=p.screen.rows.first();val click=Call(listOf(p.screen,r),p){p.onPreferenceTreeClick(p.screen,r)}
       val count=AlertDialog.shown
       ck(e.hooks.getValue("blackearstud.invite_details.profile.open").intercept(click)==true&&click.calls==0&&AlertDialog.shown==count+1,"inviter row opens exactly one dialog")
       return checkNotNull(AlertDialog.last)
   }
   fun AlertDialog.row()=view as LinearLayout
   fun AlertDialog.content()=(row().getChildAt(0) as TextView).text
   fun AlertDialog.action()=(row().getChildAt(1) as TextView).text.toString()
   val dialog=openInviter()
   ck(dialog.title=="进群邀请者"&&dialog.button=="关闭"&&dialog.content()=="正在查询邀请者…"&&!dialog.row().performClick(),"loading state cannot open a profile")
   drain(runtime)
   ck(dialog===AlertDialog.last&&dialog.isShowing&&dialog.content().toString()=="Alice contact\n群昵称：Alice group"&&lookupArgs.lastOrNull()==("group@chatroom" to "b"),"same compact dialog displays only the inviter and distinct group alias")
   val styled=dialog.content() as Spanned;val color=styled.getSpans(0,styled.length,android.text.style.ForegroundColorSpan::class.java).single()
   ck(styled.getSpanStart(color)==0&&styled.getSpanEnd(color)=="Alice contact".length&&dialog.action().contains("查看资料")&&dialog.row().isFocusable,"nickname highlighted; entire action is focusable")
   memberProfile.failOpen=true;dialog.row().performClick();memberProfile.failOpen=false
   ck(dialog.isShowing&&dialog.action().contains("重试")&&memberProfile.opened.isEmpty()&&logs.none{"PRIVATE_OPEN" in it},"launch failure is retryable and does not leak a name")
   ck(dialog.row().performClick()&&!dialog.isShowing,"nickname row dismisses after successful launch")
   val opened=memberProfile.opened.single()
   ck(opened.target==com.tencent.mm.plugin.profile.ui.ContactInfoUI::class.java&&opened.extras==mapOf("Contact_User" to "a","Contact_ChatRoomId" to "group@chatroom"),"use actual inviter ID, not nickname or invitee, and preserve group")
   dialog.row().performClick();ck(memberProfile.opened.size==1,"no double launch after dismiss")
   val abandoned=openInviter();abandoned.dismiss();drain(runtime)
   ck(!abandoned.isShowing&&!abandoned.row().performClick()&&abandoned.content()=="正在查询邀请者…","late completion never restores a dismissed result")
   val wrongMember=openInviter();memberProfile.intent.putExtra("Contact_User","c");drain(runtime)
   ck(!wrongMember.isShowing&&!wrongMember.row().performClick(),"member changed before callback discards the result")
   memberProfile.intent.putExtra("Contact_User","b")
   val oldRoom=openInviter();drain(runtime);memberProfile.intent.putExtra("Contact_ChatRoomId","other@chatroom");oldRoom.row().performClick()
   ck(!oldRoom.isShowing&&memberProfile.opened.size==1,"stale room cannot navigate")
   memberProfile.intent.putExtra("Contact_ChatRoomId","group@chatroom")
   val oldAccount=openInviter();drain(runtime);w41.z1.account="other";oldAccount.row().performClick();w41.z1.account="me"
   ck(!oldAccount.isShowing&&memberProfile.opened.size==1,"stale account cannot navigate")
   val destroyed=openInviter();drain(runtime);memberProfile.destroyed=true;destroyed.row().performClick();memberProfile.destroyed=false;destroyed.dismiss()
   ck(memberProfile.opened.size==1,"destroyed profile cannot launch a new one")
   val oldToggle=openInviter();drain(runtime);prefs.toggle(false);prefs.toggle(true);oldToggle.row().performClick()
   ck(!oldToggle.isShowing&&memberProfile.opened.size==1,"feature reset invalidates prior result")
   fun lookup(id:String):AlertDialog {
       val p=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User",id).putExtra("Contact_ChatRoomId","group@chatroom")}
       profileCall("blackearstud.invite_details.profile.onResume",p,action={p.onResume();null})
       return openInviter(p).also{drain(runtime)}
   }
   for(id in listOf("self","invalid","missing","error","mismatch")) {
       val d=lookup(id);ck(d.content().isNotEmpty()&&!d.row().performClick()&&d.row().childCount==1,"$id produces a short non-clickable result");d.dismiss()
   }
   val aliasOnly=lookup("alias");ck(aliasOnly.content().toString()=="群里小王"&&aliasOnly.row().performClick(),"prefer group nickname over raw ID");aliasOnly.dismiss()
   val duplicate=lookup("same");ck(duplicate.content().toString()=="小王","matching names shown once");duplicate.dismiss()
   val idOnly=lookup("raw");ck(idOnly.content().toString()=="wxid_user"&&idOnly.row().performClick(),"valid ID remains clickable if names unavailable")
   val historyRow=memberProfile.screen.rows.last();val historyClick=Call(listOf(memberProfile.screen,historyRow),memberProfile){memberProfile.onPreferenceTreeClick(memberProfile.screen,historyRow)}
   ck(e.hooks.getValue("blackearstud.invite_details.profile.open").intercept(historyClick)==true&&android.app.AlertDialog.last?.title=="本机邀请通知"&&android.app.AlertDialog.last?.message?.contains("本机累计邀请：1 次")==true&&"暂无该成员" !in android.app.AlertDialog.last?.message.orEmpty(),"local history remains separately available without an incorrect preamble")
  val noInviterProfile=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User","c").putExtra("Contact_ChatRoomId","group@chatroom")};profileCall("blackearstud.invite_details.profile.onResume",noInviterProfile,action={noInviterProfile.onResume();null})
  val noInviterRow=noInviterProfile.screen.rows.single();val noInviterClick=Call(listOf(noInviterProfile.screen,noInviterRow),noInviterProfile){noInviterProfile.onPreferenceTreeClick(noInviterProfile.screen,noInviterRow)}
  ck(e.hooks.getValue("blackearstud.invite_details.profile.open").intercept(noInviterClick)==true,"member profile still opens without local invite history");drain(runtime)
   val empty=checkNotNull(AlertDialog.last);ck(empty.content()=="当前群资料未记录邀请者。"&&!empty.row().performClick(),"empty inviter has no stale action")
  memberProfile.failScreen=true;val failedClick=Call(listOf(memberProfile.screen,inviteRow),memberProfile){memberProfile.onPreferenceTreeClick(memberProfile.screen,inviteRow)}
  ck(e.hooks.getValue("blackearstud.invite_details.profile.open").intercept(failedClick)==false&&failedClick.calls==1,"profile reflection failure falls through to native click exactly once");memberProfile.failScreen=false
   ck(memberProfile.screen.rows.size==2,"init/resume do not duplicate profile rows")
  val otherProfile=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User","b").putExtra("Contact_ChatRoomId","other@chatroom")}
  profileCall("blackearstud.invite_details.profile.onResume",otherProfile,action={otherProfile.onResume();null})
   ck(otherProfile.screen.rows.size==1&&otherProfile.screen.rows.single().title=="查看进群邀请者","profile records are scoped to the current room")
  val noRoom=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User","b")}
  profileCall("blackearstud.invite_details.profile.onResume",noRoom,action={noRoom.onResume();null})
  ck(noRoom.screen.rows.isEmpty(),"ordinary contact without group context receives no invite row")
  o61.z1.account="other"
  val switched=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User","b").putExtra("Contact_ChatRoomId","group@chatroom")}
  profileCall("blackearstud.invite_details.profile.onResume",switched,action={switched.onResume();null})
   ck(switched.screen.rows.size==1&&switched.screen.rows.single().title=="查看进群邀请者","profile data is isolated by WeChat account")
  o61.z1.account="me"
  val foreign=Preference(memberProfile).apply{E("foreign.preference")};val foreignClick=Call(listOf(memberProfile.screen,foreign),memberProfile){memberProfile.onPreferenceTreeClick(memberProfile.screen,foreign)}
  ck(e.hooks.getValue("blackearstud.invite_details.profile.open").intercept(foreignClick)==false&&foreignClick.calls==1,"foreign preferences retain native click behavior")
  val waitingHost=Application().apply{disk.readEntered=java.util.concurrent.CountDownLatch(1);disk.allowRead=java.util.concurrent.CountDownLatch(1)}
  val waitingPrefs=MemoryPrefs().apply{toggle(true)};val waitingEngine=Engine();val waitingRuntime=InviteDetailsRuntime(waitingEngine,waitingHost,waitingPrefs){s,t->logs+=s}
  waitingRuntime.install(ClassLoader.getSystemClassLoader());ck(waitingHost.disk.readEntered!!.await(2,java.util.concurrent.TimeUnit.SECONDS),"controlled metadata load begins")
  val waitingProfile=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User","b").putExtra("Contact_ChatRoomId","group@chatroom")}
  val waitingCall=Call(emptyList(),waitingProfile){waitingProfile.onResume();null};waitingEngine.hooks.getValue("blackearstud.invite_details.profile.onResume").intercept(waitingCall)
   ck(waitingProfile.screen.rows.single().summary=="查询当前群资料记录的邀请者","profile inviter row is independent of local metadata loading")
  waitingHost.disk.allowRead!!.countDown();drain(waitingRuntime)
   ck(waitingProfile.screen.rows.size==1,"metadata completion does not add a false local-history row")
 event(2);ck(db.calls==1,"server event dedup")
 event(3,xml(extra="<member><username>c</username></member>"));ck(db.calls==2&&"累计邀请 2 次" in db.inserted.last().field_content,"a second batch invitation increments once, not by invitee count")
 val before=db.calls
 event(4,created=1);event(5,server=0);event(6,type=1);event(7,send=1);event(8,room="friend");event(9,body=good.replace("邀请","移出"));event(10,result=-1)
 ck(db.calls==before,"historical/local/noninvite/failed native inserts ignored")
 val throwing=Call(listOf(f9()),db){throw IllegalStateException("native")};try{observe.intercept(throwing);error("swallowed")}catch(t:IllegalStateException){ck(t.message=="native"&&throwing.calls==1,"native exception unchanged once")}
 val tip=db.inserted.first();ck(tip.field_type==10000&&tip.field_msgSvrId==0L&&tip.field_isSend==0,"local system only")
 val activity=Activity();val row=ViewGroup(activity);val label=TextView(activity);row.addView(label);val outer=ViewGroup(activity).apply{tag=com.tencent.mm.ui.chatting.viewitems.h0().apply{convertView=row}};val holder=qw5.s0().apply{itemView=outer};val wrap=qm5.d().apply{d=xn5.a()}
 val bind=e.hooks.getValue("blackearstud.invite_details.own_row")
  fun binding(msg:f9=tip){wrap.d.b=msg;label.text=msg.field_content;val c=Call(listOf(holder,wrap,0,0,false,emptyList<Any>()),nm5.g()){null};bind.intercept(c);ck(c.calls==1,"native binder once")}
  val incoming=f9().apply{field_type=10000;field_isSend=0;field_msgSvrId=31;field_createTime=System.currentTimeMillis();field_talker="group@chatroom";field_content=good}
  binding(incoming);ck(RuntimeDiagnostics.count("invite_details.visible_system_row_bound")==1&&RuntimeDiagnostics.count("invite_details.visible_template_parsed")==1,"visible incoming row template diagnostics")
  binding();val spans=(label.text as Spanned).getSpans(0,label.text.length,ClickableSpan::class.java);ck(spans.size==2,"both wxids clickable")
 spans[0].onClick(label);spans[1].onClick(label);ck(activity.opened.map{it.extras["Contact_User"]}==listOf("a","b"),"explicit correct profiles")
 w41.z1.account="other";spans[0].onClick(label);ck(activity.opened.size==2,"old span rejects account switch");w41.z1.account="me"
 prefs.toggle(false);spans[0].onClick(label);ck(activity.opened.size==2,"disabled span inert");prefs.toggle(true)
 val forged=f9().apply{field_msgId=999;field_type=10000;field_content=tip.field_content;field_talker=tip.field_talker};binding(forged);ck(label.text !is Spanned,"prefix is not ownership")
 host.disk.fail=true;event(11);ck(db.calls==before,"failed dedup/counter commit inserts nothing");host.disk.fail=false;event(11);ck(db.calls==before+1,"confirmed failed transaction may later retry exactly once")
 db.fail=true;event(12);val failed=db.calls;db.fail=false;event(12);ck(db.calls==failed,"ambiguous local insert never replayed")
  ck(logs.none{"secret-id-name" in it},"sanitized errors")
  ck(R.parseDetailed("<sysmsg").failure=="xml_sax","malformed XML failure stage")
  ck(R.parseDetailed("<!DOCTYPE x><sysmsg/>").failure=="xml_blocked","blocked declaration stage")
  ck(R.parseDetailed("x".repeat(65537)).failure=="xml_size","XML size failure stage")
  ck(R.parseDetailed(good.replace("加入了群聊","离开了群聊")).failure=="sentence","sentence failure stage")
  ck(R.parseDetailed(good.replace("link_list","links_bad")).failure=="links","link container failure stage")
  ck(R.parseDetailed(good.replace("content_template","content_bad")).failure=="structure","structure failure stage")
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
 val newMsg=f9().apply{field_type=10000;field_isSend=0;field_msgSvrId=2;field_createTime=System.currentTimeMillis();field_talker="group@chatroom";field_content=good}
 val replay=Call(listOf(newMsg),db){90L};restartEngine.hooks.getValue("blackearstud.invite_details.insert_observer").intercept(replay);drain(restarted)
 ck(db.calls==previous&&replay.calls==1,"persistent event dedup survives restart")
 val event15=f9().apply{field_type=10000;field_isSend=0;field_msgSvrId=15;field_createTime=System.currentTimeMillis();field_talker="group@chatroom";field_content=good}
  val next=Call(listOf(event15),db){91L};restartEngine.hooks.getValue("blackearstud.invite_details.insert_observer").intercept(next);drain(restarted)
  ck(db.calls==previous+1&&"累计邀请 6 次" in db.inserted.last().field_content,"persistent totals count new events after restart, including ambiguous previous notice")
  val afterRestart=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{intent.putExtra("Contact_User","b").putExtra("Contact_ChatRoomId","group@chatroom")}
  val reopened=Call(emptyList(),afterRestart){afterRestart.onResume();null};restartEngine.hooks.getValue("blackearstud.invite_details.profile.onResume").intercept(reopened)
   ck(afterRestart.screen.rows.size==2&&afterRestart.screen.rows.last().summary.toString().contains("条邀请通知"),"profile exposes persisted local history separately after restart")
   val persistedHistory=afterRestart.screen.rows.last();val persistedClick=Call(listOf(afterRestart.screen,persistedHistory),afterRestart){afterRestart.onPreferenceTreeClick(afterRestart.screen,persistedHistory)}
   restartEngine.hooks.getValue("blackearstud.invite_details.profile.open").intercept(persistedClick)
   ck(android.app.AlertDialog.last?.message?.contains("本机累计邀请：6 次")==true,"local history details preserve persisted invitation total")
 println("PASS $checks real InviteDetailsRules/Runtime JVM assertions (Android/API/host substitutes)")
 }'''
if root.name == 'v8081':
 for old,new in (('zp0.j1.service.db','jr0.i1.service.db'),('f9','i9'),('qw5.s0','p16.s0'),
                 ('qm5.d','nr5.d'),('xn5.a','us5.a'),('nm5.g','kr5.g'),('w41.z1','o61.z1'),('H("foreign.preference")','E("foreign.preference")')):
  test_source=test_source.replace(old,new)
test=put('InviteTest.kt',test_source)
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
actual=[root/'app/src/main/java/com/luckycry/blackearstud/core/InviteDetailsRules.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/InviteDetailsRuntime.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/RuntimeDiagnostics.kt']
cmd=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
runtime=':'.join([str(classes),stdlib,annotations]);subprocess.run(cmd+['-classpath',runtime,'-d',str(classes)]+list(map(str,actual))+[str(test)],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.InviteTestKt'],check=True)
real=work/'real';real.mkdir();sdk='/root/workspace/blackearstud-build-env/android-sdk/platforms/android-37.0/android.jar';api_candidates=list(Path('/root/workspace/blackearstud-build-env/gradle-user-home/caches/9.7.1/transforms').glob('*/transformed/api-102.0.0-api.jar'));assert len(api_candidates)==1,api_candidates;api=str(api_candidates[0])
subprocess.run(cmd+['-classpath',':'.join([sdk,api,stdlib,annotations]),'-d',str(real)]+list(map(str,actual)),check=True)
print('PASS real API102/SDK compilation; NOT Android insertion, rendering, storage, or invitation-server verification')
