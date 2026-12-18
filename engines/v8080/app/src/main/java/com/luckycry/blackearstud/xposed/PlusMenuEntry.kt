package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.ImageView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Exact official 8.0.80/3220 plus menu ABI; the parent owns the version/process gate. */
internal class PlusMenuEntry(
    private val api: XposedInterface,
    private val report: (String, Throwable?) -> Unit,
    private val onOpen: (Activity) -> Unit,
    private val prefs: SharedPreferences? = null
) {
    private var installed = false
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    // Native zg.s can alias the shared og.e menu. Ownership follows only our
    // exact wrapper/item pair, not a particular helper that may later be replaced.
    private class Ownership(item: Any, val kind: Entry) { val item = WeakReference(item) }
    private val owned = WeakHashMap<Any, Ownership>()
    private enum class Entry(val id: Int, val title: String) {
        SETTINGS(0x42455301, "黑耳钉"), DETAILS(0x42455302, "打开详情"), RESTART(0x42455303, "重启微信")
    }
    private fun detailsEnabled() = runCatching { prefs?.getBoolean("plus_open_details_enabled", false) == true }.getOrDefault(false)

    @Synchronized
    fun install(loader: ClassLoader) {
        if (installed) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            val helper = loader.loadClass("com.tencent.mm.ui.zg")
            val popup = loader.loadClass("com.tencent.mm.ui.tools.kd")
            val adapterClass = loader.loadClass("com.tencent.mm.ui.ug")
            val wrapperClass = loader.loadClass("com.tencent.mm.ui.wg")
            val itemClass = loader.loadClass("com.tencent.mm.ui.xg")
            check(helper.superclass == popup && BaseAdapter::class.java.isAssignableFrom(adapterClass))
            val itemsField = helper.field("s", SparseArray::class.java)
            val contextField = helper.field("t", Context::class.java)
            val adapterOwner = adapterClass.field("d", helper)
            val helperAdapter = helper.field("r", adapterClass)
            val nested = wrapperClass.field("b", itemClass)
            val title = itemClass.field("a", String::class.java)
            val id = itemClass.field("c", Int::class.javaPrimitiveType!!)
            val constructItem = itemClass.getDeclaredConstructor(Int::class.javaPrimitiveType, String::class.java,
                String::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply { isAccessible = true }
            val constructWrapper = wrapperClass.getDeclaredConstructor(itemClass).apply { isAccessible = true }
            val adapterMethod = helper.getDeclaredMethod("b").returning(BaseAdapter::class.java)
            val show = popup.getDeclaredMethod("d", Int::class.javaPrimitiveType).returning(Boolean::class.javaPrimitiveType!!)
            val dismiss = popup.getDeclaredMethod("a").returning(Void.TYPE)
            val click = helper.getDeclaredMethod("onItemClick", AdapterView::class.java, View::class.java,
                Int::class.javaPrimitiveType, Long::class.javaPrimitiveType).returning(Void.TYPE)
            val getView = adapterClass.getDeclaredMethod("getView", Int::class.javaPrimitiveType, View::class.java,
                ViewGroup::class.java).returning(View::class.java)

            fun items(owner: Any): SparseArray<*>? = itemsField.get(owner) as? SparseArray<*>
            fun ownKind(wrapper: Any?): Entry? {
                if (wrapper == null || !wrapperClass.isInstance(wrapper)) return null
                val expected = synchronized(owned) { owned[wrapper] } ?: return null
                val item = nested.get(wrapper) ?: return null
                return expected.kind.takeIf { expected.item.get() === item && id.getInt(item) == it.id && title.get(item) == it.title }
            }
            fun append(owner: Any, adapter: BaseAdapter?) {
                if (owner.javaClass != helper) return
                val values = items(owner) ?: return
                val size = values.size()
                // Both native getView and click use get(position), NOT valueAt(position).
                // Never reindex/clear/copy somebody else's sparse menu to repair gaps.
                if (size == 0 || size >= MAX_ITEMS) return
                val present = HashSet<Entry>()
                val collisions = HashSet<Entry>()
                for (position in 0 until size) {
                    if (values.keyAt(position) != position) return
                    val row = values.valueAt(position) ?: return
                    if (!wrapperClass.isInstance(row)) return
                    val item = nested.get(row) ?: return
                    if (!itemClass.isInstance(item)) return
                    val mine = ownKind(row)
                    if (mine != null) present += mine
                    else for (entry in Entry.entries) {
                        if (id.getInt(item) == entry.id || title.get(item) == entry.title) collisions += entry
                    }
                }
                val requested = if (detailsEnabled()) Entry.entries else listOf(Entry.SETTINGS, Entry.RESTART)
                var changed = false
                for (entry in requested) {
                    if (entry in present || entry in collisions || values.size() >= MAX_ITEMS) continue
                    val item = constructItem.newInstance(entry.id, entry.title, "", 0, 0)
                    val wrapper = constructWrapper.newInstance(item)
                    synchronized(owned) { owned[wrapper] = Ownership(item, entry) }
                    @Suppress("UNCHECKED_CAST")
                    (values as SparseArray<Any>).put(values.size(), wrapper)
                    changed = true
                }
                if (changed) adapter?.notifyDataSetChanged()
            }
            fun safely(stage: String, body: () -> Unit) {
                try { body() } catch (error: Throwable) { failure(stage, error) }
            }
            handles += api.hook(adapterMethod).setId("blackearstud.plus.adapter").intercept { chain ->
                val result = chain.proceed()
                val owner = chain.thisObject
                if (owner != null && owner.javaClass == helper) safely("append_adapter") {
                    append(owner, result as? BaseAdapter)
                }
                result
            }
            // HomeUI.r rebuilds the map then calls kd.d(int); b() is normally only
            // called from the constructor before that population. Hook this exact
            // show method rather than all boolean methods (c/g are state queries).
            handles += api.hook(show).setId("blackearstud.plus.show").intercept { chain ->
                val owner = chain.thisObject
                if (owner != null && owner.javaClass == helper) safely("append_show") {
                    append(owner, helperAdapter.get(owner) as? BaseAdapter)
                }
                chain.proceed()
            }
            handles += api.hook(click).setId("blackearstud.plus.click").intercept { chain ->
                val owner = chain.thisObject
                val position = chain.args.getOrNull(2) as? Int
                val kind = try {
                    if (owner != null && owner.javaClass == helper && position != null && position >= 0)
                        ownKind(items(owner)?.get(position)) else null
                } catch (error: Throwable) { failure("inspect_click", error); null }
                if (kind == null || owner == null) return@intercept chain.proceed()
                // Only our actual wrapper/item is consumed; native scan/payment and
                // other-module entries keep their original listener and arguments.
                safely("open") {
                    val activity = activity(contextField.get(owner) as? Context)
                    dismiss.invoke(owner)
                    if (activity != null) when (kind) {
                        Entry.SETTINGS -> onOpen(activity)
                        // A stale visible own row is consumed without dispatching its
                        // private ID to native code after disabling. Next native menu
                        // rebuild/restart removes it; never reindex other modules' rows.
                        Entry.DETAILS -> if (detailsEnabled()) OpenDetailsDialog.show(activity, loader, prefs, report)
                        Entry.RESTART -> RestartWechatDialog.show(activity, report)
                    }
                }
                null
            }
            handles += api.hook(getView).setId("blackearstud.plus.icon").intercept { chain ->
                val result = chain.proceed()
                val adapter = chain.thisObject
                val position = chain.args.getOrNull(0) as? Int
                if (adapter != null && adapter.javaClass == adapterClass && position != null && result is View) safely("icon") {
                    val owner = adapterOwner.get(adapter)
                    if (owner != null && owner.javaClass == helper && ownKind(items(owner)?.get(position)) != null) {
                        // Official ug.getView always inflates a new row and binds the
                        // native icon on every call (0 -> GONE). No tag/listener is replaced.
                        val image = result.findViewById<View>(ICON_VIEW_ID) as? ImageView
                        if (image != null) {
                            image.setImageDrawable(StudIcon())
                            image.visibility = View.VISIBLE
                        }
                    }
                }
                result
            }
            installed = true
            safeReport("plus.installed", null)
        } catch (error: Throwable) {
            handles.asReversed().forEach { handle ->
                try { handle.unhook() } catch (cleanup: Throwable) { failure("rollback", cleanup) }
            }
            synchronized(owned) { owned.clear() }
            installed = false
            failure("install", error)
        }
    }

    private fun activity(context: Context?): Activity? {
        var current = context
        val visited = java.util.IdentityHashMap<Context, Boolean>()
        repeat(12) {
            val value = current ?: return null
            if (visited.put(value, true) != null) return null
            if (value is Activity) return value.takeUnless { it.isFinishing || it.isDestroyed }
            current = (value as? ContextWrapper)?.baseContext
        }
        return null
    }
    private fun Class<*>.field(name: String, expected: Class<*>): Field = getDeclaredField(name).apply {
        check(type == expected && !Modifier.isStatic(modifiers)); isAccessible = true
    }
    private fun Method.returning(expected: Class<*>): Method = apply {
        check(returnType == expected && !Modifier.isStatic(modifiers)); isAccessible = true
    }
    private fun failure(stage: String, error: Throwable) {
        if (!warnings.add(stage)) return
        val cause = if (error is InvocationTargetException) error.targetException ?: error else error
        safeReport("plus.$stage.failed type=${cause.javaClass.name}", null)
    }
    private fun safeReport(stage: String, error: Throwable?) { runCatching { report(stage, error) } }

    /** Own white earring/frame glyph, no Hchat logo, resource IDs or font glyphs. */
    private class StudIcon : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.8f; strokeCap = Paint.Cap.ROUND
        }
        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val save = canvas.save()
            try {
                val size = minOf(b.width(), b.height()).toFloat()
                canvas.translate(b.left + (b.width() - size) / 2f, b.top + (b.height() - size) / 2f)
                canvas.scale(size / 24f, size / 24f)
                canvas.drawRoundRect(2f, 2f, 22f, 22f, 4f, 4f, paint)
                canvas.drawCircle(12f, 8f, 1.5f, paint)
                canvas.drawCircle(12f, 14f, 4f, paint)
            } finally { canvas.restoreToCount(save) }
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
        @Suppress("DEPRECATION") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
    private companion object {
        const val ICON_VIEW_ID = 0x7f0a3896
        const val MAX_ITEMS = 128
    }
}
