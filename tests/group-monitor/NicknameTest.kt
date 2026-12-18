package PACKAGE.xposed

import PACKAGE.core.GroupMonitorRules as R
import io.github.libxposed.api.XposedInterface as X
import android.app.*
import android.content.*
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.TextView
import android.text.Spanned
import android.text.style.UnderlineSpan
import com.tencent.mm.pluginsdk.ui.span.z0
import com.tencent.mm.ui.widget.MMNeat7extView
import com.tencent.mm.storage.*
import fake.Names
import java.lang.reflect.Executable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private var checks = 0
private fun ck(value: Boolean, why: String) { check(value) { "case $checks: $why" }; checks++ }

private const val MEMBER = "raw_member-7"
private const val ROOM = "group@chatroom"
private const val PREFIX = "[黑耳钉群员监控] "

private fun sourceName(source: String, member: String = MEMBER, personalName: String? = null): String {
    val result = R.presentation(source, member, personalName)
    ck(result != null, "recognized owned monitor source: $source")
    return result!!.text.substring(result.idStart, result.idEnd)
}

private fun rulesTests() {
    ck(R.usableName("昵称"), "ordinary room name is usable")
    ck(R.usableName("😀✨"), "emoji-only room name is visible")
    for (bad in listOf<String?>(null, "", " \t\n", "\u0000hidden", "name\u007f", "x".repeat(129))) {
        ck(!R.usableName(bad), "blank, controlled, or overlong name rejected")
    }
    ck(R.usableName("x".repeat(128)), "128-character name remains valid")

    ck(R.displayName("群昵称", "个人微信名", MEMBER) == "群昵称", "group nickname outranks personal WeChat name")
    ck(R.displayName("", "个人微信名", MEMBER) == "个人微信名", "blank group nickname falls back to personal name")
    ck(R.displayName(MEMBER, "个人微信名", MEMBER) == MEMBER, "a genuine nonblank room nickname equal to raw ID still wins")
    ck(R.displayName("\u0001", "  ", MEMBER) == MEMBER, "invalid names fall back to raw username")
    ck(R.displayName("x".repeat(129), "有效个人名", MEMBER) == "有效个人名", "overlong room name uses valid personal name")
    ck(R.displayName("群昵称", "\u0001", MEMBER) == "群昵称", "valid room nickname does not query preference semantics")

    val normal = R.Event("me", ROOM, MEMBER, "群昵称", null, 1)
    ck(normal.text() == "“群昵称”退群了", "new departure is quoted name only, with no prefix or WeChat ID")
    ck(!normal.text().startsWith(PREFIX) && "微信 ID" !in normal.text(), "new departure omits prefix and username label")
    val personal = R.Event("me", ROOM, MEMBER, "", null, 2, "个人微信名")
    ck(personal.text() == "“个人微信名”退群了", "old blank room nickname can use personal name")
    val sameAsId = R.Event("me", ROOM, MEMBER, MEMBER, null, 3, "个人微信名")
    ck(sameAsId.text() == "“$MEMBER”退群了", "new nonblank group nickname is not replaced merely because it equals raw ID")
    ck(R.Event("me", ROOM, MEMBER, "", null, 4).text() == "“$MEMBER”退群了", "missing personal name falls back to raw username")

    val unusual = "昵称\"星\"&<🍵>"
    val escaped = R.Event("me", ROOM, MEMBER, unusual, null, 5).text()
    ck(escaped == "“昵称&quot;星&quot;&amp;&lt;🍵&gt;”退群了", "new literal escapes XML once without changing emoji")
    ck(!escaped.contains("&amp;amp;") && !escaped.contains("&amp;quot;"), "event does not double-escape XML")
    val parsed = R.presentation(escaped, MEMBER)
    ck(parsed != null && parsed.text.substring(parsed.idStart, parsed.idEnd) == unusual,
        "presentation unescapes once and anchors the full Unicode nickname")
    ck(parsed!!.idStart == 1 && parsed.idEnd == 1 + unusual.length, "departure anchor range is only the inner nickname")

    val newBlankPersonal = "“个人名😀”退群了"
    ck(sourceName(newBlankPersonal, MEMBER, "unused") == "个人名😀", "new grammar anchors chosen nickname")
    val legacyNamed = PREFIX + "群昵称（微信 ID：$MEMBER）已离开群聊"
    val legacyNamedP = R.presentation(legacyNamed, MEMBER, "个人名")
    ck(legacyNamedP != null && legacyNamedP.text == "“群昵称”退群了", "legacy leave upgrades to name-only departure")
    ck(legacyNamedP!!.text.substring(legacyNamedP.idStart, legacyNamedP.idEnd) == "群昵称" && legacyNamedP.idStart == 1,
        "legacy departure also anchors only the visible nickname")
    val legacyBlank = PREFIX + "微信 ID：$MEMBER 已离开群聊"
    val legacyBlankP = R.presentation(legacyBlank, MEMBER, "个人微信名")
    ck(legacyBlankP != null && legacyBlankP.text == "“个人微信名”退群了", "legacy blank leave can be privately resolved")
    ck(legacyBlankP!!.text.substring(legacyBlankP.idStart, legacyBlankP.idEnd) == "个人微信名",
        "legacy fallback span does not expose raw ID when a personal name exists")
    ck(sourceName(legacyBlank, MEMBER) == MEMBER, "legacy blank fallback without personal name anchors raw username")
    ck(R.needsPersonalName(legacyBlank, MEMBER), "legacy departure without valid group name requests personal-name lookup")
    ck(!R.needsPersonalName(legacyNamed, MEMBER), "legacy departure with group nickname skips personal-name lookup")
    ck(!R.needsPersonalName(newBlankPersonal, MEMBER), "new departure is already final and skips lookup")

    val rename = R.Event("me", ROOM, MEMBER, "旧名", "新名", 6, "个人名")
    ck(rename.text() == "旧名修改群昵称为新名", "rename source has exact name-only modification format without prefix or ID")
    val renamed = R.presentation(rename.text(), MEMBER, "个人名")
    ck(renamed != null && renamed.text == rename.text() && renamed.idStart == 0 && renamed.idEnd == "旧名".length,
        "rename anchors only the leading old nickname")
    ck(!R.needsPersonalName(rename.text(), MEMBER), "new rename source has already chosen its old display name")
    val oldRenameFallback = PREFIX + "微信 ID：$MEMBER 将群昵称由“未设置”改为“新名”"
    ck(R.needsPersonalName(oldRenameFallback, MEMBER), "legacy rename without group nickname requests safe personal fallback")
    val oldRenamed = R.presentation(oldRenameFallback, MEMBER, "个人微信名")
    ck(oldRenamed != null && oldRenamed.text == "个人微信名修改群昵称为新名" &&
        oldRenamed.text.substring(oldRenamed.idStart, oldRenamed.idEnd) == "个人微信名",
        "legacy raw-ID rename renders only resolved names")

    val shortMember = "m"
    val rc32StandaloneRename = PREFIX + "微信 ID：m 将群昵称由“m”改为“B”"
    ck(!R.needsPersonalName(rc32StandaloneRename, shortMember),
        "RC32 repeated raw username is recoverable as the actual old group nickname")
    val standaloneRename = R.presentation(rc32StandaloneRename, shortMember)
    ck(standaloneRename != null && standaloneRename.text == "m修改群昵称为B" &&
        standaloneRename.idStart == 0 && standaloneRename.idEnd == 1,
        "RC32 standalone repeated-name rename keeps the one-character group nickname")
    val standalonePersonal = R.presentation(rc32StandaloneRename, shortMember, "P")
    ck(standalonePersonal != null && standalonePersonal.text == "m修改群昵称为B" &&
        standalonePersonal.idStart == 0 && standalonePersonal.idEnd == 1,
        "recoverable RC32 old group nickname outranks a supplied personal fallback")
    val rc32MissingNameRename = PREFIX + "微信 ID：m 将群昵称由“未设置”改为“B”"
    ck(R.needsPersonalName(rc32MissingNameRename, shortMember),
        "RC32 sentinel for a genuinely missing old nickname requests personal fallback")
    val missingName = R.presentation(rc32MissingNameRename, shortMember)
    val missingNamePersonal = R.presentation(rc32MissingNameRename, shortMember, "P")
    ck(missingName != null && missingName.text == "m修改群昵称为B" &&
        missingNamePersonal != null && missingNamePersonal.text == "P修改群昵称为B" &&
        missingNamePersonal.idStart == 0 && missingNamePersonal.idEnd == 1,
        "only the RC32 missing-name sentinel may be replaced by a usable personal name")

    val trickyGroupName = "微信 ID：m将群昵称由“未设置”改为“A"
    val trickyLegacyRename = PREFIX + trickyGroupName + "（微信 ID：m）将群昵称由“$trickyGroupName”改为“B”"
    val trickyLegacyPresentation = R.presentation(trickyLegacyRename, shortMember, "P")
    ck(!R.needsPersonalName(trickyLegacyRename, shortMember),
        "legacy real group nickname beginning with the standalone-ID text is not a fallback")
    ck(trickyLegacyPresentation != null && trickyLegacyPresentation.text == "${trickyGroupName}修改群昵称为B" &&
        trickyLegacyPresentation.idStart == 0 && trickyLegacyPresentation.idEnd == trickyGroupName.length,
        "legacy standalone-looking group nickname is preserved and anchored as the real room name")

    val difficult = "N（$MEMBER）将群昵称由“a”改为“b” 😀 & <tag>"
    val weirdLegacy = PREFIX + "$difficult（$MEMBER）将群昵称由“$difficult”改为“新”"
    val weirdP = R.presentation(weirdLegacy, MEMBER)
    ck(weirdP != null && weirdP.text.substring(weirdP.idStart, weirdP.idEnd) == difficult && weirdP.idStart == 0,
        "rename-shaped ID fragments inside difficult nickname cannot steal the old-name anchor")
    ck(difficult in weirdP!!.text, "difficult legacy nickname remains intact")

    val collisionRename = R.Event("me", ROOM, MEMBER, "“A", "B”退群了", 8)
    val collisionSource = collisionRename.text()
    ck(collisionSource == "&#x201c;A修改群昵称为B&#x201d;退群了",
        "new rename safely escapes curly-quote boundaries that resemble a departure")
    val collisionPresentation = R.presentation(collisionSource, MEMBER)
    ck(collisionPresentation != null && collisionPresentation.text == "“A修改群昵称为B”退群了" &&
        collisionPresentation.idStart == 0 && collisionPresentation.idEnd == 2,
        "rename is parsed before its visually colliding departure and anchors old name only")

    val collidingDepartureName = "A修改群昵称为B"
    val collidingDeparture = R.Event("me", ROOM, MEMBER, collidingDepartureName, null, 9)
    val collidingDepartureSource = collidingDeparture.text()
    ck(collidingDepartureSource == "“A&#x4fee;改群昵称为B”退群了",
        "departure escapes its literal rename separator inside the nickname")
    val collidingDeparturePresentation = R.presentation(collidingDepartureSource, MEMBER)
    ck(collidingDeparturePresentation != null && collidingDeparturePresentation.text == "“$collidingDepartureName”退群了" &&
        collidingDeparturePresentation.idStart == 1 && collidingDeparturePresentation.idEnd == 1 + collidingDepartureName.length,
        "separator-shaped departure nickname remains one whole name span")

    val prefixLikeName = "${PREFIX.trimEnd()} A"
    val prefixLikeRename = R.Event("me", ROOM, MEMBER, prefixLikeName, "B", 10)
    val prefixLikeSource = prefixLikeRename.text()
    ck(prefixLikeSource.startsWith("&#x5b;") && !prefixLikeSource.startsWith(PREFIX),
        "new rename nickname cannot masquerade as a legacy monitor prefix")
    val prefixLikePresentation = R.presentation(prefixLikeSource, MEMBER)
    ck(prefixLikePresentation != null && prefixLikePresentation.text == "${prefixLikeName}修改群昵称为B" &&
        prefixLikePresentation.idStart == 0 && prefixLikePresentation.idEnd == prefixLikeName.length,
        "prefix-shaped new nickname is parsed as new rename with full leading span")

    val actualCodepoints = "修[“”]"
    val actualLeave = R.Event("me", ROOM, MEMBER, actualCodepoints, null, 11).text()
    ck(actualLeave == "“&#x4fee;&#x5b;&#x201c;&#x201d;]”退群了",
        "departure escapes all grammar-sensitive code points in the name slot")
    val actualLeavePresentation = R.presentation(actualLeave, MEMBER)
    ck(actualLeavePresentation != null && actualLeavePresentation.text == "“$actualCodepoints”退群了" &&
        actualLeavePresentation.idStart == 1 && actualLeavePresentation.idEnd == 1 + actualCodepoints.length,
        "canonical departure references decode once and retain UTF-16 name range")

    val literalEntityName = "literal &#x4fee; &#x5b; &#x201c; &#x201d;"
    val literalLeave = R.Event("me", ROOM, MEMBER, literalEntityName, null, 12).text()
    ck("&amp;#x4fee; &amp;#x5b; &amp;#x201c; &amp;#x201d;" in literalLeave,
        "literal entity spellings are ampersand-escaped, not interpreted as canonical escapes")
    val literalLeavePresentation = R.presentation(literalLeave, MEMBER)
    ck(literalLeavePresentation != null && literalLeavePresentation.text == "“$literalEntityName”退群了",
        "literal entity-looking departure name survives exactly one decode pass")
    val literalRename = R.Event("me", ROOM, MEMBER, literalEntityName, literalEntityName, 13).text()
    ck("&amp;#x4fee; &amp;#x5b; &amp;#x201c; &amp;#x201d;" in literalRename,
        "literal entity spellings are also safe in both rename name slots")
    val literalRenamePresentation = R.presentation(literalRename, MEMBER)
    ck(literalRenamePresentation != null && literalRenamePresentation.text == "${literalEntityName}修改群昵称为${literalEntityName}" &&
        literalRenamePresentation.idStart == 0 && literalRenamePresentation.idEnd == literalEntityName.length,
        "literal entity-looking rename names survive exactly one decode pass")

    for (old in listOf("包含修改群昵称为分隔符", "literal &#x4fee;", "昵称😀<&\"'")) {
        val current = "新修改群昵称为名"
        val event = R.Event("me", ROOM, MEMBER, old, current, 7)
        val source = event.text()
        ck(source.split("修改群昵称为").size == 2, "rename source has exactly one unescaped separator despite separator-shaped names")
        val view = R.presentation(source, MEMBER)
        ck(view != null && view.text == old + "修改群昵称为" + current && view.idStart == 0 && view.idEnd == old.length,
            "rename separator escapes and literal numeric entities decode only once")
    }

    ck(R.isMonitorText(normal.text()), "new departure grammar is recognized as monitor text")
    ck(R.isMonitorText(legacyNamed), "legacy leave source remains recognized")
    ck(R.isMonitorText(rename.text()), "new exact rename grammar is recognized")
    ck(R.isMonitorText(PREFIX + "普通系统消息") && R.presentation(PREFIX + "普通系统消息", MEMBER) == null,
        "old prefix is only a coarse filter, never ownership or valid presentation")
    for (foreign in listOf("普通系统消息", "“昵称”退群了多余文字", "“”退群了")) {
        ck(!R.isMonitorText(foreign), "unrecognized source is not monitor text")
    }
    ck(R.presentation("ordinary “群昵称”退群了", MEMBER) == null, "name-only grammar must be exact")
    ck(R.presentation(newBlankPersonal, "different_raw_id") != null,
        "new departure resolves only through ledger member context, not text username guessing")

}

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
private fun hash(text: String) = java.security.MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
private fun drain(runtime: GroupMonitorRuntime) {
    val field = runtime.javaClass.getDeclaredField("executor").apply { isAccessible = true }
    (field.get(runtime) as ThreadPoolExecutor).submit {}.get(5, TimeUnit.SECONDS)
}
private fun message(source: String, id: Long = 700) = MSG().apply {
    field_msgId = id; field_msgSvrId = 0; field_type = 10000; field_isSend = 0
    field_talker = ROOM; field_content = source
}
private fun persist(host: Application, msg: MSG) {
    host.disk.values[hash("me") + ":" + msg.field_msgId] =
        "${System.currentTimeMillis()}|$ROOM|$MEMBER|${hash(msg.field_content)}"
}
private val baseNames = linkedMapOf("me" to "Self", MEMBER to "群昵称", "b" to "B", "c" to "C", "d" to "D")
private class Host(val host: Application = Application()) {
    val prefs = MemoryPrefs().apply { enabled = true }
    val engine = Engine()
    val logs = mutableListOf<String>()
    val manager = ROOMOWNER()
    val runtime = GroupMonitorRuntime(engine, host, prefs) { stage, error -> logs += stage + ":" + error?.message }
    val bind: X.Hooker get() = engine.hooks.getValue("blackearstud.group_monitor.own_system_tip")
    init { ACCOUNT.account = "me"; runtime.install(ClassLoader.getSystemClassLoader()); drain(runtime); Handler.flush() }
    fun seed(names: Map<String, String>) {
        val field = runtime.javaClass.getDeclaredField("rules").apply { isAccessible = true }
        val rules = field.get(runtime) as R
        rules.clear(); rules.observe(R.Snapshot("me", ROOM, names), true, System.currentTimeMillis() - 20_000)
    }
    fun room(names: Map<String, String>, result: Boolean = true) {
        val row = ROOMROW().apply {
            field_chatroomname = ROOM; field_memberlist = names.keys.joinToString(";")
            field_roomdata = names.entries.joinToString(";") { it.key + ":" + it.value }.toByteArray()
        }
        val call = Call(listOf(row, true), manager) { result }
        ck(engine.hooks.getValue("blackearstud.group_monitor.room_replace").intercept(call) == result && call.calls == 1,
            "real native room replacement proceeds once and retains its result")
    }
    fun capture() { room(baseNames); drain(runtime); Handler.flush() }
    fun leave(name: String): MSG {
        val names = baseNames + (MEMBER to name); seed(names)
        val before = LOCATOR.service.db.calls
        room(names - MEMBER); drain(runtime); Handler.flush()
        ck(LOCATOR.service.db.calls == before + 1, "departure performs exactly one local insert")
        return LOCATOR.service.db.inserted.last()
    }
}
private class Render(val host: Host, val msg: MSG) {
    val activity = Activity()
    val context = ContextWrapper(ContextWrapper(activity))
    val body = ViewGroup(context)
    val label = MMNeat7extView(context).apply { id = CONTENTID }
    val holder = NATIVEHOLDER().apply { convertView = body; b = label; c = body }
    val wrapper = WRAPPER().apply { d = NATIVEROW().apply { b = msg } }
    init { body.addView(label); body.tag = holder; native(R.unescape(msg.field_content)) }
    fun native(value: String) { label.c(value, TextView.BufferType.SPANNABLE, null) }
    fun bind() {
        val call = Call(listOf(holder, wrapper.d.a, wrapper, msg.field_content), BINDOWNER()) { "native" }
        ck(host.bind.intercept(call) == "native" && call.calls == 1, "native system tip binder runs once")
    }
    fun spans() = (label.a() as? Spanned)?.getSpans(0, label.a().length, z0::class.java).orEmpty()
    fun name(rename: Boolean = false): String {
        val text = label.a() as Spanned; val span = spans().single()
        ck(text.getSpanStart(span) == (if (rename) 0 else 1) &&
            text.getSpanEnd(span) == (if (rename) text.indexOf("修改群昵称为") else text.length - "”退群了".length),
            "native monitor tip anchors only nickname, excluding quotes, separator and suffix")
        val underline = text.getSpans(0, text.length, UnderlineSpan::class.java).single()
        ck(text.getSpanStart(underline) == text.getSpanStart(span) && text.getSpanEnd(underline) == text.getSpanEnd(span),
            "native tip underline has exactly the clickable nickname range")
        return text.subSequence(text.getSpanStart(span), text.getSpanEnd(span)).toString()
    }
    fun click(span: z0 = spans().single()) {
        val calls = span.originalCalls
        val chain = Call(listOf(label), span) { span.onClick(label); null }
        host.engine.hooks.getValue("blackearstud.group_monitor.profile_link").intercept(chain)
        ck(chain.calls == 0 && span.originalCalls == calls, "owned nickname click never dispatches native href action")
    }
    fun frame(): Boolean { label.measure(); label.observer.dispatch(); return label.drawBody() }
}
private fun contacts(vararg rows: Array<Any?>) { Names.reset(); rows.forEach { Names.rows.add(it) } }
private fun queryContract() {
    ck(Names.calls == 1 && Names.sql.single() == "SELECT username,nickname FROM rcontact WHERE username=? LIMIT 2",
        "resolver performs only one exact two-column bounded read-only SQL query")
    ck(Names.args.single()?.toList() == listOf(MEMBER), "raw member username is one bound arg, never interpolated SQL")
    ck(Names.threads.single().startsWith("BlackEarStud-group-monitor") && Names.threads.single() != Thread.currentThread().name,
        "personal-name DB query executes only on serial monitor worker")
    ck(Names.closed == Names.opened, "every acquired personal-name cursor is closed exactly once")
}
private fun runtimeTests() {
    ck(Looper.myLooper() === Looper.getMainLooper(), "queued fixture starts on its actual main thread")
    val host = Host()
    contacts(arrayOf(MEMBER, "个人名"))
    val group = host.leave("群昵称")
    ck(group.field_content == "“群昵称”退群了" && Names.calls == 0, "group nickname wins and skips personal-name query entirely")
    val rawNamed = host.leave(MEMBER)
    ck(rawNamed.field_content == "“$MEMBER”退群了" && Names.calls == 0, "nonblank group nickname equal to raw ID skips lookup")
    val row = Render(host, group); row.bind()
    ck(row.name() == "群昵称", "native view has group nickname rather than profile name or raw ID")
    row.click()
    ck(row.activity.opened.single().extras["Contact_User"] == MEMBER &&
        row.activity.opened.single().extras["Contact_ChatRoomId"] == ROOM,
        "click on a different visible nickname opens exact raw member and room")

    for (personal in listOf("个人微信名", "个人<&\"'😀", "昵称“星”🍵", "literal &lt;xml&gt;")) {
        contacts(arrayOf(MEMBER, personal))
        val msg = host.leave("")
        queryContract()
        val expectedSource = R.Event("me", ROOM, MEMBER, "", null, 0, personal).text()
        ck(msg.field_content == expectedSource, "chosen personal name uses canonical single-pass event encoding")
        val shown = Render(host, msg); shown.bind(); ck(shown.name() == personal, "native render decodes personal name once")
        shown.click(); ck(shown.activity.opened.single().extras["Contact_User"] == MEMBER,
            "personal-name click never substitutes nickname as Contact_User")
        ck(shown.frame() && shown.label.settersInTraversal == 0 && Handler.queued() == 0,
            "personal-name departure first body stays visible without traversal setter")
        ck(host.host.disk.values.values.all { (it as String).split('|').size == 4 && personal !in it },
            "private ledger retains old four pieces and does not persist personal name")
    }
    contacts(arrayOf(MEMBER, "个人微信名"))
    host.seed(baseNames); val beforeRename = LOCATOR.service.db.calls
    host.room(baseNames + (MEMBER to "新昵称")); drain(host.runtime); Handler.flush()
    val renamed = LOCATOR.service.db.inserted.last()
    ck(LOCATOR.service.db.calls == beforeRename + 1 && Names.calls == 0 && renamed.field_content == "群昵称修改群昵称为新昵称",
        "rename with valid room nickname is inserted in name-only format without a personal query")
    val renameView = Render(host, renamed); renameView.bind()
    ck(renameView.name(rename = true) == "群昵称", "rename clickable/underlined range is only leading old nickname")
    renameView.click(); ck(renameView.activity.opened.single().extras["Contact_User"] == MEMBER, "rename click uses raw member username")
    contacts(arrayOf(MEMBER, "个人微信名"))
    host.seed(baseNames + (MEMBER to "")); host.room(baseNames + (MEMBER to "新昵称")); drain(host.runtime); Handler.flush()
    queryContract()
    ck(LOCATOR.service.db.inserted.last().field_content == "个人微信名修改群昵称为新昵称",
        "rename with blank old room nickname resolves personal display before insertion")

    // SQLite getString would coerce an INTEGER username to an equal textual ID: type checks must still reject it.
    contacts(arrayOf<Any?>(42L, "must-not-use"))
    val numericNames = baseNames - MEMBER + ("42" to "")
    host.seed(numericNames); host.room(numericNames - "42"); drain(host.runtime); Handler.flush()
    ck(Names.calls == 1 && Names.args.single()?.toList() == listOf("42") && Names.closed == Names.opened &&
        LOCATOR.service.db.inserted.last().field_content == "“42”退群了", "numeric username cell cannot impersonate equal raw string ID")

    val faults = listOf("empty", "blank", "control", "overlong", "wrong username", "duplicate", "wrong user type", "wrong name type",
        "missing columns", "query error", "cursor error", "null cursor")
    for (fault in faults) {
        contacts()
        when (fault) {
            "empty" -> Unit
            "blank" -> Names.rows.add(arrayOf(MEMBER, " \u00a0\u200b"))
            "control" -> Names.rows.add(arrayOf(MEMBER, "personal\u0001"))
            "overlong" -> Names.rows.add(arrayOf(MEMBER, "x".repeat(129)))
            "wrong username" -> Names.rows.add(arrayOf("someone_else", "private-other-name"))
            "duplicate" -> { Names.rows.add(arrayOf(MEMBER, "one")); Names.rows.add(arrayOf(MEMBER, "two")) }
            "wrong user type" -> Names.rows.add(arrayOf<Any?>(42L, "private-other-name"))
            "wrong name type" -> Names.rows.add(arrayOf<Any?>(MEMBER, 42L))
            "missing columns" -> { Names.rows.add(arrayOf(MEMBER, "private-name")); Names.missingColumns = true }
            "query error" -> Names.failQuery = true
            "cursor error" -> { Names.rows.add(arrayOf(MEMBER, "private-name")); Names.failRead = true }
            "null cursor" -> Names.returnNull = true
        }
        val msg = host.leave("")
        queryContract()
        ck(msg.field_content == "“$MEMBER”退群了", "$fault: lookup uncertainty falls back only to raw username")
        val fallback = Render(host, msg); fallback.bind(); ck(fallback.name() == MEMBER, "$fault: raw fallback remains correctly linked")
        ck(host.logs.none { "secret-profile-name" in it || "private-name" in it || MEMBER in it },
            "$fault: resolver failures are privacy-redacted")
    }

    // Account and feature changes during a blocked lookup cannot insert a stale source.
    for (guard in listOf("account", "off")) {
        contacts(arrayOf(MEMBER, "stale-private-name"))
        val before = LOCATOR.service.db.calls
        val names = baseNames + (MEMBER to ""); host.seed(names)
        Names.entered = CountDownLatch(1); Names.release = CountDownLatch(1)
        host.room(names - MEMBER)
        ck(Names.entered.await(2, TimeUnit.SECONDS), "$guard: async resolver reached deterministic query barrier")
        if (guard == "account") ACCOUNT.account = "another" else host.prefs.toggle(false)
        Names.release.countDown(); drain(host.runtime); Handler.flush()
        ck(LOCATOR.service.db.calls == before && Names.closed == Names.opened,
            "$guard: account/epoch is revalidated after query and cursor still closes")
        ACCOUNT.account = "me"; if (guard == "off") { host.prefs.toggle(true); Handler.flush() }
    }
    oldFallbackTests()
}

