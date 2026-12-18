/*
 * Adapted from Hchat alt-entry b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors. MIT License; see LICENSE-HCHAT-MIT.
 * BlackEarStud: API102, confirmed preferences, display-only host ABI allowlist.
 */
package com.luckycry.blackearstud.payment

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Local display only: never replaces balances in wallet models, transport or account storage. */
internal class PaymentBalanceRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val context: Application,
    private val confirmedPrefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val prefs get() = confirmedPrefs ?: error("Confirmed preferences unavailable")
    private val tickerTextSizeReady = WeakHashMap<View, Boolean>()
    private val amountTextStates = WeakHashMap<View, AmountTextState>()
    private val amountHookFrames = ThreadLocal<ArrayDeque<Boolean>>()
    private val activeAmountOverride = ThreadLocal<AmountOverride>()
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private var installed = false

    fun isReady(): Boolean = installed
    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val money = loader.loadClass(WC_PAY_MONEY_LOADING_VIEW)
            val ticker = loader.loadClass(TICKER_VIEW)
            val cell = loader.loadClass(MALL_WALLET_SECTION_CELL_VIEW)
            check(View::class.java.isAssignableFrom(money) && View::class.java.isAssignableFrom(ticker))
            val moneyMethods = money.declaredMethods.filter { isMoneyLoadingMethod(it) }
            val tickerMethods = ticker.declaredMethods.filter { isTickerTextMethod(it) }
            check(moneyMethods.size == 6 && tickerMethods.size == 2)
            val cellMethod = cell.declaredMethods.single { isMallWalletSectionCellMethod(it) }
            val cellKind = loader.loadClass("ci5.iw6").getDeclaredField("i").apply {
                check(type == String::class.java); isAccessible = true
            }
            for (method in moneyMethods + tickerMethods + cellMethod) {
                method.isAccessible = true
                val kind = when (method.declaringClass) { money -> 0; ticker -> 1; else -> 2 }
                handles += api.hook(method).setId("blackearstud.payment.balance.${method.declaringClass.simpleName}.${method.name}").intercept { chain ->
                    if (Looper.myLooper() !== Looper.getMainLooper() || confirmedPrefs == null) return@intercept chain.proceed()
                    val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                    val args = chain.args.toTypedArray()
                    val index = if (kind == 2) 3 else 0
                    val raw = args.getOrNull(index) as? String
                    val nested = enterAmountHook(view, raw)
                    try {
                        if (!nested) try {
                            val target = if (kind == 2) when (cellKind.get(args[0]) as? String) {
                                "balance_cell" -> AmountTarget.BALANCE
                                "lqt_cell" -> AmountTarget.LQT
                                else -> null
                            } else targetForMoneyView(view)
                            // No unscoped default: a generic ticker in an unrelated screen must stay native.
                            if (target != null && raw != null && raw.any { it.isDigit() } && isEnabled(target) &&
                                (kind == 2 || !requiresFinalTextSize(target) ||
                                    (if (kind == 1) tickerTextSizeReady[view] == true else moneyTickerReady(view)))) {
                                val original = originalAmountText(view, target, raw)
                                val rendered = formatAmountLike(original, currentAmountText(target, original))
                                if (kind == 1) finishTickerAnimation(view)
                                rememberRenderedAmount(view, target, rendered)
                                markAmountOverride(target, original)
                                args[index] = rendered
                                if (kind == 1 && args.size == 2) args[1] = false
                            }
                        } catch (error: Throwable) { failure("render", error) }
                        // Native code runs exactly once, including when it throws.
                        chain.proceed(args)
                    } finally { exitAmountHook() }
                }
            }
            val textSize = ticker.getDeclaredMethod("setTextSize", Float::class.javaPrimitiveType).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            handles += api.hook(textSize).setId("blackearstud.payment.balance.ticker_metrics").intercept { chain ->
                val view = chain.thisObject as? View
                val active = view != null && confirmedPrefs != null && Looper.myLooper() === Looper.getMainLooper()
                if (active) try {
                    val target = targetForMoneyView(view)
                    if (target != null && isEnabled(target)) {
                        finishTickerAnimation(view)
                        if (view!!.parent != null && requiresFinalTextSize(target)) tickerTextSizeReady[view] = true
                    }
                } catch (error: Throwable) { failure("metrics_before", error) }
                val result = chain.proceed()
                if (active) try {
                    val target = targetForMoneyView(view)
                    if (target != null && isEnabled(target)) {
                        refreshTickerCharacterMetrics(view)
                        if (requiresFinalTextSize(target) && tickerTextSizeReady[view] == true) applyCurrentAmountToTicker(view!!)
                    }
                } catch (error: Throwable) { failure("metrics_after", error) }
                result
            }
            installed = true
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            failure("install", error)
        }
    }

    private fun failure(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching { report("payment_balance.$stage", IllegalStateException(error.javaClass.name)) }
    }
    private fun requiresFinalTextSize(target: AmountTarget?): Boolean {
        return target == AmountTarget.LQT || target == AmountTarget.BUSINESS
    }

    private fun moneyTickerReady(view: View): Boolean {
        val ticker = findTickerView(view) ?: return false
        return tickerTextSizeReady[ticker] == true
    }

    private fun findTickerView(view: View): View? {
        if (view.javaClass.name == TICKER_VIEW) return view
        if (view !is ViewGroup) return null
        for (index in 0 until view.childCount) {
            findTickerView(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    private fun applyCurrentAmountToTicker(view: View) {
        val raw = synchronized(amountTextStates) {
            amountTextStates[view]?.original
        } ?: (UiReflect.invokeMethod(view, "getText") as? String ?: return)
        if (raw.none { it.isDigit() }) return
        UiReflect.invokeMethod(view, "setText", raw)
    }

    private fun finishTickerAnimation(tickerView: Any?) {
        val animator = tickerAnimator(tickerView) ?: return
        if (animator.isStarted) {
            animator.end()
        }
    }

    private fun refreshTickerCharacterMetrics(tickerView: Any?) {
        tickerAnimator(tickerView)?.setCurrentFraction(1.0f)
    }

    private fun tickerAnimator(tickerView: Any?): ValueAnimator? {
        if (tickerView == null) return null
        val animatorField = UiReflect.declaredFields(tickerView.javaClass)
            .firstOrNull { field -> ValueAnimator::class.java.isAssignableFrom(field.type) }
            ?: return null
        return UiReflect.readField(animatorField, tickerView) as? ValueAnimator
    }

    private fun isMoneyLoadingMethod(method: Method): Boolean {
        val types = method.parameterTypes
        if (method.returnType != Void.TYPE || Modifier.isStatic(method.modifiers)) return false
        if (types.isEmpty() || types[0] != String::class.java) return false
        if (method.name in moneyLoadingNamedMethods && types.size == 1) return true
        return (types.size == 2 || types.size == 4) &&
            types.drop(1).all { it == java.lang.Boolean.TYPE }
    }

    private fun isTickerTextMethod(method: Method): Boolean {
        val types = method.parameterTypes
        if (method.returnType != Void.TYPE || Modifier.isStatic(method.modifiers)) return false
        if (types.isEmpty() || types[0] != String::class.java) return false
        return types.size == 1 || (types.size == 2 && types[1] == java.lang.Boolean.TYPE)
    }

    private fun isMallWalletSectionCellMethod(method: Method): Boolean {
        val types = method.parameterTypes
        return method.returnType == java.lang.Void.TYPE &&
            types.size == 7 &&
            types[1].name == "org.json.JSONObject" &&
            types[2] == java.lang.Boolean.TYPE &&
            types[3] == String::class.java &&
            types[4] == java.lang.Boolean.TYPE
    }

    private fun targetForMoneyView(view: View?): AmountTarget? {
        return targetForLocalViewTree(view)
            ?: targetForContext(view?.context)
            ?: targetForCallStack()
    }

    private fun targetForLocalViewTree(view: View?): AmountTarget? {
        var current = view
        var depth = 0
        while (current != null && depth < 8) {
            targetForText(current.contentDescription?.toString())?.let { return it }
            if (current is TextView) {
                targetForText(current.text?.toString())?.let { return it }
            }
            val parent = current.parent as? View
            if (parent is ViewGroup) {
                targetForSiblingText(parent, current)?.let { return it }
            }
            current = parent
            depth++
        }
        return null
    }

    private fun targetForSiblingText(group: ViewGroup, source: View): AmountTarget? {
        var balance = false
        var lqt = false
        var business = false
        collectNearbyText(group, source, depth = 0) { text ->
            when (targetForText(text)) {
                AmountTarget.BUSINESS -> business = true
                AmountTarget.LQT -> lqt = true
                AmountTarget.BALANCE -> balance = true
                null -> Unit
            }
        }
        return when {
            business -> AmountTarget.BUSINESS
            lqt -> AmountTarget.LQT
            balance -> AmountTarget.BALANCE
            else -> null
        }
    }

    private fun collectNearbyText(view: View, source: View, depth: Int, block: (String) -> Unit) {
        if (depth > 3) return
        if (view !== source) {
            view.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(block)
            if (view is TextView) {
                view.text?.toString()?.takeIf { it.isNotBlank() }?.let(block)
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                collectNearbyText(view.getChildAt(index), source, depth + 1, block)
            }
        }
    }

    private fun targetForText(text: String?): AmountTarget? {
        val normalized = text.orEmpty().replace("\\s+".toRegex(), "")
        if (normalized.isEmpty()) return null
        if (BUSINESS_ACCOUNT_LABELS.any { it in normalized }) return AmountTarget.BUSINESS
        if ("零钱通" in normalized || "理财通" in normalized) return AmountTarget.LQT
        if ("零钱" in normalized || "钱包余额" in normalized) return AmountTarget.BALANCE
        return null
    }

    private fun currentAmountText(target: AmountTarget, actual: String): String {
        val (amountKey, modeKey) = when (target) {
            AmountTarget.BALANCE -> FakeWalletBalanceSettings.KEY_BALANCE_AMOUNT to
                FakeWalletBalanceSettings.KEY_BALANCE_MODE
            AmountTarget.LQT -> FakeWalletBalanceSettings.KEY_LQT_AMOUNT to
                FakeWalletBalanceSettings.KEY_LQT_MODE
            AmountTarget.BUSINESS -> FakeWalletBalanceSettings.KEY_BUSINESS_AMOUNT to
                FakeWalletBalanceSettings.KEY_BUSINESS_MODE
        }
        val fallback = if (target == AmountTarget.BUSINESS) {
            prefs.getString(
                FakeWalletBalanceSettings.KEY_LQT_AMOUNT,
                FakeWalletBalanceSettings.DEFAULT_AMOUNT
            )
        } else {
            FakeWalletBalanceSettings.DEFAULT_AMOUNT
        }
        val raw = prefs.getString(amountKey, fallback)
        val fallbackMode = if (
            target == AmountTarget.BUSINESS &&
            !prefs.contains(FakeWalletBalanceSettings.KEY_BUSINESS_AMOUNT)
        ) {
            FakeWalletBalanceSettings.amountMode(
                prefs,
                FakeWalletBalanceSettings.KEY_LQT_MODE,
                fallback
            )
        } else {
            FakeWalletBalanceSettings.DEFAULT_MODE
        }
        val mode = FakeWalletBalanceSettings.amountMode(prefs, modeKey, raw, fallbackMode)
        return FakeWalletBalanceSettings.resolveAmount(raw, actual, mode)
    }

    private fun originalAmountText(view: View?, target: AmountTarget, raw: String): String {
        if (view == null) return raw
        synchronized(amountTextStates) {
            val state = amountTextStates[view]
            if (state?.target == target && sameAmount(raw, state.rendered)) {
                return formatAmountLike(raw, FakeWalletBalanceSettings.amountDecimal(state.original).toPlainString())
            }
            amountTextStates[view] = AmountTextState(target, raw, raw)
        }
        return raw
    }

    private fun rememberRenderedAmount(view: View?, target: AmountTarget, rendered: String) {
        if (view == null) return
        synchronized(amountTextStates) {
            val original = amountTextStates[view]
                ?.takeIf { it.target == target }
                ?.original
                ?: rendered
            amountTextStates[view] = AmountTextState(target, original, rendered)
        }
    }

    private fun enterAmountHook(view: View?, raw: String?): Boolean {
        val frames = amountHookFrames.get() ?: ArrayDeque<Boolean>().also(amountHookFrames::set)
        frames.addLast(false)
        val active = activeAmountOverride.get() ?: return false
        if (view != null && raw != null && raw.any { it.isDigit() }) {
            val original = formatAmountLike(raw, FakeWalletBalanceSettings.amountDecimal(active.original).toPlainString())
            synchronized(amountTextStates) {
                amountTextStates[view] = AmountTextState(active.target, original, raw)
            }
        }
        return true
    }

    private fun markAmountOverride(target: AmountTarget, original: String) {
        val frames = amountHookFrames.get() ?: return
        if (frames.isEmpty()) return
        frames.removeLast()
        frames.addLast(true)
        activeAmountOverride.set(AmountOverride(target, original))
    }

    private fun exitAmountHook() {
        val frames = amountHookFrames.get() ?: return
        if (frames.isEmpty()) {
            amountHookFrames.remove()
            activeAmountOverride.remove()
            return
        }
        if (frames.removeLast()) activeAmountOverride.remove()
        if (frames.isEmpty()) amountHookFrames.remove()
    }

    private fun sameAmount(first: String, second: String): Boolean {
        if (first.none { it.isDigit() } || second.none { it.isDigit() }) return false
        return FakeWalletBalanceSettings.amountDecimal(first)
            .compareTo(FakeWalletBalanceSettings.amountDecimal(second)) == 0
    }

    private fun isEnabled(target: AmountTarget): Boolean {
        val key = when (target) {
            AmountTarget.BALANCE -> FakeWalletBalanceSettings.KEY_BALANCE_ENABLE
            AmountTarget.LQT -> FakeWalletBalanceSettings.KEY_LQT_ENABLE
            AmountTarget.BUSINESS -> FakeWalletBalanceSettings.KEY_BUSINESS_ENABLE
        }
        return FakeWalletBalanceSettings.isAccountEnabled(prefs, key)
    }

    private fun targetForCallStack(): AmountTarget? {
        for (frame in Thread.currentThread().stackTrace) {
            val lower = frame.className.lowercase(Locale.US)
            when {
                "lqt" in lower -> return AmountTarget.LQT
                "walletbalancemanagerui" in lower -> return AmountTarget.BALANCE
                "mallindexui" in lower -> return AmountTarget.BALANCE
                "mallwallet" in lower -> return AmountTarget.BALANCE
            }
        }
        return null
    }

    private fun targetForContext(context: Context?): AmountTarget? {
        val activity = activityFrom(context) ?: return null
        targetForText(activity.title?.toString())?.let { return it }
        var current: Class<*>? = activity.javaClass
        while (current != null && current != Activity::class.java) {
            val lower = current.name.lowercase(Locale.US)
            when {
                "lqt" in lower -> return AmountTarget.LQT
                "moneyfund" in lower -> return AmountTarget.LQT
                "walletbalancemanagerui" in lower -> return AmountTarget.BALANCE
                "mallindexui" in lower -> return AmountTarget.BALANCE
                "mallwallet" in lower -> return AmountTarget.BALANCE
                ".wallet.balance.ui." in lower -> return AmountTarget.BALANCE
                ".plugin.mall.ui." in lower -> return AmountTarget.BALANCE
            }
            current = current.superclass
        }
        return null
    }

    private fun activityFrom(context: Context?): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    private fun formatAmountLike(existing: String, amount: String): String {
        val trimmed = existing.trim()
        if (trimmed.isEmpty()) return amount
        val firstDigit = trimmed.indexOfFirst { it.isDigit() }
        if (firstDigit < 0) {
            return if (trimmed.any { it == '¥' || it == '￥' }) trimmed + amount else amount
        }
        var end = firstDigit
        while (end < trimmed.length) {
            val ch = trimmed[end]
            if (!ch.isDigit() && ch != ',' && ch != '.') break
            end++
        }
        return trimmed.substring(0, firstDigit) + amount + trimmed.substring(end)
    }


    private object UiReflect {
        fun declaredFields(type: Class<*>) = type.declaredFields.toList()
        fun readField(field: java.lang.reflect.Field, target: Any): Any? {
            field.isAccessible = true
            return field.get(target)
        }
        fun invokeMethod(target: Any, name: String, vararg args: Any?): Any? {
            val matches = target.javaClass.methods.filter { it.name == name && it.parameterCount == args.size }
            val method = matches.singleOrNull() ?: return null
            return method.invoke(target, *args)
        }
    }
    companion object {
        private const val MALL_WALLET_SECTION_CELL_VIEW =
            "com.tencent.mm.plugin.mall.ui.MallWalletSectionCellView"
        private const val TICKER_VIEW = "com.robinhood.ticker.TickerView"
        private const val WC_PAY_MONEY_LOADING_VIEW =
            "com.tencent.mm.plugin.wallet_core.ui.view.WcPayMoneyLoadingView"
        private val moneyLoadingNamedMethods = setOf("setMoney", "setFirstMoney", "setNewMoney")
        private val BUSINESS_ACCOUNT_LABELS = listOf(
            "经营账户",
            "经营账号",
            "商户账户",
            "商户余额",
            "商家账户"
        )
    }

    private enum class AmountTarget {
        BALANCE,
        LQT,
        BUSINESS
    }

    private data class AmountOverride(
        val target: AmountTarget,
        val original: String
    )

    private data class AmountTextState(
        val target: AmountTarget,
        val original: String,
        val rendered: String
    )
}
