package com.luckycry.blackearstud.xposed

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.NinePatch
import com.luckycry.blackearstud.core.WechatThemeClubArchive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bounded ThemeClub asset decoder. Only explicit assets/fields are interpreted; never scripts or menu actions. */
internal object WechatThemeClubPackage {
    private const val MAX_SOURCE_PIXELS = 24_000_000L
    private const val MAX_BACKGROUND_PIXELS = 3_000_000L
    private const val MAX_SMALL_PIXELS = 1_000_000L
    private const val MAX_PIXEL_BUDGET = 16_000_000L
    private const val MAX_BUBBLE_DIMENSION = 1024
    private const val MAX_ICON_DIMENSION = 1024
    private val PNG = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

    /** Reference-derived ThemeMuse drawable-name map; only named hits are replaced, unmatched resources stay native. */
    private val MAPPINGS = linkedMapOf(
        "ofm_group_chat_icon" to "home_top_add_group.png",
        "ofm_add_icon" to "home_top_add_friend.png",
        "ofm_qrcode_icon" to "home_top_add_scan.png",
        "receipt_payment_icon" to "home_top_add_pay.png",
        "panel_icon_pic" to "chat_open_photo.png",
        "panel_icon_camera" to "chat_open_camera.png",
        "panel_icon_multitalk" to "chat_open_mutiltalk.png",
        "panel_icon_voip" to "chat_open_video.png",
        "panel_icon_location" to "chat_open_location.png",
        "panel_icon_luckymoney" to "chat_open_redbag.png",
        "panel_icon_transfer" to "chat_open_transfer.png",
        "panel_icon_voiceinput" to "chat_open_voiceinput.png",
        "panel_icon_fav" to "chat_open_fav.png",
        "icons_filled_grouptool" to "chat_open_grouptool.png",
        "icons_outlined_continued_form" to "chat_open_jielong.png",
        "panel_icon_live" to "chat_open_live.png",
        "panel_icon_friendcard" to "chat_open_card.png",
        "panel_icon_file_explorer" to "chat_open_folder.png",
        "icon_music_filled" to "chat_open_music.png",
        "panel_icon_card" to "my_shop.png",
        "icons_filled_gift_chatting" to "find_shop.png",
        "icons_outlined_colorful_moment" to "find_pyq.png",
        "icons_outlined_finder_icon" to "find_video.png",
        "icons_outlined_float_window_on" to "find_live.png",
        "icons_outlined_scan" to "find_scan.png",
        "music_regular" to "find_listen.png",
        "icons_outlined_news" to "find_look.png",
        "icons_outlined_searchlogo" to "find_search.png",
        "icons_outlined_live_nearby" to "find_nearby.png",
        "icons_outlined_nearby" to "find_nearby.png",
        "icons_outlined_shop" to "find_shop.png",
        "icons_outlined_colorful_game" to "find_game.png",
        "icons_outlined_colorful_game_dark" to "find_game.png",
        "icons_outlined_miniprogram" to "find_miniprogram.png",
        "icons_outlined_wechatpay" to "my_wechatpay.png",
        "icons_outlined_colorful_favorites" to "my_favorites.png",
        "icons_outlined_colorful_favorites_dark" to "my_favorites.png",
        "icons_outlined_album" to "my_pyq.png",
        "icons_outlined_play" to "my_video.png",
        "icons_outlined_emoji" to "my_sticker.png",
        "icons_outlined_setting" to "my_setting.png",
        "square_biz_photo_regular_red" to "my_favorites.png",
        "icons_outlined_more" to "common_more.png",
        "icons_outlined_qrcode" to "my_qrcode.png",
        "icons_outlined_double_arrow_down" to "common_arrow.png",
        "outlined_arrow_down" to "common_arrow.png",
        "icons_filled_arrow" to "common_arrow.png",
        "icons_outlined_bellring_off" to "home_belloff.png",
        "ic_sex_male" to "common_male.png",
        "ic_sex_female" to "common_female.png",
        "friendactivity_refresh" to "pyq_top_refresh.png",
        "icons_filled_camera" to "pyq_top_camera.png",
        "icons_outlined_camera" to "pyq_top_camera.png",
        "icons_outlined_like" to "pyq_like.png",
        "icons_outlined_comment" to "pyq_comment.png",
        "friendactivity_comment_icon_normal" to "pyq_comment_dot.png",
        "friendactivity_comment_icon_pressed" to "pyq_comment_dot.png",
        "friendactivity_comment_icon_pressed_dark" to "pyq_comment_dot.png",
        "friendactivity_comment_icon_normal_dark" to "pyq_comment_dot.png",
        "arrow_left_regular" to "common_back.png",
        "icons_outlined_colorful_moment_dark" to "find_pyq.png",
        "chatfrom_voice_playing_f1" to "chat_voice_play_img1.png",
        "chatfrom_voice_playing_f2" to "chat_voice_play_img2.png",
        "chatfrom_voice_playing_f3" to "chat_voice_play_img3.png",
        "chatfrom_voice_playing_f1_dark" to "chat_voice_play_img1.png",
        "chatfrom_voice_playing_f2_dark" to "chat_voice_play_img2.png",
        "chatfrom_voice_playing_f3_dark" to "chat_voice_play_img3.png",
        "chatto_voice_playing_f1" to "chat_voice_play_right_img1.png",
        "chatto_voice_playing_f2" to "chat_voice_play_right_img2.png",
        "chatto_voice_playing_f3" to "chat_voice_play_right_img3.png",
        "chatto_voice_playing" to "chat_voice_play_right_img3.png",
        "icons_filled_share" to "chat_pop_icon_share.png",
        "icons_filled_volume_off" to "chat_pop_icon_volume_off.png",
        "icons_filled_volume_up" to "chat_pop_icon_volume_off.png",
        "icons_filled_otherapp" to "chat_pop_icon_otherapp.png",
        "icons_filled_allselect" to "chat_pop_icon_allselect.png",
        "icons_filled_copy" to "chat_pop_icon_copy.png",
        "icons_filled_ear" to "chat_pop_icon_ear.png",
        "icons_filled_favorites" to "chat_pop_icon_favorites.png",
        "icons_filled_quote" to "chat_pop_icon_quote.png",
        "icons_filled_delete" to "chat_pop_icon_delete.png",
        "icons_filled_multiple_choice" to "chat_pop_icon_mu_choice.png",
        "icons_filled_transfer_text" to "chat_pop_icon_transfer.png",
        "icons_filled_bell_ring_on" to "chat_pop_icon_ring_on.png",
        "icons_filled_translate" to "chat_pop_icon_translate.png",
        "icons_filled_search_logo" to "chat_pop_icon_search_logo.png",
        "icons_filled_pencil" to "chat_pop_icon_pencil.png",
        "icons_filled_addsticker" to "chat_pop_icon_addsticker.png",
        "icons_filled_othersticker" to "chat_pop_icon_othersticker.png",
        "icons_filled_makesticker" to "chat_pop_icon_makesticker.png",
        "icons_filled_sticker_album" to "chat_pop_icon_sticker_album.png",
        "icons_filled_previous" to "chat_pop_icon_previous.png",
        "icons_filled_eyes_off" to "chat_pop_icon_eyes_off.png",
        "icon_stick" to "chat_pop_icon_stick.png",
        "icon_unstick" to "chat_pop_icon_stick.png",
        "icons_filled_continued_form" to "chat_pop_icon_continued_form.png",
        "mall_pos_icon" to "chat_open_transfer.png",
        "mall_wallet_icon" to "my_shop.png",
        "actionbar_icon_dark_back_svg" to "common_back.png",
        "actionbar_icon_light_back_svg" to "common_back.png",
        "arrow_left_regular_svg" to "common_back.png",
        "actionbar_icon_dark_more_svg" to "common_more.png",
        "actionbar_icon_light_more_svg" to "common_more.png",
        "icons_filled_more" to "common_more.png",
        "icons_outlined_more2" to "common_more.png",
        "icons_outlined_listen" to "find_listen.png",
        "icons_outlined_sticker" to "my_sticker.png",
        // ThemeMuse identifies these contact-category resources by exact WeChat
        // entry names. Some host versions expose them as raw; c09 is the reviewed
        // g0 "New Friends" setter resource. Text rows and click feedback stay native.
        "default_chatroom" to "contact_group.png",
        "default_chatroom_box" to "contact_group.png",
        "default_contactlabel" to "contact_tag.png",
        "default_ipcall" to "contact_tag.png",
        "default_fmessage" to "contact_new_friend.png",
        "c09" to "contact_new_friend.png",
        "default_brand_contact" to "contact_public.png",
        "default_brand_contact_new" to "contact_public.png",
        "default_servicebrand_contact" to "contact_public.png"
    )

