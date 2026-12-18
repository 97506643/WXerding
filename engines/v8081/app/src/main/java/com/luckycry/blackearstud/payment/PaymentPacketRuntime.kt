/*
 * Hchat MIT reference: b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * BlackEarStud: exact official 8.0.80 ABI, API102 hooks, serialized/cancellable tasks.
 */
package com.luckycry.blackearstud.payment

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.widget.Button
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import android.content.ContentValues
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import io.github.libxposed.api.XposedInterface
import org.json.JSONObject
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.IdentityHashMap
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/** Explicit page/network separation; page-mode rules never silently fall back to network requests. */
internal class PaymentPacketRuntime(
    private val api: XposedInterface,
    private val context: Application,
    private val prefs: SharedPreferences,
    private val report: (String, Throwable?) -> Unit,
    private val onResult: (PacketResult) -> Unit = {},
    private val saveBlockedBindings: (account: String, expected: String, next: String) -> Boolean = { _, _, _ -> false }
) {
    data class PacketResult(
        val talker: String, val sender: String, val sendId: String, val nativeUrl: String,
        val amount: String, val success: Boolean, val error: String,
        val rule: RedPacketEffectiveRule, val response: JSONObject? = null, val account: String = "",
        val outcomeUnknown: Boolean = false
    )
    private data class Packet(
        val account: String, val talker: String, val sender: String, val content: String,
        val url: String, val id: String, val union: Boolean, val type: Int, val channel: Int,
        val rule: RedPacketEffectiveRule, val generation: Long,
        var stage: Int = 0, var receiveAttempt: Int = 0, var openAttempt: Int = 0,
        var timing: String = "", var timeout: Runnable? = null, var moneyReserved: Boolean = false
    )
    private val generation = AtomicLong()
    private val journal = PaymentAttemptJournal(context.getSharedPreferences(PaymentAttemptJournal.PREFS_NAME,0),"packet")
    private val warned = ConcurrentHashMap.newKeySet<String>()
    private val main = Handler(Looper.getMainLooper())
    private var foreground = WeakReference<Activity>(null)
    private val uiPackets = ConcurrentHashMap<String, Packet>()
    private val uiActivities = ConcurrentHashMap<String, WeakReference<Activity>>()
    private val clicked = WeakHashMap<Activity, Boolean>()
    private var pageClass: Class<*>? = null
    private var lifecycleRegistered = false
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) { capturePage(activity) }
        override fun onActivityResumed(activity: Activity) {
            foreground = WeakReference(activity)
            capturePage(activity)
        }
        override fun onActivityPaused(activity: Activity) {
            if (foreground.get() === activity) foreground.clear()
        }
        override fun onActivityDestroyed(activity: Activity) {
            clicked.remove(activity)
            uiActivities.entries.removeAll { it.value.get() === activity }
        }
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
    }
    private var thread: HandlerThread? = null
    private var worker: Handler? = null
    private var settings: RedPacketSettings? = null
    private var services: PaymentServices80? = null
    private var activeAccount = ""
    private var groupBaselineReady = false
    private val knownGroups = HashSet<String>()
    // A failed confirmed write must not be washed away by a later baseline refresh.
    private val quarantinedGroups = HashMap<String, MutableSet<String>>()
    private val handles = ArrayList<XposedInterface.HookHandle>()
    private val pending = LinkedHashMap<String, Packet>()
    private val history = LinkedHashMap<String, Long>()
    private val owned = IdentityHashMap<Any, Pair<Packet, Int>>()
    private val receive = HashMap<Boolean, Constructor<*>>()
    private val open = HashMap<Boolean, Constructor<*>>()
    @Volatile private var installed = false
    @Volatile private var retired = false
    private val changeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || (key.startsWith("hb_") && !key.startsWith("hb_stats_") &&
                    key != RedPacketSettings.KEY_BLOCK_NEW_GROUP_KNOWN)) {
            generation.incrementAndGet()
            worker?.post { cancelAll() }
        }
    }

    fun isReady(): Boolean = installed
    @Synchronized fun install(loader: ClassLoader) {
        if (installed || retired) return // A disposed instance cannot revive stale in-flight state.
        try {
            services = PaymentServices80(loader)
            settings = RedPacketSettings(loader, context, prefs)
            val int = Int::class.javaPrimitiveType!!
            val str = String::class.java
            for ((union, receiveName, openName) in listOf(
                Triple(false, "com.tencent.mm.plugin.luckymoney.model.n6", "com.tencent.mm.plugin.luckymoney.model.h6"),
                Triple(true, "com.tencent.mm.plugin.luckymoney.model.o6", "com.tencent.mm.plugin.luckymoney.model.i6")
            )) {
                val rc = loader.loadClass(receiveName)
                val oc = loader.loadClass(openName)
                receive[union] = if (union) rc.getDeclaredConstructor(int,int,str,str,int,str)
                    else rc.getDeclaredConstructor(int,int,str,str,int,str,str)
                open[union] = oc.getDeclaredConstructor(int,int,str,str,str,str,str,str,str,str)
                // Page mode uses host-created requests. Associate only exact pending ID+URL.
                for ((ctor, stage) in listOf(receive.getValue(union) to 1, open.getValue(union) to 2)) {
                    handles += api.hook(ctor).setId("blackearstud.payment.packet.ui_ctor.$union.$stage").intercept { chain ->
                        val original = chain.proceed()
                        val request = chain.thisObject
                        val id = chain.args[2] as? String
                        val url = chain.args[3] as? String
                        if (request != null && id != null && url != null) worker?.post {
                            val p = uiPackets[url]
                            if (p != null && p.id == id && p.union == union && active(p)) {
                                owned[request] = p to stage
                                p.stage = stage
                            }
                        }
                        original
                    }
                }
                for ((clazz, stage) in listOf(rc to 1, oc to 2)) {
                    val callback = clazz.getDeclaredMethod("onGYNetEnd",int,str,JSONObject::class.java)
                    check(callback.returnType == Void.TYPE)
                    handles += api.hook(callback).setId("blackearstud.payment.packet.${union}.${stage}").intercept { chain ->
                        val original = chain.proceed()
                        runCatching {
                            val request = chain.thisObject
                            val code = chain.args[0] as Int
                            val json = (chain.args[2] as? JSONObject)?.let(PaymentJsonSnapshot::copy)
                            worker?.post {
                                if (request != null) runCatching { response(request,stage,code,json) }
                                    .onFailure { failure("callback_result",it) }
                            }
                        }.onFailure { failure("callback_observe",it) }
                        original
                    }
                }
            }
            thread = HandlerThread("BlackEarStud-Packets").also { it.start() }
            worker = Handler(thread!!.looper)
            // Exact successful insert hook, not every SQLite method and not failed writes.
            val database = loader.loadClass("com.tencent.wcdb.database.SQLiteDatabase")
            val insert = database.getDeclaredMethod("insertWithOnConflict",str,str,ContentValues::class.java,int)
            check(insert.returnType == Long::class.javaPrimitiveType)
            handles += api.hook(insert).setId("blackearstud.payment.packet.message").intercept { chain ->
                val result = chain.proceed()
                if (settings?.isEnabled() == true && result is Long && result >= 0L && chain.args[0] == "message") {
                    val values = chain.args[2] as? ContentValues
                    if (values != null) acceptValues(ContentValues(values))
                }
                result
            }
            // Notification entry corroborated by both msgsource strings in official80.
            val message = loader.loadClass("com.tencent.mm.storage.i9")
            val baseMessage = loader.loadClass("tm.d8")
            val getContent = message.getDeclaredMethod("j").apply { check(returnType == str) }
            val getTalker = baseMessage.getDeclaredMethod("N0").apply { check(returnType == str) }
            val getDirection = baseMessage.getDeclaredMethod("C0").apply { check(returnType == int) }
            val notify = loader.loadClass("com.tencent.mm.booter.notification.x").getDeclaredMethod("o",message)
            check(notify.returnType == int)
            handles += api.hook(notify).setId("blackearstud.payment.packet.notification").intercept { chain ->
                val original = chain.proceed()
                val msg = chain.args[0]
                if (settings?.isEnabled() == true && msg != null) runCatching {
                    val values = ContentValues()
                    values.put("content", getContent.invoke(msg) as? String)
                    values.put("talker", getTalker.invoke(msg) as? String)
                    values.put("isSend", getDirection.invoke(msg) as Int)
                    acceptValues(values)
                }.onFailure { failure("notification",it) }
                original
            }
            pageClass = loader.loadClass("com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNotHookReceiveUI")
            check(Activity::class.java.isAssignableFrom(pageClass))
            for (name in listOf("com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNotHookReceiveUI",
                    "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewReceiveUI")) {
                val clazz = loader.loadClass(name)
                check(clazz.getDeclaredField("o").type == Button::class.java)
                val init = clazz.getDeclaredMethod("initView")
                handles += api.hook(init).setId("blackearstud.payment.packet.ui_init.$name").intercept { chain ->
                    val original = chain.proceed()
                    (chain.thisObject as? Activity)?.let { a -> main.post { capturePage(a) } }
                    original
                }
                val scene = clazz.getDeclaredMethod("onSceneEnd",int,int,str,
                    loader.loadClass("com.tencent.mm.modelbase.o1"))
                check(scene.returnType == Boolean::class.javaPrimitiveType)
                handles += api.hook(scene).setId("blackearstud.payment.packet.ui_response.$name").intercept { chain ->
                    val original = chain.proceed()
                    (chain.thisObject as? Activity)?.let { a -> main.post { capturePage(a) } }
                    original
                }
            }
            context.registerActivityLifecycleCallbacks(lifecycle)
            lifecycleRegistered = true
            prefs.registerOnSharedPreferenceChangeListener(changeListener)
            installed = true
        } catch (error: Throwable) {
            dispose()
            failure("install",error)
        }
    }

    private fun acceptValues(values: ContentValues) {
        val content = values.getAsString("content") ?: return
        val talker = values.getAsString("talker") ?: return
        val prefix = content.indexOf(":\n")
        val sender = values.getAsString("sendTalker").orEmpty().ifBlank {
            if (prefix > 0 && prefix < content.indexOf('<')) content.substring(0,prefix) else ""
        }
        onMessage(talker,content,sender,values.getAsInteger("isSend") == 1)
    }

    /** Shared observers may call this too; same-account sendId atomically reserves once. */
    fun onMessage(talker: String, content: String, sender: String = "", outgoing: Boolean = false) {
        if (!installed || settings?.isEnabled() != true || talker.length > 256 || content.length > 1_048_576 ||
            !content.contains("<wcpayinfo") || !RedPacketParser.containsRedBagMarker(content)) return
        val token = generation.get()
        val capturedAccount = services?.account().orEmpty()
        if (capturedAccount.isBlank()) return
        worker?.post {
            if (token != generation.get()) return@post
            try {
                val account = services?.account().orEmpty()
                if (account != capturedAccount) return@post // Do not associate money operations with an unknown account.
                if (activeAccount != account) {
                    // Account scope changes discard all prior task bodies and group baseline.
                    cancelAll()
                    activeAccount = account
                    knownGroups.clear()
                    groupBaselineReady = false
                }
                val source = sender.ifBlank { if (outgoing) account else talker }
                val xml = content.substringAfter(":\n",content).let { if (it.startsWith("<")) it else content }
                val url = RedPacketParser.getXmlParamByTag(xml,"nativeurl").orEmpty()
                val id = RedPacketParser.getNativeUrlParam(url,"sendid").orEmpty()
                if (url.isBlank() || id.isBlank()) return@post
                val config = settings ?: return@post
                if (!config.isEnabled()) return@post
                val rule = RedPacketRuleResolver(config).resolve(talker,source)
                val packet = Packet(account,talker,source,xml,url,id,
                    RedPacketParser.isUnionLuckyMoney(xml,talker,url),
                    RedPacketParser.safeParseInt(RedPacketParser.getNativeUrlParam(url,"msgtype"),1),
                    RedPacketParser.safeParseInt(RedPacketParser.getNativeUrlParam(url,"channelid"),1),rule,token)
                trimHistory()
                val key = key(packet)
                if (history.containsKey(key) || pending.containsKey(key)) return@post
                if (reject(packet) != null) return@post
                if (pending.size >= 128) { failure("capacity",IllegalStateException("packet task capacity")); return@post }
                if (rule.grabMode != 1 && rule.grabMode != 0) {
                    history[key] = SystemClock.elapsedRealtime()
                    emit(packet,false,"", "未知领取模式；未执行",null)
                    return@post
                }
                if (rule.grabMode == 0 && uiPackets.isNotEmpty()) {
                    emit(packet,false,"","另一红包页面仍在处理，本次未启动",null)
                    return@post
                }
                if (config.getBoolean(RedPacketSettings.KEY_FAKE_PACKET_RECEIVE_ENABLE,false)) {
                    // We deliberately do not rewrite native URLs/chatroom IDs or try alternate fund requests.
                    failure("fake_packet_compat",IllegalStateException("fake packet compatibility not installed"))
                }
                pending[key] = packet
                worker?.postDelayed({
                    if (!active(packet)) finish(packet,false,"任务已取消")
                    else if (packet.rule.grabMode == 0) launchPage(packet)
                    else sendReceive(packet)
                }, rule.nextDelayMillis().coerceIn(0L,86_400_000L))
            } catch (error: Throwable) { failure("detect",error) }
        }
    }

    /** A complete current-account baseline, supplied by the shared contact reader. */
    fun syncGroupBaseline(groups: Collection<String>) =
        syncGroupBaseline(groups, services?.account().orEmpty())

    fun syncGroupBaseline(groups: Collection<String>, expectedAccount: String) {
        val snapshot = groups.filter { RedPacketParser.isGroupTalker(it) }.toSet()
        worker?.post {
            val account = services?.account().orEmpty()
            if (account.isBlank() || account != expectedAccount) return@post
            if (activeAccount != account) { cancelAll(); activeAccount = account }
            val explicitAllows = settings?.ruleBindings().orEmpty().filter { it.enabled }.map { it.targetId }.toSet()
            quarantinedGroups[account]?.removeAll(explicitAllows)
            knownGroups.clear()
            knownGroups.addAll(snapshot - quarantinedGroups[account].orEmpty())
            groupBaselineReady = true
        }
    }

    /** Only actual successful new chatroom INSERTs, never first-seen message activity. */
    fun onChatroomAdded(group: String) = onChatroomAdded(group,services?.account().orEmpty())

    fun onChatroomAdded(group: String, expectedAccount: String) {
        if (!RedPacketParser.isGroupTalker(group) || expectedAccount.isBlank()) return
        worker?.post {
            val config = settings ?: return@post
            if (!groupBaselineReady || expectedAccount != activeAccount ||
                services?.account() != expectedAccount || !knownGroups.add(group)) return@post
            if (!config.getBoolean(RedPacketSettings.KEY_BLOCK_NEW_GROUP_ENABLE,false)) return@post
            val previous = prefs.getString(RedPacketRuleConfig.KEY_BINDINGS,"").orEmpty()
            val bindings = RedPacketRuleConfig.parseBindings(previous)
            if (bindings.any { it.targetId == group }) return@post
            val next = bindings + RedPacketRuleBinding(
                RedPacketRuleConfig.bindingKey(group),group,group,false,"",false,null)
            val encoded = RedPacketRuleConfig.encodeBindings(next)
            if (!runCatching { saveBlockedBindings(expectedAccount,previous,encoded) }.getOrDefault(false) ||
                prefs.getString(RedPacketRuleConfig.KEY_BINDINGS,"") != encoded) {
                knownGroups.remove(group) // Fail closed if the disabled binding was not confirmed.
                quarantinedGroups.getOrPut(expectedAccount) { HashSet() }.add(group)
                failure("new_group_save",IllegalStateException("disabled binding not committed"))
            }
        }
    }

    private fun launchPage(p: Packet) {
        if (!active(p)) { finish(p,false,"任务已取消"); return }
        if (uiPackets.isNotEmpty()) { finish(p,false,"另一红包页面仍在处理"); return }
        if (!reserveMoney(p) || !active(p)) return
        uiPackets[p.url] = p
        val timeout = Runnable { finish(p,false,"页面处理超时，结果未知；没有切换静默领取",unknown=true) }
        p.timeout = timeout
        worker?.postDelayed(timeout,45_000L)
        main.post {
            val activity = foreground.get()
            if (!validUi(p) || activity == null || activity.isFinishing || activity.isDestroyed ||
                !activity.hasWindowFocus()) {
                worker?.post { finish(p,false,"页面模式需要前台微信；没有切换静默模式") }
                return@post
            }
            try {
                val intent = Intent(activity,pageClass!!).apply {
                    putExtra("key_native_url",p.url)
                    putExtra("key_username",p.talker)
                    putExtra("key_from_username",p.sender)
                    putExtra("key_way",0)
                    putExtra("scene_id",RedPacketParser.getLuckyMoneySceneId(p.content,p.talker,p.url))
                }
                activity.startActivity(intent)
            } catch (error: Throwable) {
                failure("page_launch",error)
                worker?.post { finish(p,false,"领取页未成功启动") }
            }
        }
    }

    private fun validUi(p: Packet): Boolean = installed && p.generation == generation.get() &&
        uiPackets[p.url] === p && services?.account() == p.account && settings?.isEnabled() == true

    private fun capturePage(activity: Activity) {
        val url = activity.intent?.getStringExtra("key_native_url") ?: return
        val p = uiPackets[url] ?: return
        val name = activity.javaClass.name
        if (!name.startsWith("com.tencent.mm.plugin.luckymoney.ui.LuckyMoney")) return
        uiActivities[url] = WeakReference(activity)
        if (name != "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNotHookReceiveUI" &&
            name != "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewReceiveUI") return
        if (clicked[activity] == true) return
        val checks = (settings?.getInt(RedPacketSettings.KEY_CHECK_TIMES,10) ?: 10).coerceIn(3,100)
        fun schedule(remaining: Int) {
            main.postDelayed({
                if (!validUi(p) || activity.isDestroyed || activity.isFinishing || clicked[activity] == true) return@postDelayed
                if (activity.hasWindowFocus()) {
                    val button = runCatching { field(activity,"o") as? Button }.getOrNull()
                    if (button != null && button.isShown && button.isAttachedToWindow && button.isEnabled &&
                        button.hasOnClickListeners()) {
                        // One observed exact host button per owned packet; no scanning unrelated controls.
                        clicked[activity] = true
                        runCatching { button.performClick() }.onFailure { failure("page_click",it) }
                        return@postDelayed
                    }
                }
                if (remaining > 1) schedule(remaining-1)
            },150L)
        }
        schedule(checks)
    }

    private fun reject(p: Packet): String? {
        val config = settings ?: return "配置不可用"
        if (RedPacketParser.isGroupTalker(p.talker) &&
            config.getBoolean(RedPacketSettings.KEY_BLOCK_NEW_GROUP_ENABLE,false) &&
            (!groupBaselineReady || p.talker !in knownGroups)) return "新群保护基线未就绪或群未确认"
        if (!config.isEnabled() || !p.rule.enabled) return "规则关闭"
        val current = RedPacketRuleResolver(config).resolve(p.talker,p.sender)
        if (!current.enabled || current.grabMode != p.rule.grabMode) return "规则已变化"
        if (current.isInQuietTime()) return "禁抢时段"
        val exclusive = RedPacketParser.getXmlParamByTag(p.content,"exclusive_recv_username").orEmpty()
        if (exclusive.isNotBlank() && exclusive != p.account) return "专属收件人不匹配"
        if (current.skipSelf && p.sender == p.account) return "自己的红包"
        val ids = setOf(p.sender,p.talker)
        fun matches(value: String) = value.split('|',',','，','\n','\r').any { it.trim() in ids }
        if (current.listMode == 1 && !matches(current.whitelist)) return "非白名单"
        if (current.listMode == 2 && matches(current.blacklist)) return "黑名单"
        val keyword = RedPacketParser.containsKeyword(p.content,current.keywords)
        if ((current.keywordMode == 1 && !keyword) || (current.keywordMode == 2 && keyword)) return "关键词规则"
        return null
    }

    private fun active(p: Packet): Boolean = installed && p.generation == generation.get() &&
        pending[key(p)] === p && services?.account() == p.account && reject(p) == null

    private fun sendReceive(p: Packet) {
        if (!active(p)) { finish(p,false,"任务已取消"); return }
        try {
            p.stage = 1
            val ctor = receive[p.union] ?: error("receive ABI unavailable")
            val request = if (p.union) ctor.newInstance(p.type,p.channel,p.id,p.url,1,"v1.0")
                else ctor.newInstance(p.type,p.channel,p.id,p.url,1,"v1.0",p.talker)
            dispatch(p,request,1)
        } catch (error: Throwable) { failure("receive",error); retry(p,1,"接收请求失败") }
    }

    private fun reserveMoney(p: Packet): Boolean {
        if (p.moneyReserved) return true
        if (!journal.reserve(p.account,p.id)) {
            finish(p,false,"此红包已保留过任务或持久去重不可用；未自动重放")
            return false
        }
        p.moneyReserved = true
        if (!active(p)) { finish(p,false,"任务已取消"); return false }
        return true
    }

    private fun sendOpen(p: Packet) {
        if (!active(p)) { finish(p,false,"任务已取消"); return }
        if (!reserveMoney(p)) return
        try {
            p.stage = 2
            val request = (open[p.union] ?: error("open ABI unavailable")).newInstance(
                p.type,p.channel,p.id,p.url,
                RedPacketParser.getXmlParamByTag(p.content,"headimgurl").orEmpty(),
                RedPacketParser.getXmlParamByTag(p.content,"sendertitle").orEmpty(),
                p.talker,"v1.0",p.timing,"")
            dispatch(p,request,2)
        } catch (error: Throwable) { failure("open",error); retry(p,2,"打开请求失败") }
    }

    private fun dispatch(p: Packet, request: Any, stage: Int) {
        if (!active(p)) { finish(p,false,"任务已取消"); return }
        owned[request] = p to stage
        val accepted = runCatching { services?.send(request) == true }.getOrElse {
            failure("dispatch",it)
            false
        }
        if (!accepted) {
            owned.remove(request)
            // A failed/unknown money submission is not evidence of rollback; never replay open.
            if (stage == 2) finish(p,false,"领取提交结果未确认；没有自动重发",unknown=true)
            else retry(p,stage,"网络队列未接受")
            return
        }
        p.timeout?.let { worker?.removeCallbacks(it) }
        val timeout = Runnable {
            if (pending[key(p)] === p && p.stage == stage) {
                if (stage == 2) finish(p,false,"领取响应超时，资金结果未知；没有自动重发",unknown=true)
                else retry(p,stage,"响应超时")
            }
        }
        p.timeout = timeout
        worker?.postDelayed(timeout,4500L)
    }

    private fun response(request: Any, stage: Int, code: Int, json: JSONObject?) {
        val owner = owned.remove(request) ?: return // Never consume an unrelated native request.
        val p = owner.first
        if (owner.second != stage || p.stage != stage || pending[key(p)] !== p) return
        if (!active(p)) { finish(p,false,"任务已取消"); return }
        val responseId = json?.optString("sendId").orEmpty().ifBlank { json?.optString("sendid").orEmpty() }
        if (responseId.isNotBlank() && responseId != p.id) { finish(p,false,"响应ID不匹配"); return }
        p.timeout?.let { worker?.removeCallbacks(it) }
        val verdict = if(stage == 1) PaymentResponsePolicy.common(code,json) else PaymentResponsePolicy.packet(code,json)
        if (verdict.state != PaymentResponsePolicy.State.CONFIRMED) {
            finish(p,false,verdict.reason,json,unknown=verdict.state != PaymentResponsePolicy.State.FAILED)
            return
        }
        val response = checkNotNull(json)
        if (stage == 1) {
            val timing = response.optString("timingIdentifier")
            if (timing.isBlank()) { finish(p,false,"红包不可领取",json); return }
            p.timing = timing
            if (p.rule.grabMode == 0) {
                // The native page owns its open action; never additionally submit a silent request.
                val timeout = Runnable { finish(p,false,"页面领取响应未确认；没有自动重发",unknown=true) }
                p.timeout = timeout
                worker?.postDelayed(timeout,45_000L)
            } else sendOpen(p)
        } else {
            // Pure policy excludes aggregate amounts, malformed statuses and interactive responses.
            val fen = checkNotNull(verdict.amountFen)
            val amount = java.math.BigDecimal.valueOf(fen,2).toPlainString()
            finish(p,true,"",response,amount)
        }
    }

    private fun retry(p: Packet, stage: Int, reason: String) {
        p.timeout?.let { worker?.removeCallbacks(it) }
        owned.entries.removeAll { it.value.first === p }
        if (!active(p)) { finish(p,false,"任务已取消"); return }
        val allowed = if (stage == 1) p.receiveAttempt++ < 2 else p.openAttempt++ < 1
        if (!allowed) { finish(p,false,reason); return }
        worker?.postDelayed({ if (stage == 1) sendReceive(p) else sendOpen(p) },500L)
    }

    private fun finish(p: Packet, success: Boolean, error: String, json: JSONObject? = null, amount: String = "", unknown: Boolean = false) {
        if (pending[key(p)] !== p) return
        pending.remove(key(p))
        p.timeout?.let { worker?.removeCallbacks(it) }
        owned.entries.removeAll { it.value.first === p }
        history[key(p)] = SystemClock.elapsedRealtime()
        trimHistory()
        uiPackets.remove(p.url,p)
        val page = uiActivities.remove(p.url)?.get()
        if (p.rule.grabMode == 0 && page != null &&
            settings?.getBoolean(RedPacketSettings.KEY_AUTO_CLOSE,false) == true) {
            main.post {
                if (p.generation == generation.get() && services?.account() == p.account && !page.isFinishing && !page.isDestroyed &&
                    page.intent?.getStringExtra("key_native_url") == p.url) page.finish()
            }
        }
        // Cancellation must not be presented as a funds failure or trigger reply/notification.
        if (p.generation == generation.get() && services?.account() == p.account) emit(p,success,amount,error,json,unknown)
    }

    private fun emit(p: Packet, success: Boolean, amount: String, error: String, json: JSONObject?, unknown: Boolean = false) {
        runCatching { onResult(PacketResult(p.talker,p.sender,p.id,p.url,amount,success,error,p.rule,json,p.account,unknown)) }
            .onFailure { failure("result",it) }
    }
    private fun key(p: Packet) = p.account + ":" + p.id
    private fun trimHistory() {
        val now = SystemClock.elapsedRealtime()
        history.entries.removeAll { now - it.value > 86_400_000L }
        while (history.size > 4096) history.remove(history.keys.first())
    }
    private fun cancelAll() {
        // Do not remove unrelated queued account-scoped baseline updates. Old task bodies
        // are invalidated by generation/pending identity, even when their timers later run.
        pending.values.forEach { it.timeout?.let { timeout -> worker?.removeCallbacks(timeout) } }
        // Cancellation does not roll back a request already handed to the host. Keep a
        // bounded terminal key so a settings toggle/message replay cannot resubmit it.
        val now = SystemClock.elapsedRealtime()
        pending.values.forEach { history[key(it)] = now }
        trimHistory()
        pending.clear(); owned.clear(); uiPackets.clear(); uiActivities.clear()
    }
    @Synchronized fun dispose() {
        retired = true
        installed = false
        generation.incrementAndGet()
        prefs.unregisterOnSharedPreferenceChangeListener(changeListener)
        if (lifecycleRegistered) context.unregisterActivityLifecycleCallbacks(lifecycle)
        lifecycleRegistered = false
        uiPackets.clear(); uiActivities.clear(); foreground.clear()
        handles.asReversed().forEach { runCatching { it.unhook() } }; handles.clear()
        worker?.removeCallbacksAndMessages(null)
        thread?.quitSafely(); thread = null; worker = null
        // Do not mutate worker-owned maps concurrently; the stopped instance is not reused.
    }
    private fun field(receiver: Any, name: String): Any? {
        var cls: Class<*>? = receiver.javaClass
        while (cls != null && cls != Any::class.java) {
            val current = cls
            val found = runCatching { current.getDeclaredField(name) }.getOrNull()
            if (found != null) return found.apply { isAccessible = true }.get(receiver)
            cls = current.superclass
        }
        return null
    }
    private fun failure(stage: String, error: Throwable) {
        if (warned.add(stage)) runCatching {
            report("payment.packet.$stage",IllegalStateException(error.javaClass.simpleName))
        }
    }
}
