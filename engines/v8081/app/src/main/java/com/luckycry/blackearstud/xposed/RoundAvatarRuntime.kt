package com.luckycry.blackearstud.xposed

import android.app.Application
import android.app.Notification
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.ImageView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Executable
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Parent must enforce the official WeChat 8.0.80/3220 ARM64/main-process gate.
 * Verified native avatar drawables are clipped at their final draw boundary, so
 * already-created/cached/default avatars do not depend on a radius setter firing.
 * o1 is the legacy avatar base; v/z inherit its draw, x overrides it, tv1.e is
 * the async worker. Unknown subclasses are NOT matched by name/suffix.
 * No global ImageView/BitmapDrawable/Canvas hook, view outline mutation, bitmap
 * setter hook, image fetching or asynchronous chains. Only the drawable's image
 * pixels are clipped, not sibling red dots, status decoration or view background.
 * Finder recommendation covers/previews and generic discovery icons are not
 * proven avatars and intentionally remain untouched. No all-screens guarantee.
 *
 * Notification coverage is deliberately partial: public Builder.setLargeIcon
 * Bitmap and (API28+) TYPE_BITMAP Icon inputs only. Already-built Notifications,
 * smallIcon, adaptive/URI/resource/data Icons, Person and RemoteViews stay native.
 * This does NOT promise every notification/SystemUI avatar will be rounded. In
 * particular no hidden Icon.getBitmap API or URI loading is used.
 */