private fun oldFallbackTests() {
    val legacy = PREFIX + "$MEMBER（$MEMBER）已离开群聊"
    val msg = message(legacy)
    val app = Application(); persist(app, msg)
    val disk = HashMap(app.disk.values)
    val host = Host(app)
    // A persisted old row alone must not instantiate a storage or perform a query.
    contacts(arrayOf(MEMBER, "旧记录个人名😀"))
    val noContext = Render(host, msg); noContext.bind(); drain(host.runtime); Handler.flush()
    ck(noContext.name() == MEMBER && Names.calls == 0, "old row without an observed native DB context remains raw and query-free")
    Names.entered = CountDownLatch(1); Names.release = CountDownLatch(1)
    // Capture real context while the old row is already bound: completion must revisit it.
    host.room(baseNames); drain(host.runtime); Handler.flush()
    val old = noContext
    ck(Names.entered.await(2, TimeUnit.SECONDS), "legacy old-ID resolver is queued from real native DB context")
    val before = old.label.setterCalls; val rawSpan = old.spans().single()
    ck(old.name() == MEMBER && old.frame() && old.label.setterCalls == before && old.label.settersInTraversal == 0,
        "legacy first frame remains linked raw and visible while private lookup is pending")
    Names.release.countDown(); drain(host.runtime)
    queryContract()
    ck(Handler.queued() == 1 && old.name() == MEMBER, "personal fallback completion is posted to main, never inline on worker")
    Handler.flush()
    ck(old.name() == "旧记录个人名😀" && old.label.setterCalls == before + 1 && old.label.settersInTraversal == 0,
        "posted legacy completion updates only visible name outside traversal")
    ck(old.frame() && old.label.blankDraws == 0, "legacy personal-name replacement measures before visible body draw")
    old.click(rawSpan); ck(old.activity.opened.isEmpty(), "replaced legacy raw-ID span is an inert ownership tombstone")
    old.click(); ck(old.activity.opened.single().extras["Contact_User"] == MEMBER,
        "upgraded legacy nickname still opens raw member ID")
    repeat(3) { val repeat = Render(host, msg); repeat.bind(); ck(repeat.name() == "旧记录个人名😀", "in-memory resolved name is reused") }
    drain(host.runtime); Handler.flush()
    ck(Names.calls == 1 && msg.field_content == legacy && app.disk.values == disk,
        "legacy name lookup is once per owned entry and never rewrites message or four-piece ledger")

    val renameSource = PREFIX + "微信 ID：$MEMBER 将群昵称由“未设置”改为“新昵称”"
    val renameMsg = message(renameSource, 750)
    val renameApp = Application(); persist(renameApp, renameMsg)
    contacts(arrayOf(MEMBER, "旧个人名"))
    val renameHost = Host(renameApp); renameHost.capture()
    val renameView = Render(renameHost, renameMsg); renameView.bind()
    drain(renameHost.runtime); Handler.flush()
    queryContract()
    ck(renameView.label.a().toString() == "旧个人名修改群昵称为新昵称" && renameView.name(rename = true) == "旧个人名",
        "legacy blank rename uses safe personal fallback with only old nickname linked")
    renameView.click(); ck(renameView.activity.opened.single().extras["Contact_User"] == MEMBER && renameMsg.field_content == renameSource,
        "legacy rename personal fallback retains raw profile identity and does not rewrite stored source")

    // New name-only monitor-like messages cannot acquire ownership merely by grammar or known IDs.
    val unowned = Render(host, message("“伪昵称”退群了", 999)); unowned.bind()
    ck(unowned.spans().isEmpty(), "new exact grammar without matching ledger never becomes clickable")
    val tampered = Render(host, message("“伪昵称”退群了", msg.field_msgId)); tampered.bind()
    ck(tampered.spans().isEmpty(), "existing ledger ID cannot authorize a new source with different digest")

    for (guard in listOf("rebind", "off", "detach", "page", "account", "holder", "message", "source", "hidden", "token")) {
        val guardMsg = message(legacy, 800)
        val guardApp = Application(); persist(guardApp, guardMsg)
        contacts(arrayOf(MEMBER, "must-not-show"))
        val guarded = Host(guardApp); guarded.capture()
        Names.entered = CountDownLatch(1); Names.release = CountDownLatch(1)
        val view = Render(guarded, guardMsg); view.bind()
        ck(Names.entered.await(2, TimeUnit.SECONDS), "$guard: old fallback query barrier entered")
        Names.release.countDown(); drain(guarded.runtime)
        ck(Handler.queued() == 1, "$guard: old fallback main completion awaits revalidation")
        val capturedCompletion = Handler.snapshot().single()
        when (guard) {
            "rebind" -> { view.native("ordinary current row"); view.bind() }
            "off" -> guarded.prefs.toggle(false)
            "detach" -> view.label.attached = false
            "page" -> view.wrapper.d.a.talker = "other@chatroom"
            "account" -> ACCOUNT.account = "other"
            "holder" -> view.holder.b = MMNeat7extView(view.context)
            "message" -> view.wrapper.d.b = message(legacy, 800)
            "source" -> guardMsg.field_content += "tamper"
            "hidden" -> view.label.shown = false
            "token" -> view.label.token = null
        }
        val beforeGuard = view.label.setterCalls
        // Replayed already-dequeued completions must enforce the same guards themselves.
        capturedCompletion.run()
        ck(view.label.setterCalls == beforeGuard && "must-not-show" !in view.label.a().toString(),
            "$guard: stale old-name completion cannot mutate current view")
        Handler.flush() // Feature-off cleanup may legitimately remove the old raw-ID decoration.
        ck("must-not-show" !in view.label.a().toString() && view.label.settersInTraversal == 0 &&
            guardApp.disk.values.values.all { "must-not-show" !in it.toString() },
            "$guard: no traversal setter or persistent personal-name leak")
        ACCOUNT.account = "me"
    }
}

fun main() {
    rulesTests()
    runtimeTests()
    println("PASS $checks monitor nickname Rules/runtime assertions")
}
