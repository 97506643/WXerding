package com.luckycry.blackearstud.config

/** Preference keys for the WeKit feature port. All keys are plain booleans. */
object WeKitPortKeys {
    const val QR_PREFS = "blackearstud.wekit.port.v1"
    const val QR_RECORDS = "qr_code_records"

    const val MOMENTS_NO_CLOSE_VIDEO = "wekit_moments_no_close_video"
    const val MOMENTS_DISABLE_FOLD = "wekit_moments_disable_fold"
    const val LIVE_PHOTO_FORCE = "wekit_live_photo_force"
    const val CALL_REMOVE_LIMITS = "wekit_call_remove_limits"
    const val HOME_SIDE_PANEL = "wekit_home_side_panel"
    const val QR_CODE_RECORD = "wekit_qr_code_record"
    const val MINIAPP_REMOVE_SPLASH_ADS = "wekit_miniapp_remove_splash_ads"
    const val MINIAPP_SKIP_SPLASH = "wekit_miniapp_skip_splash"
    const val MINIAPP_REMOVE_VIDEO_ADS = "wekit_miniapp_remove_video_ads"
    const val MINIAPP_SKIP_REWARDED_ADS = "wekit_miniapp_skip_rewarded_ads"
    const val MINIAPP_REMOVE_EMBEDDED_ADS = "wekit_miniapp_remove_embedded_ads"
    const val FINDER_REMOVE_COMMENT_ADS = "wekit_finder_remove_comment_ads"
    const val OFFICIAL_ACCOUNT_ADS = "wekit_official_account_ads"
    const val FINDER_DOWNLOAD_MEDIA = "wekit_finder_download_media"
    const val FORCE_TABLET_MODE = "wekit_force_tablet_mode"
    const val DISABLE_HOST_HOT_UPDATES = "wekit_disable_host_hot_updates"

    val booleanKeys: Set<String> = setOf(
        MOMENTS_NO_CLOSE_VIDEO, MOMENTS_DISABLE_FOLD, LIVE_PHOTO_FORCE, CALL_REMOVE_LIMITS,
        HOME_SIDE_PANEL, QR_CODE_RECORD, MINIAPP_REMOVE_SPLASH_ADS, MINIAPP_SKIP_SPLASH,
        MINIAPP_REMOVE_VIDEO_ADS, MINIAPP_SKIP_REWARDED_ADS, MINIAPP_REMOVE_EMBEDDED_ADS,
        FINDER_REMOVE_COMMENT_ADS, OFFICIAL_ACCOUNT_ADS, FINDER_DOWNLOAD_MEDIA,
        FORCE_TABLET_MODE, DISABLE_HOST_HOT_UPDATES
    )
}
