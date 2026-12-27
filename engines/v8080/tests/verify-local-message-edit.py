#!/usr/bin/env python3
"""Real local-edit SDK compilation, rules and production callback regressions.
Behavioral fixtures cover menus/rebinds and queued main delivery, not Android/LSPosed.
"""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path,default=Path('/root/workspace/blackearstud-build-env/sdk/platforms/android-37.0/android.jar'))
p.add_argument('--api-jar',type=Path,default=Path('/root/workspace/blackearstud-build-env/gradle-user/caches/9.7.1/transforms/82e39afe0212a1c9893adec4aab4ff89/transformed/api-102.0.0-api.jar'))
a=p.parse_args();root=Path(__file__).resolve().parents[1];base=root/'app/src/main/java/com/luckycry/blackearstud'
runtime=base/'xposed/LocalMessageEditRuntime.kt';rules=base/'core/LocalMessageEditRules.kt'
feature=base/'config/FeatureOptions.kt';time_store=base/'xposed/LocalMessageTimeStore.kt'
s=runtime.read_text();r=rules.read_text();checks=0
def check(ok,label):
 global checks
 assert ok,label
 checks+=1
for banned in ('ContentValues','SQLite','database.update','field_content.set','content.set(','.startActivity(','.sendBroadcast(','.setPrimaryClip(','.getPrimaryClip(', 'HttpURLConnection','java.net.'):
 check(banned not in s,'no native write/network/clipboard '+banned)
for marker in ('getDeclaredMethod("a",','com.tencent.mm.ui.chatting.viewitems.o0','com.tencent.mm.ui.chatting.viewitems.r0','"nm5.g"','"blackearstud.local_text.render"','getDeclaredMethod("c")','"ak5.h4"','getDeclaredMethod("add"','getDeclaredMethod("findItem"'):
 check(marker in s,'verified ABI '+marker)
for marker in ('WeakHashMap<MenuItem, MenuBinding>()','menus[item] = MenuBinding','item?.let(menus::remove)','source(message)?.key','candidates.size == 1','generation != token','WeakReference(activity)','setPositiveButton','"保存"','恢复本机原文','nativeTextDepth','worker.execute','write.commit()'):
 check(marker in s,'owned and confirmed local edit boundary '+marker)
check('if (!enabled()) { restoreVisuals(); rows.clear() }' in s,'text off restores visuals without conflating independent time switch')
check('private const val TIME_KEY = "local_message_time_enabled"' in s and 'timeStore.set(binding.source.timeKey, value)' in s,
      'separate time switch persists only local time override')
