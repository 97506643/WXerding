#!/usr/bin/env python3
"""Compile actual group monitor/rules with JVM host substitutes; no Gradle/phone/network."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',required=True,type=Path);a=p.parse_args()
root=Path(__file__).resolve().parents[1]
work=Path(tempfile.mkdtemp(prefix='blackearstud-group-monitor-'));src=work/'src';classes=work/'classes';classes.mkdir()
def put(n,s):
 f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);return f
def jar(g,n,v):
 found=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(found)==1,(n,found);return str(found[0])
stubs={
'android/os/Looper.java':'package android.os;public class Looper{public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java':'package android.os;public class Handler{public Handler(Looper l){}public boolean post(Runnable r){r.run();return true;}}',
'android/content/SharedPreferences.java':'''package android.content;import java.util.*;public interface SharedPreferences{boolean getBoolean(String k,boolean d);Map<String,?> getAll();Editor edit();void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}interface Editor{Editor clear();Editor putString(String k,String v);boolean commit();}}''',
'android/content/MemoryPrefs.java':'''package android.content;import java.util.*;public class MemoryPrefs implements SharedPreferences{public boolean enabled,fail;public java.util.concurrent.CountDownLatch readEntered,allowRead;public Map<String,Object> values=new HashMap<>();public List<OnSharedPreferenceChangeListener> listeners=new ArrayList<>();public void toggle(boolean v){enabled=v;for(OnSharedPreferenceChangeListener l:listeners)l.onSharedPreferenceChanged(this,"group_member_monitor_enabled");}public boolean getBoolean(String k,boolean d){return enabled;}public Map<String,?> getAll(){if(readEntered!=null)readEntered.countDown();if(allowRead!=null)try{if(!allowRead.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("fixture-read-timeout");}catch(InterruptedException e){throw new RuntimeException(e);}return new HashMap<>(values);}public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){listeners.add(l);}public Editor edit(){return new Editor(){Map<String,Object> next=new HashMap<>();public Editor clear(){next.clear();return this;}public Editor putString(String k,String v){next.put(k,v);return this;}public boolean commit(){if(fail)return false;values=next;return true;}};}}''',
'android/content/Context.java':'''package android.content;public class Context{public static final int MODE_PRIVATE=0;public final MemoryPrefs disk=new MemoryPrefs();public SharedPreferences getSharedPreferences(String k,int m){return disk;}}''',
'android/content/ContextWrapper.java':'''package android.content;public class ContextWrapper extends Context{public Context base;public ContextWrapper(Context c){base=c;}public Context getBaseContext(){return base;}}''',
'android/app/Application.java':'package android.app;public class Application extends android.content.Context{}',
'android/app/Activity.java':'''package android.app;public class Activity extends android.content.Context{public java.util.List<android.content.Intent> opened=new java.util.ArrayList<>();public boolean finishing,destroyed,focused=true;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public boolean hasWindowFocus(){return focused;}public void startActivity(android.content.Intent i){opened.add(i);}}''',
'android/content/Intent.java':'''package android.content;public class Intent{public final Class<?> target;public java.util.Map<String,String> extras=new java.util.HashMap<>();public Intent(Context c,Class<?> t){target=t;}public Intent putExtra(String k,String v){extras.put(k,v);return this;}}''',
'android/view/View.java':'''package android.view;public class View{public Object tag;public boolean attached=true,shown=true,enabled=true;public Object token=new Object();public final ViewTreeObserver observer=new ViewTreeObserver();public final android.content.Context context;public View(android.content.Context c){context=c;}public android.content.Context getContext(){return context;}public Object getTag(){return tag;}public void setTag(Object v){tag=v;}public boolean isAttachedToWindow(){return attached;}public boolean isShown(){return shown;}public boolean isEnabled(){return enabled;}public Object getWindowToken(){return token;}public ViewTreeObserver getViewTreeObserver(){return observer;}}''',
'android/view/ViewTreeObserver.java':'''package android.view;import java.util.*;public class ViewTreeObserver{public boolean isAlive(){return true;}public final List<OnPreDrawListener> listeners=new ArrayList<>();public interface OnPreDrawListener{boolean onPreDraw();}public void addOnPreDrawListener(OnPreDrawListener l){listeners.add(l);}public void removeOnPreDrawListener(OnPreDrawListener l){listeners.remove(l);}public void draw(){for(OnPreDrawListener l:new ArrayList<>(listeners))if(!l.onPreDraw())throw new AssertionError();}}''',
'android/view/ViewGroup.java':'''package android.view;public class ViewGroup extends View{public java.util.List<View> children=new java.util.ArrayList<>();public ViewGroup(android.content.Context c){super(c);}public int getChildCount(){return children.size();}public View getChildAt(int i){return children.get(i);}public void addView(View v){children.add(v);}}''',
'android/text/Spanned.java':'''package android.text;public interface Spanned extends CharSequence{int SPAN_EXCLUSIVE_EXCLUSIVE=33;<T>T[] getSpans(int s,int e,Class<T> c);int getSpanStart(Object o);int getSpanEnd(Object o);}''',
'android/text/TextPaint.java':'''package android.text;public class TextPaint{public int color;public boolean isUnderlineText;}''',
'android/text/SpannableString.java':'''package android.text;import java.util.*;public class SpannableString implements Spanned{public final String text;public final List<Object> spans=new ArrayList<>();public final Map<Object,int[]> ranges=new IdentityHashMap<>();public SpannableString(CharSequence s){text=s.toString();if(s instanceof Spanned){Spanned p=(Spanned)s;for(Object o:p.getSpans(0,p.length(),Object.class))setSpan(o,p.getSpanStart(o),p.getSpanEnd(o),33);}}public void setSpan(Object o,int s,int e,int flags){if(s<0||e>text.length()||e<s)throw new AssertionError();if(!spans.contains(o))spans.add(o);ranges.put(o,new int[]{s,e});}public void removeSpan(Object o){spans.remove(o);ranges.remove(o);}public int getSpanStart(Object o){return ranges.containsKey(o)?ranges.get(o)[0]:-1;}public int getSpanEnd(Object o){return ranges.containsKey(o)?ranges.get(o)[1]:-1;}public int length(){return text.length();}public char charAt(int i){return text.charAt(i);}public CharSequence subSequence(int s,int e){return text.substring(s,e);}public String toString(){return text;}public <T>T[] getSpans(int s,int e,Class<T> c){List<T> found=new ArrayList<>();for(Object o:spans)if(c.isInstance(o))found.add(c.cast(o));return found.toArray((T[])java.lang.reflect.Array.newInstance(c,0));}}''',
'android/text/style/ClickableSpan.java':'package android.text.style;public abstract class ClickableSpan{public abstract void onClick(android.view.View v);public void updateDrawState(android.text.TextPaint p){}}',
'android/text/method/MovementMethod.java':'package android.text.method;public interface MovementMethod{}',
'android/text/method/LinkMovementMethod.java':'package android.text.method;public class LinkMovementMethod implements MovementMethod{private static final LinkMovementMethod I=new LinkMovementMethod();public static LinkMovementMethod getInstance(){return I;}}',
'android/widget/TextView.java':'''package android.widget;public class TextView extends android.view.View{private CharSequence text="";private android.text.method.MovementMethod movement;private boolean links=false;public enum BufferType{NORMAL,SPANNABLE}public TextView(android.content.Context c){super(c);}public CharSequence getText(){return text;}public void setText(CharSequence v){text=v;}public void setText(CharSequence v,BufferType type){text=v;}public boolean getLinksClickable(){return links;}public void setLinksClickable(boolean b){links=b;}public android.text.method.MovementMethod getMovementMethod(){return movement;}public void setMovementMethod(android.text.method.MovementMethod m){movement=m;}}''',
'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[] args)throws Throwable;}}''',
'tm/y1.java':'package tm;public class y1{public String field_chatroomname,field_memberlist;public byte[] field_roomdata;}',
'com/tencent/mm/storage/b3.java':'package com.tencent.mm.storage;public class b3 extends tm.y1{}',
'com/tencent/mm/storage/c3.java':'package com.tencent.mm.storage;public class c3{public boolean n2(b3 row,boolean n){return true;}}',
'com/tencent/mm/protobuf/f.java':'''package com.tencent.mm.protobuf;public class f{public f parseFrom(byte[] b){dp.a p=(dp.a)this;for(String s:new String(b,java.nio.charset.StandardCharsets.UTF_8).split(";")){String[] x=s.split(":",2);dp.b item=new dp.b();item.d=x[0];item.e=x.length==2?x[1]:"";p.d.add(item);}return this;}}''',
'dp/a.java':'package dp;public class a extends com.tencent.mm.protobuf.f{public java.util.LinkedList<b> d=new java.util.LinkedList<>();}',
'dp/b.java':'package dp;public class b{public String d,e;}',
'o61/z1.java':'package o61;public class z1{public static String account="me";public static String u(){return account;}}',
'o61/ba.java':'package o61;public class ba{public static long p(String s,long t){return t*1000;}}',
'tm/d8.java':'''package tm;public class d8{public long field_msgId,field_msgSvrId,field_createTime;public int field_type,field_isSend,status;public String field_talker,field_content;public void i1(int v){field_isSend=v;}public void r1(String v){field_talker=v;}public void a1(long v){field_createTime=v;}public void setType(int v){field_type=v;}public long getMsgId(){return field_msgId;}}''',
'com/tencent/mm/storage/i9.java':'package com.tencent.mm.storage;public class i9 extends tm.d8{public void q1(int v){status=v;}public void Y0(String v){field_content=v;}}',
'gt3/c4.java':'package gt3;public interface c4{}',
'or0/a.java':'package or0;public interface a{}',
'com/tencent/mm/plugin/messenger/foundation/h2.java':'package com.tencent.mm.plugin.messenger.foundation;public class h2 implements gt3.c4,or0.a{public final com.tencent.mm.storage.j9 db=new com.tencent.mm.storage.j9();public com.tencent.mm.storage.j9 hk(){return db;}}',
'jr0/i1.java':'package jr0;public class i1{public static final com.tencent.mm.plugin.messenger.foundation.h2 service=new com.tencent.mm.plugin.messenger.foundation.h2();public static or0.a v(Class<?> c){return service;}}',
'com/tencent/mm/storage/j9.java':'''package com.tencent.mm.storage;public class j9{public int calls;public boolean fail;public final java.util.List<i9> inserted=new java.util.ArrayList<>();public java.util.function.Consumer<i9> onInsert;public long Dc(i9 m){calls++;if(fail)throw new IllegalStateException("secret-id-name");m.field_msgId=calls;inserted.add(m);if(onInsert!=null)onInsert.accept(m);return calls;}}''',
'com/tencent/mm/plugin/profile/ui/ContactInfoUI.java':'package com.tencent.mm.plugin.profile.ui;public class ContactInfoUI extends android.app.Activity{}',
'androidx/recyclerview/widget/k3.java':'package androidx.recyclerview.widget;public class k3{public android.view.View itemView;}',
'p16/s0.java':'package p16;public class s0 extends androidx.recyclerview.widget.k3{}',
'p16/c.java':'package p16;public class c{}',
'nr5/d.java':'package nr5;public class d extends p16.c{public us5.a d;}',
'us5/a.java':'package us5;public class a{public sp5.d a=new sp5.d();public Object b;}',
'sp5/d.java':'package sp5;public class d{public String talker="group@chatroom";public String x(){return talker;}}',
'com/tencent/mm/ui/chatting/viewitems/h0.java':'package com.tencent.mm.ui.chatting.viewitems;public class h0{public android.view.View convertView;}',
'kr5/g.java':'package kr5;public class g{public void h(p16.s0 s,p16.c c,int a,int b,boolean x,java.util.List<?> l){}}',
}
for n,s in stubs.items():put(n,s)
subprocess.run(['javac','-d',str(classes)]+[str(src/n) for n in stubs],check=True)
test=put('GroupMonitorTest.kt',r'''package com.luckycry.blackearstud.xposed
import com.luckycry.blackearstud.core.GroupMonitorRules as R
import io.github.libxposed.api.XposedInterface as X
import android.app.*
import android.content.*
import android.view.*
import android.widget.*
import android.text.Spanned
import android.text.style.ClickableSpan
import com.tencent.mm.storage.*
import java.lang.reflect.Executable
import java.util.concurrent.ThreadPoolExecutor
private var checks=0
private fun ck(v:Boolean,s:String){check(v){"case $checks: $s"};checks++}
private class Engine:X {val hooks=linkedMapOf<String,X.Hooker>();override fun hook(e:Executable):X.HookBuilder=object:X.HookBuilder{var id="";override fun setId(s:String):X.HookBuilder{ id=s;return this };override fun intercept(h:X.Hooker):X.HookHandle{hooks[id]=h;return object:X.HookHandle{override fun unhook(){hooks.remove(id)}}}}}
private class Call(val arguments:List<Any?>,val owner:Any?,val action:()->Any?):X.Chain{var calls=0;override fun getArgs()=arguments;override fun getThisObject()=owner;override fun proceed():Any?{calls++;return action()};override fun proceed(a:Array<Any?>)=proceed()}
private fun snapshot(names:Map<String,String>,account:String="me",room:String="group@chatroom")=R.Snapshot(account,room,names)
private val first=linkedMapOf("me" to "Self","a" to "A","b" to "B","c" to "C","d" to "D")
private fun seed(runtime:GroupMonitorRuntime,names:Map<String,String> = first){val f=runtime.javaClass.getDeclaredField("rules").apply{isAccessible=true};val r=f.get(runtime) as R;r.clear();r.observe(snapshot(names),true,System.currentTimeMillis()-20_000)}
private fun drain(runtime:GroupMonitorRuntime){val f=runtime.javaClass.getDeclaredField("executor").apply{isAccessible=true};(f.get(runtime) as ThreadPoolExecutor).submit{}.get()}
private fun row(names:Map<String,String> = first)=b3().apply{field_chatroomname="group@chatroom";field_memberlist=names.keys.joinToString(";");field_roomdata=names.entries.joinToString(";"){it.key+":"+it.value}.toByteArray()}
private fun spans(label:TextView)=(label.text as? Spanned)?.getSpans(0,label.text.length,ClickableSpan::class.java).orEmpty()
private fun plain(label:TextView)=spans(label).isEmpty()
fun main(){
 val r=R();ck(r.observe(snapshot(first),true,0).isEmpty(),"first baseline")
 ck(r.observe(snapshot(first-"a"),true,1).isEmpty(),"warmup suppress")
 r.clear();r.observe(snapshot(first),true,0)
 val leave=r.observe(snapshot(first-"a"),true,20_000);ck(leave.size==1&&leave[0].member=="a"&&leave[0].current==null,"leave truthful")
 ck(r.observe(snapshot(first-"a"),true,21_000).isEmpty(),"duplicate snapshot")
 val rename=(first-"a")+("b" to "new<name>&\"'")
 val renamed=r.observe(snapshot(rename),true,22_000);ck(renamed.single().member=="b","rename stable member")
 ck("&lt;name&gt;&amp;&quot;&apos;" in renamed.single().text(),"XML-safe names")
 ck(r.observe(snapshot((first-"a")+("b" to "B")),true,23_000).size==1,"reverse rename not dedup lost")
 ck(r.observe(snapshot(rename),true,24_000).size==1,"A B A B is new event")
 ck(r.observe(snapshot(emptyMap()),true,25_000).isEmpty(),"empty no false leave")
 ck(r.observe(snapshot(first),true,26_000).isEmpty(),"empty resets baseline")
 ck(r.observe(snapshot(first-"a"),false,40_000).isEmpty(),"disabled")
 ck(r.observe(snapshot(first-"a"),true,50_000).isEmpty(),"reenable baseline")
 ck(r.observe(snapshot(first-"me"),true,60_000).isEmpty(),"self absent")
 ck(r.observe(snapshot(first,account="other"),true,70_000).isEmpty(),"account invalid clears")
 r.clear();r.observe(snapshot(first),true,0);ck(r.observe(snapshot(mapOf("me" to "Self","a" to "A")),true,20_000).isEmpty(),"bulk clear")
 for(bad in listOf("","bad id","x\n","<evil>","x|y"))ck(!R.id(bad),"invalid ID")
 val engine=Engine();val host=Application();val prefs=MemoryPrefs();val logs=mutableListOf<String>()
 val runtime=GroupMonitorRuntime(engine,host,prefs){s,e->logs+=s+":"+e?.message};runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader());drain(runtime)
 ck(engine.hooks.size==2,"two exact hooks idempotent")
 val update=engine.hooks.getValue("blackearstud.group_monitor.room_replace")
 fun change(data:b3,result:Boolean=true):Call {val c=Call(listOf(data,true),c3()){result};ck(update.intercept(c)==result&&c.calls==1,"native replace once");drain(runtime);return c}
 val db=jr0.i1.service.db
 change(row());ck(db.calls==0,"default off no insert")
 prefs.toggle(true);change(row());ck(db.calls==0,"runtime baseline no insert")
 seed(runtime);change(row(first-"a"));ck(db.calls==1&&db.inserted.size==1,"local leave insert")
 val msg=db.inserted.last();ck(msg.field_type==10000&&msg.field_msgSvrId==0L&&msg.field_isSend==0&&msg.field_talker=="group@chatroom","only native local system record")
 change(row(first-"a"));ck(db.calls==1,"no duplicate insert")
 seed(runtime);change(row(first+("b" to "Bee")));ck(db.calls==2&&"群昵称" in db.inserted.last().field_content,"nickname event")
 seed(runtime);change(row(first-"a"),false);ck(db.calls==2,"failed native replace no event")
 val throwing=Call(listOf(row(),true),c3()){throw IllegalStateException("native")};try{update.intercept(throwing);error("swallowed")}catch(e:IllegalStateException){ck(e.message=="native"&&throwing.calls==1,"native exception propagates once")}
 seed(runtime);change(row().apply{field_memberlist="me;a"});ck(db.calls==2,"incomplete no insert")
 seed(runtime);db.fail=true;change(row(first-"a"));val failedCalls=db.calls;change(row(first-"a"));ck(db.calls==failedCalls,"ambiguous insert fail never replay")
 ck(logs.none{"secret-id-name" in it},"errors sanitized");db.fail=false
 val bind=engine.hooks.getValue("blackearstud.group_monitor.own_system_tip")
 val activity=Activity();val body=ViewGroup(activity);val label=TextView(activity);label.text=msg.field_content;body.addView(label)
 val outer=ViewGroup(activity);val h=com.tencent.mm.ui.chatting.viewitems.h0().apply{convertView=body};outer.tag=h
 val holder=p16.s0().apply{itemView=outer};val wrap=nr5.d().apply{d=us5.a().apply{b=msg}}
 fun binding(m:i9=msg):Call{wrap.d.b=m;val c=Call(listOf(holder,wrap,0,0,false,emptyList<Any>()),kr5.g()){null};bind.intercept(c);ck(c.calls==1,"native bind once");return c}
 binding();val ownedSpans=spans(label);ck(ownedSpans.size==1,"own confirmed localId gains clickable ID")
 ownedSpans.single().onClick(label);ck(activity.opened.single().extras["Contact_User"]=="a"&&activity.opened.single().extras["Contact_ChatRoomId"]=="group@chatroom","profile opens same host explicit params")
 o61.z1.account="switched";ownedSpans.single().onClick(label);ck(activity.opened.size==1,"already-visible span rejects account switch");o61.z1.account="me"
 prefs.toggle(false);ownedSpans.single().onClick(label);ck(activity.opened.size==1,"off click disabled");binding();ck(plain(label),"recycled own span cleaned")
  ck(!label.linksClickable&&label.movementMethod==null,"disable restores original movement and clickability")
 prefs.toggle(true);val forged=i9().apply{field_msgId=9999;field_type=10000;field_content=msg.field_content;field_talker=msg.field_talker};label.text=forged.field_content;binding(forged);ck(plain(label),"marker text without own localId cannot link")
 val spoof=i9().apply{field_msgId=msg.field_msgId;field_type=10000;field_content=msg.field_content;field_talker=msg.field_talker;field_msgSvrId=8};label.text=spoof.field_content;binding(spoof);ck(plain(label),"server message not owned")
 val engine2=Engine();val runtime2=GroupMonitorRuntime(engine2,host,prefs){_,_->};runtime2.install(ClassLoader.getSystemClassLoader());drain(runtime2)
 ck(host.disk.values.isNotEmpty(),"bounded private ID/hash ledger persisted")
 label.text=msg.field_content;wrap.d.b=msg
 val restored=Call(listOf(holder,wrap,0,0,false,emptyList<Any>()),kr5.g()){null};engine2.hooks.getValue("blackearstud.group_monitor.own_system_tip").intercept(restored)
 ck(spans(label).isNotEmpty() && restored.calls==1,"persisted account localId hashes restore link after restart")
 val originalAccount=o61.z1.account;o61.z1.account="another";label.text=msg.field_content
 val wrongAccount=Call(listOf(holder,wrap,0,0,false,emptyList<Any>()),kr5.g()){null};engine2.hooks.getValue("blackearstud.group_monitor.own_system_tip").intercept(wrongAccount)
 ck(plain(label),"persisted link never crosses logged-in account");o61.z1.account=originalAccount
 val modified=i9().apply{field_msgId=msg.field_msgId;field_type=10000;field_content=msg.field_content+"forged";field_talker=msg.field_talker};label.text=modified.field_content;binding(modified)
 ck(plain(label),"same localId mutated body cannot forge link")
 val old=R();old.observe(snapshot(first),true,0);ck(old.observe(snapshot(first-"a"),true,R.MAX_IDLE+R.WARMUP+1).isEmpty(),"stale day-long baseline never emits retrospective leaves")
 val invalidName=first+("a" to "bad\nname");ck(!R.valid(snapshot(invalidName)),"control characters rejected")
 val blankName=R();blankName.observe(snapshot(first+("a" to "")),true,0)
 val setName=blankName.observe(snapshot(first),true,20_000);ck(setName.size==1&&"未设置" in setName.single().text(),"complete blank to name is setting nickname")
 val cleared=blankName.observe(snapshot(first+("a" to "")),true,21_000);ck(cleared.size==1&&"改为“未设置”" in cleared.single().text(),"complete name to blank is clearing nickname")
 var notYetStyled=false
 db.onInsert=java.util.function.Consumer { inserted ->
   label.text=inserted.field_content;binding(inserted)
   notYetStyled=plain(label)
 }
 seed(runtime);change(row(first+("c" to "See")));db.onInsert=null
 ck(notYetStyled && spans(label).isNotEmpty(),"synchronous row before insert result stays plain then confirmed pending candidate gains link")
 val pendingSpans=spans(label)
 pendingSpans.single().onClick(label);ck(activity.opened.last().extras["Contact_User"]=="c","first-bind confirmed candidate uses correct member")
 val fresh=GroupMonitorRuntime(Engine(),Application(),prefs){_,_->};fresh.install(ClassLoader.getSystemClassLoader());drain(fresh)
 // Production binder + spans use inert widgets and record explicit profile Intents only.
  class Render(val message:i9=msg,val owner:Activity=Activity()) {
   val body=ViewGroup(owner);val label=TextView(owner);val outer=ViewGroup(owner)
   val viewHolder=com.tencent.mm.ui.chatting.viewitems.h0().apply{convertView=this@Render.body}
   val holder=p16.s0().apply{itemView=this@Render.outer};val wrapper=nr5.d().apply{d=us5.a().apply{b=this@Render.message}}
   init{this.body.addView(this.label);this.outer.tag=this.viewHolder;this.label.text=this.message.field_content}
   fun bind(action:()->Unit={}):Call{val c=Call(listOf(this.holder,this.wrapper,0,0,false,emptyList<Any>()),kr5.g()){action();null};bind.intercept(c);ck(c.calls==1,"native row bind remains exactly once");return c}
   fun link()=spans(this.label).single()
  }
  fun anchors(v:TextView)=spans(v).map{val s=v.text as Spanned;s.subSequence(s.getSpanStart(it),s.getSpanEnd(it)).toString()}
  val normalized=Render();normalized.label.text=msg.field_content.replace("] ","]\u00A0")
   normalized.bind();ck(anchors(normalized.label)==listOf("a"),"NBSP-normalized system-tip text gets owned ID anchor")
  val paint=android.text.TextPaint();normalized.link().updateDrawState(paint)
  ck(paint.color==0xFF397CC6.toInt()&&paint.isUnderlineText,"explicit blue underlined owned ID overrides inherited gray link style")
  val saved=normalized.link();val opened=normalized.owner.opened.size
  normalized.owner.focused=false;saved.onClick(normalized.label);ck(normalized.owner.opened.size==opened,"unfocused owner rejects profile navigation");normalized.owner.focused=true
  normalized.label.attached=false;saved.onClick(normalized.label);ck(normalized.owner.opened.size==opened,"detached label rejects click");normalized.label.attached=true
  normalized.label.shown=false;saved.onClick(normalized.label);ck(normalized.owner.opened.size==opened,"hidden label rejects click");normalized.label.shown=true
  normalized.label.enabled=false;saved.onClick(normalized.label);ck(normalized.owner.opened.size==opened,"disabled label rejects click");normalized.label.enabled=true
  normalized.label.token=null;saved.onClick(normalized.label);ck(normalized.owner.opened.size==opened,"missing window token rejects click");normalized.label.token=Any()
  val otherWidget=TextView(normalized.owner);otherWidget.text=normalized.label.text;saved.onClick(otherWidget)
  ck(normalized.owner.opened.size==opened,"copied span cannot navigate from another TextView")
  normalized.wrapper.d.a.talker="different@chatroom";saved.onClick(normalized.label)
  ck(normalized.owner.opened.size==opened,"current native chatting talker revalidated");normalized.wrapper.d.a.talker="group@chatroom"
  normalized.wrapper.d.b=forged;saved.onClick(normalized.label);ck(normalized.owner.opened.size==opened,"wrapper row reuse revokes captured span");normalized.wrapper.d.b=msg
  normalized.outer.tag=com.tencent.mm.ui.chatting.viewitems.h0().apply{convertView=normalized.body};saved.onClick(normalized.label)
  ck(normalized.owner.opened.size==opened,"changed holder identity rejects stale span");normalized.outer.tag=normalized.viewHolder
  saved.onClick(normalized.label);ck(normalized.owner.opened.last().target==com.tencent.mm.plugin.profile.ui.ContactInfoUI::class.java,"explicit current-instance profile Activity")
  val mutationCalls=normalized.owner.opened.size;msg.field_content += "tamper";saved.onClick(normalized.label)
  ck(normalized.owner.opened.size==mutationCalls,"native content digest rechecked at click");msg.field_content=msg.field_content.removeSuffix("tamper")
  msg.field_msgSvrId=10;saved.onClick(normalized.label);ck(normalized.owner.opened.size==mutationCalls,"server-backed mutation rejects old local span");msg.field_msgSvrId=0
  msg.field_talker="another@chatroom";saved.onClick(normalized.label);ck(normalized.owner.opened.size==mutationCalls,"owned message room mutation rejects old span");msg.field_talker="group@chatroom"
  normalized.bind{normalized.label.text="unrelated user text"};saved.onClick(normalized.label)
  ck(plain(normalized.label)&&normalized.owner.opened.size==mutationCalls,"native row rebinding invalidates captured old span")
  val repair=Render();repair.bind();val oldSpan=repair.link();repair.label.text=repair.label.text.toString();repair.label.movementMethod=null;repair.label.linksClickable=false
  repair.label.observer.draw();ck(spans(repair.label).size==1&&repair.label.linksClickable&&repair.label.movementMethod===android.text.method.LinkMovementMethod.getInstance(),"bounded pre-draw repairs native text/movement replacement")
  val repaired=repair.link();val repairCalls=repair.owner.opened.size;oldSpan.onClick(repair.label)
  ck(repair.owner.opened.size==repairCalls,"replaced span instance cannot click after repair");repaired.onClick(repair.label)
  ck(repair.owner.opened.size==repairCalls+1&&repair.label.observer.listeners.isEmpty(),"repaired span opens profile; no persistent render observer")
  val ambiguous=Render();val extra=TextView(ambiguous.owner);extra.text=msg.field_content;ambiguous.body.addView(extra);ambiguous.bind()
  ck(plain(ambiguous.label)&&plain(extra),"ambiguous duplicate matching labels rejected")
  val notOwned=Render(forged);notOwned.label.text=forged.field_content.replace("] ","]");notOwned.bind();notOwned.label.observer.draw()
  ck(plain(notOwned.label)&&notOwned.owner.opened.isEmpty(),"normalized prefix/ID spoof without owned localId stays inert")
  val wrongVisible=Render();wrongVisible.label.text=msg.field_content.replace("A（a）","Bogus（a）");wrongVisible.bind()
  ck(plain(wrongVisible.label),"owned native source does not authorize mismatching visible nickname")
  val blank=first+("a" to "");seed(runtime,blank);change(row(blank-"a"));val repeated=Render(db.inserted.last());repeated.bind()
  ck(anchors(repeated.label)==listOf("a","a"),"both actual IDs link when absent nickname falls back to ID")
  spans(repeated.label).forEach{it.onClick(repeated.label)};ck(repeated.owner.opened.size==2&&repeated.owner.opened.all{it.extras["Contact_User"]=="a"},"either duplicated ID opens the same owned member")
  val idLike=first+("a" to "nickname（a）");seed(runtime,idLike);change(row(idLike-"a"));val idName=Render(db.inserted.last());idName.bind()
  ck(anchors(idName.label)==listOf("a"),"ID-like nickname cannot steal terminal ID anchor")
  val encodedNames=first+("a" to "A<name>&\"'");seed(runtime,encodedNames);change(row(encodedNames-"a"));val encoded=Render(db.inserted.last())
  encoded.label.text=encoded.message.field_content.replace("&lt;","<").replace("&gt;",">").replace("&quot;","\"").replace("&apos;","'").replace("&amp;","&")
  encoded.bind();ck(anchors(encoded.label)==listOf("a")&&encoded.label.text.toString().contains("<name>&"),"XML-decoded rendered nickname retains correct ID link")
  val nativeText=encoded.message.field_content;encoded.link().onClick(encoded.label);ck(encoded.message.field_content==nativeText,"styling/navigation never rewrite stored record")
  val hash=java.security.MessageDigest.getInstance("SHA-256").digest(nativeText.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
  val entries=runtime.javaClass.getDeclaredField("ledger").apply{isAccessible=true}.get(runtime) as MutableMap<*,*>
  val expired=entries.values.single{it!!.javaClass.getDeclaredField("digest").apply{isAccessible=true}.get(it)==hash}!!
  expired.javaClass.getDeclaredField("at").apply{isAccessible=true}.setLong(expired,System.currentTimeMillis()-30L*24*60*60*1000-100)
  val expiredCalls=encoded.owner.opened.size;encoded.link().onClick(encoded.label);ck(encoded.owner.opened.size==expiredCalls,"TTL checked again on already-visible span")
  // Block the asynchronous private ledger load so binding happens first, then release it.
   val raceEngine=Engine();val raceHost=Application();raceHost.disk.values.putAll(host.disk.values)
   val racePrefs=MemoryPrefs().apply{enabled=true};raceHost.disk.readEntered=java.util.concurrent.CountDownLatch(1);raceHost.disk.allowRead=java.util.concurrent.CountDownLatch(1)
   val raceRuntime=GroupMonitorRuntime(raceEngine,raceHost,racePrefs){_,_->};raceRuntime.install(ClassLoader.getSystemClassLoader())
   ck(raceHost.disk.readEntered.await(2,java.util.concurrent.TimeUnit.SECONDS),"fixture blocks initial ledger disk-read deterministically")
   val race=Render(msg);val raceCall=Call(listOf(race.holder,race.wrapper,0,0,false,emptyList<Any>()),kr5.g()){null}
   raceEngine.hooks.getValue("blackearstud.group_monitor.own_system_tip").intercept(raceCall)
   ck(raceCall.calls==1&&plain(race.label),"row binding before disk load remains untrusted and plain")
   raceHost.disk.allowRead.countDown();drain(raceRuntime)
   ck(anchors(race.label)==listOf("a"),"confirmed ledger load releases previously bound candidate without scrolling/rebind")
   spans(race.label).single().onClick(race.label);ck(race.owner.opened.single().extras["Contact_User"]=="a","ledger-load race repair navigates only confirmed member")
   val dbCalls=db.calls;prefs.toggle(false);seed(runtime);change(row(first-"a"));ck(db.calls==dbCalls,"disabled after seed still inserts nothing")
 println("PASS $checks real GroupMonitorRules/Runtime JVM assertions (Android/API/native substitutes; no phone)")
}
''')
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
actual=[root/'app/src/main/java/com/luckycry/blackearstud/core/GroupMonitorRules.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/GroupMonitorRuntime.kt']
cmd=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
runtime=':'.join([str(classes),stdlib,annotations])
subprocess.run(cmd+['-classpath',runtime,'-d',str(classes)]+list(map(str,actual))+[str(test)],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.GroupMonitorTestKt'],check=True)
# Compile the SAME runtime against actual framework API and Android SDK, not only substitutes.
sdk=Path('/root/workspace/blackearstud-build-env/sdk/platforms/android-37.0/android.jar')
api=Path('/root/workspace/blackearstud-build-env/gradle-user/caches/9.7.1/transforms/82e39afe0212a1c9893adec4aab4ff89/transformed/api-102.0.0-api.jar')
real=work/'real';real.mkdir()
subprocess.run(cmd+['-classpath',':'.join([str(sdk),str(api),stdlib,annotations]),'-d',str(real)]+list(map(str,actual)),check=True)
print('PASS real API102/SDK37 compilation; NOT actual Android layout, insert, click, or LSPosed validation')
for forbidden in ['HttpURLConnection','Webhook','sendText','sendMessage','getChatrooms','rawQuery','execSQL','field_reserved','FLAG_ACTIVITY_NEW_TASK']:
 assert forbidden not in actual[1].read_text(),forbidden
print('PASS no network/send/all-group SQL/foreign flags or cross-instance Activity fallback')
