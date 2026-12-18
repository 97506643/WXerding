package com.luckycry.blackearstud.payment

import android.app.Application
import android.os.Handler
import android.os.Looper
import fake.Env
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.lang.reflect.Member
import java.security.MessageDigest

private class RuntimeApi:XposedInterface {
 val hooks=mutableMapOf<Member,(XposedInterface.Chain)->Any?>()
 override fun hook(member:Member)=object:XposedInterface.HookBuilder {
  override fun setId(id:String):XposedInterface.HookBuilder=this
  override fun intercept(block:(XposedInterface.Chain)->Any?):XposedInterface.HookHandle {check(hooks.put(member,block)==null);return object:XposedInterface.HookHandle {override fun unhook(){hooks.remove(member)}}}
 }
 fun fire(member:Member,owner:Any?,args:List<Any?>,original:()->Any?):Any? {
  val hook=hooks[member]?:return original();var count=0
  val chain=object:XposedInterface.Chain {override val args=args;override val thisObject=owner;override fun proceed():Any?{check(++count==1);return original()}}
  try{return hook(chain)}finally{check(count==1)}
 }
}
private val unknown=PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
private val accepted=PaymentMediaReply80.Outcome.ACCEPTED
private val no=PaymentMediaReply80.Outcome.NOT_SUBMITTED
private class VoiceFixture(val root:File,observed:Boolean=true) {
 val files=File(root,"files").apply{mkdirs()};val voices=File(root,"voice2").apply{mkdirs()}
 val api=RuntimeApi();val outputs=mutableListOf<PaymentMediaReply80.Outcome>();val warnings=mutableListOf<String>()
 val amr="#!AMR\n".toByteArray()+byteArrayOf(0x3c)+ByteArray(31){it.toByte()}
 val content:File
 val observer:PaymentVoiceResultObserver80
 val bridge:PaymentVoiceReply80
 init {
  Handler.reset();Env.reset(voices);Env.hooks=api::fire
  val media=File(files,PaymentOwnedMediaFile.DIRECTORY).apply{mkdirs()}
  val hash=MessageDigest.getInstance("SHA-256").digest(amr).joinToString(""){"%02x".format(it.toInt() and 255)}
  content=File(media,"$hash.amr").apply{writeBytes(amr)}
  observer=PaymentVoiceResultObserver80(api,javaClass.classLoader,Handler(),{Env.account}){s,_->warnings+=s}
  bridge=PaymentVoiceReply80(Application(files),javaClass.classLoader,{s,_->warnings+=s},if(observed)observer else null)
 }
 fun submit(path:File=content){bridge.submitObserved("chat",path.absolutePath,"account",{Env.current}){outputs+=it}}
 fun checkOutcome(vararg values:PaymentMediaReply80.Outcome){Handler.drain();check(outputs==values.toList()){"Expected ${values.toList()}, got $outputs; warnings=$warnings"}}
 fun counts(start:Int,finish:Int,send:Int){check(Env.starts==start&&Env.finishes==finish&&Env.sends==send){"Expected $start/$finish/$send got ${Env.starts}/${Env.finishes}/${Env.sends}"}}
 fun close(){observer.dispose();Handler.reset();Env.hooks=null}
}
fun main(args:Array<String>){
 val root=File(args.single()).apply{mkdirs()};var count=0
 fun test(name:String,observed:Boolean=true,body:VoiceFixture.()->Unit){val f=VoiceFixture(File(root,"case${count+1}"),observed);try{f.body();count++}catch(e:Throwable){throw AssertionError("Voice runtime $name",e)}finally{f.close()}}
 test("real worker IO to main upload, then same-task local success once") {
  check(Looper.myLooper()!==Looper.getMainLooper());submit();counts(1,1,0);check(outputs.isEmpty())
  check(Env.target(Env.name).readBytes().contentEquals(amr));check(Env.observedBytes!!.contentEquals(amr))
  checkOutcome(accepted);counts(1,1,1);check(Env.constructors==1&&api.hooks.size==6)
  Looper.onMain{Env.last!!.onGYNetEnd(0,0,0,"",null,null)};checkOutcome(accepted);counts(1,1,1)
 }
 test("old synchronous route stays unknown and does not install observer") {
  check(bridge.submit("chat",content.absolutePath,"account"){true}==unknown);check(api.hooks.isEmpty());counts(1,1,0)
  Handler.drain();counts(1,1,1);check(outputs.isEmpty())
 }
 test("missing observer preserves one original start finish and send",false) {submit();checkOutcome(unknown);counts(1,1,1);check(api.hooks.isEmpty())}
 test("start null never finishes or uploads") {Env.startNull=true;submit();checkOutcome(unknown);counts(1,0,0)}
 test("N1 true with raw minus2 yields no ticket, no replay of finish") {Env.raw=-2;submit();checkOutcome(unknown);counts(1,1,1);check(Env.sqls==1)}
 test("finish update false never replays or uploads") {Env.saveReturn=false;submit();checkOutcome(unknown);counts(1,1,0)}
 test("finish boolean false after update does not upload") {Env.finishReturn=false;submit();checkOutcome(unknown);counts(1,1,0)}
 test("account switch while original finish returns prevents upload") {Env.afterFinish={Env.account="other"};submit();checkOutcome(unknown);counts(1,1,0)}
 test("configuration cancelled after worker preparation before queued main upload") {submit();Env.current=false;checkOutcome(unknown);counts(1,1,0);check(Env.constructors==0)}
 test("existing native target never overwritten") {
  val target=Env.target(Env.name);target.parentFile.mkdirs();val original="must preserve".toByteArray();target.writeBytes(original)
  submit();checkOutcome(unknown);counts(1,0,0);check(target.readBytes().contentEquals(original))
 }
 test("corrupt AMR or digest mismatch reject before native creation") {
  val bad=File(content.parentFile,"${"0".repeat(64)}.amr").apply{writeBytes(amr)}
  submit(bad);checkOutcome(no);counts(0,0,0)
  val broken=byteArrayOf(1,2,3,4,5,6,7);val hash=MessageDigest.getInstance("SHA-256").digest(broken).joinToString(""){"%02x".format(it.toInt() and 255)}
  submit(File(content.parentFile,"$hash.amr").apply{writeBytes(broken)});checkOutcome(no,no);counts(0,0,0)
 }
 test("partial callback waits, same-task final continues once") {
  Env.autoResponse=false;submit();Handler.drain();counts(1,1,1);check(outputs.isEmpty())
  val task=Env.last!!;task.partial=true;Looper.onMain{task.onGYNetEnd(0,0,0,"",null,null)};checkOutcome()
  task.partial=false;Looper.onMain{task.onGYNetEnd(0,0,0,"",null,null)};checkOutcome(accepted);counts(1,1,1)
 }
 test("queue false cannot accept later queued callback") {Env.sendReturn=false;submit();checkOutcome(unknown);counts(1,1,1)}
 test("queue throw never retries or emits second result") {Env.sendThrow=true;submit();checkOutcome(unknown);counts(1,1,1);check(Env.constructors==1)}
 println("PASS $count actual voice bridge/observer/owned-file/AMR integrated scenarios; generated files and synthetic host/API102/SQL only, NOT actual database, voice, network or device verification")
}
