package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle
import java.text.SimpleDateFormat
import java.util.Locale

/** Typed feature options shared by local storage and optional legacy import. */
data class FeatureOptions(
    val antiRecall: Boolean = false,
    val messageTime: Boolean = false,
    val fakeCameraScan: Boolean = false,
    val timePattern: String = "yyyy年MM月dd日HH:mm:ss",
    val timePosition: String = "below_message",
    val timeSize: Float = 10f,
    val timeLightColor: String = "#FF777777",
    val timeDarkColor: String = "#FFAAAAAA",
    val timeLightBackground: String = "#00000000",
    val timeDarkBackground: String = "#00000000",
    val marginLeft: Int = 0,
    val marginTop: Int = 0,
    val marginRight: Int = 0,
    val marginBottom: Int = 0,
    val timeEveryMessage: Boolean = false,
    val roundAvatar: Boolean = false,
    val groupHistory: Boolean = false,
    val profileId: Boolean = false,
    val groupMonitor: Boolean = false,
    val disablePat: Boolean = false,
    val inviteDetails: Boolean = false,
    val memberTitle: Boolean = false,
    val momentsNotify: Boolean = false,
    val momentsRetention: Boolean = false,
    val momentsFakeLike: Boolean = false,
    val momentsAds: Boolean = false,
    val localMessageEdit: Boolean = false,
    val localMessageTime: Boolean = false,
    val openDetails: Boolean = false,
    val articleAds: Boolean = false,
    val autoVoiceText: Boolean = false,
    val autoOriginalImage: Boolean = false,
    val noTypingStatus: Boolean = false,
    val friendAddedTime: Boolean = false
) {
    fun validated(): Boolean {
        if (timePattern.length !in 1..100 || timePosition !in setOf("below_message", "above_avatar")) return false
        if (!timeSize.isFinite() || timeSize !in 8f..16f) return false
        if (listOf(timeLightColor, timeDarkColor, timeLightBackground, timeDarkBackground)
                .any { !HEX_COLOR.matches(it) }) return false
        return runCatching { SimpleDateFormat(timePattern, Locale.ROOT); true }.getOrDefault(false)
    }

    fun writeTo(bundle: Bundle) {
        bundle.putBoolean(KEY_ANTI_RECALL, antiRecall)
        bundle.putBoolean(KEY_MESSAGE_TIME, messageTime)
        bundle.putBoolean(KEY_FAKE_CAMERA_SCAN, fakeCameraScan)
        bundle.putBoolean(KEY_TIME_EVERY_MESSAGE, timeEveryMessage)
        bundle.putBoolean(KEY_ROUND_AVATAR, roundAvatar)
        bundle.putBoolean(KEY_GROUP_HISTORY, groupHistory)
        bundle.putBoolean(KEY_PROFILE_ID, profileId)
        bundle.putBoolean(KEY_GROUP_MONITOR, groupMonitor)
        bundle.putBoolean(KEY_DISABLE_PAT, disablePat)
        bundle.putBoolean(KEY_INVITE_DETAILS, inviteDetails)
        bundle.putBoolean(KEY_MEMBER_TITLE, memberTitle)
        bundle.putBoolean(KEY_MOMENTS_NOTIFY, momentsNotify)
        bundle.putBoolean(KEY_MOMENTS_RETENTION, momentsRetention)
        bundle.putBoolean(KEY_MOMENTS_FAKE_LIKE, momentsFakeLike)
        bundle.putBoolean(KEY_MOMENTS_ADS, momentsAds)
        bundle.putBoolean(KEY_LOCAL_MESSAGE_EDIT, localMessageEdit)
        bundle.putBoolean(KEY_LOCAL_MESSAGE_TIME, localMessageTime)
        bundle.putBoolean(KEY_OPEN_DETAILS, openDetails)
        bundle.putBoolean(KEY_ARTICLE_ADS, articleAds)
        bundle.putBoolean(KEY_AUTO_VOICE_TEXT, autoVoiceText)
        bundle.putBoolean(KEY_AUTO_ORIGINAL_IMAGE, autoOriginalImage)
        bundle.putBoolean(KEY_NO_TYPING_STATUS, noTypingStatus)
        bundle.putBoolean(KEY_FRIEND_ADDED_TIME, friendAddedTime)
        writeTimeOptionsTo(bundle)
    }

    fun writeTimeOptionsTo(bundle: Bundle) {
        bundle.putString(KEY_TIME_PATTERN, timePattern)
        bundle.putString(KEY_TIME_POSITION, timePosition)
        bundle.putFloat(KEY_TIME_SIZE, timeSize)
        bundle.putString(KEY_TIME_LIGHT_COLOR, timeLightColor)
        bundle.putString(KEY_TIME_DARK_COLOR, timeDarkColor)
        bundle.putString(KEY_TIME_LIGHT_BACKGROUND, timeLightBackground)
        bundle.putString(KEY_TIME_DARK_BACKGROUND, timeDarkBackground)
        bundle.putInt(KEY_TIME_MARGIN_LEFT, marginLeft)
        bundle.putInt(KEY_TIME_MARGIN_TOP, marginTop)
        bundle.putInt(KEY_TIME_MARGIN_RIGHT, marginRight)
        bundle.putInt(KEY_TIME_MARGIN_BOTTOM, marginBottom)
    }

    companion object {
        /** Persisted margins accept the full signed Int range; this cap is only a render-time guard. */
        internal const val MAX_SAFE_LAYOUT_PX: Int = Int.MAX_VALUE / 4

        /** Convert arbitrary user dp to bounded layout px without overflowing Int on multiply. */
        internal fun marginDpToLayoutPx(value: Int, density: Float): Int {
            if (!density.isFinite() || density <= 0f) return 0
            val pixels = value.toDouble() * density.toDouble()
            return pixels.coerceIn(-MAX_SAFE_LAYOUT_PX.toDouble(), MAX_SAFE_LAYOUT_PX.toDouble()).toInt()
        }

        /** Difference with a Long intermediate, then bound to a safe ViewGroup coordinate. */
        internal fun safeLayoutDifference(left: Int, right: Int): Int =
            (left.toLong() - right.toLong()).coerceIn(-MAX_SAFE_LAYOUT_PX.toLong(), MAX_SAFE_LAYOUT_PX.toLong()).toInt()

        /** Combine offsets with a Long intermediate, then bound to a safe ViewGroup coordinate. */
        internal fun safeLayoutSum(vararg values: Int): Int {
            val total = values.fold(0L) { sum, value -> sum + value.toLong() }
            return total.coerceIn(-MAX_SAFE_LAYOUT_PX.toLong(), MAX_SAFE_LAYOUT_PX.toLong()).toInt()
        }

        const val KEY_ANTI_RECALL = "anti_recall_enabled"
        const val KEY_MESSAGE_TIME = "message_time_enabled"
        const val KEY_FAKE_CAMERA_SCAN = "fake_camera_scan_enabled"
        const val KEY_TIME_EVERY_MESSAGE = "time_every_message"
        const val KEY_ROUND_AVATAR = "round_avatar_enabled"
        const val KEY_GROUP_HISTORY = "group_member_history_enabled"
        const val KEY_PROFILE_ID = "profile_id_enabled"
        const val KEY_GROUP_MONITOR = "group_member_monitor_enabled"
        const val KEY_DISABLE_PAT = "disable_pat_enabled"
        const val KEY_INVITE_DETAILS = "group_invite_details_enabled"
        const val KEY_MEMBER_TITLE = "group_member_title_enabled"
        const val KEY_MOMENTS_NOTIFY = "moments_post_notify_enabled"
        const val KEY_MOMENTS_RETENTION = "moments_anti_recall_enabled"
        const val KEY_MOMENTS_FAKE_LIKE = "moments_fake_like_enabled"
        const val KEY_MOMENTS_ADS = "moments_remove_ads_enabled"
        const val KEY_LOCAL_MESSAGE_EDIT = "local_message_edit_enabled"
        const val KEY_LOCAL_MESSAGE_TIME = "local_message_time_enabled"
        const val KEY_OPEN_DETAILS = "plus_open_details_enabled"
        const val KEY_ARTICLE_ADS = "article_ads_block_enabled"
        const val KEY_AUTO_VOICE_TEXT = "auto_voice_text_enabled"
        const val KEY_AUTO_ORIGINAL_IMAGE = "auto_original_image_enabled"
        const val KEY_NO_TYPING_STATUS = "no_typing_status_enabled"
        const val KEY_FRIEND_ADDED_TIME = "friend_added_time_enabled"
        const val KEY_TIME_PATTERN = "time_pattern"
        const val KEY_TIME_POSITION = "time_position"
        const val KEY_TIME_SIZE = "time_size"
        const val KEY_TIME_LIGHT_COLOR = "time_light_color"
        const val KEY_TIME_DARK_COLOR = "time_dark_color"
        const val KEY_TIME_LIGHT_BACKGROUND = "time_light_background"
        const val KEY_TIME_DARK_BACKGROUND = "time_dark_background"
        const val KEY_TIME_MARGIN_LEFT = "time_margin_left"
        const val KEY_TIME_MARGIN_TOP = "time_margin_top"
        const val KEY_TIME_MARGIN_RIGHT = "time_margin_right"
        const val KEY_TIME_MARGIN_BOTTOM = "time_margin_bottom"
        private val HEX_COLOR = Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
        val booleanKeys: Set<String> = setOf(KEY_ANTI_RECALL, KEY_MESSAGE_TIME, KEY_FAKE_CAMERA_SCAN,
            KEY_TIME_EVERY_MESSAGE, KEY_ROUND_AVATAR, KEY_GROUP_HISTORY, KEY_PROFILE_ID, KEY_GROUP_MONITOR, KEY_DISABLE_PAT, KEY_INVITE_DETAILS, KEY_MEMBER_TITLE, KEY_MOMENTS_NOTIFY, KEY_MOMENTS_RETENTION, KEY_MOMENTS_FAKE_LIKE, KEY_MOMENTS_ADS, KEY_LOCAL_MESSAGE_EDIT, KEY_LOCAL_MESSAGE_TIME, KEY_OPEN_DETAILS, KEY_ARTICLE_ADS, KEY_AUTO_VOICE_TEXT, KEY_AUTO_ORIGINAL_IMAGE, KEY_NO_TYPING_STATUS, KEY_FRIEND_ADDED_TIME)
        val timeStringKeys: Set<String> = setOf(KEY_TIME_PATTERN, KEY_TIME_POSITION,
            KEY_TIME_LIGHT_COLOR, KEY_TIME_DARK_COLOR, KEY_TIME_LIGHT_BACKGROUND, KEY_TIME_DARK_BACKGROUND)
        val timeMarginKeys: Set<String> = setOf(KEY_TIME_MARGIN_LEFT, KEY_TIME_MARGIN_TOP,
            KEY_TIME_MARGIN_RIGHT, KEY_TIME_MARGIN_BOTTOM)
        val allowedTimeKeys: Set<String> = timeStringKeys + timeMarginKeys + KEY_TIME_SIZE

        /** Wrong Bundle primitive types are rejected, never coerced from strings/numbers. */
        @Suppress("DEPRECATION")
        fun fromBundle(bundle: Bundle): FeatureOptions {
            val defaults = FeatureOptions()
            fun string(key: String, default: String): String {
                if (!bundle.containsKey(key)) return default
                return bundle.get(key) as? String ?: throw IllegalArgumentException("String $key required")
            }
            fun bool(key: String): Boolean {
                if (!bundle.containsKey(key)) return false
                return bundle.get(key) as? Boolean ?: throw IllegalArgumentException("Boolean $key required")
            }
            fun margin(key: String): Int {
                if (!bundle.containsKey(key)) return 0
                return bundle.get(key) as? Int ?: throw IllegalArgumentException("Integer $key required")
            }
            val size = if (bundle.containsKey(KEY_TIME_SIZE)) {
                bundle.get(KEY_TIME_SIZE) as? Float ?: throw IllegalArgumentException("Float time_size required")
            } else defaults.timeSize
            return FeatureOptions(
                antiRecall = bool(KEY_ANTI_RECALL), messageTime = bool(KEY_MESSAGE_TIME), fakeCameraScan = bool(KEY_FAKE_CAMERA_SCAN),
                timeEveryMessage = bool(KEY_TIME_EVERY_MESSAGE), roundAvatar = bool(KEY_ROUND_AVATAR), groupHistory = bool(KEY_GROUP_HISTORY), profileId = bool(KEY_PROFILE_ID), groupMonitor = bool(KEY_GROUP_MONITOR), disablePat = bool(KEY_DISABLE_PAT), inviteDetails = bool(KEY_INVITE_DETAILS), memberTitle = bool(KEY_MEMBER_TITLE),
                momentsNotify = bool(KEY_MOMENTS_NOTIFY), momentsRetention = bool(KEY_MOMENTS_RETENTION), momentsFakeLike = bool(KEY_MOMENTS_FAKE_LIKE), momentsAds = bool(KEY_MOMENTS_ADS), localMessageEdit = bool(KEY_LOCAL_MESSAGE_EDIT), localMessageTime = bool(KEY_LOCAL_MESSAGE_TIME), openDetails = bool(KEY_OPEN_DETAILS), articleAds = bool(KEY_ARTICLE_ADS),
                autoVoiceText = bool(KEY_AUTO_VOICE_TEXT), autoOriginalImage = bool(KEY_AUTO_ORIGINAL_IMAGE), noTypingStatus = bool(KEY_NO_TYPING_STATUS), friendAddedTime = bool(KEY_FRIEND_ADDED_TIME),
                timePattern = string(KEY_TIME_PATTERN, defaults.timePattern), timePosition = string(KEY_TIME_POSITION, defaults.timePosition),
                timeSize = size, timeLightColor = string(KEY_TIME_LIGHT_COLOR, defaults.timeLightColor),
                timeDarkColor = string(KEY_TIME_DARK_COLOR, defaults.timeDarkColor),
                timeLightBackground = string(KEY_TIME_LIGHT_BACKGROUND, defaults.timeLightBackground),
                timeDarkBackground = string(KEY_TIME_DARK_BACKGROUND, defaults.timeDarkBackground),
                marginLeft = margin(KEY_TIME_MARGIN_LEFT), marginTop = margin(KEY_TIME_MARGIN_TOP),
                marginRight = margin(KEY_TIME_MARGIN_RIGHT), marginBottom = margin(KEY_TIME_MARGIN_BOTTOM)
            )
        }

        /** Existing malformed optional values fail closed without breaking old settings. */
        fun fromPreferences(prefs: SharedPreferences?): FeatureOptions {
            if (prefs == null) return FeatureOptions()
            val defaults = FeatureOptions()
            fun bool(key: String) = runCatching { prefs.getBoolean(key, false) }.getOrDefault(false)
            fun string(key: String, default: String) = runCatching { prefs.getString(key, default) ?: default }.getOrDefault(default)
            fun margin(key: String) = runCatching { prefs.getInt(key, 0) }.getOrDefault(0)
            val result = FeatureOptions(
                antiRecall = bool(KEY_ANTI_RECALL), messageTime = bool(KEY_MESSAGE_TIME), fakeCameraScan = bool(KEY_FAKE_CAMERA_SCAN),
                timeEveryMessage = bool(KEY_TIME_EVERY_MESSAGE), roundAvatar = bool(KEY_ROUND_AVATAR), groupHistory = bool(KEY_GROUP_HISTORY), profileId = bool(KEY_PROFILE_ID), groupMonitor = bool(KEY_GROUP_MONITOR), disablePat = bool(KEY_DISABLE_PAT), inviteDetails = bool(KEY_INVITE_DETAILS), memberTitle = bool(KEY_MEMBER_TITLE),
                momentsNotify = bool(KEY_MOMENTS_NOTIFY), momentsRetention = bool(KEY_MOMENTS_RETENTION), momentsFakeLike = bool(KEY_MOMENTS_FAKE_LIKE), momentsAds = bool(KEY_MOMENTS_ADS), localMessageEdit = bool(KEY_LOCAL_MESSAGE_EDIT), localMessageTime = bool(KEY_LOCAL_MESSAGE_TIME), openDetails = bool(KEY_OPEN_DETAILS), articleAds = bool(KEY_ARTICLE_ADS),
                autoVoiceText = bool(KEY_AUTO_VOICE_TEXT), autoOriginalImage = bool(KEY_AUTO_ORIGINAL_IMAGE), noTypingStatus = bool(KEY_NO_TYPING_STATUS), friendAddedTime = bool(KEY_FRIEND_ADDED_TIME),
                timePattern = string(KEY_TIME_PATTERN, defaults.timePattern), timePosition = string(KEY_TIME_POSITION, defaults.timePosition),
                timeSize = runCatching { prefs.getFloat(KEY_TIME_SIZE, defaults.timeSize) }.getOrDefault(defaults.timeSize),
                timeLightColor = string(KEY_TIME_LIGHT_COLOR, defaults.timeLightColor), timeDarkColor = string(KEY_TIME_DARK_COLOR, defaults.timeDarkColor),
                timeLightBackground = string(KEY_TIME_LIGHT_BACKGROUND, defaults.timeLightBackground),
                timeDarkBackground = string(KEY_TIME_DARK_BACKGROUND, defaults.timeDarkBackground),
                marginLeft = margin(KEY_TIME_MARGIN_LEFT), marginTop = margin(KEY_TIME_MARGIN_TOP),
                marginRight = margin(KEY_TIME_MARGIN_RIGHT), marginBottom = margin(KEY_TIME_MARGIN_BOTTOM)
            )
            return if (result.validated()) result else defaults.copy(
                antiRecall = result.antiRecall, messageTime = result.messageTime, fakeCameraScan = result.fakeCameraScan,
                timeEveryMessage = result.timeEveryMessage, roundAvatar = result.roundAvatar, groupHistory = result.groupHistory, profileId = result.profileId, groupMonitor = result.groupMonitor, disablePat = result.disablePat, inviteDetails = result.inviteDetails, memberTitle = result.memberTitle,
                momentsNotify = result.momentsNotify, momentsRetention = result.momentsRetention, momentsFakeLike = result.momentsFakeLike, momentsAds = result.momentsAds, localMessageEdit = result.localMessageEdit, localMessageTime = result.localMessageTime, openDetails = result.openDetails, articleAds = result.articleAds,
                autoVoiceText = result.autoVoiceText, autoOriginalImage = result.autoOriginalImage, noTypingStatus = result.noTypingStatus, friendAddedTime = result.friendAddedTime)
        }
    }
}
