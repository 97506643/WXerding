package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.FakePreferences
import android.os.Handler
import fake.Env
import org.json.JSONObject

private class FeedbackFixture {
 val app=Application();val prefs=FakePreferences();val warnings=mutableListOf<String>();val texts=mutableListOf<Pair<String,String>>();val ats=mutableListOf<Triple<String,String,String>>()
 var acceptText=true
 val runtime:PaymentFeedbackRuntime
 init {Env.reset();prefs.data[RedPacketSettings.KEY_ENABLE]=true;prefs.data[RedPacketSettings.KEY_REPLY_ENABLE]=true
  runtime=PaymentFeedbackRuntime(app,prefs,javaClass.classLoader,{s,_->warnings+=s},sendText={t,s->texts+=t to s;acceptText},sendAt={t,m,s->ats+=Triple(t,m,s);true})}
 fun rule()=RedPacketRuleResolver.legacyRule(RedPacketSettings(javaClass.classLoader,app,prefs))
 fun packet(id:String="p1",success:Boolean=true,unknown:Boolean=false,talker:String="chat",sender:String="sender",rule:RedPacketEffectiveRule=rule(),account:String="account",amount:String="1.25")=
  PaymentPacketRuntime.PacketResult(talker,sender,id,"wxpay://synthetic",amount,success,"synthetic reason",rule,account=account,outcomeUnknown=unknown)
 fun stats()=runtime.statistics("red_packet")
 fun close(){runtime.dispose();Handler.drain()}
}
fun main(){
 var n=0
 fun test(name:String,body:FeedbackFixture.()->Unit){val f=FeedbackFixture();try{f.body();n++}catch(e:Throwable){throw AssertionError("Feedback $name",e)}finally{f.close()}}
 fun step(s:String,delay:Long=0,mode:Int=1)=RedPacketReplyStep(s,mode,s,delay,false)
 test("confirmed success records amount and runs actual main feedback and reply") {
  val r=rule().copy(notifySystemEnabled=true,notifyToastEnabled=true,notifySoundEnabled=true,announceEnabled=true,notifyText="received {amount} {talker}",notifyToastText="toast {member}",announceText="speech {amount}",replySteps=listOf(step("thanks {amount}")))
  runtime.onPacket(packet(rule=r));check(texts.isEmpty());check(stats()["成功次数"]=="1"&&stats()["已知成功金额"]=="1.25")
  Handler.drain();check(texts==listOf("chat" to "thanks 1.25"));check(app.nm.posted.single().text=="received 1.25 label:chat");check(Env.toasts==listOf("toast label:sender"));check(Env.sounds==1&&Env.speeches==listOf("speech 1.25"))
 }
 test("duplicate receipt never repeats stats or feedback") {
  val p=packet(rule=rule().copy(notifyToastEnabled=true,replySteps=listOf(step("once"))))
  runtime.onPacket(p);runtime.onPacket(p);Handler.drain();check(stats()["成功次数"]=="1"&&texts.size==1&&Env.toasts.size==1&&app.stats.commits==1)
 }
 test("failed response increments failure and only failure notices") {
  runtime.onPacket(packet(success=false,rule=rule().copy(notifyFailedSystemEnabled=true,notifyFailedToastEnabled=true,notifyFailedText="failure",notifyFailedToastText="failed",replySteps=listOf(step("must not send")))))
  Handler.drain();check(stats()["失败次数"]=="1"&&stats()["成功次数"]=="0"&&texts.isEmpty());check(app.nm.posted.single().text=="failure"&&Env.toasts==listOf("failed"))
 }
 test("unknown result is not counted as success or failure and does not reply") {
  runtime.onPacket(packet(success=false,unknown=true,rule=rule().copy(replySteps=listOf(step("not sent")))))
  Handler.drain();check(stats()["结果未知"]=="1"&&stats()["失败次数"]=="0"&&stats()["成功次数"]=="0"&&texts.isEmpty())
 }
 test("self sender records and notifies without thank you") {
  runtime.onPacket(packet(sender="account",rule=rule().copy(notifyToastEnabled=true,replySteps=listOf(step("self")))))
  Handler.drain();check(stats()["成功次数"]=="1"&&Env.toasts.size==1&&texts.isEmpty())
 }
 test("notification toggles do not suppress independent replies") {
  runtime.onPacket(packet(rule=rule().copy(notifySystemEnabled=false,notifyToastEnabled=false,notifySoundEnabled=false,announceEnabled=false,replySteps=listOf(step("reply only")))))
  Handler.drain();check(texts.size==1&&app.nm.posted.isEmpty()&&Env.toasts.isEmpty()&&Env.sounds==0)
 }
 test("group steps and mentions use real effective rule selection") {
  val r=rule().copy(replySteps=listOf(step("private")),groupReplySteps=listOf(step("group",mode=2)))
  runtime.onPacket(packet(id="group",talker="room@chatroom",rule=r));runtime.onPacket(packet(id="private",rule=r));Handler.drain()
  check(ats==listOf(Triple("room@chatroom","sender","group"))&&texts==listOf("chat" to "private"))
 }
 test("effective template steps do not depend on legacy global reply flag") {
  prefs.data[RedPacketSettings.KEY_REPLY_ENABLE]=false
  runtime.onPacket(packet(rule=rule().copy(replySteps=listOf(step("template")))))
  Handler.drain();check(texts.single().second=="template")
 }
 test("account mismatch rejects all work and switching after receipt cancels queued effects") {
  runtime.onPacket(packet(account="other"));Handler.drain();check(app.stats.commits==0&&warnings.contains("payment_feedback.packet_result_account_mismatch"))
  runtime.onPacket(packet(rule=rule().copy(notifyToastEnabled=true,replySteps=listOf(step("late",100)))))
  Env.account="other";Handler.advance(100);check(texts.isEmpty()&&Env.toasts.isEmpty()&&stats()["成功次数"]=="0")
  Env.account="account";check(stats()["成功次数"]=="1")
 }
 test("config epoch invalidation suppresses delayed reply and notice") {
  runtime.onPacket(packet(rule=rule().copy(notifyToastEnabled=true,replySteps=listOf(step("late",100)))))
  prefs.change("hb_reply_text","new");Handler.advance(100);check(texts.isEmpty()&&Env.toasts.isEmpty());check(stats()["成功次数"]=="1")
 }
 test("statistics commit failure fail closes all downstream effects then allows fresh retry") {
  app.stats.fail=true
  val p=packet(rule=rule().copy(notifyToastEnabled=true,replySteps=listOf(step("commit"))))
  runtime.onPacket(p);Handler.drain();check(texts.isEmpty()&&Env.toasts.isEmpty()&&stats()["成功次数"]=="0");check(warnings.contains("payment_feedback.statistics_commit"))
  app.stats.fail=false;runtime.onPacket(p);Handler.drain();check(texts.size==1&&stats()["成功次数"]=="1")
 }
 test("statistics JSON parse failure blocks all downstream and reports both stages") {
  val key=java.security.MessageDigest.getInstance("SHA-256").digest("account".toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}+".packet"
  app.stats.data[key]="{invalid"
  runtime.onPacket(packet(rule=rule().copy(notifyToastEnabled=true,replySteps=listOf(step("blocked")))))
  Handler.drain();check(texts.isEmpty()&&Env.toasts.isEmpty());check(warnings.contains("payment_feedback.statistics"));check(stats()["统计状态"]=="统计文件不可读"&&warnings.contains("payment_feedback.statistics_read"))
 }
 test("permission denied system notification does not block toast or reply") {
  app.notificationsAllowed=false
  runtime.onPacket(packet(rule=rule().copy(notifySystemEnabled=true,notifyToastEnabled=true,replySteps=listOf(step("permission")))))
  Handler.drain();check(app.nm.posted.isEmpty()&&Env.toasts.size==1&&texts.size==1&&warnings.contains("payment_feedback.notification_permission"))
 }
 test("disabled master or effective rule records nothing, rejected text stops sequence") {
  prefs.data[RedPacketSettings.KEY_ENABLE]=false;runtime.onPacket(packet());check(app.stats.commits==0)
  prefs.data[RedPacketSettings.KEY_ENABLE]=true;runtime.onPacket(packet(rule=rule().copy(enabled=false)));check(app.stats.commits==0)
  acceptText=false;runtime.onPacket(packet(rule=rule().copy(replySteps=listOf(step("first"),step("second")))));Handler.drain();check(texts.map{it.second}==listOf("first")&&warnings.contains("payment_feedback.reply_not_accepted"))
 }
 test("statistics preferences open failure propagates during runtime construction") {
  val broken=Application().apply{statsOpenFailure=true}
  val error=runCatching { PaymentFeedbackRuntime(broken,prefs,javaClass.classLoader,{_,_->}) }.exceptionOrNull()
  check(error is IllegalStateException)
 }
 test("receipt classifier inactive defaults flow through actual feedback") {
  val json=JSONObject().put("receiveStatus",2).put("amount",125).put("intercept_win",JSONObject()).put("real_name_info",JSONObject()).put("left_button_continue",0).put("half_page_info","")
  val verdict=PaymentResponsePolicy.packet(0,json);check(verdict.state==PaymentResponsePolicy.State.CONFIRMED)
  val r=rule().copy(notifyToastEnabled=true,replySteps=listOf(step("receipt {amount}")))
  runtime.onPacket(packet(id="classified",amount=java.math.BigDecimal.valueOf(checkNotNull(verdict.amountFen),2).toPlainString(),rule=r))
  Handler.drain();check(stats()["成功次数"]=="1"&&stats()["最近结果"]=="已确认成功"&&texts.single().second=="receipt 1.25"&&Env.toasts.size==1)
  check(PaymentResponsePolicy.packet(0,json.put("intercept_win",JSONObject().put("win_type",1))).state==PaymentResponsePolicy.State.NEEDS_CONFIRMATION)
 }
 test("unknown reason and storage failure visible without unsafe resend") {
  runtime.onPacket(packet(id="unknown-reason",success=false,unknown=true).copy(error="微信要求额外页面或身份确认，未计成功"))
  check(stats()["最近判定"]=="需要额外页面或身份确认"&&stats()["结果未知"]=="1")
  app.stats.fail=true;runtime.onPacket(packet(id="write-failure"));Handler.drain()
  check(stats()["反馈状态"]=="统计保存失败，未继续通知或回复"&&texts.isEmpty())
 }
 test("screenshot ordinary reply without custom lists sends for private and group") {
  prefs.data[RedPacketSettings.KEY_REPLY_TEXT]="谢谢老板呢！";prefs.data[RedPacketSettings.KEY_REPLY_TEMPLATES]="谢谢老板"
  prefs.data[RedPacketSettings.KEY_REPLY_CUSTOM_ENABLE]=false
  val resolved=rule();check(resolved.replySteps.size==1)
  runtime.onPacket(packet(id="screenshot-private",rule=resolved));runtime.onPacket(packet(id="screenshot-group",talker="room@chatroom",rule=resolved))
  Handler.drain();check(texts.size==2)
 }
 test("explicit empty lists stay disabled rather than silently using ordinary text") {
  prefs.data[RedPacketSettings.KEY_REPLY_ITEMS]="[]";prefs.data[RedPacketSettings.KEY_REPLY_GROUP_ITEMS]="[]"
  runtime.onPacket(packet());Handler.drain();check(texts.isEmpty())
  check(rule().replySteps.isEmpty()&&rule().groupReplySteps.isEmpty())
 }
 test("explicit ordinary-text selection clears hidden modes and overrides") {
  prefs.data.putAll(RedPacketRuleConfig.ordinaryTextReplyPatch("谢谢老板呢！"))
  val resolved=rule();check(resolved.replySteps.single().content=="谢谢老板呢！"&&resolved.groupReplySteps.single().content=="谢谢老板呢！")
  runtime.onPacket(packet());Handler.drain();check(texts.single().second=="谢谢老板呢！")
 }
 test("hidden legacy off and empty candidates are not assumed ordinary text") {
  prefs.data[RedPacketSettings.KEY_REPLY_TYPE]=0
  runtime.onPacket(packet(id="legacy-off"));Handler.drain()
  check(texts.isEmpty()&&stats()["回复执行状态"]!!.contains("0步"))
  prefs.data[RedPacketSettings.KEY_REPLY_TYPE]=1;prefs.data[RedPacketSettings.KEY_REPLY_TEMPLATES]=""
  runtime.onPacket(packet(id="empty-candidate"));Handler.drain();check(texts.isEmpty())
 }
 test("group explicit blank stops only group while missing private falls back") {
  prefs.data[RedPacketSettings.KEY_REPLY_GROUP_ITEMS]=""
  runtime.onPacket(packet(id="group-empty",talker="room@chatroom"));Handler.drain()
  check(texts.isEmpty()&&rule().groupReplySteps.isEmpty()&&rule().replySteps.isNotEmpty())
  runtime.onPacket(packet(id="private-fallback"));Handler.drain();check(texts.size==1)
 }
 test("applying ordinary text never overwrites disabled template replies") {
  val template="""[{"id":"t","name":"fixture","enabled":true,"replySteps":[],"groupReplySteps":[]}]"""
  prefs.data[RedPacketRuleConfig.KEY_TEMPLATES]=template;prefs.data[RedPacketRuleConfig.KEY_DEFAULT_TEMPLATE_ID]="t"
  prefs.data.putAll(RedPacketRuleConfig.ordinaryTextReplyPatch("visible text"))
  val effective=RedPacketRuleResolver(RedPacketSettings(javaClass.classLoader,app,prefs)).resolve("chat","sender")
  runtime.onPacket(packet(rule=effective));Handler.drain()
  check(texts.isEmpty()&&stats()["最近回复规则"]=="会话模板或覆盖规则"&&stats()["最近有效回复"]=="0 步")
  check(prefs.data[RedPacketRuleConfig.KEY_TEMPLATES]==template)
 }
 test("rejected native queue is visible and is never retried") {
  acceptText=false;runtime.onPacket(packet());Handler.drain()
  check(texts.size==1&&stats()["回复执行状态"]=="文字本地记录或队列未接受，未重试")
 }
 test("latest reply trace cannot be overwritten by older delayed receipt") {
  runtime.onPacket(packet(id="old",rule=rule().copy(replySteps=listOf(step("old",100)))))
  runtime.onPacket(packet(id="new",rule=rule().copy(replySteps=emptyList())))
  Handler.advance(100)
  check(texts.single().second=="old"&&stats()["最近有效回复"]=="0 步"&&stats()["回复执行状态"]!!.contains("0步"))
 }
 test("unavailable text bridge is distinguished from empty steps") {
  val noBridge=PaymentFeedbackRuntime(app,prefs,javaClass.classLoader,{_,_->})
  try {noBridge.onPacket(packet());Handler.drain();check(noBridge.statistics("red_packet")["回复执行状态"]=="文字发送桥不可用，请查看模块初始化日志")}
  finally {noBridge.dispose()}
 }
 // Desktop org.json is deliberately the real published runtime, not a JSONObject toy.
 test("simple sync applies screenshot text to blank private and explicit-empty group") {
   prefs.data[RedPacketSettings.KEY_REPLY_ENABLE]=true; prefs.data[RedPacketSettings.KEY_REPLY_ITEMS]=""
   prefs.data[RedPacketSettings.KEY_REPLY_GROUP_ITEMS]="[]"; prefs.data[RedPacketSettings.KEY_REPLY_TEMPLATES]="旧候选"
   val patch=RedPacketRuleConfig.simpleTextReplyUpdates(prefs.data.toMap(),mapOf(RedPacketSettings.KEY_REPLY_TEXT to "谢谢老板呢！"))
   prefs.data.putAll(patch); val effective=rule()
   check(prefs.data[RedPacketSettings.KEY_REPLY_TEMPLATES]=="谢谢老板呢！"&&effective.replySteps.single().content=="谢谢老板呢！"&&effective.groupReplySteps.single().content=="谢谢老板呢！")
   runtime.onPacket(packet(id="sync-private",rule=effective));runtime.onPacket(packet(id="sync-group",talker="r@chatroom",rule=effective));Handler.drain()
   check(texts.map{it.second}==listOf("谢谢老板呢！","谢谢老板呢！"))
  }
  test("simple sync preserves effective delay/random for both routes") {
   val current=prefs.data.toMap()+mapOf(RedPacketSettings.KEY_REPLY_ENABLE to true,RedPacketSettings.KEY_REPLY_CUSTOM_ENABLE to true,RedPacketSettings.KEY_REPLY_DELAY_VALUE to 3,RedPacketSettings.KEY_REPLY_DELAY_UNIT to 1,RedPacketSettings.KEY_REPLY_RANDOM to true)
   val patch=RedPacketRuleConfig.simpleTextReplyUpdates(current,mapOf(RedPacketSettings.KEY_REPLY_RANDOM to true))
   for(key in listOf(RedPacketSettings.KEY_REPLY_ITEMS,RedPacketSettings.KEY_REPLY_GROUP_ITEMS)){val x=RedPacketRuleConfig.parseReplySteps(patch[key] as String).single();check(x.delayMs==3000L&&x.random)}
  }
  test("off or disabled simple edits never relight nor rewrite steps") {
   val current=prefs.data.toMap()+mapOf(RedPacketSettings.KEY_REPLY_ENABLE to true,RedPacketSettings.KEY_REPLY_ITEMS to "[]")
   check(RedPacketRuleConfig.simpleTextReplyUpdates(current,mapOf(RedPacketSettings.KEY_REPLY_ENABLE to false))==mapOf(RedPacketSettings.KEY_REPLY_ENABLE to false))
   val disabled=current+mapOf(RedPacketSettings.KEY_REPLY_ENABLE to false)
   check(RedPacketRuleConfig.simpleTextReplyUpdates(disabled,mapOf(RedPacketSettings.KEY_REPLY_TEXT to "new"))==mapOf(RedPacketSettings.KEY_REPLY_TEXT to "new"))
  }
  test("unrelated save leaves simple reply lists untouched") {
   val patch=mapOf("hb_notify_title" to "提醒");val current=prefs.data.toMap()+mapOf(RedPacketSettings.KEY_REPLY_ITEMS to "[]")
   check(RedPacketRuleConfig.simpleTextReplyUpdates(current,patch)==patch)
  }
  test("template empty steps remain authoritative after simple text sync") {
   val t="""[{"id":"t","name":"fixture","enabled":true,"replySteps":[],"groupReplySteps":[]}]"""
   prefs.data[RedPacketRuleConfig.KEY_TEMPLATES]=t;prefs.data[RedPacketRuleConfig.KEY_DEFAULT_TEMPLATE_ID]="t"
   prefs.data.putAll(RedPacketRuleConfig.simpleTextReplyUpdates(prefs.data.toMap(),mapOf(RedPacketSettings.KEY_REPLY_ENABLE to true)))
   val effective=RedPacketRuleResolver(RedPacketSettings(javaClass.classLoader,app,prefs)).resolve("chat","sender")
   runtime.onPacket(packet(rule=effective));Handler.drain();check(texts.isEmpty()&&prefs.data[RedPacketRuleConfig.KEY_TEMPLATES]==t)
  }
  test("simple helper rejects empty text and excessive converted delay") {
   val on=prefs.data.toMap()+mapOf(RedPacketSettings.KEY_REPLY_ENABLE to true)
   check(runCatching{RedPacketRuleConfig.simpleTextReplyUpdates(on,mapOf(RedPacketSettings.KEY_REPLY_TEXT to " "))}.isFailure)
   val late=on+mapOf(RedPacketSettings.KEY_REPLY_CUSTOM_ENABLE to true,RedPacketSettings.KEY_REPLY_DELAY_VALUE to 601,RedPacketSettings.KEY_REPLY_DELAY_UNIT to 1)
   check(runCatching{RedPacketRuleConfig.simpleTextReplyUpdates(late,mapOf(RedPacketSettings.KEY_REPLY_RANDOM to true))}.isFailure)
  }
  test("simple reply marker keeps literal vertical bar text intact") {
   val on=prefs.data.toMap()+mapOf(RedPacketSettings.KEY_REPLY_ENABLE to true)
   prefs.data.putAll(RedPacketRuleConfig.simpleTextReplyUpdates(on,mapOf(RedPacketSettings.KEY_REPLY_TEXT to "甲|乙")))
   runtime.onPacket(packet(rule=rule()));Handler.drain();check(texts.single().second=="甲|乙")
  }
  test("reply off simple update is not rewritten as enabled") {
   val p=RedPacketRuleConfig.simpleTextReplyUpdates(prefs.data.toMap()+mapOf(RedPacketSettings.KEY_REPLY_ENABLE to true),mapOf(RedPacketSettings.KEY_REPLY_ENABLE to false))
   check(p[RedPacketSettings.KEY_REPLY_ENABLE]==false&&RedPacketSettings.KEY_REPLY_ITEMS !in p)
  }
  // Android libcore's missing-value numeric defaults differ across versions and are NOT
 // validated by this jar; callers must not generalize these probes into Android parity.
 check(JSONObject("{}").optLong("absent")==0L)
 check(JSONObject("{}").optString("absent")=="")
 println("PASS $n actual feedback/rule/settings scenarios with real org.json and synthetic Android services; NOT Android JSONObject parity or host/device/financial verification")
}
