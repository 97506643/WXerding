package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.text.NoCopySpan
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Local native Moments surfaces only. No model hooks, adapter filtering or click remapping. */
internal class CloseFriendInteractions(
    private val api: XposedInterface,
    private val host: Application,
    private val policy: CloseFriendPolicy
) {
    private val loader get() = host.classLoader
    private val layout by lazy { loader.loadClass(UI + "improve.view.ImproveInteractionLayout") }
    private val model by lazy { layout.getDeclaredField("m").type }
    private fun <T> abi(old: T, new: T) = when (model.name) {
        "cl4.p" -> old
        "jp4.p" -> new
        else -> error("Unsupported Moments layout")
    }
    private val node by lazy { loader.loadClass(abi("gd5.mg6", "ci5.dk6")) }
    private val author by lazy { node.member("d", String::class.java) }
    private val likes by lazy { loader.loadClass(UI + "SnsLikesTextView") }
    private val likeText by lazy { likes.member("i", loader.loadClass(UI + "MaskTextView")) }
    private val fullText by lazy { likes.member("m", SpannableStringBuilder::class.java) }
    private val click by lazy { loader.loadClass("com.tencent.mm.pluginsdk.ui.span.d1") }
    private val clickId by lazy { click.member("d", Any::class.java) }
    private fun Class<*>.member(name: String, expected: Class<*>) = getDeclaredField(name).apply {
        check(type == expected); isAccessible = true
    }

    private enum class Kind { ICON, COMMENT, DETAIL_COMMENT, AVATAR, LIKES }
    private class Row(val kind: Kind, val id: String?) {
        var hidden = false
        var height: Int? = null
    }
    // Spans reference activities and views. Store the undo snapshot only on the displayed
    // Spannable itself, never as a value of the weak-key table or in a host view tag.
    private class Original(val text: SpannableStringBuilder) : NoCopySpan
    private val rows = WeakHashMap<View, Row>()
    private fun main() = Looper.myLooper() === Looper.getMainLooper()
    private fun ids() = if (policy.options().snsReactions) policy.ids() else emptySet()
    private fun hideIcon() = policy.options().snsIcon && policy.hiding()

    fun install() {
        runCatching { timelineIcon() }
        runCatching { detailIcon() }
        runCatching { timelineComments() }
        runCatching { timelineLikes() }
        runCatching { detailComments() }
        runCatching { detailLikes() }
        policy.onRefresh {
            if (!main() || rows.isEmpty()) return@onRefresh
            val hidden = ids()
            val icon = hideIcon()
            rows.entries.map { it.key to it.value }.forEach { (view, row) ->
                if (rows[view] === row) runCatching {
                    restore(view, row)
                    render(view, row, hidden, icon)
                }
            }
        }
    }

    private fun timelineIcon() {
        // ImproveTimelineItemMeasure.loadGroupPermissionView is inlined into this bind.
        val owner = loader.loadClass(abi("yk4.o2", "fp4.o2"))
        val item = loader.loadClass(abi("el4.b", "lp4.b"))
        val method = owner.getDeclaredMethod(abi("h", "d"), loader.loadClass(abi("qw5.s0", "p16.s0")), item, Integer.TYPE)
        val image = owner.getMethod("getGroupImageStub")
        val current = owner.getMethod("getImproveListItem")
        check(method.returnType == java.lang.Boolean.TYPE && image.returnType == View::class.java && current.returnType == item)
        api.hook(method).setId(PREFIX + "timeline.icon").intercept { chain ->
            val view = chain.thisObject as? View
            if (view == null || !main()) return@intercept chain.proceed()
            runCatching { forget(image.invoke(view) as? View) }
            val result = chain.proceed()
            runCatching {
                if (screen(view.context) == FEED && current.invoke(view) === chain.args[1]) {
                    bindIcon(image.invoke(view) as? View)
                }
            }
            result
        }
    }

    private fun detailIcon() {
        val detail = loader.loadClass(DETAIL)
        val root = detail.member("f", View::class.java)
        val method = detail.getDeclaredMethod(abi("M8", "i9"), loader.loadClass("com.tencent.mm.protocal.protobuf.SnsObject"),
            loader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo"))
        check(method.returnType == Void.TYPE)
        // Same WeImageView looked up by SnsCommentDetailUI.setGroupIcon; never search decor.
        val id = abi(0x7f0a0300, 0x7f0a030b)
        fun icon(owner: Any?) = (root.get(owner) as? View)?.findViewById<View>(id)
        api.hook(method).setId(PREFIX + "detail.icon").intercept { chain ->
            if (!main() || chain.thisObject?.javaClass != detail) return@intercept chain.proceed()
            runCatching { forget(icon(chain.thisObject)) }
            val result = chain.proceed()
            runCatching { bindIcon(icon(chain.thisObject)) }
            result
        }
    }

    private fun bindIcon(view: View?) {
        if (view == null || view.javaClass.name != "com.tencent.mm.ui.widget.imageview.WeImageView" || view.visibility != View.VISIBLE) return
        val row = Row(Kind.ICON, null)
        rows[view] = row
        render(view, row, emptySet(), hideIcon())
    }

    private fun timelineComments() {
        val comment = loader.loadClass(UI + "improve.view.ImproveCommentView")
        val content = comment.member("s", node)
        val current = layout.member("m", model)
        val bind = layout.getDeclaredMethod("k", model, comment, Integer.TYPE)
        check(bind.returnType == Void.TYPE)
        // Also runs on the single-comment update path. Never remove a child: native
        // translate, reply and long-press callbacks use the original child index.
        api.hook(bind).setId(PREFIX + "timeline.comment").intercept { chain ->
            val view = chain.args[1] as? View
            if (!main() || view == null) return@intercept chain.proceed()
            runCatching { forget(view) }
            val result = chain.proceed()
            runCatching {
                if (screen(view.context) == FEED && current.get(chain.thisObject) === chain.args[0]) {
                    bindPerson(view, Kind.COMMENT, author.get(content.get(view)) as? String, ids())
                }
            }
            result
        }
    }

    private fun detailComments() {
        val adapter = loader.loadClass(DETAIL + "\$CommentListAdapter")
        val info = loader.loadClass(UI + abi("v1", "x1"))
        val content = info.member("e", node)
        val holder = loader.loadClass(adapter.name + "\$ViewHolder")
        val bound = info.member("f", Any::class.java)
        val avatar = holder.member("a", ImageView::class.java)
        val get = adapter.getDeclaredMethod("getView", Integer.TYPE, View::class.java, ViewGroup::class.java)
        check(get.returnType == View::class.java)
        api.hook(get).setId(PREFIX + "detail.comment").intercept { chain ->
            if (!main()) return@intercept chain.proceed()
            runCatching { forget(chain.args[1] as? View) }
            val result = chain.proceed()
            if (result is View) runCatching {
                forget(result)
                if (screen(result.context) != DETAIL) return@runCatching
                // Position 0 can be the likes header. Use only the actual CommentClickInfo
                // and require the avatar's user tag to agree with its comment author.
                val tag = result.tag?.takeIf(info::isInstance) ?: return@runCatching
                val id = author.get(content.get(tag)) as? String ?: return@runCatching
                if ((avatar.get(bound.get(tag)) as? View)?.tag == id) bindPerson(result, Kind.DETAIL_COMMENT, id, ids())
            }
            result
        }
    }

    private fun detailLikes() {
        val detail = loader.loadClass(DETAIL)
        val root = detail.member("o", LinearLayout::class.java)
        val grid = loader.loadClass(UI + "y0")
        val avatar = loader.loadClass(UI + "StoryTouchImageView")
        val method = detail.getDeclaredMethod(abi("O8", "k9"), List::class.java, java.lang.Boolean.TYPE)
        check(method.returnType == java.lang.Boolean.TYPE)
        api.hook(method).setId(PREFIX + "detail.likes").intercept { chain ->
            val result = chain.proceed()
            if (main() && chain.thisObject?.javaClass == detail) runCatching {
                // Native setLikedHeader builds o -> AutoLayout -> row -> newly tagged avatar.
                val box = root.get(chain.thisObject) as? LinearLayout ?: return@runCatching
                val hidden = ids()
                for (i in 0 until box.childCount) {
                    val group = box.getChildAt(i) as? ViewGroup ?: continue
                    if (group.javaClass != grid) continue
                    for (j in 0 until group.childCount) {
                        val line = group.getChildAt(j) as? LinearLayout ?: continue
                        for (k in 0 until line.childCount) {
                            val view = line.getChildAt(k)
                            if (view.javaClass != avatar) continue
                            forget(view)
                            bindPerson(view, Kind.AVATAR, view.tag as? String, hidden)
                        }
                    }
                }
            }
            result
        }
    }

    private fun timelineLikes() {
        val bind = layout.getDeclaredMethod("setupLayout", model)
        val child = layout.getDeclaredMethod("getLikeLayout")
        val shrink = likes.getDeclaredMethod("a")
        val bound = WeakHashMap<View, WeakReference<View>>()
        check(child.returnType == likes && bind.returnType == Void.TYPE && shrink.returnType == Void.TYPE)
        // The native expansion/overflow pass may replace the displayed text again.
        api.hook(shrink).setId(PREFIX + "timeline.shrink").intercept { chain ->
            val result = chain.proceed()
            val view = chain.thisObject as? View
            if (main() && view != null && rows[view]?.kind == Kind.LIKES) runCatching {
                if (view.visibility == View.VISIBLE) maskText(view, ids())
            }
            result
        }
        api.hook(bind).setId(PREFIX + "timeline.likes").intercept { chain ->
            val owner = chain.thisObject as? View
            if (!main() || owner == null) return@intercept chain.proceed()
            // Do not force the host's lazy child getter before the first native bind.
            runCatching { forget(bound.remove(owner)?.get()) }
            val result = chain.proceed()
            runCatching {
                if (screen(owner.context) != FEED) return@runCatching
                val view = child.invoke(owner) as? View ?: return@runCatching
                if (view.visibility == View.VISIBLE) {
                    bound[owner] = WeakReference(view)
                    val row = Row(Kind.LIKES, null)
                    rows[view] = row
                    render(view, row, ids(), false)
                }
            }
            result
        }
    }

    private fun bindPerson(view: View, kind: Kind, id: String?, hidden: Set<String>) {
        if (id.isNullOrBlank()) return
        val row = Row(kind, id)
        rows[view] = row
        render(view, row, hidden, false)
    }

    private fun render(view: View, row: Row, hidden: Set<String>, icon: Boolean) {
        if (view.visibility != View.VISIBLE) return
        when (row.kind) {
            Kind.ICON -> if (!icon) return
            Kind.LIKES -> {
                if (hidden.isEmpty()) return
                val full = fullText.get(view) as? Spanned ?: return
                val spans = full.getSpans(0, full.length, click)
                if (spans.isEmpty()) return
                // A collapsed preview may contain only hidden users but still have
                // ordinary people behind Expand. Only hide the box for a full match.
                if (!spans.all { isHidden(it, hidden) }) return maskText(view, hidden)
            }
            else -> if (row.id == null || row.id !in hidden) return
        }
        row.hidden = true
        if (row.kind == Kind.DETAIL_COMMENT) {
            val params = view.layoutParams ?: AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).also { view.layoutParams = it }
            row.height = params.height
            params.height = 0
        }
        view.visibility = View.GONE
    }

    private fun isHidden(span: Any, hidden: Set<String>): Boolean {
        val id = clickId.get(span) as? String ?: return false
        return id in hidden
    }

    /** d1.d is the click target (tuple[0]), not the nickname (tuple[1]). Keep every
     * surviving span and its UTF-16 offsets. Never edit the host's full text builder. */
    private fun maskText(view: View, hidden: Set<String>) {
        if (hidden.isEmpty()) return
        val label = likeText.get(view) as? TextView ?: return
        val text = label.text as? Spanned ?: return
        if (original(text) != null) return
        val spans = text.getSpans(0, text.length, click)
        if (spans.none { isHidden(it, hidden) }) return
        val chars = text.toString().toCharArray()
        val skip = BooleanArray(chars.size)
        var visible = false
        var end = 0
        for (span in spans.sortedBy { text.getSpanStart(it) }) {
            val start = text.getSpanStart(span)
            if (start < end) return
            end = text.getSpanEnd(span)
            if (end <= start || end > chars.size) return
            val hide = isHidden(span, hidden)
            if ((!visible || hide) && start >= 2 && chars[start - 2] == ',' && chars[start - 1] == ' ') {
                skip[start - 2] = true; skip[start - 1] = true
            }
            if (!hide) { visible = true; continue }
            // Optional per-person badge is a replacement span on a following space.
            if (end < chars.size && chars[end] == ' ' && text.getSpans(end, end + 1, ReplacementSpan::class.java)
                    .any { text.getSpanStart(it) == end && text.getSpanEnd(it) == end + 1 }) end++
            skip.fill(true, start, end)
        }
        for (i in chars.indices) if (skip[i]) chars[i] = '\u2060'
        val output = SpannableString(String(chars))
        val snapshot = SpannableStringBuilder(text) // excludes framework NoCopySpan watchers
        for (span in snapshot.getSpans(0, snapshot.length, Any::class.java)) {
            val start = snapshot.getSpanStart(span)
            val stop = snapshot.getSpanEnd(span)
            if (start < stop && skip[start] && skip[stop - 1]) continue
            output.setSpan(span, start, stop, snapshot.getSpanFlags(span))
        }
        label.setText(output, TextView.BufferType.SPANNABLE)
        (label.text as? Spannable)?.setSpan(Original(snapshot), 0, output.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun original(text: Spanned) = text.getSpans(0, text.length, Original::class.java).firstOrNull()
    private fun forget(view: View?) {
        if (view == null) return
        rows.remove(view)?.let { restore(view, it) }
    }
    private fun restore(view: View, row: Row) {
        if (row.hidden) {
            val params = view.layoutParams
            if (params != null && params.height == 0 && row.height != null) {
                params.height = row.height!!
                view.requestLayout()
            }
            if (view.visibility == View.GONE) view.visibility = View.VISIBLE
            row.hidden = false
        }
        if (row.kind == Kind.LIKES) {
            val label = likeText.get(view) as? TextView ?: return
            val saved = original(label.text as? Spanned ?: return) ?: return
            label.setText(saved.text, TextView.BufferType.SPANNABLE)
        }
    }

    private fun screen(context: Context): String? {
        var current = context
        repeat(10) {
            if (current is Activity) return current.javaClass.name
            current = (current as? ContextWrapper)?.baseContext ?: return null
        }
        return null
    }
    private companion object {
        const val PREFIX = "blackearstud.close_friends.interactions."
        const val UI = "com.tencent.mm.plugin.sns.ui."
        const val DETAIL = UI + "SnsCommentDetailUI"
        const val FEED = UI + "improve.ImproveSnsTimelineUI"
    }
}
