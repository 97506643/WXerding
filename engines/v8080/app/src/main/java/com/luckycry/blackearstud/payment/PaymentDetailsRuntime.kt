/*
 * Adapted from Hchat alt-entry b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors. MIT License; see LICENSE-HCHAT-MIT.
 * BlackEarStud: API102 and exact official 8.0.80/3220 display-only bindings.
 */
package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.view.View
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import org.json.JSONObject
import java.lang.reflect.Modifier
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Renders server-provided amounts and timestamps. Does not submit or accept any payment. */
internal class PaymentDetailsRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val context: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private var installed = false

    fun isReady(): Boolean = installed
    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val format = loader.loadClass("com.tencent.mm.plugin.luckymoney.model.o5")
                .getDeclaredMethod("f", Context::class.java, Long::class.javaPrimitiveType).apply {
                    check(Modifier.isStatic(modifiers) && returnType == String::class.java)
                }
            val holderType = loader.loadClass("qw5.s0")
            val recordType = loader.loadClass("com.tencent.mm.plugin.luckymoney.ui.p3")
            val modelType = loader.loadClass("com.tencent.mm.plugin.luckymoney.model.j5")
            val record = recordType.getDeclaredField("d").apply { check(type == modelType); isAccessible = true }
            val time = modelType.getDeclaredField("g").apply { check(type == String::class.java); isAccessible = true }
            val getView = holderType.getDeclaredMethod("p", Int::class.javaPrimitiveType).apply {
                check(View::class.java.isAssignableFrom(returnType)); isAccessible = true
            }
            val bind = loader.loadClass("com.tencent.mm.plugin.luckymoney.ui.t3").getDeclaredMethod(
                "h", holderType, loader.loadClass("qw5.c"), Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java
            ).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
            val responses = listOf("h6", "x5").map { short ->
                loader.loadClass("com.tencent.mm.plugin.luckymoney.model.$short").getDeclaredMethod(
                    "onGYNetEnd", Int::class.javaPrimitiveType, String::class.java, JSONObject::class.java
                ).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
            }
            handles += api.hook(format).setId("blackearstud.payment.details.time").intercept { chain ->
                val original = chain.proceed()
                val millis = chain.args.getOrNull(1) as? Long
                if (!enabled() || original !is String || millis == null || !validMillis(millis)) original
                else try { formatTime(millis) } catch (error: Throwable) { failure("format", error); original }
            }
            handles += api.hook(bind).setId("blackearstud.payment.details.bind").intercept { chain ->
                val result = chain.proceed()
                if (enabled() && Looper.myLooper() === Looper.getMainLooper()) try {
                    val row = chain.args.getOrNull(1)
                    val holder = chain.args.getOrNull(0)
                    if (recordType.isInstance(row) && holderType.isInstance(holder)) {
                        val data = record.get(row)
                        // Exact binder reads j5.g seconds and multiplies by1000 before o5.f.
                        val seconds = (time.get(data) as? String)?.toLongOrNull()
                        if (seconds != null && seconds in 946684800L..253402300799L) {
                            val view = getView.invoke(holder, RECORD_TIME_ID) as? TextView
                            if (view != null) view.text = formatTime(seconds * 1000L)
                        }
                    }
                } catch (error: Throwable) { failure("bind", error) }
                result
            }
            for (response in responses) {
                handles += api.hook(response).setId("blackearstud.payment.details.json.${response.declaringClass.simpleName}").intercept { chain ->
                    if (enabled()) try {
                        val json = chain.args.getOrNull(2) as? JSONObject
                        if (json != null) decorate(json)
                    } catch (error: Throwable) { failure("json", error) }
                    chain.proceed() // Native parser/exception once. Only headTitle is changed.
                }
            }
            installed = true
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            failure("install", error)
        }
    }

    private fun enabled() = runCatching { prefs?.getBoolean(KEY_RED_PACKET_DETAILS, false) == true }.getOrDefault(false)

    private fun decorate(json: JSONObject) {
        val total = json.optLong("totalAmount", 0L)
        val count = json.optLong("totalNum", 0L)
        val received = json.optLong("recAmount", 0L)
        val receivedCount = json.optLong("recNum", 0L)
        if ((total <= 0 && count <= 0) || total < 0 || received < 0 || count < 0 || receivedCount < 0) return
        val remaining = total - received
        json.put("headTitle", buildString {
            append("金额:").append(money(received)).append('/').append(money(total)).append("元\n")
            append("数量:").append(receivedCount).append('/').append(count)
            if (remaining > 0) append("\n剩余:").append(money(remaining)).append("元")
        })
    }

    private fun money(cents: Long) = BigDecimal.valueOf(cents, 2).toPlainString()

    private fun formatTime(millis: Long): String {
        val current = Calendar.getInstance()
        val stamp = Calendar.getInstance().apply { timeInMillis = millis }
        val sameYear = current.get(Calendar.YEAR) == stamp.get(Calendar.YEAR)
        val today = sameYear && current.get(Calendar.DAY_OF_YEAR) == stamp.get(Calendar.DAY_OF_YEAR)
        val pattern = when { today -> "HH:mm:ss"; sameYear -> "M月d日 HH:mm:ss"; else -> "yyyy年M月d日 HH:mm:ss" }
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
    }

    private fun validMillis(value: Long) = value in 946684800000L..253402300799999L
    private fun failure(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching { report("payment_details.$stage", IllegalStateException(error.javaClass.name)) }
    }

    companion object {
        const val KEY_RED_PACKET_DETAILS = "red_packet_details_enable"
        private const val RECORD_TIME_ID = 0x7f0a45ee
    }
}
