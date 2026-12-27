package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.config.FeatureOptions
import com.luckycry.blackearstud.core.LocalMessageEditRules as Rules
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Local text/time DISPLAY overrides. Never mutates native messages, databases or payment labels. */
internal class LocalMessageEditRuntime(
    private val api: XposedInterface, private val host: Application, private val prefs: SharedPreferences?,
    private val timeStore: LocalMessageTimeStore,
    private val refreshVisible: () -> Unit,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(16),
        { task -> Thread(task, "BlackEarStud-local-text").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val entries = java.util.concurrent.ConcurrentHashMap<String, Rules.Entry>()
    private var disk: SharedPreferences? = null
    @Volatile private var ready = false
    private val warned = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val rows = WeakHashMap<View, Binding>() // keys are text views, never native messages
    private val menus = WeakHashMap<MenuItem, MenuBinding>()
    private var dialog = WeakReference<AlertDialog>(null)
    private var nativeTextDepth = 0 // main-thread only; never changes the saved override
    @Volatile private var generation = 0L
    private lateinit var native: Native
    private data class Binding(val source: Rules.Source, val message: WeakReference<Any>,
        val original: WeakReference<CharSequence>, var applied: String?)
    private data class MenuBinding(val source: Rules.Source, val message: WeakReference<Any>, val view: WeakReference<View>, val restore: Boolean, val time: Boolean = false)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY || key == TIME_KEY) main.post {
            if (!enabled()) { restoreVisuals(); rows.clear() }
            menus.clear()
            if ((key == KEY && !enabled()) || (key == TIME_KEY && !timeEnabled()) ||
                (key == null && !enabled() && !timeEnabled())) { generation++; dialog.get()?.dismiss() }
            else if (key == KEY) runCatching { refreshVisible() }
        }
    }

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            native = Native(loader)
            val creator = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.o0").getDeclaredMethod("a",
                native.menu, View::class.java, ContextMenu.ContextMenuInfo::class.java)
            check(creator.returnType == Void.TYPE)
            val click = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.r0").getDeclaredMethod("onMMMenuItemSelected", MenuItem::class.java, Int::class.javaPrimitiveType)
            check(click.returnType == Void.TYPE)
            handles += api.hook(creator).setId("blackearstud.local_text.menu").intercept { chain ->
                // Lend native menus original text only for their synchronous work.
                // Cancelling/opening a menu must not remove the saved display override.
                if (Looper.myLooper() == Looper.getMainLooper()) menus.clear()
                val result = withNativeText { chain.proceed() }
                try {
                    if ((enabled() || timeEnabled()) && ready && Looper.myLooper() == Looper.getMainLooper()) {
                        val view = chain.args.getOrNull(1) as? View
                        val menu = chain.args.getOrNull(0)
                        val message = view?.tag?.takeIf(native.tag::isInstance)?.let { native.tagMessage.invoke(it) }
                        val source = message?.let(::source)
                        // Only expose editing after a verified renderer has bound an exact matching text node.
                        val bound = source?.let { wanted -> rows.entries.firstOrNull { it.value.source.key == wanted.key }?.key }
                        if (menu != null && native.menu.isInstance(menu) && source != null && message != null && bound != null && view != null) {
                            menus.clear()
                            fun add(id: Int, title: String, restore: Boolean, time: Boolean = false) {
                                if (native.findItem.invoke(menu, id) != null) return
                                val item = native.add.invoke(menu, 0, id, 0, title) as? MenuItem ?: return
                                menus[item] = MenuBinding(source, WeakReference(message), WeakReference(bound), restore, time)
                            }
                            if (enabled()) {
                                add(EDIT_ID, "修改本机文字", false)
                                if (entries.containsKey(source.key)) add(RESTORE_ID, "恢复本机原文", true)
                            }
                            if (timeEnabled()) {
                                add(TIME_ID, "修改本机时间", false, true)
                                if (timeStore.has(source.timeKey)) add(TIME_RESTORE_ID, "恢复本机时间", true, true)
                            }
                        }
                    }
                } catch (error: Throwable) { failed("menu", error) }
                result
            }
            handles += api.hook(click).setId("blackearstud.local_text.click").intercept { chain ->
                val item = chain.args.getOrNull(0) as? MenuItem
                val binding = item?.let(menus::remove)
                if (binding == null || !(if (binding.time) timeEnabled() else enabled())) return@intercept withNativeText { chain.proceed() }
                val selected = runCatching {
                    val tag = native.clickTag.get(chain.thisObject)?.takeIf(native.tag::isInstance)
                    tag?.let { native.tagMessage.invoke(it) }?.let(::source)
                }.getOrNull()
                if (selected?.key != binding.source.key) return@intercept withNativeText { chain.proceed() }
                menus.clear()
                val message = binding.message.get()
                val view = binding.view.get()
                if (message != null && view != null && source(message)?.key == binding.source.key) {
                    activity(view.context)?.let { if (binding.time) showTime(it, binding) else show(it, binding) }
                }
                null
            }
            val binder = loader.loadClass("nm5.g").getDeclaredMethod("h", loader.loadClass("qw5.s0"), loader.loadClass("qw5.c"),
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java)
            check(binder.returnType == Void.TYPE)
            handles += api.hook(binder).setId("blackearstud.local_text.render").intercept { chain ->
                if (Looper.myLooper() != Looper.getMainLooper()) return@intercept chain.proceed()
                val outer = runCatching { native.itemView.get(chain.args.getOrNull(0)) as? View }.getOrNull()
                runCatching { outer?.let(::restoreWithin) }.onFailure { failed("restore_before_bind", it) }
                val result = chain.proceed()
                try {
                    if ((enabled() || timeEnabled()) && ready && Looper.myLooper() == Looper.getMainLooper()) {
                        val wrapper = chain.args.getOrNull(1)?.takeIf(native.wrapper::isInstance)
                        val data = wrapper?.let(native.data::get)
                        val msg = data?.let(native.messageField::get)
                        val currentOuter = native.itemView.get(chain.args.getOrNull(0)) as? View
                        val source = msg?.let(::source)
                        if (source != null && msg != null && currentOuter != null) {
                            // Native exact-text matching avoids editing quoted sender, payment or metadata labels.
                            val candidates = textNodes(currentOuter).filter { text(it)?.toString() == source.text }
                            if (candidates.size == 1) {
                                val label = candidates.single()
                                val binding = Binding(source, WeakReference(msg), WeakReference(text(label)), null)
                                rows[label] = binding
                                apply(label, binding)
                            }
                        }
                    }
                } catch (error: Throwable) { failed("render", error) }
                result
            }
            prefs?.registerOnSharedPreferenceChangeListener(listener)
            submit {
                try {
                    val raw = host.getSharedPreferences("blackearstud.local_text.overrides.v1", Context.MODE_PRIVATE)
                    val loaded = LinkedHashMap<String, Rules.Entry>()
                    for ((key, value) in raw.all) {
                        val encoded = value as? String ?: continue
                        val split = encoded.indexOf('\n'); if (split <= 0) continue
                        val at = encoded.substring(0, split).toLongOrNull() ?: continue
                        loaded[key] = Rules.Entry(at, encoded.substring(split + 1))
                        if (loaded.size >= Rules.MAX_ENTRIES * 2) break
                    }
                    entries.putAll(Rules.bounded(loaded, System.currentTimeMillis()))
                    disk = raw; ready = true
                } catch (error: Throwable) { failed("read", error) }
            }
            safeReport("local_display.installed.text_and_quote57_only")
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }; installed.set(false); throw error
        }
    }

    private fun show(activity: Activity, binding: MenuBinding) {
        if (!enabled() || !ready || activity.isFinishing || activity.isDestroyed) return
        val msg = binding.message.get() ?: return
        if (source(msg)?.key != binding.source.key) return
        dialog.get()?.dismiss()
        val token = ++generation
        val input = EditText(activity).apply {
            setText(entries[binding.source.key]?.text ?: binding.source.text)
            filters = arrayOf(InputFilter.LengthFilter(Rules.MAX_TEXT)); minLines = 3; maxLines = 10
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(32, 12, 32, 12)
            if (binding.restore) addView(TextView(activity).apply { text = "恢复原文？" }) else addView(input)
        }
        val owner = WeakReference(activity)
        val editor = AlertDialog.Builder(activity).setTitle(if (binding.restore) "恢复本机原文？" else "修改本机文字")
            .setView(root).setNegativeButton("取消", null).setPositiveButton(if (binding.restore) "恢复" else "保存", null).create()
        editor.setOnDismissListener { if (generation == token) generation++ }
        dialog = WeakReference(editor)
        editor.show()
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = if (binding.restore) null else input.text.toString()
            if (!binding.restore && !Rules.validText(value.orEmpty())) { toast(activity, "文字不能为空，最多16384字符"); return@setOnClickListener }
            if (!enabled() || generation != token || source(msg)?.key != binding.source.key) { editor.dismiss(); return@setOnClickListener }
            editor.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            submit {
                // Identity/account/content hash is checked again just before disk mutation.
                if (!enabled() || generation != token || source(msg)?.key != binding.source.key) return@submit
                val next = entries.toMutableMap()
                if (value == null) next.remove(binding.source.key) else next[binding.source.key] = Rules.Entry(System.currentTimeMillis(), value)
                val bounded = Rules.bounded(next, System.currentTimeMillis())
                val ok = try {
                    val write = disk?.edit() ?: throw IllegalStateException()
                    // This is our own dedicated override file, never WeChat's message DB.
                    write.clear(); bounded.forEach { (key, entry) -> write.putString(key, "${entry.at}\n${entry.text}") }
                    write.commit()
                } catch (error: Throwable) { failed("commit", error); false }
                if (ok) { entries.clear(); entries.putAll(bounded) }
                main.post {
                    val live = owner.get() ?: return@post
                    if (generation != token || live.isFinishing || live.isDestroyed || !editor.isShowing) return@post
                    if (ok) { refresh(binding.source.key); toast(live, if (binding.restore) "已恢复原文" else "已保存"); editor.dismiss() }
                    else { toast(live, "本机保存失败，未应用修改"); editor.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true }
                }
            }
        }
    }

    private fun showTime(activity: Activity, binding: MenuBinding) {
        if (!timeEnabled() || activity.isFinishing || activity.isDestroyed) return
        val msg = binding.message.get() ?: return
        if (source(msg)?.key != binding.source.key) return
        dialog.get()?.dismiss()
        val token = ++generation
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).apply { isLenient = false }
        val initial = timeStore.get(binding.source.timeKey) ?: binding.source.created
        val input = EditText(activity).apply {
            setText(formatter.format(Date(initial)))
            hint = "yyyy-MM-dd HH:mm:ss"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_DATETIME or android.text.InputType.TYPE_DATETIME_VARIATION_NORMAL
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 12, 32, 12)
            if (binding.restore) addView(TextView(activity).apply { text = "恢复微信本机记录的原始显示时间？" }) else addView(input)
        }
        val owner = WeakReference(activity)
        val editor = AlertDialog.Builder(activity)
            .setTitle(if (binding.restore) "恢复本机消息时间？" else "修改本机消息时间")
            .setView(root).setNegativeButton("取消", null)
            .setPositiveButton(if (binding.restore) "恢复" else "保存", null).create()
        editor.setOnDismissListener { if (generation == token) generation++ }
        dialog = WeakReference(editor)
        editor.show()
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = if (binding.restore) null else parseTime(formatter, input.text.toString())
            if (!binding.restore && (value == null || !Rules.validTime(value))) {
                toast(activity, "时间格式无效，请输入 yyyy-MM-dd HH:mm:ss（范围 1970–2100）")
                return@setOnClickListener
            }
            if (!timeEnabled() || generation != token || source(msg)?.key != binding.source.key) { editor.dismiss(); return@setOnClickListener }
            editor.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            editor.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
            editor.setCancelable(false)
            editor.setCanceledOnTouchOutside(false)
            val queued = submit {
                if (!timeEnabled() || generation != token || source(msg)?.key != binding.source.key) return@submit
                val ok = timeStore.set(binding.source.timeKey, value)
                main.post {
                    val live = owner.get() ?: return@post
                    if (generation != token || live.isFinishing || live.isDestroyed || !editor.isShowing) return@post
                    if (ok) {
                        rowRuntimeRefresh()
                        toast(live, if (binding.restore) "已恢复原始显示时间" else "本机时间已保存")
                        editor.dismiss()
                    } else {
                        toast(live, "本机保存失败，未应用修改")
                        editor.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                        editor.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                        editor.setCancelable(true)
                        editor.setCanceledOnTouchOutside(true)
                    }
                }
            }
            if (!queued) {
                editor.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                editor.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                editor.setCancelable(true)
                editor.setCanceledOnTouchOutside(true)
                toast(activity, "任务队列繁忙，未保存；请稍后重试")
            }
        }
    }

    private fun parseTime(formatter: SimpleDateFormat, value: String): Long? {
        val normalized = value.trim()
        if (!normalized.matches(Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"))) return null
        val position = ParsePosition(0)
        val parsed = formatter.parse(normalized, position) ?: return null
        if (position.index != normalized.length) return null
        return parsed.time
    }

    private fun rowRuntimeRefresh() {
        // The shared row binder is intentionally reused so native time styling and recycler cleanup stay authoritative.
        runCatching { refreshVisible() }
    }

    private fun source(message: Any): Rules.Source? = try {
        if (!native.message.isInstance(message)) null else Rules.source(native.account.invoke(null) as? String ?: "",
            native.talker.get(message) as? String ?: "", native.id.getLong(message), native.server.getLong(message),
            native.created.getLong(message), native.type.getInt(message), native.content.get(message) as? String ?: "")
    } catch (_: Throwable) { null }
    private fun apply(view: View, binding: Binding) {
        if (nativeTextDepth != 0 || !enabled() || binding.message.get()?.let(::source)?.key != binding.source.key) return
        val value = entries[binding.source.key]?.takeIf { System.currentTimeMillis() - it.at in 0..Rules.TTL }?.text
        if (value != null) { setText(view, value); binding.applied = value }
    }
    private fun <T> withNativeText(action: () -> T): T {
        if (Looper.myLooper() != Looper.getMainLooper()) return action()
        val outer = nativeTextDepth++ == 0
        try {
            if (outer) runCatching { restoreVisuals() }.onFailure { failed("native_text_restore", it) }
            return action() // Never catch/replay the native menu or selection.
        } finally {
            nativeTextDepth--
            if (outer) runCatching {
                for ((view, binding) in rows.entries.toList()) {
                    if (binding.message.get()?.let(::source)?.key != binding.source.key) { rows.remove(view); continue }
                    // A recycled/rebound/transformed label is native authority; do not overwrite it.
                    if (text(view)?.toString() == (binding.original.get() ?: binding.source.text).toString() && ready) apply(view, binding)
                }
            }.onFailure { failed("native_text_reapply", it) }
        }
    }
    private fun refresh(key: String) {
        for ((view, binding) in rows.entries.toList()) if (binding.source.key == key) {
            if (binding.message.get()?.let(::source)?.key != key) continue
            if (binding.applied != null && text(view)?.toString() == binding.applied) setText(view, binding.original.get() ?: binding.source.text)
            binding.applied = null
            if (enabled()) apply(view, binding)
        }
    }
    private fun restoreWithin(root: View) {
        val descendants = textNodes(root).toSet()
        for ((view, binding) in rows.entries.toList()) if (view in descendants) {
            if (binding.applied != null && text(view)?.toString() == binding.applied) setText(view, binding.original.get() ?: binding.source.text)
            rows.remove(view)
        }
    }
    private fun restoreVisuals() {
        for ((view, binding) in rows.entries.toList()) {
            if (binding.applied != null && text(view)?.toString() == binding.applied) setText(view, binding.original.get() ?: binding.source.text)
            binding.applied = null
        }
    }
    private fun restoreAll() { restoreVisuals(); rows.clear(); menus.clear() }
    private fun text(view: View): CharSequence? = if (native.neat.isInstance(view)) native.getText.invoke(view) as? CharSequence else (view as? TextView)?.text
    private fun setText(view: View, value: CharSequence) {
        if (native.neat.isInstance(view)) native.setText.invoke(view, value, TextView.BufferType.SPANNABLE, null)
        else (view as? TextView)?.text = value
    }
    private fun textNodes(root: View): List<View> {
        val result = ArrayList<View>(); val pending = java.util.ArrayDeque<View>(); pending.add(root); var count = 0
        while (pending.isNotEmpty() && count++ < 160) {
            val node = pending.removeFirst()
            if (native.neat.isInstance(node) || node is TextView) result += node
            if (node is ViewGroup) for (i in 0 until node.childCount.coerceAtMost(80)) pending.add(node.getChildAt(i))
        }; return result
    }
    private fun activity(context: Context): Activity? {
        var current: Context? = context
        repeat(12) { val c = current; if (c is Activity) return c; current = (c as? ContextWrapper)?.baseContext }; return null
    }
    private fun enabled() = runCatching { prefs?.getBoolean(KEY, false) == true }.getOrDefault(false)
    private fun timeEnabled() = runCatching { prefs?.getBoolean(TIME_KEY, false) == true }.getOrDefault(false)
    private fun submit(task: () -> Unit): Boolean = try {
        worker.execute { try { task() } catch (error: Throwable) { failed("worker", error) } }
        true
    } catch (error: RuntimeException) { failed("queue", error); false }
    private fun toast(context: Context, value: String) { Toast.makeText(context, value, Toast.LENGTH_SHORT).show() }
    private fun failed(stage: String, error: Throwable) { if (warned.add(stage)) safeReport("local_text.$stage.failed type=${error.javaClass.name}") }
    private fun safeReport(stage: String) { runCatching { report(stage, null) } }

    private class Native(loader: ClassLoader) {
        val message = loader.loadClass("com.tencent.mm.storage.f9")
        private val base = loader.loadClass("lm.d8")
        fun field(name: String, type: Class<*>) = base.getDeclaredField(name).apply { check(this.type == type); isAccessible = true }
        val id: Field = field("field_msgId", Long::class.javaPrimitiveType!!)
        val server = field("field_msgSvrId", Long::class.javaPrimitiveType!!)
        val created = field("field_createTime", Long::class.javaPrimitiveType!!)
        val talker = field("field_talker", String::class.java)
        val content = field("field_content", String::class.java)
        val type = field("field_type", Int::class.javaPrimitiveType!!)
        val account: Method = loader.loadClass("w41.z1").getDeclaredMethod("u").apply { check(returnType == String::class.java) }
        val tag = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.ws")
        val tagMessage = tag.getDeclaredMethod("c").apply { check(returnType == message) }
        val clickTag = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.r0").getDeclaredField("d").apply { check(type == tag); isAccessible = true }
        val menu = loader.loadClass("ak5.h4")
        val add = menu.getDeclaredMethod("add", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, CharSequence::class.java).apply { check(returnType == MenuItem::class.java) }
        val findItem = menu.getDeclaredMethod("findItem", Int::class.javaPrimitiveType).apply { check(returnType == MenuItem::class.java) }
        val wrapper = loader.loadClass("qm5.d")
        val data = wrapper.getDeclaredField("d").apply { isAccessible = true }
        val messageField = loader.loadClass("xn5.a").getDeclaredField("b").apply { isAccessible = true }
        val itemView = loader.loadClass("androidx.recyclerview.widget.k3").getDeclaredField("itemView").apply { isAccessible = true }
        val neat = loader.loadClass("com.tencent.mm.ui.widget.MMNeat7extView")
        val getText = loader.loadClass("com.tencent.neattextview.textview.view.NeatTextView").getDeclaredMethod("a").apply { check(returnType == CharSequence::class.java) }
        val setText = neat.getMethod("c", CharSequence::class.java, TextView.BufferType::class.java, java.lang.Boolean::class.java).apply { check(returnType == Void.TYPE) }
    }
    companion object {
        private const val KEY = "local_message_edit_enabled"
        private const val TIME_KEY = "local_message_time_enabled"
        private const val EDIT_ID = 0x42454d01
        private const val RESTORE_ID = 0x42454d02
        private const val TIME_ID = 0x42454d03
        private const val TIME_RESTORE_ID = 0x42454d04
    }
}
