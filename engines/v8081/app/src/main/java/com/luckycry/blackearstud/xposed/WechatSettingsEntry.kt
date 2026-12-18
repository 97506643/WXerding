package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.luckycry.blackearstud.ui.HostSettingsScreen
import dalvik.system.InMemoryDexClassLoader
import io.github.libxposed.api.XposedInterface
import java.nio.ByteBuffer
import java.util.HashMap
import java.util.function.Consumer

/** Exact ABI checked in the official 8.0.81/3240 APK; other hosts are gated at bootstrap. */
internal class WechatSettingsEntry(
    private val api: XposedInterface,
    private val entryDex: ByteArray,
    private val loader: ClassLoader,
    private val report: (String, Throwable?) -> Unit
) {
    private var rowClass: Class<*>? = null
    private val sortingAnchor = ThreadLocal<Any?>()
    private val orderingLock = Any()

    fun install() {
        val base = loader.loadClass("te4.i")
        val nativeJump = loader.loadClass("lf4.f")
        val activityType = loader.loadClass("androidx.appcompat.app.AppCompatActivity")
        val location = loader.loadClass("te4.u")
        val group = loader.loadClass("$ITEMS.SettingGroupMain")
        val header = loader.loadClass("$ITEMS.SettingAdditionHeaderSearch")
        val personal = loader.loadClass("$ITEMS.SettingGroupPersonalInfo")
        val dataFactory = loader.loadClass("nf4.g")
        val factory = dataFactory.getDeclaredMethod("b", activityType)
        check(factory.returnType == HashMap::class.java) { "Factory HashMap signature mismatch" }
        val sort = dataFactory.getDeclaredMethod("d", base, List::class.java)
        check(sort.returnType.name == "eg6.l") { "Settings sorter signature mismatch" }
        val anchor = personal.getDeclaredMethod("a8")
        check(anchor.returnType == location)
        val getContext = loader.loadClass("com.tencent.mm.ui.component.UIComponent").getDeclaredMethod("getContext")
        val parentField = location.getDeclaredField("a").apply { isAccessible = true }
        val frontField = location.getDeclaredField("b").apply { isAccessible = true }
        val ctorLocation = location.getConstructor(Class::class.java, Class::class.java)
        val bytes = entryDex
        val entryLoader = InMemoryDexClassLoader(ByteBuffer.wrap(bytes), loader)
        val entry = entryLoader.loadClass("com.luckycry.blackearstud.host.BlackEarStudEntry")
        check(nativeJump.isAssignableFrom(entry) && base.isAssignableFrom(entry))
        rowClass = entry // Keep the single-class child loader alive for this module generation.
        val parent = entry.getField("parentGroup")
        val front = entry.getField("frontItem")
        parent.set(null, group)
        front.set(null, header)
        entry.getField("onOpen").set(null, Consumer<Context> { context ->
            try {
                val activity = findActivity(context) ?: error("No settings Activity")
                HostSettingsScreen.show(activity)
            } catch (error: Exception) { report("settings.open_failed", error) }
        })
        val ctorEntry = entry.getConstructor(activityType)
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            // Read the upstream hook chain's location, then splice our node into
            // that chain. Do not overwrite another module's predecessor.
            handles += api.hook(anchor).setId("blackearstud.settings.location").intercept { chain ->
                val original = chain.proceed()
                // Never rewire native settings unless this exact sort contains
                // our row. A failed factory insertion must leave native rows intact.
                if (sortingAnchor.get() !== chain.thisObject || original == null) return@intercept original
                try {
                    val oldParent = parentField.get(original) as? Class<*>
                    val oldFront = frontField.get(original) as? Class<*>
                    if (oldParent != group || oldFront == entry) return@intercept original
                    val replacement = ctorLocation.newInstance(oldParent, entry)
                    parent.set(null, oldParent)
                    front.set(null, oldFront)
                    replacement
                } catch (error: Exception) {
                    report("settings.location_failed", error)
                    original
                }
            }
            handles += api.hook(sort).setId("blackearstud.settings.order").intercept { chain ->
                val root = chain.args.getOrNull(0)
                val items = chain.args.getOrNull(1) as? List<*>
                if (root?.javaClass != group || items == null || items.none { entry.isInstance(it) }) {
                    return@intercept chain.proceed()
                }
                val nativeAnchor = items.singleOrNull { it?.javaClass == personal }
                    ?: return@intercept chain.proceed()
                val owner = getContext.invoke(nativeAnchor) as? Activity
                if (owner?.javaClass?.name != MAIN) return@intercept chain.proceed()
                // d() orders by predecessor classes, not by input order. Inspect
                // PersonalInfo first, so our predecessor is ready even if a HashMap
                // enumerated our row first. Other modules' location hooks still run.
                val ordered = ArrayList<Any?>(items.size).apply {
                    add(nativeAnchor)
                    addAll(items.filter { it !== nativeAnchor })
                }
                val args = chain.args.toTypedArray().also { it[1] = ordered }
                synchronized(orderingLock) {
                    val previous = sortingAnchor.get()
                    sortingAnchor.set(nativeAnchor)
                    try { chain.proceed(args) }
                    finally {
                        if (previous == null) sortingAnchor.remove() else sortingAnchor.set(previous)
                    }
                }
            }
            handles += api.hook(factory).setId("blackearstud.settings.factory").intercept { chain ->
                val original = chain.proceed()
                val activity = chain.args.firstOrNull() as? Activity
                if (activity?.javaClass?.name != MAIN || original !is HashMap<*, *>) return@intercept original
                try {
                    check(original.values.any { it?.javaClass == personal }) { "Native settings anchor missing" }
                    if (original.containsKey(KEY)) return@intercept original
                    HashMap<Any?, Any?>(original).apply { put(KEY, ctorEntry.newInstance(activity)) }
                } catch (error: Exception) {
                    report("settings.entry_failed", error)
                    original
                }
            }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            throw error
        }
        report("settings.installed", null)
    }

    private fun findActivity(context: Context): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            val next = current.baseContext
            if (next === current) return null
            current = next
        }
        return current as? Activity
    }

    companion object {
        private const val ITEMS = "com.tencent.mm.plugin.setting.ui.setting_new.settings"
        private const val MAIN = "com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI"
        private const val KEY = "BlackEarStud_Main_Entry_v1"
    }
}