    private val BACKGROUNDS = listOf(
        Triple("main", "full_common_bg.png", "full_common_bg_dark.png"),
        Triple("contacts", "full_common_bg.png", "full_common_bg_dark.png"),
        Triple("discover", "full_common_bg.png", "full_common_bg_dark.png"),
        Triple("me", "full_common_bg.png", "full_common_bg_dark.png")
    )

    private val BUBBLES = listOf(
        Triple("接收气泡", "chat_bubble_left.9.png", "chat_bubble_left_dark.9.png"),
        Triple("发送气泡", "chat_bubble_right.9.png", "chat_bubble_right_dark.9.png")
    )
    private val ROW_ASSETS = listOf(
        "chat_hongbao_left.9.png", "chat_hongbao_left_dark.9.png",
        "chat_hongbao_right.9.png", "chat_hongbao_right_dark.9.png",
        "chat_red_small.png", "chat_red_small_dark.png",
        "chat_trans_small.png", "chat_trans_small_dark.png"
    )
    private val SURFACE_ASSETS = listOf(
        "full_chat_bg.png", "full_chat_bg_dark.png", "full_common_bg.png", "full_common_bg_dark.png",
        "home_top_bg.png", "home_top_bg_dark.png", "home_top_search.png", "home_top_add.png",
        "home_bottom_bg.png", "home_bottom_bg_dark.png",
        "home_bottom_first.png", "home_bottom_first_select.png",
        "home_bottom_second.png", "home_bottom_second_select.png",
        "home_bottom_third.png", "home_bottom_third_select.png",
        "home_bottom_four.png", "home_bottom_four_select.png",
        "chat_bottom_left_voice.png", "chat_bottom_right_emoji.png", "chat_bottom_right_add.png",
        "chat_bottom_left_voice_dark.png", "chat_bottom_right_emoji_dark.png", "chat_bottom_right_add_dark.png",
        "chat_text_big_bg.png", "chat_text_big_bg_dark.png",
        "chat_text_small_bg.9.png", "chat_text_small_bg_dark.9.png",
        "chat_voice_small.png", "chat_voice_small_dark.png",
        "chat_bottom_small_bg.png", "chat_bottom_small_bg_dark.png"
    )

