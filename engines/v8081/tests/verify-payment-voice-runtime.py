#!/usr/bin/env python3
"""Compile four actual voice bridge/observer/file/framing sources together.
Synthetic Android/API102/host/SQL return models and generated AMR bytes only.
No real host, database, phone, network, media or financial operations.
"""
from pathlib import Path
import argparse,ast,hashlib,os,subprocess,tempfile
ROOT=Path(__file__).resolve().parents[1]
def constants(path,name):
 t=ast.parse(path.read_text());v=[n.value for n in t.body if isinstance(n,ast.Assign) and any(isinstance(x,ast.Name) and x.id==name for x in n.targets)];assert len(v)==1
 return ast.literal_eval(v[0])
STUBS={
'Application.kt':'''package android.app
class Application(val filesDir:java.io.File)''',
'Looper.kt':'''package android.os
class Looper {companion object {private val main=Looper();private val current=ThreadLocal<Looper?>();@JvmStatic fun getMainLooper()=main;@JvmStatic fun myLooper()=current.get();fun <T> onMain(work:()->T):T {val old=current.get();current.set(main);try{return work()}finally{current.set(old)}}}}''',
'Handler.kt':'''package android.os
class Handler(val looper:Looper=Looper.getMainLooper()) {
 private data class Entry(val owner:Handler,val run:Runnable,val at:Long)
 fun post(r:Runnable):Boolean {queue.add(Entry(this,r,now));return true}
 fun postDelayed(r:Runnable,d:Long):Boolean {queue.add(Entry(this,r,now+d));return true}
 fun removeCallbacks(r:Runnable){queue.removeAll{it.owner===this&&it.run===r}}
 companion object {private val queue=java.util.ArrayList<Entry>();private var now=0L
 fun drain(){var n=0;while(true){val e=queue.firstOrNull{it.at<=now}?:return;queue.remove(e);check(++n<1000);Looper.onMain{e.run.run()}}}
 fun advance(ms:Long){now+=ms;drain()};fun reset(){queue.clear();now=0}}
}''',
'Env.kt':'''package fake
import java.lang.reflect.Member
import java.io.File
object Env {
 var hooks:((Member,Any?,List<Any?>,()->Any?)->Any?)?=null
 lateinit var root:File
 var account="account";var raw=1L;var startNull=false;var finishReturn=true;var saveReturn=true;var sendReturn=true;var sendThrow=false;var autoResponse=true;var current=true
 var starts=0;var finishes=0;var sends=0;var constructors=0;var sqls=0;var updates=0
 var afterFinish:(()->Unit)?=null
 var record:j91.d1?=null;var last:j91.o?=null;var observedBytes:ByteArray?=null
 const val name="amr_synthetic"
 fun call(owner:Any?,method:Member,args:List<Any?>,original:()->Any?):Any?=hooks?.invoke(method,owner,args,original)?:original()
 fun reset(r:File){root=r;account="account";raw=1;startNull=false;finishReturn=true;saveReturn=true;sendReturn=true;sendThrow=false;autoResponse=true;current=true;starts=0;finishes=0;sends=0;constructors=0;sqls=0;updates=0;afterFinish=null;record=null;last=null;observedBytes=null;hooks=null}
 fun target(name:String):File {val md=java.security.MessageDigest.getInstance("MD5").digest(name.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)};return File(File(File(root,md.take(2)),md.substring(2,4)),"msg_$name.amr")}
 fun send(task:j91.o):Boolean {check(android.os.Looper.myLooper()===android.os.Looper.getMainLooper());sends++;last=task;task.g=record!!.m;task.h=record!!.c
 if(autoResponse){android.os.Handler().post{task.onGYNetEnd(0,0,0,"",null,null)}}
 if(sendThrow)throw IllegalStateException("synthetic queue failure")
 return sendReturn}
}''',
'VoiceModels.kt':'''package j91
import fake.Env
class d1 {@JvmField var a=-1;@JvmField var b="";@JvmField var c="";@JvmField var n="";@JvmField var j=12345L;@JvmField var i=1;@JvmField var m=0L;@JvmField var e=0L;@JvmField var h=0;@JvmField var l=0;@JvmField var f=0;@JvmField var x=""}
class n1 {fun U1(s:d1):Boolean=Env.call(this,javaClass.getDeclaredMethod("U1",d1::class.java),listOf(s)) {
 val v=android.content.ContentValues();v.put("FileName",s.b);v.put("User",s.c);v.put("Human",s.n);v.put("CreateTime",s.j);v.put("Status",s.i);v.put("MsgLocalId",s.m);v.put("MsgId",s.e)
 com.tencent.wcdb.database.SQLiteDatabase().insert("voiceinfo","FileName",v);true} as Boolean}
class e1 {companion object {
 @JvmStatic fun h(talker:String,prefix:String):String? {check(android.os.Looper.myLooper()!==android.os.Looper.getMainLooper());Env.starts++;if(Env.startNull)return null;val s=d1().apply{b=Env.name;c=talker;n=Env.account};Env.record=s;n1().U1(s);return s.b}
 @JvmStatic fun u(name:String,duration:Int,scene:Int,msg:com.tencent.mm.storage.i9?,source:String?):Boolean {Env.finishes++;check(scene==1&&msg==null&&source==null);val s=Env.record!!;check(name==s.b);Env.observedBytes=Env.target(name).readBytes();s.i=3;s.m=101;s.h=Env.observedBytes!!.size;s.l=duration;s.x=s.c;val ok=x(s);Env.afterFinish?.invoke();return Env.finishReturn&&ok}
 @JvmStatic fun x(s:d1):Boolean=Env.call(null,e1::class.java.getDeclaredMethod("x",d1::class.java),listOf(s)){Env.updates++;Env.saveReturn} as Boolean
}}
class o(@JvmField val f:String,@JvmField val i:Int) {
 @JvmField var g=0L;@JvmField var h="";var partial=false
 init {check(android.os.Looper.myLooper()===android.os.Looper.getMainLooper());Env.constructors++}
 fun onGYNetEnd(id:Int,err:Int,code:Int,text:String?,network:com.tencent.mm.network.y0?,bytes:ByteArray?) {Env.call(this,javaClass.getDeclaredMethod("onGYNetEnd",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,String::class.java,com.tencent.mm.network.y0::class.java,ByteArray::class.java),listOf(id,err,code,text,network,bytes)) {
 val s=Env.record!!;if(partial){s.f=1;s.i=3;e1.x(s)}else {s.f=s.h;s.i=99;s.e=201;e1.x(s);H(100,null)};null}}
 fun H(code:Int,text:String?) {Env.call(this,javaClass.getDeclaredMethod("H",Int::class.javaPrimitiveType,String::class.java),listOf(code,text)){null}}
}''',
'Database.kt':'''package com.tencent.wcdb.database
class SQLiteDatabase {fun insert(table:String,column:String?,v:android.content.ContentValues):Long=fake.Env.call(this,javaClass.getDeclaredMethod("insert",String::class.java,String::class.java,android.content.ContentValues::class.java),listOf(table,column,v)){fake.Env.sqls++;fake.Env.raw} as Long}''',
'Compat.kt':'''package com.tencent.wcdb.compat
class SQLiteDatabase {fun insertOrThrow(table:String,column:String?,v:android.content.ContentValues):Long=fake.Env.call(this,javaClass.getDeclaredMethod("insertOrThrow",String::class.java,String::class.java,android.content.ContentValues::class.java),listOf(table,column,v)){fake.Env.raw} as Long}''',
'Services.kt':'''package com.luckycry.blackearstud.payment
internal class PaymentServices80(loader:ClassLoader){fun account()=fake.Env.account;fun send(request:Any)=fake.Env.send(request as j91.o)}
internal class PaymentMediaReply80 {enum class Outcome {ACCEPTED,SUBMITTED_UNKNOWN,NOT_SUBMITTED}}''',
'Path.kt':'''package fw
open class p0 {fun Yj(key:i06.x,name:String,create:Boolean):String {val target=fake.Env.target(name);if(create)target.parentFile.mkdirs();return target.absolutePath}}''',
'VoiceService.kt':'''package gw
class h1:fw.p0()''',
'Getter.kt':'''package dn5
class n0 {companion object {@JvmStatic fun c(type:Class<*>):Any=gw.h1()}}''',
'Key.kt':'''package i06
class x {companion object {@JvmField val j=x()}}''',
'Root.kt':'''package com.tencent.mm.vfs
class x7 {companion object {@JvmStatic fun b(name:String):String {check(name=="voice2");return fake.Env.root.absolutePath}}}''',
'Network.kt':'package com.tencent.mm.network\ninterface y0',
'Message.kt':'package com.tencent.mm.storage\nclass i9',
}
def artifact(cache,g,n,v):
 hits=list((cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(hits)==1,(n,hits)
 return str(hits[0])
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
 shared=constants(ROOT/'tests/verify-payment-voice-observer.py','STUBS')
 stubs={'ContentValues.kt':shared['ContentValues.kt'],'XposedInterface.kt':shared['XposedInterface.kt'],**STUBS}
 names=['PaymentVoiceReply80.kt','PaymentVoiceResultObserver80.kt','PaymentOwnedMediaFile.kt','PaymentAmrNb.kt'];payment=ROOT/'app/src/main/java/com/luckycry/blackearstud/payment';sources=[payment/n for n in names]
 before={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}
 std=artifact(a.cache,'org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=artifact(a.cache,'org.jetbrains','annotations','13.0')
 compiler=os.pathsep.join([artifact(a.cache,'org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,artifact(a.cache,'org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),artifact(a.cache,'org.jetbrains.kotlin','kotlin-reflect','1.6.10')])
 with tempfile.TemporaryDirectory(prefix='blackearstud-voice-runtime-') as t:
  w=Path(t);paths=[]
  for n,s in stubs.items():
   f=w/n;f.write_text(s);paths.append(str(f))
  classes=w/'classes';cp=os.pathsep.join([str(classes),std,ann])
  subprocess.run(['java','-Xmx512m','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',os.pathsep.join([std,ann]),'-d',str(classes),*[str(p) for p in sources],*paths,str(ROOT/'tests/payment-voice-runtime.test.kt')],check=True,timeout=120)
  subprocess.run(['java','-Xmx256m','-cp',cp,'com.luckycry.blackearstud.payment.Payment_voice_runtime_testKt',str(w/'fixtures')],check=True,timeout=45)
 assert before=={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sources},'Production changed while testing'
 print('Four actual production sources compiled together; generated AMR/files and synthetic Android/hooks/host/SQL only, NOT device, database or voice/network verification.')
if __name__=='__main__':main()
