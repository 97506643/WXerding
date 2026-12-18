/* Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * BlackEarStud: API102/exact80, identity-correlated acknowledgements, no send replay.
 */
package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import io.github.libxposed.api.XposedInterface
import org.json.JSONObject
import java.lang.reflect.Constructor
import java.util.IdentityHashMap
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicLong
import java.math.BigDecimal

internal class PaymentTransferRuntime(
    private val api: XposedInterface,
    private val app: Application,
    private val prefs: SharedPreferences,
    private val report: (String, Throwable?) -> Unit,
    private val onResult: (TransferResult) -> Unit = {}
) {
    data class TransferResult(val talker: String, val sender: String, val info: TransferMessageInfo,
                              val rule: TransferEffectiveRule, val refunded: Boolean,
                              val success: Boolean, val error: String, val account: String = "",
                              val outcomeUnknown: Boolean = false)
    private data class Task(val account: String,val message: PaymentMessageBridge80.Message,
                            val info: TransferMessageInfo,val generation: Long,
                            var rule: TransferEffectiveRule,var refund: Boolean = false)
    private data class Owned(val task: Task,val query: Boolean)
    private val epoch = AtomicLong()
    private val accountChoices=PaymentTransferAccountChoices.Catalog { SystemClock.elapsedRealtime() }
    fun observedAccountChoices():List<Pair<String,String>> {
        val account=runCatching { services?.account().orEmpty() }.getOrDefault("")
        return if(installed)accountChoices.snapshot(account) else emptyList()
    }
    private val journal = PaymentAttemptJournal(app.getSharedPreferences(PaymentAttemptJournal.PREFS_NAME,0),"transfer")
    private var worker: Handler? = null
    private var thread: HandlerThread? = null
    private var bridge: PaymentMessageBridge80? = null
    private var services: PaymentServices80? = null
    private var settings: AutoTransferSettings? = null
    private var operation: Constructor<*>? = null
    private var query: Constructor<*>? = null
    private val handles = ArrayList<XposedInterface.HookHandle>()
    private val ledger = LinkedHashMap<String,Long>()
    private val owned = IdentityHashMap<Any,Owned>()
    @Volatile private var installed = false
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key.startsWith("transfer_") && !key.startsWith("transfer_stats_")) {
            epoch.incrementAndGet()
            worker?.post { owned.clear() }
        }
    }
    fun isReady(): Boolean = installed
    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        try {
            services = PaymentServices80(loader)
            settings = AutoTransferSettings(loader,app,prefs)
            val int = Int::class.javaPrimitiveType!!
            val long = Long::class.javaPrimitiveType!!
            val str = String::class.java
            val op = loader.loadClass("com.tencent.mm.plugin.remittance.model.n0")
            val qc = loader.loadClass("com.tencent.mm.plugin.remittance.model.h1")
            operation = op.getDeclaredConstructor(str,str,int,str,str,int,str,str,int,str,Map::class.java,long,str,str)
            query = qc.getDeclaredConstructor(int,str,str,int,str,str)
            thread = HandlerThread("BlackEarStud-Transfers").also { it.start() }
            worker = Handler(thread!!.looper)
            for ((type,isQuery) in listOf(op to false,qc to true)) {
                val method = type.getDeclaredMethod("onGYNetEnd",int,str,JSONObject::class.java)
                check(method.returnType == Void.TYPE)
                handles += api.hook(method).setId("blackearstud.payment.transfer.response.$isQuery").intercept { chain ->
                    val original = chain.proceed()
                    runCatching {
                        val request = chain.thisObject
                        val code = chain.args[0] as Int
                        val json = (chain.args[2] as? JSONObject)?.let(PaymentJsonSnapshot::copy)
                        worker?.post {
                            if (request != null) runCatching { response(request,code,json) }
                                .onFailure { observationFailure("response",it) }
                        }
                    }.onFailure { observationFailure("callback_snapshot",it) }
                    original
                }
            }
            bridge = PaymentMessageBridge80(api,report).also { source ->
                source.install(loader,"transfer") { message -> worker?.post {
                    runCatching { accept(message) }.onFailure { observationFailure("message",it) }
                } }
            }
            prefs.registerOnSharedPreferenceChangeListener(changes)
            installed = true
        } catch (error: Throwable) { dispose(); report("transfer.install",error) }
    }
    private fun accept(message: PaymentMessageBridge80.Message) {
        val config = settings ?: return
        if (!installed || !config.isEnabled() || message.outgoing) return
        val account = services?.account().orEmpty()
        if (account.isBlank() || message.account != account) return
        val info = TransferMessageParser.parse(message.content,message.sender) ?: return
        // Missing receiver identity is not permission to operate another person's transfer.
        if (!info.pending || info.receiverUsername != account || info.payerUsername.isBlank() ||
            info.payerUsername == account || info.transactionId.isBlank() || info.transId.isBlank() || info.totalFee <= 0) return
        val rule = TransferRuleResolver(config).resolve(message.talker,info.payerUsername)
        if (!rule.enabled || !wellFormed(rule)) return
        val now = SystemClock.elapsedRealtime()
        ledger.entries.removeAll { now-it.value > 86_400_000L }
        val key = "$account:${info.transactionId}:${info.transId}"
        if (ledger.containsKey(key) || ledger.size >= 2048) return
        val delay = rule.nextDelayMillis()
        if (delay !in 0L..86_400_000L) return
        ledger[key] = now // Reserve once even if outcome becomes unknown; no second send.
        val task = Task(account,message,info,epoch.get(),rule)
        worker?.postDelayed({ execute(task) },delay)
    }
    private fun valid(task: Task): Boolean = installed && task.generation == epoch.get() &&
        settings?.isEnabled() == true && services?.account() == task.account &&
        task.info.receiverUsername == task.account && !task.message.outgoing

    private fun execute(task: Task) {
        if (!valid(task)) return
        val config = settings ?: return
        val rule = TransferRuleResolver(config).resolve(task.message.talker,task.info.payerUsername)
        if (!rule.enabled || !wellFormed(rule)) return
        task.rule = rule
        val rejected = rejection(rule,task)
        if (rejected != null) {
            if (!rule.refundRejected) return
            task.refund = true
            operate(task,null)
        } else if (rule.receiveAccount == AutoTransferSettings.DEFAULT_RECEIVE_ACCOUNT) {
            operate(task,null)
        } else {
            // No cached account from another session and no fallback to default on failure.
            val info = task.info
            try {
                val request = query!!.newInstance(0,info.transactionId,info.transId,info.invalidTime,
                    task.message.talker.takeIf { it.endsWith("@chatroom") }.orEmpty(),info.transferAttach)
                submit(request,Owned(task,true))
            } catch (error: Throwable) { fail(task,"账户查询未提交",error) }
        }
    }
    private fun wellFormed(rule: TransferEffectiveRule): Boolean {
        if (rule.listMode !in 0..2 || rule.keywordMode !in 0..2 || rule.delayMode !in 0..2) return false
        if (rule.delayMs !in 0L..86_400_000L || rule.randomMinMs !in 0L..86_400_000L ||
            rule.randomMaxMs !in rule.randomMinMs..86_400_000L) return false
        if (rule.amountEnabled && (rule.amountCondition !in 0..2 || rule.amountAction !in 0..1 ||
            rule.amountValue.toBigDecimalOrNull()?.let { it.signum() >= 0 } != true)) return false
        return true
    }
    private fun rejection(rule: TransferEffectiveRule,task: Task): String? {
        if (rule.isInQuietTime()) return "当前处于禁收时段"
        fun contains(text: String): Boolean = text.split('|',',','，').map { it.trim() }
            .any { it.isNotBlank() && (it == task.info.payerUsername || it == task.message.talker) }
        if (rule.listMode == 1 && !contains(rule.whitelist)) return "非白名单"
        if (rule.listMode == 2 && contains(rule.blacklist)) return "黑名单"
        if (rule.amountEnabled) {
            val limit = rule.amountValue.toBigDecimalOrNull() ?: return "金额规则无效"
            val amount = BigDecimal(task.info.totalFee).movePointLeft(2)
            val comparison = amount.compareTo(limit)
            val match = when(rule.amountCondition) { 0 -> comparison > 0; 2 -> comparison == 0; else -> comparison < 0 }
            if (rule.amountAction == 0 && match || rule.amountAction == 1 && !match) return "金额规则"
        }
        val contains = TransferMessageParser.containsKeywords(task.info.rawXml,rule.keywords)
        if (rule.keywordMode == 1 && !contains || rule.keywordMode == 2 && contains) return "关键词规则"
        return null
    }
    private fun operate(task: Task,account: PaymentTransferAccounts.Account?) {
        if (!valid(task)) return
        val config = settings ?: return
        val current = TransferRuleResolver(config).resolve(task.message.talker,task.info.payerUsername)
        if (!current.enabled || !wellFormed(current)) return
        if (account != null && current.receiveAccount != task.rule.receiveAccount) return
        if (!task.refund && rejection(current,task) != null) return
        if (task.refund && (!current.refundRejected || rejection(current,task) == null)) return
        task.rule = current
        if (!task.refund && current.receiveAccount != AutoTransferSettings.DEFAULT_RECEIVE_ACCOUNT && account == null) {
            fail(task,"选择的收款账户不可用，不改用默认账户",null); return
        }
        val info = task.info
        try {
            val request = operation!!.newInstance(info.transactionId,info.transId,info.totalFee,
                if (task.refund) "refuse" else "confirm",info.payerUsername,info.invalidTime,"",
                task.message.talker.takeIf { it.endsWith("@chatroom") }.orEmpty(),
                account?.type ?: 0,account?.serial.orEmpty(),emptyMap<String,String>(),account?.subId ?: 0L,"",info.transferAttach)
            submit(request,Owned(task,false))
        } catch (error: Throwable) { fail(task,"操作未提交或结果未知，不自动重试",error) }
    }
    private fun submit(request: Any,entry: Owned) {
        if (!valid(entry.task)) return
        if (!entry.query && !journal.reserve(entry.task.account,"${entry.task.info.transactionId}:${entry.task.info.transId}")) {
            fail(entry.task,"已保留过操作或持久去重不可用，不自动重放",null); return
        }
        owned[request] = entry
        worker?.postDelayed({
            if (owned.remove(request) != null) fail(entry.task,"宿主响应超时，结果未知，不自动重试",null,unknown=true)
        },15_000L)
        try {
            // Disk reservation may block: recheck the account immediately before send.
            if (!valid(entry.task)) { owned.remove(request); return }
            if (services?.send(request) != true) {
                owned.remove(request); fail(entry.task,"宿主队列未确认接受，未计成功",null)
            }
        } catch (error: Throwable) {
            owned.remove(request); fail(entry.task,"提交结果未知，不自动重试",error,unknown=true)
        }
    }
    private fun response(request: Any,code: Int,json: JSONObject?) {
        val entry = owned.remove(request) ?: return
        val task = entry.task
        if (!valid(task)) return
        val verdict=PaymentResponsePolicy.transfer(code,json)
        if(verdict.state != PaymentResponsePolicy.State.CONFIRMED) {
            if(entry.query)accountChoices.clear()
            fail(task,verdict.reason,null,unknown=verdict.state != PaymentResponsePolicy.State.FAILED)
            return
        }
        val response=checkNotNull(json)
        if (entry.query) {
            val available=PaymentTransferAccounts.available(response)
            // Display hints only from this owned request; never capture unrelated native queries
            // or select an operation from this memory cache. Bind serials stay out of UI hints.
            if(available==null)accountChoices.clear()
            else if(valid(task))accountChoices.publish(task.account,available.distinctBy{it.key}.map{it.key to it.name})
            val selected = task.rule.receiveAccount
            val account = PaymentTransferAccounts.find(response,selected)
            if (account == null) { fail(task,"响应没有唯一且可用的指定账户，不改用默认账户",null); return }
            operate(task,account)
        } else {
            // Pure policy has already rejected all known native interactive/guide structures.
            onResult(TransferResult(task.message.talker,task.info.payerUsername,task.info,task.rule,
                task.refund,true,"",task.account))
        }
    }
    private fun observationFailure(stage: String,error: Throwable) {
        // Observation must never replace the native callback result or kill the task worker.
        runCatching { report("transfer.observe.$stage",IllegalStateException(error.javaClass.simpleName)) }
    }
    private fun fail(task: Task,message: String,error: Throwable?,unknown: Boolean = false) {
        report("transfer.$message",error?.let { IllegalStateException(it.javaClass.name) })
        onResult(TransferResult(task.message.talker,task.info.payerUsername,task.info,task.rule,task.refund,false,message,task.account,unknown))
    }
    @Synchronized fun dispose() {
        installed = false; epoch.incrementAndGet()
        prefs.unregisterOnSharedPreferenceChangeListener(changes)
        bridge?.dispose(); bridge = null
        handles.asReversed().forEach { runCatching { it.unhook() } }; handles.clear()
        worker?.removeCallbacksAndMessages(null); worker = null
        thread?.quitSafely(); thread = null
        owned.clear(); ledger.clear(); accountChoices.clear(); services = null; settings = null
    }
}
