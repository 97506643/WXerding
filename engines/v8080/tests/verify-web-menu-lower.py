#!/usr/bin/env python3
"""Exercise the production lower-row runtime against JVM native/Android substitutes and compile API102/SDK37.
No device execution, network, menu mutation, or real host app launch.
"""
from pathlib import Path
import argparse, hashlib, json, subprocess, tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True)
p.add_argument('--android-jar', type=Path, required=True)
p.add_argument('--api-jar', type=Path, required=True)
a = p.parse_args()
r = Path(__file__).resolve().parents[1]
java = r / 'app/src/main/java/com/luckycry/blackearstud'
actual = [
    java / 'xposed/WebMenuLowerRuntime.kt',
    java / 'core/WebMenuLowerOrder.kt',
    java / 'config/WebMenuOptions.kt',
]
before = {str(f.relative_to(r)): hashlib.sha256(f.read_bytes()).hexdigest() for f in actual}
assert a.android_jar.is_file() and a.api_jar.is_file()

def jar(group, name, version):
    files = list((a.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
    assert len(files) == 1, (name, files)
    return str(files[0])

std = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
ann = jar('org.jetbrains', 'annotations', '13.0')
compiler_cp = ':'.join([
    jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), std, ann,
    jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
    jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
])
cmd = ['java', '-cp', compiler_cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
       '-no-stdlib', '-no-reflect', '-jvm-target', '21']

stubs = {
'android/content/Context.java': 'package android.content; public class Context {}',
'android/content/SharedPreferences.java': 'package android.content; public interface SharedPreferences { boolean getBoolean(String k, boolean d); }',
'android/os/Looper.java': 'package android.os; public class Looper { public static boolean main=true; private static final Looper MAIN=new Looper(); public static Looper myLooper(){return main?MAIN:null;} public static Looper getMainLooper(){return MAIN;} }',
'android/view/View.java': 'package android.view; public class View {}',
'android/view/MenuItem.java': 'package android.view; public interface MenuItem { int getItemId(); int getGroupId(); CharSequence getTitle(); }',
'android/widget/AdapterView.java': '''package android.widget; import android.view.View; public class AdapterView<T> extends View { public interface OnItemClickListener { void onItemClick(AdapterView<?> p, View v, int pos, long id); } public interface OnItemLongClickListener { boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id); } }''',
'androidx/recyclerview/widget/k3.java': 'package androidx.recyclerview.widget; public class k3 {}',
'androidx/recyclerview/widget/f2.java': 'package androidx.recyclerview.widget; public class f2 { public int notifications; public boolean throwNotify; public void notifyDataSetChanged(){notifications++; if(throwNotify) throw new IllegalStateException("PRIVATE-NOTIFY");} }',
'androidx/recyclerview/widget/RecyclerView.java': 'package androidx.recyclerview.widget; public class RecyclerView extends android.view.View { public Object adapter; public Object getAdapter(){return adapter;} }',
'ak5/u4.java': 'package ak5; public interface u4 {}',
'ak5/p4.java': 'package ak5; public interface p4 {}',
'ak5/h4.java': 'package ak5; public class h4 { public java.util.List<Object> d=new java.util.ArrayList<>(); }',
'ak5/i4.java': '''package ak5; public class i4 implements android.view.MenuItem { public static int titleReads; public int id,group; public int idReads; public boolean throwId; public i4(int i,int g){id=i;group=g;} public int getItemId(){idReads++; if(throwId) throw new IllegalStateException("PRIVATE-ID"); return id;} public int getGroupId(){return group;} public CharSequence getTitle(){titleReads++;throw new AssertionError("PRIVATE-TITLE");} }''',
'com/tencent/mm/plugin/webview/ui/tools/WebViewUI.java': 'package com.tencent.mm.plugin.webview.ui.tools; public class WebViewUI extends android.content.Context { public e6 B2; }',
'com/tencent/mm/plugin/webview/ui/tools/a.java': 'package com.tencent.mm.plugin.webview.ui.tools; public class a { public java.lang.ref.WeakReference<Object> a; }',
'com/tencent/mm/plugin/webview/ui/tools/e6.java': 'package com.tencent.mm.plugin.webview.ui.tools; public class e6 extends a { public com.tencent.mm.ui.widget.dialog.k0 J; }',
'com/tencent/mm/plugin/webview/ui/tools/h6.java': 'package com.tencent.mm.plugin.webview.ui.tools; public class h6 implements ak5.p4 { public e6 n; }',
'com/tencent/mm/plugin/webview/ui/tools/m7.java': '''package com.tencent.mm.plugin.webview.ui.tools; public class m7 implements ak5.u4 { public e6 e; public int calls,lastPosition,lastItemId; public boolean throwAction; public void onMMMenuItemSelected(android.view.MenuItem item,int p){calls++;lastPosition=p;lastItemId=item.getItemId();if(throwAction)throw new IllegalStateException("PRIVATE-NATIVE-ACTION");} }''',
'com/tencent/mm/ui/widget/dialog/k0.java': '''package com.tencent.mm.ui.widget.dialog; public class k0 { public android.content.Context m; public ak5.h4 N=new ak5.h4(), M=new ak5.h4(), L=new ak5.h4(); public ak5.p4 o; public ak5.u4 v; public l1 G1,H1; public androidx.recyclerview.widget.RecyclerView S1; public void w(){} }''',
'com/tencent/mm/ui/widget/dialog/l1.java': '''package com.tencent.mm.ui.widget.dialog; public class l1 extends androidx.recyclerview.widget.f2 { public k0 h; public ak5.h4 g; public boolean d; public android.widget.AdapterView.OnItemClickListener e; public android.widget.AdapterView.OnItemLongClickListener f; public l1(k0 s,boolean lower){h=s;d=lower;} public int getItemCount(){return g.d.size()+h.M.d.size();} public int getItemViewType(int p){return p;} public void onBindViewHolder(androidx.recyclerview.widget.k3 v,int p){} }''',
'com/tencent/mm/ui/widget/dialog/w0.java': '''package com.tencent.mm.ui.widget.dialog; public class w0 implements android.widget.AdapterView.OnItemClickListener { public k0 d; public w0(k0 s){d=s;} public void onItemClick(android.widget.AdapterView<?> p,android.view.View v,int pos,long id){ if(pos>=d.N.d.size())return; Object item=d.N.d.get(pos); if(d.v instanceof com.tencent.mm.plugin.webview.ui.tools.m7) ((com.tencent.mm.plugin.webview.ui.tools.m7)d.v).onMMMenuItemSelected((android.view.MenuItem)item,pos); } }''',
'fixture/WrongItem.java': 'package fixture; public class WrongItem extends ak5.i4 { public WrongItem(){super(6,0);} }',
'fixture/ThrowingRows.java': '''package fixture; public class ThrowingRows extends java.util.ArrayList<Object> { public Object get(int i){throw new IllegalStateException("PRIVATE-LIST");} }''',
'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api; import java.lang.reflect.*; import java.util.*; public interface XposedInterface { HookBuilder hook(Executable m); interface HookBuilder { HookBuilder setId(String s); HookHandle intercept(Hooker h); } interface HookHandle { void unhook(); } interface Hooker { Object intercept(Chain c)throws Throwable; } interface Chain { List<Object> getArgs(); Object getThisObject(); Object proceed()throws Throwable; Object proceed(Object[] a)throws Throwable; } }''',
}

test = r'''package com.luckycry.blackearstud.xposed
import android.content.SharedPreferences
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import com.luckycry.blackearstud.config.WebMenuOptions
import com.luckycry.blackearstud.core.WebMenuLowerOrder
import com.tencent.mm.plugin.webview.ui.tools.*
import com.tencent.mm.ui.widget.dialog.*
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.lang.ref.WeakReference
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
private class Fixture(copyAt:Int=2,nCount:Int=4,mCount:Int=2,copy:Boolean=true){
 val ui=WebViewUI();val helper=e6();val sheet=k0();val creator=h6();val callback=m7();val adapter=l1(sheet,true);val click=w0(sheet)
 val copyItem=ak5.i4(6,0);val nRows=mutableListOf<ak5.i4>();val mRows=mutableListOf<ak5.i4>()
 init{
  ui.B2=helper;helper.a=WeakReference<Any>(ui);helper.J=sheet;sheet.m=ui;sheet.o=creator;creator.n=helper;sheet.v=callback;callback.e=helper
  repeat(nCount){i->nRows+=if(copy&&i==copyAt) copyItem else ak5.i4(100+i,0)}
  if(copy&&copyAt>=nCount)nRows+=copyItem
  nRows.forEach{sheet.N.d.add(it)}
  repeat(mCount){i->mRows+=ak5.i4(500+i,0)};mRows.forEach{sheet.M.d.add(it)}
  adapter.h=sheet;adapter.g=sheet.N;adapter.d=true;adapter.e=click;sheet.H1=adapter
  sheet.S1=androidx.recyclerview.widget.RecyclerView().apply{this.adapter=this@Fixture.adapter}
 }
 fun register(e:Engine, act:(List<Any?>)->Any?={null})=e.call("w",sheet){act(it)}
 fun type(e:Engine,p:Int)=e.call("getItemViewType",adapter,listOf(p)){it[0]}
 fun bind(e:Engine,p:Int,holder:Any=androidx.recyclerview.widget.k3())=e.call("onBindViewHolder",adapter,listOf(holder,p)){it[1]}
 fun click(e:Engine,p:Int,id:Long=999L)=e.call("onItemClick",click,listOf(AdapterView<Any?>(),View(),p,id)){args->click.onItemClick(args[0] as AdapterView<*>,args[1] as View,args[2] as Int,args[3] as Long);"native"}
}
fun main(){
 ok(!WebMenuOptions.copyFirst(SharedPreferences{key,d->ok(key==WebMenuOptions.KEY_COPY_FIRST&&!d,"copy preference key and default false");d}),"copy preference absent remains disabled")
 ok(!WebMenuOptions.copyFirst(SharedPreferences{_,_->throw IllegalStateException("PRIVATE-PREF")}),"copy preference failure remains disabled")
 ok(WebMenuOptions.copyFirst(SharedPreferences{_,_->true}),"copy preference true")
 for(total in 1..128)for(copy in listOf(0,total/2,total-1).distinct()){
  val mapped=(0 until total).map{WebMenuLowerOrder.nativePosition(it,total,copy)}
  check(mapped.toSet()==(0 until total).toSet()&&mapped[0]==copy&&mapped.drop(1)==(0 until total).filter{it!=copy})
 }
 ok(WebMenuLowerOrder.nativePosition(-1,6,4)==-1&&WebMenuLowerOrder.nativePosition(6,6,4)==6&&WebMenuLowerOrder.nativePosition(0,129,4)==0,"lower permutation bounds fail native unchanged")
 val logs=mutableListOf<String>();val e=Engine();val runtime=WebMenuLowerRuntime(e){s,t->logs+=s+":"+t?.message};runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader())
 ok(e.hooks.size==4&&e.attempts==4,"only lower type/bind/click/register hooks install once; no long hook")
 val f=Fixture();val beforeN=f.sheet.N.d.toList();val beforeM=f.sheet.M.d.toList();val beforeCallback=f.sheet.v;val beforeAdapter=f.sheet.H1;val beforeListener=f.adapter.e
 ok(f.adapter.e===f.click&&f.click.d===f.sheet&&f.adapter.f==null&&f.sheet.S1.adapter===f.adapter,"fixture contains expected H1 click route e=${f.adapter.e===f.click} d=${f.click.d===f.sheet} fnull=${f.adapter.f==null} active=${f.sheet.S1.adapter===f.adapter}")
 val reg=f.register(e);ok(reg.calls==1&&f.adapter.notifications==1,"native sheet build once; completed lower row invalidated once for presentation calls=${reg.calls} notifications=${f.adapter.notifications} logs=$logs")
 val expected=listOf(2,0,1,3)
 for(i in 0 until f.nRows.size){val c=f.type(e,i);ok(c.calls==1&&c.used==listOf(expected[i])&&c.result==expected[i],"lower type $i uses original N slot")}
 for(i in 0 until f.nRows.size){val h=Any();val c=f.bind(e,i,h);ok(c.calls==1&&c.used==listOf(h,expected[i])&&c.result==expected[i],"lower bind $i preserves holder and native N position")}
 for(i in 0 until f.nRows.size){val c=f.click(e,i);ok(c.calls==1&&c.used!![2]==expected[i]&&c.used!![3]==expected[i].toLong(),"lower click $i routes original N index and long ID");ok(f.callback.lastPosition==expected[i],"native callback receives original N index")}
 for(i in f.nRows.size until f.nRows.size+f.mRows.size){val c=f.click(e,i);ok(c.calls==1&&c.used!![2]==i&&f.callback.lastPosition==expected.last(),"M tail remains native no-op and cannot dispatch as copy")}
 ok(f.sheet.N===f.sheet.N&&f.sheet.N.d==beforeN&&f.sheet.M.d==beforeM&&f.sheet.v===beforeCallback&&f.sheet.H1===beforeAdapter&&f.adapter.e===beforeListener,"menu lists, menu identity, callback, adapter and listener remain untouched")
 ok(ak5.i4.titleReads==0,"native titles never read by lower runtime")
 // The same l1 methods also serve the middle/upper row. H1/N-specific guards leave it native.
 val upper=l1(f.sheet,false).apply{g=f.sheet.L};f.sheet.L.d.add(ak5.i4(801,0));val upperType=e.call("getItemViewType",upper,listOf(0)){it[0]}
 ok(upperType.used==listOf(0)&&upperType.result==0,"upper/middle adapter is never remapped by lower runtime")
 fun unregistered(label:String,mutate:(Fixture)->Unit){val q=Fixture();mutate(q);q.register(e);val c=q.type(e,0);ok(c.calls==1&&c.used==listOf(0),label)}
 unregistered("wrong non-WebView context rejected"){it.sheet.m=android.content.Context()}
 unregistered("current WebView helper mismatch rejected"){it.ui.B2=e6()}
 unregistered("helper weak owner mismatch rejected"){it.helper.a=WeakReference<Any>(WebViewUI())}
 unregistered("helper points at another sheet rejected"){it.helper.J=k0()}
 unregistered("wrong native creator rejected"){it.sheet.o=object:ak5.p4{}}
 unregistered("creator belongs to another helper rejected"){it.creator.n=e6()}
 unregistered("wrong native lower callback rejected"){it.sheet.v=object:ak5.u4{}}
 unregistered("callback belongs to another helper rejected"){it.callback.e=e6()}
 unregistered("H1/S1 adapter mismatch rejected"){it.sheet.S1.adapter=l1(it.sheet,true)}
 unregistered("H1 menu pointer mismatch rejected"){it.adapter.g=it.sheet.L}
 unregistered("unexpected lower long-click listener fails closed"){it.adapter.f=AdapterView.OnItemLongClickListener{_,_,_,_->false}}
 unregistered("missing native copy identity rejected"){it.sheet.N.d.remove(it.copyItem)}
 unregistered("wrong copy group rejected"){it.copyItem.group=1}
 unregistered("duplicate native copy identity rejected"){it.sheet.N.d.add(it.copyItem)}
 unregistered("copy-like item outside pinned native class rejected"){it.sheet.N.d.add(fixture.WrongItem())}
 unregistered("unbounded combined list rejected"){q->repeat(129){q.sheet.M.d.add(ak5.i4(1000+it,0))}}
 unregistered("missing lower adapter rejected"){it.sheet.H1=null}
 val stale=Fixture();stale.register(e);stale.type(e,0);stale.sheet.N.d.reverse();val old=stale.click(e,0)
 ok(old.calls==0&&stale.callback.calls==0,"post-layout N mutation blocks native callback")
 stale.sheet.N.d.reverse();ok(stale.click(e,0).calls==0,"restoring rows cannot re-arm stale presentation")
 val changedId=Fixture();changedId.register(e);changedId.type(e,0);changedId.copyItem.id=7
 ok(changedId.click(e,0).calls==0,"post-layout item ID mutation fails closed")
 val foreignClick=Fixture();foreignClick.register(e);foreignClick.type(e,0);foreignClick.adapter.e=w0(foreignClick.sheet)
 ok(foreignClick.click(e,0).calls==0,"click listener replacement fails closed")
 val foreignOwner=Fixture();foreignOwner.register(e);foreignOwner.type(e,0);foreignOwner.ui.B2=e6()
 ok(foreignOwner.click(e,0).calls==0,"current WebView owner replacement fails closed")
 val foreignRecycler=Fixture();foreignRecycler.register(e);foreignRecycler.type(e,0);foreignRecycler.sheet.S1.adapter=l1(foreignRecycler.sheet,true)
 ok(foreignRecycler.click(e,0).calls==0,"active H1 recycler adapter replacement fails closed")
 val invalidPos=Fixture();invalidPos.register(e);invalidPos.type(e,0);ok(invalidPos.click(e,-1).calls==0,"sealed negative click index is blocked")
 val invalidTail=Fixture();invalidTail.register(e);invalidTail.type(e,0);ok(invalidTail.click(e,99).calls==0,"sealed click outside H1 bounds is blocked")
 val staleExtra=Fixture();staleExtra.register(e);staleExtra.type(e,0);staleExtra.sheet.M.d.reverse()
 ok(staleExtra.click(e,0).calls==0,"post-layout M tail mutation invalidates lower mapping")
 val notifyFailure=Fixture();notifyFailure.adapter.throwNotify=true;notifyFailure.register(e)
 ok(notifyFailure.adapter.notifications==1&&notifyFailure.click(e,0).calls==0,"partially failed presentation notification leaves sealed tap suppressed")
 val offMainRegister=Fixture();Looper.main=false;offMainRegister.register(e);Looper.main=true
 ok(offMainRegister.type(e,0).used==listOf(0),"off-main native sheet construction does not activate mapping")
 val offMainClick=Fixture();offMainClick.register(e);offMainClick.type(e,0);Looper.main=false;val offMain=offMainClick.click(e,0);Looper.main=true
 ok(offMain.calls==0,"sealed click off main thread fails closed")
 // Native exceptions are propagated without swallowed/replayed dispatch.
 val throws=Fixture();throws.register(e);throws.type(e,0);throws.callback.throwAction=true;var actionCalls=0
 try{e.call("onItemClick",throws.click,listOf(AdapterView<Any?>(),View(),0,0L)){args->actionCalls++;throws.click.onItemClick(args[0] as AdapterView<*>,args[1] as View,args[2] as Int,args[3] as Long);null};error("expected")}
 catch(t:IllegalStateException){ok(t.message=="PRIVATE-NATIVE-ACTION"&&actionCalls==1&&throws.callback.calls==1,"mapped native callback exception propagates once")}
 val bindThrow=Fixture();bindThrow.register(e);var bindCalls=0
 try{e.call("onBindViewHolder",bindThrow.adapter,listOf(Any(),0)){bindCalls++;throw IllegalStateException("PRIVATE-BIND");};error("expected")}
 catch(t:IllegalStateException){ok(t.message=="PRIVATE-BIND"&&bindCalls==1,"mapped native bind exception propagates once")}
 var buildCalls=0;val nativeFailure=IllegalStateException("PRIVATE-BUILD")
 try{e.call("w",Fixture().sheet){buildCalls++;throw nativeFailure};error("expected")}
 catch(t:Throwable){ok(t===nativeFailure&&buildCalls==1,"native sheet build exception propagates once")}
 val throwingId=Fixture();throwingId.copyItem.throwId=true;throwingId.register(e);ok(throwingId.type(e,0).used==listOf(0)&&logs.none{it.contains("PRIVATE-ID")},"reflection exception fails closed and report redacts exception message")
 for(failAt in 1..4){val broken=Engine(failAt);try{WebMenuLowerRuntime(broken){_,_->}.install(ClassLoader.getSystemClassLoader());error("expected")}catch(_:IllegalStateException){};ok(broken.hooks.isEmpty()&&broken.unhooks==failAt-1,"partial lower hook install $failAt rolls back")}
 ok(ak5.i4.titleReads==0&&logs.none{it.contains("PRIVATE")},"all paths avoid title reads and private exception messages")
 println("PASS $checks actual WebMenuLowerRuntime/Order/Options JVM assertions (Android/native substitutes; not device launch/render)")
}
'''

with tempfile.TemporaryDirectory(prefix='blackearstud-web-menu-lower-') as tmp:
    w = Path(tmp); src = w / 'src'; classes = w / 'classes'; classes.mkdir()
    def put(name, text):
        f = src / name; f.parent.mkdir(parents=True, exist_ok=True); f.write_text(text); return f
    java_sources = [put(n, text) for n, text in stubs.items()]
    subprocess.run(['javac', '-d', str(classes)] + list(map(str, java_sources)), check=True)
    test_source = put('WebMenuLowerTest.kt', test)
    cp = ':'.join([str(classes), std, ann])
    subprocess.run(cmd + ['-classpath', cp, '-d', str(classes)] + list(map(str, actual + [test_source])), check=True)
    subprocess.run(['java', '-cp', cp, 'com.luckycry.blackearstud.xposed.WebMenuLowerTestKt'], check=True)
    out = w / 'real'; out.mkdir()
    real_cp = ':'.join([str(a.api_jar), str(a.android_jar), std, ann])
    subprocess.run(cmd + ['-classpath', real_cp, '-d', str(out)] + list(map(str, actual)), check=True)
    print('PASS actual API102/SDK37 WebMenuLowerRuntime + WebMenuLowerOrder + WebMenuOptions compile')

after = {str(f.relative_to(r)): hashlib.sha256(f.read_bytes()).hexdigest() for f in actual}
assert before == after, 'Production changed while test was running'
source = actual[0].read_text()
for forbidden in ['.title', 'getTitle(', 'getUrl(', 'loadUrl(', 'setTitle(', 'setText(', 'ContentResolver', 'java.io', 'java.net', 'getIntent(']:
    assert forbidden not in source, forbidden
print('PASS startup copy preference defaults false; lower runtime avoids title/URL/contact/IO mutation')
print('PASS production hashes stable ' + json.dumps(after, sort_keys=True))
