package com.luckycry.blackearstud.xposed

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.InputStream
import java.math.BigDecimal
import java.util.Locale

/** WeChat 8.0.80. Worker-thread snapshot; no retained account, wallet or bitmap references. */
internal class DrawerIdentity(private val host: Application, private val loader: ClassLoader) {
    data class Profile(val name: String?, val id: String?, val avatar: Bitmap?, val status: String?, val balance: String?) {
        override fun toString() = "Profile(redacted)"
    }

    private val empty = Profile(null, null, null, null, null)

    fun read(): Profile {
        if (host.packageName != "com.tencent.mm") return empty
        return runCatching {
            val kernel = loader.loadClass("zp0.j1")
            val account = loader.loadClass("w41.z1")
            val ready = kernel.getMethod("a")
            val storage = kernel.getMethod("x")
            val self = account.getMethod("u")
            if (ready.invoke(null) != true) return empty
            val session = storage.invoke(null) ?: return empty
            val db = session.field("f") ?: return empty
            val user = self.invoke(null).text() ?: return empty
            val name = runCatching { account.getMethod("m").invoke(null).text() }.getOrNull()
            val avatar = runCatching { avatar(user) }.getOrNull()
            val status = runCatching { status(user) }.getOrNull()
            val money = runCatching { visibleBalance(session, db) }.getOrNull()
            // A logout or a switch during the VFS read invalidates the complete snapshot.
            if (ready.invoke(null) != true || storage.invoke(null) !== session ||
                session.field("f") !== db || self.invoke(null) != user) return empty
            Profile(name, user, avatar, status, money)
        }.getOrDefault(empty)
    }

    private fun Any.field(key: String): Any? = javaClass.getField(key).get(this)
    private fun Any?.text(): String? = (this as? String)?.takeIf { it.isNotBlank() }

    private fun avatar(user: String): Bitmap? {
        // Build only the current account's own VFS names. The normal avatar loader can fetch on miss.
        val pathFor = loader.loadClass("com.tencent.mm.modelavatar.y").getMethod(
            "d", StringBuilder::class.java, String::class.java, java.lang.Boolean.TYPE
        )
        val open = loader.loadClass("com.tencent.mm.vfs.z6").getMethod("E", String::class.java)
        for (hd in listOf(false, true)) {
            val path = StringBuilder("wcf://avatar/")
            pathFor.invoke(null, path, user, hd)
            val file = path.toString()
            fun decode(options: BitmapFactory.Options): Bitmap? {
                val input = open.invoke(null, file) as? InputStream ?: return null
                return input.use { BitmapFactory.decodeStream(it, null, options) }
            }
            val result = runCatching {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                decode(options)
                val side = maxOf(options.outWidth, options.outHeight)
                if (side !in 1..8192 || minOf(options.outWidth, options.outHeight) < 1) return@runCatching null
                options.inJustDecodeBounds = false
                options.inSampleSize = 1
                while (side / options.inSampleSize > 320) options.inSampleSize *= 2
                decode(options)
            }.getOrNull()
            if (result != null) return result
        }
        return null
    }

    private fun status(user: String): String? {
        // Query the one in-memory entry only. The full storage accessor schedules work on a miss.
        val entries = loader.loadClass("zq4.x").getField("b").get(null) as? Map<*, *> ?: return null
        val record = entries[user]?.field("b") ?: return null
        if (record.field("field_UserName") != user || record.field("field_StatusID").text() == null) return null
        val expiry = record.field("field_ExpireTime") as? Int ?: return null
        if (expiry.toLong() <= System.currentTimeMillis() / 1000L) return null
        val bytes = record.field("field_TopicInfo") as? ByteArray ?: return null
        if (bytes.size !in 1..65536) return null
        // Decode into our own topic object, not the live status wrapper. Never substitute the post body.
        val type = loader.loadClass("yr4.o0")
        val topic = type.getConstructor().newInstance()
        type.getMethod("parseFrom", ByteArray::class.java).invoke(topic, bytes)
        topic.field("i").text()?.let { return it }
        val icon = topic.field("e").text() ?: return null
        val catalogue = loader.loadClass("ks4.q0").getField("e").get(null) ?: return null
        val labels = loader.loadClass("ks4.r0")
        val item = labels.getMethod("d", catalogue.javaClass, String::class.java)
            .invoke(null, catalogue, icon) ?: return null
        return labels.getMethod("c", item.javaClass).invoke(null, item).text()
    }

    private fun visibleBalance(session: Any, db: Any): String? {
        // Mirror MallIndexUIv2's hide/show decisions, including its separate masked-text branch.
        val settings = session.javaClass.getMethod("c").invoke(session) ?: return null
        val options = settings.javaClass.getMethod("m", Integer.TYPE, Any::class.java)
            .invoke(settings, 0x30034, null) as? Int ?: return null
        if ((options and 0x4000) != 0 || (options and 0x400000) == 0) return null
        val keys = loader.loadClass("com.tencent.mm.storage.u3")
        val visibility = keys.getField("Gj").get(null) as? Enum<*> ?: return null
        if (visibility.name != "USERINFO_WALLET_BALANCE_SHOW_INT") return null
        if (settings.javaClass.getMethod("n", keys, Any::class.java).invoke(settings, visibility, null) != 0) return null

        // Do not initialize a payment service, invoke a cache loader, or query the wallet database.
        val registry = loader.loadClass("fi5.n0").getField("b").get(null) ?: return null
        val services = loader.loadClass("fi5.y").getField("a").get(registry) as? Map<*, *> ?: return null
        val plugin = services[loader.loadClass("com.tencent.mm.plugin.wxpay.api.IPluginWxPay")] ?: return null
        if (plugin.javaClass.name != "com.tencent.mm.plugin.wxpay.g") return null
        val wallet = plugin.field("f")?.field("a") ?: return null
        if (wallet.javaClass.name != "com.tencent.mm.wallet_core.model.j1" || wallet.field("d") !== db) return null
        val cache = wallet.field("e") ?: return null
        // Native walletcache strips the trailing _SYNC. Use precisely that one key, under its LRU lock.
        val fen = synchronized(cache) {
            (cache.field("a") as? Map<*, *>)?.get("USERINFO_NEW_BALANCE_LONG") as? Long
        } ?: return null
        if (fen < 0L) return null
        return String.format(Locale.US, "¥ %,.2f", BigDecimal.valueOf(fen, 2))
    }
}
