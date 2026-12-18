#!/usr/bin/env python3
"""Compile real ArticleAdsRuntime with ABI substitutes and an independent Groovy JSON parser.

No WeChat/Android/device execution. org.json adapter uses cached Groovy JsonSlurper/
JsonOutput (not hand-written fake ad decisions). Optional real API102/SDK compilation.
"""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',required=True,type=Path)
p.add_argument('--api-jar',type=Path)
p.add_argument('--android-jar',type=Path)
a=p.parse_args()
if bool(a.api_jar)!=bool(a.android_jar):p.error('supply --api-jar and --android-jar together')
root=Path(__file__).resolve().parents[1]
actual=root/'app/src/main/java/com/luckycry/blackearstud/xposed/ArticleAdsRuntime.kt'
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=jar('org.jetbrains','annotations','13.0')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
command=['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
gradle=root.parent/'blackearstud-build-env/gradle/gradle-9.7.1/lib'
groovy=[str(gradle/'groovy-4.0.32.jar'),str(gradle/'groovy-json-4.0.32.jar')]
for f in groovy:assert Path(f).is_file(),f
with tempfile.TemporaryDirectory(prefix='blackearstud-article-ads-') as temp:
 work=Path(temp);src=work/'src';classes=work/'classes';classes.mkdir()
 def put(name,text):
  f=src/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);return f
 stubs={
 'android/app/Application.java':'package android.app;public class Application{}',
 'android/content/SharedPreferences.java':'package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean d);}',
 'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.lang.reflect.Executable;import java.util.List;public interface XposedInterface{HookBuilder hook(Executable e);interface HookBuilder{HookBuilder setId(String s);HookHandle intercept(Hooker h);}interface HookHandle{void unhook();}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object> getArgs();Object getThisObject();Object proceed()throws Throwable;Object proceed(Object[] a)throws Throwable;}}''',
 'com/tencent/mm/plugin/brandservice/api/TransferRequestInfo.java':'''package com.tencent.mm.plugin.brandservice.api;public class TransferRequestInfo{public String e;public gd5.za4 h=new gd5.za4();}''',
 'com/tencent/mm/plugin/brandservice/api/TransferResultInfo.java':'''package com.tencent.mm.plugin.brandservice.api;public class TransferResultInfo{}''',
 'gd5/za4.java':'package gd5;public class za4{public String d;}',
 'zw1/g0.java':'''package zw1;public interface g0{boolean a(com.tencent.mm.plugin.brandservice.api.TransferRequestInfo r);void b(com.tencent.mm.plugin.brandservice.api.TransferResultInfo r);}''',
 'i65/d.java':'''package i65;public class d implements zw1.g0{public String a,b;public java.lang.ref.WeakReference<Object> c;public d(String id,String fn,Object handler){a=id;b=fn;c=new java.lang.ref.WeakReference<>(handler);}public boolean a(com.tencent.mm.plugin.brandservice.api.TransferRequestInfo r){return false;}public void b(com.tencent.mm.plugin.brandservice.api.TransferResultInfo r){}}''',
 'ny1/m.java':'''package ny1;public class m{public void c(com.tencent.mm.plugin.brandservice.api.TransferRequestInfo r,zw1.g0 c){}}''',
 'v45/o.java':'''package v45;public class o{public void doCallback(String id,String status,java.util.Map values){}}''',
 'org/json/JSONObject.java':'''package org.json;import java.util.*;public class JSONObject{final Map<String,Object> map;public JSONObject(Map<String,Object> m){map=m;}public Object opt(String k){Object v=map.get(k);if(v instanceof Map)return new JSONObject((Map)v);if(v instanceof List)return new JSONArray((List)v);return v;}public int length(){return map.size();}public Object remove(String k){return map.remove(k);}public String toString(){return groovy.json.JsonOutput.toJson(map);}}''',
 'org/json/JSONArray.java':'''package org.json;import java.util.*;public class JSONArray{final List list;public JSONArray(List a){list=a;}public int length(){return list.size();}}''',
 'org/json/JSONTokener.java':r'''package org.json;public class JSONTokener{public static int parses;private final String raw;private int end;public JSONTokener(String s){raw=s;}public Object nextValue(){parses++;int depth=0;boolean str=false,esc=false,started=false;end=raw.length();for(int i=0;i<raw.length();i++){char c=raw.charAt(i);if(str){if(esc)esc=false;else if(c==92)esc=true;else if(c=='"')str=false;}else if(c=='"')str=true;else if(c=='{'||c=='['){depth++;started=true;}else if(c=='}'||c==']'){depth--;if(started&&depth==0){end=i+1;break;}}}Object v=new groovy.json.JsonSlurper().parseText(raw.substring(0,end));if(v instanceof java.util.Map)return new JSONObject((java.util.Map)v);if(v instanceof java.util.List)return new JSONArray((java.util.List)v);return v;}public char nextClean(){while(end<raw.length()){char c=raw.charAt(end++);if(c>' ')return c;}return 0;}}'''
 }
 for name,text in stubs.items():put(name,text)
 subprocess.run(['javac','-cp',':'.join(groovy),'-d',str(classes)]+[str(src/n) for n in stubs],check=True)
 feature=put('FeatureOptions.kt','package com.luckycry.blackearstud.config\nobject FeatureOptions{const val KEY_ARTICLE_ADS="article_ads_block_enabled"}\n')
 test=put('ArticleAdsRuntimeTest.kt',r'''package com.luckycry.blackearstud.xposed
import android.app.Application
import android.content.SharedPreferences
import com.tencent.mm.plugin.brandservice.api.TransferRequestInfo as Request
import com.tencent.mm.plugin.brandservice.api.TransferResultInfo as Result
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import org.json.JSONTokener
private var checks=0
private fun test(ok:Boolean,label:String){check(ok){"article check $checks: $label"};checks++}
private class Prefs:SharedPreferences{var on=false;var fail=false;override fun getBoolean(k:String,d:Boolean):Boolean{test(k=="article_ads_block_enabled"&&!d,"fixed default-off flag");if(fail)throw IllegalStateException("PRIVATE_PREF");return on}}
private class Call(val owner:Any?,val values:List<Any?>,val action:(List<Any?>)->Any?):X.Chain{
 var calls=0;var given:List<Any?>?=null
 override fun getThisObject()=owner
 override fun getArgs()=values
 override fun proceed():Any?{calls++;given=values;return action(values)}
 override fun proceed(a:Array<Any?>):Any?{calls++;given=a.toList();return action(a.toList())}
}
private class Engine:X{
 val hooks=linkedMapOf<String,X.Hooker>();var installed=0;var unhooks=0;var failAt=0
 override fun hook(e:Executable):X.HookBuilder=object:X.HookBuilder{
  var id=""
  override fun setId(s:String):X.HookBuilder{ id=s;return this }
  override fun intercept(h:X.Hooker):X.HookHandle{installed++;if(installed==failAt)throw IllegalStateException("PRIVATE_INSTALL");hooks[id]=h;return object:X.HookHandle{override fun unhook(){unhooks++;hooks.remove(id)}}}
 }
 fun invoke(short:String,c:Call):Any?=hooks.getValue("blackearstud.article_ads.$short").intercept(c)
}
private data class F(val e:Engine,val p:Prefs,val callback:i65.d,val handler:v45.o,val logs:MutableList<String>)
private fun fixture(p:Prefs=Prefs()):F{val e=Engine();val log=mutableListOf<String>();val r=ArticleAdsRuntime(e,Application(),p){s,t->log+=s+":"+t?.message};r.install(ClassLoader.getSystemClassLoader());r.install(ClassLoader.getSystemClassLoader());test(e.installed==3,"exact three idempotent hooks");val h=v45.o();return F(e,p,i65.d("cb1","webTransfer",h),h,log)}
private fun request(f:F,origin:String="https://mp.weixin.qq.com/s?__biz=x",url:String="https://mp.weixin.qq.com/mp/get-other-data",cb:Any=f.callback):Call{
 val info=Request().apply{e=origin;h.d=url};return Call(ny1.m(),listOf(info,cb)){null}.also{f.e.invoke("correlate",it);test(it.calls==1&&it.given!![0]===info&&it.given!![1]===cb,"request parameters untouched once")}
}
private fun deliver(f:F,values:Map<*,*>,owner:Any=f.handler,id:String="cb1",status:String="webTransfer:ok",scope:Boolean=true):Call{
 val c=Call(owner,listOf(id,status,values)){"NATIVE"}
 if(scope){val native=Call(f.callback,listOf(Result())){f.e.invoke("payload",c)};test(f.e.invoke("response_scope",native)=="NATIVE","native response result identity");test(native.calls==1,"response once")}
 else f.e.invoke("payload",c)
 test(c.calls==1,"delivery once");return c
}
private fun parsed(s:String)=groovy.json.JsonSlurper().parseText(s) as Map<*,*>
fun main(){
 val f=fixture();val marker=Any();val ad="""{"ad_slot_data":{"slots":[{"id":1}]},"body":"正文","nested":{"ad_slot_data":"not-ad","x":[1,true,null]}}"""
 val original=linkedMapOf<Any,Any>("result" to ad,"header" to marker,"errCode" to 0)
 request(f);val disabled=deliver(f,original);test(disabled.given!![2]===original,"off original Map");test(JSONTokener.parses==0,"off zero parse")
 f.p.on=true;request(f);val hit=deliver(f,original);val copy=hit.given!![2] as Map<*,*>;test(copy!==original&&copy["header"]===marker,"fresh map preserves unrelated identity");test(hit.given!![0]=="cb1"&&hit.given!![1]=="webTransfer:ok","callback selectors untouched");val data=parsed(copy["result"] as String);test("ad_slot_data" !in data,"only structured top-level slot removed");test(data["body"]=="正文"&&(data["nested"] as Map<*,*>)["ad_slot_data"]=="not-ad","mixed body/nested fields preserved");test(original["result"]==ad,"original JSON not mutated")
 for(raw in listOf("""{"ad_slot_data":[]} ""","""{"ad_slot_data":{}}""","""{"ad_slot_data":"article word"}""","""{"body":"ad_slot_data"}""","""{"body":{"ad_slot_data":[1]}}""","""[ {"ad_slot_data":[1]} ]""","""{"ad_slot_data":[1]} trailing""","""{"ad_slot_data":[1]""")){
  request(f);val m=mapOf("result" to raw);test(deliver(f,m).given!![2]===m,"unknown/malformed/empty/non-top-level result native")
 }
 request(f);val array=deliver(f,mapOf("result" to """{"ad_slot_data":[{"id":2}],"ret":0}"""));test(parsed((array.given!![2] as Map<*,*>)["result"] as String)["ret"]==0,"array slot is removable without emptying response")
 for((origin,url) in listOf("https://evil/mp" to "https://mp.weixin.qq.com/mp/ad", "https://mp.weixin.qq.com/s" to "https://evil/mp/ad", "http://mp.weixin.qq.com/s" to "https://mp.weixin.qq.com/mp/ad", "https://mp.weixin.qq.com/other" to "https://mp.weixin.qq.com/mp/ad", "https://mp.weixin.qq.com/s" to "https://mp.weixin.qq.com/pay/ad", "https://mp.weixin.qq.com.evil/s" to "https://mp.weixin.qq.com/mp/ad")){
  request(f,origin,url);test(deliver(f,original).given!![2]===original,"unknown origin/endpoint native")
 }
 for(status in listOf("webTransfer:fail","extTransfer:ok","transfer:ok")){request(f);test(deliver(f,original,status=status).given!![2]===original,"wrong callback selector native")}
 request(f);test(deliver(f,original,owner=v45.o()).given!![2]===original,"wrong handler native")
 request(f);test(deliver(f,original,id="other").given!![2]===original,"wrong callback id native")
 request(f);test(deliver(f,original,scope=false).given!![2]===original,"no sync callback scope native")
 val before=JSONTokener.parses;request(f);deliver(f,mapOf("result" to "{\"ad_slot_data\":[1],\"body\":\""+"x".repeat(262144)+"\"}"));test(JSONTokener.parses==before,"oversize zero parse")
 request(f);deliver(f,mapOf("result" to "{\"ad_slot_data\":[1],\"n\":"+"[".repeat(65)+"1"+"]".repeat(65)+"}"));test(JSONTokener.parses==before,"depth budget zero parse")
 request(f);f.p.on=false;val noRead=object:AbstractMap<Any,Any>(){override val entries:Set<Map.Entry<Any,Any>> get()=error("PAYLOAD_READ");override fun get(key:Any):Any=error("PAYLOAD_READ")};deliver(f,noRead);test(JSONTokener.parses==before,"disabled between request/response zero parse")
 f.p.on=true;f.p.fail=true;request(f);deliver(f,original);f.p.fail=false
 val sentinel=IllegalStateException("PRIVATE_DOWNSTREAM");request(f);val throwing=Call(f.callback,listOf(Result())){throw sentinel};try{f.e.invoke("response_scope",throwing);error("throw swallowed")}catch(t:Throwable){test(t===sentinel&&throwing.calls==1,"response native exception once and identity")}
 test(deliver(f,original,scope=false).given!![2]===original,"finally clears failed scope")
 request(f);val nativePayload=Call(f.handler,listOf("cb1","webTransfer:ok",original)){throw sentinel};val receive=Call(f.callback,listOf(Result())){f.e.invoke("payload",nativePayload)};try{f.e.invoke("response_scope",receive);error("throw swallowed")}catch(t:Throwable){test(t===sentinel&&nativePayload.calls==1&&receive.calls==1,"transformed downstream exception never replayed")}
 for(stage in 1..3){val engine=Engine().apply{failAt=stage};val r=ArticleAdsRuntime(engine,Application(),Prefs()){_,_->};try{r.install(ClassLoader.getSystemClassLoader());error("install accepted")}catch(_:IllegalStateException){};test(engine.hooks.isEmpty()&&engine.unhooks==stage-1,"partial install rollback");engine.failAt=0;r.install(ClassLoader.getSystemClassLoader());test(engine.hooks.size==3,"retry after install failure")}
 // Duplicate delivery cannot inherit a consumed request correlation.
 request(f);deliver(f,original);test(deliver(f,original).given!![2]===original,"one-shot request consumption")
 // extTransfer is a separate confirmed native selector, not a substring match.
 f.callback.b="extTransfer";request(f);val ext=deliver(f,original,status="extTransfer:ok")
 test((ext.given!![2] as Map<*,*>)["result"]!=ad,"actual extTransfer selector supported");f.callback.b="webTransfer"
 for(url in listOf("https://mp.weixin.qq.com:443/mp/ad","https://user@mp.weixin.qq.com/mp/ad","https://mp.weixin.qq.com.evil/mp/ad","not a URL")){
  request(f,url=url);test(deliver(f,original).given!![2]===original,"unknown URL syntax/authority native")
 }
 f.callback.b="otherTransfer";request(f);test(deliver(f,original).given!![2]===original,"unknown function not registered");f.callback.b="webTransfer"
 val parseCount=JSONTokener.parses;f.p.fail=true;request(f);deliver(f,original);test(JSONTokener.parses==parseCount,"failing preference zero parse");f.p.fail=false
 // A failed nested callback must restore the enclosing synchronous response scope.
 request(f);val outer=Call(f.callback,listOf(Result())){
  val h2=v45.o();val c2=i65.d("cb2","webTransfer",h2)
  request(f,cb=c2)
  val inner=Call(c2,listOf(Result())){throw sentinel}
  try{f.e.invoke("response_scope",inner)}catch(t:Throwable){test(t===sentinel&&inner.calls==1,"nested native throw identity")}
  val delivery=Call(f.handler,listOf("cb1","webTransfer:ok",original)){it[2]}
  val filtered=f.e.invoke("payload",delivery) as Map<*,*>
  test(filtered!==original&&parsed(filtered["result"] as String)["body"]=="正文","outer context restored after nested throw")
  null
 };f.e.invoke("response_scope",outer);test(outer.calls==1,"outer native callback not replayed")
 test(deliver(f,original,scope=false).given!![2]===original,"final nested outer cleanup")
 test(f.logs.none{it.contains("PRIVATE")||it.contains("正文")||it.contains("https:")},"reports contain no payload/url/raw cause")
 println("PASS $checks real ArticleAdsRuntime JVM assertions (ABI substitutes, independent JSON parser; not WeChat)")
}''')
 runtime=':'.join([str(classes),stdlib,annotations]+groovy)
 subprocess.run(command+['-classpath',runtime,'-d',str(classes),str(actual),str(feature),str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.ArticleAdsRuntimeTestKt'],check=True)
 if a.api_jar:
  real=work/'real';real.mkdir();cp=':'.join([str(a.api_jar),str(a.android_jar),stdlib,annotations])
  subprocess.run(command+['-classpath',cp,'-d',str(real),str(actual),str(feature)],check=True)
  print('PASS actual API102/SDK37 ArticleAdsRuntime compilation')
print('BOUNDARY: correlated HTTPS MP article webTransfer/extTransfer only; removes structured top-level ad_slot_data, not entire response; other paths native.')
