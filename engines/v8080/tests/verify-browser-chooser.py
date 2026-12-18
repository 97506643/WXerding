#!/usr/bin/env python3
"""Bounded RC27 browser chooser reordering test: actual runtime + pinned static DEX contracts.

No browser launch, resolver click, network, Android device, or app permission is exercised.
"""
from pathlib import Path
import argparse, hashlib, json, subprocess, tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True)
p.add_argument('--android-jar', type=Path, default=Path('/root/workspace/blackearstud-build-env/sdk/platforms/android-37/android.jar'))
p.add_argument('--api-jar', type=Path, default=Path('/root/workspace/blackearstud-build-env/gradle-user/caches/9.7.1/transforms/20af241e5d13b2b8630037261a56f145/transformed/api-102.0.0-api.jar'))
p.add_argument('--reverse', type=Path, default=Path('/root/workspace/reverse8080'))
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
base = root / 'app/src/main/java/com/luckycry/blackearstud'
runtime = base / 'xposed/BrowserChooserRuntime.kt'
options = base / 'config/WebMenuOptions.kt'
order = base / 'core/BrowserChooserOrder.kt'
module = base / 'xposed/BlackEarStudModule.kt'
assert all(x.is_file() for x in (runtime, options, order, module, a.android_jar, a.api_jar))
initial_hash = hashlib.sha256(runtime.read_bytes()).hexdigest()
order_hash = hashlib.sha256(order.read_bytes()).hexdigest()
checks = 0

def ok(value, label):
    global checks
    assert value, label
    checks += 1

# Anchor the candidate to the fixed official host package before trusting decoded notes.
apk = a.reverse.resolve() / 'weixin8080android3220_arm64.apk'
ok(apk.is_file() and hashlib.sha256(apk.read_bytes()).hexdigest() ==
   '024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152',
   'pinned WeChat 8.0.80/3220/ARM64 APK SHA256')
contracts = {
 'setting-activity.smali': (12, 'Lt55/a;->onCreate(Landroid/os/Bundle;)V', ['Lt55/a;->F()Landroid/view/View;', 'setContentView']),
 'browser-owner-create.smali': (16, 'Lcom/tencent/mm/plugin/webview/ui/tools/browser/BrowserChooseUI;->onCreate(Landroid/os/Bundle;)V', ['Lp55/p;->c:Ljava/util/List;', 'targetintent', 'getParcelableExtra', 'queryIntentActivities', 'Lp55/r;->b(Ljava/util/List;)Ljava/util/List;', 'new-instance v10, Lp55/x;', 'Lp55/x;->b:Landroid/content/pm/ResolveInfo;', 'Lp55/x;->d:Ljava/lang/String;', 'Lp55/p;->e:I']),
 'browser-set-list.smali': (16, 'Lcom/tencent/mm/plugin/webview/ui/tools/browser/view/BrowserChooseDialogView;->setBrowserList(Ljava/util/List;)V', ['BrowserChooseDialogView;->i:Lt55/e;', 'Lt55/e;->e:Ljava/util/ArrayList;', 'ArrayList;->clear()V', 'ArrayList;->addAll(Ljava/util/Collection;)Z']),
 'browser-set-callback.smali': (16, 'Lcom/tencent/mm/plugin/webview/ui/tools/browser/view/BrowserChooseDialogView;->setBrowserClickListener(Lq55/a;)V', ['BrowserChooseDialogView;->n:Lq55/a;']),
 'list-construct.smali': (16, 'Lt55/b;->F()Landroid/view/View;', ['Lt55/b;->f:Ljava/util/List;', 'setBrowserClickListener(Lq55/a;)V', 'setBrowserList(Ljava/util/List;)V', 'setShowBrowserSettingEntry']),
 'browser-adapter-init.smali': (16, 'Lt55/e;-><init>(Lcom/tencent/mm/plugin/webview/ui/tools/browser/view/BrowserChooseDialogView;Landroid/content/Context;)V', ['Lt55/e;->f:Lcom/tencent/mm/plugin/webview/ui/tools/browser/view/BrowserChooseDialogView;', 'Lt55/e;->e:Ljava/util/ArrayList;']),
 'browser-bind.smali': (16, 'Lt55/e;->onBindViewHolder(Landroidx/recyclerview/widget/k3;I)V', ['Lt55/e;->e:Ljava/util/ArrayList;', 'Lp55/x;->b:Landroid/content/pm/ResolveInfo;', 'new-instance v1, Lt55/d;', 'Lt55/d;-><init>(Lp55/x;Lcom/tencent/mm/plugin/webview/ui/tools/browser/view/BrowserChooseDialogView;I)V', 'setOnClickListener']),
 'browser-item-click.smali': (16, 'Lt55/d;->onClick(Landroid/view/View;)V', ['Lt55/d;->d:Lp55/x;', 'Lp55/x;->b:Landroid/content/pm/ResolveInfo;', 'BrowserChooseDialogView;->n:Lq55/a;', 'Lp55/d;->a:Lp55/p;', 'getParcelableExtra', 'targetintent', 'Lp55/r;->e(Landroid/content/Context;Landroid/content/Intent;Landroid/content/pm/ResolveInfo;)V', 'dismiss()V']),
 'model-init.smali': (16, 'Lp55/x;-><init>(I)V', ['Lp55/x;->a:I', 'Lp55/x;->d:Ljava/lang/String;']),
 'p-controller-select.smali': (16, 'Lp55/p;->a(Lp55/p;I)V', ['Lp55/p;->b(ILandroid/content/Intent;)V']),
 'p-launch.smali': (16, 'Lp55/p;->b(ILandroid/content/Intent;)V', ['BrowserChooseUI', 'setResult(ILandroid/content/Intent;)V', 'finish()V']),
 'filters.smali': (16, 'Lp55/r;->b(Ljava/util/List;)Ljava/util/List;', ['Landroid/content/pm/ResolveInfo;', 'Lp55/u;->a:Ljava/util/HashSet;']),
}
dexsql=a.reverse.resolve()/'dexsql';assert dexsql.is_file()
dex={}
for filename,(file_id,descriptor,tokens) in contracts.items():
 result=subprocess.run([str(dexsql),'decode','--input',str(apk),'--file-id',str(file_id),'--method',descriptor],cwd=a.reverse,capture_output=True,text=True)
 assert result.returncode==0,filename+': '+result.stderr[-1000:]
 text=result.stdout
 ok('descriptor="'+descriptor+'"' in text and text.count('.method ')==1 and '.end method' in text,
    filename+' bounded exact decode from fixed APK')
 for token in tokens:ok(token in text,filename+' exact DEX contract: '+token)
 dex[filename]=text
