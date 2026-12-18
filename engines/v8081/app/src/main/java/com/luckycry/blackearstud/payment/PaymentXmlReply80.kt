/*
 * Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * BlackEarStud: fixed80 type5 webpage / type3 external-link music cards, no module thumbnail fetch,
 * no attachment paths, no text-type49 fallback, and unknown-outcome no-replay contract.
 */
package com.luckycry.blackearstud.payment

import android.app.Application
import android.util.Pair
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/** Caller owns opt-in settings and sequencing; this helper never installs hooks or retries. */
internal class PaymentXmlReply80(
    @Suppress("unused") app: Application,
    private val loader: ClassLoader,
    private val report: (String,Throwable?)->Unit
) {
    private val services=PaymentServices80(loader)
    private val main=android.os.Handler(android.os.Looper.getMainLooper())
    private val warned=ConcurrentHashMap.newKeySet<String>()
    private val api by lazy { Api() }
    fun supports():Boolean=runCatching{api;true}.getOrDefault(false)

    /** A canonical webpage/music card is parsed then submitted through native AppMsgLogic once.
     * The host may use modern music tasks and ordinary networking. No playback/delivery guarantee.
     */
    fun submit(talker:String,xml:String,expectedAccount:String,isCurrent:()->Boolean):PaymentMediaReply80.Outcome {
        if(talker.isBlank()||talker.length>256||talker.any{it.isWhitespace()||it.isISOControl()}||
            !current(expectedAccount,isCurrent))return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        val card=PaymentXmlCardPolicy.parse(xml)?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        val bridge=try{api}catch(error:Throwable){failure("abi",error);return PaymentMediaReply80.Outcome.NOT_SUBMITTED}
        val model:Any
        val metadata:Any
        try {
            if(!current(expectedAccount,isCurrent))return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val parsed=bridge.parse.invoke(null,card.xml)?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(!bridge.model.isInstance(parsed)||!current(expectedAccount,isCurrent))return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            // oz0.r.v caches parsed models. Native caller clones via r.i before O mutates fields.
            model=bridge.clone.invoke(null,parsed)?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(model===parsed||!bridge.model.isInstance(model)||!current(expectedAccount,isCurrent))return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(bridge.type.getInt(model)!=card.type || bridge.url.get(model)!=card.url ||
                (bridge.lowUrl.get(model) as? String).orEmpty()!=card.lowUrl ||
                (bridge.dataUrl.get(model) as? String).orEmpty()!=card.dataUrl ||
                (bridge.lowDataUrl.get(model) as? String).orEmpty()!=card.lowDataUrl ||
                (bridge.appId.get(model) as? String).orEmpty()!=card.appId ||
                !(bridge.attachment.get(model) as? String).isNullOrEmpty() || bridge.totalLength.getLong(model)!=0L)
                return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(!current(expectedAccount,isCurrent))return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            metadata=bridge.metadata.newInstance(0L,talker)
        }catch(error:Throwable){failure("prepare",error);return PaymentMediaReply80.Outcome.NOT_SUBMITTED}
        if(!current(expectedAccount,isCurrent))return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        val posted=main.post {
            if(!current(expectedAccount,isCurrent))return@post
            try {
                // Exact N->O wrapper; native send only on main, parsing stayed on IO.
                bridge.send.invoke(null,model,card.appId,(bridge.source.get(model) as? String).orEmpty(),talker,
                    "",null,"BlackEarStud_xml_${System.nanoTime()}","","",metadata,false,"")
            }catch(error:Throwable){failure("outcome_unknown",error)}
        }
        // Posting is not acceptance or delivery. No automatic retry or continuation.
        return if(posted)PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN else PaymentMediaReply80.Outcome.NOT_SUBMITTED
    }
    private fun current(account:String,check:()->Boolean)=account.isNotBlank()&&check()&&services.account()==account
    private inner class Api {
        val model=loader.loadClass("oz0.r")
        val parse=model.getDeclaredMethod("v",String::class.java).apply {
            check(Modifier.isStatic(modifiers)&&returnType==model)
        }
        val clone=model.getDeclaredMethod("i",model).apply {
            check(Modifier.isStatic(modifiers)&&returnType==model)
        }
        val type=model.getDeclaredField("i").apply{check(type==Int::class.javaPrimitiveType);isAccessible=true}
        val url=model.getDeclaredField("k").apply{check(type==String::class.java);isAccessible=true}
        val lowUrl=model.getDeclaredField("l").apply{check(type==String::class.java);isAccessible=true}
        val dataUrl=model.getDeclaredField("W").apply{check(type==String::class.java);isAccessible=true}
        val lowDataUrl=model.getDeclaredField("X").apply{check(type==String::class.java);isAccessible=true}
        val appId=model.getDeclaredField("d").apply{check(type==String::class.java);isAccessible=true}
        val source=model.getDeclaredField("I").apply{check(type==String::class.java);isAccessible=true}
        val attachment=model.getDeclaredField("q").apply{check(type==String::class.java);isAccessible=true}
        val totalLength=model.getDeclaredField("m").apply{check(type==Long::class.javaPrimitiveType);isAccessible=true}
        private val metadataType=loader.loadClass("com.tencent.mm.plugin.msg.MsgIdTalker")
        val metadata=metadataType.getDeclaredConstructor(Long::class.javaPrimitiveType,String::class.java)
        val send=loader.loadClass("com.tencent.mm.pluginsdk.model.app.k0").getDeclaredMethod("Q",model,
            String::class.java,String::class.java,String::class.java,String::class.java,ByteArray::class.java,
            String::class.java,String::class.java,String::class.java,metadataType,Boolean::class.javaPrimitiveType,
            String::class.java).apply { check(Modifier.isStatic(modifiers)&&returnType==Pair::class.java) }
    }
    private fun failure(stage:String,error:Throwable){if(warned.add(stage))runCatching {
        report("payment_xml.$stage",IllegalStateException(error.javaClass.simpleName))
    }}
}
