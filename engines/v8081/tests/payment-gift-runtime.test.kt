package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.FakePreferences
import android.os.Handler
import android.os.HandlerThread
import fake.Env
import java.security.MessageDigest
import org.json.JSONObject

/** Real Gift control flow and write-ahead journal; synthetic tasks only, no gift receipt test. */
fun main(){
 var checks=0
 fun case(ok:Boolean,label:String){check(ok){"Gift runtime $checks: $label"};checks++}
 data class Fixture(val prefs:FakePreferences,val ledger:FakePreferences,val runtime:PaymentGiftRuntime,
   val results:MutableList<PaymentGiftRuntime.GiftResult>,val logs:MutableList<Pair<String,Throwable?>>)
 val loader=PaymentGiftRuntime::class.java.classLoader!!
 fun fixture(enabled:Boolean=true,delay:Int=0,unit:Int=0,ledger:FakePreferences=FakePreferences(),install:Boolean=true):Fixture {
  Handler.reset();Env.reset();GiftBridgeProbe.reset()
  val prefs=FakePreferences().apply{data[GiftSettings.KEY_ENABLE]=enabled;data[GiftSettings.KEY_DELAY_VALUE]=delay;data[GiftSettings.KEY_DELAY_UNIT]=unit}
  val results=mutableListOf<PaymentGiftRuntime.GiftResult>();val logs=mutableListOf<Pair<String,Throwable?>>()
  val runtime=PaymentGiftRuntime(object:io.github.libxposed.api.XposedInterface{},Application(ledger),prefs,{s,e->logs+=s to e},{results+=it})
  if(install)runtime.install(loader)
  return Fixture(prefs,ledger,runtime,results,logs)
 }
 fun emit(order:String="order-secret",account:String="account-a",outgoing:Boolean=false,raw:String?=null){
  GiftBridgeProbe.listener!!.invoke(PaymentMessageBridge80.Message(raw?:"<msg><orderid>$order</orderid></msg>",outgoing,account))
 }
 fun noTask(f:Fixture,label:String){case(Env.runs==0&&Env.getters==0&&Env.ctors==0,label);case(f.results.isEmpty(),"no result $label")}
 fun hash(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
 val partition="gift.${hash("account-a")}";val identity=hash("order-secret")
 run{val f=fixture();case(f.runtime.isReady()&&GiftBridgeProbe.active==1&&f.prefs.listeners.size==1,"install subscribes once")
  f.runtime.install(loader);case(GiftBridgeProbe.installed==1&&f.prefs.registrations==1&&HandlerThread.starts==1,"idempotent install")
  emit();case(Env.runs==0&&Handler.pending()==1,"message deferred to worker");Handler.drain()
  case(Env.runs==1&&Env.getters==1&&Env.ctors==1,"one exact fake task call")
  case(f.results.single().submitted&&f.results.single().success==null&&f.results.single().account=="account-a","run return only submitted unknown")
  case(f.ledger.writes==1&&JSONObject(f.ledger.getString(partition,"{}")).has(identity),"real journal reserved before run")
  case(!f.ledger.data.toString().contains("order-secret")&&!f.ledger.data.toString().contains("account-a"),"ledger hash only")
  case(!f.prefs.contains(GiftSettings.KEY_SUCCESS)&&!f.prefs.contains(GiftSettings.KEY_FAILED),"no fabricated success/failure counters")
  emit();Handler.drain();case(Env.runs==1&&f.results.size==1,"same account/order in-memory dedup")
  f.runtime.dispose();case(!f.runtime.isReady()&&GiftBridgeProbe.active==0&&f.prefs.listeners.isEmpty()&&Handler.pending()==0,"dispose removes subscriptions and queued work")
  case(GiftBridgeProbe.disposed==1&&HandlerThread.quits==1,"dispose releases bridge/thread once")
  f.runtime.dispose();case(GiftBridgeProbe.disposed==1&&HandlerThread.quits==1,"repeated dispose no phantom teardown")
  f.runtime.install(loader);emit();Handler.drain();case(Env.runs==1&&f.results.last().submitted==false&&f.results.last().success==null,"reinstall does not replay durable reservation")
 }
 for(mode in listOf("disabled","outgoing","blankAccount","wrongSnapshot","emptyOrder","longOrder","spaceOrder","controlOrder","missingTag")){
  val f=fixture(enabled=mode!="disabled")
  when(mode){"blankAccount"->Env.account="";else->{}}
  emit(order=when(mode){"emptyOrder"->"";"longOrder"->"x".repeat(129);"spaceOrder"->"a b";"controlOrder"->"a\nb";else->"order-secret"},
   account=if(mode=="wrongSnapshot")"account-b" else "account-a",outgoing=mode=="outgoing",raw=if(mode=="missingTag")"<msg><x>other</x></msg>"else null)
  Handler.drain();noTask(f,"input $mode")
 }
 run{val f=fixture(delay=2,unit=1);emit();Handler.drain();case(Env.runs==0&&Handler.pending()==1,"seconds delay queued")
  Handler.advance(1999);case(Env.runs==0,"not before delay");Handler.advance(1);case(Env.runs==1&&f.results.single().submitted,"exact virtual deadline no sleep")}
 for(mode in listOf("disable","delayEdit","unitEdit","nullKey","accountSwitch","dispose")){
  val f=fixture(delay=100);emit();Handler.drain()
  when(mode){"disable"->f.prefs.change(GiftSettings.KEY_ENABLE,false);"delayEdit"->f.prefs.change(GiftSettings.KEY_DELAY_VALUE,200);"unitEdit"->f.prefs.change(GiftSettings.KEY_DELAY_UNIT,1);"nullKey"->f.prefs.notifyAllKeys();"accountSwitch"->Env.account="account-b";"dispose"->f.runtime.dispose()}
  Handler.advance(1000);noTask(f,"delayed invalidation $mode")
 }
 run{val f=fixture(delay=100);emit();f.prefs.change(GiftSettings.KEY_ENABLE,false);Handler.advance(1000);noTask(f,"disabled before initial worker")}
 run{val f=fixture();emit();Handler.drain();Env.account="account-b";emit(account="account-b");Handler.drain()
  case(Env.runs==2&&f.results.map{it.account}==listOf("account-a","account-b"),"same order different account separate partitions")}
 for(mode in listOf("runFail","serviceFail","wrongService","ctorFail")){
  val f=fixture();Env.mode=mode;emit();Handler.drain()
  case(f.results.single().submitted==false&&f.results.single().success==null&&f.results.single().error.contains("未知"),"error never claims submission/final receipt $mode")
  case(Env.runs==(if(mode=="runFail")1 else 0),"only run failure crosses task invocation $mode")
  case(f.logs.single().first=="gift.submit_unknown"&&!f.logs.toString().contains("order-secret")&&!f.logs.toString().contains("sensitive-order-secret"),"logs sanitize raw task identity/error $mode")
  emit();Handler.drain();case(Env.runs==(if(mode=="runFail")1 else 0)&&f.results.size==1,"exception not automatically replayed $mode")
 }
 for(mode in listOf("commitFail","corrupt","full","readFail","oversized")){
  val ledger=FakePreferences()
  when(mode){"commitFail"->ledger.fail=true;"corrupt"->ledger.data[partition]="not-json";"full"->ledger.data[partition]=JSONObject().apply{repeat(4096){put(it.toString(),1)}}.toString();"readFail"->ledger.readFail=true;"oversized"->ledger.data[partition]="x".repeat(262145)}
  val f=fixture(ledger=ledger);emit();Handler.drain()
  case(Env.runs==0&&f.results.single().submitted==false&&f.results.single().success==null,"real journal denies task $mode")
  case(f.results.single().error.contains("去重")&&f.logs.isEmpty(),"journal failure no raw source logging $mode")
 }
 run{val ledger=FakePreferences();ledger.beforeCommit=Runnable{Env.account="account-b"};val f=fixture(ledger=ledger);emit();Handler.drain()
  case(Env.runs==0&&f.results.isEmpty()&&ledger.writes==1,"final account recheck after journal reservation")
  case(JSONObject(ledger.getString(partition,"{}")).has(identity),"cancelled reservation remains durable")}
 run{val f=fixture();Env.afterCtor=Runnable{f.prefs.change(GiftSettings.KEY_ENABLE,false)};emit();Handler.drain()
  case(Env.runs==0&&f.results.isEmpty(),"final epoch recheck after ctor prevents task")}
 run{val f=fixture();f.prefs.data[GiftSettings.KEY_LOG_ENABLE]=true;emit();Handler.drain()
  case(f.logs.single().first=="gift.status_task_submitted_outcome_unconfirmed"&&f.logs.single().second==null,"optional fixed log no order data")
  case(f.results.single().success==null&&!f.prefs.contains(GiftSettings.KEY_SUCCESS),"logging never invents success count")}
 run{val f=fixture(install=false);GiftBridgeProbe.fail=true;f.runtime.install(loader)
  case(!f.runtime.isReady()&&GiftBridgeProbe.active==0&&f.prefs.listeners.isEmpty(),"partial install failure no subscription leaks")
  case(HandlerThread.starts==1&&HandlerThread.quits==1,"partial install cleans thread")}
 run{val f=fixture(install=false);val absent=object:ClassLoader(loader){override fun loadClass(name:String):Class<*>{if(name=="r30.j1")throw ClassNotFoundException(name);return super.loadClass(name)}}
  f.runtime.install(absent);case(!f.runtime.isReady()&&GiftBridgeProbe.active==0&&HandlerThread.starts==0,"missing ABI fails before worker")}
 println("PASS $checks actual Gift-runtime/settings/journal checks with synthetic Android/host/task substitutes; NOT final gift receipt, ART, network, host or financial verification")
}