click = dex['browser-item-click.smali']
bind = dex['browser-bind.smali']
construct = dex['list-construct.smali']
ok(bind.index('iget-object v0, v5, Lt55/e;->e:Ljava/util/ArrayList;') < bind.index('check-cast v0, Lp55/x;') < bind.index('new-instance v1, Lt55/d;'),
   'native binder takes a model object from adapter rows and captures it in the click listener')
ok(click.index('Lp55/x;->b:Landroid/content/pm/ResolveInfo;') < click.index('Lp55/r;->e(Landroid/content/Context;Landroid/content/Intent;Landroid/content/pm/ResolveInfo;)V'),
   'native click launches from the captured model ResolveInfo through original helper')
ok('t55/b;->f:Ljava/util/List;' in construct and 'setBrowserList(Ljava/util/List;)V' in construct,
   'chooser view is initialized with controller-originating list, then native setter')

# Production source contracts: ordering is display-only and the startup preference gates hook install.
s = runtime.read_text(); opts = options.read_text(); boot = module.read_text()
for token in ['blackearstud.browser_chooser.jd_first', 'getDeclaredMethod("setBrowserList",List::class.java)',
              'chain.args.singleOrNull() as? List<*>', 'controllerRows.get(controller) as? List<*>',
              'rows.indices.any{rows[it]!==source[it]}', 'Collections.newSetFromMap(IdentityHashMap<Any,Boolean>())',
              'packages[row]=activityInfo!!.packageName',
              'BrowserChooserOrder.promoteUniqueJdFirst(models) {',
              'packages[it] == WebMenuOptions.JD_PACKAGE',
              'chain.proceed(arrayOf<Any?>(replacement))']:
    ok(token in s, 'actual BrowserChooserRuntime guard/order: '+token)
order_source=order.read_text()
for token in ['fun <T : Any> promoteUniqueJdFirst', 'rows.size !in 1..128', 'matches.singleOrNull()',
              'if (index == 0) return null', 'return ArrayList<T>(rows.size)']:
    ok(token in order_source, 'actual BrowserChooserOrder contract: '+token)
ok('const val KEY_JD_FIRST = "web_menu_jd_first"' in opts and 'getBoolean(KEY_JD_FIRST, false)' in opts,
   'actual setting defaults disabled and reads only explicit boolean')