internal class RoundAvatarRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val reported = ConcurrentHashMap.newKeySet<String>()
    // Both keys and values are weak: neither source nor rendered pixels are
    // retained by the module. Output->output entries avoid rounding our output
    // again when the native Builder implementation delegates/reuses it.
    private val cache = WeakHashMap<Bitmap, WeakReference<Bitmap>>()
    private val circlePath = ThreadLocal<Path>()

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        if (prefs == null) safeReport("avatar.preferences_unavailable")
        // Independent installation is intentional. A missing/changed worker or
        // a rejected hook must not take away the other native/notification hooks.
        installOne("legacy") {
            val target = loader.loadClass("com.tencent.mm.pluginsdk.ui.u")
                .getDeclaredMethod("b", ImageView::class.java, String::class.java,
                    Float::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            check(target.returnType == Void.TYPE && Modifier.isPublic(target.modifiers) &&
                Modifier.isStatic(target.modifiers))
            hookRadius(target, 2, -1, "blackearstud.avatar.legacy")
        }
        installOne("worker_constructor") {
            val worker = loader.loadClass("tv1.e")
            check(BitmapDrawable::class.java.isAssignableFrom(worker))
            // Queried from official cache/cache.dxc2, class_methods Lat1/e;.
            // This APK's actual complete marker name is kotlin.jvm.internal.j,
            // NOT the unobfuscated DefaultConstructorMarker. Do not suffix-match.
            val types = CONSTRUCTOR_TYPES.map { exactType(loader, it) }.toTypedArray()
            val constructor = worker.getDeclaredConstructor(*types)
            check(constructor.parameterTypes.map { it.name } == CONSTRUCTOR_TYPES)
            hookRadius(constructor, 2, 5, "blackearstud.avatar.worker_constructor")
        }
        installOne("worker_update") {
            val worker = loader.loadClass("tv1.e")
            check(BitmapDrawable::class.java.isAssignableFrom(worker))
            val types = UPDATE_TYPES.map { exactType(loader, it) }.toTypedArray()
            val target = worker.getDeclaredMethod("c", *types)
            check(target.parameterTypes.map { it.name } == UPDATE_TYPES &&
                target.returnType == Void.TYPE && Modifier.isStatic(target.modifiers))
            hookRadius(target, 3, 6, "blackearstud.avatar.worker_update")
        }
        for (name in listOf("com.tencent.mm.pluginsdk.ui.q1", "com.tencent.mm.pluginsdk.ui.x", "tv1.e")) {
            installOne("draw_${name.substringAfterLast('.')}") { hookAvatarDraw(loader, name) }
        }
        installOne("notification_bitmap") {
            val setter = Notification.Builder::class.java.getDeclaredMethod("setLargeIcon", Bitmap::class.java)
            api.hook(setter).setId("blackearstud.avatar.notification_bitmap").intercept { chain ->
                if (!enabled()) return@intercept chain.proceed()
                val args = chain.args
                val source = args.singleOrNull() as? Bitmap ?: return@intercept chain.proceed()
                val output = round(source)
                if (output === source) return@intercept chain.proceed()
                // No catch around proceed: downstream failures propagate exactly
                // once, and must never trigger a retry of the original method.
                chain.proceed(args.toTypedArray().also { it[0] = output })
            }
        }
        if (Build.VERSION.SDK_INT >= 28) installOne("notification_icon_bitmap") {
            val setter = Notification.Builder::class.java.getDeclaredMethod("setLargeIcon", Icon::class.java)
            api.hook(setter).setId("blackearstud.avatar.notification_icon_bitmap").intercept { chain ->
                if (!enabled() || Build.VERSION.SDK_INT < 28) return@intercept chain.proceed()
                val args = chain.args
                val source = args.singleOrNull() as? Icon ?: return@intercept chain.proceed()
                val replacement = roundBitmapIcon(source)
                if (replacement === source) return@intercept chain.proceed()
                // Keep downstream exceptions outside transformation fail-open.
                chain.proceed(args.toTypedArray().also { it[0] = replacement })
            }
        }
    }

    /**
     * APK classes12.dex: o1.draw directly paints the provider's avatar bitmap;
     * x.draw and tv1.e.draw have separate caches/defaults and override that draw.
     * w.Fj/Gj branches to u/x OR zs1.s/tv1.e; masking only the old setter misses
     * already-bound drawables and base-avatar paths. Bounds, not Canvas dimensions,
     * identify this drawable's rectangle (Canvas can be the entire window).
     */
    private fun hookAvatarDraw(loader: ClassLoader, name: String) {
        val owner = loader.loadClass(name)
        check(Drawable::class.java.isAssignableFrom(owner))
        val draw = owner.getDeclaredMethod("draw", Canvas::class.java)
        check(draw.returnType == Void.TYPE && !Modifier.isStatic(draw.modifiers))
        api.hook(draw).setId("blackearstud.avatar.draw.${name.substringAfterLast('.')}").intercept { chain ->
            if (!enabled()) return@intercept chain.proceed()
            val drawable = chain.thisObject as? Drawable
            val canvas = chain.args.singleOrNull() as? Canvas
            // Do not extend this to every BitmapDrawable or arbitrary o1 subclass:
            // these exact APK classes have been verified as avatar-only paths.
            if (drawable == null || drawable.javaClass.name !in AVATAR_DRAWABLES || canvas == null) {
                return@intercept chain.proceed()
            }
            var saved: Int? = null
            var clipped = false
            try {
                val bounds = drawable.bounds
                val width = bounds.width().toFloat()
                val height = bounds.height().toFloat()
                if (width > 0f && height > 0f && width <= MAX_AXIS && height <= MAX_AXIS) {
                    val path = circlePath.get() ?: Path().also(circlePath::set)
                    path.reset()
                    path.addCircle(bounds.left + width / 2f, bounds.top + height / 2f,
                        minOf(width, height) / 2f, Path.Direction.CW)
                    saved = canvas.save()
                    canvas.clipPath(path)
                    clipped = true
                    RuntimeDiagnostics.hit("avatar.draw.applied")
                    safeReport("avatar.draw.${name.substringAfterLast('.')}.applied")
                }
            } catch (error: Throwable) {
                safeReport("avatar.draw_clip_failed", error)
                if (saved != null) {
                    try { canvas.restoreToCount(saved) } catch (restore: Throwable) { safeReport("avatar.draw_restore_failed", restore) }
                    saved = null
                }
            }
            // Original call/throw is outside the inspection catch: NEVER replay it.
            try {
                chain.proceed()
            } finally {
                if (saved != null) {
                    try { canvas.restoreToCount(saved) } catch (error: Throwable) { safeReport("avatar.draw_restore_failed", error) }
                }
                if (!clipped) RuntimeDiagnostics.hit("avatar.draw.skipped")
            }
        }
    }

    /** API28 public methods only; type-check BEFORE loadDrawable prevents I/O. */
    private fun roundBitmapIcon(source: Icon): Icon {
        if (Build.VERSION.SDK_INT < 28) return source
        return try {
            // Never load resource, URI, data or adaptive Icons. TYPE_BITMAP
            // already owns pixels; public loadDrawable just wraps those pixels.
            if (source.type != Icon.TYPE_BITMAP) return source
            val bitmap = (source.loadDrawable(host) as? BitmapDrawable)?.bitmap ?: return source
            val output = round(bitmap)
            if (output === bitmap) source else Icon.createWithBitmap(output)
        } catch (error: Throwable) {
            safeReport("avatar.notification_icon_bitmap_failed", error)
            source
        }
    }

    private fun hookRadius(member: Executable, radius: Int, mask: Int, id: String) {
        member.isAccessible = true
        api.hook(member).setId(id).intercept { chain ->
            if (!enabled()) return@intercept chain.proceed()
            val args = chain.args
            if (args.size != member.parameterCount || args[radius] !is Float ||
                (mask >= 0 && args[mask] !is Int)) return@intercept chain.proceed()
            val copy = args.toTypedArray()
            copy[radius] = RADIUS
            // Bit 0x4 selects the radius default in both synthetic native ABIs.
            if (mask >= 0) copy[mask] = (args[mask] as Int) and 0x4.inv()
            chain.proceed(copy)
        }
    }

    private fun exactType(loader: ClassLoader, name: String): Class<*> = when (name) {
        "float" -> Float::class.javaPrimitiveType!!
        "boolean" -> Boolean::class.javaPrimitiveType!!
        "int" -> Int::class.javaPrimitiveType!!
        else -> loader.loadClass(name).also { check(it.name == name) }
    }

    private fun installOne(stage: String, action: () -> Unit) {
        try {
            action()
            safeReport("avatar.${stage}_installed")
        } catch (error: Throwable) {
            safeReport("avatar.${stage}_install_failed", error)
        }
    }

    private fun round(source: Bitmap): Bitmap {
        try {
            if (source.isRecycled) return source
            val width = source.width
            val height = source.height
            if (width <= 0 || height <= 0 || width > MAX_AXIS || height > MAX_AXIS ||
                width.toLong() * height > MAX_PIXELS) return source
            synchronized(cache) {
                cache[source]?.get()?.takeUnless { it.isRecycled }?.let { return it }
            }
            // Pixel allocation/drawing happens outside the small cache lock.
            // Concurrent first callers may render twice, but no chain escapes.
            val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            output.density = source.density
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            val radius = minOf(width, height) * RADIUS
            // A rectangle rounded with radius=min/2 is still a pill. A centered
            // circle leaves transparent margins for non-square notification inputs.
            Canvas(output).drawCircle(width / 2f, height / 2f, radius, paint)
            synchronized(cache) {
                remember(source, output)
            }
            // Never recycle a caller's bitmap (including cache evictions).
            return output
        } catch (error: Throwable) {
            safeReport("avatar.notification_bitmap_failed", error)
            return source
        }
    }

    /** Caller holds cache monitor. Bounded even while callers keep sources alive. */
    private fun remember(source: Bitmap, output: Bitmap) {
        // Reserve the pair together. Evicting between these two puts could
        // randomly evict the just-inserted source from WeakHashMap iteration.
        while (cache.size > MAX_CACHE_ENTRIES - 2) {
            val entries = cache.entries.iterator()
            if (!entries.hasNext()) break
            entries.next()
            entries.remove()
        }
        cache[source] = WeakReference(output)
        cache[output] = WeakReference(output)
    }

    private fun enabled(): Boolean = try {
        prefs?.getBoolean(KEY, false) == true
    } catch (error: Throwable) {
        safeReport("avatar.preferences_failed", error)
        false
    }

    private fun safeReport(stage: String, error: Throwable? = null) {
        if (!reported.add(stage)) return
        try {
            // Fixed stage plus type only: never forward host messages, causes,
            // stacks, usernames, URI strings or bitmap metadata to diagnostics.
            report(if (error == null) stage else "$stage type=${error.javaClass.name}", null)
        } catch (_: Throwable) { /* A diagnostics sink must not break host calls. */ }
    }

    companion object {
        private const val KEY = "round_avatar_enabled"
        private const val RADIUS = 0.5f
        private val AVATAR_DRAWABLES = setOf("com.tencent.mm.pluginsdk.ui.q1", "com.tencent.mm.pluginsdk.ui.v",
            "com.tencent.mm.pluginsdk.ui.z", "com.tencent.mm.pluginsdk.ui.x", "tv1.e")
        private const val MAX_AXIS = 4096
        private const val MAX_PIXELS = 4_000_000L
        private const val MAX_CACHE_ENTRIES = 24
        private val CONSTRUCTOR_TYPES = listOf(
            "com.tencent.mm.sdk.coroutines.LifecycleScope", "java.lang.String", "float", "boolean",
            "java.lang.String", "int", "kotlin.jvm.internal.j"
        )
        private val UPDATE_TYPES = listOf("tv1.e") + CONSTRUCTOR_TYPES.dropLast(1) + "java.lang.Object"
    }
}
