package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.DatePickerDialog
import android.app.TimePickerDialog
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
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.core.LocalMessageEditRules as Rules
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.time.Instant
import java.time.ZoneId
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Local text and time display edits. Never mutates native messages, databases or payment labels. */
internal class LocalMessageEditRuntime(
    private val api: XposedInterface, private val host: Application, private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(16),
        { task -> Thread(task, "BlackEarStud-local-text").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val entries = java.util.concurrent.ConcurrentHashMap<String, Rules.Entry>()
    private var disk: SharedPreferences? = null
    @Volatile private var ready = false
    private var timeDisk: SharedPreferences? = null
    @Volatile private var timeReady = false
    @Volatile private var times: Map<String, Rules.TimeEntry> = emptyMap()
    private var messageAt: ((View) -> Any?)? = null
    private var refreshTimes: (() -> Unit)? = null
    private val warned = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val rows = WeakHashMap<View, Binding>() // keys are text views, never native messages
    private val menus = WeakHashMap<MenuItem, MenuBinding>()
    private var dialog = WeakReference<AlertDialog>(null)
    private var nativeTextDepth = 0 // main-thread only; never changes the saved override
    @Volatile private var generation = 0L
    private lateinit var native: Native
    private data class Binding(val source: Rules.Source, val message: WeakReference<Any>,
        val original: WeakReference<CharSequence>, var applied: String?)
    private data class MenuBinding(val source: Rules.Source, val message: WeakReference<Any>, val view: WeakReference<View>,
        val restore: Boolean, val time: Boolean)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY) main.post { if (!enabled()) { generation++; dialog.get()?.dismiss(); restoreAll() } }
        if (key == null || key == TIME_KEY) main.post {
            if (!timeEnabled()) { generation++; dialog.get()?.dismiss(); menus.clear() }
            refreshTimes?.invoke()
        }
    }

    fun connectTimeRows(lookup: (View) -> Any?, refresh: () -> Unit) {
        messageAt = lookup
        refreshTimes = refresh
    }

    private fun savedTime(key: String): Long? = times[key]?.takeIf { System.currentTimeMillis() - it.at in 0..Rules.TTL }?.millis

    fun timeFor(message: Any): Long? {
        if (!timeReady || times.isEmpty() || !timeEnabled()) return null
        return source(message)?.let { savedTime(it.key) }
    }

    private fun sameTimeRow(view: View, message: Any, key: String): Boolean = runCatching {
        val bound = messageAt?.invoke(view) ?: return false
        bound === message || source(bound)?.key == key
    }.getOrDefault(false)

    private fun loadTimes() {
        try {
            val raw = host.getSharedPreferences("blackearstud.local_time.overrides.v1", Context.MODE_PRIVATE)
            times = Rules.decodeTimes(raw.all, System.currentTimeMillis())
            timeDisk = raw
            timeReady = true
            if (times.isNotEmpty() && timeEnabled()) refreshTimes?.invoke()
        } catch (error: Throwable) { failed("time_read", error) }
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
                    val textOn = ready && enabled()
                    val timeOn = timeReady && timeEnabled()
                    if ((textOn || timeOn) && Looper.myLooper() == Looper.getMainLooper()) {
                        val view = chain.args.getOrNull(1) as? View
                        val menu = chain.args.getOrNull(0)
                        val message = view?.tag?.takeIf(native.tag::isInstance)?.let { native.tagMessage.invoke(it) }
                        val source = message?.let(::source)
                        if (menu != null && native.menu.isInstance(menu) && source != null && message != null && view != null) {
                            menus.clear()
                            fun add(id: Int, title: String, target: View, restore: Boolean, time: Boolean) {
                                if (native.findItem.invoke(menu, id) != null) return
                                val item = native.add.invoke(menu, 0, id, 0, title) as? MenuItem ?: return
                                menus[item] = MenuBinding(source, WeakReference(message), WeakReference(target), restore, time)
                            }
                            // Text still requires one exact body match. Time uses the bound row, not body text.
                            if (textOn) rows.entries.firstOrNull { it.value.source.key == source.key }?.key?.let { label ->
                                add(EDIT_ID, "修改本机文字", label, false, false)
                                if (entries.containsKey(source.key)) add(RESTORE_ID, "恢复本机原文", label, true, false)
                            }
                            if (timeOn && sameTimeRow(view, message, source.key)) {
                                add(TIME_ID, "修改消息时间", view, false, true)
                                if (savedTime(source.key) != null) add(RESET_TIME_ID, "恢复原时间", view, true, true)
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
                    activity(view.context)?.let { owner ->
                        if (!binding.time) show(owner, binding)
                        else if (sameTimeRow(view, message, binding.source.key)) {
                            runCatching { showTime(owner, binding) }.onFailure { failed("time_editor", it) }
                        }
                    }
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
                    if (enabled() && ready && Looper.myLooper() == Looper.getMainLooper()) {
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
                if (messageAt != null) loadTimes()
            }
            safeReport("local_text.installed.text_and_quote57_only")
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }; installed.set(false); throw error
        }
    }

    private fun showTime(activity: Activity, binding: MenuBinding) {
        if (!timeReady || !timeEnabled() || activity.isFinishing || activity.isDestroyed) return
        val msg = binding.message.get() ?: return
        val key = binding.source.key
        val original = binding.source.created
        val initial = savedTime(key) ?: original
        val zone = ZoneId.systemDefault()
        dialog.get()?.dismiss()
        val token = ++generation
        var picker: AlertDialog? = null
        val input = EditText(activity).apply {
            setText(Rules.timeText(initial, zone))
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            hint = "年-月-日 时:分:秒"
        }
        val padding = (20 * activity.resources.displayMetrics.density).toInt()
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            addView(TextView(activity).apply { text = "原时间：${Rules.timeText(original, zone)}" })
            if (!binding.restore) {
                addView(input)
                // Use the same zone throughout one edit. Pickers retain the unedited parts, including seconds.
                fun current() = Instant.ofEpochMilli(Rules.parseTime(input.text.toString(), zone, initial) ?: initial).atZone(zone)
                val buttons = LinearLayout(activity)
                fun button(title: String, open: () -> AlertDialog) {
                    buttons.addView(Button(activity).apply {
                        text = title
                        setOnClickListener {
                            if (generation == token && !activity.isDestroyed && !activity.isFinishing) {
                                runCatching { picker = open().also { it.show() } }.onFailure { failed("time_picker", it) }
                            }
                        }
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                button("选择日期") {
                    val base = current()
                    DatePickerDialog(activity, { _, y, m, d ->
                        input.setText(java.time.LocalDate.of(y, m + 1, d).toString() + " " + Rules.timeText(base.toInstant().toEpochMilli(), zone).takeLast(8))
                    }, base.year, base.monthValue - 1, base.dayOfMonth)
                }
                button("选择时间") {
                    val base = current()
                    TimePickerDialog(activity, { _, h, m ->
                        input.setText(java.lang.String.format(java.util.Locale.ROOT, "%s %02d:%02d:%02d", base.toLocalDate(), h, m, base.second))
                    }, base.hour, base.minute, true)
                }
                addView(buttons)
                addView(TextView(activity).apply { text = "可直接编辑秒数。仅本机显示，不改变消息顺序。" })
            }
        }
        val editor = AlertDialog.Builder(activity).setTitle(if (binding.restore) "恢复原时间？" else "修改消息时间")
            .setView(root).setNegativeButton("取消", null).setPositiveButton(if (binding.restore) "恢复" else "保存", null).create()
        editor.setOnDismissListener { picker?.dismiss(); if (generation == token) generation++ }
        dialog = WeakReference(editor)
        editor.show()
        val save = editor.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val parsed = if (binding.restore) original else Rules.parseTime(input.text.toString(), zone, initial)
            if (parsed == null) { input.error = "请输入有效时间，例如 2026-12-27 09:05:30"; return@setOnClickListener }
            val value = parsed.takeUnless { it / 1000 == original / 1000 }
            fun currentMessage() = timeEnabled() && generation == token && source(msg)?.key == key
            val view = binding.view.get()
            if (!currentMessage() || view == null || !sameTimeRow(view, msg, key)) {
                toast(activity, "消息已变化，请重新长按"); editor.dismiss(); return@setOnClickListener
            }
            save.isEnabled = false
            val queued = submit {
                if (!currentMessage()) {
                    main.post { if (generation == token && editor.isShowing) editor.dismiss() }
                    return@submit
                }
                val ok = saveTime(key, value)
                if (ok) refreshTimes?.invoke()
                main.post {
                    if (generation != token || !editor.isShowing || activity.isDestroyed || activity.isFinishing) return@post
                    if (ok) {
                        toast(activity, if (value == null) "已恢复原时间" else "已保存本机时间")
                        editor.dismiss()
                    } else { save.isEnabled = true; toast(activity, "本机保存失败，未应用修改") }
                }
            }
            if (!queued) { save.isEnabled = true; toast(activity, "保存繁忙，请重试") }
        }
    }

    /** Serialized on worker; publish only a confirmed snapshot, independently of text edits. */
    private fun saveTime(key: String, value: Long?): Boolean = try {
        val now = System.currentTimeMillis()
        val next = times.toMutableMap()
        if (value == null) next.remove(key) else next[key] = Rules.TimeEntry(now, value)
        val bounded = Rules.boundedTimes(next, now)
        check(value == null || bounded[key]?.millis == value)
        val write = checkNotNull(timeDisk).edit().clear()
        for ((id, entry) in bounded) write.putString(id, "${entry.at}:${entry.millis}")
        write.commit().also { if (it) times = bounded }
    } catch (error: Throwable) { failed("time_commit", error); false }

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
        private const val RESET_TIME_ID = 0x42454d04
    }
}
