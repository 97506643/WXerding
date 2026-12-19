package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle

/** Sub-options only. Four feature master switches belong to FeatureOptions, never this payload. */
data class MomentsOptions(
    val notifyUsers: String = "",
    val notifySystem: Boolean = true,
    val notifyToast: Boolean = true,
    val notifyTitle: String = "",
    val notifyContent: String = "",
    val notifyToastText: String = "",
    val retainComments: Boolean = true,
    val retainPostNotice: Boolean = true,
    val retainPostText: String = "[已删除]",
    val retainCommentNotice: Boolean = true,
    val retainCommentText: String = "[已删除]",
    val fakeUseNonfriends: Boolean = false,
    val fakeRandomOrder: Boolean = false,
    val fakeAutoSelect: Boolean = false,
    val fakeAutoCount: Int = 10,
    val fakeExcluded: String = "",
    val fakeHideMenu: Boolean = false,
    val fakeMenuTitle: String = "伪集赞[黑耳钉]"
) {
    fun validated(): Boolean = validUsers(notifyUsers) && validUsers(fakeExcluded) &&
        listOf(notifyTitle, notifyContent, notifyToastText).all { text(it, 2048) } &&
        text(retainPostText, 80) && text(retainCommentText, 80) && fakeAutoCount in 1..500 &&
        fakeMenuTitle.isNotBlank() && text(fakeMenuTitle, 40) && fakeMenuTitle.none { it.isISOControl() }

    fun preferenceMap(): Map<String, Any> = linkedMapOf(
        KEY_NOTIFY_USERS to notifyUsers, KEY_NOTIFY_SYSTEM to notifySystem, KEY_NOTIFY_TOAST to notifyToast,
        KEY_NOTIFY_TITLE to notifyTitle, KEY_NOTIFY_CONTENT to notifyContent, KEY_NOTIFY_TOAST_TEXT to notifyToastText,
        KEY_RETAIN_COMMENTS to retainComments, KEY_RETAIN_POST_NOTICE to retainPostNotice,
        KEY_RETAIN_POST_TEXT to retainPostText, KEY_RETAIN_COMMENT_NOTICE to retainCommentNotice,
        KEY_RETAIN_COMMENT_TEXT to retainCommentText, KEY_FAKE_USE_NONFRIENDS to fakeUseNonfriends,
        KEY_FAKE_RANDOM_ORDER to fakeRandomOrder, KEY_FAKE_AUTO_SELECT to fakeAutoSelect,
        KEY_FAKE_AUTO_COUNT to fakeAutoCount, KEY_FAKE_EXCLUDED to fakeExcluded,
        KEY_FAKE_HIDE_MENU to fakeHideMenu, KEY_FAKE_MENU_TITLE to fakeMenuTitle)

    fun writeTo(bundle: Bundle) {
        for ((key, value) in preferenceMap()) when (value) {
            is String -> bundle.putString(key, value)
            is Boolean -> bundle.putBoolean(key, value)
            is Int -> bundle.putInt(key, value)
        }
    }

    companion object {
        const val KEY_NOTIFY_USERS = "moments_notify_users"
        const val KEY_NOTIFY_SYSTEM = "moments_notify_system"
        const val KEY_NOTIFY_TOAST = "moments_notify_toast"
        const val KEY_NOTIFY_TITLE = "moments_notify_title"
        const val KEY_NOTIFY_CONTENT = "moments_notify_content"
        const val KEY_NOTIFY_TOAST_TEXT = "moments_notify_toast_text"
        const val KEY_RETAIN_COMMENTS = "moments_retain_comments"
        const val KEY_RETAIN_POST_NOTICE = "moments_retain_post_notice"
        const val KEY_RETAIN_POST_TEXT = "moments_retain_post_text"
        const val KEY_RETAIN_COMMENT_NOTICE = "moments_retain_comment_notice"
        const val KEY_RETAIN_COMMENT_TEXT = "moments_retain_comment_text"
        const val KEY_FAKE_USE_NONFRIENDS = "moments_fake_use_nonfriends"
        const val KEY_FAKE_RANDOM_ORDER = "moments_fake_random_order"
        const val KEY_FAKE_AUTO_SELECT = "moments_fake_auto_select"
        const val KEY_FAKE_AUTO_COUNT = "moments_fake_auto_count"
        const val KEY_FAKE_EXCLUDED = "moments_fake_excluded"
        const val KEY_FAKE_HIDE_MENU = "moments_fake_hide_menu"
        const val KEY_FAKE_MENU_TITLE = "moments_fake_menu_title"
        const val KEY_FAKE_SWIPE_MENU = "moments_fake_swipe_menu"
        val notifyKeys = setOf(KEY_NOTIFY_USERS, KEY_NOTIFY_SYSTEM, KEY_NOTIFY_TOAST, KEY_NOTIFY_TITLE, KEY_NOTIFY_CONTENT, KEY_NOTIFY_TOAST_TEXT)
        val retentionKeys = setOf(KEY_RETAIN_COMMENTS, KEY_RETAIN_POST_NOTICE, KEY_RETAIN_POST_TEXT, KEY_RETAIN_COMMENT_NOTICE, KEY_RETAIN_COMMENT_TEXT)
        val fakeKeys = setOf(KEY_FAKE_USE_NONFRIENDS, KEY_FAKE_RANDOM_ORDER, KEY_FAKE_AUTO_SELECT, KEY_FAKE_AUTO_COUNT,
            KEY_FAKE_EXCLUDED, KEY_FAKE_HIDE_MENU, KEY_FAKE_MENU_TITLE)
        val booleanKeys = setOf(KEY_NOTIFY_SYSTEM, KEY_NOTIFY_TOAST, KEY_RETAIN_COMMENTS, KEY_RETAIN_POST_NOTICE,
            KEY_RETAIN_COMMENT_NOTICE, KEY_FAKE_USE_NONFRIENDS, KEY_FAKE_RANDOM_ORDER, KEY_FAKE_AUTO_SELECT, KEY_FAKE_HIDE_MENU)
        val intKeys = setOf(KEY_FAKE_AUTO_COUNT)
        val allowedKeys = notifyKeys + retentionKeys + fakeKeys
        val stringKeys = allowedKeys - booleanKeys - intKeys
        val templateTokens = listOf("{发布者}", "{发布者ID}", "{类型}", "{内容}", "{时间}")

        fun validId(value: String): Boolean = value.length in 1..256 && value.all {
            it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-.@"
        } && !value.endsWith("@chatroom") && !value.endsWith("@im.chatroom")
        fun users(value: String): Set<String> = value.lineSequence().map(String::trim).filter(String::isNotEmpty).toCollection(LinkedHashSet())
        private fun validUsers(value: String): Boolean = value.toByteArray(Charsets.UTF_8).size <= 65_536 &&
            value.none { it.isISOControl() && it != '\n' && it != '\r' } &&
            value.lineSequence().filter { it.isNotBlank() }.count() <= 512 && users(value).all(::validId)
        private fun text(value: String, maximum: Int): Boolean = value.codePointCount(0, value.length) <= maximum &&
            value.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' } &&
            value.indices.none { i -> (Character.isHighSurrogate(value[i]) && (i + 1 >= value.length || !Character.isLowSurrogate(value[i + 1]))) ||
                (Character.isLowSurrogate(value[i]) && (i == 0 || !Character.isHighSurrogate(value[i - 1]))) }

        /** Missing keys use defaults; present wrong primitives are never coerced. Caller validates ranges. */
        @Suppress("DEPRECATION")
        fun fromBundle(bundle: Bundle): MomentsOptions {
            val d = MomentsOptions()
            fun string(key: String, fallback: String) = if (!bundle.containsKey(key)) fallback else
                bundle.get(key) as? String ?: throw IllegalArgumentException("Invalid moments primitive")
            fun bool(key: String, fallback: Boolean) = if (!bundle.containsKey(key)) fallback else
                bundle.get(key) as? Boolean ?: throw IllegalArgumentException("Invalid moments primitive")
            fun integer(key: String, fallback: Int) = if (!bundle.containsKey(key)) fallback else
                bundle.get(key) as? Int ?: throw IllegalArgumentException("Invalid moments primitive")
            return MomentsOptions(string(KEY_NOTIFY_USERS, d.notifyUsers), bool(KEY_NOTIFY_SYSTEM, d.notifySystem),
                bool(KEY_NOTIFY_TOAST, d.notifyToast), string(KEY_NOTIFY_TITLE, d.notifyTitle), string(KEY_NOTIFY_CONTENT, d.notifyContent),
                string(KEY_NOTIFY_TOAST_TEXT, d.notifyToastText), bool(KEY_RETAIN_COMMENTS, d.retainComments),
                bool(KEY_RETAIN_POST_NOTICE, d.retainPostNotice), string(KEY_RETAIN_POST_TEXT, d.retainPostText),
                bool(KEY_RETAIN_COMMENT_NOTICE, d.retainCommentNotice), string(KEY_RETAIN_COMMENT_TEXT, d.retainCommentText),
                bool(KEY_FAKE_USE_NONFRIENDS, d.fakeUseNonfriends), bool(KEY_FAKE_RANDOM_ORDER, d.fakeRandomOrder),
                bool(KEY_FAKE_AUTO_SELECT, d.fakeAutoSelect), integer(KEY_FAKE_AUTO_COUNT, d.fakeAutoCount),
                string(KEY_FAKE_EXCLUDED, d.fakeExcluded), bool(KEY_FAKE_HIDE_MENU, d.fakeHideMenu),
                string(KEY_FAKE_MENU_TITLE, d.fakeMenuTitle))
        }

        /** Corruption resets only its notify/retention/fake group, preserving unrelated groups and masters. */
        fun fromPreferences(prefs: SharedPreferences?): MomentsOptions {
            if (prefs == null) return MomentsOptions()
            val accepted = Bundle()
            for (group in listOf(notifyKeys, retentionKeys, fakeKeys)) {
                val candidate = runCatching {
                    val b = Bundle()
                    for (key in group) if (prefs.contains(key)) when (key) {
                        in stringKeys -> b.putString(key, prefs.getString(key, null) ?: error("Invalid moments primitive"))
                        in booleanKeys -> b.putBoolean(key, prefs.getBoolean(key, false))
                        in intKeys -> b.putInt(key, prefs.getInt(key, 0))
                    }
                    fromBundle(b).takeIf { it.validated() }?.preferenceMap()?.filterKeys { it in group }
                }.getOrNull() ?: continue
                for ((key, value) in candidate) when (value) {
                    is String -> accepted.putString(key, value)
                    is Boolean -> accepted.putBoolean(key, value)
                    is Int -> accepted.putInt(key, value)
                }
            }
            return fromBundle(accepted)
        }
    }
}