check('if (!queued)' in s and '任务队列繁忙' in s,'queue rejection re-enables save and reports no write')
check('withNativeText { chain.proceed() }' in s and 'finally {' in s,'native menus borrow original text within a finally-restored display scope')
check('Rules.MARK' not in s and '本机已修改' not in s,'display override has no forced modification watermark')
check('仅修改本机文字显示' not in s,'edit dialog removes verbose technical paragraph')
check('info' not in s[s.index('private fun setText'):s.index('private fun textNodes')],'no payment field setters')
check('private const val KEY = "local_message_edit_enabled"' in s,'default-off local flag')
check('prefs?.getBoolean(KEY, false) == true' in s,'null/disabled keeps original')
check('room' not in s[s.index('private fun source'):s.index('private fun apply')],'no global current-room fallback')
print('PASS',checks,'local edit source/ownership boundaries (not runtime behavior)')
def jar(g,n,v):
 paths=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(paths)==1,(n,paths);return str(paths[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=jar('org.jetbrains','annotations','13.0');reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
with tempfile.TemporaryDirectory(prefix='blackearstud-local-edit-') as d:
 work=Path(d);classes=work/'classes';classes.mkdir();test=work/'RulesTest.kt'
 test.write_text('''package com.luckycry.blackearstud.core
private var checks=0
private fun t(v:Boolean){check(v){"local-edit rule $checks"};checks++}
private fun source(type:Int=1,raw:String="original",a:String="self",room:String="friend",id:Long=1,server:Long=99,time:Long=100)=LocalMessageEditRules.source(a,room,id,server,time,type,raw)
fun main(){
 val first=source()!!;t(first.text=="original");t(first.key.length==64)
 t(source(a="other")!!.key!=first.key);t(source(room="other")!!.key!=first.key)
 t(source(id=2)!!.key!=first.key);t(source(server=100)!!.key!=first.key);t(source(time=101)!!.key!=first.key)
 t(source(raw="edited")!!.key!=first.key);t(source(a="")==null);t(source(room="")==null)
 t(source(id=0)==null);t(source(server=-1)==null);t(source(time=0)==null)
 for(type in listOf(0,3,34,42,43,47,10000,10002,436207665)) t(source(type=type)==null)
 t(source(room="room@chatroom",raw="wxid_sender:\\nhello")!!.text=="hello")
 t(source(room="friend",raw="abc:\\nhello")!!.text=="abc:\\nhello")
 val quote="<msg><appmsg><type>57</type><title>Reply &amp; title</title><refermsg><content>old quoted text</content></refermsg></appmsg></msg>"
 t(source(type=49,raw=quote)!!.text=="Reply & title")
 t(source(type=49,raw=quote.replace("57","2000"))==null)
 t(source(type=49,raw="<appmsg><type>57</type><title><![CDATA[<new>]]></title></appmsg>")!!.text=="<new>")
 for(xml in listOf("<broken", "<msg><type>57</type><title>not direct app</title></msg>","<appmsg><type>2000</type><title>money</title></appmsg>","<!DOCTYPE x [<!ENTITY t SYSTEM 'file:///etc/passwd'>]><appmsg><type>57</type><title>&t;</title></appmsg>","<!ENTITY danger>"))t(source(type=49,raw=xml)==null)
 t(!LocalMessageEditRules.validText(""));t(!LocalMessageEditRules.validText("bad\\u0000"));t(!LocalMessageEditRules.validText("bad\\u0001"))
 t(LocalMessageEditRules.validText("multi\\nline\\ttext"));t(LocalMessageEditRules.validText("x".repeat(16384)));t(!LocalMessageEditRules.validText("x".repeat(16385)))
 val now=10000000000L;val key=first.key
 t(LocalMessageEditRules.bounded(mapOf(key to LocalMessageEditRules.Entry(now,"edited")),now)[key]!!.text=="edited")
 t(LocalMessageEditRules.bounded(mapOf(key to LocalMessageEditRules.Entry(now+1,"future")),now).isEmpty())
 t(LocalMessageEditRules.bounded(mapOf(key to LocalMessageEditRules.Entry(now-LocalMessageEditRules.TTL-1,"old")),now).isEmpty())
 t(LocalMessageEditRules.bounded(mapOf("badkey" to LocalMessageEditRules.Entry(now,"bad")),now).isEmpty())
 val many=(1..400).associate { LocalMessageEditRules.hash("$it") to LocalMessageEditRules.Entry(now+it-400,"text$it") }
 val bounded=LocalMessageEditRules.bounded(many,now);t(bounded.size==256)
 for((k,v) in bounded){t(v.text.startsWith("text"));t(k.length==64)}
 val big=(1..256).associate { LocalMessageEditRules.hash("large$it") to LocalMessageEditRules.Entry(now,"文".repeat(16000)) }
 val b=LocalMessageEditRules.bounded(big,now);t(b.values.sumOf{it.text.toByteArray().size}<=1048576)
 t(LocalMessageEditRules.MARK.contains("本机已修改"))
 println("PASS $checks real LocalMessageEditRules JVM assertions (no Android runtime)")
}''')
 cp=':'.join([str(a.android_jar),str(a.api_jar),stdlib,annotations]);ccp=':'.join([compiler,stdlib,coroutines,annotations,reflect])
 subprocess.run(['java','-cp',ccp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',cp,'-d',str(classes),str(runtime),str(rules),str(feature),str(time_store),str(test)],check=True)
 print('PASS real LocalMessageEditRuntime + rules compile against actual libxposed API102 and SDK37')
 subprocess.run(['java','-cp',':'.join([str(classes),stdlib,annotations]),'com.luckycry.blackearstud.core.RulesTestKt'],check=True)
print('BOUNDARY: SDK compile and pure rules do not prove Android menu/Dialog/LSPosed behavior.')

# A second compilation executes the actual runtime hook callbacks with deliberately small
# Android/native ABI substitutes. These are behavioral fixtures, not real Android Views.
stubs = {
'android/content/SharedPreferences.java': '''package android.content;import java.util.*;public interface SharedPreferences{Map<String,?>getAll();boolean getBoolean(String k,boolean d);String getString(String k,String d);Editor edit();void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}interface Editor{Editor clear();Editor putString(String k,String v);boolean commit();}}''',
'android/content/Context.java':'''package android.content;public class Context{public static final int MODE_PRIVATE=0;public SharedPreferences getSharedPreferences(String n,int m){return null;}}''',
'android/content/ContextWrapper.java':'''package android.content;public class ContextWrapper extends Context{public Context base;public Context getBaseContext(){return base;}}''',
'android/app/Application.java':'''package android.app;public class Application extends android.content.Context{public android.content.SharedPreferences disk;public android.content.SharedPreferences getSharedPreferences(String n,int m){return disk;}}''',
'android/app/Activity.java':'''package android.app;public class Activity extends android.content.Context{public boolean finishing,destroyed;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}}''',
'android/os/Looper.java':'''package android.os;public class Looper{private static final Looper L=new Looper();private static final Thread MAIN=Thread.currentThread();public static Looper getMainLooper(){return L;}public static Looper myLooper(){return Thread.currentThread()==MAIN?L:null;}}''',
'android/os/Handler.java':'''package android.os;import java.util.concurrent.*;public class Handler{private static final ConcurrentLinkedQueue<Runnable>Q=new ConcurrentLinkedQueue<>();public Handler(Looper l){}public boolean post(Runnable r){Q.add(r);return true;}public static void drain(){if(Looper.myLooper()!=Looper.getMainLooper())throw new AssertionError("not-main");Runnable r;int n=0;while((r=Q.poll())!=null){if(++n>10000)throw new AssertionError("unbounded-main");r.run();}}}''',
'android/text/InputFilter.java':'''package android.text;public interface InputFilter{class LengthFilter implements InputFilter{public LengthFilter(int n){}}}''',
'android/view/ContextMenu.java':'''package android.view;public interface ContextMenu{interface ContextMenuInfo{}}''',
'android/view/MenuItem.java':'''package android.view;public interface MenuItem{int getItemId();}''',
'android/view/View.java':'''package android.view;public class View{public android.content.Context context;public Object tag;public boolean enabled=true;private OnClickListener listener;public View(android.content.Context c){context=c;}public android.content.Context getContext(){return context;}public Object getTag(){return tag;}public void setTag(Object t){tag=t;}public void setEnabled(boolean b){enabled=b;}public boolean isEnabled(){return enabled;}public void setPadding(int a,int b,int c,int d){}public void setOnClickListener(OnClickListener l){listener=l;}public boolean performClick(){if(enabled&&listener!=null)listener.onClick(this);return true;}public interface OnClickListener{void onClick(View v);}}''',
'android/view/ViewGroup.java':'''package android.view;import java.util.*;public class ViewGroup extends View{private final List<View> children=new ArrayList<>();public ViewGroup(android.content.Context c){super(c);}public void addView(View v){children.add(v);}public int getChildCount(){return children.size();}public View getChildAt(int i){return children.get(i);}}''',
'android/widget/TextView.java':'''package android.widget;public class TextView extends android.view.View{private CharSequence text="";public enum BufferType{SPANNABLE}public TextView(android.content.Context c){super(c);}public CharSequence getText(){return text;}public void setText(CharSequence v){text=v;}}''',
'android/widget/EditText.java':'''package android.widget;public class EditText extends TextView{public static EditText latest;public CharSequence hint="";private int min,max,input;private android.text.InputFilter[]filters;public EditText(android.content.Context c){super(c);latest=this;}public int getMinLines(){return min;}public void setMinLines(int v){min=v;}public int getMaxLines(){return max;}public void setMaxLines(int v){max=v;}public int getInputType(){return input;}public void setInputType(int v){input=v;}public void setSingleLine(boolean v){}public android.text.InputFilter[]getFilters(){return filters;}public void setFilters(android.text.InputFilter[]v){filters=v;}}''',
'android/text/InputType.java':'''package android.text;public class InputType{public static final int TYPE_CLASS_TEXT=1,TYPE_TEXT_FLAG_MULTI_LINE=0x20000,TYPE_CLASS_DATETIME=4,TYPE_DATETIME_VARIATION_NORMAL=16;}''',
'android/widget/LinearLayout.java':'''package android.widget;public class LinearLayout extends android.view.ViewGroup{public static final int VERTICAL=1;private int o;public LinearLayout(android.content.Context c){super(c);}public int getOrientation(){return o;}public void setOrientation(int v){o=v;}}''',
'android/widget/Toast.java':'''package android.widget;public class Toast{public static final int LENGTH_SHORT=0;public static String last;public static Toast makeText(android.content.Context c,CharSequence s,int l){last=s.toString();return new Toast();}public void show(){}}''',
'android/content/DialogInterface.java':'''package android.content;public interface DialogInterface{interface OnClickListener{void onClick(DialogInterface d,int i);}interface OnDismissListener{void onDismiss(DialogInterface d);}}''',
'android/app/AlertDialog.java':'''package android.app;import android.content.*;public class AlertDialog implements DialogInterface{public static final int BUTTON_POSITIVE=-1,BUTTON_NEGATIVE=-2;public static AlertDialog latest;public boolean showing,cancelable=true,canceledOutside=true;public android.view.View positive,content;public CharSequence title,positiveText,negativeText;private OnDismissListener dismiss;public AlertDialog(Context c){positive=new android.view.View(c);latest=this;}public void show(){showing=true;}public void dismiss(){showing=false;if(dismiss!=null)dismiss.onDismiss(this);}public boolean isShowing(){return showing;}public void setOnDismissListener(OnDismissListener l){dismiss=l;}public void setCancelable(boolean v){cancelable=v;}public void setCanceledOnTouchOutside(boolean v){canceledOutside=v;}public android.view.View getButton(int n){return positive;}public static class Builder{Context c;CharSequence title,pos,neg;android.view.View content;public Builder(Context c){this.c=c;}public Builder setTitle(CharSequence s){title=s;return this;}public Builder setView(android.view.View v){content=v;return this;}public Builder setNegativeButton(CharSequence s,OnClickListener l){neg=s;return this;}public Builder setPositiveButton(CharSequence s,OnClickListener l){pos=s;return this;}public AlertDialog create(){AlertDialog d=new AlertDialog(c);d.title=title;d.positiveText=pos;d.negativeText=neg;d.content=content;return d;}}}''',
'com/luckycry/blackearstud/config/FeatureOptions.java':'''package com.luckycry.blackearstud.config;public final class FeatureOptions{public static final String KEY_LOCAL_MESSAGE_TIME="local_message_time_enabled";}''',
'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.*;import java.util.*;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object>getArgs();Object getThisObject();Object proceed()throws Throwable;}}''',
'lm/d8.java':'''package lm;public class d8{public long field_msgId=1,field_msgSvrId=99,field_createTime=100;public String field_content="original",field_talker="friend";public int field_type=1;}''',
'com/tencent/mm/storage/f9.java':'''package com.tencent.mm.storage;public class f9 extends lm.d8{}''',
'w41/z1.java':'''package w41;public class z1{public static String account="self";public static String u(){return account;}}''',
'com/tencent/mm/ui/chatting/viewitems/ws.java':'''package com.tencent.mm.ui.chatting.viewitems;public class ws{public com.tencent.mm.storage.f9 message;public com.tencent.mm.storage.f9 c(){return message;}}''',
'com/tencent/mm/ui/chatting/viewitems/o0.java':'''package com.tencent.mm.ui.chatting.viewitems;public class o0{public void a(ak5.h4 menu,android.view.View view,android.view.ContextMenu.ContextMenuInfo info){}}''',
'com/tencent/mm/ui/chatting/viewitems/r0.java':'''package com.tencent.mm.ui.chatting.viewitems;public class r0{public ws d;public void onMMMenuItemSelected(android.view.MenuItem i,int p){}}''',
'ak5/h4.java':'''package ak5;import android.view.*;import java.util.*;public class h4{public final Map<Integer,MenuItem>items=new HashMap<>();public MenuItem add(int g,int id,int o,CharSequence title){MenuItem i=new Item(id);items.put(id,i);return i;}public MenuItem findItem(int id){return items.get(id);}public static class Item implements MenuItem{int id;public Item(int i){id=i;}public int getItemId(){return id;}}}''',
'qm5/d.java':'''package qm5;public class d extends qw5.c{public xn5.a d;}''',
'xn5/a.java':'''package xn5;public class a{public com.tencent.mm.storage.f9 b;}''',
'androidx/recyclerview/widget/k3.java':'''package androidx.recyclerview.widget;public class k3{public android.view.View itemView;}''',
'qw5/s0.java':'''package qw5;public class s0 extends androidx.recyclerview.widget.k3{}''',
'qw5/c.java':'''package qw5;public class c{}''',
'nm5/g.java':'''package nm5;public class g{public void h(qw5.s0 s,qw5.c c,int a,int b,boolean z,java.util.List<?>l){}}''',
'com/tencent/neattextview/textview/view/NeatTextView.java':'''package com.tencent.neattextview.textview.view;public class NeatTextView extends android.view.View{public CharSequence value="";public NeatTextView(android.content.Context c){super(c);}public CharSequence a(){return value;}}''',
'com/tencent/mm/ui/widget/MMNeat7extView.java':'''package com.tencent.mm.ui.widget;public class MMNeat7extView extends com.tencent.neattextview.textview.view.NeatTextView{public MMNeat7extView(android.content.Context c){super(c);}public void c(CharSequence s,android.widget.TextView.BufferType b,Boolean z){value=s;}}'''
}
with tempfile.TemporaryDirectory(prefix='blackearstud-local-edit-runtime-') as d:
 work=Path(d);src=work/'src';classes=work/'classes';classes.mkdir();java=[]
 for path,content in stubs.items():
  f=src/path;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(content);java.append(str(f))
 subprocess.run(['javac','-d',str(classes)]+java,check=True)
 test=work/'RuntimeTest.kt'
 test.write_text(r'''package com.luckycry.blackearstud.xposed
import android.content.SharedPreferences
import android.app.*
import android.widget.*
import android.view.*
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable
private var checks=0
private fun t(v:Boolean,why:String=""){check(v){"runtime check $checks: $why"};checks++}
class Pref:SharedPreferences{
 val values=linkedMapOf<String,Any>();var fail=false;var commits=0;var listener:SharedPreferences.OnSharedPreferenceChangeListener?=null
 override fun getAll():Map<String,*> = values.toMap()
 override fun getBoolean(k:String,d:Boolean)=values[k] as? Boolean?:d
 override fun getString(k:String,d:String?)=values[k] as? String?:d
 override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listener=l}
 override fun edit():SharedPreferences.Editor=object:SharedPreferences.Editor{
  val pending=linkedMapOf<String,String>();var clear=false
  override fun clear():SharedPreferences.Editor{clear=true;return this}
  override fun putString(k:String,v:String):SharedPreferences.Editor{pending[k]=v;return this}
  override fun commit():Boolean{commits++;if(fail)return false;if(clear)values.clear();values.putAll(pending);return true}
 }
}
class Engine:XposedInterface{
 val hooks=linkedMapOf<String,XposedInterface.Hooker>()
 override fun hook(e:Executable):XposedInterface.HookBuilder=object:XposedInterface.HookBuilder{
  var id="";override fun setId(v:String):XposedInterface.HookBuilder{id=v;return this}
  override fun intercept(h:XposedInterface.Hooker):XposedInterface.HookHandle{hooks[id]=h;return object:XposedInterface.HookHandle{override fun unhook(){hooks.remove(id)}}}
 }
}
class Call(private val args:List<Any>,val owner:Any?=null,val action:()->Any?={Unit}):XposedInterface.Chain{
 var calls=0;override fun getArgs()=args;override fun getThisObject()=owner;override fun proceed():Any?{calls++;return action()}
}
private class Fixture(neat:Boolean=false){
 val options=Pref().apply{values["local_message_edit_enabled"]=true};val disk=Pref();val engine=Engine();val activity=Activity();val reports=mutableListOf<String>()
 val app=Application().apply{this.disk=this@Fixture.disk}
  val runtime=LocalMessageEditRuntime(engine,app,options,LocalMessageTimeStore(app),{}, {m,_->reports+=m})
 val msg=com.tencent.mm.storage.f9();val label:View=if(neat)com.tencent.mm.ui.widget.MMNeat7extView(activity)else TextView(activity)
 val root=ViewGroup(activity).apply{addView(label)};val holder=qw5.s0().apply{itemView=root}
 val wrapper=qm5.d().apply{d=xn5.a().apply{b=msg}};val tag=com.tencent.mm.ui.chatting.viewitems.ws().apply{message=msg}
 val pressed=View(activity).apply{this.tag=this@Fixture.tag};val selector=com.tencent.mm.ui.chatting.viewitems.r0().apply{d=tag}
 init{w41.z1.account="self";runtime.install(ClassLoader.getSystemClassLoader());flush(runtime);render()}
 fun visible()=if(label is TextView)label.text.toString()else(label as com.tencent.mm.ui.widget.MMNeat7extView).a().toString()
 fun text(value:CharSequence){if(label is TextView)label.text=value else(label as com.tencent.mm.ui.widget.MMNeat7extView).c(value,TextView.BufferType.SPANNABLE,null)}
 fun render(body:String=msg.field_content,action:(()->Any?)?=null):Call{
  val c=Call(listOf(holder,wrapper,0,0,false,emptyList<Any>()),action=action?:{text(body);"native-bind"})
  t(engine.hooks.getValue("blackearstud.local_text.render").intercept(c)=="native-bind","native renderer return preserved");t(c.calls==1,"renderer once");return c
 }
 fun menu(action:()->Any?={"native-menu"}):ak5.h4{
  val menu=ak5.h4();val c=Call(listOf(menu,pressed,Unit),action=action)
  t(engine.hooks.getValue("blackearstud.local_text.menu").intercept(c)=="native-menu","native menu return preserved");t(c.calls==1,"menu once");return menu
 }
 fun select(menu:ak5.h4,id:Int):Call{
  val c=Call(listOf(checkNotNull(menu.findItem(id)),0),selector)
  engine.hooks.getValue("blackearstud.local_text.click").intercept(c);t(c.calls==0,"owned item consumed without native replay");return c
 }
 fun edit(value:String){select(menu(),0x42454d01);EditText.latest.text=value;AlertDialog.latest.positive.performClick();flush(runtime)}
 fun gateWorker():java.util.concurrent.CountDownLatch{
  val f=runtime.javaClass.getDeclaredField("worker").apply{isAccessible=true};val started=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
  (f.get(runtime)as java.util.concurrent.Executor).execute{started.countDown();check(release.await(5,java.util.concurrent.TimeUnit.SECONDS))}
  check(started.await(5,java.util.concurrent.TimeUnit.SECONDS));return release
 }
}
private fun stability(){
 var f=Fixture();f.edit("changed locally")
 t(f.visible()=="changed locally"&&!f.visible().contains("本机已修改"),"saved display has no forced watermark")
 t(f.msg.field_content=="original"&&f.disk.values.size==1,"confirmed edit changes only dedicated local override store")
 val saved=f.disk.values.toMap();val commits=f.disk.commits
 repeat(5){
  val menu=f.menu{t(f.visible()=="original"&&f.msg.field_content=="original","native menu sees only original text during construction");"native-menu"}
  t(menu.items.size==2&&f.visible()=="changed locally","successive long-press/cancel never restores original display")
 }
 t(f.disk.values==saved&&f.disk.commits==commits,"menu construction/cancellation does not rewrite or remove saved override")
 f.select(f.menu(),0x42454d01)
 t(EditText.latest.text.toString()=="changed locally","reopening editor starts at saved local edit")
 t((AlertDialog.latest.content as ViewGroup).childCount==1&&AlertDialog.latest.positiveText=="保存"&&AlertDialog.latest.negativeText=="取消","edit dialog has only input and short buttons")
 AlertDialog.latest.dismiss();t(f.visible()=="changed locally"&&f.disk.values==saved,"editor cancel preserves visible and persisted edit")
 f.select(f.menu(),0x42454d02)
 t((AlertDialog.latest.content as ViewGroup).childCount==1&&AlertDialog.latest.positiveText=="恢复","restore action has concise explicit confirmation")
 AlertDialog.latest.dismiss();t(f.visible()=="changed locally"&&f.disk.values==saved,"restore dialog cancel is not an implicit restore")
 val copy=Call(listOf(ak5.h4.Item(123),0),f.selector){t(f.visible()=="original"&&f.msg.field_content=="original","native copy/forward selection is given original model and text");"original-copy"}
 t(f.engine.hooks.getValue("blackearstud.local_text.click").intercept(copy)=="original-copy"&&copy.calls==1,"native menu result and exactly-once callback retained")
 t(f.visible()=="changed locally"&&f.disk.values==saved,"native copy/forward completion restores local display without changing stored edit")
 val failure=IllegalStateException("native-menu-failure");var calls=0
 val badMenu=Call(listOf(ak5.h4(),f.pressed,Unit)){calls++;t(f.visible()=="original","throwing native menu still received original text");throw failure}
 try{f.engine.hooks.getValue("blackearstud.local_text.menu").intercept(badMenu);error("not thrown")}catch(error:Throwable){t(error===failure&&calls==1&&badMenu.calls==1,"native menu exception is neither swallowed nor replayed")}
 t(f.visible()=="changed locally"&&f.disk.values==saved,"menu finally restores edit even if native menu construction throws")
 val badClick=Call(listOf(ak5.h4.Item(123),0),f.selector){t(f.visible()=="original","throwing native selection gets original");throw failure}
 try{f.engine.hooks.getValue("blackearstud.local_text.click").intercept(badClick);error("not thrown")}catch(error:Throwable){t(error===failure&&badClick.calls==1,"native selection failure propagates once")}
 t(f.visible()=="changed locally","selection finally retains edit after native error")
 f.menu{
  f.render();t(f.visible()=="original","renderer nested within native menu does not prematurely apply override")
  val nested=Call(listOf(ak5.h4.Item(123),0),f.selector){t(f.visible()=="original","nested native selection still sees original");"nested"}
  f.engine.hooks.getValue("blackearstud.local_text.click").intercept(nested)
  t(nested.calls==1&&f.visible()=="original","inner native scope does not end outer text suspension");"native-menu"
 }
 t(f.visible()=="changed locally","outer scope reapplies override to freshly rebound binding")
 f.menu{f.text("native transformed text");"native-menu"}
 t(f.visible()=="native transformed text","native text transformation is not overwritten based only on old message identity")
 f.render();t(f.visible()=="changed locally","next verified rebind restores saved local edit")
 // Failed commit retains the previous confirmed edit, not an optimistic new value.
 f.select(f.menu(),0x42454d01);f.disk.fail=true;EditText.latest.text="uncommitted";AlertDialog.latest.positive.performClick();flush(f.runtime)
 t(f.visible()=="changed locally"&&f.disk.values==saved&&AlertDialog.latest.isShowing&&AlertDialog.latest.positive.isEnabled,"failed save leaves previous confirmed display/store and enables retry")
 AlertDialog.latest.dismiss();f.disk.fail=false
 // The worker runs after the user's view/account/identity may already have changed.
 f.select(f.menu(),0x42454d01);val release=f.gateWorker();EditText.latest.text="stale account";AlertDialog.latest.positive.performClick();w41.z1.account="another";release.countDown();flush(f.runtime)
 t(f.disk.values==saved,"account changed before queued persistence prevents stale-account write")
 f.render();t(f.visible()=="original","different account never displays previous account's edit")
 w41.z1.account="self";f.render();t(f.visible()=="changed locally","original account can bind its own still-saved edit")
 f.menu{f.msg.field_content="new server body";f.text("new server body");"native-menu"}
 t(f.visible()=="new server body"&&f.disk.values==saved,"real content identity change during menu is never overwritten with old edit")
 t(f.menu().items.isEmpty(),"changed content must be verified by renderer before module edit items return")
 f.render();t(f.visible()=="new server body","changed content hash is native until separately edited")
 f.msg.field_content="original";f.render();t(f.visible()=="changed locally","exact original identity retains saved override independent of menus")
 f.msg.field_msgId=222;f.msg.field_msgSvrId=999;f.msg.field_content="another row";f.render()
 t(f.visible()=="another row","recycled text node for different message never inherits override")
 f.msg.field_msgId=1;f.msg.field_msgSvrId=99;f.msg.field_content="original";f.render();t(f.visible()=="changed locally","scroll-away/back rebind of exact saved message remains edited")
 f.select(f.menu(),0x42454d01);val contentGate=f.gateWorker();EditText.latest.text="stale content";AlertDialog.latest.positive.performClick();f.msg.field_content="changed before commit";contentGate.countDown();flush(f.runtime)
 t(f.disk.values==saved,"queued save rechecks original content identity before changing local file")
 f.msg.field_content="original";f.render();f.select(f.menu(),0x42454d01)
 f.options.values["local_message_edit_enabled"]=false;f.options.listener?.onSharedPreferenceChanged(f.options,"local_message_edit_enabled");android.os.Handler.drain()
 t(!AlertDialog.latest.isShowing&&f.visible()=="original"&&f.disk.values==saved,"feature off explicitly restores display and dismisses editor without deleting saved override")
 f.options.values["local_message_edit_enabled"]=true;f.render();t(f.visible()=="changed locally","reenabling and verified rebind reuses only matching saved edit")
 f.select(f.menu(),0x42454d02);AlertDialog.latest.positive.performClick();flush(f.runtime)
 t(f.visible()=="original"&&f.disk.values.isEmpty()&&f.msg.field_content=="original","only confirmed restore removes override and restores original")
 f.menu();f.render();t(f.visible()=="original"&&f.disk.values.isEmpty(),"restored message stays original through later menus and rebinds")
 // Native MMNeat text and quote-57 reply have the same ownership boundary as plain TextView.
 f=Fixture(true);f.edit("neat changed");repeat(3){f.menu();t(f.visible()=="neat changed","MMNeat text keeps edit after repeated menu cancellation")}
 f.render();t(f.visible()=="neat changed"&&f.msg.field_content=="original","native neat setter does not change native message")
 f=Fixture();f.msg.field_type=49;f.msg.field_content="<appmsg><type>57</type><title>reply</title><refermsg><content>quoted original</content></refermsg></appmsg>"
 val quote=TextView(f.activity).apply{text="quoted original"};f.root.addView(quote);f.render("reply");f.edit("new reply")
 repeat(2){f.menu();t(f.visible()=="new reply"&&quote.text.toString()=="quoted original","quote-57 changes only main reply, not quoted history")}
 val quoteRaw=f.msg.field_content;t(quoteRaw.contains("<title>reply</title>")&&quoteRaw.contains("quoted original"),"quote protobuf/XML is never rewritten")
 f.msg.field_content="<appmsg><type>2000</type><title>999.00</title></appmsg>";f.render("999.00")
 t(f.visible()=="999.00"&&f.menu().items.isEmpty(),"payment/transfer amount-state payload never acquires editing menu or saved text")
 f.msg.field_type=436207665;f.msg.field_content="receipt amount 888";f.render();t(f.menu().items.isEmpty(),"receipt specialized message type remains native")
 t(f.reports.none{it.contains("new reply")||it.contains("original")||it.contains("friend")},"runtime diagnostics remain content-free")
}
private fun flush(runtime:LocalMessageEditRuntime){val f=runtime.javaClass.getDeclaredField("worker").apply{isAccessible=true};val latch=java.util.concurrent.CountDownLatch(1);(f.get(runtime)as java.util.concurrent.Executor).execute{latch.countDown()};check(latch.await(5,java.util.concurrent.TimeUnit.SECONDS));android.os.Handler.drain()}
fun main(){
 val e=Engine();val options=Pref();val disk=Pref();val app=Application().apply{this.disk=disk};val reports=mutableListOf<String>()
  val runtime=LocalMessageEditRuntime(e,app,options,LocalMessageTimeStore(app),{}, {m,_->reports+=m});runtime.install(ClassLoader.getSystemClassLoader());flush(runtime)
 t(e.hooks.size==3);runtime.install(ClassLoader.getSystemClassLoader());t(e.hooks.size==3)
 val activity=Activity();val msg=com.tencent.mm.storage.f9();val label=TextView(activity).apply{text="original"}
 val root=ViewGroup(activity).apply{addView(label)};val holder=qw5.s0().apply{itemView=root}
 val wrapper=qm5.d().apply{d=xn5.a().apply{b=msg}};val tag=com.tencent.mm.ui.chatting.viewitems.ws().apply{message=msg};val pressed=View(activity).apply{this.tag=tag};val selector=com.tencent.mm.ui.chatting.viewitems.r0().apply{d=tag}
 fun render(){val c=Call(listOf(holder,wrapper,0,0,false,emptyList<Any>())){label.text="original";"native"};t(e.hooks.getValue("blackearstud.local_text.render").intercept(c)=="native");t(c.calls==1)}
 fun menu():ak5.h4{val m=ak5.h4();val c=Call(listOf(m,pressed,Unit)){"created"};t(e.hooks.getValue("blackearstud.local_text.menu").intercept(c)=="created");t(c.calls==1);return m}
 render();t(menu().items.isEmpty())
 options.values["local_message_edit_enabled"]=true;render();val m=menu();t(m.items.size==1);t(disk.values.isEmpty())
 val edit=m.findItem(0x42454d01);val click=Call(listOf(edit,0),selector);e.hooks.getValue("blackearstud.local_text.click").intercept(click);t(click.calls==0);t(AlertDialog.latest.isShowing)
 AlertDialog.latest.dismiss();t(disk.values.isEmpty());t(msg.field_content=="original")
 val m2=menu();e.hooks.getValue("blackearstud.local_text.click").intercept(Call(listOf(m2.findItem(0x42454d01),0),selector))
 EditText.latest.text="changed locally";AlertDialog.latest.positive.performClick();flush(runtime)
 t(disk.values.size==1);t(label.text.toString()=="changed locally");t(msg.field_content=="original")
 render();t(label.text.toString()=="changed locally")
 val m3=menu();t(label.text.toString()=="changed locally");t(m3.items.size==2)
 val restore=Call(listOf(m3.findItem(0x42454d02),0),selector);e.hooks.getValue("blackearstud.local_text.click").intercept(restore);t(restore.calls==0)
 AlertDialog.latest.positive.performClick();flush(runtime);t(disk.values.isEmpty());t(label.text.toString()=="original")
 val native=Call(listOf(ak5.h4.Item(123),0)){"unchanged"};t(e.hooks.getValue("blackearstud.local_text.click").intercept(native)=="unchanged");t(native.calls==1)
 val thrown=IllegalStateException("native");val bad=Call(listOf(ak5.h4.Item(123),0)){throw thrown}
 try{e.hooks.getValue("blackearstud.local_text.click").intercept(bad);error("not thrown")}catch(error:Throwable){t(error===thrown)};t(bad.calls==1)
 // Save failure does not publish an optimistic replacement.
 render();val mf=menu();e.hooks.getValue("blackearstud.local_text.click").intercept(Call(listOf(mf.findItem(0x42454d01),0),selector))
 disk.fail=true;EditText.latest.text="must not apply";AlertDialog.latest.positive.performClick();flush(runtime)
 t(disk.values.isEmpty());t(label.text.toString()=="original");t(AlertDialog.latest.isShowing);AlertDialog.latest.dismiss();disk.fail=false
 // Changing account while the editor is open prevents persistence under the old account.
 render();val ma=menu();e.hooks.getValue("blackearstud.local_text.click").intercept(Call(listOf(ma.findItem(0x42454d01),0),selector))
 w41.z1.account="another";EditText.latest.text="wrong account";AlertDialog.latest.positive.performClick();flush(runtime);t(disk.values.isEmpty());w41.z1.account="self"
 // A forged callback owner with a different selected message cannot consume our item.
 render();val mg=menu();val other=com.tencent.mm.ui.chatting.viewitems.r0().apply{d=com.tencent.mm.ui.chatting.viewitems.ws().apply{message=com.tencent.mm.storage.f9().apply{field_msgId=222}}}
 val spoof=Call(listOf(mg.findItem(0x42454d01),0),other){"native"};t(e.hooks.getValue("blackearstud.local_text.click").intercept(spoof)=="native");t(spoof.calls==1)
 // Transfers have no eligible source or menu. Existing native message data is unchanged.
 msg.field_type=49;msg.field_content="<appmsg><type>2000</type><title>amount</title></appmsg>";render();t(menu().items.isEmpty())
 msg.field_type=49;msg.field_content="<appmsg><type>57</type><title>reply</title><refermsg><content>quoted</content></refermsg></appmsg>"
 val quoteCall=Call(listOf(holder,wrapper,0,0,false,emptyList<Any>())){label.text="reply";"native"};e.hooks.getValue("blackearstud.local_text.render").intercept(quoteCall)
 t(quoteCall.calls==1);t(menu().items.size==1);t(msg.field_content.contains("<refermsg>"))
 msg.field_type=1;msg.field_content="original";options.values["local_message_edit_enabled"]=false
 options.listener?.onSharedPreferenceChanged(options,"local_message_edit_enabled");render();t(menu().items.isEmpty());t(msg.field_content=="original")
 t(reports.none{it.contains("changed locally")||it.contains("original")||it.contains("friend")})
 stability()
 println("PASS $checks real LocalMessageEditRuntime callback JVM assertions (queued-main Android/native ABI substitutes)")
}''')
 cp=':'.join([str(classes),stdlib,annotations]);ccp=':'.join([compiler,stdlib,coroutines,annotations,reflect])
 subprocess.run(['java','-cp',ccp,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21','-classpath',cp,'-d',str(classes),str(runtime),str(rules),str(time_store),str(test)],check=True)
 subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.RuntimeTestKt'],check=True)
print('BOUNDARY: Runtime callbacks use schematic View/menu/Dialog/disk substitutes, not Android or WeChat.')
