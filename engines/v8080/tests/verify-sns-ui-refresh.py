#!/usr/bin/env python3
"""Compile the real Improve-only UI queue with isolated Android/native JVM substitutes.
Not ART, WCDB, a real WeChat event bus, a real UI rebind, or device verification.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cache', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    actual = root / 'app/src/main/java/com/luckycry/blackearstud/xposed/MomentsRetentionUiRefresh.kt'
    source = actual.read_text()
    for forbidden in ('postDelayed(', 'rawQuery(', 'execSQL(', 'insertText(', 'getDeclaredMethod("replace"', 'getDeclaredMethod("update"', 'getDeclaredMethod("d8"'):
        assert forbidden not in source, forbidden
    assert 'private const val BATCH_SIZE = 16' in source
    assert 'private const val MAX_PENDING = 512' in source

    def jar(group, name, version):
        files = list((args.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
        assert len(files) == 1, (name, files)
        return str(files[0])

    std = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    ann = jar('org.jetbrains', 'annotations', '13.0')
    compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
    coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
    command = ['java', '-cp', ':'.join([compiler, std, ann, coroutines, reflect]),
               'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
    stubs = {
        'android/os/Looper.java': '''package android.os;
public final class Looper {private static final Looper MAIN=new Looper();private static final ThreadLocal<Looper> CURRENT=new ThreadLocal<>();
 public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return CURRENT.get();}
 public static void enter(boolean main){if(main)CURRENT.set(MAIN);else CURRENT.remove();}}
''',
        'android/os/Handler.java': '''package android.os;import java.util.*;
public class Handler {public static final ArrayDeque<Runnable> tasks=new ArrayDeque<>();public static int posts;public static int mode;
 public Handler(Looper looper){if(looper!=Looper.getMainLooper())throw new AssertionError();}
 public boolean post(Runnable r){synchronized(tasks){posts++;int m=mode;mode=0;if(m==1)return false;if(m==2)throw new IllegalStateException("private-post");tasks.add(r);if(m==3)throw new IllegalStateException("private-after-post");return true;}}
 public static int size(){synchronized(tasks){return tasks.size();}}
 public static boolean tick(boolean main){Runnable r;synchronized(tasks){r=tasks.poll();}if(r==null)return false;Looper.enter(main);try{r.run();}finally{Looper.enter(false);}return true;}
 public static void reset(){synchronized(tasks){tasks.clear();posts=0;mode=0;}Looper.enter(false);}}
''',
        'androidx/lifecycle/c1.java': 'package androidx.lifecycle;public class c1 {}',
        'com/tencent/mm/sdk/storage/mvvm/MvvmStorage.java': 'package com.tencent.mm.sdk.storage.mvvm;public class MvvmStorage {}',
        'lm/ua.java': '''package lm;public class ua {public long field_snsId;public String field_userName;public int field_localFlag,field_sourceType=2;public byte[] field_content={1,2,3};}''',
        'com/tencent/mm/plugin/sns/storage/SnsInfo.java': '''package com.tencent.mm.plugin.sns.storage;public class SnsInfo extends lm.ua {public boolean ad;public boolean isAd(){return ad||(field_sourceType&32)!=0;}
 public SnsInfo copy(){SnsInfo r=new SnsInfo();r.field_snsId=field_snsId;r.field_userName=field_userName;r.field_localFlag=field_localFlag;r.field_sourceType=field_sourceType;r.field_content=field_content.clone();r.ad=ad;return r;}}
''',
        'lm/t6.java': '''package lm;public class t6 {public long sns;public String owner;public long x0(){return sns;}public String getUserName(){return owner;}}''',
        'cl4/p.java': '''package cl4;public class p extends lm.t6 {public long d2;public boolean ad,noInfo;public com.tencent.mm.plugin.sns.storage.SnsInfo row;
 public boolean isAd(){return ad;}public com.tencent.mm.plugin.sns.storage.SnsInfo Y0(){return noInfo?null:row;}
 public p copy(){p p=new p();p.sns=sns;p.owner=owner;p.d2=d2;p.row=row==null?null:row.copy();p.ad=ad;p.noInfo=noInfo;return p;}}
''',
        'jg5/b.java': 'package jg5;public class b {public static final b d=new b();}',
        'cq0/k.java': '''package cq0;public class k extends androidx.lifecycle.c1 {public static final i h=new i();public String account;
 public com.tencent.mm.sdk.storage.mvvm.MvvmStorage K7(Class<?> c){if(c!=el4.g.class)throw new AssertionError();testenv.State.storageResolves++;return testenv.State.repository(account);}}
''',
        'cq0/i.java': '''package cq0;public class i {public androidx.lifecycle.c1 a(Class<?> c){testenv.State.assertMain();testenv.State.warehouses++;if(testenv.State.failResolve)throw new IllegalStateException("private-warehouse");if(c!=el4.h.class)throw new AssertionError();el4.h h=new el4.h();h.account=testenv.State.account;if(testenv.State.onResolve!=null)testenv.State.onResolve.run();return h;}}
''',
        'el4/h.java': 'package el4;public class h extends cq0.k {}',
        'el4/g.java': '''package el4;public class g extends com.tencent.mm.sdk.storage.mvvm.MvvmStorage {public final String account;public g(String a){account=a;}
 public cl4.p T7(long id){testenv.State.assertMain();testenv.State.lookups++;if(testenv.State.failFind)throw new IllegalStateException("private-find");cl4.p raw=testenv.State.rows.get(id);cl4.p p=raw==null?null:raw.copy();testenv.State.lastFresh=p;if(testenv.State.onFind!=null)testenv.State.onFind.run();return p;}
 public void a8(cl4.p p,jg5.b e){testenv.State.assertMain();testenv.State.publishCalls++;if(e!=jg5.b.d)throw new AssertionError("not update");if(testenv.State.failPublishBefore)throw new IllegalStateException("private-before");testenv.State.events.add(p);testenv.State.publishedAccounts.add(account);if(testenv.State.onPublish!=null)testenv.State.onPublish.run();if(testenv.State.failPublishAfter)throw new IllegalStateException("private-after");}}
''',
        'testenv/State.java': '''package testenv;import java.util.*;public class State {
 public static volatile String account="self";public static volatile boolean enabled=true;public static int warehouses,storageResolves,lookups,publishCalls;
 public static boolean failResolve,failFind,failPublishBefore,failPublishAfter;public static Runnable onResolve,onFind,onPublish;public static cl4.p lastFresh;
 public static final Map<Long,cl4.p> rows=new HashMap<>();public static final List<cl4.p> events=new ArrayList<>();public static final List<String> publishedAccounts=new ArrayList<>();
 public static void assertMain(){if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())throw new AssertionError("not main");}
 public static el4.g repository(String a){return new el4.g(a);}
 public static void reset(){account="self";enabled=true;warehouses=storageResolves=lookups=publishCalls=0;failResolve=failFind=failPublishBefore=failPublishAfter=false;onResolve=onFind=onPublish=null;lastFresh=null;rows.clear();events.clear();publishedAccounts.clear();}}
''',
    }
    kotlin = r'''package com.luckycry.blackearstud.xposed
import android.os.Handler
import testenv.State as S
import java.util.Collections
private var checks=0
private fun yes(ok:Boolean,message:String){check(ok){"$checks: $message"};checks++}
private val hits=Collections.synchronizedList(mutableListOf<String>())
private val reports=Collections.synchronizedList(mutableListOf<String>())
private fun reset(){Handler.reset();S.reset();hits.clear();reports.clear()}
private fun runtime()=MomentsRetentionUiRefresh(ClassLoader.getSystemClassLoader(),{S.enabled},{S.account},{hits.add(it)}){stage,error->reports.add(stage+":"+error?.message)}
private fun row(id:Long=77,owner:String="friend")=cl4.p().apply{sns=id;this.owner=owner;row=com.tencent.mm.plugin.sns.storage.SnsInfo().apply{field_snsId=id;field_userName=owner}}
private fun add(id:Long=77,owner:String="friend")=row(id,owner).also{S.rows[id]=it}
private fun flush(){var ticks=0;while(Handler.tick(true)){yes(++ticks<=100,"no polling or infinite reschedule")}}
private fun request(r:MomentsRetentionUiRefresh,id:Long=77,owner:String="friend",account:String="self")=r.request(account,id,owner)
private fun count(stage:String)=hits.count{it=="ui_refresh_$stage"}
private fun ordinary(){
 reset();val original=add();val r=runtime();yes(count("installed")==1&&S.warehouses==0,"construct loads ABI without warehouse/query")
 request(r);yes(Handler.size()==1&&S.lookups==0&&S.publishCalls==0,"request queues only, no caller-thread native work")
 yes(Handler.tick(true),"first task available");yes(S.lookups==1&&S.publishCalls==1&&S.events.size==1,"one targeted query and pure update event")
 yes(S.events.single()!==original&&S.events.single().d2>0,"only fresh presentation model receives force stamp")
 yes(original.d2==0L&&original.row.field_content.contentEquals(byteArrayOf(1,2,3)),"original model and DB content unchanged")
 yes(Handler.size()==0&&count("published")==1,"queue becomes idle without repeat")
 request(r);flush();yes(S.events[1].d2>S.events[0].d2,"same unchanged post still gets a new force-diff stamp")
 yes(S.warehouses==2&&S.storageResolves==2,"no cached account warehouse/repository")
 reset();add();val d=runtime();repeat(20){request(d)};yes(Handler.size()==1&&Handler.posts==1&&count("coalesced")==19,"duplicates coalesce into one post")
 flush();yes(S.events.size==1,"duplicates publish once")
 reset();add();val replace=runtime();request(replace);request(replace,owner="other");flush();yes(S.publishCalls==0&&count("stale")>0,"changed queued owner never targets another row")
}
private fun guards(){
 reset();add();val r=runtime();request(r,id=0);request(r,owner="self");request(r,owner="");request(r,account="");request(r,owner="a".repeat(513));request(r,account="a".repeat(513))
 yes(Handler.posts==0&&S.warehouses==0,"invalid identities rejected before post/read")
 S.enabled=false;request(r);yes(Handler.posts==0&&count("off")==1,"disabled before queue is no-op")
 S.enabled=true;request(r,account="other");yes(Handler.posts==0,"caller account must be current")
 request(r);S.enabled=false;flush();yes(S.lookups==0&&count("off")==2,"disable while queued cancels native work")
 S.enabled=true;request(r);S.account="new";flush();yes(S.lookups==0,"account switch while queued cancels")
 reset();add();val a=runtime();request(a);S.onResolve=Runnable{S.account="switched"};flush();yes(S.lookups==0&&S.publishCalls==0,"switch during repository resolution rechecked before query")
 reset();val o=add();val b=runtime();request(b);S.onFind=Runnable{S.account="switched"};flush();yes(S.lookups==1&&S.publishCalls==0&&o.d2==0L,"switch during query never publishes or writes stored model")
 reset();add();val c=runtime();request(c);S.onFind=Runnable{S.enabled=false};flush();yes(S.lookups==1&&S.publishCalls==0,"disable during query cancels before native event")
 reset();add();val e=runtime();request(e);S.account="new";request(e,account="new");flush();yes(S.lookups==1&&S.publishedAccounts.single()=="new","new account prunes old pending key before drain")
}
private fun missingAndStale(){
 reset();val r=runtime();request(r);flush();yes(S.lookups==1&&S.publishCalls==0&&count("missing")==1,"missing fresh row is not reconstructed or retried")
 val mutations=listOf<(cl4.p)->Unit>(
  {it.sns=88}, {it.owner="other"}, {it.ad=true}, {it.noInfo=true}, {it.row.field_snsId=88}, {it.row.field_userName="other"}, {it.row.ad=true},
  {it.row.field_sourceType=0}, {it.row.field_sourceType=16}, {it.row.field_sourceType=32}, {it.row.field_sourceType=34},
  {it.row.field_localFlag=3}, {it.row.field_localFlag=16}, {it.row.field_localFlag=256}, {it.row.field_localFlag=512}, {it.row.field_localFlag=1024}, {it.row.field_localFlag=4096})
 for(m in mutations){reset();val raw=add();m(raw);val q=runtime();request(q);flush();yes(S.publishCalls==0&&count("stale")==1,"invalid fresh/model identity, visibility, ad or local state rejected")}
 for(flag in listOf(0,2))for(source in listOf(2,4,8,128,6,12,14)){
  reset();add().row.apply{field_localFlag=flag;field_sourceType=source};val q=runtime();request(q);flush();yes(S.events.size==1,"ordinary local0/2 and visible sources allowed")}
 reset();add(-7);val negative=runtime();request(negative,id=-7);flush();yes(S.events.size==1,"nonzero signed SNS long IDs supported")
 reset();val raw=add();raw.d2=1000;val stamped=runtime();request(stamped);flush();request(stamped);flush();yes(S.events.map{it.d2}==listOf(1001L,1002L)&&raw.d2==1000L,"force stamp greater than fresh field and last value, ephemeral only")
 reset();add().d2=Long.MAX_VALUE;val max=runtime();request(max);flush();yes(S.publishCalls==0&&count("budget_skip")==1,"stamp overflow skips safely")
}
private fun failurePaths(){
 for(mode in listOf(1,2,3)){
  reset();add();val r=runtime();Handler.mode=mode;request(r);yes(count("post_failed")==1,"rejected or uncertain post counted")
  flush();yes(S.lookups==0&&S.publishCalls==0,"failedpost queue is discarded even if runnable was enqueued")
  yes(Handler.size()==0,"no automatic retry after failedpost");request(r);flush();yes(S.events.size==1,"later independent request can schedule after failedpost")
 }
 reset();add();val wrong=runtime();request(wrong);Handler.tick(false);yes(S.lookups==0&&Handler.size()==0&&count("error")==1,"wrong execution thread clears without native access/reposting")
 for(mode in 0..3){
  reset();add();when(mode){0->S.failResolve=true;1->S.failFind=true;2->S.failPublishBefore=true;3->S.failPublishAfter=true}
  val q=runtime();request(q);flush();yes(count("error")==1&&Handler.size()==0,"native exception recorded once and not retried")
  yes(S.publishCalls<2&&S.lookups<2,"native uncertainty never invokes twice")
  yes(S.events.size==(if(mode==3)1 else 0),"post-side-effect exception preserves single event")
  yes(reports.all{!it.contains("private-")&&!it.contains("friend")&&!it.contains("77")},"native messages and identity omitted from reports")
 }
 reset();add();val hitsThrow=MomentsRetentionUiRefresh(ClassLoader.getSystemClassLoader(),{true},{"self"},{throw IllegalStateException("private-hit")}){_,_->throw IllegalStateException("private-report")}
 request(hitsThrow);flush();yes(S.events.size==1,"diagnostic callback exceptions never abort publication")
 reset();add();val guard=MomentsRetentionUiRefresh(ClassLoader.getSystemClassLoader(),{throw IllegalStateException("private-pref")},{"self"},{hits.add(it)}){_,_->throw IllegalStateException("private-report")}
 request(guard);yes(Handler.size()==0&&S.lookups==0,"throwing feature guard fails closed without retry")
}
private fun budgetsAndReentrant(){
 reset();for(i in 1L..520L)add(i);val r=runtime();for(i in 1L..520L)request(r,id=i)
 yes(Handler.posts==1&&Handler.size()==1&&count("budget_skip")==8,"capacity512 drops overflow without extra tasks")
 yes(Handler.tick(true)&&S.events.size==16&&Handler.size()==1,"one main turn processes at most16 then yields")
 flush();yes(S.events.size==512&&S.lookups==512&&Handler.posts==32,"32 bounded batches for512, no polling")
 yes(S.events.map{it.sns}.toSet().size==512,"no duplicate IDs within complete bounded queue")
 yes(S.warehouses==512&&S.storageResolves==512,"fresh current-account resolution per entry")
 reset();for(i in 1L..32L)add(i);val concurrent=runtime();val threads=(1..12).map{Thread{repeat(20){for(i in 1L..32L)request(concurrent,id=i)}}};threads.forEach{it.start()};threads.forEach{it.join()}
 yes(Handler.posts==1&&Handler.size()==1&&S.lookups==0,"concurrent enqueue deduplicates and never does native worker-thread reads")
 flush();yes(S.events.size==32,"concurrent duplicates publish each queued identity once")
 reset();add(1);add(2);val reentrant=runtime();S.onPublish=Runnable{if(S.events.size==1)request(reentrant,id=2)};request(reentrant,id=1)
 Handler.tick(true);yes(S.events.size==1&&Handler.size()==1,"enqueue during publication schedules exactly one tail batch")
 flush();yes(S.events.map{it.sns}==listOf(1L,2L)&&Handler.posts==2,"reentrant work is preserved once and then idle")
}
fun main(){ordinary();guards();missingAndStale();failurePaths();budgetsAndReentrant();println("SNS UI refresh: $checks real-production-source JVM assertions PASS (native/Android substitutes, not device/UI/WCDB)")}
'''
    with tempfile.TemporaryDirectory(prefix='blackearstud-055-ui-refresh-') as tmp:
        work = Path(tmp)
        src = work / 'src'
        classes = work / 'classes'
        classes.mkdir()
        for name, text in stubs.items():
            path = src / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
        subprocess.run(['javac', '-d', str(classes)] + [str(src / name) for name in stubs], check=True)
        test = src / 'UiRefreshTest.kt'
        test.write_text(kotlin)
        subprocess.run(command + ['-classpath', ':'.join([str(classes), std, ann]), '-d', str(classes), str(actual), str(test)], check=True)
        subprocess.run(['java', '-cp', ':'.join([str(classes), std]), 'com.luckycry.blackearstud.xposed.UiRefreshTestKt'], check=True)
    print('Source boundaries: 9 checks PASS; no native DB/network writes or whole-adapter refresh APIs')


if __name__ == '__main__':
    main()