    private data class Bubble(
        val dayBitmap: Bitmap, val dayChunk: ByteArray,
        val darkBitmap: Bitmap, val darkChunk: ByteArray
    )

    fun decode(file: File, revision: Long): WechatThemePackage.Decoded {
        val info = WechatThemeClubArchive.readInfo(file)
        val wanted = LinkedHashSet<String>()
        for ((_, day, dark) in BACKGROUNDS) { wanted += day; wanted += dark }
        for ((_, day, dark) in BUBBLES) { wanted += day; wanted += dark }
        wanted += ROW_ASSETS
        wanted += SURFACE_ASSETS
        for (asset in MAPPINGS.values) { wanted += asset; darkName(asset)?.let { wanted += it } }
        val assets = WechatThemeClubArchive.readAssets(file, wanted)
        val effects = ArrayList<String>()
        val unsupported = linkedSetOf<String>()
        var pixelBudget = 0L
        val decoded = HashMap<String, Bitmap?>()

        fun image(name: String, maxPixels: Long, maxDimension: Int? = null): Bitmap? {
            if (decoded.containsKey(name)) return decoded[name]
            if (name !in info.names) { decoded[name] = null; return null }
            val bytes = assets[name] ?: run { decoded[name] = null; return null }
            val bitmap = try { decodeImage(bytes, maxPixels, maxDimension) } catch (_: Throwable) { null }
            if (bitmap == null) {
                unsupported += "素材无法读取：$name"
                decoded[name] = null
                return null
            }
            val pixels = bitmap.width.toLong() * bitmap.height.toLong()
            if (pixels <= 0 || pixelBudget + pixels > MAX_PIXEL_BUDGET) {
                unsupported += "素材超出像素预算：$name"
                decoded[name] = null
                return null
            }
            pixelBudget += pixels
            decoded[name] = bitmap
            return bitmap
        }

        fun color(key: String): Int? {
            val value = info.fields[key] ?: return null
            val hex = value.trim().removePrefix("#")
            if (!hex.matches(Regex("[a-fA-F0-9]{6}([a-fA-F0-9]{2})?"))) {
                unsupported += "颜色格式不支持：$key"
                return null
            }
            return try { Color.parseColor("#$hex") } catch (_: Throwable) {
                unsupported += "颜色格式不支持：$key"; null
            }
        }

        fun dimensionDp(key: String): Int? {
            val raw = info.fields[key] ?: return null
            val value = raw.toIntOrNull()
            if (value == null || value !in 0..64) {
                unsupported += "尺寸字段格式不支持：$key"
                return null
            }
            return value
        }

        val backgrounds = LinkedHashMap<String, Bitmap>()
        val backgroundsDark = LinkedHashMap<String, Bitmap>()
        for ((key, dayName, darkName) in BACKGROUNDS) {
            val fallback = "full_common_bg.png"
            val day = image(dayName, MAX_BACKGROUND_PIXELS)
                ?: image(fallback, MAX_BACKGROUND_PIXELS) ?: continue
            backgrounds[key] = day
            backgroundsDark[key] = image(darkName, MAX_BACKGROUND_PIXELS) ?: day
        }
        if (backgrounds.isNotEmpty()) effects += "四页背景"
        if (backgrounds.size < 4) unsupported += "部分页面背景素材缺失"

        val bubbles = BUBBLES.map { (title, dayName, darkName) ->
            val dayBitmap = image(dayName, MAX_SMALL_PIXELS, MAX_BUBBLE_DIMENSION)
            if (dayBitmap == null) {
                unsupported += "$title：素材缺失或不受支持"; return@map null
            }
            val dayChunk = validChunk(dayBitmap.getNinePatchChunk(), dayBitmap)
            if (dayChunk == null) {
                unsupported += "$title：缺少可用的九宫格结构"; return@map null
            }
            var darkBitmap = dayBitmap
            var darkChunk = dayChunk
            val possibleDark = image(darkName, MAX_SMALL_PIXELS, MAX_BUBBLE_DIMENSION)
            if (possibleDark != null && possibleDark !== dayBitmap) {
                val candidate = validChunk(possibleDark.getNinePatchChunk(), possibleDark)
                if (candidate != null) { darkBitmap = possibleDark; darkChunk = candidate }
            }
            Bubble(dayBitmap, dayChunk.copyOf(), darkBitmap, darkChunk.copyOf())
        }
        val left = bubbles[0]
        val right = bubbles[1]
        if (left != null || right != null) effects += "普通文字消息气泡"

        val chatAssets = LinkedHashMap<String, Bitmap>()
        for (asset in ROW_ASSETS) {
            val bitmap = image(asset, MAX_SMALL_PIXELS,
                if (asset.endsWith(".9.png")) MAX_BUBBLE_DIMENSION else MAX_ICON_DIMENSION) ?: continue
            // Shelby's loader also falls back to BitmapDrawable when a `.9.png` payload
            // has no decoded npTc chunk. Preserve that behavior for the red/transfer rows.
            chatAssets[asset] = bitmap
        }
        if (chatAssets.keys.any { it.startsWith("chat_hongbao_") }) effects += "红包和转账气泡"
        if (chatAssets.containsKey("chat_red_small.png") && chatAssets.containsKey("chat_trans_small.png")) effects += "红包和转账行图标"

        val surfaceAssets = LinkedHashMap<String, Bitmap>()
        for (asset in SURFACE_ASSETS) {
            val fullPage = asset.startsWith("full_chat_bg") || asset.startsWith("full_common_bg")
            val maxPixels = if (fullPage) MAX_BACKGROUND_PIXELS else MAX_SMALL_PIXELS
            val maxDimension = if (fullPage || asset in LARGE_SURFACE_ASSETS) null else MAX_ICON_DIMENSION
            image(asset, maxPixels, maxDimension)
                ?.let { surfaceAssets[asset] = it }
        }
        if ("full_chat_bg.png" in surfaceAssets || "full_common_bg.png" in surfaceAssets) effects += "聊天会话页背景"
        if ("home_top_bg.png" in surfaceAssets) effects += "首页顶部背景"
        if ("home_bottom_bg.png" in surfaceAssets && (0..3).all { index ->
                val suffix = listOf("first", "second", "third", "four")[index]
                "home_bottom_${suffix}.png" in surfaceAssets && "home_bottom_${suffix}_select.png" in surfaceAssets
            }) effects += "首页四项导航底图及选中图标"
        if (FOOTER_SURFACE_ASSETS.any { it in surfaceAssets }) effects += "输入栏及底部静态素材"

        val dayColor = color("CHAT_TEXT_COLOR")
        val darkColor = color("CHAT_TEXT_COLOR_DARK") ?: dayColor
        val rightDayColor = color("CHAT_TEXT_RIGHT_COLOR") ?: dayColor
        val rightDarkColor = color("CHAT_TEXT_RIGHT_COLOR_DARK") ?: rightDayColor
        if (dayColor != null) effects += "普通文字消息颜色"

        val colorFields = listOf(
            "RED_TITLE_COLOR", "RED_TITLE_COLOR_DARK", "RED_DETAIL_COLOR", "RED_DETAIL_COLOR_DARK",
            "BADGE_TEXT_COLOR", "BADGE_TEXT_COLOR_DARK", "CHAT_TEXT_COLOR", "CHAT_TEXT_COLOR_DARK",
            "CHAT_TEXT_RIGHT_COLOR", "CHAT_TEXT_RIGHT_COLOR_DARK",
            "CHAT_MIDDLE_TIME_TEXT_COLOR", "CHAT_MIDDLE_TIME_TEXT_COLOR_DARK"
        ).mapNotNull { key -> color(key)?.let { key to it } }.toMap()
        val bubbleHorizontalDp = dimensionDp("Bubble_Horizontal")
        val bubbleVerticalDp = dimensionDp("Bubble_Vertical")

        val resourcesLight = LinkedHashMap<String, Bitmap>()
        val resourcesDark = LinkedHashMap<String, Bitmap>()
        for ((resource, asset) in MAPPINGS) {
            val day = image(asset, MAX_SMALL_PIXELS, MAX_ICON_DIMENSION) ?: continue
            val dark = darkName(asset)?.let { if (it in info.names) image(it, MAX_SMALL_PIXELS, MAX_ICON_DIMENSION) else null } ?: day
            resourcesLight[resource] = day
            resourcesDark[resource] = dark
        }
        if (resourcesLight.isNotEmpty()) effects += "资源图标替换（${resourcesLight.size} 项映射）"
        if (resourcesLight.isEmpty()) unsupported += "资源图标素材缺失"

        unsupported += "输入栏仅覆盖静态图标/底图；发送按钮尺寸、文字与点击行为保持微信原生"
        unsupported += "语音消息仅复用方向气泡底图；文件行和时间底图未应用（type-49 不冒险套用文件气泡）"
        if ("full_chat_bg.png" !in surfaceAssets && "full_common_bg.png" !in surfaceAssets) unsupported += "聊天会话页背景素材缺失"
        unsupported += "Bubble_Horizontal/Bubble_Vertical 已解析为整数 dp；仅用于文字气泡内容边距，不复刻 Shelby 按素材类别变化的所有 NinePatch 偏移"
        if (info.fields.containsKey("CHAT_MIDDLE_TIME_TEXT_COLOR")) unsupported += "聊天时间文字颜色未应用"
        if (info.fields.keys.any { it.startsWith("RED_") } &&
            listOf("RED_TITLE_COLOR", "RED_DETAIL_COLOR").any { it !in colorFields }) {
            unsupported += "红包/转账文字配色字段缺失或格式无效"
        }
        if (info.fields.keys.any { it.startsWith("BADGE_") }) unsupported += "BADGE_TEXT_COLOR 已解析但徽标文字目标未确认"
        if (info.names.any { it.startsWith("TC_") || it.startsWith("TP_") }) unsupported += "TC/TP 文件未播放；其中一部分 .png 实际是 GIF，TC_MUSIC_PAN.png 是静态 PNG"
        unsupported += "未列出的资源图标保持微信原生"
        unsupported += "部分原生行和点击底色可能遮挡背景"
        require(effects.isNotEmpty()) { "Theme has no supported visual effects" }

        val snapshot = WechatThemeSnapshot(
            revision = revision,
            name = info.name,
            backgrounds = backgrounds.toMap(),
            leftBubble = left?.dayBitmap,
            rightBubble = right?.dayBitmap,
            leftTextColor = dayColor,
            rightTextColor = rightDayColor,
            leftBubbleChunk = left?.dayChunk,
            rightBubbleChunk = right?.dayChunk,
            resourcesLight = resourcesLight.toMap(),
            resourcesDark = resourcesDark.toMap(),
            backgroundsDark = backgroundsDark.toMap(),
            leftBubbleDark = left?.darkBitmap,
            rightBubbleDark = right?.darkBitmap,
            leftBubbleChunkDark = left?.darkChunk,
            rightBubbleChunkDark = right?.darkChunk,
            leftTextColorDark = darkColor,
            rightTextColorDark = rightDarkColor,
            bubbleHorizontalDp = bubbleHorizontalDp,
            bubbleVerticalDp = bubbleVerticalDp,
            clubColors = colorFields,
            chatAssets = chatAssets.toMap(),
            surfaceAssets = surfaceAssets.toMap()
        )
        return WechatThemePackage.Decoded(snapshot, effects.toList(), unsupported.toList())
    }

