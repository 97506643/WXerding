package PACKAGE.xposed

import PACKAGE.core.GroupMonitorRules as R
import io.github.libxposed.api.XposedInterface as X
import android.app.*
import android.content.*
import android.os.Handler
import android.view.*
import android.widget.TextView
import android.text.Spanned
import android.text.SpannableString
import android.text.style.UnderlineSpan
import com.tencent.mm.pluginsdk.ui.span.z0
import com.tencent.mm.ui.widget.MMNeat7extView
import com.tencent.mm.storage.*
import java.lang.reflect.Executable
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private var checks = 0
private fun ck(value: Boolean, reason: String) { check(value) { "case $checks: $reason" }; checks++ }
private class Engine : X {
    val hooks = linkedMapOf<String, X.Hooker>()
    override fun hook(e: Executable): X.HookBuilder = object : X.HookBuilder {
        var id = ""
        override fun setId(value: String): X.HookBuilder { id = value; return this }
        override fun intercept(h: X.Hooker): X.HookHandle {
            hooks[id] = h
            return object : X.HookHandle { override fun unhook() { hooks.remove(id) } }
        }
    }
}
private class Call(val arguments: List<Any?>, val owner: Any?, val action: () -> Any?) : X.Chain {
    var calls = 0
    override fun getArgs() = arguments
    override fun getThisObject() = owner
    override fun proceed(): Any? { calls++; return action() }
    override fun proceed(a: Array<Any?>) = proceed()
}
private fun drain(runtime: GroupMonitorRuntime) {
    val field = runtime.javaClass.getDeclaredField("executor").apply { isAccessible = true }
    (field.get(runtime) as ThreadPoolExecutor).submit {}.get(5, TimeUnit.SECONDS)
}
private fun hash(text: String) = java.security.MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
private const val MEMBER = "hsmayanlong"
private const val ROOM = "group@chatroom"
private val legacy = R.PREFIX + "A（$MEMBER）已离开群聊"
private fun message(source: String = legacy, id: Long = 700) = MSG().apply {
    field_msgId = id; field_msgSvrId = 0; field_type = 10000; field_isSend = 0
    field_talker = ROOM; field_content = source
}
private fun persist(host: Application, msg: MSG) {
    host.disk.values[hash("me") + ":" + msg.field_msgId] =
        "${System.currentTimeMillis()}|${msg.field_talker}|$MEMBER|${hash(msg.field_content)}"
}
private fun spans(label: MMNeat7extView) = (label.a() as? Spanned)
    ?.getSpans(0, label.a().length, z0::class.java).orEmpty()
private var rc32Negative = false
private fun decorated(label: MMNeat7extView, name: String = if (rc32Negative) MEMBER else "A", rename: Boolean = false): Boolean {
    val text = label.a() as? Spanned ?: return false
    val span = spans(label).singleOrNull() ?: return false
    val underline = text.getSpans(0, text.length, UnderlineSpan::class.java).singleOrNull() ?: return false
    val start = text.getSpanStart(span); val end = text.getSpanEnd(span)
    return start >= 0 && end > start && text.subSequence(start, end).toString() == name &&
        (rc32Negative || start == (if (rename) 0 else 1) && end == start + name.length &&
            (if (rename) text.toString().startsWith(name + "修改群昵称为") else text.toString() == "“$name”退群了")) &&
        text.getSpanStart(underline) == start && text.getSpanEnd(underline) == end
}
private class Render(val msg: MSG, val bindHook: X.Hooker) {
    val activity = Activity()
    val context = ContextWrapper(ContextWrapper(activity))
    val body = ViewGroup(context)
    val label = MMNeat7extView(context).apply { id = CONTENTID }
    val nativeHolder = NATIVEHOLDER().apply { convertView = body; b = label; c = body }
    val wrapper = WRAPPER().apply { d = NATIVEROW().apply { b = msg } }
    init { body.addView(label); body.tag = nativeHolder; native(msg.field_content) }
    fun native(value: CharSequence) { label.c(value, TextView.BufferType.SPANNABLE, null) }
    fun call(action: () -> Any? = { "native-result" }) = Call(
        listOf(nativeHolder, wrapper.d.a, wrapper, msg.field_content), BINDOWNER(), action)
    fun bind(action: () -> Any? = { "native-result" }) {
        val call = call(action)
        ck(bindHook.intercept(call) == "native-result" && call.calls == 1, "native binder once, result preserved")
    }
    fun frame(): Boolean { label.measure(); label.observer.dispatch(); return label.drawBody() }
}
private fun candidate(runtime: GroupMonitorRuntime, label: View): Any {
    val field = runtime.javaClass.getDeclaredField("bound").apply { isAccessible = true }
    return (field.get(runtime) as Map<*, *>)[label]!!
}
private fun reapply(runtime: GroupMonitorRuntime, row: Render) {
    val pending = candidate(runtime, row.label)
    runtime.javaClass.getDeclaredMethod("applyOwned", pending.javaClass).apply { isAccessible = true }.invoke(runtime, pending)
}

