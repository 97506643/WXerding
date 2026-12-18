/* Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * BlackEarStud: exact80 accessors, bounded dedup, cancellable account-bound tasks.
 */
package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicLong

internal class PaymentGiftRuntime(
    private val api: XposedInterface,
    private val app: Application,
    private val prefs: SharedPreferences,
    private val report: (String, Throwable?) -> Unit,
    private val onResult: (GiftResult) -> Unit = {}
) {
    /** submitted is not a business acknowledgement: success remains null without one. */
    data class GiftResult(val orderId: String, val submitted: Boolean, val success: Boolean?, val error: String,
                          val account: String = "")
    private val generation = AtomicLong()
    private val journal = PaymentAttemptJournal(app.getSharedPreferences(PaymentAttemptJournal.PREFS_NAME,0),"gift")
    private var worker: Handler? = null
    private var thread: HandlerThread? = null
    private var bridge: PaymentMessageBridge80? = null
    private var services: PaymentServices80? = null
    private val history = LinkedHashMap<String, Long>()
    @Volatile private var installed = false
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in setOf(GiftSettings.KEY_ENABLE,GiftSettings.KEY_DELAY_VALUE,GiftSettings.KEY_DELAY_UNIT)) {
            generation.incrementAndGet(); worker?.removeCallbacksAndMessages(null)
        }
    }
    fun isReady(): Boolean = installed
    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        try {
            val settings = GiftSettings(loader, app, prefs)
            services = PaymentServices80(loader)
            val serviceType = loader.loadClass("w20.k1")
            val msgType = loader.loadClass("com.tencent.mm.storage.f9")
            val taskType = loader.loadClass("w20.j1")
            val ctor = taskType.getDeclaredConstructor(serviceType, msgType)
            val run = taskType.getDeclaredMethod("run")
            check(run.returnType == Void.TYPE)
            // Marker 'calling getService(...)' selects this exact static method in official80.
            val getter = loader.loadClass("fi5.n0").getDeclaredMethod("c", Class::class.java)
            check(Modifier.isStatic(getter.modifiers))
            thread = HandlerThread("BlackEarStud-Gifts").also { it.start() }
            worker = Handler(thread!!.looper)
            bridge = PaymentMessageBridge80(api, report).also { source ->
                source.install(loader,"gift") message@ { message ->
                    if (message.outgoing || !settings.isEnabled()) return@message
                    val order = RedPacketParser.getXmlParamByTag(message.content,"orderid").orEmpty().trim()
                    if (order.isEmpty() || order.length > 128 || order.any { it.isISOControl() || it.isWhitespace() }) return@message
                    val account = services?.account().orEmpty()
                    if (account.isBlank() || message.account != account) return@message
                    val epoch = generation.get()
                    worker?.post {
                        val key = "$account:$order"
                        val now = android.os.SystemClock.elapsedRealtime()
                        history.entries.removeAll { now-it.value > 86_400_000L }
                        if (history.containsKey(key) || history.size >= 1024) return@post
                        history[key] = now
                        val delay = settings.getDelayMillis()
                        if (delay !in 0L..86_400_000L) return@post
                        worker?.postDelayed({
                            if (!installed || epoch != generation.get() || !settings.isEnabled() || services?.account() != account) return@postDelayed
                            try {
                                val service = getter.invoke(null, serviceType)
                                check(serviceType.isInstance(service))
                                val task = ctor.newInstance(service,message.host)
                                if (!journal.reserve(account,order)) {
                                    onResult(GiftResult(order,false,null,"已保留过任务或持久去重不可用，不自动重放",account))
                                    return@postDelayed
                                }
                                // Reservation and service lookup may block: final account/config check.
                                if (!installed || epoch != generation.get() || !settings.isEnabled() ||
                                    services?.account() != account) return@postDelayed
                                // Exactly one invocation; unknown outcome must never be retried.
                                run.invoke(task)
                                // Actual80 task is getpresentorder/status work. Hchat's run=true
                                // is not proof of delivery, so do NOT increment gift_success_count.
                                if (settings.getBoolean(GiftSettings.KEY_LOG_ENABLE,false)) report("gift.status_task_submitted_outcome_unconfirmed",null)
                                onResult(GiftResult(order,true,null,"",account))
                            } catch (error: Throwable) {
                                report("gift.submit_unknown",IllegalStateException(error.javaClass.name))
                                onResult(GiftResult(order,false,null,"任务结果未知，不自动重试",account))
                            }
                        },delay)
                    }
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(changes)
            installed = true
        } catch (error: Throwable) { dispose(); report("gift.install",error) }
    }
    @Synchronized fun dispose() {
        installed = false; generation.incrementAndGet()
        prefs.unregisterOnSharedPreferenceChangeListener(changes)
        bridge?.dispose(); bridge = null
        worker?.removeCallbacksAndMessages(null); worker = null
        thread?.quitSafely(); thread = null
        history.clear(); services = null
    }
}
