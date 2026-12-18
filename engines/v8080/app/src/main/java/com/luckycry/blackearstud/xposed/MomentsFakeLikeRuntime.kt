package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import com.luckycry.blackearstud.core.MomentsFakeLikeRules
import io.github.libxposed.api.XposedInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.Base64
import java.util.LinkedList
import java.util.WeakHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Local simulation. Only the SNS presentation factory gets a cloned protobuf; native records/like APIs are untouched. */
internal class MomentsFakeLikeRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val report: (String, Throwable?) -> Unit
) {
    private val installed = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val worker = ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, ArrayBlockingQueue(8),
        { r -> Thread(r, "BlackEarStud-moments-local-likes").apply { isDaemon = true } }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    private val lock = Any()
    private val entries = LinkedHashMap<String, Saved>()
    private var disk: SharedPreferences? = null
    private var loaded = false
    private lateinit var native: Native
    private lateinit var loader: ClassLoader
    @Volatile private var uiRefresh: MomentsFakeLikeUiRefresh? = null
    private val pending = ThreadLocal<ArrayDeque<Target?>>()
    private val menus = WeakHashMap<MenuItem, MenuBinding>() // main-thread only; value has only a weak self-identity
    private val handled = WeakHashMap<MenuItem, WeakReference<MenuItem>>()
    private data class Target(val account: String, val post: Long, val owner: WeakReference<Activity>)
    private data class MenuBinding(val item: WeakReference<MenuItem>, val target: Target)
    private data class Saved(val at: Long, val likes: List<MomentsFakeLikeRules.Like>)

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        this.loader = loader
        val handles = ArrayList<XposedInterface.HookHandle>()
        try {
            native = Native(loader)
            // Factory turns LikeUserList into the display-only ou.U wrapper. Never hook parser/getter/storage writes.
            handles += api.hook(native.render).setId("blackearstud.moments.fake_like.presentation").intercept { chain ->
                val replacement = if (enabled()) runCatching { merge(chain.args) }.onFailure { fail("merge", it) }.getOrNull() else null
                if (replacement == null) chain.proceed() else chain.proceed(chain.args.toTypedArray().also { it[1] = replacement })
            }
            handles += api.hook(native.bindSelected).setId("blackearstud.moments.fake_like.selected").intercept { chain ->
                val result = chain.proceed()
                val stack = pending.get()
                if (stack != null && stack.isNotEmpty()) runCatching {
                    val activity = native.selectedActivity.get(chain.thisObject) as? Activity
                    val local = chain.args.getOrNull(1) as? String
                    if (activity != null && !activity.isFinishing && !activity.isDestroyed && !local.isNullOrBlank()) {
                        val info = native.byLocal.invoke(native.storage.invoke(null), local)
                        if (info != null && native.isAd.invoke(info) != true) {
                            val account = account()
                            val post = native.post.getLong(info)
                            if (MomentsFakeLikeRules.id(account) && post != 0L) {
                                stack.removeLast(); stack.addLast(Target(hash(account), post, WeakReference(activity)))
                            }
                        }
                    }
                }.onFailure { fail("selected", it) }
                result
            }
            handles += api.hook(native.createMenu).setId("blackearstud.moments.fake_like.menu").intercept { chain ->
                if (!enabled() || bool(HIDE)) return@intercept chain.proceed()
                val stack = pending.get() ?: ArrayDeque<Target?>().also(pending::set)
                stack.addLast(null)
                val result = try { chain.proceed() } catch (error: Throwable) {
                    stack.removeLast(); if (stack.isEmpty()) pending.remove(); throw error
                }
                val target = stack.removeLast(); if (stack.isEmpty()) pending.remove()
                if (target != null) runCatching {
                    val menu = chain.args.getOrNull(0) as? ContextMenu
                    if (menu != null && menu.findItem(MENU_ID) == null && current(target)) {
                        val item = menu.add(0, MENU_ID, 20, title())
                        menus[item] = MenuBinding(WeakReference(item), target)
                        // Native menu dispatch supports MenuItem listeners; exact identity remains our authority.
                        item.setOnMenuItemClickListener { clicked -> consume(clicked) }
                    }
                }.onFailure { fail("menu", it) }
                result
            }
            handles += api.hook(native.click).setId("blackearstud.moments.fake_like.click").intercept { chain ->
                val item = chain.args.getOrNull(0) as? MenuItem
                if (item != null && consume(item)) null else chain.proceed()
            }
            installImprove(loader, handles)
            try { uiRefresh = MomentsFakeLikeUiRefresh(loader, ::enabled, ::account, ::hit, report) }
            catch (error: Throwable) { fail("ui_install", error) }
            enqueue {
                synchronized(lock) { ensureLoaded() }
                refreshSaved()
            }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() } }
            installed.set(false)
            throw error
        }
        safeReport("moments_fake_like.installed.presentation_only")
    }

    /** Synchronous IO action. Only current-account module metadata is removed; real likes remain byte-for-byte native. */
    fun clearLocalLikes(): Boolean = try {
        val currentAccount = account()
        if (!MomentsFakeLikeRules.id(currentAccount)) return false
        val prefix = hash(currentAccount) + ":"
        val removed = synchronized(lock) {
            ensureLoaded()
            if (account() != currentAccount) return false
            val raw = disk ?: return false
            val keys = entries.keys.filter { it.startsWith(prefix) }
            val edit = raw.edit(); keys.forEach(edit::remove)
            if (!edit.commit()) return false
            keys.forEach(entries::remove)
            keys.mapNotNull { it.substringAfter(':').toLongOrNull() }
        }
        removed.forEach { requestRefresh(currentAccount, it) }
        true
    } catch (error: Exception) { fail("clear", error); false }

    private fun consume(item: MenuItem): Boolean {
        if (handled[item]?.get() === item) return true
        val binding = menus[item]?.takeIf { it.item.get() === item } ?: return false
        val target = binding.target
        menus.remove(item); handled[item] = WeakReference(item) // consume once, even if native dispatches again
        if (!enabled() || bool(HIDE) || !current(target)) return true
        val activity = target.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return true
        val include = bool(NONFRIENDS)
        if (bool(AUTO)) saveSelection(target, emptySet(), include, true)
        else MomentsContactPicker.show(activity, loader, saved(target).mapTo(linkedSetOf()) { it.id }, include) { selected ->
            if (current(target) && enabled()) saveSelection(target, selected, include, false)
        }
        return true
    }
    private fun saveSelection(target: Target, selected: Set<String>, include: Boolean, automatic: Boolean) {
        enqueue {
            if (!current(target) || !enabled()) return@enqueue
            val rawSelf = account()
            val candidates = MomentsContactPicker.load(loader, include)
            val wanted = MomentsFakeLikeRules.select(candidates, selected, excluded(), rawSelf, include,
                bool(RANDOM), automatic, int(COUNT, 10).coerceIn(1, 500))
            val success = synchronized(lock) {
                if (!current(target) || !enabled()) return@synchronized false
                ensureLoaded()
                val key = key(target.account, target.post)
                val next = LinkedHashMap(entries)
                if (wanted.isEmpty()) next.remove(key) else next[key] = Saved(System.currentTimeMillis(), wanted)
                trim(next)
                val raw = disk ?: return@synchronized false
                val edit = raw.edit()
                (entries.keys - next.keys).forEach(edit::remove)
                if (key in next) edit.putString(key, encode(next.getValue(key))) else edit.remove(key)
                if (!edit.commit()) false else { entries.clear(); entries.putAll(next); true }
            }
            if (success && current(target)) requestRefresh(rawSelf, target.post)
            main.post {
                if (!current(target)) return@post
                target.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed }?.let {
                    Toast.makeText(it, if (success) "本机模拟名单已保存；仅本地显示，不会真实点赞" else "本机模拟保存失败，原名单未改变", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Improve reads R0's cached presentation tuples, not the legacy F0/ou.U result. */
    private fun installImprove(loader: ClassLoader, handles: MutableList<XposedInterface.HookHandle>) {
        try {
            val view = Improve(loader)
            handles += api.hook(view.likes).setId("blackearstud.moments.fake_like.improve").intercept { chain ->
                val original = chain.proceed() // native result/exception exactly once
                if (!enabled()) original else try { mergeImprove(view, chain.thisObject, original) ?: original }
                catch (error: Throwable) { fail("improve_merge", error); original }
            }
            // R0 is final and tiny. Invalidate only its six verified display consumers,
            // including the empty-list gate that creates the interaction container.
            for (caller in view.callers) try {
                if (!api.deoptimize(caller)) hit("improve_deopt_failed")
            } catch (error: Throwable) { fail("improve_deopt", error) }
            hit("improve_installed")
        } catch (error: Throwable) { fail("improve_install", error) }
    }

    private fun mergeImprove(view: Improve, model: Any?, original: Any?): Any? {
        if (model == null || !view.model.isInstance(model) || original == null || !view.list.isInstance(original)) return null
        val self = account()
        if (!MomentsFakeLikeRules.id(self) || view.ad.invoke(model) == true) return null
        val post = view.post.invoke(model) as? Long ?: return null
        val info = view.info.invoke(model) ?: return null
        if (post == 0L || !native.info.isInstance(info) || native.post.getLong(info) != post || native.isAd.invoke(info) == true) return null
        val owner = view.owner.invoke(model) as? String ?: return null
        if (owner.isBlank() || owner.length > 512 || view.recordOwner.get(info) != owner ||
            view.local.getInt(info) !in setOf(0, 2) || view.source.getInt(info) and (2 or 4 or 8 or 128) == 0) return null
        val fake = saved(Target(hash(self), post, WeakReference(null))).filter { it.friend || bool(NONFRIENDS) }
        if (fake.isEmpty()) return null
        val size = view.size.invoke(original) as Int
        if (size !in 0..5000) return null
        val tuples = ArrayList<Any>(size + fake.size)
        val real = HashSet<String>()
        for (index in 0 until size) {
            val tuple = view.get.invoke(original, index) ?: return null
            if (!view.tuple.isInstance(tuple)) return null
            val id = view.value.invoke(tuple, 0) as? String ?: return null
            tuples.add(tuple); real.add(id)
        }
        val added = MomentsFakeLikeRules.added(real, fake, excluded(), self)
        if (added.isEmpty()) return null
        for (like in added) tuples.add(checkNotNull(view.createTuple.invoke(null, like.id, like.name, "", "")))
        if (!enabled() || account() != self) return null
        // Never mutate the native wrapper, tuples, f2 lazy cache, a1(), or SnsInfo.
        return view.createList.newInstance(tuples, null).also { hit("improve_rendered") }
    }

    private fun requestRefresh(account: String, post: Long) {
        try { uiRefresh?.request(account, post) } catch (error: Throwable) { fail("ui_request", error) }
    }

    private fun refreshSaved() {
        val self = account()
        if (!MomentsFakeLikeRules.id(self) || !enabled()) return
        val prefix = hash(self) + ":"
        val posts = synchronized(lock) { entries.keys.filter { it.startsWith(prefix) }.mapNotNull { it.substringAfter(':').toLongOrNull() } }
        posts.forEach { requestRefresh(self, it) }
    }

    /** Exposed internally for semantic tests: all modifications land on a deep copy, never on native args/model/record. */
    internal fun merge(args: List<Any?>): Any? {
        if (!enabled()) return null
        if (args.size != 10 || !native.info.isInstance(args[0]) || !native.sns.isInstance(args[1])) return null
        val info = args[0] ?: return null
        if (native.isAd.invoke(info) == true) return null
        val post = native.post.getLong(info)
        val source = args[1] ?: return null
        if (post == 0L || native.protoId.getLong(source) != post) return null
        val self = account()
        if (!MomentsFakeLikeRules.id(self)) return null
        val target = Target(hash(self), post, WeakReference(null))
        val fake = saved(target).filter { it.friend || bool(NONFRIENDS) }
        if (fake.isEmpty()) return null
        val original = native.likes.get(source) as? List<*> ?: return null
        val real = original.mapNotNullTo(hashSetOf()) { node -> node?.takeIf(native.node::isInstance)?.let { native.username.get(it) as? String } }
        val added = MomentsFakeLikeRules.added(real, fake, excluded(), self)
        if (added.isEmpty()) return null
        val bytes = native.toBytes.invoke(source) as? ByteArray ?: return null
        if (bytes.size > 2_000_000) return null
        val copy = native.parse.invoke(native.sns.getConstructor().newInstance(), bytes.copyOf())
        check(native.sns.isInstance(copy) && copy !== source)
        @Suppress("UNCHECKED_CAST") val list = native.likes.get(copy) as? LinkedList<Any> ?: return null
        for (like in added) {
            val node = native.node.getConstructor().newInstance()
            native.username.set(node, like.id); native.nickname.set(node, like.name)
            native.nodeType.setInt(node, 1); native.nodeTime.setInt(node, (System.currentTimeMillis() / 1000).toInt())
            list.add(node)
        }
        native.likeCount.setInt(copy, (maxOf(native.likeCount.getInt(source), original.size).toLong() + added.size).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        native.listCount.setInt(copy, list.size)
        return copy
    }
    private fun saved(target: Target): List<MomentsFakeLikeRules.Like> = synchronized(lock) {
        val value = entries[key(target.account, target.post)] ?: return emptyList()
        if (System.currentTimeMillis() - value.at !in 0..TTL) emptyList() else value.likes.toList()
    }
    private fun ensureLoaded() {
        if (loaded) return
        val raw = host.getSharedPreferences("blackearstud.moments.fake_likes.v1", Context.MODE_PRIVATE)
        val parsed = LinkedHashMap<String, Saved>()
        for ((key, value) in raw.all.entries.take(MAX_POSTS * 2)) {
            if (!key.matches(Regex("[a-f0-9]{64}:-?[0-9]{1,20}"))) continue
            val entry = runCatching { decode(value as? String ?: "") }.getOrNull() ?: continue
            parsed[key] = entry
        }
        trim(parsed); disk = raw; entries.clear(); entries.putAll(parsed); loaded = true
    }
    private fun trim(values: LinkedHashMap<String, Saved>) {
        val now = System.currentTimeMillis()
        values.entries.removeIf { now - it.value.at !in 0..TTL }
        while (values.size > MAX_POSTS || values.values.sumOf { it.likes.size } > 10000)
            values.entries.minByOrNull { it.value.at }?.let { values.remove(it.key) }
    }
    private fun encode(saved: Saved): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeLong(saved.at); out.writeInt(saved.likes.size)
            saved.likes.forEach { out.writeUTF(it.id); out.writeUTF(it.name.take(128)); out.writeBoolean(it.friend) }
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray())
    }
    private fun decode(raw: String): Saved? {
        if (raw.length !in 1..400_000) return null
        DataInputStream(ByteArrayInputStream(Base64.getDecoder().decode(raw))).use { input ->
            val at = input.readLong(); val count = input.readInt()
            if (System.currentTimeMillis() - at !in 0..TTL || count !in 1..500) return null
            val likes = (0 until count).map {
                val id = input.readUTF(); val name = input.readUTF(); val friend = input.readBoolean()
                require(MomentsFakeLikeRules.id(id) && name.length <= 128)
                MomentsFakeLikeRules.Like(id, name, friend)
            }
            if (input.available() != 0 || likes.map { it.id }.toSet().size != likes.size) return null
            return Saved(at, likes)
        }
    }
    private fun current(target: Target) = runCatching { hash(account()) == target.account }.getOrDefault(false)
    private fun account(): String = native.self.invoke(null) as? String ?: ""
    private fun enabled() = bool(ENABLE)
    private fun bool(key: String) = runCatching { prefs?.getBoolean(key, false) == true }.getOrDefault(false)
    private fun int(key: String, default: Int) = runCatching { prefs?.getInt(key, default) ?: default }.getOrDefault(default)
    private fun excluded() = runCatching { prefs?.getString(EXCLUDED, "").orEmpty().lineSequence().take(512).toSet() }.getOrDefault(emptySet())
    private fun title() = runCatching { prefs?.getString(TITLE, "伪集赞[黑耳钉]").orEmpty().takeIf { it.length in 1..40 } ?: "伪集赞[黑耳钉]" }.getOrDefault("伪集赞[黑耳钉]")
    private fun enqueue(action: () -> Unit) {
        try { worker.execute { try { action() } catch (error: Throwable) { fail("worker", error) } } }
        catch (error: RuntimeException) { fail("queue", error) }
    }
    private fun fail(stage: String, error: Throwable) { if (warnings.add(stage)) safeReport("moments_fake_like.$stage type=${error.javaClass.name}") }
    private fun safeReport(code: String) { runCatching { report(code, null) } }
    private fun key(account: String, post: Long) = "$account:$post"
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun hit(stage: String) { if (warnings.add("hit:$stage")) safeReport("moments_fake_like.$stage") }

    private class Improve(loader: ClassLoader) {
        val model = loader.loadClass("cl4.p")
        val list = loader.loadClass("pv5.c")
        val tuple = loader.loadClass("vv5.j")
        val likes = model.getDeclaredMethod("R0").apply { check(returnType == list && !Modifier.isStatic(modifiers)) }
        val post = model.getMethod("x0").apply { check(returnType == Long::class.javaPrimitiveType) }
        val owner = model.getMethod("getUserName").apply { check(returnType == String::class.java) }
        val info = model.getDeclaredMethod("Y0").apply { check(returnType.name == "com.tencent.mm.plugin.sns.storage.SnsInfo") }
        val ad = model.getDeclaredMethod("isAd").apply { check(returnType == Boolean::class.javaPrimitiveType) }
        val recordOwner = loader.loadClass("lm.ua").getDeclaredField("field_userName").apply { check(type == String::class.java); isAccessible = true }
        val local = loader.loadClass("lm.ua").getDeclaredField("field_localFlag").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val source = loader.loadClass("lm.ua").getDeclaredField("field_sourceType").apply { check(type == Int::class.javaPrimitiveType); isAccessible = true }
        val size = list.getDeclaredMethod("b").apply { check(returnType == Int::class.javaPrimitiveType) }
        val get = list.getDeclaredMethod("a", Int::class.javaPrimitiveType).apply { check(returnType == Any::class.java) }
        val value = tuple.getDeclaredMethod("a", Int::class.javaPrimitiveType).apply { check(returnType == Any::class.java) }
        val createTuple = tuple.getDeclaredMethod("e", Any::class.java, Any::class.java, Any::class.java, Any::class.java).apply {
            check(Modifier.isStatic(modifiers) && returnType.name == "vv5.d")
        }
        val createList = list.getConstructor(List::class.java, loader.loadClass("pv5.b"))
        private val interaction = loader.loadClass("com.tencent.mm.plugin.sns.ui.improve.view.ImproveInteractionLayout")
        private val measure = loader.loadClass("yk4.d1")
        val callers: List<Method> = listOf(
            interaction.getDeclaredMethod("setupLikeLayout", model), interaction.getDeclaredMethod("setupDivider", model),
            loader.loadClass("yk4.o2").getDeclaredMethod("q"),
            measure.getDeclaredMethod("H", measure, loader.loadClass("qw5.s0"), loader.loadClass("el4.b"),
                Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, loader.loadClass("kotlin.coroutines.Continuation")),
            loader.loadClass("com.tencent.mm.plugin.sns.ui.improve.component.y0").getDeclaredMethod("h", loader.loadClass("qw5.s0"),
                loader.loadClass("qw5.c"), Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java),
            loader.loadClass("com.tencent.mm.plugin.sns.ui.wsfold.u0").getDeclaredMethod("h", loader.loadClass("qw5.s0"),
                loader.loadClass("qw5.c"), Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, List::class.java)
        )
    }

    private class Native(loader: ClassLoader) {
        val info = loader.loadClass("com.tencent.mm.plugin.sns.storage.SnsInfo")
        val sns = loader.loadClass("com.tencent.mm.protocal.protobuf.SnsObject")
        val node = loader.loadClass("gd5.mg6")
        val self = loader.loadClass("w41.z1").getDeclaredMethod("u").also { check(Modifier.isStatic(it.modifiers) && it.returnType == String::class.java) }
        val post = loader.loadClass("lm.ua").field("field_snsId", Long::class.javaPrimitiveType!!)
        val isAd = info.getDeclaredMethod("isAd").also { check(it.returnType == Boolean::class.javaPrimitiveType) }
        val protoId = sns.field("Id", Long::class.javaPrimitiveType!!)
        val likes = sns.field("LikeUserList", LinkedList::class.java)
        val likeCount = sns.field("LikeCount", Int::class.javaPrimitiveType!!)
        val listCount = sns.field("LikeUserListCount", Int::class.javaPrimitiveType!!)
        val username = node.field("d", String::class.java)
        val nickname = node.field("e", String::class.java)
        val nodeType = node.field("g", Int::class.javaPrimitiveType!!)
        val nodeTime = node.field("i", Int::class.javaPrimitiveType!!)
        val proto = loader.loadClass("com.tencent.mm.protobuf.f")
        val parse = proto.getMethod("parseFrom", ByteArray::class.java)
        val toBytes = proto.getMethod("toByteArray")
        val render = loader.loadClass("com.tencent.mm.plugin.sns.data.a1").getDeclaredMethod("F0", info, sns, Context::class.java,
            loader.loadClass("com.tencent.mm.plugin.sns.ui.bu"), Boolean::class.javaPrimitiveType, loader.loadClass("com.tencent.mm.storage.e8"),
            String::class.java, Map::class.java, Map::class.java, List::class.java).also {
            check(Modifier.isStatic(it.modifiers) && it.returnType.name == "com.tencent.mm.plugin.sns.ui.ou")
        }
        val selected = loader.loadClass("com.tencent.mm.plugin.sns.ui.listener.c")
        val selectedActivity = selected.field("h", Activity::class.java)
        val bindSelected = selected.getDeclaredMethod("e", View::class.java, String::class.java, loader.loadClass("com.tencent.mm.protocal.protobuf.TimeLineObject"))
        val createMenu = loader.loadClass("com.tencent.mm.plugin.sns.ui.listener.h1").getDeclaredMethod("onCreateContextMenu", ContextMenu::class.java, View::class.java, ContextMenu.ContextMenuInfo::class.java)
        val click = selected.getDeclaredMethod("onMMMenuItemSelected", MenuItem::class.java, Int::class.javaPrimitiveType)
        val storage = loader.loadClass("com.tencent.mm.plugin.sns.model.p4").getDeclaredMethod("mk")
        val byLocal = loader.loadClass("com.tencent.mm.plugin.sns.storage.f2").getDeclaredMethod("I2", String::class.java)
        init {
            check(bindSelected.returnType == Void.TYPE && createMenu.returnType == Void.TYPE && click.returnType == Void.TYPE)
            check(byLocal.returnType == info && storage.returnType.name == "com.tencent.mm.plugin.sns.storage.f2")
            check(parse.returnType == proto && toBytes.returnType == ByteArray::class.java)
        }
        private fun Class<*>.field(name: String, expected: Class<*>): Field = getDeclaredField(name).apply { check(type == expected); isAccessible = true }
    }
    companion object {
        private const val MENU_ID = 0x4245534c
        private const val ENABLE = "moments_fake_like_enabled"
        private const val NONFRIENDS = "moments_fake_use_nonfriends"
        private const val RANDOM = "moments_fake_random_order"
        private const val AUTO = "moments_fake_auto_select"
        private const val COUNT = "moments_fake_auto_count"
        private const val EXCLUDED = "moments_fake_excluded"
        private const val HIDE = "moments_fake_hide_menu"
        private const val TITLE = "moments_fake_menu_title"
        private const val MAX_POSTS = 128
        private const val TTL = 30L * 24 * 60 * 60 * 1000
    }
}
