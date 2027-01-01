package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListAdapter
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

/** UI fallback only. No position remapping, cursor changes or writes to host models. */
internal class CloseFriendLists(
    private val api: XposedInterface,
    private val host: Application,
    private val policy: CloseFriendPolicy
) {
    private enum class Page { CHATS, ADDRESS, SELECT, RECENT, SHARE, TAG, STATUS, STORAGE, FEED, MAIN, SINGLE, GROUP }
    private class Row(val page: Page, val user: String, val postId: Long?) {
        var masked = false
        var height: Int? = null
        var width: Int? = null
        var visibility = View.VISIBLE
        var children: List<Pair<View, Int>>? = null
        var blockedClick = false
        var wasClickable = false
    }
    // Main thread only. Neither values nor reflection caches retain a window, holder or adapter.
    private val rows = WeakHashMap<View, Row>()
    private val adapters = WeakHashMap<Any, Boolean>()
    private val groupMembers = WeakHashMap<Any, Boolean>()
    private val groupLists = WeakHashMap<Any, List<*>>()
    private var groupListMethod: Method? = null
    private var groupRefreshing = false
    private var lastSignature: String? = null
    private val members = HashMap<Pair<Class<*>, String>, Field?>()
    private val loader get() = host.classLoader
    private val newer = false // Version routed by the host engine.
    private fun abi(old: String, new: String) = if (newer) new else old

    fun install() {
        for (adapter in listOf(
            MM + "ui.conversation.t2", MM + "ui.contact.e", MM + "ui.contact.s4",
            MM + "plugin.fts.ui.f0", abi("i22.t2", "a52.s1"),
            abi(MM + "chatroom.ui.u3", MM + "chatroom.ui.w3")
        )) runCatching { installClassic(adapter) }
        runCatching { installRecycler() }
        runCatching { installRecent() }
        runCatching { installGroupMembers() }
        runCatching { installGroupList() }
        policy.onRefresh {
            val signature = policy.visibilitySignature()
            if (signature != lastSignature) {
                lastSignature = signature
                // Existing rows may have been bound before a mask change or while the
                // settings dialog was open. Rebinding makes them run through our hooks.
                for (adapter in adapters.keys.toList()) runCatching {
                    if (adapter is android.widget.BaseAdapter) adapter.notifyDataSetChanged()
                    else adapter.javaClass.getMethod("notifyDataSetChanged").invoke(adapter)
                }
                for (adapter in groupMembers.keys.toList()) runCatching {
                    if (adapter.field("f") as? List<*> == null) return@runCatching
                    adapter.javaClass.getDeclaredMethod("h").apply { isAccessible = true }.invoke(adapter)
                    (adapter as? BaseAdapter)?.notifyDataSetChanged()
                }
                for ((adapter, original) in groupLists.entries.toList()) runCatching {
                    val filtered = filterMembers(original)
                    groupRefreshing = true
                    try { groupListMethod?.invoke(adapter, filtered) }
                    finally { groupRefreshing = false }
                    (adapter as? BaseAdapter)?.notifyDataSetChanged()
                }
            }
            rows.entries.map { it.key to it.value }.forEach { (view, row) ->
                runCatching { if (rows[view] === row) render(view, row) }
            }
        }
    }

    private fun installClassic(name: String) {
        val type = loader.loadClass(name)
        check(ListAdapter::class.java.isAssignableFrom(type))
        val method = type.getDeclaredMethod("getView", Integer.TYPE, View::class.java, ViewGroup::class.java)
        check(method.returnType == View::class.java)
        api.hook(method).setId("blackearstud.close_friends.list.$name").intercept { chain ->
            if (Looper.myLooper() !== Looper.getMainLooper()) return@intercept chain.proceed()
            chain.thisObject?.let { adapters[it] = true }
            // Restore before WeChat binds the next item, even for an unknown row or a disabled option.
            runCatching { forget(chain.args[1] as? View) }
            val output = chain.proceed()
            if (output is View) runCatching {
                forget(output)
                val parent = chain.args[2] as? ViewGroup ?: return@runCatching
                val screen = activity(parent.context) ?: return@runCatching
                val page = when (name) {
                    MM + "ui.conversation.t2" -> Page.CHATS
                    MM + "ui.contact.e" -> if (screen.javaClass.name == LAUNCHER) Page.ADDRESS else selector(screen)
                    MM + "ui.contact.s4" -> selector(screen)
                    MM + "plugin.fts.ui.f0" -> when (screen.javaClass.name) {
                        MM + "plugin.fts.ui.FTSMainUI", MM + "plugin.fts.ui.FTSDetailUI" -> Page.MAIN
                        MM + "plugin.fts.ui.FTSChattingConvUI", MM + "ui.chatting.search.multi.FTSChattingConvMultiTabUI",
                        MM + "plugin.fts.ui.FTSConvTalkerMessageUI", MM + "plugin.fts.ui.FTSTalkerMessageUI" -> Page.SINGLE
                        MM + "plugin.fts.ui.FTSConvMessageUI" -> Page.MAIN
                        else -> null
                    }
                    abi(MM + "chatroom.ui.u3", MM + "chatroom.ui.w3") -> Page.GROUP
                    else -> if (screen.javaClass.name == MM + "plugin.clean.ui.fileindexui.CleanChattingNewUI") Page.STORAGE else null
                } ?: return@runCatching
                val adapter = chain.thisObject as? ListAdapter ?: return@runCatching
                val position = chain.args[0] as? Int ?: return@runCatching
                if (position !in 0 until adapter.count) return@runCatching
                val item = adapter.getItem(position) ?: return@runCatching
                val id = when (page) {
                    Page.CHATS -> conversation(item)
                    Page.ADDRESS -> contact(item)
                    Page.SELECT, Page.TAG, Page.SHARE -> selected(item)
                    Page.STORAGE -> if (item.javaClass.name == abi("i22.c", "a52.c")) item.string("a") else null
                    Page.MAIN -> search(item)
                    Page.SINGLE -> if (item.hasBase(abi("ca3.p0", "wd3.r0")))
                        screen.intent?.getStringExtra("detail_username") ?: search(item) else null
                    Page.GROUP -> contact(item)
                    else -> null
                }
                bind(output, page, id, classic = true)
            }
            output
        }
    }

    /** Only mark menu entries emitted by the recent-forward builder. Never filter a backing
     * array: the click handler looks its recipient up by the original list index. */
    private fun installRecent() {
        val builder = loader.loadClass(abi(MM + "pluginsdk.forward.m", "fg5.m"))
        val menuClass = loader.loadClass(abi("ak5.h4", "wo5.l4"))
        val recentClass = loader.loadClass(abi("ak5.w5", "wo5.a6"))
        val source = loader.loadClass(MM + "ui.transmit.recent.ForwardConversationInfo")
        val adapter = loader.loadClass(abi(MM + "ui.widget.dialog.l1", "tz5.l1"))
        val holder = loader.loadClass("androidx.recyclerview.widget.k3")
        val root = holder.getDeclaredField("itemView").apply { check(type == View::class.java); isAccessible = true }
        val build = builder.getDeclaredMethod(abi("Sj", "lk"), menuClass, java.lang.Boolean.TYPE)
        val draw = adapter.getDeclaredMethod("onBindViewHolder", holder, Integer.TYPE)
        check(build.returnType == Void.TYPE && draw.returnType == Void.TYPE)
        val marked = WeakHashMap<Any, Pair<WeakReference<Any>, String>>()
        api.hook(build).setId("blackearstud.close_friends.list.recent.build").intercept { chain ->
            val result = chain.proceed()
            if (Looper.myLooper() === Looper.getMainLooper()) runCatching {
                val menu = chain.args[0] as? Menu ?: return@runCatching
                val users = (chain.thisObject?.field("d") as? List<*>)?.mapNotNull {
                    if (it != null && it.javaClass == source) it.string("d") else null
                }?.toSet() ?: return@runCatching
                for (index in 0 until menu.size()) {
                    val entry = menu.getItem(index) ?: continue
                    if (entry.javaClass != recentClass) continue
                    val user = entry.string("A") ?: continue
                    if (user in users) marked[entry] = WeakReference<Any>(entry) to user
                }
            }
            result
        }
        api.hook(draw).setId("blackearstud.close_friends.list.recent.bind").intercept { chain ->
            if (Looper.myLooper() !== Looper.getMainLooper()) return@intercept chain.proceed()
            chain.thisObject?.let { adapters[it] = true }
            val view = runCatching { root.get(chain.args[0]) as? View }.getOrNull() ?: return@intercept chain.proceed()
            runCatching { forget(view) }
            val result = chain.proceed()
            if (marked.isNotEmpty()) runCatching {
                val menu = chain.thisObject?.field("g") as? Menu ?: return@runCatching
                val index = chain.args[1] as Int
                if (index !in 0 until menu.size()) return@runCatching
                val entry = menu.getItem(index) ?: return@runCatching
                val (original, user) = marked[entry] ?: return@runCatching
                if (original.get() === entry && entry.string("A") == user) bind(view, Page.RECENT, user)
            }
            result
        }
    }

    private fun installRecycler() {
        val adapter = loader.loadClass(WX_ADAPTER)
        val holder = loader.loadClass(abi("qw5.s0", "p16.s0"))
        val root = loader.loadClass("androidx.recyclerview.widget.k3").getDeclaredField("itemView")
            .apply { check(type == View::class.java); isAccessible = true }
        val model = holder.getDeclaredField("i").apply { check(type == Any::class.java); isAccessible = true }
        val data = adapter.getDeclaredField("data").apply { check(type == ArrayList::class.java); isAccessible = true }
        for (payload in listOf(false, true)) runCatching {
            val method = if (payload) adapter.getDeclaredMethod(abi("D0", "F0"), holder, Integer.TYPE, List::class.java)
                else adapter.getDeclaredMethod(abi("C0", "E0"), holder, Integer.TYPE)
            check(method.returnType == Void.TYPE)
            api.hook(method).setId("blackearstud.close_friends.list.recycler.${method.name}").intercept { chain ->
                if (Looper.myLooper() !== Looper.getMainLooper()) return@intercept chain.proceed()
                chain.thisObject?.let { adapters[it] = true }
                val h = chain.args[0]
                val view = runCatching { root.get(h) as? View }.getOrNull() ?: return@intercept chain.proceed()
                runCatching { forget(view) }
                val result = chain.proceed()
                runCatching {
                    val item = model.get(h) ?: return@runCatching
                    val page = recyclerPage(view, item.javaClass.name) ?: return@runCatching
                    // Guard against a stale holder after an ignored payload or a header/footer bind.
                    val owner = chain.thisObject ?: return@runCatching
                    // WxRecyclerAdapter E0/F0 receive the data index, not the adapter index
                    // including headers. Subtracting headers rejects every real row.
                    val index = chain.args[1] as Int
                    if ((data.get(owner) as? List<*>)?.getOrNull(index) !== item) return@runCatching
                    var postId: Long? = null
                    val id = when (page) {
                        Page.CHATS -> conversation(item.field("d"))
                        Page.ADDRESS -> contact(item.field("d"))
                        Page.RECENT -> {
                            val info = item.field("d") ?: return@runCatching
                            if (info.javaClass.name != MM + "ui.contact.z8") return@runCatching
                            info.string("a")
                        }
                        // Mvvm SelectContactItem constructor: id, type, username, title, extension, ...
                        Page.SELECT, Page.TAG, Page.SHARE -> item.string("f")
                        Page.STATUS -> {
                            val info = item.field("d") ?: return@runCatching
                            if (info.javaClass.name != abi("vr4.k", "ew4.k")) return@runCatching
                            info.javaClass.getDeclaredMethod("o").invoke(info) as? String
                        }
                        Page.FEED -> {
                            val post = item.field("d") ?: return@runCatching
                            if (post.javaClass.name != abi("cl4.p", "jp4.p") ||
                                post.javaClass.getDeclaredMethod("isAd").invoke(post) != false) return@runCatching
                            postId = (post.field("field_snsId") as? Long)?.takeIf { it != 0L }
                            post.string("field_userName")
                        }
                        else -> null
                    }
                    bind(view, page, id, postId = postId)
                }
                result
            }
        }
    }

    /** Chat-info member avatar row: ContactListExpandPreference's BaseAdapter. */
    private fun installGroupMembers() {
        val type = loader.loadClass(abi("gc5.w1", "ch5.w1"))
        val method = type.getDeclaredMethod("h")
        check(method.returnType == Void.TYPE)
        api.hook(method).setId("blackearstud.close_friends.group.members").intercept { chain ->
            if (Looper.myLooper() !== Looper.getMainLooper()) return@intercept chain.proceed()
            val adapter = chain.thisObject ?: return@intercept chain.proceed()
            groupMembers[adapter] = true
            val original = adapter.field("f") as? List<*>
            if (original != null) {
                val filtered = filterMembers(original)
                if (filtered !== original) {
                    setField(adapter, "f", filtered)
                    try {
                        return@intercept chain.proceed()
                    } finally {
                        setField(adapter, "f", original)
                    }
                }
            }
            chain.proceed()
        }
    }

    /** "See all group members" grid: SeeRoomMemberUI's member BaseAdapter. */
    private fun installGroupList() {
        val type = loader.loadClass(abi(MM + "chatroom.ui.bd", MM + "chatroom.ui.yd"))
        val method = type.getDeclaredMethod("d", List::class.java)
        check(method.returnType == Void.TYPE)
        groupListMethod = method
        api.hook(method).setId("blackearstud.close_friends.group.list").intercept { chain ->
            if (Looper.myLooper() !== Looper.getMainLooper()) return@intercept chain.proceed()
            val adapter = chain.thisObject ?: return@intercept chain.proceed()
            val original = chain.args.getOrNull(0) as? List<*> ?: return@intercept chain.proceed()
            if (!groupRefreshing) groupLists[adapter] = ArrayList(original)
            val filtered = filterMembers(original)
            if (filtered !== original) chain.proceed(chain.args.toTypedArray().also { it[0] = filtered })
            else chain.proceed()
        }
    }

    private fun recyclerPage(view: View, name: String): Page? = when (name) {
        abi("cp5.a0", "zt5.a0") -> Page.CHATS
        abi("vo5.g", "st5.g") -> Page.ADDRESS
        abi("as5.j", "ww5.j") -> activity(view.context)?.let(::selector)
        MM + "ui.contact.y8" -> Page.RECENT
        abi("rr4.d", "aw4.d") -> if (activity(view.context)?.javaClass?.name ==
            MM + "plugin.textstatus.ui.TextStatusOtherTopicFriendsActivity") Page.STATUS else null
        abi("el4.b", "lp4.b") -> if (activity(view.context)?.javaClass?.name ==
            MM + "plugin.sns.ui.improve.ImproveSnsTimelineUI") Page.FEED else null
        else -> null
    }

    private fun activity(context: Context): Activity? {
        var current = context
        repeat(10) {
            (current as? Activity)?.let { return it }
            current = (current as? ContextWrapper)?.baseContext ?: return null
        }
        return null
    }

    private fun selector(screen: Activity): Page? {
        val name = screen.javaClass.name
        if (name == MM + "ui.transmit.SelectConversationUI") return Page.SHARE
        if (name == MM + "ui.contact.SelectLabelContactUI") return Page.TAG
        val intent = screen.intent ?: return Page.SELECT
        if (intent.hasExtra("label_id") || !intent.getStringExtra("INTENT_KEY_SEARCH_LABEL_USERNAME_LIST").isNullOrBlank() ||
            (intent.getIntExtra("scene", -1) == 7 && !intent.getStringExtra("label_name").isNullOrBlank())) return Page.TAG
        return Page.SELECT
    }

    private fun selected(item: Any): String? {
        contact(item)?.let { return it }
        if (!item.hasBase(MM + "ui.contact.item.a")) return null
        // item.a.f(contact) copies field_username into item.d.s, not the display name.
        val direct = item.string("s")?.takeIf { it.isNotBlank() }
        val nested = contact(item.field("B"))
        return if (nested != null && direct != null && nested != direct) null else nested ?: direct
    }

    private fun contact(item: Any?): String? {
        item ?: return null
        return when (item.javaClass.name) {
            MM + "storage.g", MM + abi("storage.z3", "storage.a4") -> item.string("field_username")
            else -> null
        }
    }

    private fun conversation(item: Any?): String? = if (item != null && item.javaClass.name == MM + abi("storage.l4", "storage.m4"))
        item.string("field_username") else null

    private fun search(item: Any): String? {
        if (item.hasBase(abi("ca3.f", "wd3.f"))) contact(item.field("r"))?.let { return it }
        else if (!item.hasBase(abi("ca3.p0", "wd3.r0"))) return null
        val hit = item.field("q") ?: return null
        return if (hit.javaClass.name == abi("l93.y", "ed3.y")) hit.string("e") else null
    }

    private fun filterMembers(list: List<*>): List<*> {
        val ids = policy.ids()
        if (ids.isEmpty()) return list
        var changed = false
        val visible = ArrayList<Any?>(list.size)
        for (member in list) {
            if (memberUser(member)?.let { it in ids } == true) changed = true
            else visible += member
        }
        return if (changed) visible else list
    }

    private fun memberUser(value: Any?): String? = when (value) {
        null -> null
        is String -> value
        else -> contact(value) ?: value.string("field_username")
    }

    private fun Any.hasBase(name: String): Boolean {
        var type: Class<*>? = javaClass
        while (type != null) {
            if (type.name == name) return true
            type = type.superclass
        }
        return false
    }
    private fun Any.string(name: String) = field(name) as? String
    private fun Any.field(name: String): Any? {
        val key = javaClass to name
        if (!members.containsKey(key)) {
            var type: Class<*>? = javaClass
            var member: Field? = null
            while (type != null) {
                try {
                    member = type.getDeclaredField(name).apply { isAccessible = true }
                    break
                } catch (_: NoSuchFieldException) { type = type.superclass }
            }
            members[key] = member
        }
        return members[key]?.get(this)
    }

    private fun setField(target: Any, name: String, value: Any?) {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            try {
                val member = type.getDeclaredField(name).apply { isAccessible = true }
                member.set(target, value)
                return
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
    }

    private fun bind(view: View, page: Page, id: String?, classic: Boolean = false, postId: Long? = null) {
        if (id.isNullOrBlank()) return
        val row = Row(page, id, postId)
        rows[view] = row
        render(view, row, classic)
    }
    private fun forget(view: View?) {
        if (view == null) return
        val old = rows.remove(view) ?: return
        restore(view, old)
    }
    private fun restore(view: View, row: Row) {
        if (!row.masked) return
        val children = row.children
        if (children != null) {
            for ((child, visibility) in children) if (child.visibility == View.GONE) child.visibility = visibility
            row.children = null
            if (row.blockedClick) {
                view.setOnClickListener(null)
                view.isClickable = row.wasClickable
                row.blockedClick = false
            }
            row.masked = false
            view.requestLayout()
            return
        }
        if (view.visibility == View.GONE) view.visibility = row.visibility
        val params = view.layoutParams
        if (params != null && params.width == 0 && row.width != null) {
            params.width = row.width!!
            view.requestLayout()
        }
        if (params != null && params.height == 0 && row.height != null) {
            params.height = row.height!!
            view.requestLayout()
        }
        row.masked = false
    }
    private fun render(view: View, row: Row, classic: Boolean = false) {
        val options = policy.options()
        val own = row.page == Page.FEED && options.snsOwn && row.postId != null &&
            policy.account()?.let { tag -> CloseFriendPosts.isHidden(host, tag, row.postId) && policy.hiding() && policy.account() == tag } == true
        val enabled = when (row.page) {
                Page.CHATS -> options.conversations
                Page.ADDRESS -> options.contacts
                Page.SELECT, Page.RECENT -> options.selectors
                Page.SHARE -> options.share || options.selectors
                Page.TAG -> options.tags
                Page.STATUS -> options.status
                Page.STORAGE -> options.storage
                Page.FEED -> options.sns
                Page.MAIN -> options.mainSearch
                Page.SINGLE -> options.singleSearch
                Page.GROUP -> true
        }
        if (!own && (!enabled || row.user !in policy.ids())) return restore(view, row)
        if (row.masked || view.visibility != View.VISIBLE) return
        // The contacts list puts the alphabet header and the contact in one row view.
        // Hide the contact children but keep the header container so sections do not
        // merge when the first contact of a section is hidden.
        if (view is ViewGroup) {
            val header = headerChild(view)
            if (header != null) {
                val hidden = ArrayList<Pair<View, Int>>()
                for (i in 0 until view.childCount) {
                    if (i == header) continue
                    val child = view.getChildAt(i)
                    if (child.visibility != View.GONE) {
                        hidden += child to child.visibility
                        child.visibility = View.GONE
                    }
                }
                if (hidden.isNotEmpty()) {
                    row.children = hidden
                    if (!view.hasOnClickListeners()) {
                        row.wasClickable = view.isClickable
                        row.blockedClick = true
                        view.isClickable = true
                        view.setOnClickListener { }
                    }
                    row.masked = true
                    view.requestLayout()
                    return
                }
            }
        }
        val params = view.layoutParams ?: if (classic) {
            AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .also { view.layoutParams = it }
        } else null
        row.height = params?.height
        row.width = if (row.page == Page.RECENT) params?.width else null
        row.visibility = view.visibility
        row.masked = true
        view.visibility = View.GONE
        if (params != null && row.width != null) params.width = 0
        if (params != null && params.height != 0) {
            params.height = 0
            view.requestLayout()
        }
    }

    private fun headerChild(view: ViewGroup): Int? {
        for (i in 0 until view.childCount) if (containsCategoryTip(view.getChildAt(i))) return i
        if (view.childCount < 2) return null
        val contact = (0 until view.childCount).firstOrNull { containsImageView(view.getChildAt(it)) } ?: return null
        return (0 until view.childCount).firstOrNull { it != contact }
    }
    private fun containsCategoryTip(view: View): Boolean {
        if (view.javaClass.name == MM + "ui.contact.CategoryTipView") return true
        if (view is ViewGroup) for (i in 0 until view.childCount) if (containsCategoryTip(view.getChildAt(i))) return true
        return false
    }
    private fun containsImageView(view: View): Boolean {
        if (view is ImageView) return true
        if (view is ViewGroup) for (i in 0 until view.childCount) if (containsImageView(view.getChildAt(i))) return true
        return false
    }

    private companion object {
        const val MM = "com.tencent.mm."
        const val LAUNCHER = MM + "ui.LauncherUI"
        const val WX_ADAPTER = MM + "view.recyclerview.WxRecyclerAdapter"
    }
}
