#!/usr/bin/env python3
"""Compile REAL favorite runtime/copy code against generated JVM Android/host substitutes.
No APK, Android, VFS, codec, WeChat database, account or financial API is executed.
Voice/video senders below only record calls; they do NOT validate media formats or send.
"""
from pathlib import Path
import argparse, subprocess, tempfile, os
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
work=Path(tempfile.mkdtemp(prefix='blackearstud-favorite-runtime-'));src=work/'src';classes=work/'classes';classes.mkdir()
def put(name,text):
 q=src/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(text);return q
def artifact(group,name,version):
 q=list((a.cache/group/name/version).glob(f'*/{name}-{version}.jar'))
 if len(q)!=1:raise RuntimeError(f'Expected one cached {name} {version}')
 return str(q[0])
stubs={
'android/content/Context.java':'''package android.content;public class Context {private final java.io.File files;public Context(java.io.File f){files=f;}public java.io.File getFilesDir(){return files;}}''',
'android/app/Application.java':'''package android.app;public class Application extends android.content.Context {public Application(java.io.File f){super(f);}}''',
'android/os/Looper.java':'''package android.os;public final class Looper {private static final Looper MAIN=new Looper();public static boolean onMain;public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return onMain?MAIN:null;}}''',
'android/os/Handler.java':'''package android.os;import java.util.*;public final class Handler {public static boolean accept=true;private static final ArrayDeque<Runnable> Q=new ArrayDeque<>();public Handler(Looper l){}public boolean post(Runnable r){if(!accept)return false;Q.add(r);return true;}public static int pending(){return Q.size();}public static void reset(){Q.clear();accept=true;Looper.onMain=false;}public static void drain(){boolean old=Looper.onMain;Looper.onMain=true;try{while(!Q.isEmpty())Q.remove().run();}finally{Looper.onMain=old;}}}''',
'fake/Env.java':'''package fake;import java.util.*;public final class Env {public static String account,root,nextRoot;public static int kCalls,rootCalls,resolves,lists,nativeCalls,downloads,limit,offset,nativeType;public static boolean useSecond,rootSwitch,accountSwitch,ignoreLimit,failNative,failResolve,nativeOnMain;public static be2.u3 row,second;public static List<be2.u3> rows;public static void reset(){account="account-a";root="";nextRoot="";kCalls=rootCalls=resolves=lists=nativeCalls=downloads=limit=offset=nativeType=0;useSecond=rootSwitch=accountSwitch=ignoreLimit=failNative=failResolve=nativeOnMain=false;row=second=null;rows=new ArrayList<>();}}''',
'be2/r6.java':'package be2;public interface r6 {}',
'be2/o5.java':'package be2;public interface o5 {}',
'gd5/nr0.java':'package gd5;public class nr0 {public int I;public String T,K,M;public long R;}',
'gd5/is0.java':'package gd5;public class is0 {public java.util.LinkedList<Object> f=new java.util.LinkedList<>();}',
'lm/o3.java':'package lm;public class o3 {public long field_localId,field_updateTime;public int field_type;public String field_xml;public gd5.is0 field_favProto;}',
'be2/u3.java':'package be2;public class u3 extends lm.o3 {}',
'be2/q5.java':'''package be2;import java.util.*;public class q5 {public u3 K(long id){fake.Env.kCalls++;u3 row=(fake.Env.useSecond&&fake.Env.kCalls>=2)?fake.Env.second:fake.Env.row;return row;}public List<u3> w6(int offset,int limit,List<?> types,Set<?> excluded,o5 callback){fake.Env.lists++;fake.Env.limit=limit;fake.Env.offset=offset;if(fake.Env.ignoreLimit)return new ArrayList<>(fake.Env.rows);return new ArrayList<>(fake.Env.rows.subList(0,Math.min(limit,fake.Env.rows.size())));}}''',
'com/tencent/mm/plugin/fav/n.java':'package com.tencent.mm.plugin.fav;public class n implements be2.r6 {public be2.q5 Vj(){return new be2.q5();}}',
'fi5/n0.java':'''package fi5;public class n0 {public static Object c(Class<?> type){fake.Env.resolves++;if(fake.Env.failResolve)throw new IllegalStateException("fake resolver unavailable");if(type!=be2.r6.class)throw new AssertionError("wrong service");return new com.tencent.mm.plugin.fav.n();}}''',
'be2/a3.java':'''package be2;public class a3 {public static String D(){fake.Env.rootCalls++;if(fake.Env.accountSwitch&&fake.Env.rootCalls==2)fake.Env.account="account-b";return fake.Env.rootSwitch&&fake.Env.rootCalls>=2?fake.Env.nextRoot:fake.Env.root;}public static String y(gd5.nr0 d){fake.Env.downloads++;throw new AssertionError("path helper forbidden");}public static Object s(String t){fake.Env.downloads++;throw new AssertionError("mkdir helper forbidden");}public static Object R0(){fake.Env.downloads++;throw new AssertionError("batch download forbidden");}}''',
'com/tencent/mm/plugin/fav/ui/i6.java':'''package com.tencent.mm.plugin.fav.ui;public class i6 {public static void j(android.content.Context c,String talker,String extra,boolean value,be2.u3 row,Runnable done){fake.Env.nativeCalls++;fake.Env.nativeType=row.field_type;fake.Env.nativeOnMain=android.os.Looper.onMain;if(fake.Env.failNative)throw new IllegalStateException("native fake failure");}public static void c(android.content.Context c,String talker,gd5.nr0 row){fake.Env.downloads++;throw new AssertionError("CDN favorite video forbidden");}}'''
}
payment=root/'app/src/main/java/com/luckycry/blackearstud/payment'
java=[put(n,t) for n,t in stubs.items()]+[payment/'XmlValueReader.java']
subprocess.run(['javac','-d',str(classes)]+list(map(str,java)),check=True)
substitute=put('FavoriteSubstitutes.kt','''package com.luckycry.blackearstud.payment
internal class PaymentServices80(loader:ClassLoader){fun account():String=fake.Env.account}
internal class PaymentMediaReply80{enum class Outcome{ACCEPTED,SUBMITTED_UNKNOWN,NOT_SUBMITTED}}
internal object FavoriteSenderProbe{var voices=0;var videos=0;var path="";var main=false;var talker="";var account="";var guard=false
 fun reset(){voices=0;videos=0;path="";main=false;talker="";account="";guard=false}
 fun call(voice:Boolean,t:String,p:String,a:String,g:()->Boolean):PaymentMediaReply80.Outcome{if(voice)voices++ else videos++;path=p;main=android.os.Looper.onMain;talker=t;account=a;guard=g();return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN}}
internal class PaymentVoiceReply80(app:android.app.Application,loader:ClassLoader,report:(String,Throwable?)->Unit){fun submit(t:String,p:String,a:String,g:()->Boolean)=FavoriteSenderProbe.call(true,t,p,a,g)}
internal class PaymentVideoReply80(app:android.app.Application,loader:ClassLoader,report:(String,Throwable?)->Unit){fun submit(t:String,p:String,a:String,g:()->Boolean)=FavoriteSenderProbe.call(false,t,p,a,g)}
''')
compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20');stdlib=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');coroutines=artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2');annotations=artifact('org.jetbrains','annotations','13.0');reflect=artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
cp=os.pathsep.join([str(classes),stdlib,annotations])
actual=[payment/n for n in ['PaymentFavoriteReply80.kt','PaymentFavoriteCachedMedia.kt','PaymentOwnedMediaFile.kt','PaymentAmrNb.kt']]
subprocess.run(['java','-cp',os.pathsep.join([compiler,stdlib,coroutines,annotations,reflect]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(classes)]+list(map(str,actual))+[str(substitute),str(root/'tests/payment-favorite-runtime.test.kt')],check=True)
subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.payment.Payment_favorite_runtime_testKt'],check=True)
print('Actual favorite runtime compiled; all Android/host/senders are JVM substitutes, NOT device/media/financial verification. Fixtures:',work)
