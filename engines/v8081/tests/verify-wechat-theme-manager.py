#!/usr/bin/env python3
"""Actual Manager flow with bounded private temp files and explicit Package spy.
No real ZIP decoder/UI/Android provider or user file. Real Snapshot source is used.
"""
from pathlib import Path
import argparse,subprocess,tempfile,hashlib,json
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);p.add_argument('--api-jar',type=Path,required=True);p.add_argument('--android-jar',type=Path,required=True);a=p.parse_args();root=Path(__file__).resolve().parents[1];base=root/'app/src/main/java/com/luckycry/blackearstud';actual=[base/'xposed/WechatThemeManager.kt',base/'xposed/WechatThemeSnapshot.kt',base/'config/WechatThemeOptions.kt'];before={str(f.relative_to(root)):hashlib.sha256(f.read_bytes()).hexdigest() for f in actual}
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1;return str(f[0])
std=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');ann=jar('org.jetbrains','annotations','13.0');command=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
stubs={
'android/graphics/Bitmap.java':'package android.graphics;public class Bitmap{}',
'android/net/Uri.java':'package android.net;public class Uri{public String scheme;public Uri(String s){scheme=s;}public String getScheme(){return scheme;}}',
'android/content/Intent.java':'''package android.content;public class Intent{public static final String ACTION_OPEN_DOCUMENT="open",CATEGORY_OPENABLE="openable",EXTRA_MIME_TYPES="types";public android.net.Uri data;public String type;public String action;public Intent(String s){action=s;}public Intent(){}public Intent addCategory(String c){return this;}public Intent putExtra(String k,String[] v){return this;}public void setType(String s){type=s;}public android.net.Uri getData(){return data;}}''',
'android/content/ContentResolver.java':'package android.content;public class ContentResolver{public byte[] bytes=new byte[]{1,2,3};public int opens,closes;public boolean fail;public java.io.InputStream openInputStream(android.net.Uri u){opens++;if(fail)throw new IllegalStateException("PRIVATE");return new java.io.ByteArrayInputStream(bytes){public void close()throws java.io.IOException{closes++;super.close();}};}}',
'android/content/SharedPreferences.java':'''package android.content;public interface SharedPreferences{boolean getBoolean(String k,boolean d);String getString(String k,String d);Editor edit();void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l);interface OnSharedPreferenceChangeListener{void onSharedPreferenceChanged(SharedPreferences p,String k);}interface Editor{Editor putString(String k,String v);boolean commit();}}''',
'android/content/FakePrefs.java':'''package android.content;import java.util.*;public class FakePrefs implements SharedPreferences{public Map<String,Object> memory=new HashMap<>(),disk=new HashMap<>();public boolean fail;public int commits;public OnSharedPreferenceChangeListener listener;public boolean getBoolean(String k,boolean d){return memory.containsKey(k)?(Boolean)memory.get(k):d;}public String getString(String k,String d){return memory.containsKey(k)?(String)memory.get(k):d;}public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){listener=l;}public Editor edit(){return new Editor(){Map<String,Object> next=new HashMap<>();public Editor putString(String k,String v){next.put(k,v);return this;}public boolean commit(){commits++;memory.putAll(next);if(fail)return false;disk.clear();disk.putAll(memory);return true;}};}}''',
'android/app/Activity.java':'''package android.app;public class Activity{public static final int RESULT_OK=-1;public boolean finishing,destroyed,failStart;public int starts,request;public android.content.Intent launched;public boolean isFinishing(){return finishing;}public boolean isDestroyed(){return destroyed;}public void startActivityForResult(android.content.Intent i,int r){starts++;request=r;launched=i;if(failStart)throw new IllegalStateException("PRIVATE");}}''',
'android/app/Application.java':'package android.app;public class Application{public java.io.File filesDir;public android.content.ContentResolver resolver=new android.content.ContentResolver();public android.content.FakePrefs metadata=new android.content.FakePrefs();public java.io.File getFilesDir(){return filesDir;}public android.content.ContentResolver getContentResolver(){return resolver;}public android.content.SharedPreferences getSharedPreferences(String n,int m){if(!n.equals("blackearstud.wechat_theme.metadata.v1")||m!=0)throw new AssertionError();return metadata;}}',
'android/os/Looper.java':'package android.os;public class Looper{static final Looper MAIN=new Looper();public static boolean main=true;public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return main?MAIN:null;}}',
'android/os/Handler.java':'package android.os;import java.util.*;public class Handler{public static List<Runnable>tasks=Collections.synchronizedList(new ArrayList<>());public Handler(Looper l){}public boolean post(Runnable r){tasks.add(r);return true;}public static void drain(){while(!tasks.isEmpty()){Runnable r=tasks.remove(0);r.run();}}}',
'com/tencent/mm/ui/MMActivity.java':'package com.tencent.mm.ui;public class MMActivity extends android.app.Activity{public void onActivityResult(int a,int b,android.content.Intent i){}}',
'com/tencent/mm/ui/LauncherUI.java':'package com.tencent.mm.ui;public class LauncherUI extends android.app.Activity{public void onActivityResult(int a,int b,android.content.Intent i){}}',
'io/github/libxposed/api/XposedInterface.java':'''package io.github.libxposed.api;import java.util.*;import java.lang.reflect.*;public interface XposedInterface{HookBuilder hook(Executable m);interface HookBuilder{HookBuilder setId(String s);Object intercept(Hooker h);}interface Hooker{Object intercept(Chain c)throws Throwable;}interface Chain{List<Object>getArgs();Object getThisObject();Object proceed()throws Throwable;}}'''}
package_spy='''package com.luckycry.blackearstud.xposed
import java.io.File
internal object WechatThemePackage{
 var calls=0;var reject=false
 data class Decoded(val snapshot:WechatThemeSnapshot,val effects:List<String>,val unsupported:List<String>)
 fun decode(file:File,revision:Long):Decoded{calls++;if(reject)throw IllegalArgumentException("PRIVATE");check(file.isFile);return Decoded(WechatThemeSnapshot(revision,"fixture",emptyMap(),null,null,null,null),listOf("fixture effect"),listOf("partial rows"))}
}
'''
archive_spy='''package com.luckycry.blackearstud.core
import java.io.File
internal object WechatThemeArchive {
 const val MAX_ARCHIVE_BYTES=64L
 var reads=0;var reject=false
 data class Data(val name:String,val settings:String="",val assets:Map<String,ByteArray> = emptyMap())
 fun read(file:File):Data { reads++;check(file.isFile);if(reject)error("PRIVATE-ARCHIVE");return Data("fixture") }
}
'''
test=r'''package com.luckycry.blackearstud.xposed
import android.app.*
import android.content.*
import android.os.Handler
import android.net.Uri
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.io.*
import java.util.concurrent.*
import com.luckycry.blackearstud.config.WechatThemeOptions as O
private var checks=0
private fun ok(v:Boolean,s:String){check(v){"$checks $s"};checks++}
private class Engine:X{val hooks=linkedMapOf<Executable,X.Hooker>();override fun hook(m:Executable):X.HookBuilder=object:X.HookBuilder{override fun setId(s:String)=this;override fun intercept(h:X.Hooker):Any{hooks[m]=h;return Any()}}
 fun result(owner:Any,request:Int,result:Int,uri:Uri?,fail:Boolean=false):Int{var count=0;val chain=object:X.Chain{override fun getArgs()=listOf(request,result,Intent().apply{data=uri});override fun getThisObject()=owner;override fun proceed():Any?{count++;if(fail)throw IllegalStateException("NATIVE");return null}};hooks.entries.single{it.key.declaringClass==owner.javaClass}.value.intercept(chain);return count}}
private fun flush(m:WechatThemeManager){val w=m.javaClass.getDeclaredField("worker").apply{isAccessible=true}.get(m)as Executor;val latch=CountDownLatch(1);w.execute{latch.countDown()};check(latch.await(5,TimeUnit.SECONDS));Handler.drain()}
private fun import(m:WechatThemeManager,data:ByteArray):WechatThemeManager.Preview{val f=m.javaClass.getDeclaredMethod("importStream",kotlin.jvm.functions.Function0::class.java).apply{isAccessible=true};return f.invoke(m,{ByteArrayInputStream(data)}) as WechatThemeManager.Preview}
fun main(args:Array<String>){val dir=File(args.single());val app=Application().apply{filesDir=dir};val prefs=FakePrefs();val e=Engine();val logs=mutableListOf<String>();val m=WechatThemeManager(e,app,prefs){s,t->logs+=s+":"+t?.message};var events=0;m.onVisualsChanged={events++};m.install(ClassLoader.getSystemClassLoader());flush(m)
 ok(e.hooks.size==2,"only exact native SAF result methods");ok(m.snapshot()==null&&m.name()=="未导入","default no theme");ok(app.metadata.commits==0,"default load no metadata write")
 val act=com.tencent.mm.ui.LauncherUI();var cb=0;var got:WechatThemeManager.Preview?=null;var error:String?=null
 m.pick(act){p,s->cb++;got=p;error=s};ok(act.starts==1&&act.request==0x5B7A&&cb==0,"explicit SAF picker only, no import yet")
 val other=com.tencent.mm.ui.LauncherUI();ok(e.result(other,act.request,-1,Uri("content"))==1&&app.resolver.opens==0,"wrong activity result native once without consuming pick")
 ok(e.result(act,act.request+1,-1,Uri("content"))==1&&app.resolver.opens==0,"wrong request native once")
 ok(e.result(act,act.request,0,null)==1&&cb==1&&got==null&&error==null,"SAF cancel no read/apply")
 m.pick(act){p,s->cb++;got=p;error=s};e.result(act,act.request,-1,Uri("file"));ok(app.resolver.opens==0&&error!=null,"non-content URI rejected")
 m.pick(act){p,s->cb++;got=p;error=s};e.result(act,act.request,-1,Uri("content"));flush(m);val preview=checkNotNull(got);ok(error==null&&m.snapshot()==null,"successful decode only preview, disabled no apply");ok(app.resolver.opens==1&&app.resolver.closes==1,"user stream opened once and closed")
 val private=File(dir,"blackearstud-wechat-theme-v1");ok(private.listFiles()!!.count{it.name.endsWith(".zip")}==1&&private.listFiles()!!.none{it.name.endsWith(".pending")},"private content-addressed ZIP only, generated temp removed")
 var applied:Boolean?=null;m.apply(preview){applied=it};flush(m);ok(applied==true&&app.metadata.commits==1&&m.snapshot()==null,"pointer commit succeeds but independent feature stays disabled")
 prefs.memory[O.KEY_ENABLED]=true;prefs.listener.onSharedPreferenceChanged(prefs,O.KEY_ENABLED);Handler.drain();ok(m.snapshot()===preview.snapshot&&events>=2,"enabled getter returns confirmed current and emits local callback")
 val active=app.metadata.getString("active",null);ok(active!=null&&File(private,"$active.zip").isFile,"active pointer names private hash file")
 val second=import(m,byteArrayOf(4,5));app.metadata.fail=true;m.apply(second){applied=it};flush(m);ok(applied==false&&m.snapshot()===preview.snapshot,"failed optimistic metadata commit does not publish new snapshot");ok(app.metadata.getString("active",null)!=active&&app.metadata.disk["active"]==active,"fixture models Android failed-commit memory/disk divergence")
 app.metadata.fail=false;val before=app.metadata.commits;m.discard(second);m.apply(second){applied=it};flush(m);ok(applied==false&&app.metadata.commits==before,"discarded preview cannot apply")
 val third=import(m,byteArrayOf(6));m.apply(preview){applied=it};flush(m);ok(applied==false,"stale token cannot apply newer candidate");m.apply(third){applied=it};flush(m);ok(applied==true&&m.snapshot()===third.snapshot,"fresh candidate success publishes once")
 WechatThemePackage.reject=true;val countFiles=private.listFiles()!!.size;try{import(m,byteArrayOf(7));error("must reject")}catch(_:java.lang.reflect.InvocationTargetException){ok(private.listFiles()!!.size==countFiles,"decoder/no-effect rejection leaves no generated temp or ZIP")};WechatThemePackage.reject=false
 try{import(m,ByteArray(65));error("must reject size")}catch(_:java.lang.reflect.InvocationTargetException){ok(private.listFiles()!!.none{it.name.endsWith(".pending")},"oversize input cleans private temp")}
 val saved=app.metadata.disk.toMap();val restartApp=Application().apply{filesDir=dir;metadata.memory.putAll(saved);metadata.disk.putAll(saved)};val restart=WechatThemeManager(Engine(),restartApp,prefs){_,_->};restart.install(ClassLoader.getSystemClassLoader());flush(restart);ok(restart.snapshot()?.name=="fixture","reinitialize from valid committed hash reloads package")
 val tamper=File(private,app.metadata.disk["active"].toString()+".zip");tamper.writeBytes(byteArrayOf(99));val invalid=WechatThemeManager(Engine(),restartApp,prefs){_,_->};invalid.install(ClassLoader.getSystemClassLoader());flush(invalid);ok(invalid.snapshot()==null,"tampered private active ZIP never published")
 var nativeCalls=0;m.pick(act){_,_->};try{e.result(act,act.request,-1,Uri("content"),true);error("expected")}catch(t:IllegalStateException){nativeCalls++;ok(t.message=="NATIVE"&&app.resolver.opens==1,"native SAF failure propagates before own reads, no replay")}
 ok(nativeCalls==1&&logs.none{it.contains("PRIVATE")},"errors omit private native message")
 act.destroyed=true;val freshAct=com.tencent.mm.ui.LauncherUI();m.pick(freshAct){_,_->};ok(freshAct.starts==1,"destroyed pending Activity does not permanently block a fresh SAF pick");e.result(freshAct,freshAct.request,0,null)
 freshAct.failStart=true;var startFailure=0;m.pick(freshAct){_,s->if(s!=null)startFailure++};ok(startFailure==1,"picker start failure reported once");freshAct.failStart=false;m.pick(freshAct){_,_->};ok(freshAct.starts==3,"failed launch clears pending for a later independent selection");e.result(freshAct,freshAct.request,0,null)
 m.pick(freshAct){_,_->throw IllegalStateException("PRIVATE-CALLBACK")};ok(e.result(freshAct,freshAct.request,0,null)==1,"callback failure is contained after native result proceeds once")
 while(private.listFiles()!!.count{it.name.endsWith(".zip")}<10){val unique=private.listFiles()!!.size;import(m,byteArrayOf(44,unique.toByte()))}
 val beforeFull=private.listFiles()!!.size;val overflow=import(m,byteArrayOf(55,66));ok(private.listFiles()!!.size==beforeFull&&private.listFiles()!!.none{it.name.endsWith(".pending")},"eleventh unique import keeps bounded FIFO library and cleans generated temp")
 val equal=import(m,byteArrayOf(55,66));ok(equal.effects==listOf("fixture effect")&&private.listFiles()!!.size==beforeFull,"same content allowed at cache capacity without another file")
 ok(logs.none{it.contains("PRIVATE")},"late callback failures still sanitized")
 // Independent library directory; prior test tampering cannot influence this suite.
 val libraryDir=File(dir,"library-suite").apply{mkdirs()};val libraryApp=Application().apply{filesDir=libraryDir};val libraryPrefs=FakePrefs().apply{memory[O.KEY_ENABLED]=true}
 val libraryEngine=Engine();val library=WechatThemeManager(libraryEngine,libraryApp,libraryPrefs){s,t->logs+=s+":"+t?.message};library.install(ClassLoader.getSystemClassLoader());flush(library)
 ok(library.savedThemes().isEmpty()&&library.activeId()==null,"new library starts empty with no confirmed active id")
 val payloads=(0 until 10).map{byteArrayOf(80,it.toByte())};val imported=payloads.map{import(library,it)}
 val savedTen=library.savedThemes();val ids=savedTen.map{it.id};val zipDir=File(libraryDir,"blackearstud-wechat-theme-v1")
 fun hash(data:ByteArray)=java.security.MessageDigest.getInstance("SHA-256").digest(data).joinToString(""){"%02x".format(it.toInt() and 255)}
 ok(savedTen.size==10&&ids.toSet()==payloads.map(::hash).toSet()&&savedTen.all{it.name=="fixture"},"ten distinct hashes persist as selectable named themes")
 ok(library.snapshot()==null&&library.activeId()==null,"ten imports create previews, not automatic apply")
 val retainedSnapshot=library.savedThemes();val source=File(libraryDir,"source-theme.zip").apply{writeBytes(payloads[0])}
 library.apply(imported.last()){applied=it};flush(library);val firstActive=library.activeId();val firstCurrent=library.snapshot()
 ok(applied==true&&firstActive==hash(payloads.last())&&firstCurrent===imported.last().snapshot,"explicit apply commits confirmed active id and current snapshot")
 val duplicate=import(library,payloads.first());ok(library.savedThemes().size==10&&library.savedThemes().map{it.id}.toSet()==ids.toSet()&&zipDir.listFiles()!!.size==10,"same hash import at ten reuses existing library slot")
 ok(retainedSnapshot.size==10&&retainedSnapshot.map{it.id}==ids,"previously published library snapshot remains stable")
 val outsideCopy=library.savedThemes();try{(outsideCopy as MutableList<WechatThemeManager.SavedTheme>).clear()}catch(_:UnsupportedOperationException){};ok(library.savedThemes().size==10,"mutating a caller copy cannot change Manager library snapshot")
 fun selected(id:String):WechatThemeManager.Preview?{got=null;error=null;library.select(id){p,s->got=p;error=s};flush(library);return got}
 val chosen=checkNotNull(selected(hash(payloads[1])));ok(error==null&&chosen.token!=duplicate.token&&library.snapshot()===firstCurrent&&library.activeId()==firstActive,"select decodes fresh preview without applying")
 library.apply(duplicate){applied=it};flush(library);ok(applied==false&&library.snapshot()===firstCurrent,"select invalidates old import candidate token")
 library.apply(chosen){applied=it};flush(library);val selectedActive=library.activeId();val selectedCurrent=library.snapshot()
 ok(applied==true&&selectedActive==hash(payloads[1])&&selectedCurrent===chosen.snapshot,"selected saved theme applies only after confirmation")
 var removed:Boolean?=null;var removeError:String?=null
 fun remove(id:String):Boolean?{removed=null;removeError=null;library.remove(id){okValue,s->removed=okValue;removeError=s};flush(library);return removed}
 ok(remove(checkNotNull(selectedActive))==false&&removeError!=null&&File(zipDir,"$selectedActive.zip").isFile,"active saved ZIP cannot be deleted")
 val countDecodes=WechatThemePackage.calls;ok(selected("../source-theme.zip")==null&&error!=null&&selected("0".repeat(64))==null&&error!=null&&WechatThemePackage.calls==countDecodes,"invalid or unknown ID rejected before decode without path traversal")
 ok(remove("../source-theme.zip")==false&&source.readBytes().contentEquals(payloads[0]),"invalid deletion never touches original source document")
 val damagedId=hash(payloads[2]);val damaged=File(zipDir,"$damagedId.zip");damaged.writeBytes(byteArrayOf(99));val beforeDamaged=WechatThemePackage.calls
 ok(selected(damagedId)==null&&error!=null&&WechatThemePackage.calls==beforeDamaged&&library.snapshot()===selectedCurrent,"tampered hash rejected before decode and current unchanged")
 damaged.writeBytes(payloads[2]);
 val linkId=hash(payloads[0]);val link=File(zipDir,"$linkId.zip").toPath();check(link.toFile().canonicalFile.parentFile==zipDir.canonicalFile);java.nio.file.Files.delete(link);java.nio.file.Files.createSymbolicLink(link,source.toPath())
 val beforeLinkDecode=WechatThemePackage.calls;ok(selected(linkId)==null&&error!=null&&remove(linkId)==false&&WechatThemePackage.calls==beforeLinkDecode&&source.readBytes().contentEquals(payloads[0]),"canonical hash-child guard rejects symlink select/delete and preserves external original")
 check(java.nio.file.Files.isSymbolicLink(link)&&link.toAbsolutePath().parent==zipDir.toPath().toAbsolutePath());java.nio.file.Files.delete(link);link.toFile().writeBytes(payloads[0])
 WechatThemePackage.reject=true;ok(selected(damagedId)==null&&error!=null&&library.snapshot()===selectedCurrent,"saved decoder failure leaves active/current unchanged");WechatThemePackage.reject=false
 val failedDeleteId=hash(payloads[3]);val failedPath=File(zipDir,"$failedDeleteId.zip");check(failedPath.canonicalFile.parentFile==zipDir.canonicalFile&&failedDeleteId.matches(Regex("[a-f0-9]{64}")));failedPath.delete();failedPath.mkdir();File(failedPath,"occupied").writeText("fixture")
 val beforeFailedDelete=library.savedThemes().map{it.id};ok(remove(failedDeleteId)==false&&library.savedThemes().map{it.id}==beforeFailedDelete&&failedPath.isDirectory,"failed/non-file deletion preserves published library")
 check(File(failedPath,"occupied").canonicalFile.parentFile==failedPath.canonicalFile);File(failedPath,"occupied").delete();check(failedPath.canonicalFile.parentFile==zipDir.canonicalFile);failedPath.delete();failedPath.writeBytes(payloads[3])
 val toRemove=checkNotNull(selected(damagedId));ok(remove(damagedId)==true&&!damaged.exists()&&library.savedThemes().size==9,"delete known inactive archive releases one library slot")
 library.apply(toRemove){applied=it};flush(library);ok(applied==false&&library.snapshot()===selectedCurrent,"delete inactive candidate invalidates preview token")
 val newPayload=byteArrayOf(81,100);import(library,newPayload);ok(library.savedThemes().size==10&&File(zipDir,"${hash(newPayload)}.zip").isFile,"unique import succeeds after deletion frees capacity")
 ok(source.readBytes().contentEquals(payloads[0]),"all library operations preserve original source document")
 val failedPreview=checkNotNull(selected(hash(payloads[4])));libraryApp.metadata.fail=true;library.apply(failedPreview){applied=it};flush(library)
 ok(applied==false&&library.activeId()==selectedActive&&library.snapshot()===selectedCurrent&&libraryApp.metadata.getString("active",null)!=selectedActive,"failed commit cannot publish optimistic active pointer")
 ok(remove(checkNotNull(selectedActive))==false&&File(zipDir,"$selectedActive.zip").isFile,"active-delete guard uses confirmed id not failed raw pointer");libraryApp.metadata.fail=false
 val diskState=libraryApp.metadata.disk.toMap();val newApp=Application().apply{filesDir=libraryDir;metadata.memory.putAll(diskState);metadata.disk.putAll(diskState)}
 val beforeRestartDecode=WechatThemePackage.calls;val beforeRestartMetadata=com.luckycry.blackearstud.core.WechatThemeArchive.reads
 val libraryRestart=WechatThemeManager(Engine(),newApp,libraryPrefs){_,_->};libraryRestart.install(ClassLoader.getSystemClassLoader());flush(libraryRestart)
 ok(libraryRestart.savedThemes().size==10&&libraryRestart.savedThemes().map{it.id}.toSet()==library.savedThemes().map{it.id}.toSet(),"restart discovers ten persisted private ZIPs without separate index")
 ok(libraryRestart.activeId()==selectedActive&&libraryRestart.snapshot()!=null&&WechatThemePackage.calls==beforeRestartDecode+1,"restart decodes committed active only, not ten bitmap sets")
 ok(com.luckycry.blackearstud.core.WechatThemeArchive.reads>=beforeRestartMetadata+10,"startup obtains saved labels through Archive metadata spy")
 // FIFO has a separate library so legacy failed-commit/tamper checks remain independent.
 val fifoDir=File(dir,"fifo-suite").apply{mkdirs()};val fifoApp=Application().apply{filesDir=fifoDir};val fifoPrefs=FakePrefs().apply{memory[O.KEY_ENABLED]=true};val fifoEngine=Engine()
 val fifo=WechatThemeManager(fifoEngine,fifoApp,fifoPrefs){s,t->logs+=s+":"+t?.message};fifo.install(ClassLoader.getSystemClassLoader());flush(fifo)
 val fifoPayloads=(0 until 10).map{byteArrayOf(101,it.toByte())};val fifoFirst=import(fifo,fifoPayloads[0]);fifo.apply(fifoFirst){applied=it};flush(fifo)
 fifoPayloads.drop(1).forEach{import(fifo,it)};val fifoRoot=File(fifoDir,"blackearstud-wechat-theme-v1");val fifoIds=fifoPayloads.map(::hash)
 val fifoCurrent=fifo.snapshot();val fifoActive=fifo.activeId();val fifoStamps=fifoIds.map{File(fifoRoot,"$it.zip").lastModified()}
 ok(fifo.savedThemes().map{it.id}==fifoIds&&fifoStamps.zipWithNext().all{it.first<it.second},"first-import timestamps strictly preserve FIFO even within same millisecond")
 import(fifo,fifoPayloads[2]);ok(fifo.savedThemes().map{it.id}==fifoIds&&fifoStamps==fifoIds.map{File(fifoRoot,"$it.zip").lastModified()},"duplicate neither evicts nor refreshes FIFO age")
 val eleventh=byteArrayOf(102,10);val eleventhPreview=import(fifo,eleventh);val afterEleven=(fifoIds-fifoIds[1])+hash(eleventh)
 ok(fifo.savedThemes().map{it.id}==afterEleven&&fifoRoot.listFiles()!!.count{it.name.endsWith(".zip")}==10&&!File(fifoRoot,"${fifoIds[1]}.zip").exists(),"eleventh evicts oldest non-active theme and retains ten")
 ok(fifo.activeId()==fifoActive&&fifo.snapshot()===fifoCurrent&&File(fifoRoot,"${fifoIds[0]}.zip").isFile,"oldest active archive/current pointer remains protected")
 fifo.apply(eleventhPreview){applied=it};flush(fifo);ok(applied==true&&fifo.activeId()==hash(eleventh)&&fifo.snapshot()===eleventhPreview.snapshot,"new FIFO import still requires explicit apply")
 // Switch back to oldest protected entry before SAF rollover.
 var fifoChosen:WechatThemeManager.Preview?=null;fifo.select(fifoIds[0]){p,_ ->fifoChosen=p};flush(fifo);fifo.apply(checkNotNull(fifoChosen)){applied=it};flush(fifo)
 val safPayload=byteArrayOf(103,11);fifoApp.resolver.bytes=safPayload;val safActivity=com.tencent.mm.ui.LauncherUI();var safPreview:WechatThemeManager.Preview?=null;var safError:String?=null
 fifo.pick(safActivity){p,s->safPreview=p;safError=s};fifoEngine.result(safActivity,safActivity.request,-1,Uri("content"));flush(fifo)
 ok(safPreview!=null&&safError==null&&fifo.savedThemes().size==10&&!File(fifoRoot,"${fifoIds[2]}.zip").exists(),"full-library SAF import automatically rolls over rather than reporting full")
 ok(fifo.activeId()==fifoIds[0]&&fifo.snapshot()===fifoChosen!!.snapshot,"SAF rollover preserves active theme until apply confirmation")
 val oldList=fifo.savedThemes().map{it.id};val victimId=fifoIds[3];val victimFile=File(fifoRoot,"$victimId.zip");val victimStamp=victimFile.lastModified();val victimBytes=victimFile.readBytes()
 val rejectPayload=byteArrayOf(104,12);val rejectedHash=hash(rejectPayload)
 fun rejectedRollover(label:String){val priorCurrent=fifo.snapshot();try{import(fifo,rejectPayload);error("must reject unsafe victim")}catch(_:java.lang.reflect.InvocationTargetException){ok(fifo.savedThemes().map{it.id}==oldList&&fifo.snapshot()===priorCurrent&&fifo.activeId()==fifoIds[0]&&!File(fifoRoot,"$rejectedHash.zip").exists()&&fifoRoot.listFiles()!!.none{it.name.endsWith(".pending")},label)}}
 val originalDocument=File(fifoDir,"original-document.zip").apply{writeBytes(victimBytes);setLastModified(victimStamp)}
 check(victimFile.canonicalFile.parentFile==fifoRoot.canonicalFile);java.nio.file.Files.delete(victimFile.toPath());java.nio.file.Files.createSymbolicLink(victimFile.toPath(),originalDocument.toPath())
 rejectedRollover("symlink oldest victim aborts rollover without deleting target or publishing new library")
 ok(originalDocument.readBytes().contentEquals(victimBytes)&&java.nio.file.Files.isSymbolicLink(victimFile.toPath()),"unsafe FIFO deletion never touches original document or symlink")
 check(victimFile.toPath().toAbsolutePath().parent==fifoRoot.toPath().toAbsolutePath()&&java.nio.file.Files.isSymbolicLink(victimFile.toPath()));java.nio.file.Files.delete(victimFile.toPath());victimFile.writeBytes(victimBytes);check(victimFile.setLastModified(victimStamp))
 check(victimFile.canonicalFile.parentFile==fifoRoot.canonicalFile);check(victimFile.delete());check(victimFile.mkdir());File(victimFile,"occupied").writeText("fixture");check(victimFile.setLastModified(victimStamp))
 rejectedRollover("non-file/undeletable oldest victim preserves library/current and removes staged new ZIP")
 check(File(victimFile,"occupied").canonicalFile.parentFile==victimFile.canonicalFile);check(File(victimFile,"occupied").delete());check(victimFile.canonicalFile.parentFile==fifoRoot.canonicalFile);check(victimFile.delete());victimFile.writeBytes(victimBytes);check(victimFile.setLastModified(victimStamp))
 val stableCurrent=fifo.snapshot();WechatThemePackage.reject=true;try{import(fifo,rejectPayload);error("must reject decode")}catch(_:java.lang.reflect.InvocationTargetException){ok(fifo.savedThemes().map{it.id}==oldList&&victimFile.isFile&&fifo.snapshot()===stableCurrent,"decoder failure before rollover never evicts existing theme")};WechatThemePackage.reject=false
 victimFile.writeBytes(byteArrayOf(5));check(victimFile.setLastModified(victimStamp));val finalPreview=import(fifo,rejectPayload);ok(fifo.savedThemes().size==10&&!victimFile.exists()&&File(fifoRoot,"$rejectedHash.zip").isFile&&fifo.snapshot()===stableCurrent,"canonical regular corrupt old copy may be evicted; new preview leaves active unchanged")
 val fifoDisk=fifoApp.metadata.disk.toMap();val fifoRestartApp=Application().apply{filesDir=fifoDir;metadata.memory.putAll(fifoDisk);metadata.disk.putAll(fifoDisk)};val fifoRestart=WechatThemeManager(Engine(),fifoRestartApp,fifoPrefs){_,_->};fifoRestart.install(ClassLoader.getSystemClassLoader());flush(fifoRestart)
 ok(fifoRestart.savedThemes().map{it.id}==fifo.savedThemes().map{it.id}&&fifoRestart.activeId()==fifo.activeId(),"FIFO order and protected active id survive restart via persisted file mtimes")
 println("PASS $checks actual WechatThemeManager JVM flow assertions (Package spy, private fixture files; not Android/ZIP decoding)")
}
'''
with tempfile.TemporaryDirectory(prefix='blackearstud-theme-manager-') as tmp:
 w=Path(tmp);src=w/'src';cls=w/'classes';cls.mkdir()
 def put(n,t):
  f=src/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(t);return f
 files=[put(n,t) for n,t in stubs.items()];subprocess.run(['javac','-d',str(cls)]+list(map(str,files)),check=True)
 spy=put('Package.kt',package_spy);arc=put('Archive.kt',archive_spy);t=put('ManagerTest.kt',test);cp=':'.join([str(cls),std,ann]);subprocess.run(command+['-classpath',cp,'-d',str(cls)]+list(map(str,actual+[spy,arc,t])),check=True);data=w/'private';data.mkdir();subprocess.run(['java','-cp',cp,'com.luckycry.blackearstud.xposed.ManagerTestKt',str(data)],check=True)
 out=w/'real';out.mkdir();subprocess.run(command+['-classpath',':'.join([str(a.api_jar),str(a.android_jar),std,ann]),'-d',str(out)]+list(map(str,actual+[spy,arc])),check=True);print('PASS actual API102/SDK37 Manager + Snapshot compile (Package/Archive explicit spies)')
s=actual[0].read_text()
for bad in ('ZipInputStream','entry.name','getIdentifier','Runtime.getRuntime','DexClassLoader','System.loadLibrary','System.load(','java.net','takePersistableUriPermission','deleteRecursively'):
 assert bad not in s,bad
assert 'temporary.parentFile?.canonicalFile == directory.canonicalFile' in s
print('PASS no-ZIP-entry-execution/extraction/network/original-document-deletion source boundaries')
after={str(f.relative_to(root)):hashlib.sha256(f.read_bytes()).hexdigest() for f in actual};assert before==after,'Production changed during Manager regression'
print('PASS Manager/Snapshot/Options hashes stable '+json.dumps(after,sort_keys=True))
