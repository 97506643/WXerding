/* Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * Exact80 voice create/path/finish/upload inspected statically; limited AMR-NB input.
 */
package com.luckycry.blackearstud.payment

import android.app.Application
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Modifier
import java.security.MessageDigest

/** Invoke on caller's bounded IO worker only. Native voiceinfo creation is a side effect;
 * all outcomes from that point are UNKNOWN, never automatically retried or counted as delivered.
 */
internal class PaymentVoiceReply80(
    private val app: Application,
    loader: ClassLoader,
    private val report: (String,Throwable?)->Unit,
    private val observer: PaymentVoiceResultObserver80? = null
) {
    private val services = PaymentServices80(loader)
    private val main = android.os.Handler(Looper.getMainLooper())
    private val start = loader.loadClass("j91.e1").getDeclaredMethod("h",String::class.java,String::class.java)
    private val finish = loader.loadClass("j91.e1").getDeclaredMethod("u",String::class.java,
        Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,
        loader.loadClass("com.tencent.mm.storage.i9"),String::class.java)
    private val pathType = loader.loadClass("fw.p0")
    private val serviceType = loader.loadClass("gw.h1")
    private val serviceGetter = loader.loadClass("dn5.n0").getDeclaredMethod("c",Class::class.java)
    private val resourceType = loader.loadClass("i06.x")
    private val resourceKey = resourceType.getDeclaredField("j")
    private val fullPath = pathType.getDeclaredMethod("Yj",resourceType,String::class.java,Boolean::class.javaPrimitiveType)
    private val rootPath = loader.loadClass("com.tencent.mm.vfs.x7").getDeclaredMethod("b",String::class.java)
    private val upload = loader.loadClass("j91.o").getDeclaredConstructor(String::class.java,Int::class.javaPrimitiveType)
    init {
        check(Modifier.isStatic(start.modifiers) && start.returnType == String::class.java)
        check(Modifier.isStatic(finish.modifiers) && finish.returnType == Boolean::class.javaPrimitiveType)
        check(Modifier.isStatic(rootPath.modifiers) && rootPath.returnType == String::class.java)
        check(Modifier.isStatic(serviceGetter.modifiers) && fullPath.returnType == String::class.java)
        check(Modifier.isStatic(resourceKey.modifiers) && resourceKey.type == resourceType)
    }
    fun submit(talker:String,content:String,expectedAccount:String,isCurrent:()->Boolean):PaymentMediaReply80.Outcome =
        submitInternal(talker,content,expectedAccount,isCurrent,null,{})

    /** Shared single-send preparation; only this explicit async route enables result observation. */
    fun submitObserved(talker:String,content:String,expectedAccount:String,isCurrent:()->Boolean,
                       complete:(PaymentMediaReply80.Outcome)->Unit) {
        val once=java.util.concurrent.atomic.AtomicBoolean()
        fun done(value:PaymentMediaReply80.Outcome) { if(once.compareAndSet(false,true))runCatching{complete(value)} }
        var queued=false
        val result=submitInternal(talker,content,expectedAccount,isCurrent,::done,{queued=true})
        if(!queued)done(result)
    }
    private fun submitInternal(talker:String,content:String,expectedAccount:String,isCurrent:()->Boolean,
                               complete:((PaymentMediaReply80.Outcome)->Unit)?,queued:()->Unit):PaymentMediaReply80.Outcome {
        val watch=if(complete!=null)observer else null
        fun valid() = expectedAccount.isNotBlank() && isCurrent() && services.account() == expectedAccount
        if (Looper.myLooper() === Looper.getMainLooper() || !valid() || talker.isBlank() ||
            talker.length>256 || talker.any{it.isWhitespace()||it.isISOControl()}) return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        var started = false
        try {
            val source = PaymentOwnedMediaFile.resolve(app.filesDir,content) ?: return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if (source.length() !in 7L..PaymentAmrNb.MAX_BYTES.toLong()) return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val bytes = source.inputStream().use { input ->
                val output=java.io.ByteArrayOutputStream()
                val buffer=ByteArray(8192)
                while(true) {
                    val size=input.read(buffer)
                    if(size<0)break
                    check(size>0 && output.size()+size<=PaymentAmrNb.MAX_BYTES)
                    output.write(buffer,0,size)
                }
                output.toByteArray()
            }
            val duration = PaymentAmrNb.durationMillis(bytes) ?: return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            // Bind copied bytes to the immutable imported name, not just an earlier path check.
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
            if (source.name.substringBefore('.') != hash || !valid()) return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val service=serviceGetter.invoke(null,serviceType) ?: return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(!pathType.isInstance(service) || !valid())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val key=resourceKey.get(null) ?: return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val rootBefore=rootPath.invoke(null,"voice2") as? String ?: return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(!File(rootBefore).isAbsolute || !valid())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            // startRecord inserts native voiceinfo; mark before invocation because an exception is not rollback.
            started=true
            val created=if(watch!=null)watch.captureStart(expectedAccount,talker,isCurrent) {
                start.invoke(null,talker,"amr_") as? String
            } else PaymentVoiceResultObserver80.Start(start.invoke(null,talker,"amr_") as? String,null)
            val name=created.name ?: return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            if(!name.matches(Regex("amr_[A-Za-z0-9_-]{1,120}")) || !valid())return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            val path=fullPath.invoke(service,key,name,true) as? String ?: return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            if(!valid() || rootPath.invoke(null,"voice2") != rootBefore)return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            val target=target(rootBefore,path,name) ?: return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            if(!valid() || !target.createNewFile())return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            // Only newly generated native target, never truncate/overwrite an existing voice file.
            if(target.canonicalFile != target.absoluteFile || !valid())return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            FileOutputStream(target).use { output ->
                if(!valid())return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
                output.write(bytes);output.flush();output.fd.sync()
            }
            if(!valid() || target.length()!=bytes.size.toLong() || target.canonicalFile!=target.absoluteFile)
                return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            // Native e1.s's verified copy-call defaults: scene=1, no quoted message, native default msgsource.
            var finished=false
            val finishOnce={ finished=finish.invoke(null,name,duration,1,null,null)==true;finished }
            val ticket=created.ticket
            val ready=if(watch!=null&&ticket!=null)watch.captureFinish(ticket,duration,finishOnce)
                else { finishOnce();null }
            // captureFinish always executes the original closure, even if its ticket expired.
            // A missing Ready is NOT permission to run finish again.
            if(!finished || !valid())return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
            // j91.o creates b4/n3; keep construction + single upload on main, file I/O above off main.
            val posted=main.post {
                if(!valid()) { complete?.invoke(PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN);return@post }
                try {
                    val request=upload.newInstance(name,0)
                    if(!valid()) { complete?.invoke(PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN);return@post }
                    if(watch!=null&&ready!=null&&complete!=null) {
                        watch.observe(ready,request,complete) { services.send(request) }
                    } else {
                        services.send(request)
                        complete?.invoke(PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN)
                    }
                } catch(error:Throwable) {
                    runCatching{report("payment_voice.upload_outcome_unknown",IllegalStateException(error.javaClass.simpleName))}
                    complete?.invoke(PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN)
                }
            }
            if(posted)queued()
            return PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN
        } catch(error:Throwable) {
            runCatching{report("payment_voice.${if(started) "outcome_unknown" else "prepare_rejected"}",IllegalStateException(error.javaClass.simpleName))}
            return if(started)PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN else PaymentMediaReply80.Outcome.NOT_SUBMITTED
        }
    }
    /** Exact h1.d layout: voice2/MD5(name)[0:2]/[2:4]/msg_name.amr. */
    private fun target(rootPath:String,path:String,name:String):File? = runCatching {
        val rawRoot=File(rootPath).absoluteFile
        val root=rawRoot.canonicalFile
        if(!root.isDirectory)return null
        val hash=MessageDigest.getInstance("MD5").digest(name.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
        val first=File(root,hash.take(2));val second=File(first,hash.substring(2,4))
        if(!first.isDirectory || !second.isDirectory || first.canonicalFile!=first || second.canonicalFile!=second)return null
        val expected=File(second,"msg_$name.amr")
        val rawExpected=File(File(File(rawRoot,hash.take(2)),hash.substring(2,4)),expected.name)
        if(path!=rawExpected.absolutePath || File(path).canonicalFile!=expected || expected.exists())return null
        expected
    }.getOrNull()
}
