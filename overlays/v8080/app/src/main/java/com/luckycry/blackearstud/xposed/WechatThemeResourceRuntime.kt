package com.luckycry.blackearstud.xposed

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.WeakHashMap

/** Replaces reviewed WeChat drawable names and exact raw contact placeholders with decoded assets. */
internal class WechatThemeResourceRuntime(
    private val api: XposedInterface,
    private val theme: () -> WechatThemeSnapshot?,
    private val report: (String, Throwable?) -> Unit
) {
    private class AvatarMutation(
        original: Drawable?, val originalState: Drawable.ConstantState?, applied: Drawable,
        val name: String, val revision: Long, val night: Boolean,
        val originalTint: android.content.res.ColorStateList?, val originalFilter: android.graphics.ColorFilter?
    ) {
        val original = WeakReference(original)
        val applied = WeakReference(applied)
    }

    private val main = Handler(Looper.getMainLooper())
    private val names = WeakHashMap<Resources, HashMap<Int, String>>()
    private val avatars = WeakHashMap<ImageView, AvatarMutation>()
    private val avatarCandidates = WeakHashMap<ImageView, String>()
    private val warnings = ConcurrentHashMap.newKeySet<String>()
    private var installed = false

    @Synchronized fun install(loader: ClassLoader) {
        if (installed) return
        val target = Resources::class.java.getDeclaredMethod(
            "getDrawable", Int::class.javaPrimitiveType, Resources.Theme::class.java
        )
        api.hook(target).setId("blackearstud.wechat_theme.resource.getDrawable").intercept { chain ->
            val snapshot = runCatching(theme).getOrNull()
            if (snapshot == null) return@intercept chain.proceed()
            val id = chain.args.getOrNull(0) as? Int
            if (id == null) return@intercept chain.proceed()
            val resources = chain.thisObject as? Resources
            if (resources == null) return@intercept chain.proceed()
            val name = try { entryName(resources, id) } catch (error: Throwable) {
                failed("lookup", error); ""
            }
            if (name.isEmpty()) return@intercept chain.proceed()
            val night = (resources.configuration.uiMode and 0x30) == 0x20
            val bitmap = if (night) snapshot.resourcesDark[name] ?: snapshot.resourcesLight[name]
                else snapshot.resourcesLight[name] ?: snapshot.resourcesDark[name]
            if (bitmap == null || bitmap.isRecycled) return@intercept chain.proceed()
            try {
                BitmapDrawable(resources, bitmap)
            } catch (error: Throwable) {
                failed("drawable", error); chain.proceed()
            }
        }
        // ThemeMuse replaces avatar bitmaps at the actual setter boundary: WeChat's
        // modelavatar.y.b(Context, ImageView, int) decodes resources directly and does
        // not pass through Resources.getDrawable(int, Theme).
        val avatarSetter = runCatching {
            loader.loadClass("com.tencent.mm.modelavatar.y").getDeclaredMethod(
                "b", android.content.Context::class.java, ImageView::class.java, Int::class.javaPrimitiveType!!
            ).apply {
                check(returnType == Void.TYPE && java.lang.reflect.Modifier.isStatic(modifiers))
            }
        }.onFailure { failed("avatar_hook_lookup", it) }.getOrNull()
        if (avatarSetter != null) {
            api.hook(avatarSetter).setId("blackearstud.wechat_theme.resource.avatar_bitmap").intercept { chain ->
                val view = chain.args.getOrNull(1) as? ImageView
                val id = chain.args.getOrNull(2) as? Int
                if (view == null || id == null || view.context.packageName != HOST_PACKAGE) {
                    return@intercept chain.proceed()
                }
                val entry = runCatching { entryName(view.resources, id) }.getOrDefault("")
                val asset = AVATAR_ASSETS[entry]
                // Let WeChat bind its own resource first. The theme then changes only
                // the exact placeholder bitmap and retains the precise native drawable
                // for safe disable/rebind restoration.
                restoreAvatar(view)
                val result = chain.proceed()
                if (asset == null) {
                    avatarCandidates.remove(view)
                    return@intercept result
                }
                avatarCandidates[view] = entry
                val snapshot = runCatching(theme).getOrNull()
                // ThemeClubSnapshot indexes decoded resources by the host entry name
                // (for example `default_fmessage`), not by the archive filename
                // (`contact_new_friend.png`).  Keep the filename only as the
                // whitelist/diagnostic value and query with the entry name.
                val bitmap = snapshot?.let { current -> avatarBitmap(current, entry, view) }
                if (snapshot == null || bitmap == null) {
                    restoreAvatar(view)
                    return@intercept result
                }
                applyAvatar(view, entry, bitmap, snapshot.revision)
                result
            }
        }
        installed = true
    }

    /** Reconcile already-bound ThemeMuse avatar placeholders after async theme load/switch. */
    fun refreshVisible() {
        val update = {
            val snapshot = runCatching(theme).getOrNull()
            for (view in avatarCandidates.keys.toList()) {
                val name = avatarCandidates[view] ?: continue
                if (snapshot == null) {
                    restoreAvatar(view)
                    continue
                }
                val asset = AVATAR_ASSETS[name]
                val bitmap = asset?.let { avatarBitmap(snapshot, name, view) }
                if (bitmap == null) restoreAvatar(view)
                else applyAvatar(view, name, bitmap, snapshot.revision)
            }
        }
        if (Looper.myLooper() === Looper.getMainLooper()) update() else main.post(update)
    }

    private fun avatarBitmap(snapshot: WechatThemeSnapshot, resourceName: String, view: ImageView): Bitmap? {
        val night = (view.resources.configuration.uiMode and 0x30) == 0x20
        return (if (night) snapshot.resourcesDark[resourceName] ?: snapshot.resourcesLight[resourceName]
            else snapshot.resourcesLight[resourceName] ?: snapshot.resourcesDark[resourceName])
            ?.takeIf { !it.isRecycled && it.width in 1..8192 && it.height in 1..8192 }
    }

    private fun applyAvatar(view: ImageView, name: String, bitmap: Bitmap, revision: Long): Boolean {
        val night = (view.resources.configuration.uiMode and 0x30) == 0x20
        val previous = avatars[view]
        val current = view.drawable
        if (previous != null && previous.applied.get() === current && previous.name == name &&
            previous.revision == revision && previous.night == night) return true
        val stillOurs = previous != null && previous.applied.get() === current
        val original = if (stillOurs) previous?.original?.get() else current
        val originalState = if (stillOurs) previous?.originalState else original?.constantState
        if (original != null && originalState == null) return false
        val tint = if (stillOurs) previous?.originalTint else view.imageTintList
        val filter = if (stillOurs) previous?.originalFilter else view.colorFilter
        val drawable = BitmapDrawable(view.resources, bitmap).apply { setTargetDensity(view.resources.displayMetrics) }
        val change = AvatarMutation(original, originalState, drawable, name, revision, night, tint, filter)
        try {
            view.imageTintList = null
            view.setImageDrawable(drawable)
            view.clearColorFilter()
            avatars[view] = change
            return true
        } catch (error: Throwable) {
            failed("avatar_apply", error)
            if (view.drawable === drawable) restoreAvatar(view)
            return false
        }
    }

    private fun restoreAvatar(view: ImageView) {
        val change = avatars.remove(view) ?: return
        if (change.applied.get() !== view.drawable) return
        try {
            view.setImageDrawable(change.original.get() ?: change.originalState?.newDrawable(view.resources)?.mutate())
            view.imageTintList = change.originalTint
            view.colorFilter = change.originalFilter
        } catch (error: Throwable) { failed("avatar_restore", error) }
    }

    @Synchronized private fun entryName(resources: Resources, id: Int): String {
        val cache = names.getOrPut(resources) { HashMap() }
        val known = cache[id]
        if (known != null) return known
        val resolved = try {
            if (resources.getResourcePackageName(id) != HOST_PACKAGE) "" else {
                val entry = resources.getResourceEntryName(id)
                val type = resources.getResourceTypeName(id)
                if (entry in MAPPING_NAMES && (type == "drawable" || (type == "raw" && entry in AVATAR_ASSETS))) entry else ""
            }
        } catch (_: Throwable) { "" }
        if (cache.size > 4096) cache.clear()
        cache[id] = resolved
        return resolved
    }

    private inline fun failed(stage: String, error: Throwable) {
        if (warnings.add(stage)) runCatching {
            report("wechat_theme.resource.$stage", IllegalStateException(error.javaClass.name))
        }
    }

    companion object {
        private const val HOST_PACKAGE = "com.tencent.mm"
        private val AVATAR_ASSETS = mapOf(
            "default_chatroom" to "contact_group.png",
            "default_chatroom_box" to "contact_group.png",
            "default_contactlabel" to "contact_tag.png",
            "default_ipcall" to "contact_tag.png",
            "default_fmessage" to "contact_new_friend.png",
            // The exact g0 shortcut binder passes drawable/c09 for "New Friends"
            // on both reviewed hosts instead of the default_fmessage entry.
            "c09" to "contact_new_friend.png",
            "default_brand_contact" to "contact_public.png",
            "default_brand_contact_new" to "contact_public.png",
            "default_servicebrand_contact" to "contact_public.png"
        )
        private val MAPPING_NAMES = setOf(
            "ofm_group_chat_icon", "ofm_add_icon", "ofm_qrcode_icon", "receipt_payment_icon",
            "panel_icon_pic", "panel_icon_camera", "panel_icon_multitalk", "panel_icon_voip",
            "panel_icon_location", "panel_icon_luckymoney", "panel_icon_transfer",
            "panel_icon_voiceinput", "panel_icon_fav", "icons_filled_grouptool",
            "icons_outlined_continued_form", "panel_icon_live", "panel_icon_friendcard",
            "panel_icon_file_explorer", "icon_music_filled", "panel_icon_card",
            "icons_filled_gift_chatting", "icons_outlined_colorful_moment",
            "icons_outlined_finder_icon", "icons_outlined_float_window_on", "icons_outlined_scan",
            "music_regular", "icons_outlined_news", "icons_outlined_searchlogo",
            "icons_outlined_live_nearby", "icons_outlined_nearby", "icons_outlined_shop",
            "icons_outlined_colorful_game", "icons_outlined_colorful_game_dark",
            "icons_outlined_miniprogram", "icons_outlined_wechatpay",
            "icons_outlined_colorful_favorites", "icons_outlined_colorful_favorites_dark",
            "icons_outlined_album", "icons_outlined_play", "icons_outlined_emoji",
            "icons_outlined_setting", "square_biz_photo_regular_red", "icons_outlined_more",
            "icons_outlined_qrcode", "icons_outlined_double_arrow_down", "outlined_arrow_down",
            "icons_filled_arrow", "icons_outlined_bellring_off", "ic_sex_male", "ic_sex_female",
            "friendactivity_refresh", "icons_filled_camera", "icons_outlined_camera", "icons_outlined_like",
            "icons_outlined_comment", "friendactivity_comment_icon_normal", "friendactivity_comment_icon_pressed",
            "friendactivity_comment_icon_pressed_dark", "friendactivity_comment_icon_normal_dark",
            "arrow_left_regular", "icons_outlined_colorful_moment_dark",
            "chatfrom_voice_playing_f1", "chatfrom_voice_playing_f2", "chatfrom_voice_playing_f3",
            "chatfrom_voice_playing_f1_dark", "chatfrom_voice_playing_f2_dark", "chatfrom_voice_playing_f3_dark",
            "chatto_voice_playing_f1", "chatto_voice_playing_f2", "chatto_voice_playing_f3", "chatto_voice_playing",
            "icons_filled_share", "icons_filled_volume_off", "icons_filled_volume_up", "icons_filled_otherapp",
            "icons_filled_allselect", "icons_filled_copy", "icons_filled_ear", "icons_filled_favorites",
            "icons_filled_quote", "icons_filled_delete", "icons_filled_multiple_choice", "icons_filled_transfer_text",
            "icons_filled_bell_ring_on", "icons_filled_translate", "icons_filled_search_logo", "icons_filled_pencil",
            "icons_filled_addsticker", "icons_filled_othersticker", "icons_filled_makesticker",
            "icons_filled_sticker_album", "icons_filled_previous", "icons_filled_eyes_off", "icon_stick",
            "icon_unstick", "icons_filled_continued_form", "mall_pos_icon", "mall_wallet_icon",
            "actionbar_icon_dark_back_svg", "actionbar_icon_light_back_svg", "arrow_left_regular_svg",
            "actionbar_icon_dark_more_svg", "actionbar_icon_light_more_svg", "icons_filled_more", "icons_outlined_more2",
            "icons_outlined_listen", "icons_outlined_sticker",
            "default_chatroom", "default_chatroom_box", "default_contactlabel", "default_ipcall", "default_fmessage", "c09",
        "default_brand_contact", "default_brand_contact_new", "default_servicebrand_contact"
        )
    }
}
