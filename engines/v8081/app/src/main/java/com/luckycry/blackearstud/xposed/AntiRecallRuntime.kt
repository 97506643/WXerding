package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import com.luckycry.blackearstud.core.RecallNoticeRules
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Official WeChat8.0.80/3220 ABI, statically checked against its APK.
 * Only live remote recall of an already-present incoming message is preserved.
 * It neither rewrites storage methods nor inserts synthetic system messages.
 */
internal class AntiRecallRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val onRecall: (Any, String) -> Unit,
    private val report: (String, Throwable?) -> Unit
) {
    private val failureReported = AtomicBoolean(false)

    fun install(loader: ClassLoader) {
        val messageClass = loader.loadClass("com.tencent.mm.storage.i9")
        val baseClass = loader.loadClass("tm.d8")
        val payloadClass = loader.loadClass("com.tencent.mm.modelbase.p0")
        val owner = loader.loadClass("o61.u")
        val serviceType = loader.loadClass("gt3.c4")
        val serviceImplementation = loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2")
        val storageClass = loader.loadClass("com.tencent.mm.storage.j9")
        val locator = loader.loadClass("jr0.i1").getDeclaredMethod("v", Class::class.java)
        check(Modifier.isStatic(locator.modifiers) && locator.returnType.name == "or0.a")
        val getStorage = serviceImplementation.getDeclaredMethod("hk")
        check(getStorage.returnType == storageClass)
        val lookup = storageClass.getDeclaredMethod("S3", String::class.java, Long::class.javaPrimitiveType)
        check(lookup.returnType == messageClass)
        val history = payloadClass.getDeclaredField("b").apply { isAccessible = true }
        check(history.type == Boolean::class.javaPrimitiveType)
        val body = baseClass.getDeclaredField("field_content").apply { isAccessible = true }
        check(body.type == String::class.java)
        val access = ChatMessageAccess(loader)
        val target = owner.getDeclaredMethod("d", String::class.java, Long::class.javaPrimitiveType,
            payloadClass, String::class.java, String::class.java, String::class.java)
        check(target.returnType == Void.TYPE && !Modifier.isStatic(target.modifiers))
        target.isAccessible = true
        locator.isAccessible = true
        getStorage.isAccessible = true
        lookup.isAccessible = true

        api.hook(target).setId("blackearstud.chat.antirecall.live").intercept { chain ->
            if (runCatching { prefs?.getBoolean("anti_recall_enabled", false) == true }.getOrDefault(false).not()) {
                return@intercept chain.proceed()
            }
            RuntimeDiagnostics.hit("recall.checked")
            val args = chain.args
            var preserved = false
            try {
                val talker = args.getOrNull(0) as? String
                val serverId = (args.getOrNull(1) as? Number)?.toLong() ?: 0L
                val payload = args.getOrNull(2)
                val replacement = args.getOrNull(3) as? String
                if (!talker.isNullOrBlank() && serverId > 0L && payload != null
                    && payloadClass.isInstance(payload) && !history.getBoolean(payload)) {
                    val service = locator.invoke(null, serviceType)
                    if (service != null && serviceImplementation.isInstance(service)) {
                        val storage = getStorage.invoke(service)
                        val original = lookup.invoke(storage, talker, serverId)
                        if (original != null && messageClass.isInstance(original)) {
                            val snapshot = access.snapshot(original)
                            if (snapshot != null && RecallNoticeRules.canPreserve(talker, serverId,
                                    snapshot.localId, snapshot.serverId, snapshot.talker,
                                    snapshot.direction, snapshot.type, body.get(original) as? String,
                                    false, replacement)) {
                                // Record first. If the caller cannot record, do not silently
                                // suppress native processing without a retained marker.
                                onRecall(original, RecallNoticeRules.actor(replacement))
                                RuntimeDiagnostics.hit("recall.preserved")
                                preserved = true
                            }
                        }
                    }
                }
            } catch (error: Exception) {
                if (failureReported.compareAndSet(false, true)) {
                    runCatching { report("antirecall.inspect_failed: native recall left unchanged", error) }
                }
            }
            if (preserved) null else chain.proceed()
        }
        report("antirecall.live_installed: 8.0.80/3220, incoming local messages only", null)
    }
}
