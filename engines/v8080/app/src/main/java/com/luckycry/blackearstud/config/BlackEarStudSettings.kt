package com.luckycry.blackearstud.config

/** Stable keys/defaults shared by legacy import, local repository and hook runtimes. */
object BlackEarStudSettings {
    const val PREFS_GROUP = "blackearstud.settings.v1"
    const val KEY_UNFOLD_LONG_TEXT = "unfold_long_text_enabled"
    const val KEY_GAME_EMOJI_ENABLED = "game_emoji_enabled"
    const val KEY_DICE_RESULT = "game_emoji_dice_result"
    const val KEY_RPS_RESULT = "game_emoji_rps_result"
    const val KEY_GAME_MODE = "game_emoji_mode"
    const val KEY_DICE_SEQUENCE = "game_emoji_dice_sequence"
    const val KEY_RPS_SEQUENCE = "game_emoji_rps_sequence"
    const val KEY_SEQUENCE_REVISION = "game_emoji_sequence_revision"

    const val MODE_FIXED = "fixed"
    const val MODE_SEQUENCE = "sequence"
    const val MODE_MANUAL = "manual"

    const val DEFAULT_UNFOLD_LONG_TEXT = false
    const val DEFAULT_GAME_EMOJI_ENABLED = false
    const val DEFAULT_DICE_RESULT = 1
    const val DEFAULT_RPS_RESULT = 1
    const val DEFAULT_GAME_MODE = MODE_FIXED
    const val DEFAULT_DICE_SEQUENCE = "123456"
    const val DEFAULT_RPS_SEQUENCE = "123"
    const val DEFAULT_SEQUENCE_REVISION = 0L

}
