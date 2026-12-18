package com.luckycry.blackearstud.xposed

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ResolveInfo
import android.os.Looper
import android.view.MenuItem
import com.luckycry.blackearstud.config.WebMenuOptions
import com.luckycry.blackearstud.core.WebMenuOrder
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Pinned WebView horizontal row only; never moves native L/M data across click partitions. */
internal class WebMenuRuntime(
    private val api: XposedInterface,
    private val report: (String, Throwable?) -> Unit
) {
    private data class Layout(val base: WeakReference<Any>, val baseRows: List<WeakReference<Any>>,
        val extraRows: List<WeakReference<Any>>, val promoted: Int)
    private data class Entry(val owner: WeakReference<Any>, val extra: WeakReference<Any>,
        val item: WeakReference<Any>, val callback: WeakReference<Any>, var layout: Layout? = null)
    private val entries = WeakHashMap<Any, Entry>()
    private val warnings = HashSet<String>()
    private var installed = false

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val ownerType = loader.loadClass("com.tencent.mm.pluginsdk.ui.otherway.v")
            val modelType = loader.loadClass("com.tencent.mm.pluginsdk.ui.otherway.w")
            val appType = loader.loadClass("com.tencent.mm.pluginsdk.ui.otherway.x")
            val sheetType = loader.loadClass("com.tencent.mm.ui.widget.dialog.k0")
            val menuType = loader.loadClass("ak5.h4")
            val itemType = loader.loadClass("ak5.i4")
            val callbackType = loader.loadClass("com.tencent.mm.pluginsdk.ui.otherway.g")
            val callbackInterface = loader.loadClass("ak5.u4")
            val adapterType = loader.loadClass("com.tencent.mm.ui.widget.dialog.l1")
            val holderType = loader.loadClass("androidx.recyclerview.widget.k3")
            val clickType = loader.loadClass("com.tencent.mm.ui.widget.dialog.u0")
            val longType = loader.loadClass("com.tencent.mm.ui.widget.dialog.v0")
            val webViewType = loader.loadClass("com.tencent.mm.plugin.webview.ui.tools.WebViewUI")
            fun field(type: Class<*>, name: String, expected: Class<*>) = type.getDeclaredField(name).apply {
                check(this.type == expected && !Modifier.isStatic(modifiers)); isAccessible = true
            }
            val ownerContext = field(ownerType, "a", Context::class.java)
            val ownerSheet = field(ownerType, "g", WeakReference::class.java)
            val models = field(ownerType, "m", HashMap::class.java)
            val app = field(modelType, "d", appType)
            val resolve = field(appType, "d", ResolveInfo::class.java)
            val modelKind = modelType.getDeclaredMethod("h").apply { check(returnType == Int::class.javaPrimitiveType) }
            val baseMenu = field(sheetType, "L", menuType)
            val extraMenu = field(sheetType, "M", menuType)
            val sheetCallback = field(sheetType, "t", callbackInterface)
            val sheetContext = field(sheetType, "m", Context::class.java)
            val callbackOwner = field(callbackType, "d", ownerType)
            val items = field(menuType, "d", List::class.java)
            val sheetAdapter = field(sheetType, "G1", adapterType)
            val recyclerType = loader.loadClass("androidx.recyclerview.widget.RecyclerView")
            val sheetRecycler = field(sheetType, "R1", recyclerType)
            val recyclerAdapter = recyclerType.getDeclaredMethod("getAdapter")
            val notifyChanged = loader.loadClass("androidx.recyclerview.widget.f2").getDeclaredMethod("notifyDataSetChanged")
            val adapterSheet = field(adapterType, "h", sheetType)
            val adapterMenu = field(adapterType, "g", menuType)
            val clickSheet = field(clickType, "d", sheetType)
            val longSheet = field(longType, "d", sheetType)

            fun activity(context: Any?): Any? {
                var current = context
                repeat(6) {
                    if (webViewType.isInstance(current)) return current
                    current = (current as? ContextWrapper)?.baseContext ?: return null
                }
                return null
            }
            fun ownerIsCurrent(sheet: Any, entry: Entry): Any? {
                if (sheet.javaClass != sheetType) return null
                val owner = entry.owner.get() ?: return null
                val context = activity(ownerContext.get(owner)) ?: return null
                if (activity(sheetContext.get(sheet)) !== context ||
                    (ownerSheet.get(owner) as? WeakReference<*>)?.get() !== sheet ||
                    extraMenu.get(sheet) !== entry.extra.get()) return null
                val callback = sheetCallback.get(sheet) ?: return null
                if (callback !== entry.callback.get() || callback.javaClass != callbackType || callbackOwner.get(callback) !== owner) return null
                return owner
            }
            fun isJd(owner: Any, item: Any): Boolean {
                if (item.javaClass != itemType || item !is MenuItem || item.groupId != 111) return false
                val model = (models.get(owner) as? Map<*, *>)?.get(item.itemId) ?: return false
                if (model.javaClass != modelType || modelKind.invoke(model) != 2) return false
                val nativeApp = app.get(model) ?: return false
                if (nativeApp.javaClass != appType) return false
                val info = resolve.get(nativeApp) as? ResolveInfo ?: return false
                return info.activityInfo?.packageName == WebMenuOptions.JD_PACKAGE
            }
            fun position(sheet: Any, display: Int, adapter: Any? = null): Int? {
                val entry = entries[sheet] ?: return null
                if (display < 0) return null
                val owner = ownerIsCurrent(sheet, entry) ?: return null
                val base = baseMenu.get(sheet) ?: return null
                val extra = extraMenu.get(sheet) ?: return null
                if (base.javaClass != menuType || extra.javaClass != menuType) return null
                val horizontalAdapter = sheetAdapter.get(sheet) ?: return null
                val recycler = sheetRecycler.get(sheet) ?: return null
                if (horizontalAdapter.javaClass != adapterType || recyclerAdapter.invoke(recycler) !== horizontalAdapter ||
                    adapterMenu.get(horizontalAdapter) !== base || adapterSheet.get(horizontalAdapter) !== sheet) return null
                if (adapter != null && adapter !== horizontalAdapter) return null
                val left = items.get(base) as? List<*> ?: return null
                val right = items.get(extra) as? List<*> ?: return null
                val total = left.size + right.size
                if (total !in 1..WebMenuOrder.MAX_ITEMS || left.isEmpty() || right.isEmpty()) return null
                val item = entry.item.get() ?: return null
                if (!isJd(owner, item) || right.count { it === item } != 1) return null
                var layout = entry.layout
                if (layout == null) {
                    if (left.any { it == null } || right.any { it == null }) return null
                    layout = Layout(WeakReference(base), left.map { WeakReference(it!!) }, right.map { WeakReference(it!!) },
                        left.size + right.indexOfFirst { it === item })
                    entry.layout = layout
                }
                if (layout.base.get() !== base || layout.baseRows.size != left.size || layout.extraRows.size != right.size ||
                    left.indices.any { layout.baseRows[it].get() !== left[it] } || right.indices.any { layout.extraRows[it].get() !== right[it] }) return null
                return WebMenuOrder.nativePosition(display, total, layout.promoted)
            }
            val build = ownerType.getDeclaredMethod("f", sheetType).apply { check(returnType == Void.TYPE) }
            val type = adapterType.getDeclaredMethod("getItemViewType", Int::class.javaPrimitiveType).apply { check(returnType == Int::class.javaPrimitiveType) }
            val bind = adapterType.getDeclaredMethod("onBindViewHolder", holderType, Int::class.javaPrimitiveType).apply { check(returnType == Void.TYPE) }
            val click = clickType.getDeclaredMethod("onItemClick", android.widget.AdapterView::class.java, android.view.View::class.java,
                Int::class.javaPrimitiveType, Long::class.javaPrimitiveType).apply { check(returnType == Void.TYPE) }
            val longClick = longType.getDeclaredMethod("onItemLongClick", android.widget.AdapterView::class.java, android.view.View::class.java,
                Int::class.javaPrimitiveType, Long::class.javaPrimitiveType).apply { check(returnType == Boolean::class.javaPrimitiveType) }
            for (method in listOf(build, type, bind, click, longClick)) check(!Modifier.isStatic(method.modifiers))

            for ((id, method, index) in listOf(Triple("type", type, 0), Triple("bind", bind, 1))) {
                handles += api.hook(method).setId("blackearstud.web_menu.$id").intercept { chain ->
                    var mapped: Int? = null
                    if (mainThread() && chain.thisObject?.javaClass == adapterType) safe(id) {
                        val adapter = chain.thisObject!!
                        val sheet = adapterSheet.get(adapter) ?: return@safe
                        val display = chain.args.getOrNull(index) as? Int ?: return@safe
                        mapped = position(sheet, display, adapter)
                    }
                    val native = mapped
                    if (native == null || native == chain.args.getOrNull(index)) chain.proceed()
                    else chain.proceed(chain.args.toTypedArray().also { it[index] = native })
                }
            }
            for ((id, method, receiverType, sheetField) in listOf(
                listOf("click", click, clickType, clickSheet), listOf("long", longClick, longType, longSheet))) {
                val action = method as java.lang.reflect.Method
                handles += api.hook(action).setId("blackearstud.web_menu.$id").intercept { chain ->
                    var mapped: Int? = null
                    var stale = false
                    if (mainThread() && chain.thisObject?.javaClass == receiverType) safe(id as String) {
                        val sheet = (sheetField as java.lang.reflect.Field).get(chain.thisObject) ?: return@safe
                        val display = chain.args.getOrNull(2) as? Int ?: return@safe
                        stale = entries[sheet]?.layout != null
                        mapped = position(sheet, display)
                        // A previously presented permutation must never fall back to
                        // opening a different action if native rebuilt the list mid-use.
                        stale = mapped == null && entries[sheet]?.layout != null
                    }
                    if (stale) { if (id == "long") false else null }
                    else {
                        val native = mapped
                        if (native == null) chain.proceed()
                        else chain.proceed(chain.args.toTypedArray().also { it[2] = native; it[3] = native.toLong() })
                    }
                }
            }
            // Register last: no permutation becomes active before all four routes exist.
            handles += api.hook(build).setId("blackearstud.web_menu.register").intercept { chain ->
                val result = chain.proceed()
                if (mainThread() && ownerType.isInstance(chain.thisObject)) safe("register") {
                    val sheet = chain.args.getOrNull(0) ?: return@safe
                    entries.remove(sheet)
                    if (sheet.javaClass != sheetType) return@safe
                    val owner = chain.thisObject ?: return@safe
                    if (activity(ownerContext.get(owner)) == null) return@safe
                    val menu = extraMenu.get(sheet) ?: return@safe
                    if (menu.javaClass != menuType) return@safe
                    val rows = items.get(menu) as? List<*> ?: return@safe
                    if (rows.size !in 1..WebMenuOrder.MAX_ITEMS) return@safe
                    val candidates = rows.filterNotNull().filter { isJd(owner, it) }
                    if (candidates.size != 1) return@safe
                    val callback = sheetCallback.get(sheet) ?: return@safe
                    val entry = Entry(WeakReference(owner), WeakReference(menu), WeakReference(candidates.single()), WeakReference(callback))
                    if (ownerIsCurrent(sheet, entry) == null) return@safe
                    if (entries.size >= 16) return@safe // Never invalidate a previously displayed permutation.
                    entries[sheet] = entry
                    val adapter = sheetAdapter.get(sheet)
                    val recycler = sheetRecycler.get(sheet)
                    if (adapter != null && recycler != null && recyclerAdapter.invoke(recycler) === adapter &&
                        position(sheet, 0, adapter) != null) {
                        notifyChanged.invoke(adapter)
                    }
                }
                result
            }
            installed = true
        } catch (error: Throwable) {
            for (handle in handles.asReversed()) runCatching { handle.unhook() }
            entries.clear()
            throw error
        }
    }

    private fun mainThread() = Looper.myLooper() === Looper.getMainLooper()
    private inline fun safe(stage: String, block: () -> Unit) {
        try { block() } catch (error: Throwable) {
            if (warnings.add(stage)) runCatching { report("web_menu.$stage", IllegalStateException(error.javaClass.name)) }
        }
    }
}