ok('if (jdFirst) runCatching {' in boot and 'BrowserChooserRuntime(this)' in boot and 'runtime.install(host.classLoader)' in boot,
   'actual startup installs browser hook only under enabled JD-first snapshot')
for token in ['startActivity(', 'setResult(', 'finish()', 'callbackController.set', 'controllerRows.set',
              'resolve.set', 'kind.setInt', 'nativeAdapter.e =']:
    ok(token not in s, 'production must not modify native selection/callback/launch semantics: '+token)

# Isolated Java host/context/WeChat types and an Xposed ABI substitute; tests exercise actual runtime.
stubs = {
'android/content/Context.java': 'package android.content; public class Context {}',
'android/content/ContextWrapper.java': 'package android.content; public class ContextWrapper extends Context { private final Context base; public ContextWrapper(Context b){base=b;} public Context getBaseContext(){return base;} }',
'android/net/Uri.java': '''package android.net; public final class Uri { private final String scheme,host; private Uri(String s,String h){scheme=s;host=h;} public static Uri parse(String x){try{java.net.URI u=new java.net.URI(x);return new Uri(u.getScheme(),u.getHost());}catch(Exception e){return new Uri(null,null);}} public String getScheme(){return scheme;} public String getHost(){return host;} }''',
'android/content/Intent.java': '''package android.content; public class Intent { public static final String ACTION_VIEW="android.intent.action.VIEW"; private String action; private android.net.Uri data; private final java.util.Map<String,Object> extras=new java.util.HashMap<>(); public Intent(){} public Intent(String a,android.net.Uri d){action=a;data=d;} public String getAction(){return action;} public android.net.Uri getData(){return data;} public Intent putExtra(String k,Object v){extras.put(k,v);return this;} public Object getParcelableExtra(String k){return extras.get(k);} }''',
'android/app/Activity.java': '''package android.app; public class Activity extends android.content.Context { private android.content.Intent intent; public boolean isFinishing,isDestroyed; public android.content.Intent getIntent(){return intent;} public void setIntent(android.content.Intent i){intent=i;} }''',
'android/content/pm/ActivityInfo.java': 'package android.content.pm; public class ActivityInfo { public String packageName,name; }',
'android/content/pm/ResolveInfo.java': 'package android.content.pm; public class ResolveInfo { public ActivityInfo activityInfo; }',
'android/os/Looper.java': '''package android.os; public final class Looper { public static boolean main=true; private static final Looper MAIN=new Looper(); public static Looper myLooper(){return main?MAIN:null;} public static Looper getMainLooper(){return MAIN;} }''',
'android/view/View.java': '''package android.view; public class View { private final android.content.Context context; public View(android.content.Context c){context=c;} public android.content.Context getContext(){return context;} }''',
'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api; import java.lang.reflect.Executable; import java.util.List; public interface XposedInterface { HookBuilder hook(Executable m); interface HookBuilder { HookBuilder setId(String s); HookHandle intercept(Hooker h); } interface HookHandle { void unhook(); } interface Hooker { Object intercept(Chain c) throws Throwable; } interface Chain { List<Object> getArgs(); Object getThisObject(); Object proceed() throws Throwable; Object proceed(Object[] args) throws Throwable; } }''',
'com/tencent/mm/plugin/webview/ui/tools/browser/BrowserChooseUI.java': '''package com.tencent.mm.plugin.webview.ui.tools.browser; public class BrowserChooseUI extends android.app.Activity implements r55.a {}''',
'r55/a.java': 'package r55; public interface a {}',
'q55/a.java': 'package q55; public interface a {}',
'p55/x.java': '''package p55; public class x { public int a; public android.content.pm.ResolveInfo b; public Object c; public String d=""; public x(int id){a=id;} }''',
'p55/p.java': '''package p55; public class p { public r55.a a; public long b; public java.util.List<?> c; public int d; }''',
'p55/d.java': 'package p55; public class d implements q55.a { public p a; }',
't55/e.java': '''package t55; public class e { public com.tencent.mm.plugin.webview.ui.tools.browser.view.BrowserChooseDialogView f; public java.util.ArrayList<Object> e=new java.util.ArrayList<>(); }''',
't55/a.java': 'package t55; public class a {}',
'com/tencent/mm/plugin/webview/ui/tools/browser/view/BrowserChooseDialogView.java': '''package com.tencent.mm.plugin.webview.ui.tools.browser.view; public class BrowserChooseDialogView extends android.view.View { public t55.e i; public q55.a n; public t55.a m; public boolean throwOnSet; public BrowserChooseDialogView(android.content.Context c){super(c);} public void setBrowserList(java.util.List<?> rows){if(throwOnSet)throw new IllegalStateException("native setter failed");if(i!=null){i.e.clear();i.e.addAll(rows);}} }''',
}
# Fake setter/callback execution exercises the *actual* Kotlin interceptor, not a reimplementation.
test = r'''package com.luckycry.blackearstud.xposed
import android.content.*
import android.content.pm.*
import android.net.Uri
import android.os.Looper
import com.luckycry.blackearstud.config.WebMenuOptions
import com.tencent.mm.plugin.webview.ui.tools.browser.BrowserChooseUI
import com.tencent.mm.plugin.webview.ui.tools.browser.view.BrowserChooseDialogView
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.util.ArrayList
private var checks=0
private fun ok(v:Boolean,s:String){check(v){"${checks+1}: $s"};checks++}
private class Call(val owner:Any?,val original:List<Any?>,val setter:java.lang.reflect.Method):X.Chain{
 var calls=0;var passed:List<Any?>?=null;var result:Any?=null;var error:Throwable?=null
 override fun getArgs():List<Any?> = original
 override fun getThisObject():Any? = owner
 override fun proceed():Any? {calls++;passed=original;return setter.invoke(owner,*original.toTypedArray())}
 override fun proceed(args:Array<Any?>):Any? {calls++;passed=args.toList();return setter.invoke(owner,*args)}
}
private class Engine:X{
 val hooks=linkedMapOf<Executable,X.Hooker>();var attempts=0
 override fun hook(m:Executable)=object:X.HookBuilder{
  override fun setId(s:String):X.HookBuilder {ok(s=="blackearstud.browser_chooser.jd_first","stable scoped hook id");return this}
  override fun intercept(h:X.Hooker):X.HookHandle {attempts++;hooks[m]=h;return X.HookHandle{hooks.remove(m)}}
 }
 fun call(view:BrowserChooseDialogView,rows:Any?):Call{
  val method=BrowserChooseDialogView::class.java.getDeclaredMethod("setBrowserList",List::class.java)
  val chain=Call(view,listOf(rows),method)
  try{chain.result=hooks.getValue(method).intercept(chain)}catch(t:Throwable){chain.error=t}
  return chain
 }
}
private fun app(packageName:String,name:String=packageName+".Browser",label:String=packageName):p55.x = p55.x(1).apply{
 b=ResolveInfo().apply{activityInfo=ActivityInfo().apply{this.packageName=packageName;this.name=name}}
 d=label
}
private class Fixture(rows:List<p55.x>?=null){
 val owner=BrowserChooseUI()
 val source=ArrayList<Any?>(rows?:listOf(app("org.mozilla.firefox"),app("com.jingdong.app.mall"),app("com.android.chrome")))
 val controller=p55.p();val callback=p55.d();val adapter=t55.e()
 var view=BrowserChooseDialogView(owner)
 init{
  owner.intent=Intent().putExtra("targetintent",Intent(Intent.ACTION_VIEW,Uri.parse("https://example.invalid/item")))
  controller.a=owner;controller.c=source;controller.b=801L;controller.d=17
  callback.a=controller;view.n=callback;view.i=adapter;adapter.f=view
 }
 fun useContext(c:Context){view=BrowserChooseDialogView(c);view.n=callback;view.i=adapter;adapter.f=view}
 fun run(e:Engine,rows:Any?=source)=e.call(view,rows)
 fun target(action:String=Intent.ACTION_VIEW,url:String="https://example.invalid/item"){owner.intent=Intent().putExtra("targetintent",Intent(action,Uri.parse(url)))}
 fun model(index:Int)=source[index] as p55.x
}
private fun same(a:List<*>,b:List<*>)=a.size==b.size&&a.indices.all{a[it]===b[it]}
private fun graph(f:Fixture):List<Any?> {
 val v=mutableListOf<Any?>(f.view,f.view.i,f.adapter.e,f.adapter.f,f.view.n,f.callback.a,f.controller.a,f.controller.c,f.owner.intent)
 for(row in f.source){v+=row;if(row is p55.x){v+=row.b;v+=row.c;v+=row.d;v+=row.b?.activityInfo;v+=row.b?.activityInfo?.packageName;v+=row.b?.activityInfo?.name}}
 return v
}
private val engine=Engine()
private val logs=mutableListOf<String>()
private val runtime=BrowserChooserRuntime(engine){stage,e->logs+=stage+":"+e?.message}
private fun unchanged(f:Fixture,label:String,rows:Any?=f.source){
 val old=f.source.toList();val before=graph(f);val count=f.controller.b;val preference=f.controller.d;val c=f.run(engine,rows)
 ok(c.calls==1&&c.passed?.singleOrNull()===rows&&c.error==null,"$label passes original list through native setter exactly once")
 if(f.view.i!=null)ok(same(f.view.i.e,rows as List<*>),"$label native setter shows original identity/order")
 ok(same(f.source,old)&&same(graph(f),before)&&f.controller.b==count&&f.controller.d==preference,"$label controller/model/resolve/callback/preference state untouched")
}
fun main(){
 runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader())
 ok(engine.attempts==1&&engine.hooks.size==1,"one exact setter hook installed once")
 val f=Fixture();val original=f.source.toList();val before=graph(f);val c=f.run(engine)
 val shown=c.passed?.singleOrNull() as? List<*>
 ok(c.calls==1&&c.error==null&&shown!=null&&shown!==f.source&&shown.javaClass==ArrayList::class.java,"eligible chooser calls original once with fresh ArrayList")
 ok(same(shown!!,listOf(original[1],original[0],original[2]))&&same(f.adapter.e,shown),"unique JD first, remaining original model identities stay in native order")
 ok(same(f.source,original)&&same(graph(f),before)&&f.controller.b==801L&&f.controller.d==17,"controller source, model ResolveInfo/icon/label, callback and preferred index all unchanged")
 val info=f.model(1).b;ok((shown[0] as p55.x).b===info&&info.activityInfo.packageName==WebMenuOptions.JD_PACKAGE,"promoted model retains original ResolveInfo")
 val second=f.run(engine);ok(second.calls==1&&second.passed?.singleOrNull()===f.source,"second setter call sees populated adapter and skips reordering")
 val wrapped=Fixture();wrapped.useContext(ContextWrapper(ContextWrapper(wrapped.owner)));wrapped.target(url="http://example.invalid/");val wc=wrapped.run(engine)
 ok(wc.calls==1&&wc.error==null&&(wc.passed?.singleOrNull() as List<*>)[0]===wrapped.source[1],"bounded wrappers resolving same exact owner and http accepted")
 val copied=Fixture();val copy=ArrayList(copied.source);val cp=copied.run(engine,copy)
 ok(cp.calls==1&&cp.error==null&&(cp.passed?.singleOrNull() as List<*>)[0]===copied.source[1],"different list container allowed when element identities/order match controller")
 unchanged(Fixture(listOf(app("com.jingdong.app.mall"),app("org.mozilla.firefox"))),"already-first JD")
 fun negative(label:String,mutate:(Fixture)->Unit){val q=Fixture();mutate(q);unchanged(q,label)}
 negative("off-main"){Looper.main=false};Looper.main=true
 negative("foreign nonbrowser Activity context"){it.useContext(android.app.Activity())}
 negative("unrelated BrowserChooseUI owner"){it.useContext(BrowserChooseUI())}
 negative("too-deep wrapper chain"){var c:Context=it.owner;repeat(12){c=ContextWrapper(c)};it.useContext(c)}
 negative("owner finishing"){it.owner.isFinishing=true}
 negative("owner destroyed"){it.owner.isDestroyed=true}
 negative("nonVIEW target"){it.target(action="android.intent.action.SEND")}
 negative("nonhttp target scheme"){it.target(url="ftp://example.invalid/item")}
 negative("blank target host"){it.target(url="https:///path")}
 negative("target intent missing"){it.owner.intent=Intent()}
 negative("target parcelable wrong class"){it.owner.intent=Intent().putExtra("targetintent","PRIVATE-EXTRA")}
 negative("adapter absent"){it.view.i=null}
 negative("adapter belongs to another chooser view"){it.adapter.f=BrowserChooseDialogView(it.owner)}
 negative("already populated adapter"){it.adapter.e.add(app("com.android.chrome"))}
 negative("callback wrong class"){it.view.n=object:q55.a{}}
 negative("callback absent"){it.view.n=null}
 negative("controller missing"){it.callback.a=null}
 negative("controller owner wrong"){it.controller.a=BrowserChooseUI()}
 negative("controller source absent"){it.controller.c=null}
 negative("controller source size mismatch"){it.controller.c=listOf(app("com.jingdong.app.mall"))}
 negative("controller source model identity mismatch"){it.controller.c=it.source.map{row->app((row as p55.x).b.activityInfo.packageName)}}
 negative("controller source order mismatch"){it.controller.c=it.source.reversed()}
 negative("empty list"){it.source.clear()}
 negative("over128 candidates"){repeat(129){n->it.source.add(app("org.example.$n"))}}
 negative("JD absent"){it.source.removeAt(1)}
 negative("duplicate JD package"){it.source.add(app("com.jingdong.app.mall"))}
 negative("duplicate object model"){it.source.add(it.source[0])}
 negative("wrong model kind"){it.model(1).a=2}
 negative("null model"){it.source[1]=null}
 negative("wrong model class"){it.source[1]=Any()}
 negative("null ResolveInfo"){it.model(1).b=null}
 negative("null ActivityInfo"){it.model(1).b.activityInfo=null}
 negative("blank package"){it.model(1).b.activityInfo.packageName=" "}
 negative("blank activity class"){it.model(1).b.activityInfo.name=""}
 negative("blank native label"){it.model(1).d=" "}
 val wrongArgs=Fixture();val argument=Any();val bad=wrongArgs.run(engine,argument)
 ok(bad.calls==1&&bad.passed?.singleOrNull()===argument&&bad.error is IllegalArgumentException&&wrongArgs.adapter.e.isEmpty(),"nonList passed through once; original reflection argument failure not retried")
 val nullArgs=Fixture();val nc=nullArgs.run(engine,null);ok(nc.calls==1&&nc.passed?.singleOrNull()==null&&nc.error!=null,"null argument passes original once, no synthesized list")
 val throwing=Fixture();throwing.view.throwOnSet=true;val tc=throwing.run(engine)
 ok(tc.calls==1&&tc.error is java.lang.reflect.InvocationTargetException&&tc.error!!.cause?.message=="native setter failed","original setter exception propagates once after valid promotion")
 ok(logs.none{it.contains("PRIVATE")},"read-only failure logs omit private extra or exception data")
 println("PASS $checks actual BrowserChooserRuntime fake-hook assertions; no app selection/permission/launch")
}'''

