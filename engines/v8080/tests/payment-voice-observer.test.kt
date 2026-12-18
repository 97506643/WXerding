package com.luckycry.blackearstud.payment

import android.content.ContentValues
import android.os.Handler
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Member
import q71.d1
import q71.o

private class FakeApi:XposedInterface {
    val hooks=linkedMapOf<Member,(XposedInterface.Chain)->Any?>()
    var failAt:String?=null;var installs=0;var unhooks=0;var proceeded=0
    override fun hook(member:Member)=object:XposedInterface.HookBuilder {
        var id=""
        override fun setId(id:String):XposedInterface.HookBuilder=apply{this.id=id}
        override fun intercept(block:(XposedInterface.Chain)->Any?):XposedInterface.HookHandle {
            installs++;if(id==failAt)error("synthetic install failure")
            check(hooks.put(member,block)==null)
            return object:XposedInterface.HookHandle {override fun unhook(){check(hooks.remove(member)===block);unhooks++}}
        }
    }
    fun fire(method:Member,owner:Any?,args:List<Any?>,original:()->Any?):Any? {
        val hook=hooks[method]?:return original()
        var calls=0
        val chain=object:XposedInterface.Chain {
            override val thisObject=owner;override val args=args
            override fun proceed():Any? {check(++calls==1);proceeded++;return original()}
        }
        try{return hook(chain)}finally{check(calls==1){"Original invocation not preserved"}}
    }
}
private typealias Outcome=PaymentMediaReply80.Outcome
private val unknown=Outcome.SUBMITTED_UNKNOWN
private val accepted=Outcome.ACCEPTED
private class Fixture {
    val api=FakeApi();val main=Handler();var account="account";var current=true
    val warnings=mutableListOf<String>();val values=mutableListOf<Outcome>()
    val observer=PaymentVoiceResultObserver80(api,d1::class.java.classLoader,main,{account}){stage,_->warnings+=stage}
    val storage=q71.n1();val db=com.tencent.wcdb.database.SQLiteDatabase();val compat=com.tencent.wcdb.compat.SQLiteDatabase()
    val insert=q71.n1::class.java.getDeclaredMethod("N1",d1::class.java)
    val dbinsert=db.javaClass.getDeclaredMethod("insert",String::class.java,String::class.java,ContentValues::class.java)
    val compatInsert=compat.javaClass.getDeclaredMethod("insertOrThrow",String::class.java,String::class.java,ContentValues::class.java)
    val update=q71.e1::class.java.getDeclaredMethod("x",d1::class.java)
    val response=o::class.java.getDeclaredMethod("onGYNetEnd",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,
        Int::class.javaPrimitiveType,String::class.java,com.tencent.mm.network.y0::class.java,ByteArray::class.java)
    val marker=o::class.java.getDeclaredMethod("H",Int::class.javaPrimitiveType,String::class.java)
    var starts=0;var finishes=0;var sends=0
    fun row(name:String="amr_test")=d1().apply{b=name}
    fun sql(s:d1)=ContentValues().apply {
        put("FileName",s.b);put("User",s.c);put("Human",s.n);put("CreateTime",s.j)
        put("Status",s.i);put("MsgLocalId",s.m);put("MsgId",s.e)
    }
    fun insertRow(s:d1,raw:Long=1L,returned:Boolean=true,table:String="voiceinfo",writes:Int=1,
                  compatibility:Boolean=false,change:(ContentValues)->Unit={}):Boolean {
        return api.fire(insert,storage,listOf(s)) {
            repeat(writes){val v=sql(s);change(v)
                api.fire(if(compatibility)compatInsert else dbinsert,if(compatibility)compat else db,listOf(table,"FileName",v)){raw}}
            returned
        } as Boolean
    }
    fun start(s:d1=row(),raw:Long=1L,returned:Boolean=true,table:String="voiceinfo",writes:Int=1,
              compatibility:Boolean=false,change:(ContentValues)->Unit={}):PaymentVoiceResultObserver80.Start =
        observer.captureStart("account","chat",{current}) {starts++;insertRow(s,raw,returned,table,writes,compatibility,change);s.b}
    fun save(s:d1,ok:Boolean=true)=api.fire(update,null,listOf(s)){ok} as Boolean
    fun finished(s:d1=row())=s.apply{i=3;m=101;h=320;l=20;x=c}
    fun ready(start:PaymentVoiceResultObserver80.Start=start(),s:d1=finished(),ok:Boolean=true,
              writes:Int=1,closure:Boolean=true):PaymentVoiceResultObserver80.Ready? {
        val ticket=start.ticket?:error("No start ticket")
        return observer.captureFinish(ticket,20){finishes++;repeat(writes){save(s,ok)};closure}
    }
    fun observe(ready:PaymentVoiceResultObserver80.Ready,task:o=o("amr_test"),send:()->Boolean={true}) {
        observer.observe(ready,task,{values+=it}){sends++;send()}
    }
    fun mark(task:o,code:Int=100)=api.fire(marker,task,listOf(code,null)){null}
    fun response(task:o,s:d1?=finished().apply{i=99;e=201;f=h},save:Boolean=true,code:Int?=100,
                 err:Int=0,after:()->Unit={}) {
        task.g=101;task.h="chat"
        api.fire(response,task,listOf(0,err,0,"",null,null)){
            if(s!=null)save(s,save)
            if(code!=null)mark(task,code)
            after();null
        }
    }
    fun expect(vararg outcome:Outcome){main.drain();check(values==outcome.toList()){"expected${outcome.toList()} got$values"}}
}
fun main(){
    var n=0
    fun test(name:String,run:Fixture.()->Unit){val f=Fixture();try{f.run();n++}catch(e:Throwable){throw AssertionError("Voice case $name",e)}finally{f.observer.dispose()}}
    test("fresh SQL -> new local msg -> exact task -> committed99 -> H100, return gates") {
        val s=start();check(s.ticket!=null&&api.hooks.size==6)
        val ready=ready(s)!!;val task=o("amr_test")
        observe(ready,task){response(task,after={expect()});expect();true}
        expect(accepted);check(starts==1&&finishes==1&&sends==1&&main.pending()==0)
        response(task);expect(accepted)
    }
    test("compat ordinary nonreplace SQL path") {val s=start(compatibility=true);val r=ready(s)!!;val task=o("amr_test");observe(r,task);response(task);expect(accepted)}
    for(raw in listOf(-1L,-2L,0L))test("collision/closed raw row $raw is not fresh even if N1 true") {check(start(raw=raw).ticket==null&&starts==1)}
    test("N1 true without SQL and multiple SQL rejected") {check(start(writes=0).ticket==null);check(start(writes=2).ticket==null);check(start(returned=false).ticket==null)}
    test("wrong table ignored and strict values types") {
        check(start(table="message").ticket==null)
        check(start(change={it.put("MsgLocalId",0)}).ticket==null)
        check(start(change={it.put("Human","other")}).ticket==null)
    }
    test("only scoped N1 observes SQL, unrelated writes preserve result") {
        check(api.fire(dbinsert,db,listOf("voiceinfo","FileName",sql(row()))){9L}==9L)
        val s=observer.captureStart("account","chat",{true}){starts++;api.fire(dbinsert,db,listOf("voiceinfo","FileName",sql(row()))){1L};"amr_test"}
        check(s.ticket==null)
    }
    test("same millisecond name cannot borrow a previous positive insert") {check(start().ticket!=null);check(start(raw=-1).ticket==null)}
    test("start preserves exception and nested start invalidates both") {
        val e=IllegalStateException("start")
        check(runCatching{observer.captureStart("account","chat",{true}){throw e}}.exceptionOrNull()===e)
        val outer=observer.captureStart("account","chat",{true}){check(start().ticket==null);insertRow(row());"amr_test"}
        check(outer.ticket==null)
    }
    for(change in listOf<(d1)->Unit>({it.b="other"},{it.c="other"},{it.n="other"},{it.m=0},{it.h=0},
        {it.l=21},{it.x="other"},{it.j++},{it.i=97},{it.i=98}))test("finish snapshot binding $n") {
        val s=start();val f=finished();change(f);check(ready(s,f)==null&&finishes==1)
    }
    test("finish false DB false duplicate writes throw consume ticket") {
        check(ready(start(),ok=false)==null);check(ready(start(),closure=false)==null);check(ready(start(),writes=2)==null)
        val ticket=start().ticket!!;val e=IllegalStateException("finish")
        check(runCatching{observer.captureFinish(ticket,20){throw e}}.exceptionOrNull()===e)
        check(observer.captureFinish(ticket,20){finishes++;true}==null)
    }
    test("cross observer ticket cannot mint ready but original finish runs") {
        val ticket=start().ticket!!;val other=Fixture();try{var count=0;check(other.observer.captureFinish(ticket,20){count++;true}==null&&count==1)}finally{other.observer.dispose()}
    }
    test("wrong upload object identity not names, wrong task fields") {
        val r=ready()!!;val task=o("amr_test");observe(r,task)
        response(o("amr_test"));expect();response(task);expect(accepted)
        val r2=ready()!!;observe(r2,o("other"));expect(accepted,unknown);check(sends==1)
    }
    test("0/0 DBfalse cannot be accepted by H100") {val r=ready()!!;val task=o("amr_test");observe(r,task);response(task,save=false);expect(unknown)}
    test("partial0/0 waits then final works") {
        val r=ready()!!;val task=o("amr_test");observe(r,task)
        response(task,finished().apply{f=100},code=null);expect()
        response(task);expect(accepted)
    }
    test("no terminal marker never accepts just server id") {val r=ready()!!;val task=o("amr_test");observe(r,task);response(task,code=null);expect();main.advance(120000);expect(unknown)}
    test("wrong task H100 and H100 before successful x rejected") {
        val r=ready()!!;val task=o("amr_test");observe(r,task)
        task.g=101;task.h="chat"
        api.fire(response,task,listOf(0,0,0,"",null,null)){save(finished().apply{i=99;e=201;f=h});mark(o("amr_test"));null}
        expect(unknown)
        val next=ready()!!;val t=o("amr_test");observe(next,t);t.g=101;t.h="chat"
        api.fire(response,t,listOf(0,0,0,"",null,null)){mark(t);save(finished().apply{i=99;e=201;f=h});null};expect(unknown,unknown)
    }
    test("terminal record local id/size/account mismatch") {
        for(change in listOf<(d1)->Unit>({it.m=102},{it.h=321},{it.n="other"},{it.i=98})){
            val r=ready()!!;val t=o("amr_test");observe(r,t);val s=finished().apply{i=99;e=201;f=h};change(s);response(t,s)
        }
        expect(unknown,unknown,unknown,unknown)
    }
    test("queue false or throw overrides synchronous success atomic") {
        val r=ready()!!;val t=o("amr_test");observe(r,t){response(t);false};expect(unknown)
        val r2=ready()!!;val t2=o("amr_test");val e=IllegalStateException("send")
        check(runCatching{observe(r2,t2){response(t2);throw e}}.exceptionOrNull()===e);expect(unknown,unknown);check(sends==2)
    }
    test("callback original exception no acceptance and exception unchanged") {
        val r=ready()!!;val t=o("amr_test");observe(r,t);val e=IllegalStateException("callback")
        check(runCatching{response(t,after={throw e})}.exceptionOrNull()===e);expect(unknown)
    }
    test("stale context callback queue and timeout duplicate") {
        val r=ready()!!;val t=o("amr_test");observe(r,t);response(t);current=false;expect(unknown)
        current=true;val r2=ready()!!;val t2=o("amr_test");observe(r2,t2);main.advance(120000);expect(unknown,unknown)
        response(t2);expect(unknown,unknown)
    }
    test("32 reservation cap expiry and reused capabilities") {
        val tickets=List(32){start().ticket};check(tickets.all{it!=null});check(start().ticket==null)
        main.advance(120000);check(observer.captureFinish(tickets.first()!!,20){finishes++;true}==null)
        val r=ready()!!;val t=o("amr_test");observe(r,t);observe(r,t);expect(unknown);check(sends==1)
        response(t);expect(unknown,accepted)
    }
    test("installation rollback pass through start no ticket") {
        api.failAt="blackearstud.payment.voice.marker"
        check(start().ticket==null);check(api.hooks.isEmpty()&&api.unhooks==5&&starts==1)
        check(start().ticket==null&&api.installs==6&&starts==2)
    }
    test("dispose cleans pending once and invalidates unsent ready") {
        val r=ready()!!;val t=o("amr_test");observe(r,t);observer.dispose();expect(unknown)
        check(api.hooks.isEmpty()&&main.pending()==0);response(t);expect(unknown)
    }
    println("PASS $n actual voice observer scenarios; synthetic fresh SQL returns, record snapshots, hooks and host callbacks; NOT database/Android/voice/network/device verification")
}
