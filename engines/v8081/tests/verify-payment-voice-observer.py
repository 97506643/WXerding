#!/usr/bin/env python3
"""Actual voice observer compiled against synthetic JVM hooks/SQL/host models.
Does NOT run Android, a database, APK/JNI, real media, accounts, network or sends.
"""
import argparse, ast, hashlib, os, subprocess, tempfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
def image_constants():
    tree=ast.parse((ROOT/'tests/verify-payment-image-observer.py').read_text())
    values=[n.value for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='STUBS' for t in n.targets)]
    assert len(values)==1
    return ast.literal_eval(values[0])

STUBS={
 'ContentValues.kt':'''package android.content
class ContentValues {private val values=linkedMapOf<String,Any?>()
 fun put(key:String,value:Any?){values[key]=value};fun get(key:String):Any?=values[key]
 fun remove(key:String){values.remove(key)}
}''',
 'XposedInterface.kt':'''package io.github.libxposed.api
import java.lang.reflect.Member
interface XposedInterface {
 fun hook(member:Member):HookBuilder
 interface HookBuilder {fun setId(id:String):HookBuilder;fun intercept(block:(Chain)->Any?):HookHandle}
 interface Chain {val args:List<Any?>;val thisObject:Any?;fun proceed():Any?}
 interface HookHandle {fun unhook()}
}''',
 'VoiceModels.kt':'''package j91
class d1 {
 @JvmField var a:Int=-1;@JvmField var b:String="amr_test";@JvmField var c:String="chat"
 @JvmField var n:String="account";@JvmField var j:Long=12345
 @JvmField var i:Int=1;@JvmField var m:Long=0;@JvmField var e:Long=0
 @JvmField var h:Int=0;@JvmField var l:Int=0;@JvmField var f:Int=0;@JvmField var x:String=""
}
class n1 {fun U1(record:d1):Boolean=true}
class e1 {companion object {@JvmStatic fun x(record:d1):Boolean=true}}
class o(@JvmField val f:String,@JvmField val i:Int=0) {
 @JvmField var g:Long=0;@JvmField var h:String=""
 fun onGYNetEnd(netId:Int,errType:Int,errCode:Int,message:String?,network:com.tencent.mm.network.y0?,bytes:ByteArray?){}
 fun H(code:Int,message:String?){}
}
''',
 'Network.kt':'package com.tencent.mm.network\ninterface y0',
 'OrdinaryDatabase.kt':'''package com.tencent.wcdb.database
class SQLiteDatabase {fun insert(table:String,nullColumn:String?,values:android.content.ContentValues):Long=1L}''',
 'CompatDatabase.kt':'''package com.tencent.wcdb.compat
class SQLiteDatabase {fun insertOrThrow(table:String,nullColumn:String?,values:android.content.ContentValues):Long=1L}'''
}

def artifact(cache,group,name,version):
    q=list((cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
    if len(q)!=1:raise RuntimeError('Expected one cached '+name)
    return str(q[0])
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--cache',type=Path,required=True);a=p.parse_args()
    old=image_constants();stubs={'Handler.kt':old['Handler.kt'],'Outcome.kt':old['Outcome.kt'],**STUBS}
    source=ROOT/'app/src/main/java/com/luckycry/blackearstud/payment/PaymentVoiceResultObserver80.kt'
    before=hashlib.sha256(source.read_bytes()).hexdigest()
    std=artifact(a.cache,'org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
    ann=artifact(a.cache,'org.jetbrains','annotations','13.0')
    compiler=os.pathsep.join([artifact(a.cache,'org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),std,ann,
        artifact(a.cache,'org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),
        artifact(a.cache,'org.jetbrains.kotlin','kotlin-reflect','1.6.10')])
    with tempfile.TemporaryDirectory(prefix='blackearstud-voice-observer-') as tmp:
        work=Path(tmp);paths=[]
        for name,text in stubs.items():
            q=work/name;q.write_text(text);paths.append(str(q))
        classes=work/'classes';cp=os.pathsep.join([str(classes),std,ann])
        subprocess.run(['java','-Xmx512m','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib','-no-reflect','-jvm-target','17','-classpath',os.pathsep.join([std,ann]),'-d',str(classes),
            str(source),*paths,str(ROOT/'tests/payment-voice-observer.test.kt')],check=True,timeout=120)
        subprocess.run(['java','-Xmx256m','-cp',cp,'com.luckycry.blackearstud.payment.Payment_voice_observer_testKt'],check=True,timeout=45)
    assert before==hashlib.sha256(source.read_bytes()).hexdigest(),'Source changed while testing'
    print('Actual voice observer; synthetic hooks/ContentValues/SQL returns/host state only. No database, device or voice send verification.')
if __name__=='__main__':main()
