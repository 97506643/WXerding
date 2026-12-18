package PACKAGE.xposed

import PACKAGE.core.GroupMonitorRules as R
import io.github.libxposed.api.XposedInterface as X
import android.app.*
import android.content.*
import android.view.*
import android.widget.*
import android.text.Spanned
import android.text.SpannableString
import android.text.style.ClickableSpan
import android.text.style.UnderlineSpan
import com.tencent.mm.pluginsdk.ui.span.z0
import com.tencent.neattextview.textview.view.NeatTextView as NativeView
import com.tencent.mm.ui.widget.MMNeat7extView
import com.tencent.mm.storage.*
import java.lang.reflect.Executable
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private var checks = 0
private fun ck(value: Boolean, why: String) { check(value) { "case $checks: $why" }; checks++ }
private class Engine : X {
    val hooks = linkedMapOf<String, X.Hooker>()
    val targets = linkedMapOf<String, Executable>()
    override fun hook(e: Executable): X.HookBuilder = object : X.HookBuilder {
        var id = ""
        override fun setId(value: String): X.HookBuilder { id = value; return this }
        override fun intercept(h: X.Hooker): X.HookHandle {
            hooks[id] = h; targets[id] = e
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
    val f = runtime.javaClass.getDeclaredField("executor").apply { isAccessible = true }
    (f.get(runtime) as ThreadPoolExecutor).submit {}.get(5, TimeUnit.SECONDS)
}
private fun hash(text: String) = java.security.MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
private var baselineProbe = false
// The native widget deliberately has no getText/setText, MovementMethod, or linksClickable APIs.
private var NativeView.text: CharSequence
    get() = a()
    set(value) { (this as MMNeat7extView).c(value, TextView.BufferType.SPANNABLE, true) }
private fun spans(label: NativeView) = (label.text as? Spanned)
    ?.getSpans(0, label.text.length, ClickableSpan::class.java).orEmpty()
private fun anchors(label: NativeView) = spans(label).map {
    val text = label.text as Spanned
    text.subSequence(text.getSpanStart(it), text.getSpanEnd(it)).toString()
}
private fun plain(label: NativeView) = spans(label).isEmpty()
private lateinit var clickEngine: Engine
private fun click(span: ClickableSpan, widget: View, engine: Engine = clickEngine): Call {
    ck(span is z0, "owned span has exact native z0 type required by fallback dispatch")
    val native = span as z0
    val originalCalls = native.originalCalls
    val call = Call(listOf(widget), native) { native.onClick(widget); null }
    engine.hooks.getValue("blackearstud.group_monitor.profile_link").intercept(call)
    ck(call.calls == 0 && native.originalCalls == originalCalls, "owned span never invokes native href callback")
    return call
}
private fun nativeTouch(label: NativeView, engine: Engine = clickEngine, fallback: Boolean = false): Int {
    val text = (if (fallback) label.wrappedTextView.text else label.text) as Spanned
    val span = text.getSpans(0, text.length, z0::class.java).single()
    val before = label.nativeTouches
    label.dispatchAt(text.getSpanStart(span), fallback) { native, widget -> click(native, widget, engine) }
    ck(label.nativeTouches == before + 1, "native z0-only touch dispatch invoked once")
    return label.nativeTouches
}
private const val MEMBER = "hsmayanlong"
private const val ROOM = "group@chatroom"
private val legacy = R.PREFIX + "A（$MEMBER）已离开群聊"
private fun message(text: String = legacy, id: Long = 700) = MSG().apply {
    field_msgId = id; field_msgSvrId = 0; field_type = 10000; field_isSend = 0
    field_talker = ROOM; field_content = text
}
private fun persist(host: Application, msg: MSG, member: String = MEMBER, account: String = "me") {
    host.disk.values[hash(account) + ":" + msg.field_msgId] =
        "${System.currentTimeMillis()}|${msg.field_talker}|$member|${hash(msg.field_content)}"
}
private class Render(val msg: MSG, val bindHook: X.Hooker) {
    val activity = Activity()
    val context = ContextWrapper(ContextWrapper(activity))
    val outer = ViewGroup(context)
    val body = ViewGroup(context)
    val label = MMNeat7extView(context).apply { id = CONTENTID }
    val nativeHolder = NATIVEHOLDER().apply { convertView = body; b = label; c = body }
    val holder = HOLDER().apply { itemView = outer }
    val wrapper = WRAPPER().apply { d = NATIVEROW().apply { b = msg } }
    init { outer.addView(body); body.addView(label); body.tag = nativeHolder; outer.tag = nativeHolder; label.text = msg.field_content }
    fun bind(action: () -> Unit = {}) {
        val arguments = if (baselineProbe) listOf(holder, wrapper, 0, 0, false, emptyList<Any>())
            else listOf(nativeHolder, wrapper.d.a, wrapper, msg.field_content)
        val c = Call(arguments, if (baselineProbe) GENERICOWNER() else BINDOWNER()) { action(); null }
        bindHook.intercept(c)
        ck(c.calls == 1, "native leaf binder proceeds exactly once")
    }
    fun link() = spans(label).single()
}

// PRESENTATION_BEGIN
private fun rulesPresentation() {
    fun presentation(source: String, member: String = MEMBER, personalName: String? = null): R.Presentation {
        val result = R.presentation(source, member, personalName)
        ck(result != null, "recognized owned event presentation: $source")
        return result!!
    }
    fun anchor(source: String, member: String = MEMBER): String {
        val p = presentation(source, member)
        ck(p.idStart >= 0 && p.idEnd <= p.text.length && p.idEnd > p.idStart, "valid presentation range")
        return p.text.substring(p.idStart, p.idEnd)
    }
    val upgraded = presentation(legacy)
    ck(upgraded.text == "“A”退群了" && upgraded.idStart == 1 && upgraded.idEnd == 2 && anchor(legacy) == "A",
        "legacy departure displays only quoted nickname and anchors only the inner name")
    val modern = R.Event("me", ROOM, MEMBER, "A", null, 1).text()
    ck(modern == "“A”退群了" && anchor(modern) == "A", "new departure has neither monitor prefix nor WeChat ID label")
    for (name in listOf("", MEMBER)) {
        val text = R.Event("me", ROOM, MEMBER, name, null, 2).text()
        val p = presentation(text)
        ck(p.text == "“$MEMBER”退群了", "raw username fallback appears once and only as the chosen name")
        ck(anchor(text) == MEMBER && p.idStart == 1 && p.idEnd == 1 + MEMBER.length, "raw fallback inner-name range")
    }
    val oldFallback = R.PREFIX + "$MEMBER（$MEMBER）已离开群聊"
    ck(anchor(R.PREFIX + "微信 ID：${MEMBER}已离开群聊") == MEMBER, "legacy standalone ID accepts no separator space")
    ck(presentation(oldFallback).text == "“$MEMBER”退群了", "legacy duplicated raw-ID fallback collapses")
    ck(presentation(oldFallback, personalName = "个人微信名").text == "“个人微信名”退群了",
        "confirmed legacy raw-ID fallback may resolve a personal WeChat name")
    val likeName = "nickname（$MEMBER）"
    val like = R.Event("me", ROOM, MEMBER, likeName, null, 3).text()
    val likeP = presentation(like)
    ck(likeP.text.substring(likeP.idStart, likeP.idEnd) == likeName && likeP.idStart == 1 &&
        likeP.idEnd == 1 + likeName.length, "ID-looking nickname is linked as the whole name, not an internal ID fragment")
    val oldRename = R.PREFIX + "A（$MEMBER）将群昵称由“A”改为“B”"
    val newRename = R.Event("me", ROOM, MEMBER, "A", "B", 4).text()
    ck(newRename == "A修改群昵称为B" && presentation(oldRename).text == "A修改群昵称为B" &&
        anchor(oldRename) == "A" && anchor(newRename) == "A",
        "legacy and new rename show exact old-name modification text and link only the old nickname")
    val difficult = "N（u）将群昵称由“a”改为“b”"
    val difficultLegacy = R.PREFIX + difficult + "（u）将群昵称由“$difficult”改为“z”"
    val difficultNew = R.Event("me", ROOM, "u", difficult, "z", 5).text()
    for (source in listOf(difficultLegacy, difficultNew)) {
        val p = presentation(source, "u")
        ck(p.text == difficult + "修改群昵称为z" && p.text.substring(p.idStart, p.idEnd) == difficult &&
            p.idStart == 0 && p.idEnd == difficult.length,
            "ID- and rename-shaped fragments cannot steal the whole old-nickname anchor")
        ck(difficult in p.text, "rename presentation preserves difficult old nickname")
    }
    for (name in listOf("A<name>&\"'", "昵称“星”🍵😀", "literal &lt;name&gt;", "“昵称”退群了")) {
        val escaped = R.Event("me", ROOM, MEMBER, name, null, 5).text()
        val p = presentation(escaped)
        ck(p.text == "“$name”退群了" && anchor(escaped) == name && p.idStart == 1 && p.idEnd == 1 + name.length,
            "XML, quotes, emoji and grammar-shaped nicknames decode once with exact inner-name range")
    }
    ck(R.presentation(legacy, "wxid_$MEMBER") == null && R.presentation(legacy, "someone_else") == null,
        "legacy source must match the raw member in caller ledger context")
    ck(R.presentation("ordinary A（$MEMBER）已离开群聊", MEMBER) == null, "ordinary legacy-like text lacks own prefix")
    for (raw in listOf("a", MEMBER, "wxid_existing", "old.name-1")) {
        val text = R.Event("me", ROOM, raw, "A", null, 9).text()
        ck(anchor(text, raw) == "A", "departure nickname stays distinct from raw ledger member: $raw")
    }
}
// PRESENTATION_END

fun main(args: Array<String>) {
    baselineProbe = args.singleOrNull() == "baseline-negative"
    val host = Application(); val prefs = MemoryPrefs().apply { enabled = true }
    val old = message(); persist(host, old)
    val stored = HashMap(host.disk.values)
    val engine = Engine(); val logs = mutableListOf<String>()
    val runtime = GroupMonitorRuntime(engine, host, prefs) { s, _ -> logs += s }
    runtime.install(ClassLoader.getSystemClassLoader()); drain(runtime)
    ck(engine.hooks.size == (if (baselineProbe) 2 else 3), "only native room/leaf and narrow profile span hooks")
    if (!baselineProbe) clickEngine = engine
    val bind = engine.hooks.getValue("blackearstud.group_monitor.own_system_tip")
    val db = LOCATOR.service.db
    val initialDbCalls = db.calls
    val first = Render(old, bind)
    ck(!TextView::class.java.isAssignableFrom(first.label.javaClass), "actual native content is a View, never a TextView")
    ck(first.outer.tag === first.nativeHolder, "exact native generic holder tag is directly on itemView")
    first.bind()
    if (baselineProbe) {
        ck(plain(first.label), "immutable baseline misses native nonTextView content despite correct direct holder tag")
        println("DETECTED native nonTextView regression against immutable baseline ($checks checks)")
        return
    }
    ck(anchors(first.label) == listOf("A"), "native leaf first bind links only confirmed legacy nickname")
    val leaf = engine.targets.getValue("blackearstud.group_monitor.own_system_tip")
    ck(leaf.declaringClass.name == "BINDOWNER" && leaf.name == "LEAFMETHOD" && leaf.parameterCount == 4,
        "narrow exact native leaf hooked, no global widget setter/touch hooks")
    ck(first.label.text.toString() == "“A”退群了", "old persisted departure is upgraded to exact nickname-only display")
    ck(old.field_content == legacy && host.disk.values == stored && db.calls == initialDbCalls,
        "legacy render never rewrites message, disk ledger, or database")
    val saved = first.link(); nativeTouch(first.label)
    val intent = first.activity.opened.single()
    ck(intent.target == com.tencent.mm.plugin.profile.ui.ContactInfoUI::class.java, "explicit same-host profile target")
    ck(intent.extras["Contact_User"] == MEMBER && intent.extras["Contact_ChatRoomId"] == ROOM,
        "wrapped Activity gets raw username and room")
    ck(intent.extras["Contact_Scene"] == 14 && intent.extras["Contact_RoomMember"] == true &&
        intent.extras["CONTACT_INFO_UI_SOURCE"] == 8 && intent.extras["room_name"] == ROOM,
        "profile receives exact group-member scene and source extras")
    ck(!intent.extras.containsKey("Is_RoomOwner"), "never fabricate room ownership")
    val paint = android.text.TextPaint(); saved.updateDrawState(paint)
    val underline = (first.label.text as Spanned).getSpans(0, first.label.text.length, UnderlineSpan::class.java).single()
    underline.updateDrawState(paint)
    ck(paint.color == 0xFF397CC6.toInt() && paint.isUnderlineText, "native z0 color plus independent underline span")
    val styled = first.label.text as Spanned
    ck(styled.getSpanStart(underline) == styled.getSpanStart(saved) && styled.getSpanEnd(underline) == styled.getSpanEnd(saved),
        "underline covers only exact inner nickname range")
    ck(styled.getSpanStart(saved) == 1 && styled.getSpanEnd(saved) == 2 &&
        styled.subSequence(0, 1).toString() == "“" && styled.subSequence(2, styled.length).toString() == "”退群了",
        "quotes and departure suffix are outside both blue click span and underline")
    ck(!first.label.wrappedTextView.isAttachedToWindow && first.label.wrappedTextView.parent == null,
        "native fallback proxy is detached and outside child hierarchy")
    nativeTouch(first.label, fallback = true)
    ck(first.activity.opened.size == 2 && first.activity.opened.last().extras["Contact_User"] == MEMBER,
        "native fallback dispatch via exact wrapped TextView opens same member once")
    val unrelatedProxy = TextView(first.context).apply { text = first.label.wrappedTextView.text }
    click(saved, unrelatedProxy)
    ck(first.activity.opened.size == 2, "copied spans on unrelated TextView cannot impersonate native proxy")
    val nativeHook = engine.targets.getValue("blackearstud.group_monitor.profile_link")
    ck(nativeHook.declaringClass == z0::class.java && nativeHook.name == "onClick", "exact native z0 click hook")
    val foreign = z0()
    val foreignCall = Call(listOf(first.label), foreign) { foreign.onClick(first.label); "native-result" }
    ck(engine.hooks.getValue("blackearstud.group_monitor.profile_link").intercept(foreignCall) == "native-result" &&
        foreignCall.calls == 1 && foreign.originalCalls == 1, "unowned native z0 proceeds exactly once with result")
    foreign.throwOriginal = true
    val throwing = Call(listOf(first.label), foreign) { foreign.onClick(first.label); null }
    try { engine.hooks.getValue("blackearstud.group_monitor.profile_link").intercept(throwing); error("native error swallowed") }
    catch (error: IllegalStateException) { ck(error.message == "native-span-original" && throwing.calls == 1,
        "unowned native exception propagates with no retry") }
    val opened = first.activity.opened.size
    fun blocked(why: String, before: () -> Unit, after: () -> Unit) {
        before(); click(saved, first.label); ck(first.activity.opened.size == opened, why); after()
    }
    blocked("account switched", { ACCOUNT.account = "other" }, { ACCOUNT.account = "me" })
    blocked("current chatting page mismatch", { first.wrapper.d.a.talker = "other@chatroom" }, { first.wrapper.d.a.talker = ROOM })
    blocked("hidden widget", { first.label.shown = false }, { first.label.shown = true })
    blocked("detached widget", { first.label.attached = false }, { first.label.attached = true })
    blocked("disabled widget", { first.label.enabled = false }, { first.label.enabled = true })
    blocked("missing window token", { first.label.token = null }, { first.label.token = Any() })
    blocked("unfocused wrapped Activity", { first.activity.focused = false }, { first.activity.focused = true })
    blocked("finishing Activity", { first.activity.finishing = true }, { first.activity.finishing = false })
    blocked("destroyed Activity", { first.activity.destroyed = true }, { first.activity.destroyed = false })
    blocked("wrapper message reused", { first.wrapper.d.b = message(id = 999) }, { first.wrapper.d.b = old })
    blocked("native holder content field reused", { first.nativeHolder.b = MMNeat7extView(first.context) },
        { first.nativeHolder.b = first.label })
    blocked("native content detached from current root", { first.body.removeView(first.label) }, { first.body.addView(first.label) })
    blocked("native root field reused", { first.nativeHolder.c = ViewGroup(first.context) },
        { first.nativeHolder.c = first.body })
    blocked("native root tag reused", { first.body.tag = Any() }, { first.body.tag = first.nativeHolder })
    blocked("native digest changed", { old.field_content += "tamper" }, { old.field_content = legacy })
    blocked("native room changed", { old.field_talker = "other@chatroom" }, { old.field_talker = ROOM })
    blocked("native server ID changed", { old.field_msgSvrId = 1 }, { old.field_msgSvrId = 0 })
    blocked("actual label changed after bind", { first.label.text = "unrelated" }, { first.label.text = "unrelated" })
    val wrongWidget = MMNeat7extView(first.context); wrongWidget.text = first.label.text
    click(saved, wrongWidget); ck(first.activity.opened.size == opened, "copied span cannot click another native widget")
    val disabled = Render(old, bind); disabled.bind(); val offSpan = disabled.link()
    prefs.toggle(false); click(offSpan, disabled.label)
    ck(disabled.activity.opened.isEmpty() && plain(disabled.label), "off revokes old native spans")
    prefs.toggle(true)
    val normalized = Render(old, bind)
    normalized.label.text = legacy.replace("] ", "]\u00A0")
    normalized.bind(); ck(anchors(normalized.label) == listOf("A"), "native prefix whitespace normalization preserves confirmed legacy link")
    val decoy = Render(old, bind)
    val otherText = TextView(decoy.context).apply { text = legacy }; decoy.body.addView(otherText)
    decoy.bind()
    ck(anchors(decoy.label) == listOf("A") && (otherText.text as? Spanned)?.getSpans(0, otherText.text.length, ClickableSpan::class.java).orEmpty().isEmpty(),
        "narrow native holder field selected while unrelated TextView remains untouched")
    val outside = Render(old, bind)
    outside.nativeHolder.b = MMNeat7extView(outside.context).apply { id = CONTENTID; text = legacy }
    outside.bind(); ck(plain(outside.label) && plain(outside.nativeHolder.b), "content field outside current root rejected")
    val wrongVisible = Render(old, bind); wrongVisible.label.text = legacy.replace("A（", "Bogus（"); wrongVisible.bind()
    ck(plain(wrongVisible.label), "owned source cannot authorize different actual nickname")
    ACCOUNT.account = "another"
    val wrongAccount = Render(old, bind); wrongAccount.bind()
    ck(plain(wrongAccount.label) && wrongAccount.label.text.toString() == legacy, "ledger account mismatch cannot upgrade legacy display")
    ACCOUNT.account = "me"
    for ((msg, why) in listOf(message(id = 701) to "unknown localId", message(legacy + "tamper") to "digest mismatch",
        message().apply { field_talker = "other@chatroom" } to "room mismatch",
        message().apply { field_msgSvrId = 1 } to "server row", message().apply { field_isSend = 1 } to "outgoing row")) {
        val row = Render(msg, bind); row.bind(); ck(plain(row.label), "$why stays plain")
    }
    val reused = Render(old, bind); reused.bind(); val stale = reused.link()
    reused.bind { reused.label.text = "unrelated current row" }; click(stale, reused.label)
    ck(plain(reused.label) && reused.activity.opened.isEmpty(), "native row reuse removes old decoration")
    val repair = Render(old, bind); repair.bind(); val staleRender = repair.link()
    repair.label.text = legacy
    repair.label.observer.draw()
    ck(anchors(repair.label) == listOf("A") && repair.label.observer.listeners.isEmpty(), "single pre-draw repairs native text replacement then removes observer")
    click(staleRender, repair.label); ck(repair.activity.opened.isEmpty(), "replaced span instance inert")
    nativeTouch(repair.label); ck(repair.activity.opened.size == 1, "native touch dispatch opens repaired current span")
    val dropped = Render(old, bind); dropped.label.dropSpans = true; dropped.bind()
    ck(plain(dropped.label) && dropped.label.offeredSpan != null, "fixture drops the offered native span during setter readback")
    click(dropped.label.offeredSpan, dropped.label)
    ck(dropped.activity.opened.isEmpty() && logs.any { "span_not_retained" in it }, "readback failure keeps dropped owned identity inert")
    val relocated = Render(old, bind); relocated.label.relocateSpans = true; relocated.bind()
    ck(anchors(relocated.label) != listOf("A"), "fixture relocates retained span away from actual inner nickname")
    nativeTouch(relocated.label); nativeTouch(relocated.label, fallback = true)
    ck(relocated.activity.opened.isEmpty(), "setter readback rejects wrong span range through both native dispatch paths")
    val movedOuter = Render(old, bind); movedOuter.bind(); val movedOuterSpan = movedOuter.link()
    (movedOuter.label.text as SpannableString).setSpan(movedOuterSpan, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    nativeTouch(movedOuter.label)
    ck(movedOuter.activity.opened.isEmpty(), "already-confirmed span moved on outer content rejects click")
    val movedProxy = Render(old, bind); movedProxy.bind(); val movedProxySpan = movedProxy.link()
    val shiftedProxy = SpannableString(movedProxy.label.wrappedTextView.text)
    shiftedProxy.setSpan(movedProxySpan, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    movedProxy.label.wrappedTextView.text = shiftedProxy
    ck(anchors(movedProxy.label) == listOf("A"), "proxy-only mutation preserves correct outer nickname span offsets")
    nativeTouch(movedProxy.label, fallback = true)
    ck(movedProxy.activity.opened.isEmpty(), "already-confirmed span moved only on exact proxy rejects fallback click")
    // Old disk race: a plain row binds while private ownership ledger is blocked in its initial read.
    val raceHost = Application(); persist(raceHost, old)
    raceHost.disk.readEntered = CountDownLatch(1); raceHost.disk.allowRead = CountDownLatch(1)
    val raceEngine = Engine(); val raceRuntime = GroupMonitorRuntime(raceEngine, raceHost, prefs) { _, _ -> }
    raceRuntime.install(ClassLoader.getSystemClassLoader())
    ck(raceHost.disk.readEntered.await(2, TimeUnit.SECONDS), "deterministic old ledger read barrier")
    val race = Render(old, raceEngine.hooks.getValue("blackearstud.group_monitor.own_system_tip")); race.bind()
    ck(plain(race.label) && race.label.text.toString() == legacy, "unconfirmed old disk row stays unchanged and plain")
    raceHost.disk.allowRead.countDown(); drain(raceRuntime)
    ck(anchors(race.label) == listOf("A") && race.label.text.toString() == "“A”退群了", "disk confirmation upgrades old departure without scrolling")
    nativeTouch(race.label, raceEngine); ck(race.activity.opened.single().extras["Contact_User"] == MEMBER, "disk-race link preserves raw member")
    // PRESENTATION_CALL
    rulesPresentation()
    // Observe real Rules + native room hook: both departure and rename show names, never profile IDs.
    val names = linkedMapOf("me" to "Self", MEMBER to "A", "b" to "B", "c" to "C", "d" to "D")
    fun seed(base: Map<String, String>) {
        val f = runtime.javaClass.getDeclaredField("rules").apply { isAccessible = true }
        val rules = f.get(runtime) as R; rules.clear()
        rules.observe(R.Snapshot("me", ROOM, base), true, System.currentTimeMillis() - 20_000)
    }
    fun change(next: Map<String, String>): MSG {
        val row = ROOMROW().apply { field_chatroomname = ROOM; field_memberlist = next.keys.joinToString(";")
            field_roomdata = next.entries.joinToString(";") { it.key + ":" + it.value }.toByteArray() }
        val c = Call(listOf(row, true), ROOMOWNER()) { true }
        engine.hooks.getValue("blackearstud.group_monitor.room_replace").intercept(c); drain(runtime)
        ck(c.calls == 1, "native room replacement once")
        return db.inserted.last()
    }
    for (nickname in listOf("A", "", "nickname（$MEMBER）", "A<name>&\"'")) {
        val base = names + (MEMBER to nickname); seed(base); val msg = change(base - MEMBER)
        val row = Render(msg, bind)
        row.label.text = msg.field_content.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&apos;", "'").replace("&amp;", "&")
        val expected = nickname.ifBlank { MEMBER }
        row.bind(); ck(anchors(row.label) == listOf(expected), "new departure links whole chosen nickname exactly once: $nickname")
        val text = row.label.text as Spanned; val span = row.link()
        ck(text.toString() == "“$expected”退群了" && text.getSpanStart(span) == 1 && text.getSpanEnd(span) == 1 + expected.length,
            "new departure quotes and suffix remain outside native click range")
        nativeTouch(row.label); ck(row.activity.opened.single().extras["Contact_User"] == MEMBER, "new nickname span opens exact raw member")
        ck(msg.field_content == "“${R.escapeXml(expected)}”退群了" && !msg.field_content.startsWith(R.PREFIX),
            "new inserted departure has exact XML-safe name-only source without monitor prefix or ID label")
    }
    seed(names); val rename = change(names + (MEMBER to "Bee")); val renamed = Render(rename, bind); renamed.bind()
    ck(anchors(renamed.label) == listOf("A") && renamed.label.text.toString() == "A修改群昵称为Bee" &&
        rename.field_content == "A修改群昵称为Bee", "new rename source and display omit prefix and username")
    nativeTouch(renamed.label)
    ck(renamed.activity.opened.single().extras["Contact_User"] == MEMBER,
        "rename old-nickname anchor opens raw member rather than old or new nickname")
    val legacyRename = message(R.PREFIX + "A（$MEMBER）将群昵称由“A”改为“B”", 800)
    persist(host, legacyRename)
    val restartEngine = Engine(); val restart = GroupMonitorRuntime(restartEngine, host, prefs) { _, _ -> }
    restart.install(ClassLoader.getSystemClassLoader()); drain(restart)
    val oldRename = Render(legacyRename, restartEngine.hooks.getValue("blackearstud.group_monitor.own_system_tip")); oldRename.bind()
    ck(anchors(oldRename.label) == listOf("A") && oldRename.label.text.toString() == "A修改群昵称为B",
        "persisted legacy rename renders name-only modification text without changing stored source")
    ck(legacyRename.field_content == R.PREFIX + "A（$MEMBER）将群昵称由“A”改为“B”", "legacy rename database content unchanged")
    println("PASS $checks focused actual Rules/Runtime link assertions; inert host substitutes only")
}
