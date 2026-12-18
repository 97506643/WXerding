package com.luckycry.blackearstud.payment

import android.app.Application
import android.os.Handler
import fake.Env

/** Real policy/runtime with synthetic Android/reflective host. No real music/network/send APIs. */
fun main(){
 var checks=0
 fun case(ok:Boolean,label:String){check(ok){"XML runtime $checks: $label"};checks++}
 val no=PaymentMediaReply80.Outcome.NOT_SUBMITTED
 val unknown=PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
 fun xml(type:Int=3,optional:Boolean=true,appId:String="wx_example"):String = "<msg><appmsg appid=\"$appId\"><title>A &amp; B</title><des>description</des><type>$type</type><url>https://page.example/view</url>"+
  (if(optional)"<lowurl>http://page.example/low</lowurl>" else "")+
  (if(type==3)"<dataurl>https://audio.example/stream.mp3</dataurl>"+(if(optional)"<lowdataurl>https://audio.example/low.mp3</lowdataurl>" else "") else "")+
  "<sourceusername>source_user</sourceusername><appattach><totallen>0</totallen><attachid></attachid></appattach></appmsg></msg>"
 data class Fixture(val api:PaymentXmlReply80,val reports:MutableList<String>)
 fun fixture(mode:String="normal",loader:ClassLoader=PaymentXmlReply80::class.java.classLoader!!):Fixture {
  Env.reset();Handler.reset();Env.mode=mode
  val reports=mutableListOf<String>()
  return Fixture(PaymentXmlReply80(Application(),loader){stage,error->reports+=stage+":"+(error?.message?:"")},reports)
 }
 fun submit(f:Fixture,raw:String=xml(),talker:String="friend",account:String="account-a",guard:()->Boolean={true})=
  f.api.submit(talker,raw,account,guard)
 fun idle(label:String){case(Env.sends==0&&Handler.pending()==0,label)}
 for(type in listOf(3,5))for(optional in listOf(false,true)){
  val f=fixture();val raw=xml(type,optional)
  case(f.api.supports(),"exact reflective ABI available")
  case(submit(f,raw)==unknown,"valid webpage/music returns UNKNOWN before dispatch")
  case(Env.parses==1&&Env.clones==1&&Env.metadata==1&&Env.sends==0&&Handler.pending()==1,"prepare once then queued once")
  case(Env.canonical==PaymentXmlCardPolicy.parse(raw)!!.xml,"only canonical allowlisted XML reaches native parser")
  Handler.drain()
  case(Env.sends==1&&Env.nativeOnMain&&Env.sent!==Env.parsed,"native sender once on simulated main using clone")
  case(Env.sent.i==type&&Env.sent.k=="https://page.example/view"&&Env.appId=="wx_example"&&Env.talker=="friend"&&Env.source=="source_user","preserved type/url/app/source/talker")
  case(Env.sent.q.isNullOrEmpty()&&Env.sent.m==0L,"no attachment/id/length")
  case(f.reports.isEmpty(),"strict fake sender accepted all exact N arguments")
  Handler.drain();case(Env.sends==1,"no replay after drained queue")
 }
 val invalid=listOf("", "<msg/>",xml().replace("<type>3</type>","<type>49</type>"),xml().replace("https://audio.example/stream.mp3","file:///sdcard/song.mp3"),
  xml().replace("<dataurl>https://audio.example/stream.mp3</dataurl>",""),xml().replace("<totallen>0</totallen>","<totallen>1</totallen>"),
  xml().replace("<attachid></attachid>","<attachid>secret</attachid>"),xml().replace("https://page.example/view","http://127.0.0.1/page"),
  "<!DOCTYPE msg [<!ENTITY x SYSTEM 'file:///private'>]>"+xml(),xml().replace("<des>description</des>","<unknown>x</unknown>"))
 for(raw in invalid){val f=fixture();case(submit(f,raw)==no&&Env.parses==0&&Env.clones==0,"invalid policy never invokes host parser");idle("bad policy no post/send")}
 for(mode in listOf("wrongType","wrongUrl","wrongLow","wrongData","wrongLowData","wrongApp","attach","length","negativeLength","nullRequiredUrl")){
  val f=fixture(mode);case(submit(f)==no,"clone mutation rejected $mode");case(Env.parses==1&&Env.clones==1&&Env.metadata==0,"mutated clone rejected before metadata $mode");idle("clone mismatch $mode")
 }
 for(mode in listOf("parseNull","parseThrow","cloneNull","cloneThrow","sameClone","metadataThrow")){
  val f=fixture(mode);case(submit(f)==no,"prepare failure rejected $mode");idle("prepare failure no sender $mode")
  case(f.reports.none{it.contains("private-")},"raw exception text not reported $mode")
 }
 for(talker in listOf("","two words","bad\u0000","x".repeat(257))){val f=fixture();case(submit(f,talker=talker)==no&&Env.parses==0,"invalid talker no host parse");idle("bad talker")}
 for(account in listOf("","account-b")){val f=fixture();case(submit(f,account=account)==no&&Env.parses==0,"invalid account no parse");idle("bad account")}
 run{val f=fixture();case(submit(f,guard={false})==no&&Env.parses==0,"initial guard false");idle("initial guard")}
 run{val f=fixture();Env.afterParseAccount=true;case(submit(f)==no&&Env.clones==0,"account changed by parser stops before clone");idle("postparse account")}
 run{val f=fixture();Env.afterCloneAccount=true;case(submit(f)==no&&Env.metadata==0,"account changed by clone stops before metadata");idle("postclone account")}
 run{val f=fixture();Env.afterMetadataAccount=true;case(submit(f)==no&&Env.metadata==1,"account changed by metadata stops before post");idle("postmetadata account")}
 run{val f=fixture();var valid=true;case(submit(f,guard={valid})==unknown,"queue while current");valid=false;Handler.drain();idle("queued guard change no action")}
 run{val f=fixture();case(submit(f)==unknown,"queue before account switch");Env.account="account-b";Handler.drain();idle("queued account switch no action")}
 run{val f=fixture();Handler.accept=false;case(submit(f)==no&&Env.parses==1&&Env.clones==1,"post rejection NOT_SUBMITTED");idle("post rejection")}
 for(mode in listOf("normal","sendNull","sendOtherPair","sendThrow")){
  val f=fixture(mode);case(submit(f)==unknown,"native return cannot imply acceptance $mode");Handler.drain();case(Env.sends==1,"native invoked once $mode");Handler.drain();case(Env.sends==1,"native outcome never replayed $mode")
  case(f.reports.none{it.contains("private-send")},"native exception message scrubbed $mode")
 }
 run{val f=fixture("nullOptional");case(submit(f,xml(optional=false))==unknown,"missing optional strings may stay native null");Handler.drain();case(Env.sends==1&&f.reports.isEmpty(),"empty optional semantics preserved")}
 val blocking=object:ClassLoader(PaymentXmlReply80::class.java.classLoader){override fun loadClass(name:String):Class<*> {if(name=="xx0.r")throw ClassNotFoundException("synthetic ABI missing");return super.loadClass(name)}}
 run{val f=fixture(loader=blocking);case(!f.api.supports(),"missing ABI cannot claim support");case(submit(f)==no&&Env.parses==0,"missing ABI no parser or sender fallback");idle("ABI missing")}
 println("PASS $checks actual XML-runtime integration checks with synthetic Android/host/native-sender substitutes; NOT device/music/network/delivery verification")
}
