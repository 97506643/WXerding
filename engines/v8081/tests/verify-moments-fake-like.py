#!/usr/bin/env python3
"""Real local-like runtime/picker/rules with bounded native/Android JVM substitutes; no device/network/Gradle."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',required=True,type=Path)
p.add_argument('--api-jar',type=Path)
p.add_argument('--android-jar',type=Path)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
base=root/'app/src/main/java/com/luckycry/blackearstud'
actual=[base/'core/MomentsFakeLikeRules.kt',base/'xposed/MomentsContactPicker.kt',base/'xposed/MomentsFakeLikeRuntime.kt',base/'xposed/MomentsFakeLikeUiRefresh.kt']
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');annotations=jar('org.jetbrains','annotations','13.0')
compiler=[ 'java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,annotations,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
with tempfile.TemporaryDirectory(prefix='blackearstud-moments-fake-') as temp:
 work=Path(temp);src=work/'src';classes=work/'classes';classes.mkdir()
 def put(n,s):
  f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);return f
 if a.api_jar and a.android_jar:
  real=work/'real';real.mkdir();subprocess.run(compiler+['-classpath',':'.join(map(str,[a.api_jar,a.android_jar,stdlib,annotations])),'-d',str(real)]+list(map(str,actual+[base/'ui/MomentsContactSelectionDialog.kt'])),check=True);print('PASS real API102/SDK compile (including real contact selection dialog)')
 stubs={
 'android/content/SharedPreferences.java':'''package android.content;import java.util.*;public interface SharedPreferences{Map<String,?> getAll();boolean getBoolean(String k,boolean d);int getInt(String k,int d);String getString(String k,String d);Editor edit();interface Editor{Editor putString(String k,String v);Editor remove(String k);boolean commit();}}''',
 'android/content/MemoryPrefs.java':'''package android.content;import java.util.*;public class MemoryPrefs implements SharedPreferences{public final Map<String,Object> values=new java.util.concurrent.ConcurrentHashMap<>();public boolean fail;public int commits;public Map<String,?> getAll(){return new HashMap<>(values);}public boolean getBoolean(String k,boolean d){return values.containsKey(k)?(Boolean)values.get(k):d;}public int getInt(String k,int d){return values.containsKey(k)?(Integer)values.get(k):d;}public String getString(String k,String d){return values.containsKey(k)?(String)values.get(k):d;}public Editor edit(){return new Editor(){Map<String,String> puts=new HashMap<>();Set<String> removals=new HashSet<>();public Editor putString(String k,String v){puts.put(k,v);return this;}public Editor remove(String k){removals.add(k);return this;}public boolean commit(){commits++;if(fail)return false;for(String k:removals)values.remove(k);values.putAll(puts);return true;}};}}''',
 'android/content/Context.java':'''package android.content;public class Context{public static final int MODE_PRIVATE=0;public final MemoryPrefs disk=new MemoryPrefs();public SharedPreferences getSharedPreferences(String n,int m){return disk;}}''',
 'android/content/DialogInterface.java':'''package android.content;public interface DialogInterface{interface OnClickListener{void onClick(DialogInterface d,int i);}interface OnMultiChoiceClickListener{void onClick(DialogInterface d,int i,boolean v);}}''',
 'android/app/Activity.java':'''package android.app;public class Activity extends android.content.Context{public boolean finishing,destroyed;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}}''',
 'android/app/Application.java':'package android.app;public class Application extends android.content.Context{}',
 'android/app/AlertDialog.java':'''package android.app;import android.content.*;public class AlertDialog{public static int shows;public static DialogInterface.OnClickListener positive;public static class Builder{public Builder(Activity a){}public Builder setTitle(String s){return this;}public Builder setMultiChoiceItems(String[] s,boolean[] b,DialogInterface.OnMultiChoiceClickListener l){return this;}public Builder setNegativeButton(String s,DialogInterface.OnClickListener l){return this;}public Builder setPositiveButton(String s,DialogInterface.OnClickListener l){positive=l;return this;}public AlertDialog show(){shows++;return new AlertDialog();}}}''',
 'android/os/Looper.java':'package android.os;public class Looper{private static final Looper MAIN=new Looper();public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return MAIN;}}',
 'android/os/Handler.java':'package android.os;public class Handler{public static boolean defer,reject;public static final java.util.Queue<Runnable> queue=new java.util.concurrent.ConcurrentLinkedQueue<>();public Handler(Looper l){}public boolean post(Runnable r){if(reject)return false;if(defer)queue.add(r);else r.run();return true;}public static void drain(){Runnable r;while((r=queue.poll())!=null)r.run();}}',
 'android/view/View.java':'package android.view;public class View{}',
 'android/widget/ImageView.java':'package android.widget;public class ImageView extends android.view.View {}',
 'android/view/MenuItem.java':'''package android.view;public interface MenuItem{int getItemId();MenuItem setOnMenuItemClickListener(OnMenuItemClickListener l);interface OnMenuItemClickListener{boolean onMenuItemClick(MenuItem i);}}''',
 'android/view/ContextMenu.java':'''package android.view;public interface ContextMenu{interface ContextMenuInfo{}MenuItem findItem(int i);MenuItem add(int g,int id,int order,CharSequence s);}''',
 'android/widget/Toast.java':'package android.widget;import android.content.Context;public class Toast{public static final int LENGTH_SHORT=0,LENGTH_LONG=1;public static Toast makeText(Context c,CharSequence t,int d){return new Toast();}public void show(){}}',
 'android/database/Cursor.java':'''package android.database;public interface Cursor{int getColumnIndexOrThrow(String s);boolean moveToNext();String getString(int i);int getInt(int i);void close();}''',
 'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.*;public interface XposedInterface{HookBuilder hook(Executable e);default boolean deoptimize(Executable e){return true;}interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object>getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[] args)throws Throwable;}}''',
 'com/tencent/mm/protobuf/f.java':'''package com.tencent.mm.protobuf;import java.io.*;public class f implements Serializable{public byte[] toByteArray(){try{ByteArrayOutputStream b=new ByteArrayOutputStream();new ObjectOutputStream(b).writeObject(this);return b.toByteArray();}catch(Exception e){throw new RuntimeException(e);}}public f parseFrom(byte[] b){try{return(f)new ObjectInputStream(new ByteArrayInputStream(b)).readObject();}catch(Exception e){throw new RuntimeException(e);}}}''',
 'gd5/mg6.java':'package gd5;public class mg6 extends com.tencent.mm.protobuf.f{public String d="",e="";public int g,i;}',
 'lm/ua.java':'package lm;public class ua{public long field_snsId;public String field_userName="self";public int field_localFlag,field_sourceType=2;}',
 'com/tencent/mm/plugin/sns/storage/SnsInfo.java':'package com.tencent.mm.plugin.sns.storage;public class SnsInfo extends lm.ua{public boolean ad;public boolean isAd(){return ad;}}',
 'com/tencent/mm/protocal/protobuf/SnsObject.java':'package com.tencent.mm.protocal.protobuf;import java.util.*;public class SnsObject extends com.tencent.mm.protobuf.f{public long Id;public int LikeCount,LikeUserListCount;public LinkedList<gd5.mg6> LikeUserList=new LinkedList<>();public String CommentContent="REAL_COMMENT";}',
 'com/tencent/mm/protocal/protobuf/TimeLineObject.java':'package com.tencent.mm.protocal.protobuf;public class TimeLineObject{}',
 'com/tencent/mm/plugin/sns/ui/bu.java':'package com.tencent.mm.plugin.sns.ui;public class bu{}',
 'com/tencent/mm/plugin/sns/ui/ou.java':'package com.tencent.mm.plugin.sns.ui;public class ou{}',
 'com/tencent/mm/storage/e8.java':'package com.tencent.mm.storage;public interface e8{}',
 'com/tencent/mm/plugin/sns/data/a1.java':'''package com.tencent.mm.plugin.sns.data;import java.util.*;public class a1{public static com.tencent.mm.plugin.sns.ui.ou F0(com.tencent.mm.plugin.sns.storage.SnsInfo i,com.tencent.mm.protocal.protobuf.SnsObject s,android.content.Context c,com.tencent.mm.plugin.sns.ui.bu b,boolean v,com.tencent.mm.storage.e8 e,String u,Map m,Map n,List l){return new com.tencent.mm.plugin.sns.ui.ou();}}''',
 'com/tencent/mm/plugin/sns/ui/listener/c.java':'''package com.tencent.mm.plugin.sns.ui.listener;public class c{public android.app.Activity h;public void e(android.view.View v,String id,com.tencent.mm.protocal.protobuf.TimeLineObject t){}public void onMMMenuItemSelected(android.view.MenuItem i,int p){}}''',
 'com/tencent/mm/plugin/sns/ui/listener/h1.java':'''package com.tencent.mm.plugin.sns.ui.listener;public class h1{public void onCreateContextMenu(android.view.ContextMenu m,android.view.View v,android.view.ContextMenu.ContextMenuInfo i){}}''',
 'com/tencent/mm/plugin/sns/model/p4.java':'package com.tencent.mm.plugin.sns.model;public class p4{public static final com.tencent.mm.plugin.sns.storage.f2 STORE=new com.tencent.mm.plugin.sns.storage.f2();public static com.tencent.mm.plugin.sns.storage.f2 mk(){return STORE;}}',
 'com/tencent/mm/plugin/sns/storage/f2.java':'package com.tencent.mm.plugin.sns.storage;public class f2{public SnsInfo info;public SnsInfo I2(String id){return info;}}',
 'w41/z1.java':'package w41;public class z1{public static String account="self";public static String u(){return account;}}',
 'androidx/lifecycle/c1.java':'package androidx.lifecycle;public class c1 {}',
 'com/tencent/mm/sdk/storage/mvvm/MvvmStorage.java':'package com.tencent.mm.sdk.storage.mvvm;public class MvvmStorage {}',
 'cq0/k.java':'package cq0;public class k extends androidx.lifecycle.c1 {public static final i h=new i();public com.tencent.mm.sdk.storage.mvvm.MvvmStorage K7(Class<?> c){return el4.g.STORE;}}',
 'cq0/i.java':'package cq0;public class i {public androidx.lifecycle.c1 a(Class<?> c){return new el4.h();}}',
 'el4/h.java':'package el4;public class h extends cq0.k {}',
 'jg5/b.java':'package jg5;public class b {public static final b d=new b();}',
 'lm/t6.java':'package lm;public class t6 {public long sns;public String owner="self";public long x0(){return sns;}public String getUserName(){return owner;}}',
 'pv5/b.java':'package pv5;public class b {}',
 'pv5/c.java':'package pv5;import java.util.*;public class c {public final List<Object> values;public c(List<?> l,b b){values=new ArrayList<>(l);}public Object a(int i){return values.get(i);}public int b(){return values.size();}}',
 'vv5/j.java':'package vv5;public class j {public final Object[] values;public j(Object...v){values=v;}public Object a(int i){return values[i];}public static d e(Object a,Object b,Object c,Object d){return new d(a,b,c,d);}}',
 'vv5/d.java':'package vv5;public class d extends j {public d(Object...v){super(v);}}',
 'cl4/p.java':'''package cl4;public class p extends lm.t6 {public long d2;public boolean ad;public int reads;public com.tencent.mm.plugin.sns.storage.SnsInfo record;public pv5.c cached=new pv5.c(java.util.List.of(),null);public boolean isAd(){return ad;}public com.tencent.mm.plugin.sns.storage.SnsInfo Y0(){return record;}public pv5.c R0(){reads++;return cached;}}''',
 'el4/g.java':'''package el4;public class g extends com.tencent.mm.sdk.storage.mvvm.MvvmStorage {public static final g STORE=new g();public static int finds,events;public static cl4.p last;public static boolean failFind,failEventBefore,failEventAfter;public cl4.p T7(long id){finds++;if(failFind)throw new IllegalStateException("private-find");com.tencent.mm.plugin.sns.storage.SnsInfo i=com.tencent.mm.plugin.sns.model.p4.STORE.info;if(i==null||i.field_snsId!=id)return null;com.tencent.mm.plugin.sns.storage.SnsInfo fresh=new com.tencent.mm.plugin.sns.storage.SnsInfo();fresh.field_snsId=i.field_snsId;fresh.field_userName=i.field_userName;fresh.field_localFlag=i.field_localFlag;fresh.field_sourceType=i.field_sourceType;fresh.ad=i.ad;cl4.p p=new cl4.p();p.sns=id;p.owner=i.field_userName;p.record=fresh;return p;}public void a8(cl4.p p,jg5.b b){if(b!=jg5.b.d)throw new AssertionError();if(failEventBefore)throw new IllegalStateException("private-before");last=p;events++;if(failEventAfter)throw new IllegalStateException("private-after");}public static void reset(){finds=events=0;last=null;failFind=failEventBefore=failEventAfter=false;}}''',
 'qw5/s0.java':'package qw5;public class s0 {}',
 'qw5/c.java':'package qw5;public class c {}',
 'el4/b.java':'package el4;public class b {}',
 'yk4/o2.java':'package yk4;public class o2 {public void q(){}}',
 'yk4/d1.java':'package yk4;public class d1 {public static Object H(d1 d,qw5.s0 h,el4.b b,int i,boolean f,kotlin.coroutines.Continuation c){return null;}}',
 'com/tencent/mm/plugin/sns/ui/improve/view/ImproveInteractionLayout.java':'package com.tencent.mm.plugin.sns.ui.improve.view;public class ImproveInteractionLayout {private final void setupLikeLayout(cl4.p p){}private final void setupDivider(cl4.p p){}}',
 'com/tencent/mm/plugin/sns/ui/improve/component/y0.java':'package com.tencent.mm.plugin.sns.ui.improve.component;public class y0 {public void h(qw5.s0 s,qw5.c c,int a,int b,boolean f,java.util.List l){}}',
 'com/tencent/mm/plugin/sns/ui/wsfold/u0.java':'package com.tencent.mm.plugin.sns.ui.wsfold;public class u0 {public void h(qw5.s0 s,qw5.c c,int a,int b,boolean f,java.util.List l){}}',
 'gp3/c4.java':'package gp3;public interface c4{}',
 'gg5/k0.java':'package gg5;public interface k0{android.database.Cursor B(String sql,String[] args);}',
 'com/tencent/mm/storage/k4.java':'package com.tencent.mm.storage;public class k4{public gg5.k0 d;}',
 'com/tencent/mm/plugin/messenger/foundation/h2.java':'package com.tencent.mm.plugin.messenger.foundation;public class h2{public com.tencent.mm.storage.k4 contacts=new com.tencent.mm.storage.k4();public com.tencent.mm.storage.k4 Fj(){return contacts;}}',
 'zp0/j1.java':'package zp0;public class j1{public static com.tencent.mm.plugin.messenger.foundation.h2 service=new com.tencent.mm.plugin.messenger.foundation.h2();public static Object v(Class c){return service;}}',
 }
 for n,s in stubs.items():put(n,s)
 subprocess.run(['javac','-classpath',stdlib,'-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 # The native UI is SDK-compiled above and separately checked by verify-contact-picker-ui.
 # This bridge substitute retains original account/async/metadata callback coverage.
 picker_ui=put('PickerUi.kt',r'''package com.luckycry.blackearstud.ui
import android.app.Activity
import android.app.AlertDialog
import android.widget.ImageView
import com.luckycry.blackearstud.core.MomentsFakeLikeRules
internal object MomentsContactSelectionDialog {
 fun show(activity:Activity,candidates:List<MomentsFakeLikeRules.Like>,initial:Set<String>,
  bindAvatar:(ImageView,MomentsFakeLikeRules.Like)->Unit,isCurrent:()->Boolean,onSelected:(Set<String>)->Unit) {
  if(!isCurrent()||activity.isFinishing||activity.isDestroyed)return
  val selected=initial.toMutableSet()
  AlertDialog.Builder(activity).setTitle("选择联系人")
   .setMultiChoiceItems(candidates.map{it.name}.toTypedArray(),candidates.map{it.id in selected}.toBooleanArray()){_,i,v->
    if(isCurrent())candidates.getOrNull(i)?.let{if(v)selected.add(it.id)else selected.remove(it.id)}
   }.setNegativeButton("取消",null).setPositiveButton("确定"){_,_->
    if(isCurrent()&&!activity.isFinishing&&!activity.isDestroyed&&selected.size<=500)onSelected(selected.toSet())
   }.show()
 }
}''')
 test=put('MomentsTest.kt',r'''package com.luckycry.blackearstud.xposed
import android.app.*
import android.content.*
import android.view.*
import com.luckycry.blackearstud.core.MomentsFakeLikeRules as R
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.security.MessageDigest
import java.io.*
import java.util.Base64
private var checks=0
private fun ck(v:Boolean){check(v){"case $checks"};checks++}
private class Engine:X{
 val hooks=linkedMapOf<String,X.Hooker>();val deoptimized=mutableListOf<Executable>();var installs=0;var failAt=-1
  override fun deoptimize(e:Executable):Boolean{deoptimized.add(e);return true;}
 override fun hook(e:Executable)=object:X.HookBuilder{var id="";override fun setId(s:String):X.HookBuilder{id=s;return this}
 override fun intercept(h:X.Hooker):X.HookHandle{if(installs++==failAt)error("HOOK_SECRET");hooks[id]=h;return object:X.HookHandle{override fun unhook(){hooks.remove(id)}}}}
}
private class Call(val values:List<Any?>,val owner:Any?=null,val action:(List<Any?>)->Any?={Any()}):X.Chain{
 var calls=0;var replacement:Array<Any?>?=null
 override fun getArgs()=values;override fun getThisObject()=owner
 override fun proceed():Any?{calls++;return action(values)}
 override fun proceed(a:Array<Any?>):Any?{replacement=a;calls++;return action(a.toList())}
}
private fun hash(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it.toInt()and 255)}
private fun encoded(l:List<R.Like>):String{val b=ByteArrayOutputStream();DataOutputStream(b).use{o->o.writeLong(System.currentTimeMillis());o.writeInt(l.size);l.forEach{o.writeUTF(it.id);o.writeUTF(it.name);o.writeBoolean(it.friend)}};return Base64.getEncoder().encodeToString(b.toByteArray())}
private class Item(val id:Int):MenuItem{var callback:MenuItem.OnMenuItemClickListener?=null;override fun getItemId()=id;override fun setOnMenuItemClickListener(l:MenuItem.OnMenuItemClickListener):MenuItem{callback=l;return this};override fun hashCode()=id;override fun equals(other:Any?)=other is Item&&other.id==id}
private class Menu:ContextMenu{val items=linkedMapOf<Int,Item>();override fun findItem(i:Int)=items[i];override fun add(g:Int,id:Int,o:Int,s:CharSequence):MenuItem=Item(id).also{items[id]=it}}
fun main(){
 val loader=ClassLoader.getSystemClassLoader();val app=Application();val prefs=MemoryPrefs();val engine=Engine();val logs=mutableListOf<String>()
 val likes=listOf(R.Like("alice","Alice"),R.Like("bob","Bob"),R.Like("charlie","Charlie",false),R.Like("self","Me"),R.Like("excluded","Excluded"))
 app.disk.values[hash("self")+":7"]=encoded(likes)
 app.disk.values[hash("other")+":8"]=encoded(listOf(R.Like("other_friend","Other")))
 val runtime=MomentsFakeLikeRuntime(engine,app,prefs){m,t->ck(t==null);logs+=m}
 runtime.install(loader);runtime.install(loader);ck(engine.hooks.size==5);ck(engine.deoptimized.size==6);ck(engine.deoptimized.none{it.name in setOf("doScene","A5","a1","R0")})
 // Deterministically complete initialization without sleeping/polling a background job.
 w41.z1.account="unrelated";ck(runtime.clearLocalLikes());w41.z1.account="self"
 val source=com.tencent.mm.protocal.protobuf.SnsObject().apply{Id=7;LikeCount=4;LikeUserListCount=1;LikeUserList.add(gd5.mg6().apply{d="alice";e="REAL";g=1})}
 val info=com.tencent.mm.plugin.sns.storage.SnsInfo().apply{field_snsId=7}
 fun args(i:Any?=info,s:Any?=source)=listOf(i,s,app,com.tencent.mm.plugin.sns.ui.bu(),false,null,"self",emptyMap<String,String>(),emptyMap<String,String>(),emptyList<String>())
 val original=source.toByteArray();val realNode=source.LikeUserList[0]
 ck(runtime.merge(args())==null)
 prefs.values["moments_fake_like_enabled"]="WRONG_BOOLEAN_SECRET";ck(runtime.merge(args())==null)
 prefs.values["moments_fake_like_enabled"]=true
 prefs.values["moments_fake_excluded"]="excluded"
 val copy=runtime.merge(args()) as com.tencent.mm.protocal.protobuf.SnsObject
 ck(copy!==source);ck(copy.LikeUserList.map{it.d}==listOf("alice","bob"));ck(copy.LikeCount==5&&copy.LikeUserListCount==2)
 ck(copy.CommentContent==source.CommentContent);ck(source.toByteArray().contentEquals(original));ck(source.LikeUserList[0]===realNode)
 source.LikeCount=Int.MAX_VALUE;ck((runtime.merge(args()) as com.tencent.mm.protocal.protobuf.SnsObject).LikeCount==Int.MAX_VALUE);source.LikeCount=4
 prefs.values["moments_fake_use_nonfriends"]=true
 ck((runtime.merge(args()) as com.tencent.mm.protocal.protobuf.SnsObject).LikeUserList.map{it.d}==listOf("alice","bob","charlie"))
 prefs.values["moments_fake_use_nonfriends"]=false
 for(bad in listOf(args(s=null),args(i=null),args(s="bad"),args().take(9))){ck(runtime.merge(bad)==null)}
 info.ad=true;ck(runtime.merge(args())==null);info.ad=false
 source.Id=8;ck(runtime.merge(args())==null);source.Id=7
 // Actual Improve lazy cache is independent of F0/ou.U: return a private wrapper every call.
 val display=engine.hooks.getValue("blackearstud.moments.fake_like.improve")
 val tuple=vv5.j.e("alice","REAL","native-remark","native-nickname")
 val cached=pv5.c(listOf(tuple),null)
 val model=cl4.p().apply{sns=7;owner="self";record=info;this.cached=cached}
 fun improved(m:cl4.p=model):pv5.c {val c=Call(emptyList(),m){m.R0()};val value=display.intercept(c);ck(c.calls==1);return value as pv5.c}
 var shown=improved();ck(shown!==cached&&shown.b()==2);ck((shown.a(1) as vv5.j).a(0)=="bob"&&(shown.a(1) as vv5.j).a(1)=="Bob")
 ck(shown.a(0)===tuple&&cached.b()==1&&model.cached===cached&&source.toByteArray().contentEquals(original))
 shown=improved();ck(shown.b()==2&&cached.b()==1);ck(model.reads==2)
 prefs.values["moments_fake_use_nonfriends"]=true;shown=improved();ck(shown.b()==3&&(shown.a(2) as vv5.j).a(0)=="charlie")
 prefs.values["moments_fake_use_nonfriends"]=false
 prefs.values["moments_fake_excluded"]="excluded\nbob";ck(improved()===cached);prefs.values["moments_fake_excluded"]="excluded"
 prefs.values["moments_fake_like_enabled"]=false;ck(improved()===cached);prefs.values["moments_fake_like_enabled"]=true
 w41.z1.account="other";ck(improved()===cached);w41.z1.account="self"
 model.ad=true;ck(improved()===cached);model.ad=false
 model.sns=9;ck(improved()===cached);model.sns=7
 model.owner="different";ck(improved()===cached);model.owner="self"
 info.field_localFlag=256;ck(improved()===cached);info.field_localFlag=0
 info.field_sourceType=0;ck(improved()===cached);info.field_sourceType=2
 model.cached=pv5.c(emptyList<Any>(),null);shown=improved();ck(shown.b()==2&&model.cached.b()==0);model.cached=cached
 val displayException=IllegalStateException("DISPLAY_NATIVE_SECRET");val failDisplay=Call(emptyList(),model){throw displayException}
 try{display.intercept(failDisplay);error("missing native exception")}catch(e:Throwable){ck(e===displayException)};ck(failDisplay.calls==1)
 val invalidModel=Call(emptyList(),"not-model"){cached};ck(display.intercept(invalidModel)===cached&&invalidModel.calls==1)
 val malformed=pv5.c(listOf("not-tuple"),null);val badTuple=Call(emptyList(),model){malformed};ck(display.intercept(badTuple)===malformed&&badTuple.calls==1)
 val action=engine.hooks.getValue("blackearstud.moments.fake_like.presentation")
 val call=Call(args()){values->ck(values[0]===info);ck(values[1]!==source);"native"}
 ck(action.intercept(call)=="native"&&call.calls==1&&call.replacement!=null)
 ck(source.toByteArray().contentEquals(original))
 val ex=IllegalStateException("NATIVE_SECRET");val throwing=Call(args()){throw ex}
 try{action.intercept(throwing);error("no throw")}catch(e:Throwable){ck(e===ex)};ck(throwing.calls==1)
 prefs.values["moments_fake_like_enabled"]=false
 val disabled=Call(args()){values->ck(values[1]===source);"off"};ck(action.intercept(disabled)=="off"&&disabled.replacement==null)
 prefs.values["moments_fake_like_enabled"]=true
 w41.z1.account="other";ck(runtime.merge(args())==null);ck(runtime.clearLocalLikes());ck(app.disk.values.containsKey(hash("self")+":7"));ck(!app.disk.values.containsKey(hash("other")+":8"));w41.z1.account="self"
 app.disk.fail=true;ck(!runtime.clearLocalLikes());ck(runtime.merge(args())!=null);app.disk.fail=false
 // Exact own-menu identity and disabled/wrong-account click never fall into native action.
 val selected=com.tencent.mm.plugin.sns.ui.listener.c().apply{h=Activity()};com.tencent.mm.plugin.sns.model.p4.STORE.info=info
 val menu=Menu().apply{items[1]=Item(1)};val create=engine.hooks.getValue("blackearstud.moments.fake_like.menu")
 val bind=engine.hooks.getValue("blackearstud.moments.fake_like.selected")
 val menuCall=Call(listOf(menu,View(),null),action={bind.intercept(Call(listOf(View(),"local7",com.tencent.mm.protocal.protobuf.TimeLineObject()),selected){null});null})
 create.intercept(menuCall);ck(menuCall.calls==1&&menu.items.size==2&&menu.items[1]!!.id==1)
 val own=menu.items.values.first{it.id!=1};val click=engine.hooks.getValue("blackearstud.moments.fake_like.click")
 val foreign=Call(listOf(Item(own.id),0),selected){"foreign"};ck(click.intercept(foreign)=="foreign"&&foreign.calls==1)
 prefs.values["moments_fake_like_enabled"]=false
 val owned=Call(listOf(own,0),selected){error("own reached native")};ck(click.intercept(owned)==null&&owned.calls==0)
 ck(click.intercept(owned)==null&&owned.calls==0);ck(own.callback!!.onMenuItemClick(own))
 val noMenu=Menu();create.intercept(Call(listOf(noMenu,View(),null)){null});ck(noMenu.items.isEmpty())
 prefs.values["moments_fake_like_enabled"]=true;prefs.values["moments_fake_hide_menu"]=true
 create.intercept(Call(listOf(noMenu,View(),null)){null});ck(noMenu.items.isEmpty());prefs.values["moments_fake_hide_menu"]=false
 ck(runtime.clearLocalLikes());ck(runtime.merge(args())==null);ck(source.toByteArray().contentEquals(original))
 for(n in 0..3){val broken=Engine().apply{failAt=n};try{MomentsFakeLikeRuntime(broken,app,prefs){_,_->}.install(loader);error("installed") }catch(_:IllegalStateException){};ck(broken.hooks.isEmpty())}
 // Actual local picker queries through the verified db field, closes cursor and filters roles/flags.
 var sql="";var closed=false
 val rows=listOf(arrayOf<Any>("friend","Remark","Nick",1,0,"enc"),arrayOf<Any>("cached","","Cache",0,0,""),arrayOf<Any>("gh_pub","","Pub",1,0,"enc"),arrayOf<Any>("weixin","","Sys",1,0,"enc"),arrayOf<Any>("blocked","","No",9,0,"enc"))
 zp0.j1.service.contacts.d=object:gg5.k0{override fun B(s:String,a:Array<String>?):android.database.Cursor{sql=s;var pos=-1;return object:android.database.Cursor{
 val cols=listOf("username","conRemark","nickname","type","verifyFlag","encryptUsername")
 override fun getColumnIndexOrThrow(s:String)=cols.indexOf(s).also{check(it>=0)};override fun moveToNext()= ++pos<rows.size
 override fun getString(i:Int)=rows[pos][i].toString();override fun getInt(i:Int)=rows[pos][i] as Int;override fun close(){closed=true}
 }}}
 val friends=MomentsContactPicker.load(loader,false);ck(friends.map{it.id}==listOf("friend"));ck(closed&&sql.endsWith("LIMIT 5000")&&"encryptUsername!=''" in sql)
 closed=false;val all=MomentsContactPicker.load(loader,true);ck(all.map{it.id}==listOf("friend","cached"));ck(closed&&all[0].name=="Remark"&&!all[1].friend)
 // Exercise the actual asynchronous automatic-selection/save path, then await its executor barrier (no polling).
 val automaticMenu=Menu()
 create.intercept(Call(listOf(automaticMenu,View(),null),action={bind.intercept(Call(listOf(View(),"local7",com.tencent.mm.protocal.protobuf.TimeLineObject()),selected){null});null}))
 prefs.values["moments_fake_auto_select"]=true;prefs.values["moments_fake_auto_count"]=1
 val automaticItem=automaticMenu.items.values.single()
 val eventsBeforeSave=el4.g.events
 ck(automaticItem.callback!!.onMenuItemClick(automaticItem))
 val executor=runtime.javaClass.getDeclaredField("worker").apply{isAccessible=true}.get(runtime) as java.util.concurrent.ThreadPoolExecutor
 executor.submit{}.get(10,java.util.concurrent.TimeUnit.SECONDS)
 ck(el4.g.events==eventsBeforeSave+1&&el4.g.last.sns==7L&&el4.g.last.owner=="self"&&el4.g.last.d2>0L)
 val automaticCopy=runtime.merge(args()) as com.tencent.mm.protocal.protobuf.SnsObject
 ck(automaticCopy.LikeUserList.map{it.d}==listOf("alice","friend"));ck(app.disk.values.containsKey(hash("self")+":7"))
 ck(source.toByteArray().contentEquals(original))
 prefs.values["moments_fake_excluded"]="friend"
 ck(runtime.merge(args())==null);prefs.values["moments_fake_excluded"]=""
 // Manual selection is interpreted against the real locally loaded allowlist, not arbitrary typed IDs.
 val targetClass=runtime.javaClass.declaredClasses.single{it.simpleName=="Target"}
 val targetConstructor=targetClass.declaredConstructors.single().apply{isAccessible=true}
 val target=targetConstructor.newInstance(hash("self"),7L,java.lang.ref.WeakReference(selected.h))
 val save=runtime.javaClass.getDeclaredMethod("saveSelection",targetClass,Set::class.java,Boolean::class.javaPrimitiveType,Boolean::class.javaPrimitiveType).apply{isAccessible=true}
 prefs.values["moments_fake_auto_select"]=false
 save.invoke(runtime,target,setOf("cached","not_in_contacts"),false,false)
 executor.submit{}.get(10,java.util.concurrent.TimeUnit.SECONDS);ck(runtime.merge(args())==null)
 prefs.values["moments_fake_use_nonfriends"]=true
 save.invoke(runtime,target,setOf("cached","not_in_contacts"),true,false)
 executor.submit{}.get(10,java.util.concurrent.TimeUnit.SECONDS)
 ck((runtime.merge(args()) as com.tencent.mm.protocal.protobuf.SnsObject).LikeUserList.map{it.d}==listOf("alice","cached"))
 app.disk.fail=true
 val beforeFailedSave=el4.g.events
 save.invoke(runtime,target,setOf("friend"),false,false);executor.submit{}.get(10,java.util.concurrent.TimeUnit.SECONDS)
 ck(el4.g.events==beforeFailedSave)
 ck((runtime.merge(args()) as com.tencent.mm.protocal.protobuf.SnsObject).LikeUserList.map{it.d}==listOf("alice","cached"));app.disk.fail=false
 val beforeClear=el4.g.events;val beforeClearStamp=el4.g.last.d2
 ck(runtime.clearLocalLikes());ck(runtime.merge(args())==null);ck(source.toByteArray().contentEquals(original))
 ck(el4.g.events==beforeClear+1&&el4.g.last.d2>beforeClearStamp&&model.cached===cached)
 ck(improved()===cached)
 // Independently exercise the bounded local UPDATE helper: it resolves a fresh record,
 // permits own posts, never writes the real record, coalesces, and fails closed.
 val refreshField=runtime.javaClass.getDeclaredField("uiRefresh").apply{isAccessible=true}
 val refresher=refreshField.get(runtime) as MomentsFakeLikeUiRefresh
 el4.g.reset();val realSource=info.field_sourceType;val realFlag=info.field_localFlag;val realBytes=info.field_snsId
 android.os.Handler.defer=true
 refresher.request("self",7);refresher.request("self",7)
 ck(el4.g.finds==0&&el4.g.events==0&&android.os.Handler.queue.size==1)
 android.os.Handler.drain();android.os.Handler.defer=false
 ck(el4.g.finds==1&&el4.g.events==1&&el4.g.last!!.sns==7L&&el4.g.last!!.owner=="self")
 ck(el4.g.last!!.record!==info&&el4.g.last!!.d2>0L&&info.field_snsId==realBytes&&info.field_sourceType==realSource&&info.field_localFlag==realFlag)
 val firstStamp=el4.g.last!!.d2;refresher.request("self",7)
 ck(el4.g.events==2&&el4.g.last!!.d2>firstStamp)
 val oldEvents=el4.g.events;refresher.request("self",999);ck(el4.g.events==oldEvents&&el4.g.finds==3)
 info.field_sourceType=0;refresher.request("self",7);ck(el4.g.events==oldEvents);info.field_sourceType=2
 info.field_localFlag=256;refresher.request("self",7);ck(el4.g.events==oldEvents);info.field_localFlag=0
 info.ad=true;refresher.request("self",7);ck(el4.g.events==oldEvents);info.ad=false
 w41.z1.account="other";refresher.request("self",7);ck(el4.g.events==oldEvents);w41.z1.account="self"
 prefs.values["moments_fake_like_enabled"]=false;refresher.request("self",7);ck(el4.g.events==oldEvents);prefs.values["moments_fake_like_enabled"]=true
 android.os.Handler.reject=true;refresher.request("self",7);android.os.Handler.reject=false;ck(android.os.Handler.queue.isEmpty())
 el4.g.failFind=true;android.os.Handler.defer=true;refresher.request("self",7);android.os.Handler.drain();android.os.Handler.defer=false;ck(el4.g.events==oldEvents);el4.g.failFind=false
 el4.g.failEventAfter=true;refresher.request("self",7);ck(el4.g.events==oldEvents+1);el4.g.failEventAfter=false
 // Account identity is captured before async load and checked after load, UI dispatch and confirmation.
 val pickerExecutor=MomentsContactPicker.javaClass.getDeclaredField("worker").apply{isAccessible=true}.get(MomentsContactPicker) as java.util.concurrent.ThreadPoolExecutor
 fun awaitPicker(){pickerExecutor.submit{}.get(10,java.util.concurrent.TimeUnit.SECONDS)}
 var selections=0;val pickerOwner=Activity();val goodDatabase=zp0.j1.service.contacts.d
 w41.z1.account="self";val beforeShows=AlertDialog.shows
 zp0.j1.service.contacts.d=object:gg5.k0{override fun B(s:String,a:Array<String>?):android.database.Cursor{
  val cursor=goodDatabase.B(s,a);w41.z1.account="switched_during_load";return cursor
 }}
 MomentsContactPicker.show(pickerOwner,loader,setOf("friend"),false){selections++};awaitPicker()
 ck(AlertDialog.shows==beforeShows&&selections==0)
 zp0.j1.service.contacts.d=goodDatabase;w41.z1.account="self"
 android.os.Handler.defer=true
 MomentsContactPicker.show(pickerOwner,loader,setOf("friend"),false){selections++};awaitPicker()
 ck(AlertDialog.shows==beforeShows&&!android.os.Handler.queue.isEmpty())
 w41.z1.account="switched_before_ui";android.os.Handler.drain();android.os.Handler.defer=false
 ck(AlertDialog.shows==beforeShows&&selections==0)
 w41.z1.account="self"
 MomentsContactPicker.show(pickerOwner,loader,setOf("friend"),false){selections++};awaitPicker()
 ck(AlertDialog.shows==beforeShows+1)
 w41.z1.account="switched_before_confirm";AlertDialog.positive.onClick(null,0);ck(selections==0)
 w41.z1.account="self"
 MomentsContactPicker.show(pickerOwner,loader,setOf("friend"),false){ck(it==setOf("friend"));selections++};awaitPicker()
 AlertDialog.positive.onClick(null,0);ck(selections==1)
 val shownHealthy=AlertDialog.shows;w41.z1.account=""
 MomentsContactPicker.show(pickerOwner,loader,emptySet(),false){selections++};awaitPicker()
 ck(AlertDialog.shows==shownHealthy&&selections==1);w41.z1.account="self"
 MomentsContactPicker.show(pickerOwner,loader,setOf("friend"),false){selections++};awaitPicker()
 pickerOwner.destroyed=true;AlertDialog.positive.onClick(null,0);ck(selections==1)
 for(non in listOf(false,true))for(auto in listOf(false,true))for(random in listOf(false,true)){
  val chosen=R.select(likes,setOf("bob","charlie","excluded","self"),setOf("excluded"),"self",non,random,auto,2)
  ck(chosen.size<=2);ck(chosen.none{it.id=="self"||it.id=="excluded"});ck(non||chosen.all{it.friend});ck(chosen.map{it.id}.distinct().size==chosen.size)
 }
 ck(R.added(setOf("alice"),likes,setOf("excluded"),"self").map{it.id}==listOf("bob","charlie"))
 for(id in listOf("","a b","room@chatroom","x@im.chatroom","gh_pub","bad\n"))ck(!R.id(id))
 ck(logs.none{ "NATIVE_SECRET" in it || "HOOK_SECRET" in it || "alice" in it || "local7" in it })
 println("PASS $checks real MomentsFakeLike runtime/picker/rules JVM assertions (substitutes, not WeChat/rendering)")
}''')
 runtime=':'.join([str(classes),stdlib,annotations]);subprocess.run(compiler+['-classpath',runtime,'-d',str(classes)]+list(map(str,actual))+[str(picker_ui),str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.MomentsTestKt'],check=True)
source='\n'.join(f.read_text() for f in actual)
for bad in ['setAttrBuf(', 'updateCachedNativeSnsInfo', 'HttpURLConnection','URL(','.sendLike(','.likeSns(', 'ContentValues','delete from']:
 assert bad not in source,bad
print('PASS no-server/no-native-like-storage-write source boundaries; metadata only, original models remain native')
