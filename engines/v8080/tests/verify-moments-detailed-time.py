#!/usr/bin/env python3
"""Actual SNS detailed-time runtime JVM/API compile; optional pinned native ABI evidence.
Android/native classes are recording substitutes, not device, database or rendering tests.
"""
from pathlib import Path
import argparse,hashlib,json,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True);p.add_argument('--android-jar',type=Path,required=True);p.add_argument('--api-jar',type=Path,required=True);p.add_argument('--reverse',type=Path)
a=p.parse_args();r=Path(__file__).resolve().parents[1];j=r/'app/src/main/java/com/luckycry/blackearstud'
actual=[j/'config/MomentsTimeOptions.kt',j/'xposed/MomentsDetailedTimeRuntime.kt'];before={str(f.relative_to(r)):hashlib.sha256(f.read_bytes()).hexdigest() for f in actual}
assert a.android_jar.is_file() and a.api_jar.is_file()
def jar(g,n,v):
 fs=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(fs)==1,(n,fs);return str(fs[0])
std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0');cmd=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
'android/content/SharedPreferences.java':'package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean d);String getString(String k,String d);}',
'android/content/res/Configuration.java':'package android.content.res;public class Configuration{public static final int UI_MODE_NIGHT_MASK=48,UI_MODE_NIGHT_YES=32;public int uiMode;}',
'android/content/res/Resources.java':'package android.content.res;public class Resources{public Configuration configuration=new Configuration();public Configuration getConfiguration(){return configuration;}}',
'android/content/Context.java':'package android.content;public class Context{}',
'android/content/res/ColorStateList.java':'package android.content.res;public class ColorStateList{public final int color;public ColorStateList(int c){color=c;}}',
'android/graphics/Color.java':'package android.graphics;public class Color{public static int parseColor(String s){return (int)(0xff000000L|Long.parseLong(s.substring(1),16));}}',
'android/os/Bundle.java':'package android.os;public class Bundle{public java.util.Map<String,Object>values=new java.util.HashMap<>();public void putBoolean(String k,boolean v){values.put(k,v);}public void putString(String k,String v){values.put(k,v);}}',
'android/os/Looper.java':'package android.os;public class Looper{static final Looper MAIN=new Looper();public static boolean main=true;public static Looper myLooper(){return main?MAIN:null;}public static Looper getMainLooper(){return MAIN;}}',
'android/widget/TextView.java':'package android.widget;public class TextView{public int writes;public android.content.res.Resources resources=new android.content.res.Resources();public android.content.res.ColorStateList colors=new android.content.res.ColorStateList(0xff010203);public int getCurrentTextColor(){return colors.color;}public android.content.res.ColorStateList getTextColors(){return colors;}public android.content.res.Resources getResources(){return resources;}public void setTextColor(int c){writes++;colors=new android.content.res.ColorStateList(c);}public void setTextColor(android.content.res.ColorStateList c){writes++;colors=c;}public CharSequence getText(){throw new AssertionError("PRIVATE-TEXT");}}',
'com/tencent/mm/plugin/sns/ui/pu.java':'package com.tencent.mm.plugin.sns.ui;public class pu{public static String b(android.content.Context c,long time){return "native";}}',
'yk4/d2.java':'package yk4;public class d2{public android.widget.TextView time=new android.widget.TextView();public android.widget.TextView source=new android.widget.TextView();public android.widget.TextView getPublishTimeText(){return time;}}',
'yk4/o2.java':'package yk4;public class o2 extends d2{public void b(){}public void s(){}}',
'yk4/Child.java':'package yk4;public class Child extends o2{}',
'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.util.*;import java.lang.reflect.*;public interface XposedInterface{HookBuilder hook(Executable m);interface HookBuilder{HookBuilder setId(String id);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object>getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[]a)throws Throwable;}}'''
}
test=r'''package com.luckycry.blackearstud.xposed
import android.content.*
import android.os.*
import android.content.res.*
import android.widget.*
import com.luckycry.blackearstud.config.MomentsTimeOptions as O
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
private var checks=0
private fun ok(v:Boolean,s:String){check(v){"$checks $s"};checks++}
private class Prefs:SharedPreferences{val data=mutableMapOf<String,Any>();var fail=false;override fun getBoolean(k:String,d:Boolean)=if(fail)throw IllegalStateException("PRIVATE-PREF") else data[k]?.let{it as Boolean}?:d;override fun getString(k:String,d:String)=if(fail)throw IllegalStateException("PRIVATE-PREF")else data[k]?.let{it as String}?:d}
private class Engine(val failAt:Int=0):X{val hooks=linkedMapOf<Executable,X.Hooker>();var attempts=0;var undos=0
 override fun hook(m:Executable):X.HookBuilder=object:X.HookBuilder{override fun setId(id:String)=this;override fun intercept(h:X.Hooker):X.HookHandle{attempts++;if(attempts==failAt)throw IllegalStateException("PRIVATE-INSTALL");hooks[m]=h;return X.HookHandle{hooks.remove(m);undos++}}}
 fun call(name:String,owner:Any?,args:List<Any?> = emptyList(),action:()->Any?):Call{val target=hooks.entries.single{it.key.name==name&&(if(owner==null)java.lang.reflect.Modifier.isStatic(it.key.modifiers)else it.key.declaringClass.isInstance(owner))};val c=Call(owner,args,action);c.result=target.value.intercept(c);return c}}
private class Call(val owner:Any?,val argsValue:List<Any?>,val action:()->Any?):X.Chain{var calls=0;var result:Any?=null;override fun getArgs()=argsValue;override fun getThisObject()=owner;override fun proceed():Any?{calls++;return action()};override fun proceed(a:Array<Any?>)=error("native args must not be changed")}
fun main(){
 val prefs=Prefs();val logs=mutableListOf<String>();val engine=Engine();val runtime=MomentsDetailedTimeRuntime(engine,prefs){s,t->logs+=s+":"+t?.message};runtime.install(ClassLoader.getSystemClassLoader());runtime.install(ClassLoader.getSystemClassLoader())
 ok(engine.hooks.size==3&&engine.attempts==3,"exact formatter plus two dedicated publish-label binder hooks installed once")
 fun format(value:Any?,original:Any?="native"):Call=engine.call("b",null,listOf(Context(),value)){original}
 ok(!O.enabled(prefs)&&!O.enabled(null),"default/null settings disabled")
 val off=format(1700000000000L);ok(off.calls==1&&off.result=="native","disabled formatter returns native result after once")
 prefs.data[O.KEY_ENABLED]=true
 val known=format(1700000000000L);ok(known.calls==1&&known.result=="2023-11-15 06:13:20","native argument is milliseconds, Shanghai exact seconds")
 ok(format(1000L).result=="1970-01-01 08:00:01","positive historical epoch not arbitrarily cut off")
 ok(format(253402271999999L).result=="9999-12-31 23:59:59","documented Shanghai maximum handled")
 for(v in listOf<Any?>(null,0L,-1L,Long.MIN_VALUE,Long.MAX_VALUE,253402272000000L,1000,1000.0,"SENSITIVE")){val c=format(v);ok(c.calls==1&&c.result=="native","invalid timestamp keeps native once")}
 ok(format(1700000000000L,null).result==null,"unexpected native null result preserved")
 val nativeError=IllegalStateException("PRIVATE-NATIVE");var calls=0
 try{engine.call("b",null,listOf(Context(),1700000000000L)){calls++;throw nativeError};error("expected")}catch(t:Throwable){ok(t===nativeError&&calls==1,"native formatter exception propagated once")}
 prefs.fail=true;ok(format(1700000000000L).result=="native","preferences failure disables safely");prefs.fail=false
 prefs.data[O.KEY_ENABLED]="bad";ok(format(1700000000000L).result=="native","wrong boolean primitive disabled");prefs.data[O.KEY_ENABLED]=true
 for(v in listOf("#abcdef","#ABCDEF","#FFabcdef")){ok(O.normalizeColor(v)=="#ABCDEF"&&O.validColor(v),"only opaque normalized HEX")}
 for(v in listOf<String?>(null,"red","#abc","#00ABCDEF","#80ABCDEF","#FFFFF"," #ABCDEF","#GGGGGG")){ok(O.normalizeColor(v)==null&&!O.validColor(v),"invalid/nonopaque color rejected")}
 ok(O.lightColor(prefs)=="#737373"&&O.darkColor(prefs)=="#AAAAAA","independent fixed defaults")
 prefs.data[O.KEY_LIGHT]="#FF123456";prefs.data[O.KEY_DARK]="#abcdef";ok(O.lightColor(prefs)=="#123456"&&O.darkColor(prefs)=="#ABCDEF","stored colors normalized")
 val bundle=Bundle();O.writeTo(bundle,prefs);ok(bundle.values[O.KEY_ENABLED]==true&&bundle.values[O.KEY_LIGHT]=="#123456"&&bundle.values[O.KEY_DARK]=="#ABCDEF","snapshot helper writes exactly typed values")
 ok(bundle.values.keys==O.allowedColorKeys+O.KEY_ENABLED,"only dedicated feature keys emitted")
 prefs.data[O.KEY_LIGHT]=3;ok(O.lightColor(prefs)==O.DEFAULT_LIGHT,"wrong color primitive defaults");prefs.data[O.KEY_LIGHT]="#123456"
 val row=yk4.o2();val nativeColors=row.time.textColors;val sourceColors=row.source.textColors
 var bindCalls=0;val bind=engine.call("b",row){bindCalls++;null};ok(bind.calls==1&&bindCalls==1&&row.time.currentTextColor==0xff123456.toInt(),"native binder once then only publish time recolored")
 ok(row.source.textColors===sourceColors&&row.source.writes==0,"source/location labels never touched")
 val stableWrites=row.time.writes;repeat(4){engine.call("s",row){null}};ok(row.time.writes==stableWrites,"nested/repeated s/b no redundant stable color writes")
 row.time.resources.configuration.uiMode=32;engine.call("s",row){null};ok(row.time.currentTextColor==0xffabcdef.toInt(),"dark mode uses separate configured color")
 prefs.data[O.KEY_ENABLED]=false;engine.call("b",row){null};ok(row.time.textColors===nativeColors,"disable next binding restores owned native ColorStateList")
 prefs.data[O.KEY_ENABLED]=true;row.time.resources.configuration.uiMode=0;engine.call("b",row){null};val newer=ColorStateList(0xff778899.toInt());row.time.setTextColor(newer);prefs.data[O.KEY_ENABLED]=false;engine.call("s",row){null};ok(row.time.textColors===newer,"native newer color wins over stale module restore")
 prefs.data[O.KEY_ENABLED]=true;row.time=TextView();val originalNew=row.time.textColors;engine.call("b",row){null};prefs.data[O.KEY_ENABLED]=false;engine.call("b",row){null};ok(row.time.textColors===originalNew,"recycled new label has independent restore state")
 prefs.data[O.KEY_ENABLED]=true;Looper.main=false;val writes=row.time.writes;engine.call("s",row){null};Looper.main=true;ok(row.time.writes==writes,"off-main binder leaves view untouched")
 val child=yk4.Child();engine.call("b",child){null};ok(child.time.currentTextColor==0xff123456.toInt(),"official item subclasses inherit exact binder role")
 var badBindCalls=0;try{engine.call("s",row){badBindCalls++;throw nativeError};error("expected")}catch(t:Throwable){ok(t===nativeError&&badBindCalls==1,"native bind failure not swallowed or replayed")}
 val beforeParallel=checks;val results=java.util.Collections.synchronizedList(mutableListOf<Any?>());val threads=(1..8).map{Thread{repeat(60){results.add(format(1700000000000L).result)}}};threads.forEach{it.start()};threads.forEach{it.join()};ok(results.size==480&&results.all{it=="2023-11-15 06:13:20"},"per-call formatter thread-safe with no shared mutable date formatter")
 for(i in 1..3){val broken=Engine(i);MomentsDetailedTimeRuntime(broken,prefs){s,t->logs+=s+":"+t?.message}.install(ClassLoader.getSystemClassLoader());ok(broken.hooks.isEmpty()&&broken.undos==i-1,"partial installation rollback")}
 ok(logs.none{it.contains("PRIVATE")},"only error type no private exception messages logged")
 println("PASS $checks actual MomentsDetailedTimeRuntime/Options JVM assertions (substitutes; not device/render)")
}
'''
with tempfile.TemporaryDirectory(prefix='blackearstud-moments-time-') as tmp:
 w=Path(tmp);src=w/'src';classes=w/'classes';classes.mkdir()
 def put(name,text):
  f=src/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);return f
 js=[put(n,t) for n,t in stubs.items()];subprocess.run(['javac','-d',str(classes)]+list(map(str,js)),check=True)
 t=put('TimeTest.kt',test);cp=':'.join([str(classes),std,ann]);subprocess.run(cmd+['-classpath',cp,'-d',str(classes)]+list(map(str,actual+[t])),check=True);subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.TimeTestKt'],check=True)
 out=w/'real';out.mkdir();subprocess.run(cmd+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),std,ann]),'-d',str(out)]+list(map(str,actual)),check=True)
 print('PASS actual API102/SDK37 detailed-time Runtime + Options compile')