fun main(args: Array<String>) {
    // Keep this shared fixture compatible with immutable RC32 Rules: the negative never calls any RC34-only API.
    rc32Negative = args.singleOrNull() == "negative-rc32"
    val host = Application(); val prefs = MemoryPrefs().apply { enabled = true }
    val msg = message(); persist(host, msg)
    val stored = HashMap(host.disk.values)
    val engine = Engine(); val runtime = GroupMonitorRuntime(engine, host, prefs) { _, _ -> }
    runtime.install(ClassLoader.getSystemClassLoader()); drain(runtime); Handler.flush()
    val bind = engine.hooks.getValue("blackearstud.group_monitor.own_system_tip")
    val rows = mutableListOf<Render>()
    fun row() = Render(message(), bind).also { rows += it }
    val dbBefore = LOCATOR.service.db.calls
    val first = row(); first.bind()
    ck(decorated(first.label), "known ledger decorated immediately after native binder")
    val firstSpan = spans(first.label).single(); val writes = first.label.setterCalls
    first.label.measure()
    ck(first.label.measured && !first.label.layoutDirty, "measure creates native neat layout")
    first.label.observer.dispatch(); val bodyVisible = first.label.drawBody()
    if (rc32Negative) {
        ck(!bodyVisible && first.label.blankDraws == 1 && first.label.bodyDraws == 0,
            "specific RC32 negative: just-measured body blank on first draw")
        ck(first.label.setterCalls == writes + 1 && first.label.settersInTraversal == 1 &&
            first.label.layoutDirty && !first.label.measured, "specific RC32 negative: pre-draw setter cleared layout")
        ck(Handler.queued() == 0, "negative is inline setter, not queued repair")
        println("DETECTED RC32 blank-first-draw $checks assertions")
        return
    }
    ck(bodyVisible && first.label.blankDraws == 0 && first.label.bodyDraws == 1, "known ledger first draw has visible body")
    ck(first.label.setterCalls == writes && first.label.settersInTraversal == 0, "valid first pre-draw never calls native setter")
    ck(spans(first.label).single() === firstSpan && Handler.queued() == 0, "valid decoration preserves own span without repair post")
    repeat(3) { reapply(runtime, first) }
    ck(first.label.setterCalls == writes && spans(first.label).single() === firstSpan && first.label.measured,
        "actual applyOwned idempotent with exact text, own span, underline and ranges retained")
    // A copied spannable must retain own span identity, as the actual native factory does.
    val copy = row(); copy.bind(); val offered = spans(copy.label).single(); val textBefore = copy.label.a()
    copy.native(textBefore)
    ck(copy.label.a() !== textBefore && spans(copy.label).single() === offered && !copy.label.measured,
        "native SPANNABLE factory copies even identical text and retains span identities")
    val copiedWrites = copy.label.setterCalls
    reapply(runtime, copy)
    ck(copy.label.setterCalls == copiedWrites && spans(copy.label).single() === offered,
        "idempotence accepts exact copied native spannable")
    ck(copy.frame(), "native text copy receives fresh measure before draw")
    for (defect in listOf("missing underline", "moved underline", "moved own span", "foreign own span")) {
        val damaged = row(); damaged.bind()
        val text = damaged.label.a() as SpannableString
        val span = spans(damaged.label).single()
        val underline = text.getSpans(0, text.length, UnderlineSpan::class.java).single()
        when (defect) {
            "missing underline" -> text.removeSpan(underline)
            "moved underline" -> text.setSpan(underline, 0, 1, 33)
            "moved own span" -> text.setSpan(span, 0, 1, 33)
            else -> { val start = text.getSpanStart(span); val end = text.getSpanEnd(span)
                text.removeSpan(span); text.setSpan(z0(), start, end, 33) }
        }
        val before = damaged.label.setterCalls
        reapply(runtime, damaged)
        ck(damaged.label.setterCalls == before + 1 && decorated(damaged.label), "$defect prevents false idempotence")
        ck(damaged.frame() && damaged.label.settersInTraversal == 0, "$defect repair outside traversal draws after measure")
    }
    // Both native overwrite and native span stripping leave the same visible characters.
    for (replacement in listOf(legacy, R.presentation(legacy, MEMBER)!!.text)) {
        val repair = row(); repair.bind(); val old = spans(repair.label).single()
        repair.native(replacement); repair.label.measure()
        val before = repair.label.setterCalls; val posts = Handler.posts
        repair.label.observer.dispatch()
        ck(repair.label.setterCalls == before && repair.label.settersInTraversal == 0,
            "pre-draw inspection is read-only after native overwrite/span loss")
        ck(Handler.queued() == 1 && Handler.posts == posts + 1, "missing retained span posts exactly one deferred repair")
        ck(repair.label.drawBody() && repair.label.blankDraws == 0, "native overwrite first frame remains visible before repair")
        repeat(6) { repair.label.observer.dispatch() }
        ck(Handler.queued() == 1 && Handler.posts == posts + 1, "repeated pre-draw cannot create post storm")
        Handler.flush()
        ck(repair.label.setterCalls == before + 1 && repair.label.layoutDirty && !repair.label.measured,
            "queued repair setter runs outside traversal and requests next measure")
        ck(decorated(repair.label) && spans(repair.label).single() !== old, "deferred repair restores current owned identity")
        ck(repair.frame() && repair.label.blankDraws == 0 && repair.label.measures == 2,
            "next traversal measures repaired native layout before drawing")
        repeat(3) { repair.label.observer.dispatch(); Handler.flush() }
        ck(repair.label.setterCalls == before + 1 && Handler.queued() == 0, "repair is bounded after successful restoration")
    }
    for (guard in listOf("rebind", "off", "detach", "page", "account", "expired", "holder", "message")) {
        val stale = row(); stale.bind(); stale.native(legacy); stale.label.measure(); stale.label.observer.dispatch()
        ck(Handler.queued() == 1, "$guard: queued repair exists")
        val captured = Handler.snapshot().single()
        when (guard) {
            "rebind" -> stale.bind { stale.native("unrelated current row"); "native-result" }
            "off" -> prefs.toggle(false)
            "detach" -> stale.label.attached = false
            "page" -> stale.wrapper.d.a.talker = "other@chatroom"
            "account" -> ACCOUNT.account = "another"
            "expired" -> candidate(runtime, stale.label).let {
                it.javaClass.getDeclaredField("at").apply { isAccessible = true }.setLong(it, System.currentTimeMillis() - 10_100)
            }
            "holder" -> stale.nativeHolder.b = MMNeat7extView(stale.context)
            "message" -> stale.wrapper.d.b = message()
        }
        val before = stale.label.setterCalls
        // Simulate an already-dequeued old Runnable too: removeCallbacks alone is insufficient.
        captured.run(); Handler.flush()
        ck(stale.label.setterCalls == before && spans(stale.label).isEmpty(), "$guard: stale queued candidate never renders")
        ck(stale.label.settersInTraversal == 0 && Handler.queued() == 0, "$guard: no traversal setter or successor post")
        if (guard == "rebind") ck(Handler.removals > 0, "rebinding removes pending callback")
        if (guard == "off") { prefs.toggle(true); Handler.flush() }
        ACCOUNT.account = "me"
    }
    val rejected = row(); rejected.label.dropSpans = true; rejected.bind()
    val rejectedWrites = rejected.label.setterCalls
    ck(!decorated(rejected.label), "native setter drop-spans failure is modeled")
    ck(rejected.frame() && Handler.queued() == 1, "unretained span has visible first frame and one deferred retry")
    Handler.flush()
    repeat(5) { ck(rejected.frame(), "native rejecting spans still draws visible body"); Handler.flush() }
    ck(rejected.label.setterCalls == rejectedWrites + 1 && Handler.queued() == 0,
        "persistent native span rejection cannot cause repeated repair loop")
    val throwing = row(); val original = IllegalStateException("native-binder-failure")
    val call = throwing.call { throw original }
    try { bind.intercept(call); error("binder error swallowed") }
    catch (error: IllegalStateException) { ck(error === original && call.calls == 1, "binder error propagates unchanged exactly once") }
    // A private ledger load finishing after pre-draw queues ordinary completion off traversal.
    val raceHost = Application(); persist(raceHost, msg)
    raceHost.disk.readEntered = CountDownLatch(1); raceHost.disk.allowRead = CountDownLatch(1)
    val raceEngine = Engine(); val racePrefs = MemoryPrefs().apply { enabled = true }
    val raceRuntime = GroupMonitorRuntime(raceEngine, raceHost, racePrefs) { _, _ -> }
    raceRuntime.install(ClassLoader.getSystemClassLoader())
    ck(raceHost.disk.readEntered.await(2, TimeUnit.SECONDS), "ledger disk read blocked deterministically")
    val race = Render(message(), raceEngine.hooks.getValue("blackearstud.group_monitor.own_system_tip")); rows += race
    race.bind(); val beforeLedger = race.label.setterCalls
    ck(spans(race.label).isEmpty() && race.frame(), "pending ownership first frame stays plain and visible")
    ck(Handler.queued() == 0 && race.label.setterCalls == beforeLedger, "unready ledger pre-draw neither writes nor posts")
    raceHost.disk.allowRead.countDown(); drain(raceRuntime)
    ck(Handler.queued() == 1 && race.label.setterCalls == beforeLedger, "ledger completion queued rather than invoked inline")
    Handler.flush()
    ck(decorated(race.label) && race.label.setterCalls == beforeLedger + 1 && race.label.settersInTraversal == 0,
        "queued ledger completion decorates outside traversal")
    ck(race.frame() && race.label.blankDraws == 0, "ledger completion receives fresh measure before visible draw")
    ck(rows.all { it.activity.opened.isEmpty() }, "no navigation used by render timing regression")
    ck(LOCATOR.service.db.calls == dbBefore && host.disk.values == stored && msg.field_content == legacy,
        "render tests do not insert/send messages or rewrite ownership/source")
    ck(rows.all { it.label.settersInTraversal == 0 }, "every positive scenario avoids setters during traversal")
    // New stored departures and renames use their final plain-text grammar without PREFIX.
    // No new Rules API is called here: the same test still compiles with immutable RC32 for its early negative return.
    val modernHost = Application()
    val modernSources = listOf("“昵称😀”退群了" to false, "旧昵称修改群昵称为新昵称" to true)
    val modernMessages = modernSources.mapIndexed { index, (source, _) -> message(source, 900L + index).also { persist(modernHost, it) } }
    val modernDisk = HashMap(modernHost.disk.values)
    val modernEngine = Engine(); val modernRuntime = GroupMonitorRuntime(modernEngine, modernHost, prefs) { _, _ -> }
    modernRuntime.install(ClassLoader.getSystemClassLoader()); drain(modernRuntime); Handler.flush()
    for ((index, msg) in modernMessages.withIndex()) {
        val isRename = modernSources[index].second; val name = if (isRename) "旧昵称" else "昵称😀"
        val modern = Render(msg, modernEngine.hooks.getValue("blackearstud.group_monitor.own_system_tip"))
        modern.bind(); ck(decorated(modern.label, name, isRename), "new stored grammar has exact name-only range")
        val modernWrites = modern.label.setterCalls
        ck(modern.frame() && modern.label.setterCalls == modernWrites && modern.label.settersInTraversal == 0 && Handler.queued() == 0,
            "new departure/rename first draw remains visible and idempotent")
        val modernRepair = Render(msg, modernEngine.hooks.getValue("blackearstud.group_monitor.own_system_tip"))
        modernRepair.bind(); modernRepair.native(msg.field_content); modernRepair.label.measure()
        val overwrittenWrites = modernRepair.label.setterCalls
        modernRepair.label.observer.dispatch()
        ck(modernRepair.label.setterCalls == overwrittenWrites && modernRepair.label.drawBody() && Handler.queued() == 1,
            "new grammar native overwrite also queues repair without blank first frame")
        Handler.flush()
        ck(decorated(modernRepair.label, name, isRename) && modernRepair.label.setterCalls == overwrittenWrites + 1 && modernRepair.frame() &&
            modernRepair.label.settersInTraversal == 0 && modernRepair.label.blankDraws == 0, "new grammar deferred repair measures before next body draw")
    }
    ck(modernHost.disk.values == modernDisk && LOCATOR.service.db.calls == dbBefore,
        "new stored grammar timing never rewrites ledger or accesses insertion API")
    println("PASS $checks render timing assertions; queued JVM native-layout model, not Android rendering")
}
