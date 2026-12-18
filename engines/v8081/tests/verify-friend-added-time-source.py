#!/usr/bin/env python3
"""Compile/exercise actual FreeMoe-aligned native time bridge; no host/user DB execution.

The di5.d stub models only the native ABI and current-account resolution timing.
It does not claim to prove native SQL, friendship semantics or actual Android IO.
"""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path)
a=p.parse_args()
root=Path(__file__).resolve().parents[1]
source=root/'app/src/main/java/com/luckycry/blackearstud/xposed/FriendAddedTimeSource.kt'
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0')
cmd=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
 'android/os/Looper.java':'''package android.os;public class Looper{private static final Looper MAIN=new Looper();public static boolean main;public static Looper myLooper(){return main?MAIN:null;}public static Looper getMainLooper(){return MAIN;}}''',
 'kotlin/jvm/internal/j.java':'''package kotlin.jvm.internal;public final class j {}''',
 'zp0/b0.java':'''package zp0;public class b0{public final FakeDb f;public b0(FakeDb d){f=d;}public static class FakeDb{public long value;public int calls;public String user;public boolean fail;public FakeDb(long v){value=v;}public long read(String s){calls++;user=s;if(fail)throw new IllegalStateException("private-query");return value;}}}''',
 'zp0/j1.java':'''package zp0;public class j1{public static b0 current;public static int calls;public static boolean fail;public static b0 x(){calls++;if(fail)throw new IllegalStateException("private-account");return current;}}''',
 'di5/d.java':'''package di5;public final class d{public static int constructed,calls;public static boolean failConstruct,failBeforeRead,failAfterRead;public static Object marker;public static String lastUser;public d(kotlin.jvm.internal.j m){constructed++;marker=m;if(failConstruct)throw new IllegalStateException("private-constructor");}public final long c(String user){calls++;lastUser=user;if(failBeforeRead)throw new IllegalStateException("private-native");long v=zp0.j1.x().f.read(user);if(failAfterRead)throw new IllegalStateException("private-after-read");return v;}}'''
}
test=r'''package com.luckycry.blackearstud.xposed
import android.os.Looper
import java.lang.reflect.InvocationTargetException
private var checks=0
private fun ok(v:Boolean,why:String){check(v){"case $checks: $why"};checks++}
private fun cause(t:Throwable?):Throwable? {var c=t;while(c is InvocationTargetException)c=c.targetException;return c}
fun main(){
 val loader=ClassLoader.getSystemClassLoader();val source=FriendAddedTimeSource(loader)
 val first=zp0.b0.FakeDb(1700000000);zp0.j1.current=zp0.b0(first)
 ok(first.calls==0&&zp0.j1.calls==0&&di5.d.calls==0,"reflection setup does not read host account or dates")
 val initialConstruct=di5.d.constructed
 Looper.main=true
 ok(source.read("friend")==null,"main-thread read rejected")
 ok(di5.d.constructed==initialConstruct&&di5.d.calls==0&&zp0.j1.calls==0,"main rejection before native construction/invocation/account resolution")
 Looper.main=false
 for(user in listOf(""," ","bad\n","a".repeat(257),"朋友","bad\tname")){
  ok(source.read(user)==null,"invalid input rejected")
  ok(di5.d.constructed==initialConstruct&&di5.d.calls==0&&first.calls==0,"invalid input performs no native work")
 }
 fun read(user:String,value:Long){
  val beforeCall=di5.d.calls;val beforeAccount=zp0.j1.calls;val beforeConstruct=di5.d.constructed
  ok(source.read(user)==value,"native seconds propagated unchanged")
  ok(di5.d.calls==beforeCall+1&&zp0.j1.calls==beforeAccount+1,"one helper call and current-account resolution per read")
  ok(di5.d.constructed==beforeConstruct+1,"fresh stateless native helper constructed once per read")
  ok(di5.d.marker==null&&di5.d.lastUser==user,"nullable native marker and exact username")
 }
 read("friend",1700000000L)
 ok(first.calls==1&&first.user=="friend","native read goes to current account only")
 for(value in listOf(0L,-1L,Long.MAX_VALUE,Long.MIN_VALUE,4102444800L,1700000000000L)){
  first.value=value;read("friend",value)
 }
 val newer=zp0.b0.FakeDb(1600000000L);val oldCount=first.calls
 zp0.j1.current=zp0.b0(newer);read("other",1600000000L)
 ok(first.calls==oldCount&&newer.calls==1&&newer.user=="other","same Source resolves new account DB; no stored service/DB")
 read("a".repeat(256),1600000000L)
 ok(newer.user=="a".repeat(256),"maximum length passed exactly")
 // Profile policy excludes unusual usernames; Source preserves exact printable input and invents no SQL.
 read("name'",1600000000L)
 ok(newer.user=="name'","no trimming/username rewriting or SQL interpolation in bridge")
 for(mode in 0..3){
  val beforeCalls=di5.d.calls;val beforeDb=newer.calls;val beforeAccount=zp0.j1.calls
  di5.d.failBeforeRead=mode==0;zp0.j1.fail=mode==1;newer.fail=mode==2;di5.d.failAfterRead=mode==3
  var thrown:Throwable?=null
  try{source.read("friend")}catch(t:Throwable){thrown=t}
  ok(thrown!=null,"native failure propagates")
  ok(cause(thrown)?.message==listOf("private-native","private-account","private-query","private-after-read")[mode],"original cause retained")
  ok(di5.d.calls==beforeCalls+1,"native invocation not replayed after failure")
  ok(zp0.j1.calls==beforeAccount+(if(mode==0)0 else 1),"current account resolver not replayed")
  ok(newer.calls==beforeDb+(if(mode<2)0 else 1),"a read that may already have happened is never retried")
  di5.d.failBeforeRead=false;zp0.j1.fail=false;newer.fail=false;di5.d.failAfterRead=false
 }
 val beforeConstruct=di5.d.constructed;val beforeNative=di5.d.calls;val beforeAccount=zp0.j1.calls
 di5.d.failConstruct=true
 var constructorError:Throwable?=null
 try{source.read("friend")}catch(t:Throwable){constructorError=t}
 ok(cause(constructorError)?.message=="private-constructor","constructor cause propagates")
 ok(di5.d.constructed==beforeConstruct+1&&di5.d.calls==beforeNative&&zp0.j1.calls==beforeAccount,"failed constructor never invokes query or retries")
 di5.d.failConstruct=false
 read("friend",1600000000L)
 ok(first.calls==oldCount,"old account remains untouched through failures and next independent read")
 println("PASS $checks real FriendAddedTimeSource JVM assertions (native ABI/account substitutes; no user DB/device execution)")
}'''
with tempfile.TemporaryDirectory(prefix='freemoe-host-source-') as tmp:
 work=Path(tmp);src=work/'src';classes=work/'classes';classes.mkdir()
 def put(n,s):
  f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(s);return f
 files=[put(n,s) for n,s in stubs.items()]
 subprocess.run(['javac','-d',str(classes)]+list(map(str,files)),check=True)
 t=put('SourceTest.kt',test);cp=':'.join([str(classes),std,ann])
 subprocess.run(cmd+['-classpath',cp,'-d',str(classes),str(source),str(t)],check=True)
 subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.SourceTestKt'],check=True)
 if a.android_jar:
  real=work/'real';real.mkdir()
  subprocess.run(cmd+['-classpath',':'.join([str(a.android_jar),std,ann]),'-d',str(real),str(source)],check=True)
  print('PASS actual SDK compile of FreeMoe-aligned FriendAddedTimeSource')
text=source.read_text()
for bad in ('getCreateTime','getSharedPreferences','System.currentTimeMillis','SELECT ','UPDATE ','INSERT ','DELETE ','postDelayed','rawQuery','getDeclaredField("d")'):
 assert bad not in text,bad
assert 'di5.d' in text and 'kotlin.jvm.internal.j' in text and 'String::class.java' in text
print('PASS direct native-helper bridge boundaries; no synthetic fallback/direct SQL/native storage writes')