s=actual[1].read_text()
for forbidden in ['getText(', 'getTag(', 'getContentDescription(', 'getIntent(', 'getSharedPreferences(', 'java.io','java.net','ContentResolver','setText(', 'setVisibility(', 'getUserName(', 'execSQL', 'update(']:assert forbidden not in s,forbidden
assert 'SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)' in s and 'Asia/Shanghai' in s
print('PASS no message/account/text/model/DB/network/global-Date/TextView-hook boundary')
if a.reverse:
 rev=a.reverse.resolve();apk=rev/'weixin8080android3220_arm64.apk';count=0
 def check(v,label):
  global count
  assert v,label
  count+=1
 def run(args):return subprocess.run(args,cwd=rev,text=True,capture_output=True,check=True).stdout
 def query(sql):return run([str(rev/'dexsql'),'query-cache','--cache-file',str(rev/'cache/cache.dxc2'),'--sql',sql])
 def decode(desc):
  defs=query("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'")
  rows=[[x.strip() for x in l.split('|')[1:-1]] for l in defs.splitlines() if l.startswith('|')][1:]
  check(len(rows)==1 and rows[0][0]=='14','unique pinned method '+desc);check(int(rows[0][2])&1,'public method '+desc)
  return run([str(rev/'dexsql'),'decode','--input',str(apk),'--file-id','14','--method',desc])
 check(hashlib.sha256(apk.read_bytes()).hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','fixed official 8.0.80/3220 ARM64')
 fmt=decode('Lcom/tencent/mm/plugin/sns/ui/pu;->b(Landroid/content/Context;J)Ljava/lang/String;')
 model=decode('Lcl4/p;->f1()Ljava/lang/String;')
 bind=decode('Lyk4/o2;->b()V');basic=decode('Lyk4/o2;->s()V');getter=decode('Lyk4/d2;->getPublishTimeText()Landroid/widget/TextView;')
 check('->getCreateTime()I' in model and 'int-to-long' in model and '0x3e8' in model and 'mul-long' in model,'SNS createTime seconds converted to milliseconds before formatter')
 check('->b(Landroid/content/Context;J)Ljava/lang/String;' in model and 'getTimeString' in model,'modern Improve directly consumes exact formatter')
 check('getPublishTimeText()Landroid/widget/TextView;' in bind and '->f1()Ljava/lang/String;' in bind and '->setText(Ljava/lang/CharSequence;)V' in bind,'modern bound publish label consumes model time')
 check('Lyk4/o2;->b()V' in basic,'modern full basic binder calls publish-time refresh')
 check('->q:Landroid/widget/TextView;' in getter and 'getPublishTimeText' in getter,'getter returns dedicated time label only')
 callers=query("SELECT DISTINCT file_id,method FROM method_calls WHERE callee='Lcom/tencent/mm/plugin/sns/ui/pu;->b(Landroid/content/Context;J)Ljava/lang/String;'")
 check('Lcl4/p;->f1()' in callers and 'Lcom/tencent/mm/plugin/sns/data/a1;->F0' in callers,'both old and Improve timeline use target')
 check('Comment' not in callers,'comments are not consumers of timeline b formatter')
 print(f'PASS {count} pinned-official-APK SNS timeline formatter / Improve time label ABI assertions')
after={str(f.relative_to(r)):hashlib.sha256(f.read_bytes()).hexdigest() for f in actual};assert after==before,'production input drift'
print('PASS detailed-time production hashes stable '+json.dumps(after,sort_keys=True))
