package com.luckycry.blackearstud.xposed

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.NinePatch
import com.luckycry.blackearstud.core.WechatThemeArchive
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Strictly whitelisted visual data; legacy menu/actions/scripts are never interpreted. */
internal object WechatThemePackage {
    data class Decoded(val snapshot: WechatThemeSnapshot, val effects: List<String>, val unsupported: List<String>)
    fun decode(file: File, revision: Long): Decoded {
        val archive = WechatThemeArchive.read(file)
        val config = JSONObject(archive.settings)
        val effects = ArrayList<String>()
        val unsupported = linkedSetOf<String>()
        val images = linkedMapOf<String, Bitmap>()
        var pixelBudget = 0L
        fun flag(key: String): Boolean = if (!config.has(key)) false else {
            require(config.get(key) is Boolean) { "Invalid theme switch" }; config.getBoolean(key)
        }
        fun color(value: String): Int {
            val hex = value.removePrefix("#")
            require(hex.matches(Regex("[a-fA-F0-9]{6}([a-fA-F0-9]{2})?"))) { "Invalid theme colour" }
            return Color.parseColor("#$hex")
        }
        fun image(bytes: ByteArray, large: Boolean): Bitmap {
            val png = bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(-119,80,78,71,13,10,26,10))
            val jpeg = bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
            require(png || jpeg) { "Only static PNG and JPEG images are supported" }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outWidth in 1..8192 && bounds.outHeight in 1..8192 &&
                bounds.outWidth.toLong() * bounds.outHeight <= 24_000_000) { "Image dimensions rejected" }
            var sample = 1
            if (large) while (bounds.outWidth.toLong() * bounds.outHeight / sample / sample > 2_500_000) sample *= 2
            else require(bounds.outWidth <= 1024 && bounds.outHeight <= 1024) { "Bubble dimensions rejected" }
            val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888; inScaled = false }))
            pixelBudget += bitmap.width.toLong() * bitmap.height
            require(pixelBudget <= 12_000_000) { "Theme pixel budget rejected" }
            return bitmap
        }
        for ((key, tab, title) in listOf(
            Triple("MainFragmentBackground", "main", "聊天主页背景"), Triple("ContactFragmentBackground", "contacts", "通讯录背景"),
            Triple("DiscoverFragmentBackground", "discover", "发现背景"), Triple("MeFragmentBackground", "me", "我的背景"))) {
            if (!flag(key + "Enable")) continue
            val list = config.getJSONArray(key)
            require(list.length() <= 32) { "Too many background candidates" }
            var selected: JSONObject? = null
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                require(item.get("e") is Boolean) { "Invalid image switch" }
                if (item.getBoolean("e") && selected == null) selected = item
            }
            val selectedImage = selected ?: continue
            val source = archive.image("images", selectedImage.getString("p"))
            if (source == null) { unsupported += "$title：素材缺失"; continue }
            val original = image(source, true)
            val overlay = color(selectedImage.optString("c", "#00000000"))
            val bitmap = if (Color.alpha(overlay) == 0) original else original.copy(Bitmap.Config.ARGB_8888, true).also {
                Canvas(it).drawColor(overlay)
            }
            if (selectedImage.optInt("b", 0) != 0) unsupported += "$title：暂不支持模糊，使用原图"
            images[tab] = bitmap; effects += title
        }
        fun bubble(name: String, title: String): Pair<Bitmap, ByteArray>? {
            val bytes = archive.image("images", name)
            if (bytes == null) { unsupported += "$title：素材缺失"; return null }
            return try { compileNinePatch(image(bytes, false)) } catch (_: IllegalArgumentException) {
                unsupported += "$title：不支持的九宫格边线"; null
            }
        }
        val bubbles = if (flag("ChangeChatBubble")) {
            val left = bubble("left_bubble.9.png", "接收气泡")
            val right = bubble("right_bubble.9.png", "发送气泡")
            if (left != null || right != null) effects += "普通文字消息气泡"
            left to right
        } else null to null
        val textEnabled = flag("ChangeChatTextColor")
        val leftColor = if (textEnabled) color(config.getString("ChatTextColorLeft")) else null
        val rightColor = if (textEnabled) color(config.getString("ChatTextColorRight")) else null
        if (textEnabled) effects += "普通文字消息颜色"
        val optional = mapOf("HideBottomTabLabel" to "隐藏底栏文字", "ChangeBottomTabColor" to "底栏配色",
            "SplashImageEnable" to "启动图", "DrawerEnable" to "侧边抽屉", "FloatingActionButtonEnable" to "悬浮快捷动作",
            "TabLayoutEnable" to "旧版自定义导航", "UseRoundAvatar" to "包内圆头像开关（请使用模块原有圆形头像功能）",
            "ChangeActionBarColor" to "顶部栏配色", "HideActionBar" to "隐藏顶部栏")
        for ((key, title) in optional) if (flag(key)) unsupported += title
        unsupported += "聊天主页/通讯录的部分原生行可能遮挡背景，暂不保证整页透图"
        unsupported += "输入栏图标、旧版菜单及未适配字段不应用"
        require(effects.isNotEmpty()) { "Theme has no supported visual effects" }
        return Decoded(WechatThemeSnapshot(revision, archive.name, images.toMap(), bubbles.first?.first, bubbles.second?.first,
            leftColor, rightColor, bubbles.first?.second, bubbles.second?.second), effects.toList(), unsupported.toList())
    }

    /** Raw Android .9.png: strip its one-pixel markers and compile a single-run chunk. */
    private fun compileNinePatch(raw: Bitmap): Pair<Bitmap, ByteArray> {
        require(raw.width in 3..1024 && raw.height in 3..1024) { "Invalid nine-patch size" }
        fun marker(pixel: Int): Boolean {
            require(Color.alpha(pixel) == 0 || pixel == Color.BLACK) { "Invalid nine-patch border" }
            return pixel == Color.BLACK
        }
        fun run(count: Int, pixel: (Int) -> Int): Pair<Int, Int> {
            val flags = (1 until count - 1).map { marker(pixel(it)) }
            val first = flags.indexOfFirst { it }; val last = flags.indexOfLast { it }
            require(first >= 0 && (first..last).all { flags[it] }) { "Unsupported stretch runs" }
            return first to (last + 1)
        }
        for ((x,y) in listOf(0 to 0,0 to raw.height-1,raw.width-1 to 0,raw.width-1 to raw.height-1))
            require(Color.alpha(raw.getPixel(x,y)) == 0) { "Invalid nine-patch corner" }
        val x = run(raw.width) { raw.getPixel(it, 0) }
        val y = run(raw.height) { raw.getPixel(0, it) }
        val horizontal = run(raw.width) { raw.getPixel(it, raw.height - 1) }
        val vertical = run(raw.height) { raw.getPixel(raw.width - 1, it) }
        val bitmap = Bitmap.createBitmap(raw, 1, 1, raw.width - 2, raw.height - 2)
        val chunk = ByteBuffer.allocate(84).order(ByteOrder.nativeOrder()).apply {
            put(1.toByte()); put(2.toByte()); put(2.toByte()); put(9.toByte()); putInt(0); putInt(0)
            putInt(horizontal.first); putInt(bitmap.width - horizontal.second)
            putInt(vertical.first); putInt(bitmap.height - vertical.second); putInt(0)
            putInt(x.first); putInt(x.second); putInt(y.first); putInt(y.second)
            repeat(9) { putInt(1) }
        }.array()
        require(NinePatch.isNinePatchChunk(chunk)) { "Invalid compiled nine-patch" }
        return bitmap to chunk
    }
}