def jar(group, name, version):
    found = list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
    assert len(found)==1,(name,found)
    return str(found[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
annotations=jar('org.jetbrains','annotations','13.0')
compiler=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,annotations,
    jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
# A small concrete foreign Activity for exact-owner validation.

with tempfile.TemporaryDirectory(prefix='browser-chooser-regression-') as tmp:
    work=Path(tmp);src=work/'src';classes=work/'classes';real=work/'real';src.mkdir();classes.mkdir();real.mkdir()
    java=[]
    for name,text in stubs.items():
        path=src/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);java.append(str(path))
    subprocess.run(['javac','-encoding','UTF-8','-d',str(classes),*java],check=True)
    kt=work/'BrowserChooserTest.kt';kt.write_text(test)
    options_stub=work/'WebMenuOptions.kt';options_stub.write_text('''package com.luckycry.blackearstud.config\ninternal object WebMenuOptions { const val JD_PACKAGE="com.jingdong.app.mall" }\n''')
    actual_cp=':'.join([str(classes),stdlib,annotations])
    subprocess.run(compiler+['-nowarn','-classpath',actual_cp,'-d',str(classes),str(options_stub),str(order),str(runtime),str(kt)],check=True)
    subprocess.run(['java','-cp',':'.join([str(classes),stdlib,annotations]),'com.luckycry.blackearstud.xposed.BrowserChooserTestKt'],check=True)
    # Compile the unmodified production implementation against the real Android37 and API102 artifacts.
    real_cp=':'.join([str(a.android_jar.resolve()),str(a.api_jar.resolve()),stdlib,annotations])
    subprocess.run(compiler+['-classpath',real_cp,'-d',str(real),str(options),str(order),str(runtime)],check=True)
    print('PASS actual BrowserChooserRuntime + WebMenuOptions compile against Android37/API102')

ok(hashlib.sha256(runtime.read_bytes()).hexdigest()==initial_hash and hashlib.sha256(order.read_bytes()).hexdigest()==order_hash,'production runtime and ordering helper remained unchanged by test')
print(f'PASS {checks} pinned DEX/source/startup contracts ({len(contracts)} exact decoded methods)')
print('LIMIT: fake hook/Android objects and static DEX only; no runtime ART, resolver UI, permission, browser launch, or network verified.')
