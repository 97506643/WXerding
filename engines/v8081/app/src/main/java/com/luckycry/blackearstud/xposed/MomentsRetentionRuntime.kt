package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import android.content.ContentValues
import android.database.Cursor
import android.content.Context
import android.text.SpannableStringBuilder
import com.luckycry.blackearstud.core.MomentsRetentionNoticeState
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.LinkedList
import java.util.concurrent.ConcurrentHashMap

/**
 * Cached-only retention. In addition to exact SnsInfo writes, preserve visible-source
 * bits cleared by verified synchronous native feed/profile refresh scopes. No global
 * SQL/query/delete hook, no server-object alteration and no recovery of missing rows.
 */
internal class MomentsRetentionRuntime(
    private val api: XposedInterface,
    @Suppress("unused") private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = HashSet<String>()
    private val reported = ConcurrentHashMap.newKeySet<String>()
    private lateinit var abi: Abi
    private data class Refresh(val account: String, val timeline: Boolean)
    private val refresh = ThreadLocal<Refresh>()
    private data class Candidate(val id: Long, val owner: String, val type: Int, val flag: Int)
    private data class Prepared(val info: Any, val owner: String, val sourceFlags: Int, val comments: Boolean)
    private data class CommentEvent(val account: String, val post: Long, val comment: Int, val actor: String)
    private val commentEvent = ThreadLocal<CommentEvent>()
    private val commentAction = ThreadLocal<Boolean>()
    private data class LocalDelete(val account: String, val post: Long)
    private val localDelete = ThreadLocal<LocalDelete>()
    private val notices = MomentsRetentionNoticeState()
    private data class NoticeRender(val account: String, val model: Any, val post: Long, val owner: String)
    private val noticeRender = ThreadLocal<NoticeRender>()
    @Volatile private var uiRefresh: MomentsRetentionUiRefresh? = null
    private data class UpdateBatch(val account: String, val posts: LinkedHashMap<Long, String> = linkedMapOf())
    private val uiUpdates = ThreadLocal<UpdateBatch>()

    @Synchronized fun install(loader: ClassLoader) {
        abi = Abi(loader)
        if (uiRefresh == null) try {
            uiRefresh = MomentsRetentionUiRefresh(loader, { bit(KEY, false) }, ::account, ::hit, ::emit)
        } catch (error: Throwable) { emit("moments_retention.ui_refresh.install_failed", error) }
        for ((name, index) in listOf("K5" to 1, "k5" to 0)) {
            if (name in installed) continue
            try {
                val target = if (index == 1) abi.storage.getDeclaredMethod(name, Long::class.javaPrimitiveType, abi.info)
                    else abi.storage.getDeclaredMethod(name, abi.info)
                check(target.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(target.modifiers))
                api.hook(target).setId("blackearstud.moments.retain.$name").intercept { chain ->
                    hit("write_entry")
                    if (!bit(KEY, false)) { hit("off"); return@intercept chain.proceed() }
                    val original = chain.args.getOrNull(index)
                    val capturedAccount = account()
                    val replacement = try {
                        if (capturedAccount == null || original == null || !abi.info.isInstance(original)) null else {
                            val id = abi.id.getLong(original)
                            val argumentId = if (index == 1) chain.args.getOrNull(0) as? Long else id
                            if (id == 0L || argumentId != id) null else {
                                val cached = abi.lookup.invoke(chain.thisObject, id)
                                if (cached == null || account() != capturedAccount) null else retain(cached, original, id)
                            }
                        }
                    } catch (error: Throwable) { hit("error"); emit("moments_retention.inspect_failed", error); null }
                    // Do not catch/replay the original: disk/native failures propagate once.
                    if (replacement == null) chain.proceed()
                    else {
                        val result = chain.proceed(chain.args.toTypedArray().also { it[index] = replacement.info })
                        if (result == true) {
                            hit("write_preserved")
                            if (replacement.comments) hit("comments_preserved")
                            if (capturedAccount != null && account() == capturedAccount && bit(KEY, false)) {
                                val id = abi.id.getLong(replacement.info)
                                val noticeChanged = replacement.sourceFlags != 0 &&
                                    notices.retained(capturedAccount, id, replacement.owner, replacement.sourceFlags)
                                if (replacement.sourceFlags != 0) hit("post_notice_recorded")
                                if (noticeChanged || replacement.comments) requestUiUpdate(capturedAccount, id, replacement.owner)
                            }
                        }
                        result
                    }
                }
                installed += name
                emit("moments_retention.$name.installed", null)
            } catch (error: Throwable) { emit("moments_retention.$name.install_failed", error) }
        }
        installRefreshProtection(loader)
        installCommentScopes(loader)
        installPostNotices(loader)
        installImprovePostNotices(loader)
        installCompactCommentDisplay(loader)
    }

    /** Display-only migration of the old module prefix; never rewrites stored comments. */
    private fun installCompactCommentDisplay(loader: ClassLoader) {
        val stage = "compact_comment_display"
        if (stage in installed) return
        try {
            val target = loader.loadClass("com.tencent.mm.plugin.sns.ui.widget.t2").getDeclaredMethod("f",
                Context::class.java, abi.commentType, loader.loadClass("com.tencent.mm.plugin.sns.ui.t1"),
                Int::class.javaPrimitiveType, String::class.java, Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, abi.info)
            check(Modifier.isStatic(target.modifiers) && target.returnType == CharSequence::class.java)
            api.hook(target).setId("blackearstud.moments.retain.$stage").intercept { chain ->
                val replacement = try {
                    if (!bit(KEY, false) || !bit("moments_retain_comments", true) || !bit("moments_retain_comment_notice", true)) null else {
                        val self = account()
                        val info = chain.args.getOrNull(8)
                        val node = chain.args.getOrNull(1)
                        if (self == null || info == null || !abi.info.isInstance(info) || node == null || !abi.commentType.isInstance(node) ||
                            abi.id.getLong(info) == 0L || abi.ad.invoke(info) == true || !ordinaryLocal(abi.localFlag.getInt(info)) ||
                            abi.source.getInt(info) and (2 or 4 or 8 or 128) == 0 || abi.type.getInt(info) !in ORDINARY_TYPES ||
                            abi.owner.get(info) == self || (abi.owner.get(info) as? String).isNullOrBlank() ||
                            chain.args.getOrNull(4) != abi.owner.get(info) || chain.args.getOrNull(3) != abi.type.getInt(info) ||
                            abi.commentId.getInt(node) == 0 || abi.commentKind.getInt(node) !in setOf(0, 2) ||
                            abi.commentUser.get(node) == self || (abi.commentUser.get(node) as? String).isNullOrBlank()) null else {
                            val text = abi.commentText.get(node) as? String
                            val prefix = MomentsRetentionNoticeState.LABEL + " "
                            if (text == null || text.length > 10_128 || !text.startsWith(prefix)) null else {
                                val copy = abi.parse(abi.commentType, abi.serialize(node))
                                abi.commentText.set(copy, mark(text.removePrefix(prefix), notice("moments_retain_comment_text")))
                                if (account() != self || !bit(KEY, false) || !bit("moments_retain_comments", true) ||
                                    !bit("moments_retain_comment_notice", true)) null else copy
                            }
                        }
                    }
                } catch (error: Throwable) { hit("notice_error"); emit("moments_retention.compact_comment_failed", error); null }
                // Preserve native spans, return value and exception; proceed exactly once.
                if (replacement == null) chain.proceed()
                else chain.proceed(chain.args.toTypedArray().also { it[1] = replacement })
            }
            installed += stage
        } catch (error: Throwable) { emit("moments_retention.$stage.install_failed", error) }
    }

    /** Exact native deletion actions, not a general synchronization or SQL hook. */
    private fun installCommentScopes(loader: ClassLoader) {
        val remoteStage = "comment_delete_scope"
        if (remoteStage !in installed) try {
            val owner = loader.loadClass("com.tencent.mm.plugin.sns.model.c3")
            val actionType = loader.loadClass("ci5.kj6")
            val detailType = loader.loadClass("ci5.jj6")
            val post = actionType.getDeclaredField("d").apply { check(type == Long::class.javaPrimitiveType) }
            val detail = actionType.getDeclaredField("f").apply { check(type == detailType) }
            val kind = detailType.getDeclaredField("h").apply { check(type == Int::class.javaPrimitiveType) }
            val comment = detailType.getDeclaredField("p").apply { check(type == Int::class.javaPrimitiveType) }
            val actor = detailType.getDeclaredField("d").apply { check(type == String::class.java) }
            val target = owner.getDeclaredMethod("L", actionType, detailType, Long::class.javaPrimitiveType,
                Long::class.javaPrimitiveType, String::class.java, loader.loadClass("com.tencent.mm.sdk.platformtools.o3"))
            check(target.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(target.modifiers))
            api.hook(target).setId("blackearstud.moments.retain.$remoteStage").intercept { chain ->
                val event = try {
                    val account = account()
                    val action = chain.args.getOrNull(0)
                    val node = chain.args.getOrNull(1)
                    val id = chain.args.getOrNull(2) as? Long
                    if (!bit(KEY, false) || !bit("moments_retain_comments", true) || account == null ||
                        chain.thisObject?.javaClass != owner || action == null || !actionType.isInstance(action) ||
                        node == null || !detailType.isInstance(node) || detail.get(action) !== node ||
                        id == null || id == 0L || post.getLong(action) != id || kind.getInt(node) != 9 ||
                        comment.getInt(node) == 0 || (actor.get(node) as? String).isNullOrBlank() || actor.get(node) == account) null
                    else CommentEvent(account, id, comment.getInt(node), actor.get(node) as String)
                } catch (error: Throwable) { hit("comment_error"); emit("moments_retention.comment_scope_read_failed", error); null }
                val previous = commentEvent.get()
                val wasAction = commentAction.get()
                val previousUpdates = uiUpdates.get()
                val updates = event?.let { UpdateBatch(it.account) }
                if (updates == null) uiUpdates.remove() else uiUpdates.set(updates)
                commentAction.set(true)
                if (event == null) commentEvent.remove() else { commentEvent.set(event); hit("comment_delete_event") }
                val result = try { chain.proceed() } finally {
                    if (previous == null) commentEvent.remove() else commentEvent.set(previous)
                    if (wasAction == null) commentAction.remove() else commentAction.set(wasAction)
                    if (previousUpdates == null) uiUpdates.remove() else uiUpdates.set(previousUpdates)
                }
                // Only publish after the native action returned normally; never replay it.
                if (updates != null) flushUiUpdates(updates)
                result
            }
            installed += remoteStage; hit("comment_scope_installed")
        } catch (error: Throwable) { emit("moments_retention.$remoteStage.install_failed", error) }

        val localStage = "local_comment_delete_scope"
        if (localStage !in installed) try {
            val owner = loader.loadClass("com.tencent.mm.plugin.sns.model.r2")
            val operation = owner.getDeclaredField("f").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
            val post = owner.getDeclaredField("g").apply { check(type == Long::class.javaPrimitiveType); isAccessible = true }
            val target = owner.getDeclaredMethod("onGYNetEnd", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, String::class.java, loader.loadClass("com.tencent.mm.network.y0"), ByteArray::class.java)
            check(target.returnType == Void.TYPE && !Modifier.isStatic(target.modifiers))
            api.hook(target).setId("blackearstud.moments.retain.$localStage").intercept { chain ->
                val event = try {
                    val receiver = chain.thisObject
                    val account = account()
                    if (receiver?.javaClass != owner || !bit(KEY, false) || account == null || operation.getInt(receiver) != 4 ||
                        post.getLong(receiver) == 0L) null else LocalDelete(account, post.getLong(receiver))
                } catch (error: Throwable) { hit("comment_error"); emit("moments_retention.local_comment_scope_read_failed", error); null }
                if (event == null) return@intercept chain.proceed()
                val previous = localDelete.get()
                localDelete.set(event); hit("local_comment_delete")
                try { chain.proceed() } finally {
                    if (previous == null) localDelete.remove() else localDelete.set(previous)
                }
            }
            installed += localStage; hit("comment_scope_installed")
        } catch (error: Throwable) { emit("moments_retention.$localStage.install_failed", error) }
    }

    /** Render-only annotation; absence from a refreshed list is NOT proof of deletion. */
    private fun installPostNotices(loader: ClassLoader) {
        val renderStage = "post_notice_render"
        if (renderStage !in installed) try {
            val wrapper = loader.loadClass("com.tencent.mm.plugin.sns.ui.uu")
            val renderedInfo = wrapper.getDeclaredField("a").apply { check(type == abi.info) }
            val renderedId = wrapper.getDeclaredField("j").apply { check(type == Long::class.javaPrimitiveType) }
            val plain = wrapper.getDeclaredField("k").apply { check(type == String::class.java) }
            val rich = wrapper.getDeclaredField("e").apply { check(type == CharSequence::class.java) }
            val target = loader.loadClass("com.tencent.mm.plugin.sns.data.a1").getDeclaredMethod("G0", abi.info,
                abi.objectType, Context::class.java, loader.loadClass("com.tencent.mm.plugin.sns.ui.iu"),
                Boolean::class.javaPrimitiveType, loader.loadClass("com.tencent.mm.storage.f8"), String::class.java,
                Map::class.java, Map::class.java, List::class.java)
            check(target.returnType == wrapper && Modifier.isStatic(target.modifiers))
            api.hook(target).setId("blackearstud.moments.retain.$renderStage").intercept { chain ->
                val result = chain.proceed()
                if (bit(KEY, false) && bit("moments_retain_post_notice", true)) try {
                    val info = chain.args.getOrNull(0)
                    val account = account()
                    if (result != null && wrapper.isInstance(result) && info != null && abi.info.isInstance(info) &&
                        renderedInfo.get(result) === info && renderedId.getLong(result) == abi.id.getLong(info) &&
                        account != null && abi.ad.invoke(info) != true && ordinaryLocal(abi.localFlag.getInt(info))) {
                        val id = abi.id.getLong(info)
                        val owner = abi.owner.get(info) as? String
                        if (owner != null && notices.contains(account, id, owner) && account() == account) {
                            val label = postNoticeLabel()
                            val old = plain.get(result) as? String ?: ""
                            val spans = rich.get(result) as? CharSequence ?: old
                            // Native D==1 rebuilds from k; other modes use e. Keep both in sync.
                            plain.set(result, "$label\n$old")
                            rich.set(result, SpannableStringBuilder().append(label).append('\n').append(spans))
                            hit("post_notice_rendered")
                        }
                    }
                } catch (error: Throwable) { hit("notice_error"); emit("moments_retention.post_notice_failed", error) }
                result
            }
            installed += renderStage; hit("notice_render_installed")
        } catch (error: Throwable) { emit("moments_retention.$renderStage.install_failed", error) }

        val observedStage = "post_observed"
        if (observedStage !in installed) try {
            val target = loader.loadClass("com.tencent.mm.plugin.sns.model.t5").getDeclaredMethod("o", abi.info,
                abi.objectType, String::class.java, Int::class.javaPrimitiveType)
            check(target.returnType == Long::class.javaPrimitiveType && Modifier.isStatic(target.modifiers))
            api.hook(target).setId("blackearstud.moments.retain.$observedStage").intercept { chain ->
                val captured = account()
                val result = chain.proceed()
                if (captured != null && account() == captured && bit(KEY, false)) try {
                    val info = chain.args.getOrNull(0)
                    val obj = chain.args.getOrNull(1)
                    val source = chain.args.getOrNull(3) as? Int
                    if (obj != null && abi.objectType.isInstance(obj) && source != null && source and 32 == 0 &&
                        result is Long && result != 0L && result == abi.objectId.getLong(obj) && abi.deleted.getInt(obj) == 0 &&
                        (info == null || (abi.info.isInstance(info) && abi.ad.invoke(info) != true))) {
                        val owner = abi.objectOwner.get(obj) as? String
                        // NoChange also proves the ID was returned. This observes presence,
                        // not a claim that w5.o necessarily persisted every response column.
                        if (!owner.isNullOrBlank() && notices.observed(captured, result, owner, source)) {
                            hit("post_notice_cleared")
                            requestUiUpdate(captured, result, owner)
                        }
                    }
                } catch (error: Throwable) { hit("notice_error"); emit("moments_retention.post_observed_failed", error) }
                result
            }
            installed += observedStage
        } catch (error: Throwable) { emit("moments_retention.$observedStage.install_failed", error) }
    }

    /** New ImproveContentView reads the lazy model text, not the legacy ou fields. */
    private fun installImprovePostNotices(loader: ClassLoader) {
        val stage = "improve_post_notice"
        if (stage in installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val view = loader.loadClass("fp4.o2")
            val data = loader.loadClass("lp4.b")
            val model = loader.loadClass("jp4.p")
            val getData = view.getDeclaredMethod("getData").apply { check(returnType == data) }
            val getModel = data.getDeclaredMethod("n").apply { check(returnType == model) }
            val getInfo = model.getDeclaredMethod("X0").apply { check(returnType == abi.info) }
            val loadContent = view.getDeclaredMethod("t").apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
            val getText = model.getDeclaredMethod("U0").apply { check(returnType == String::class.java && !Modifier.isStatic(modifiers)) }
            handles += api.hook(loadContent).setId("blackearstud.moments.retain.$stage.scope").intercept { chain ->
                val scope = try {
                    val account = if (bit(KEY, false) && bit("moments_retain_post_notice", true)) account() else null
                    val receiver = chain.thisObject
                    val boundData = if (account != null && receiver != null && view.isInstance(receiver)) getData.invoke(receiver) else null
                    val bound = if (boundData != null && data.isInstance(boundData)) getModel.invoke(boundData) else null
                    val info = if (bound != null && model.isInstance(bound)) getInfo.invoke(bound) else null
                    if (!bit(KEY, false) || !bit("moments_retain_post_notice", true) || account == null || bound == null || info == null ||
                        !abi.info.isInstance(info) || abi.ad.invoke(info) == true || !ordinaryLocal(abi.localFlag.getInt(info))) null else {
                        val id = abi.id.getLong(info)
                        val owner = abi.owner.get(info) as? String
                        if (owner == null || !notices.contains(account, id, owner)) null else NoticeRender(account, bound, id, owner)
                    }
                } catch (error: Throwable) { hit("notice_error"); emit("moments_retention.improve_scope_failed", error); null }
                val previous = noticeRender.get()
                // Clear an outer scope even when a nested, unrelated row is being bound.
                if (scope == null) noticeRender.remove() else noticeRender.set(scope)
                try { chain.proceed() } finally {
                    if (previous == null) noticeRender.remove() else noticeRender.set(previous)
                }
            }
            handles += api.hook(getText).setId("blackearstud.moments.retain.$stage.text").intercept { chain ->
                val result = chain.proceed()
                val scope = noticeRender.get()
                if (scope != null && chain.thisObject === scope.model && bit(KEY, false) && bit("moments_retain_post_notice", true) &&
                    account() == scope.account && notices.contains(scope.account, scope.post, scope.owner) && (result == null || result is String)) {
                    hit("post_notice_rendered")
                    "${postNoticeLabel()}\n${result ?: ""}"
                } else result
            }
            // V0 is a tiny final lazy getter; invalidate this one verified UI
            // caller so ART inlining cannot bypass the scoped text hook.
            try {
                if (api.deoptimize(loadContent)) hit("notice_deopt_ready") else hit("notice_deopt_failed")
            } catch (error: Throwable) { hit("notice_deopt_failed"); emit("moments_retention.improve_deopt_failed", error) }
            installed += stage; hit("notice_render_installed")
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            emit("moments_retention.$stage.install_failed", error)
        }
    }

    /** These native callbacks call D5/Q5 synchronously; direct cleanup calls stay native. */
    private fun installRefreshProtection(loader: ClassLoader) {
        for ((name, timeline) in listOf("i3" to true, "v2" to true, "o3" to false, "r3" to false)) {
            val stage = "scope_$name"
            if (stage in installed) continue
            try {
                val owner = loader.loadClass("com.tencent.mm.plugin.sns.model.$name")
                val target = if (name == "i3") owner.getDeclaredMethod("J", Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType, String::class.java, loader.loadClass("ci5.xm6"))
                else owner.getDeclaredMethod("onGYNetEnd", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType, String::class.java, loader.loadClass("com.tencent.mm.network.y0"), ByteArray::class.java)
                check(target.returnType == Void.TYPE && !Modifier.isStatic(target.modifiers))
                api.hook(target).setId("blackearstud.moments.retain.$stage").intercept { chain ->
                    if (!bit(KEY, false) || chain.thisObject?.javaClass != owner) return@intercept chain.proceed()
                    val account = account() ?: return@intercept chain.proceed()
                    val previous = refresh.get()
                    val previousUpdates = uiUpdates.get()
                    val updates = UpdateBatch(account)
                    refresh.set(Refresh(account, timeline)); uiUpdates.set(updates); hit("refresh_scope")
                    val result = try { chain.proceed() } finally {
                        if (previous == null) refresh.remove() else refresh.set(previous)
                        if (previousUpdates == null) uiUpdates.remove() else uiUpdates.set(previousUpdates)
                    }
                    flushUiUpdates(updates)
                    result
                }
                installed += stage
            } catch (error: Throwable) { emit("moments_retention.$stage.install_failed", error) }
        }
        for ((name, timeline) in listOf("Q5" to true, "j6" to false)) {
            if (name in installed) continue
            try {
                val target = if (timeline) abi.storage.getDeclaredMethod(name, String::class.java)
                    else abi.storage.getDeclaredMethod(name, String::class.java, Boolean::class.javaPrimitiveType, String::class.java)
                check(target.returnType == Void.TYPE && !Modifier.isStatic(target.modifiers))
                api.hook(target).setId("blackearstud.moments.retain.$name").intercept { chain ->
                    hit("filter_entry")
                    val scope = refresh.get()
                    if (!bit(KEY, false)) { hit("off"); return@intercept chain.proceed() }
                    if (scope == null || scope.timeline != timeline || account() != scope.account) {
                        hit("unscoped"); return@intercept chain.proceed()
                    }
                    val flag = if (timeline) 2 else when (chain.args.getOrNull(1)) { true -> 4; false -> 8; else -> 0 }
                    val where = chain.args.getOrNull(if (timeline) 0 else 2) as? String
                    val storage = chain.thisObject
                    val candidates = try {
                        if (flag == 0 || storage == null || !abi.storage.isInstance(storage)) emptyList()
                        else snapshot(storage, where, flag, scope.account)
                    } catch (error: Throwable) { hit("error"); emit("moments_retention.filter_read_failed", error); emptyList() }
                    // Never suppress, retry or fake the native source-clear operation.
                    val result = chain.proceed()
                    if (storage != null && bit(KEY, false) && account() == scope.account) {
                        try { restoreSources(storage, candidates, scope.account) }
                        catch (error: Throwable) { hit("error"); emit("moments_retention.source_restore_failed", error) }
                    } else hit("account_changed")
                    result
                }
                installed += name
                hit("installed")
                emit("moments_retention.$name.installed", null)
            } catch (error: Throwable) { emit("moments_retention.$name.install_failed", error) }
        }
    }

    /** Native suffix only, closed metadata projection, parameterized account and fixed limits. */
    private fun snapshot(storage: Any, nativeWhere: String?, flag: Int, account: String): List<Candidate> {
        if (nativeWhere == null || nativeWhere.length !in 1..8192 || !nativeWhere.trimStart().startsWith("where ", true) ||
            nativeWhere.any { it == ';' || it == '\u0000' } ||
            listOf("--", "/*", "*/").any(nativeWhere::contains) ||
            Regex("\\b(select|union|limit|order|update|delete|insert|pragma)\\b", RegexOption.IGNORE_CASE).containsMatchIn(nativeWhere)) {
            hit("filter_rejected"); return emptyList()
        }
        val query = "SELECT snsId,userName,sourceType,type,localFlag,length(content) AS bes_content_len FROM SnsInfo " +
            nativeWhere + " AND snsId != 0 AND userName != ? AND (sourceType & $flag)!=0 LIMIT 513"
        val db = abi.database.get(storage)
        val cursor = abi.query.invoke(db, query, arrayOf(account)) as? Cursor ?: run { hit("cursor_missing"); return emptyList() }
        val candidates = ArrayList<Candidate>()
        var bytes = 0L
        var rows = 0
        try {
            val idColumn = cursor.getColumnIndexOrThrow("snsId")
            val ownerColumn = cursor.getColumnIndexOrThrow("userName")
            val sourceColumn = cursor.getColumnIndexOrThrow("sourceType")
            val typeColumn = cursor.getColumnIndexOrThrow("type")
            val localColumn = cursor.getColumnIndexOrThrow("localFlag")
            val lengthColumn = cursor.getColumnIndexOrThrow("bes_content_len")
            while (cursor.moveToNext()) {
                // If native filter exceeds limits, skip the WHOLE batch, not an arbitrary prefix.
                if (++rows > MAX_FILTER_ROWS) { hit("budget_skip"); return emptyList() }
                hit("snapshot_rows")
                val length = cursor.getInt(lengthColumn)
                if (length !in 1..MAX_BYTES) { hit("content_rejected"); continue }
                bytes += length
                if (bytes > MAX_FILTER_BYTES) { hit("budget_skip"); return emptyList() }
                val id = cursor.getLong(idColumn)
                val owner = cursor.getString(ownerColumn) ?: continue
                val type = cursor.getInt(typeColumn)
                val source = cursor.getInt(sourceColumn)
                // Native w5.o marks a normal bidirectional friend's post with
                // localFlag bit2. Nonzero is NOT synonymous with pending/local-only.
                // Read bounded metadata before this check so rejections are visible.
                val local = cursor.getInt(localColumn)
                if (!ordinaryLocal(local)) { hit("local_state_rejected"); continue }
                if (id == 0L || owner.isBlank() || owner.length > 512 || owner == account) { hit("identity_rejected"); continue }
                if (type !in ORDINARY_TYPES) { hit("type_rejected"); continue }
                if (source and flag == 0) { hit("source_guard"); continue }
                candidates.add(Candidate(id, owner, type, source and flag))
            }
        } finally { cursor.close() }
        if (account() != account) { hit("account_changed"); return emptyList() }
        if (rows == 0) hit("snapshot_empty")
        if (candidates.isNotEmpty()) hit("cached_found") else hit("no_candidates")
        return candidates
    }

    private fun restoreSources(storage: Any, candidates: List<Candidate>, account: String) {
        val db = abi.database.get(storage)
        for (candidate in candidates) {
            if (!bit(KEY, false) || account() != account) { hit("account_changed"); return }
            val current = abi.lookup.invoke(storage, candidate.id) ?: continue // hard deletion is never rebuilt
            val local = abi.localFlag.getInt(current)
            if (!ordinaryLocal(local)) { hit("local_state_rejected"); continue }
            if (!abi.info.isInstance(current) || abi.id.getLong(current) != candidate.id ||
                abi.owner.get(current) != candidate.owner || candidate.owner == account ||
                abi.type.getInt(current) != candidate.type || abi.ad.invoke(current) == true) {
                hit("owner_unknown"); continue
            }
            val content = abi.content.get(current) as? ByteArray
            if (content == null || content.size !in 1..MAX_BYTES) continue
            val source = abi.source.getInt(current)
            val next = source or candidate.flag
            if (next == source) continue
            if (account() != account) { hit("account_changed"); return }
            val values = ContentValues().apply { put("sourceType", next) }
            // Compare-and-set: concurrent/native changes to source/owner/type/local state must not be lost.
            val affected = abi.patch.invoke(db, "SnsInfo", values,
                "snsId=? AND userName=? AND sourceType=? AND localFlag=? AND type=?",
                arrayOf(candidate.id.toString(), candidate.owner, source.toString(), local.toString(), candidate.type.toString())) as Int
            if (affected == 1) {
                hit("preserved")
                if (bit(KEY, false) && account() == account) {
                    val changed = notices.retained(account, candidate.id, candidate.owner, candidate.flag)
                    hit("post_notice_recorded")
                    if (changed) requestUiUpdate(account, candidate.id, candidate.owner)
                }
            } else hit("cas_skipped")
            // The UI may say locally retained, but never claim that omission proves deletion.
        }
    }
    // Exact allowlist, not a blanket nonzero relaxation: 0 or the verified
    // BIDIRFRIEND bit2 only. Hidden/waiting/holding/failed/unknown flags stay native.
    private fun ordinaryLocal(flag: Int) = flag == 0 || flag == 2
    private fun account(): String? = runCatching { abi.self.invoke(null) as? String }.getOrNull()?.takeIf { it.isNotBlank() }
    private fun hit(stage: String) { RuntimeDiagnostics.hit("sns_retain.$stage") }

    private fun retain(cached: Any, incoming: Any, id: Long): Prepared? {
        if (!abi.info.isInstance(cached) || abi.id.getLong(cached) != id) return null
        val self = abi.self.invoke(null) as? String ?: return null
        val owner = abi.owner.get(cached) as? String ?: return null
        if (self.isBlank() || owner.isBlank() || owner == self || abi.owner.get(incoming) != owner) return null
        if (!ordinaryLocal(abi.localFlag.getInt(cached)) || !ordinaryLocal(abi.localFlag.getInt(incoming))) {
            hit("local_state_rejected"); return null
        }
        if (abi.ad.invoke(cached) == true || abi.ad.invoke(incoming) == true ||
            abi.type.getInt(cached) !in ORDINARY_TYPES || abi.type.getInt(incoming) != abi.type.getInt(cached)) return null
        val oldSource = abi.source.getInt(cached)
        if (oldSource and (2 or 4 or 8 or 128) == 0) { hit("source_guard"); return null }
        val oldContent = bytes(abi.content, cached) ?: return null
        val copy = abi.cloneInfo(incoming)
        var changed = false
        var retainedSources = 0
        var retainedComments = false
        // Ordinary nonempty refresh runs w5.h -> removeSourceFlag(source) -> A5,
        // not D5. It can clear bit2 while bit4 remains: newSource need NOT be zero.
        // Restrict this omission protection to the same verified refresh scope.
        val scope = refresh.get()
        val newSource = abi.source.getInt(incoming)
        val lost = if (scope != null && scope.account == self) oldSource and
            (if (scope.timeline) 2 else (4 or 8)) and newSource.inv() else 0
        if (abi.sourceDirty.getBoolean(incoming) && lost != 0) {
            abi.source.setInt(copy, newSource or lost)
            abi.sourceDirty.setBoolean(copy, true)
            changed = true
            hit("write_source_prepared")
            retainedSources = lost
            // Omission/pagination is not proven deletion. Annotation is render-only.
        } else if (abi.sourceDirty.getBoolean(incoming) && newSource == 0 && scope == null) {
            abi.source.setInt(copy, oldSource)
            abi.sourceDirty.setBoolean(copy, true)
            abi.content.set(copy, oldContent.copyOf())
            abi.contentDirty.setBoolean(copy, true)
            retainedSources = oldSource and (2 or 4 or 8 or 128)
            changed = true
        }
        if (bit("moments_retain_comments", true) && abi.attrDirty.getBoolean(incoming)) {
            hit("comment_write_entry")
            val local = localDelete.get()
            if (local != null && local.account == self && local.post == id) hit("comment_local_skipped") else {
                val oldAttr = bytes(abi.attr, cached)
                val newAttr = bytes(abi.attr, incoming)
                if (oldAttr != null && newAttr != null) {
                    val merged = mergeComments(oldAttr, newAttr, id, owner, self)
                    if (merged != null) {
                        abi.setAttr.invoke(copy, merged); abi.attrDirty.setBoolean(copy, true)
                        changed = true; retainedComments = true
                    }
                }
            }
        }
        if (account() != self || !bit(KEY, false)) { hit("account_changed"); return null }
        return if (changed) Prepared(copy, owner, retainedSources, retainedComments) else null
    }

    private fun mergeComments(oldBytes: ByteArray, newBytes: ByteArray, id: Long, owner: String, self: String): ByteArray? {
        val old = abi.parse(abi.objectType, oldBytes)
        val fresh = abi.parse(abi.objectType, newBytes)
        if (abi.objectId.getLong(old) != id || abi.objectId.getLong(fresh) != id ||
            abi.objectOwner.get(old) != owner || abi.objectOwner.get(fresh) != owner ||
            abi.deleted.getInt(fresh) != 0 || abi.noChange.getInt(fresh) != 0) return null
        val oldList = abi.comments.get(old) as? List<*> ?: return null
        val newList = abi.comments.get(fresh) as? List<*> ?: return null
        if (oldList.size !in 1..MAX_COMMENTS || newList.size > MAX_COMMENTS) return null
        val event = commentEvent.get()
        if (commentAction.get() == true && event == null) { hit("comment_event_mismatch"); return null }
        // An event for another post/account must never turn a partial list into a full sync.
        if (event != null && (event.account != self || event.post != id)) { hit("comment_event_mismatch"); return null }
        val exact = event != null
        if (!exact && (abi.commentCount.getInt(old) != oldList.size || abi.listCount.getInt(old) != oldList.size ||
            abi.commentCount.getInt(fresh) != newList.size || abi.listCount.getInt(fresh) != newList.size)) {
            hit("comment_count_rejected"); return null
        }
        fun key(node: Any?): String? {
            if (node == null || !abi.commentType.isInstance(node) || abi.commentKind.getInt(node) !in setOf(0, 2)) return null
            val user = abi.commentUser.get(node) as? String ?: return null
            val commentId = abi.commentId.getInt(node)
            return if (user.isBlank() || user.length > 512 || commentId == 0) null else "$user\u0000$commentId"
        }
        val existing = newList.map { key(it) ?: run { hit("comment_key_rejected"); return null } }.toMutableSet()
        if (existing.size != newList.size) { hit("comment_key_rejected"); return null }
        val oldKeys = oldList.map { key(it) ?: run { hit("comment_key_rejected"); return null } }
        if (oldKeys.toSet().size != oldList.size) { hit("comment_key_rejected"); return null }
        if (event != null) {
            // Native type9 may be issued by the post owner for another person's
            // comment: match the unique server ID, not actor == comment author.
            val targets = oldList.filter { abi.commentId.getInt(it) == event.comment }
            if (targets.isEmpty()) { hit("comment_event_unmatched"); return null }
            if (targets.size != 1) { hit("comment_key_rejected"); return null }
            val targetUser = abi.commentUser.get(targets.single())
            if (targetUser == self) { hit("comment_event_unmatched"); return null }
            if (newList.any { abi.commentId.getInt(it) == event.comment && abi.commentUser.get(it) != targetUser }) {
                hit("comment_key_rejected"); return null
            }
            if (targetUser != event.actor) hit("comment_owner_action")
        }
        val merged = LinkedList<Any>()
        newList.forEach { merged.add(checkNotNull(it)) }
        var restored = 0
        for ((position, node) in oldList.withIndex()) {
            val identity = oldKeys[position]
            if (abi.commentUser.get(node) == self || identity in existing) continue
            if (event != null && abi.commentId.getInt(node) != event.comment) continue
            val text = abi.commentText.get(node) as? String ?: continue
            if (text.isBlank() || text.length > 10_000) continue
            // Presentation wording is user-configured; evidence/retention guards above stay unchanged.
            if (bit("moments_retain_comment_notice", true)) abi.commentText.set(node,
                mark(text.removePrefix(MomentsRetentionNoticeState.LABEL + " "), notice("moments_retain_comment_text")))
            merged.add(checkNotNull(node)); existing.add(identity); restored++
            if (merged.size > MAX_COMMENTS) return null
        }
        if (restored == 0) { if (exact) hit("comment_event_unmatched"); return null }
        abi.comments.set(fresh, merged)
        // f3.L removes one node without changing either count. Preserve those exact
        // native counts for the event path, including paginated totals greater than list size.
        if (!exact) {
            abi.commentCount.setInt(fresh, merged.size)
            abi.listCount.setInt(fresh, merged.size)
        } else hit("comment_event_matched")
        hit("comments_prepared")
        return abi.serialize(fresh)
    }

    /** Queue only local view updates, after a successful native write or real notice transition. */
    private fun requestUiUpdate(account: String, post: Long, owner: String) {
        if (!bit(KEY, false) || account() != account) { hit("ui_refresh_stale"); return }
        val batch = uiUpdates.get()
        if (batch != null && batch.account == account) {
            val previous = batch.posts[post]
            if (previous != null && previous != owner) { hit("ui_refresh_stale"); return }
            if (post !in batch.posts && batch.posts.size >= MAX_FILTER_ROWS) { hit("ui_refresh_budget_skip"); return }
            batch.posts[post] = owner
            return
        }
        try {
            val updater = uiRefresh
            if (updater == null) hit("ui_refresh_unavailable") else updater.request(account, post, owner)
        } catch (error: Throwable) { hit("ui_refresh_error"); emit("moments_retention.ui_refresh.request_failed", error) }
    }

    private fun flushUiUpdates(batch: UpdateBatch) {
        for ((post, owner) in batch.posts) requestUiUpdate(batch.account, post, owner)
    }

    private fun bit(key: String, default: Boolean) = runCatching { prefs?.getBoolean(key, default) ?: default }.getOrDefault(false)
    private fun notice(key: String): String = runCatching { prefs?.getString(key, "[已删除]") ?: "[已删除]" }
        .getOrDefault("[已删除]").takeIf { it.length in 1..64 && it.none(Char::isISOControl) } ?: "[已删除]"
    private fun postNoticeLabel(): String = notice("moments_retain_post_text")
    private fun mark(text: String, mark: String) = if (text.startsWith(mark)) text else "$mark $text"
    private fun bytes(field: Field, instance: Any): ByteArray? = (field.get(instance) as? ByteArray)?.takeIf { it.size in 1..MAX_BYTES }?.copyOf()
    private fun emit(stage: String, error: Throwable?) {
        if (reported.add(stage)) runCatching { report(stage, error?.let { IllegalStateException(it.javaClass.name) }) }
    }

    private class Abi(loader: ClassLoader) {
        val storage = loader.loadClass("com.tencent.mm.plugin.sns.storage.f2")
        val info = loader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")
        private val base = loader.loadClass("tm.ua")
        val self = loader.loadClass("o61.z1").getDeclaredMethod("u").apply { check(Modifier.isStatic(modifiers) && returnType == String::class.java) }
        val lookup = storage.getDeclaredMethod("b2", Long::class.javaPrimitiveType).apply { check(returnType == info) }
        private val dbType = loader.loadClass("com.tencent.mm.plugin.sns.storage.q2")
        val database = storage.getDeclaredField("d").apply { check(type == dbType); isAccessible = true }
        val query = dbType.getDeclaredMethod("C", String::class.java, Array<String>::class.java).apply {
            check(Cursor::class.java.isAssignableFrom(returnType) && !Modifier.isStatic(modifiers))
        }
        val patch = dbType.getDeclaredMethod("q", String::class.java, ContentValues::class.java, String::class.java, Array<String>::class.java).apply {
            check(returnType == Int::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
        }
        val ad = info.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val setAttr = info.getDeclaredMethod("setAttrBuf", ByteArray::class.java).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
        val id = base.field("field_snsId", Long::class.javaPrimitiveType!!)
        val owner = base.field("field_userName", String::class.java)
        val source = base.field("field_sourceType", Int::class.javaPrimitiveType!!)
        val localFlag = base.field("field_localFlag", Int::class.javaPrimitiveType!!)
        val type = base.field("field_type", Int::class.javaPrimitiveType!!)
        val content = base.field("field_content", ByteArray::class.java)
        val attr = base.field("field_attrBuf", ByteArray::class.java)
        // convertTo() serializes these columns only when its native dirty bit is true.
        val sourceDirty = base.field("__hadSetsourceType", Boolean::class.javaPrimitiveType!!)
        val contentDirty = base.field("__hadSetcontent", Boolean::class.javaPrimitiveType!!)
        val attrDirty = base.field("__hadSetattrBuf", Boolean::class.javaPrimitiveType!!)
        private val clone = info.getDeclaredMethod("getNewSnsInfo", info).apply { check(Modifier.isStatic(modifiers) && returnType == info) }
        // Native helper omits several newer columns. Copy every base instance field too,
        // including __hadSet bits, without guessing or dropping unrelated update values.
        private val columns = base.declaredFields.filter { !Modifier.isStatic(it.modifiers) }.onEach { it.isAccessible = true }
        fun cloneInfo(value: Any): Any = checkNotNull(clone.invoke(null, value)).also { copy ->
            check(copy !== value)
            columns.forEach { field -> field.set(copy, (field.get(value) as? ByteArray)?.copyOf() ?: field.get(value)) }
        }
        val objectType = loader.loadClass("com.tencent.mm.protocal.protobuf.SnsObject")
        val timeline = loader.loadClass("com.tencent.mm.protocal.protobuf.TimeLineObject")
        val commentType = loader.loadClass("ci5.dk6")
        private val proto = loader.loadClass("com.tencent.mm.protobuf.f")
        private val parse = proto.getMethod("parseFrom", ByteArray::class.java).apply { check(returnType == proto) }
        private val serialize = proto.getMethod("toByteArray").apply { check(returnType == ByteArray::class.java) }
        fun parse(type: Class<*>, bytes: ByteArray): Any = checkNotNull(parse.invoke(type.getConstructor().newInstance(), bytes.copyOf())).also { check(type.isInstance(it)) }
        fun serialize(value: Any): ByteArray = (serialize.invoke(value) as ByteArray).also { check(it.size in 1..MAX_BYTES) }
        val description = timeline.field("ContentDesc", String::class.java)
        val objectId = objectType.field("Id", Long::class.javaPrimitiveType!!)
        val objectOwner = objectType.field("Username", String::class.java)
        val deleted = objectType.field("DeleteFlag", Int::class.javaPrimitiveType!!)
        val noChange = objectType.field("NoChange", Int::class.javaPrimitiveType!!)
        val comments = objectType.field("CommentUserList", LinkedList::class.java)
        val commentCount = objectType.field("CommentCount", Int::class.javaPrimitiveType!!)
        val listCount = objectType.field("CommentUserListCount", Int::class.javaPrimitiveType!!)
        val commentUser = commentType.field("d", String::class.java)
        // m is the native server comment ID. i is only the creation timestamp.
        val commentId = commentType.field("m", Int::class.javaPrimitiveType!!)
        val commentKind = commentType.field("g", Int::class.javaPrimitiveType!!)
        val commentText = commentType.field("h", String::class.java)
        private fun Class<*>.field(name: String, expected: Class<*>) = getDeclaredField(name).apply { check(type == expected); isAccessible = true }
    }
    companion object {
        private const val KEY = "moments_anti_recall_enabled"
        private const val MAX_BYTES = 2_000_000
        private const val MAX_COMMENTS = 2_000
        private const val MAX_FILTER_ROWS = 512
        private const val MAX_FILTER_BYTES = 16L * 1024 * 1024
        private val ORDINARY_TYPES = setOf(1, 2, 3, 4, 5, 9, 10, 12, 13, 14, 15, 18, 19, 26, 28, 30, 34, 36, 41, 42, 47, 54)
    }
}