    private fun darkName(name: String): String? = when {
        name.endsWith(".9.png") -> name.removeSuffix(".9.png") + "_dark.9.png"
        name.endsWith(".png") -> name.removeSuffix(".png") + "_dark.png"
        else -> null
    }

    private val FOOTER_SURFACE_ASSETS = setOf(
        "chat_bottom_left_voice.png", "chat_bottom_right_emoji.png", "chat_bottom_right_add.png",
        "chat_text_big_bg.png", "chat_text_small_bg.9.png", "chat_voice_small.png",
        "chat_bottom_small_bg.png"
    )
    private val LARGE_SURFACE_ASSETS = setOf(
        "home_top_bg.png", "home_top_bg_dark.png", "home_bottom_bg.png", "home_bottom_bg_dark.png",
        "chat_text_big_bg.png", "chat_text_big_bg_dark.png",
        "chat_bottom_small_bg.png", "chat_bottom_small_bg_dark.png"
    )

    private fun decodeImage(bytes: ByteArray, maxPixels: Long, maxDimension: Int?): Bitmap? {
        val png = bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(PNG)
        val jpeg = bytes.size >= 3 && bytes[0] == 0xff.toByte() &&
            bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
        if (!png && !jpeg) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width !in 1..8192 || height !in 1..8192 || width.toLong() * height > MAX_SOURCE_PIXELS) return null
        if (maxDimension != null && (width > maxDimension || height > maxDimension)) return null
        var sample = 1
        while (width.toLong() * height / sample / sample > maxPixels) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        })
    }

    /** Device-order chunk produced by Android's BitmapFactory for an embedded npTc chunk. */
    private fun validChunk(chunk: ByteArray?, bitmap: Bitmap): ByteArray? {
        if (chunk == null || chunk.size < 32) return null
        val xCount = chunk[1].toInt() and 255
        val yCount = chunk[2].toInt() and 255
        val colorCount = chunk[3].toInt() and 255
        if (xCount > 64 || yCount > 64 || colorCount > 256) return null
        if (chunk.size != 32 + 4 * (xCount + yCount + colorCount)) return null
        val buffer = ByteBuffer.wrap(chunk).order(ByteOrder.nativeOrder())
        if (buffer.getInt(4) != 32) return null
        if (buffer.getInt(8) != 32 + 4 * xCount) return null
        if (buffer.getInt(28) != 32 + 4 * (xCount + yCount)) return null
        val left = buffer.getInt(12)
        val right = buffer.getInt(16)
        val top = buffer.getInt(20)
        val bottom = buffer.getInt(24)
        if (left !in 0..bitmap.width || right !in 0..bitmap.width ||
            top !in 0..bitmap.height || bottom !in 0..bitmap.height) return null
        var previous = -1
        for (index in 0 until xCount) {
            val value = buffer.getInt(32 + index * 4)
            if (value !in 0..bitmap.width || value < previous) return null
            previous = value
        }
        previous = -1
        for (index in 0 until yCount) {
            val value = buffer.getInt(32 + xCount * 4 + index * 4)
            if (value !in 0..bitmap.height || value < previous) return null
            previous = value
        }
        return if (NinePatch.isNinePatchChunk(chunk)) chunk else null
    }
}
