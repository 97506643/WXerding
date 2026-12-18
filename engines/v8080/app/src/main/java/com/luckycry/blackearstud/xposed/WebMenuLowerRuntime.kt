package com.luckycry.blackearstud.xposed

import android.content.Context
import android.os.Looper
import android.view.MenuItem
import com.luckycry.blackearstud.core.WebMenuLowerOrder
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/**
 * Pinned WebView lower-row copy-first display mapping. It never mutates native menus or callbacks.
 * The only target is the built-in N-row item (id=6, group=0) created as string/la_ by h6.
 */
internal class WebMenuLowerRuntime(
    private val api: XposedInterface,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Row(val item: WeakReference<Any>, val id: Int, val group: Int)
    private data class Layout(
        val nativeMenu: WeakReference<Any>,
        val nativeRows: List<Row>,
        val extraMenu: WeakReference<Any>,
        val extraRows: List<Row>,
        val nativeCount: Int,
        val adapterCount: Int,
        val copyGroup: Int,
        val promoted: Int
    )

    private data class Entry(
        val owner: WeakReference<Any>,
        val helper: WeakReference<Any>,
        val creator: WeakReference<Any>,
        val callback: WeakReference<Any>,
        val adapter: WeakReference<Any>,
        val clickListener: WeakReference<Any>,
        val copyItem: WeakReference<Any>,
        val layout: Layout,
        var invalidated: Boolean = false
    )

    private data class Route(
        val registered: Boolean,
        val valid: Boolean,
        val original: Int? = null,
        val nativeCount: Int = 0,
        val tail: Boolean = false
    )

    private val entries = WeakHashMap<Any, Entry>()
    private val warnings = HashSet<String>()
    private var installed = false

    @Synchronized
    fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val webViewType = loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.WebViewUI")
            val helperType = loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.e6")
            val helperBaseType = loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.a")
            val creatorType = loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.h6")
            val callbackType = loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.m7")
            val sheetType = loader.loadClass("com.tencent.mm.ui.widget.dialog.k0")
            val menuType = loader.loadClass("ak5.h4")
            val itemType = loader.loadClass("ak5.i4")
            val menuCreatorInterface = loader.loadClass("ak5.p4")
            val callbackInterface = loader.loadClass("ak5.u4")
            val adapterType = loader.loadClass("com.tencent.mm.ui.widget.dialog.l1")
            val holderType = loader.loadClass("androidx.recyclerview.widget.k3")
            val clickType = loader.loadClass("com.tencent.mm.ui.widget.dialog.w0")
            val recyclerType = loader.loadClass("androidx.recyclerview.widget.RecyclerView")

            fun field(type: Class<*>, name: String, expected: Class<*>) = type.getDeclaredField(name).apply {
                check(this.type == expected && !Modifier.isStatic(modifiers))
                isAccessible = true
            }

            val webViewHelper = field(webViewType, "B2", helperType)
            val helperOwner = field(helperBaseType, "a", WeakReference::class.java)
            val helperSheet = field(helperType, "J", sheetType)
            val sheetContext = field(sheetType, "m", Context::class.java)
            val sheetNativeMenu = field(sheetType, "N", menuType)
            val sheetExtraMenu = field(sheetType, "M", menuType)
            val sheetCreator = field(sheetType, "o", menuCreatorInterface)
            val sheetCallback = field(sheetType, "v", callbackInterface)
            val sheetAdapter = field(sheetType, "H1", adapterType)
            val sheetRecycler = field(sheetType, "S1", recyclerType)
            val creatorHelper = field(creatorType, "n", helperType)
            val callbackHelper = field(callbackType, "e", helperType)
            val adapterSheet = field(adapterType, "h", sheetType)
            val adapterMenu = field(adapterType, "g", menuType)
            val adapterLowerRow = field(adapterType, "d", Boolean::class.javaPrimitiveType!!)
            val adapterClick = field(adapterType, "e", android.widget.AdapterView.OnItemClickListener::class.java)
            val adapterLongClick = field(adapterType, "f", android.widget.AdapterView.OnItemLongClickListener::class.java)
            val clickSheet = field(clickType, "d", sheetType)
            val recyclerAdapter = recyclerType.getDeclaredMethod("getAdapter")
            val menuRows = field(menuType, "d", List::class.java)
            val notifyChanged = loader.loadClass("androidx.recyclerview.widget.f2").getDeclaredMethod("notifyDataSetChanged")
            val adapterItemCount = adapterType.getDeclaredMethod("getItemCount").apply {
                check(returnType == Int::class.javaPrimitiveType && parameterCount == 0)
            }
            fun rows(menu: Any, expectedMenuType: Class<*>): List<*>? {
                if (menu.javaClass != expectedMenuType) return null
                return menuRows.get(menu) as? List<*>
            }

            fun isCopyIdentity(value: Any?): Boolean {
                return value != null && value.javaClass == itemType && value is MenuItem &&
                    value.itemId == COPY_ITEM_ID && value.groupId == COPY_GROUP_ID
            }

            fun isCopyId(value: Any?): Boolean {
                return value is MenuItem && value.itemId == COPY_ITEM_ID
            }

            fun weakRows(values: List<*>): List<Row>? {
                if (values.any { it !is MenuItem || it.javaClass != itemType }) return null
                return values.map { value ->
                    val item = value as MenuItem
                    Row(WeakReference(item), item.itemId, item.groupId)
                }
            }

            fun sameRows(snapshot: List<Row>, current: List<*>): Boolean =
                snapshot.size == current.size && current.indices.all {
                    val item = current[it] as? MenuItem
                    item != null && snapshot[it].item.get() === item &&
                        snapshot[it].id == item.itemId && snapshot[it].group == item.groupId
                }

            fun currentOwner(sheet: Any, entry: Entry): Any? {
                if (sheet.javaClass != sheetType) return null
                val owner = entry.owner.get() ?: return null
                val helper = entry.helper.get() ?: return null
                if (!webViewType.isInstance(owner) || helper.javaClass != helperType) return null
                val helperOwnerRef = helperOwner.get(helper) as? WeakReference<*> ?: return null
                if (helperOwnerRef.get() !== owner || webViewHelper.get(owner) !== helper ||
                    helperSheet.get(helper) !== sheet || sheetContext.get(sheet) !== owner) return null

                val creator = sheetCreator.get(sheet) ?: return null
                if (creator !== entry.creator.get() || creator.javaClass != creatorType || creatorHelper.get(creator) !== helper) return null
                val callback = sheetCallback.get(sheet) ?: return null
                if (callback !== entry.callback.get() || callback.javaClass != callbackType || callbackHelper.get(callback) !== helper) return null
                return helper
            }

            fun currentLayout(sheet: Any, entry: Entry, adapterOverride: Any? = null): Layout? {
                if (entry.invalidated) return null
                val layout = entry.layout
                if (currentOwner(sheet, entry) == null) return null
                val nativeMenu = sheetNativeMenu.get(sheet) ?: return null
                val extraMenu = sheetExtraMenu.get(sheet) ?: return null
                if (layout.nativeMenu.get() !== nativeMenu || layout.extraMenu.get() !== extraMenu) return null
                val native = rows(nativeMenu, menuType) ?: return null
                val extra = rows(extraMenu, menuType) ?: return null
                if (!sameRows(layout.nativeRows, native) || !sameRows(layout.extraRows, extra)) return null

                val adapter = sheetAdapter.get(sheet) ?: return null
                if (adapter !== entry.adapter.get() || adapter.javaClass != adapterType ||
                    adapterSheet.get(adapter) !== sheet || adapterMenu.get(adapter) !== nativeMenu ||
                    adapterLowerRow.getBoolean(adapter).not()) return null
                if (adapterOverride != null && adapterOverride !== adapter) return null
                val recycler = sheetRecycler.get(sheet) ?: return null
                if (recycler.javaClass != recyclerType || recyclerAdapter.invoke(recycler) !== adapter) return null
                val click = adapterClick.get(adapter) ?: return null
                if (click !== entry.clickListener.get() || click.javaClass != clickType || clickSheet.get(click) !== sheet) return null
                // The pinned H1/N lower row has a click listener only; no lower long-click route exists.
                if (adapterLongClick.get(adapter) != null) return null

                val copy = entry.copyItem.get() ?: return null
                if (!isCopyIdentity(copy) || (copy as MenuItem).groupId != layout.copyGroup ||
                    native.count { isCopyId(it) } != 1 || native.count { it === copy } != 1 ||
                    extra.any { isCopyId(it) }) return null
                val count = adapterItemCount.invoke(adapter) as? Int ?: return null
                if (count != layout.adapterCount) return null
                return layout
            }

            fun route(sheet: Any, display: Int, adapterOverride: Any? = null): Route {
                val entry = synchronized(entries) { entries[sheet] } ?: return Route(registered = false, valid = false)
                val layout = entry.layout
                if (adapterOverride != null && adapterOverride !== entry.adapter.get()) return Route(false, false)
                // N is the only callback-owned action list. H1 may also draw the unchanged M tail;
                // w0 indexes N only, so that tail must never be included in the permutation.
                if (display < 0 || display >= layout.adapterCount) return Route(true, false, nativeCount = layout.nativeCount)
                val current = currentLayout(sheet, entry, adapterOverride) ?: run {
                    // Do not revive a changed presentation even if a list is later restored.
                    entry.invalidated = true
                    return Route(true, false, nativeCount = layout.nativeCount)
                }
                if (display >= current.nativeCount) return Route(true, true, nativeCount = current.nativeCount, tail = true)
                val mapped = WebMenuLowerOrder.nativePosition(display, current.nativeCount, current.promoted)
                if (mapped !in 0 until current.nativeCount) return Route(true, false, nativeCount = current.nativeCount)
                return Route(true, true, original = mapped, nativeCount = current.nativeCount)
            }

            val build = sheetType.getDeclaredMethod("w").apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }
            val type = adapterType.getDeclaredMethod("getItemViewType", Int::class.javaPrimitiveType).apply {
                check(returnType == Int::class.javaPrimitiveType && !Modifier.isStatic(modifiers))
            }
            val bind = adapterType.getDeclaredMethod("onBindViewHolder", holderType, Int::class.javaPrimitiveType).apply {
                check(returnType == Void.TYPE && !Modifier.isStatic(modifiers))
            }
            val click = clickType.getDeclaredMethod(
                "onItemClick", android.widget.AdapterView::class.java, android.view.View::class.java,
                Int::class.javaPrimitiveType, Long::class.javaPrimitiveType
            ).apply { check(returnType == Void.TYPE && !Modifier.isStatic(modifiers)) }

            handles += api.hook(type).setId("blackearstud.web_menu_lower.type").intercept { chain ->
                var mapped: Int? = null
                if (mainThread() && chain.thisObject?.javaClass == adapterType) safe("type") {
                    val adapter = chain.thisObject!!
                    val sheet = adapterSheet.get(adapter) ?: return@safe
                    val display = chain.args.getOrNull(0) as? Int ?: return@safe
                    val result = route(sheet, display, adapter)
                    if (result.registered && result.valid && !result.tail) mapped = result.original
                }
                val native = mapped
                if (native == null || native == chain.args.getOrNull(0)) chain.proceed()
                else chain.proceed(chain.args.toTypedArray().also { it[0] = native })
            }

            handles += api.hook(bind).setId("blackearstud.web_menu_lower.bind").intercept { chain ->
                var mapped: Int? = null
                if (mainThread() && chain.thisObject?.javaClass == adapterType) safe("bind") {
                    val adapter = chain.thisObject!!
                    val sheet = adapterSheet.get(adapter) ?: return@safe
                    val display = chain.args.getOrNull(1) as? Int ?: return@safe
                    val result = route(sheet, display, adapter)
                    if (result.registered && result.valid && !result.tail) mapped = result.original
                }
                val native = mapped
                if (native == null || native == chain.args.getOrNull(1)) chain.proceed()
                else chain.proceed(chain.args.toTypedArray().also { it[1] = native })
            }

            handles += api.hook(click).setId("blackearstud.web_menu_lower.click").intercept { chain ->
                var sealed = false
                var routed: Route? = null
                if (chain.thisObject?.javaClass == clickType) safe("click") {
                    val listener = chain.thisObject!!
                    val sheet = clickSheet.get(listener) ?: return@safe
                    val entry = synchronized(entries) { entries[sheet] }
                    sealed = entry != null
                    if (!mainThread()) return@safe
                    val display = chain.args.getOrNull(2) as? Int ?: return@safe
                    if (entry != null && listener !== entry.clickListener.get()) return@safe
                    routed = route(sheet, display)
                }
                val result = routed
                if (sealed && (result == null || !result.registered || !result.valid)) {
                    // Once shown, a changed menu/owner/index must not invoke a different native action.
                    null
                } else if (result?.registered == true && result.valid && !result.tail && result.original != null) {
                    val native = result.original
                    if (native == chain.args.getOrNull(2) && native.toLong() == chain.args.getOrNull(3)) chain.proceed()
                    else chain.proceed(chain.args.toTypedArray().also { it[2] = native; it[3] = native.toLong() })
                } else {
                    // Unmapped/non-WebView rows retain their native behavior; M tail is a no-op in w0.
                    chain.proceed()
                }
            }

            // Register only after native sheet construction/population and adapter attachment complete.
            handles += api.hook(build).setId("blackearstud.web_menu_lower.register").intercept { chain ->
                val result = chain.proceed()
                if (mainThread() && chain.thisObject?.javaClass == sheetType) safe("register") {
                    val sheet = chain.thisObject ?: return@safe
                    // A sheet is promoted at most once. Native list/callback rebuilds invalidate
                    // the old presentation permanently instead of making an old tap mean a new row.
                    val previous = synchronized(entries) { entries[sheet] }
                    if (previous != null) {
                        if (currentLayout(sheet, previous) == null) previous.invalidated = true
                        return@safe
                    }
                    val owner = sheetContext.get(sheet) ?: return@safe
                    if (!webViewType.isInstance(owner)) return@safe
                    val helper = webViewHelper.get(owner) ?: return@safe
                    val helperOwnerRef = helperOwner.get(helper) as? WeakReference<*> ?: return@safe
                    if (helper.javaClass != helperType || helperOwnerRef.get() !== owner || helperSheet.get(helper) !== sheet) return@safe
                    val creator = sheetCreator.get(sheet) ?: return@safe
                    if (creator.javaClass != creatorType || creatorHelper.get(creator) !== helper) return@safe
                    val callback = sheetCallback.get(sheet) ?: return@safe
                    if (callback.javaClass != callbackType || callbackHelper.get(callback) !== helper) return@safe

                    val nativeMenu = sheetNativeMenu.get(sheet) ?: return@safe
                    val extraMenu = sheetExtraMenu.get(sheet) ?: return@safe
                    val native = rows(nativeMenu, menuType) ?: return@safe
                    val extra = rows(extraMenu, menuType) ?: return@safe
                    if (native.isEmpty() || native.size !in 1..WebMenuLowerOrder.MAX_ITEMS ||
                        extra.size > WebMenuLowerOrder.MAX_ITEMS || native.size + extra.size > WebMenuLowerOrder.MAX_ITEMS) return@safe
                    val candidates = native.filter { isCopyId(it) }
                    if (candidates.size != 1 || !isCopyIdentity(candidates.single()) || extra.any { isCopyId(it) }) return@safe
                    val nativeSnapshot = weakRows(native) ?: return@safe
                    val extraSnapshot = weakRows(extra) ?: return@safe

                    val adapter = sheetAdapter.get(sheet) ?: return@safe
                    if (adapter.javaClass != adapterType || adapterSheet.get(adapter) !== sheet ||
                        adapterMenu.get(adapter) !== nativeMenu || !adapterLowerRow.getBoolean(adapter)) return@safe
                    val clickListener = adapterClick.get(adapter) ?: return@safe
                    if (clickListener.javaClass != clickType || clickSheet.get(clickListener) !== sheet ||
                        adapterLongClick.get(adapter) != null) return@safe
                    val recycler = sheetRecycler.get(sheet) ?: return@safe
                    if (recycler.javaClass != recyclerType || recyclerAdapter.invoke(recycler) !== adapter) return@safe
                    val count = adapterItemCount.invoke(adapter) as? Int ?: return@safe
                    if (count !in native.size..(native.size + extra.size + 1) ||
                        count !in 1..WebMenuLowerOrder.MAX_ITEMS) return@safe

                    val layout = Layout(
                        WeakReference(nativeMenu), nativeSnapshot, WeakReference(extraMenu), extraSnapshot,
                        native.size, count, candidates.single().let { (it as MenuItem).groupId },
                        native.indexOfFirst { it === candidates.single() }
                    )
                    if (layout.promoted !in 0 until layout.nativeCount) return@safe
                    val entry = Entry(
                        WeakReference(owner), WeakReference(helper), WeakReference(creator), WeakReference(callback),
                        WeakReference(adapter), WeakReference(clickListener), WeakReference(candidates.single()), layout
                    )
                    if (currentLayout(sheet, entry, adapter) == null) return@safe
                    if (synchronized(entries) { entries.size >= MAX_ENTRIES }) return@safe
                    synchronized(entries) { entries[sheet] = entry }
                    try {
                        notifyChanged.invoke(adapter)
                    } catch (error: Throwable) {
                        // Notification may have partly delivered; never native-fallback a sealed tap.
                        entry.invalidated = true
                        throw error
                    }
                }
                result
            }
            installed = true
        } catch (error: Throwable) {
            for (handle in handles.asReversed()) runCatching { handle.unhook() }
            synchronized(entries) { entries.clear() }
            throw error
        }
    }

    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()

    private inline fun safe(stage: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            if (warnings.add(stage)) runCatching {
                report("web_menu_lower.$stage", IllegalStateException(error.javaClass.name))
            }
        }
    }

    private companion object {
        const val COPY_ITEM_ID = 6
        const val COPY_GROUP_ID = 0
        const val MAX_ENTRIES = 16
    }
}
