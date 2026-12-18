/*
 * Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * BlackEarStud: individually verified official80 entries, owned imports and unknown-outcome semantics.
 */
package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/** Does not install hooks or import files. The caller owns opt-in settings, epoch checks and task dedupe. */
internal class PaymentMediaReply80(
    private val app: Application,
    private val loader: ClassLoader,
    private val report: (String, Throwable?) -> Unit,
    private val imageObserver: PaymentImageResultObserver80? = null,
    private val voiceObserver: PaymentVoiceResultObserver80? = null
) {
    /** ACCEPTED is a reliable local acceptance only, never delivery. Current high-level bridges return UNKNOWN. */
    enum class Outcome { ACCEPTED, SUBMITTED_UNKNOWN, NOT_SUBMITTED }

    private val services = PaymentServices80(loader)
    private val main=android.os.Handler(android.os.Looper.getMainLooper())
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val id = Regex("[^\\s\\p{Cntrl}]{1,256}")
    private val md5 = Regex("[0-9a-fA-F]{32}")
    private val fileApi by lazy { FileApi() }
    private val imageApi by lazy { ImageApi() }
    private val emojiApi by lazy { EmojiApi() }
    private val voiceApi by lazy { PaymentVoiceReply80(app,loader,report,voiceObserver) }
    private val videoApi by lazy { PaymentVideoReply80(app,loader,report) }
    private val xmlApi by lazy { PaymentXmlReply80(app,loader,report) }
    private val favoriteApi by lazy { PaymentFavoriteReply80(app,loader,report) }

    fun supports(mode: Int): Boolean = when (mode) {
        3 -> runCatching { imageApi; true }.getOrDefault(false)
        4 -> runCatching { voiceApi; true }.getOrDefault(false)
        5 -> runCatching { videoApi; true }.getOrDefault(false)
        8 -> xmlApi.supports()
        9 -> runCatching { favoriteApi; true }.getOrDefault(false)
        6 -> runCatching { emojiApi; true }.getOrDefault(false)
        7 -> runCatching { fileApi; true }.getOrDefault(false)
        else -> false
    }

    /** Single selected route only; no fallback or retry after any outbound host invocation. */
    fun submit(talker: String, sender: String, mode: Int, content: String, expectedAccount: String, isCurrent: ()->Boolean = { true }): Outcome {
        if (!id.matches(talker) || (sender.isNotEmpty() && !id.matches(sender)) ||
            expectedAccount.isBlank() || !sameAccount(expectedAccount,isCurrent)) return Outcome.NOT_SUBMITTED
        return try {
            when (mode) {
                3 -> submitImage(talker, content, expectedAccount,isCurrent)
                4 -> voiceApi.submit(talker,content,expectedAccount,isCurrent)
                5 -> videoApi.submit(talker,content,expectedAccount,isCurrent)
                8 -> xmlApi.submit(talker,content,expectedAccount,isCurrent)
                9 -> favoriteApi.submit(talker,content,expectedAccount,isCurrent)
                6 -> submitEmoji(talker, content, expectedAccount,isCurrent)
                7 -> submitFile(talker, content, expectedAccount,isCurrent)
                else -> { failure("unsupported_mode_$mode", null); Outcome.NOT_SUBMITTED }
            }
        } catch (error: Throwable) {
            // This catch covers preparation only. Every irreversible entry has its own unknown catch.
            failure("prepare_$mode", error)
            Outcome.NOT_SUBMITTED
        }
    }

    private fun sameAccount(expected: String, isCurrent:()->Boolean): Boolean = expected.isNotBlank() && isCurrent() && services.account() == expected

    private fun submitFile(talker: String, content: String, account: String, isCurrent:()->Boolean): Outcome {
        val file = PaymentOwnedMediaFile.resolve(app.filesDir, content) ?: return Outcome.NOT_SUBMITTED
        val api = fileApi
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val objectValue = api.fileConstructor.newInstance(file.absolutePath)
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val message = api.messageConstructor.newInstance(objectValue)
        api.title.set(message, file.name.take(512))
        api.description.set(message, "")
        // Constructors above only store WX object fields. The next entry can insert/send a native message.
        if (!sameAccount(account,isCurrent) || PaymentOwnedMediaFile.resolve(app.filesDir, content) != file) return Outcome.NOT_SUBMITTED
        val bytes=file.length();val stamp=file.lastModified()
        val posted=main.post {
            if(!sameAccount(account,isCurrent)||!preparedFileCurrent(file,bytes,stamp))return@post
            try {
                // J ignores queue acceptance. Native entry only, not hash/IO, runs on main.
                api.send.invoke(null,message,"wx4310bbd51be7d979","WeChat",talker,2,
                    "BlackEarStud_reply_"+System.nanoTime())
            }catch(error:Throwable){failure("file_outcome_unknown",error)}
        }
        return if(posted)Outcome.SUBMITTED_UNKNOWN else Outcome.NOT_SUBMITTED
    }

    private fun submitImage(talker: String, content: String, account: String, isCurrent:()->Boolean): Outcome {
        val file = PaymentOwnedMediaFile.resolve(app.filesDir, content) ?: return Outcome.NOT_SUBMITTED
        if (!validImage(file)) return Outcome.NOT_SUBMITTED
        val api = imageApi
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val manager = api.getter.invoke(null) ?: return Outcome.NOT_SUBMITTED
        if (!api.type.isInstance(manager)) return Outcome.NOT_SUBMITTED
        if (!sameAccount(account,isCurrent) || PaymentOwnedMediaFile.resolve(app.filesDir, content) != file) return Outcome.NOT_SUBMITTED
        val bytes=file.length();val stamp=file.lastModified()
        val posted=main.post {
            if(!sameAccount(account,isCurrent)||!preparedFileCurrent(file,bytes,stamp))return@post
            try {
                // Exact a7.A0 branch; void does not prove enqueue, no second route.
                api.send.invoke(manager,app,talker,file.absolutePath,1,"","","",null,null)
            }catch(error:Throwable){failure("image_outcome_unknown",error)}
        }
        return if(posted)Outcome.SUBMITTED_UNKNOWN else Outcome.NOT_SUBMITTED
    }

    /** Only mode3 has a verified identity-bearing final pipeline observer. Preparation stays off main.
     * Existing synchronous routes remain conservative; this never retries or changes sender APIs.
     */
    fun submitImageObserved(talker:String,sender:String,content:String,account:String,
                            isCurrent:()->Boolean,complete:(Outcome)->Unit) {
        val once=java.util.concurrent.atomic.AtomicBoolean()
        fun done(value:Outcome) { if(once.compareAndSet(false,true))runCatching { complete(value) } }
        if(android.os.Looper.myLooper()===android.os.Looper.getMainLooper() ||
            !id.matches(talker)||(sender.isNotEmpty()&&!id.matches(sender)) ||
            !sameAccount(account,isCurrent)) { done(Outcome.NOT_SUBMITTED);return }
        try {
            val file=PaymentOwnedMediaFile.resolve(app.filesDir,content)
            if(file==null||!validImage(file)) { done(Outcome.NOT_SUBMITTED);return }
            val api=imageApi
            val manager=api.getter.invoke(null)
            if(manager==null||!api.type.isInstance(manager)||!sameAccount(account,isCurrent)||
                PaymentOwnedMediaFile.resolve(app.filesDir,content)!=file) { done(Outcome.NOT_SUBMITTED);return }
            val bytes=file.length();val stamp=file.lastModified()
            val posted=main.post {
                if(!sameAccount(account,isCurrent)||!preparedFileCurrent(file,bytes,stamp)) {
                    done(Outcome.NOT_SUBMITTED);return@post
                }
                val send={ api.send.invoke(manager,app,talker,file.absolutePath,1,"","","",null,null);Unit }
                try {
                    val observer=imageObserver
                    if(observer==null) {
                        send();done(Outcome.SUBMITTED_UNKNOWN)
                    } else observer.observe(account,talker,file.absolutePath,isCurrent,::done,send)
                } catch(error:Throwable) {
                    // May have crossed the irreversible native entry: never retry or report not-submitted.
                    failure("image_observed_outcome_unknown",error);done(Outcome.SUBMITTED_UNKNOWN)
                }
            }
            if(!posted)done(Outcome.NOT_SUBMITTED)
        } catch(error:Throwable) {
            failure("image_observed_prepare",error);done(Outcome.NOT_SUBMITTED)
        }
    }

    fun submitVoiceObserved(talker:String,sender:String,content:String,account:String,
                            isCurrent:()->Boolean,complete:(Outcome)->Unit) {
        val once=java.util.concurrent.atomic.AtomicBoolean()
        fun done(value:Outcome) { if(once.compareAndSet(false,true))runCatching{complete(value)} }
        if(!id.matches(talker)||(sender.isNotEmpty()&&!id.matches(sender))||!sameAccount(account,isCurrent)) {
            done(Outcome.NOT_SUBMITTED);return
        }
        try { voiceApi.submitObserved(talker,content,account,isCurrent,::done) }
        catch(error:Throwable) { failure("voice_observed_outcome_unknown",error);done(Outcome.SUBMITTED_UNKNOWN) }
    }

    private fun submitEmoji(talker: String, content: String, account: String, isCurrent:()->Boolean): Outcome {
        // Existing native cache only. This mode never imports an arbitrary image or resolves a remote URL.
        if (!md5.matches(content)) return Outcome.NOT_SUBMITTED
        val hash = content.lowercase(java.util.Locale.ROOT)
        val api = emojiApi
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val storage = api.storageGetter.invoke(null) ?: return Outcome.NOT_SUBMITTED
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val store = api.infoStore.invoke(storage) ?: return Outcome.NOT_SUBMITTED
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val info = api.byMd5.invoke(store, hash) ?: return Outcome.NOT_SUBMITTED
        if (!api.infoType.isInstance(info) || !sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        if (!hash.equals(api.infoMd5.invoke(info) as? String, true)) return Outcome.NOT_SUBMITTED
        val type = api.infoKind.getInt(info)
        val catalog = api.infoCatalog.getInt(info)
        // W may select a random alternate for packaged static catalogs. Only ordinary cached static/GIF items.
        if (type !in 1..2 || catalog !in setOf(0, 65)) return Outcome.NOT_SUBMITTED
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val path = api.infoPath.invoke(info) as? String ?: return Outcome.NOT_SUBMITTED
        // Check the path returned by this account's native EmojiInfo, never a caller-supplied path.
        if (!sameAccount(account,isCurrent) || path.isBlank()) return Outcome.NOT_SUBMITTED
        if (api.exists.invoke(null, path) != true) return Outcome.NOT_SUBMITTED
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val size = api.size.invoke(null, path) as? Long ?: return Outcome.NOT_SUBMITTED
        if (size !in 1L..PaymentOwnedMediaFile.MAX_BYTES || !sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val service = api.serviceGetter.invoke(null, api.serviceType) ?: return Outcome.NOT_SUBMITTED
        if (!api.serviceType.isInstance(service) || !sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val manager = api.managerGetter.invoke(service) ?: return Outcome.NOT_SUBMITTED
        if (!api.managerType.isInstance(manager) || !sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val metadata = api.messageMetadata.newInstance(0L, null)
        if (!sameAccount(account,isCurrent)) return Outcome.NOT_SUBMITTED
        val posted=main.post {
            if(!sameAccount(account,isCurrent))return@post
            try {
                // W true can include void fallback/event branches. No delivery inference.
                api.send.invoke(manager,app,talker,hash,metadata,0)
            }catch(error:Throwable){failure("emoji_outcome_unknown",error)}
        }
        return if(posted)Outcome.SUBMITTED_UNKNOWN else Outcome.NOT_SUBMITTED
    }

    private fun preparedFileCurrent(file:File,bytes:Long,stamp:Long):Boolean=runCatching {
        file.isFile&&file.length()==bytes&&file.lastModified()==stamp&&file.canonicalFile==file
    }.getOrDefault(false)

    private fun validImage(file: File): Boolean {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return options.outWidth > 0 && options.outHeight > 0 &&
            options.outWidth.toLong() * options.outHeight.toLong() <= 100_000_000L &&
            options.outMimeType in setOf("image/jpeg", "image/png", "image/webp", "image/gif")
    }

    private inner class FileApi {
        val fileType = loader.loadClass("com.tencent.mm.opensdk.modelmsg.WXFileObject")
        private val messageType = loader.loadClass("com.tencent.mm.opensdk.modelmsg.WXMediaMessage")
        private val mediaType = loader.loadClass("com.tencent.mm.opensdk.modelmsg.WXMediaMessage\$IMediaObject")
        val fileConstructor = fileType.getDeclaredConstructor(String::class.java)
        val messageConstructor = messageType.getDeclaredConstructor(mediaType)
        val title = messageType.getDeclaredField("title").apply { check(type == String::class.java) }
        val description = messageType.getDeclaredField("description").apply { check(type == String::class.java) }
        val send = loader.loadClass("com.tencent.mm.pluginsdk.model.app.k0").getDeclaredMethod("H", messageType,
            String::class.java, String::class.java, String::class.java, Int::class.javaPrimitiveType, String::class.java)
            .apply { check(Modifier.isStatic(modifiers) && returnType == Int::class.javaPrimitiveType) }
        init { check(mediaType.isAssignableFrom(fileType)) }
    }

    private inner class ImageApi {
        val type = loader.loadClass("iy5.c5")
        val getter = loader.loadClass("et3.w1").getDeclaredMethod("a").apply {
            check(Modifier.isStatic(modifiers) && returnType.name == "et3.c1")
        }
        val send = type.getDeclaredMethod("Zj", Context::class.java, String::class.java, String::class.java,
            Int::class.javaPrimitiveType, String::class.java, String::class.java, String::class.java,
            loader.loadClass("o61.l7"), loader.loadClass("et3.a1")).apply {
                check(!Modifier.isStatic(modifiers) && returnType == Void.TYPE)
            }
    }

    private inner class EmojiApi {
        val serviceType = loader.loadClass("com.tencent.mm.feature.emoji.b0")
        val managerType = loader.loadClass("db2.h")
        val infoType = loader.loadClass("com.tencent.mm.storage.emotion.EmojiInfo")
        private val storageType = loader.loadClass("com.tencent.mm.storage.o5")
        val storageGetter = storageType.getDeclaredMethod("f").apply { check(Modifier.isStatic(modifiers) && returnType == storageType) }
        val infoStore = storageType.getDeclaredMethod("c").apply { check(returnType.name == "um5.l") }
        val byMd5 = loader.loadClass("um5.l").getDeclaredMethod("d3", String::class.java).apply { check(returnType == infoType) }
        val infoMd5 = infoType.getDeclaredMethod("getMd5").apply { check(returnType == String::class.java) }
        val infoPath = infoType.getDeclaredMethod("c1").apply { check(returnType == String::class.java) }
        val infoKind = loader.loadClass("tm.w2").getDeclaredField("field_type").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val infoCatalog = loader.loadClass("tm.w2").getDeclaredField("field_catalog").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val exists = loader.loadClass("com.tencent.mm.vfs.d7").getDeclaredMethod("j", String::class.java).apply {
            check(Modifier.isStatic(modifiers) && returnType == Boolean::class.javaPrimitiveType)
        }
        val size = loader.loadClass("com.tencent.mm.vfs.d7").getDeclaredMethod("k", String::class.java).apply {
            check(Modifier.isStatic(modifiers) && returnType == Long::class.javaPrimitiveType)
        }
        val serviceGetter = loader.loadClass("dn5.n0").getDeclaredMethod("c", Class::class.java).apply { check(Modifier.isStatic(modifiers)) }
        val managerGetter = serviceType.getDeclaredMethod("Zj").apply { check(returnType == managerType) }
        private val metadataType = loader.loadClass("com.tencent.mm.plugin.msg.MsgIdTalker")
        val messageMetadata = metadataType.getDeclaredConstructor(Long::class.javaPrimitiveType, String::class.java)
        val send = managerType.getDeclaredMethod("X", Context::class.java, String::class.java, String::class.java,
            metadataType, Int::class.javaPrimitiveType).apply {
                check(!Modifier.isStatic(modifiers) && returnType == Boolean::class.javaPrimitiveType)
            }
    }

    private fun failure(stage: String, error: Throwable?) {
        if (warned.add(stage)) runCatching {
            val actual = (error as? InvocationTargetException)?.targetException ?: error
            report("payment_media.$stage", actual?.let { IllegalStateException(it.javaClass.simpleName) })
        }
    }
}
