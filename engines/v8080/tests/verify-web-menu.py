#!/usr/bin/env python3
"""Real WebMenu runtime callbacks on explicit JVM substitutes + actual SDK/API compile.
No device execution, network, menus from a user session or real app launching.
"""
from pathlib import Path
import argparse, ast, hashlib, json, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path,required=True)
p.add_argument('--api-jar',type=Path,required=True)
a=p.parse_args();r=Path(__file__).resolve().parents[1]
java=r/'app/src/main/java/com/luckycry/blackearstud'
actual=[java/'xposed/WebMenuRuntime.kt',java/'core/WebMenuOrder.kt',java/'config/WebMenuOptions.kt']
before={str(f.relative_to(r)):hashlib.sha256(f.read_bytes()).hexdigest() for f in actual}
assert a.android_jar.is_file() and a.api_jar.is_file()
def jar(g,n,v):
 fs=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(fs)==1,(n,fs);return str(fs[0])
std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
cmd=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
'android/content/Context.java': 'package android.content;public class Context{}',
'android/content/ContextWrapper.java': 'package android.content;public class ContextWrapper extends Context{private Context base;public ContextWrapper(Context c){base=c;}public Context getBaseContext(){return base;}}',
'android/content/SharedPreferences.java': 'package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean d);}',
'android/content/pm/ActivityInfo.java': 'package android.content.pm;public class ActivityInfo{public String packageName;}',
'android/content/pm/ResolveInfo.java': 'package android.content.pm;public class ResolveInfo{public ActivityInfo activityInfo;}',
'android/os/Looper.java': 'package android.os;public class Looper{public static boolean main=true;private static final Looper MAIN=new Looper();public static Looper myLooper(){return main?MAIN:null;}public static Looper getMainLooper(){return MAIN;}}',
'android/view/View.java': 'package android.view;public class View{}',
'android/widget/AdapterView.java': 'package android.widget;public class AdapterView extends android.view.View{}',
'android/view/MenuItem.java': 'package android.view;public interface MenuItem{int getGroupId();int getItemId();CharSequence getTitle();}',
'androidx/recyclerview/widget/k3.java': 'package androidx.recyclerview.widget;public class k3{}',
'androidx/recyclerview/widget/f2.java': 'package androidx.recyclerview.widget;public class f2{public int notifications;public void notifyDataSetChanged(){notifications++;}}',
'androidx/recyclerview/widget/RecyclerView.java': 'package androidx.recyclerview.widget;public class RecyclerView extends android.view.View{public Object adapter;public Object getAdapter(){return adapter;}}',
'com/tencent/mm/plugin/webview/ui/tools/WebViewUI.java': 'package com.tencent.mm.plugin.webview.ui.tools;public class WebViewUI extends android.content.Context{}',
'ak5/i4.java': 'package ak5;public class i4 implements android.view.MenuItem{public static int titleReads;public int id,group;public i4(int i,int g){id=i;group=g;}public int getGroupId(){return group;}public int getItemId(){return id;}public CharSequence getTitle(){titleReads++;throw new AssertionError("PRIVATE-TITLE");}}',
'ak5/h4.java': 'package ak5;public class h4{public java.util.List<Object>d=new java.util.ArrayList<>();}',
'ak5/u4.java': 'package ak5;public interface u4{}',
'com/tencent/mm/pluginsdk/ui/otherway/x.java': 'package com.tencent.mm.pluginsdk.ui.otherway;public class x{public android.content.pm.ResolveInfo d;}',
'com/tencent/mm/pluginsdk/ui/otherway/w.java': 'package com.tencent.mm.pluginsdk.ui.otherway;public class w{public x d;public int kind=2;public int h(){return kind;}}',
'com/tencent/mm/pluginsdk/ui/otherway/g.java': 'package com.tencent.mm.pluginsdk.ui.otherway;public class g implements ak5.u4{public v d;}',
'com/tencent/mm/pluginsdk/ui/otherway/v.java': 'package com.tencent.mm.pluginsdk.ui.otherway;public class v{public android.content.Context a;public java.lang.ref.WeakReference<Object>g;public java.util.HashMap<Object,Object>m=new java.util.HashMap<>();public void f(com.tencent.mm.ui.widget.dialog.k0 s){}}',
'com/tencent/mm/ui/widget/dialog/k0.java': 'package com.tencent.mm.ui.widget.dialog;public class k0{public ak5.h4 L=new ak5.h4(),M=new ak5.h4(),N=new ak5.h4();public Object H1;public ak5.u4 t;public android.content.Context m;public l1 G1;public androidx.recyclerview.widget.RecyclerView R1;}',
'com/tencent/mm/ui/widget/dialog/l1.java': 'package com.tencent.mm.ui.widget.dialog;public class l1 extends androidx.recyclerview.widget.f2{public k0 h;public ak5.h4 g;public int getItemViewType(int i){return i;}public void onBindViewHolder(androidx.recyclerview.widget.k3 v,int i){}}',
'com/tencent/mm/ui/widget/dialog/u0.java': 'package com.tencent.mm.ui.widget.dialog;public class u0{public k0 d;public void onItemClick(android.widget.AdapterView a,android.view.View v,int p,long id){}}',
'com/tencent/mm/ui/widget/dialog/v0.java': 'package com.tencent.mm.ui.widget.dialog;public class v0{public k0 d;public boolean onItemLongClick(android.widget.AdapterView a,android.view.View v,int p,long id){return true;}}',
'fixture/WrongItem.java': 'package fixture;public class WrongItem extends ak5.i4{public WrongItem(){super(301,111);}}',
'fixture/ThrowingModels.java': 'package fixture;public class ThrowingModels extends java.util.HashMap<Object,Object>{public Object get(Object key){throw new IllegalStateException("PRIVATE-MODEL");}}',
'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;import java.lang.reflect.*;import java.util.*;public interface XposedInterface{HookBuilder hook(Executable m);interface HookBuilder{HookBuilder setId(String s);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object>getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[]a)throws Throwable;}}''',
}
test=r'''package com.luckycry.blackearstud.xposed
import android.content.*
import android.content.pm.*
import android.os.Looper
import com.luckycry.blackearstud.core.WebMenuOrder
import com.luckycry.blackearstud.config.WebMenuOptions
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.lang.ref.WeakReference
import com.tencent.mm.ui.widget.dialog.*
import com.tencent.mm.pluginsdk.ui.otherway.*
private var checks=0
private fun ok(v:Boolean,s:String){check(v){"$checks $s"};checks++}
private class Engine(val failAt:Int=0):X{
 val hooks=linkedMapOf<Executable,X.Hooker>();var attempts=0;var unhooks=0
 override fun hook(m:Executable):X.HookBuilder=object:X.HookBuilder{
  override fun setId(s:String)=this
  override fun intercept(h:X.Hooker):X.HookHandle{attempts++;if(attempts==failAt)throw IllegalStateException("PRIVATE-INSTALL");hooks[m]=h;return X.HookHandle{hooks.remove(m);unhooks++}}
 }
 fun call(name:String,owner:Any,args:List<Any?> = emptyList(),action:(List<Any?>)->Any?):Call{
  val c=Call(owner,args,action);val entry=hooks.entries.single{it.key.name==name&&it.key.declaringClass.isInstance(owner)};c.result=entry.value.intercept(c);return c
 }
}
private class Call(val owner:Any,val original:List<Any?>,val action:(List<Any?>)->Any?):X.Chain{
 var calls=0;var used:List<Any?>?=null;var result:Any?=null
 override fun getArgs()=original;override fun getThisObject()=owner
 override fun proceed():Any?{calls++;used=original;return action(original)}
 override fun proceed(args:Array<Any?>):Any?{calls++;used=args.toList();return action(args.toList())}
}
private class Fixture{
 val activity=com.tencent.mm.plugin.webview.ui.tools.WebViewUI()
 val owner=v();val sheet=k0();val callback=g();val adapter=l1();val click=u0();val long=v0()
 val jd=ak5.i4(301,111);val model=w();val nativeApp=x()
 init{
  owner.a=activity;owner.g=WeakReference<Any>(sheet);sheet.m=activity;callback.d=owner;sheet.t=callback
  repeat(3){sheet.L.d.add(ak5.i4(100+it,0))};sheet.M.d.add(ak5.i4(300,111));sheet.M.d.add(jd);sheet.M.d.add(ak5.i4(302,111))
  nativeApp.d=ResolveInfo().apply{activityInfo=ActivityInfo().apply{packageName="com.jingdong.app.mall"}};model.d=nativeApp;owner.m[301]=model
  adapter.h=sheet;adapter.g=sheet.L;sheet.G1=adapter;sheet.R1=androidx.recyclerview.widget.RecyclerView().apply{this.adapter=this@Fixture.adapter}
  click.d=sheet;long.d=sheet
 }
 fun register(e:Engine)=e.call("f",owner,listOf(sheet)){null}
 fun type(e:Engine,p:Int)=e.call("getItemViewType",adapter,listOf(p)){it[0]}
 fun click(e:Engine,p:Int)=e.call("onItemClick",click,listOf(null,android.view.View(),p,999L)){"native"}
}
fun main(){
 ok(!WebMenuOptions.jdFirst(SharedPreferences{k,d->ok(k==WebMenuOptions.KEY_JD_FIRST&&!d,"flag key and default false");d}),"preference disabled by default")
 ok(!WebMenuOptions.jdFirst(SharedPreferences{_,_->throw IllegalStateException("PRIVATE-PREF")}),"preference failure remains disabled")
 ok(WebMenuOptions.jdFirst(SharedPreferences{_,_->true}),"enabled preference true")
 for(total in 1..128){for(j in listOf(0,total/2,total-1).distinct()){
  val order=(0 until total).map{WebMenuOrder.nativePosition(it,total,j)}
  check(order.toSet()==(0 until total).toSet()&&order[0]==j&&order.drop(1)==(0 until total).filter{it!=j})
 }};ok(true,"all bounded menu sizes remain stable bijective permutations")
 ok(WebMenuOrder.nativePosition(-1,6,4)==-1&&WebMenuOrder.nativePosition(6,6,4)==6&&WebMenuOrder.nativePosition(0,129,4)==0,"out of range positions and size fail native unchanged")
 val logs=mutableListOf<String>();val e=Engine();val runtime=WebMenuRuntime(e){s,t->logs+=s+":"+t?.message};runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader());ok(e.hooks.size==5&&e.attempts==5,"five exact hooks installed once")
 val f=Fixture();val left=f.sheet.L;val right=f.sheet.M;val leftRows=left.d.toList();val rightRows=right.d.toList();val callback=f.sheet.t;val lower=f.sheet.N;val lowerMarker=Any();lower.d.add(lowerMarker);val lowerAdapter=Any();f.sheet.H1=lowerAdapter
 val reg=f.register(e);ok(reg.calls==1&&f.adapter.notifications==1,"registration proceeds native once and notifies active horizontal adapter once")
 val expected=listOf(4,0,1,2,3,5)
 for(i in 0..5){val c=f.type(e,i);ok(c.calls==1&&c.used==listOf(expected[i])&&c.result==expected[i],"type display $i uses original native slot")}
 for(i in 0..5){val holder=androidx.recyclerview.widget.k3();val c=e.call("onBindViewHolder",f.adapter,listOf(holder,i)){null};ok(c.calls==1&&c.used==listOf(holder,expected[i]),"bind display $i preserves holder and maps original slot")}
 for(i in 0..5){val c=f.click(e,i);ok(c.calls==1&&c.used!![2]==expected[i]&&c.used!![3]==expected[i].toLong(),"click display $i routes original position and long id")}
 for(i in 0..5){val c=e.call("onItemLongClick",f.long,listOf(null,android.view.View(),i,999L)){true};ok(c.calls==1&&c.used!![2]==expected[i]&&c.used!![3]==expected[i].toLong()&&c.result==true,"long display $i routes native slot and native result")}
 ok(f.sheet.L===left&&f.sheet.M===right&&left.d==leftRows&&right.d==rightRows&&f.sheet.t===callback,"menu objects rows IDs and callback not reordered or replaced")
 ok(f.sheet.N===lower&&lower.d.single()===lowerMarker&&f.sheet.H1===lowerAdapter,"lower H5 row and its adapter unchanged")
 ok(ak5.i4.titleReads==0&&f.adapter.notifications==1,"titles never read and binding does not repeatedly notify")
 val tail=f.type(e,6);val tailClick=f.click(e,6);ok(tail.used==listOf(6)&&tailClick.used!![2]==6&&tailClick.used!![3]==6L,"native extra tail slot is retained without permutation")
 // Each negative fixture is unsealed: absent authorization must leave native behavior untouched.
 fun nativeCase(label:String,mutate:(Fixture)->Unit){val q=Fixture();mutate(q);q.register(e);val c=q.type(e,0);ok(c.calls==1&&c.used==listOf(0),label)}
 nativeCase("non-WebView context rejected"){it.owner.a=Context();it.sheet.m=it.owner.a}
 nativeCase("different WebView activity identity rejected"){it.sheet.m=com.tencent.mm.plugin.webview.ui.tools.WebViewUI()}
 nativeCase("wrong owner weak sheet rejected"){it.owner.g=WeakReference<Any>(k0())}
 nativeCase("callback belongs to other owner rejected"){it.callback.d=v()}
 nativeCase("callback wrong native class rejected"){it.sheet.t=object:ak5.u4{}}
 nativeCase("wrong package rejected"){it.nativeApp.d.activityInfo.packageName="com.not.jd"}
 nativeCase("wrong model kind rejected"){it.model.kind=1}
 nativeCase("wrong item group rejected"){it.jd.group=0}
 nativeCase("null ResolveInfo activity rejected"){it.nativeApp.d.activityInfo=null}
 nativeCase("missing native model rejected"){it.owner.m.clear()}
 nativeCase("duplicate target row rejected"){it.sheet.M.d.add(it.jd)}
 nativeCase("empty base partition rejected"){it.sheet.L.d.clear()}
 nativeCase("bounded total over128 rejected"){repeat(129){_->it.sheet.L.d.add(ak5.i4(900,0))}}
 nativeCase("sheet G1 points at another adapter rejected"){it.sheet.G1=l1()}
 nativeCase("adapter g is not original L rejected"){it.adapter.g=ak5.h4()}
 nativeCase("recycler active adapter mismatch rejected"){it.sheet.R1.adapter=l1()}
 nativeCase("missing recycler rejected"){it.sheet.R1=null}
 val wrapped=Fixture();wrapped.owner.a=ContextWrapper(ContextWrapper(wrapped.activity));wrapped.sheet.m=ContextWrapper(wrapped.activity);wrapped.register(e);ok(wrapped.type(e,0).used==listOf(4),"bounded context wrappers resolve same WebView activity")
 val deep=Fixture();var ctx:Context=deep.activity;repeat(7){ctx=ContextWrapper(ctx)};deep.owner.a=ctx;deep.register(e);ok(deep.type(e,0).used==listOf(0),"overdeep context wrapper chain rejected")
 val thread=Fixture();Looper.main=false;thread.register(e);Looper.main=true;ok(thread.type(e,0).used==listOf(0),"off-main register does not activate mapping")
 // Once the layout was presented, stale input must not open a different action.
 val stale=Fixture();stale.register(e);stale.type(e,0);stale.sheet.M.d.reverse();val oldClick=stale.click(e,0);val oldLong=e.call("onItemLongClick",stale.long,listOf<Any?>(null,null,0,0L)){true}
 ok(oldClick.calls==0&&oldClick.result==null&&oldLong.calls==0&&oldLong.result==false,"sealed changed menu rejects click and long rather than unsafe native fallback: clickCalls=${oldClick.calls} result=${oldClick.result} longCalls=${oldLong.calls} result=${oldLong.result}")
 val invalid=Fixture();invalid.register(e);invalid.type(e,0);val invalidClick=invalid.click(e,-1);ok(invalidClick.calls==0,"sealed out-of-range input rejects native route")
 val foreignCb=Fixture();foreignCb.register(e);foreignCb.type(e,0);foreignCb.sheet.t=g().apply{d=foreignCb.owner};ok(foreignCb.click(e,0).calls==0,"sealed callback replacement rejects click")
 val nativeFailure=IllegalStateException("PRIVATE-NATIVE");var nativeCalls=0
 try{e.call("onBindViewHolder",f.adapter,listOf(androidx.recyclerview.widget.k3(),0)){nativeCalls++;throw nativeFailure};error("expected")}catch(t:Throwable){ok(t===nativeFailure&&nativeCalls==1,"native mapped bind exception propagates exactly once")}
 nativeCalls=0;try{e.call("f",Fixture().owner,listOf(k0())){nativeCalls++;throw nativeFailure};error("expected")}catch(t:Throwable){ok(t===nativeFailure&&nativeCalls==1,"registration native exception not swallowed or replayed")}
 val throwing=Fixture();throwing.owner.m=fixture.ThrowingModels();throwing.register(e);ok(throwing.type(e,0).used==listOf(0)&&logs.none{it.contains("PRIVATE")},"registration error reports only type no private message and leaves native route")
 for(failAt in 1..5){val broken=Engine(failAt);try{WebMenuRuntime(broken){_,_->}.install(ClassLoader.getSystemClassLoader());error("expected")}catch(_:IllegalStateException){};ok(broken.hooks.isEmpty()&&broken.unhooks==failAt-1,"partial install stage $failAt rolls back all previous handles")}
 // Cap uses a separate runtime and strong fixture references, never GC timing.
 val capEngine=Engine();val capRuntime=WebMenuRuntime(capEngine){_,_->};capRuntime.install(ClassLoader.getSystemClassLoader());val held=(0..16).map{Fixture()};held.forEach{it.register(capEngine)}
 ok(held[0].type(capEngine,0).used==listOf(4)&&held[15].type(capEngine,0).used==listOf(4)&&held[16].type(capEngine,0).used==listOf(0),"entry cap16 rejects seventeenth sheet without invalidating existing mappings")
 val sealedThrow=Fixture();val exEngine=Engine();WebMenuRuntime(exEngine){s,t->logs+=s+":"+t?.message}.install(ClassLoader.getSystemClassLoader());sealedThrow.register(exEngine);sealedThrow.type(exEngine,0);sealedThrow.owner.m=fixture.ThrowingModels()
 ok(sealedThrow.click(exEngine,0).calls==0,"sealed model exception fails closed rather than opening wrong native action")
 // Installation does not inspect page titles, URLs, contacts or user content.
 ok(ak5.i4.titleReads==0&&logs.none{it.contains("PRIVATE")},"all normal and exceptional paths avoid titles and private log messages")
 println("PASS $checks actual WebMenuRuntime/Order/Options JVM assertions (native/Android substitutes; not device launch/render)")
}
'''
with tempfile.TemporaryDirectory(prefix='blackearstud-web-menu-') as tmp:
 w=Path(tmp);src=w/'src';classes=w/'classes';classes.mkdir()
 def put(name,text):
  f=src/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);return f
 js=[put(n,t) for n,t in stubs.items()]
 subprocess.run(['javac','-d',str(classes)]+list(map(str,js)),check=True)
 t=put('WebMenuTest.kt',test);cp=':'.join([str(classes),std,ann])
 subprocess.run(cmd+['-classpath',cp,'-d',str(classes)]+list(map(str,actual+[t])),check=True)
 subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.WebMenuTestKt'],check=True)
 out=w/'real';out.mkdir()
 subprocess.run(cmd+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),std,ann]),'-d',str(out)]+list(map(str,actual)),check=True)
 print('PASS actual API102/SDK37 WebMenuRuntime + WebMenuOrder + WebMenuOptions compile')
after={str(f.relative_to(r)):hashlib.sha256(f.read_bytes()).hexdigest() for f in actual};assert before==after,'Production changed while test was running'
s=actual[0].read_text()
for forbidden in ['.title','getTitle(', 'getUrl(', 'loadUrl(', 'setTitle(', 'setText(', 'ContentResolver','java.io','java.net','getIntent(']:assert forbidden not in s,forbidden
print('PASS startup preference defaults false; runtime no title/URL/contact/IO mutation source boundary')
print('PASS production hashes stable '+json.dumps(after,sort_keys=True))
