#!/usr/bin/env python3
"""Compile the real AntiRecallRuntime with JVM host/API substitutes; never runs WeChat/Gradle."""
from pathlib import Path
import argparse
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--cache', required=True, type=Path)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
work = Path(tempfile.mkdtemp(prefix='blackearstud-antirecall-test-'))
src, classes = work / 'src', work / 'classes'
classes.mkdir()


def put(name, content):
    target = src / name
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(content)
    return target


def artifact(group, name, version):
    matches = list((args.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
    if len(matches) != 1:
        raise RuntimeError('Expected one cached artifact: ' + name + ' ' + version)
    return str(matches[0])


stubs = {
    'android/app/Application.java': 'package android.app; public class Application {}',
    'android/content/SharedPreferences.java': '''package android.content;
public interface SharedPreferences { boolean getBoolean(String key, boolean fallback); }
''',
    'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;
import java.lang.reflect.Executable; import java.util.List;
public interface XposedInterface {
 HookBuilder hook(Executable executable);
 interface HookBuilder { HookBuilder setId(String id); HookHandle intercept(Hooker hooker); }
 interface HookHandle {}
 interface Hooker { Object intercept(Chain chain) throws Throwable; }
 interface Chain { List<Object> getArgs(); Object proceed() throws Throwable; Object proceed(Object[] args) throws Throwable; }
}
''',
    'eq0/a.java': 'package eq0; public interface a {}',
    'gp3/c4.java': 'package gp3; public interface c4 {}',
    'com/tencent/mm/modelbase/p0.java': '''package com.tencent.mm.modelbase;
public final class p0 { public boolean b; public p0(boolean history){b=history;} }
''',
    'lm/d8.java': '''package lm;
public class d8 {
 public long field_msgId; public long field_msgSvrId; public long field_createTime;
 public String field_talker; public int field_isSend; public int field_type;
 public String field_content;
 public long getMsgId(){return field_msgId;} public long G0(){return field_msgSvrId;}
 public String O0(){return field_talker;} public int A0(){return field_isSend;}
 public int getType(){return field_type;}
}
''',
    'com/tencent/mm/storage/f9.java': 'package com.tencent.mm.storage; public final class f9 extends lm.d8 {}',
    'com/tencent/mm/storage/g9.java': '''package com.tencent.mm.storage;
public final class g9 { public f9 result; public int calls;
 public f9 U3(String talker,long serverId){calls++;return result;} }
''',
    'com/tencent/mm/plugin/messenger/foundation/h2.java': '''package com.tencent.mm.plugin.messenger.foundation;
public final class h2 implements gp3.c4,eq0.a { public com.tencent.mm.storage.g9 storage; public int calls;
 public com.tencent.mm.storage.g9 Oj(){calls++;return storage;} }
''',
    'zp0/j1.java': '''package zp0;
public final class j1 { public static Object service; public static int calls;
 public static eq0.a v(Class<?> type){calls++;return (eq0.a)service;} }
''',
    'w41/u.java': '''package w41;
public final class u { public int nativeCalls; public Object nativeReturn=new Object(); public boolean throwNative;
 public void c(String talker,long serverId,com.tencent.mm.modelbase.p0 payload,
                String replacement,String announcement,String tag){
  nativeCalls++; if(throwNative)throw new IllegalStateException("NATIVE_RECALL_EXCEPTION");
 }
}''',
    'bad/StaticRecall.java': '''package bad; public final class StaticRecall {
 public static void c(String talker,long serverId,com.tencent.mm.modelbase.p0 payload,String replacement,String announcement,String tag) {}
}''',
    'bad/WrongReturn.java': '''package bad; public final class WrongReturn {
 public int c(String talker,long serverId,com.tencent.mm.modelbase.p0 payload,String replacement,String announcement,String tag) {return 0;}
}'''
}
for name, content in stubs.items():
    put(name, content)
subprocess.run(['javac', '-d', str(classes)] + [str(src / name) for name in stubs], check=True)

test = put('AntiRecallRuntimeTest.kt', r'''package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import com.luckycry.blackearstud.core.RecallNoticeRules
import com.tencent.mm.modelbase.p0
import com.tencent.mm.plugin.messenger.foundation.h2
import com.tencent.mm.storage.f9
import com.tencent.mm.storage.g9
import gp3.c4
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import w41.u
import zp0.j1

private var checks = 0
private fun checkCase(ok: Boolean, label: String) {
    if (!ok) error("anti-recall check $checks failed: $label")
    checks++
}
private class Prefs : SharedPreferences {
    var enabled = false
    var failRead = false
    override fun getBoolean(key: String, fallback: Boolean): Boolean {
        checkCase(key == "anti_recall_enabled" && !fallback, "only the anti-recall key is read")
        if (failRead) throw IllegalStateException("PRIVATE_PREFS_FAILURE")
        return enabled
    }
}
private class Engine : X {
    var installs = 0
    var target: Executable? = null
    var callback: X.Hooker? = null
    var id = ""
    override fun hook(executable: Executable): X.HookBuilder {
        target = executable
        return object : X.HookBuilder {
            override fun setId(value: String): X.HookBuilder { id = value; return this }
            override fun intercept(hooker: X.Hooker): X.HookHandle {
                installs++; callback = hooker; return object : X.HookHandle {}
            }
        }
    }
}
private class NativeCall(private val values: List<Any?>, private val invokeOriginal: () -> Unit) : X.Chain {
    var proceedCalls = 0
    var replacementArgs: Array<Any?>? = null
    var fail = false
    val marker = Any()
    override fun getArgs(): List<Any?> = values
    override fun proceed(): Any { proceedCalls++; if (fail) throw IllegalStateException("NATIVE_RECALL_EXCEPTION"); invokeOriginal(); return marker }
    override fun proceed(args: Array<Any?>): Any { replacementArgs = args; return proceed() }
}
private data class Fixture(
    val runtime: AntiRecallRuntime, val engine: Engine, val prefs: Prefs,
    val native: u, val service: h2, val storage: g9, val original: f9,
    val reports: MutableList<String>, val recalls: MutableList<Pair<Any,String>>
)
private fun fixture(): Fixture {
    val engine = Engine(); val prefs = Prefs(); val native = u(); val service = h2(); val storage = g9()
    val original = f9().apply {
        field_msgId = 22; field_msgSvrId = 91; field_createTime = 1_700_000_000L
        field_talker = "room@chatroom"; field_isSend = 0; field_type = 1
        field_content = "LOCAL_BODY_MUST_NEVER_BE_LOGGED"
    }
    storage.result = original; service.storage = storage; j1.service = service
    val reports = mutableListOf<String>(); val recalls = mutableListOf<Pair<Any,String>>()
    val runtime = AntiRecallRuntime(engine, Application(), prefs,
        { message, actor -> recalls += message to actor }, { message, _ -> reports += message })
    runtime.install(ClassLoader.getSystemClassLoader())
    return Fixture(runtime,engine,prefs,native,service,storage,original,reports,recalls)
}
private fun invoke(f: Fixture, talker: String?="room@chatroom", server: Long=91L,
                   payload: p0?=p0(false), notice: String?="“管理员”撤回了成员的一条消息",
                   announcement: String?="announcement", tag: String?="TAG"): NativeCall {
    val args=listOf<Any?>(talker,server,payload,notice,announcement,tag)
    val call=NativeCall(args) { f.native.c(talker ?: "",server,payload ?: p0(false),notice ?: "",announcement ?: "",tag ?: "") }
    val returned=f.engine.callback!!.intercept(call)
    if (call.proceedCalls==0) checkCase(returned == null,"suppressed return is void/null")
    return call
}


fun main() {
    val f=fixture()
    checkCase(f.engine.installs==1,"one Hook is installed")
    val actualMethod=f.engine.target as Method
    checkCase(actualMethod.declaringClass.name=="w41.u" && actualMethod.name=="c"
        && actualMethod.parameterCount==6 && actualMethod.returnType==Void.TYPE
        && !Modifier.isStatic(actualMethod.modifiers),"exact verified live recall signature")
    checkCase(f.engine.id=="blackearstud.chat.antirecall.live","stable Hook ID")
    checkCase(f.service.calls==0 && f.storage.calls==0,"disabled feature performs no service/database lookup")
    var call=invoke(f)
    checkCase(call.proceedCalls==1 && f.native.nativeCalls==1 && f.recalls.isEmpty(),"disabled feature leaves native recall untouched")

    f.prefs.enabled=true
    call=invoke(f)
    checkCase(call.proceedCalls==0 && f.native.nativeCalls==1,"verified incoming original is preserved")
    checkCase(f.recalls.size==1 && f.recalls[0].first===f.original,"callback receives original native row")
    checkCase(f.recalls[0].second=="管理员","actor comes from replace text, not original group sender")
    checkCase(f.storage.calls==1 && f.service.calls==1,"narrow lookup chain is used")

    call=invoke(f,payload=p0(true))
    checkCase(call.proceedCalls==1 && f.recalls.size==1,"historical/backfill recall passes through")
    f.original.field_isSend=1
    call=invoke(f)
    checkCase(call.proceedCalls==1 && f.recalls.size==1,"outgoing/self-authored original passes through")
    f.original.field_isSend=0
    call=invoke(f,notice="你撤回了一条消息")
    checkCase(call.proceedCalls==1 && f.recalls.size==1,"self recall text passes through")
    call=invoke(f,notice="管理员撤回了成员的一条消息")
    checkCase(call.proceedCalls==0 && f.recalls.size==2 && f.recalls.last().second=="管理员",
        "administrator recall is not attributed to original sender")
    call=invoke(f,notice="The message was recalled")
    checkCase(call.proceedCalls==1 && f.recalls.size==2,"unknown-language notice fails open")
    call=invoke(f,talker="",notice="张三撤回了消息")
    checkCase(call.proceedCalls==1,"empty session passes through")
    call=invoke(f,talker="room@chatroom",server=0,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1,"invalid event server ID passes through")

    val beforeService=f.service.calls; f.storage.result=f9();
    call=invoke(f,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1 && f.recalls.size==2,"empty f9 with local msgId zero is not accepted")
    f.storage.result=f.original; f.original.field_msgSvrId=92
    call=invoke(f,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1 && f.recalls.size==2,"stored server ID mismatch passes through")
    f.original.field_msgSvrId=91; f.original.field_talker="another@chatroom"
    call=invoke(f,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1 && f.recalls.size==2,"stored session mismatch passes through")
    f.original.field_talker="room@chatroom"; f.original.field_content=""
    call=invoke(f,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1 && f.recalls.size==2,"blank local body is not cancelled")
    f.original.field_content="LOCAL_BODY_MUST_NEVER_BE_LOGGED"; f.original.field_type=268445456
    call=invoke(f,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1 && f.recalls.size==2,"native recall tombstone never counts as original")
    f.original.field_type=1
    call=invoke(f,talker="other",server=91,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1 && f.recalls.size==2,"native storage lookup failure is open")
    checkCase(f.storage.calls==beforeService+6,"each enabled live event performs only the verified target lookup")

    val bodyAndSession=f.original.field_content+" room@chatroom 91"
    checkCase(f.reports.none{it.contains("LOCAL_BODY_MUST_NEVER_BE_LOGGED") || it.contains(bodyAndSession)},
        "reports do not log original body/session/server ID")
    val prefFailure=fixture().apply{prefs.enabled=true;prefs.failRead=true}
    call=invoke(prefFailure)
    checkCase(call.proceedCalls==1 && prefFailure.native.nativeCalls==1,"preference read failure is fail-open")
    checkCase(prefFailure.reports.size==1 && !prefFailure.reports[0].contains("PRIVATE_PREFS_FAILURE"),
        "pref failure is reported without secret payload")
    val callbackFailure=fixture().apply{prefs.enabled=true}
    callbackFailure.native.nativeCalls=0
    val failedCallback=AntiRecallRuntime(callbackFailure.engine,Application(),callbackFailure.prefs,
        {_,_->throw IllegalStateException("callback failure")},{m,_->callbackFailure.reports+=m})
    failedCallback.install(ClassLoader.getSystemClassLoader())
    call=invoke(callbackFailure,notice="张三撤回了消息")
    checkCase(call.proceedCalls==1 && callbackFailure.native.nativeCalls==1,"callback failure cannot suppress native recall")
    checkCase(callbackFailure.reports.any{it.contains("native recall left unchanged")},"callback failure logged")

    val nativeFailure=fixture().apply{prefs.enabled=false;native.throwNative=true}
    call=NativeCall(listOf("room@chatroom",91L,p0(false),"张三撤回了消息","id","tag")) {
        nativeFailure.native.c("room@chatroom",91L,p0(false),"张三撤回了消息","id","tag")
    }
    try { nativeFailure.engine.callback!!.intercept(call); error("native exception must propagate") }
    catch(error:IllegalStateException){checkCase(error.message=="NATIVE_RECALL_EXCEPTION","native exception preserved")}
    checkCase(call.proceedCalls==1 && nativeFailure.native.nativeCalls==1,"native method called exactly once")

    for(bad in listOf(Class.forName("bad.StaticRecall"),Class.forName("bad.WrongReturn"))) {
        val invalid=Engine()
        val fakeLoader=object:ClassLoader(ClassLoader.getSystemClassLoader()) {
            override fun loadClass(name:String):Class<*> = if(name=="w41.u") bad else super.loadClass(name)
        }
        try { AntiRecallRuntime(invalid,Application(),Prefs(),{_,_->},{_,_->}).install(fakeLoader); error("invalid recall method accepted") }
        catch(error:IllegalStateException){checkCase(error.message==null || error.message!!.contains("Method").not(),"invalid host signature rejected")}
        checkCase(invalid.installs==0,"no hook installed for invalid host signature")
    }
    println("PASS $checks real AntiRecallRuntime JVM assertions (Android/API/host substitutes, not WeChat)")
}
''')

compiler=artifact('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=artifact('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=artifact('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=artifact('org.jetbrains','annotations','13.0')
reflect=artifact('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
runtime=':'.join([str(classes),stdlib,coroutines,annotations])
subprocess.run(['javac','-cp',str(classes),'-d',str(classes),str(root/'app/src/main/java/com/luckycry/blackearstud/core/RecallNoticeRules.java')],check=True)
actual=[root/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatMessageAccess.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/AntiRecallRuntime.kt',root/'app/src/main/java/com/luckycry/blackearstud/xposed/RuntimeDiagnostics.kt',test]
subprocess.run(['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21',
 '-classpath',runtime,'-d',str(classes)]+[str(f) for f in actual],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.xposed.AntiRecallRuntimeTestKt'],check=True)
print('Temporary JVM substitute test output:',work)
