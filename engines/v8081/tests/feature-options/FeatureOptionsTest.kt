import android.content.SharedPreferences
import android.os.Bundle
import com.luckycry.blackearstud.config.FeatureOptions
import com.luckycry.blackearstud.core.LocalMessageEditRules as Rules

private var checks = 0
private fun verify(value: Boolean, label: String) {
    check(value) { label }
    checks++
}
private fun rejects(label: String, action: () -> Unit) {
    var rejected = false
    try { action() } catch (_: IllegalArgumentException) { rejected = true }
    verify(rejected, label)
}
private class MemoryPrefs(private val data: Map<String, Any?>) : SharedPreferences {
    override fun getBoolean(key: String, default: Boolean) = if (data.containsKey(key)) data[key] as Boolean else default
    override fun getString(key: String, default: String?) = if (data.containsKey(key)) data[key] as String? else default
    override fun getInt(key: String, default: Int) = if (data.containsKey(key)) data[key] as Int else default
    override fun getFloat(key: String, default: Float) = if (data.containsKey(key)) data[key] as Float else default
}

fun main() {
    val defaults = FeatureOptions()
    verify(defaults.validated(), "default style is valid")
    fun bits(options: FeatureOptions) = Bundle().also(options::writeTo)
    verify(FeatureOptions.booleanKeys.all { bits(defaults).get(it) == false }, "all feature switches default off")
    val newMasters = listOf(
        Triple(FeatureOptions.KEY_MOMENTS_NOTIFY, "moments_post_notify_enabled", defaults.copy(momentsNotify = true)),
        Triple(FeatureOptions.KEY_MOMENTS_RETENTION, "moments_anti_recall_enabled", defaults.copy(momentsRetention = true)),
        Triple(FeatureOptions.KEY_MOMENTS_FAKE_LIKE, "moments_fake_like_enabled", defaults.copy(momentsFakeLike = true)),
        Triple(FeatureOptions.KEY_MOMENTS_ADS, "moments_remove_ads_enabled", defaults.copy(momentsAds = true)),
        Triple(FeatureOptions.KEY_LOCAL_MESSAGE_EDIT, "local_message_edit_enabled", defaults.copy(localMessageEdit = true)),
        Triple(FeatureOptions.KEY_LOCAL_MESSAGE_TIME, "local_message_time_enabled", defaults.copy(localMessageTime = true)),
        Triple(FeatureOptions.KEY_OPEN_DETAILS, "plus_open_details_enabled", defaults.copy(openDetails = true)),
        Triple(FeatureOptions.KEY_ARTICLE_ADS, "article_ads_block_enabled", defaults.copy(articleAds = true)),
        Triple(FeatureOptions.KEY_AUTO_VOICE_TEXT, "auto_voice_text_enabled", defaults.copy(autoVoiceText = true)),
        Triple(FeatureOptions.KEY_AUTO_ORIGINAL_IMAGE, "auto_original_image_enabled", defaults.copy(autoOriginalImage = true)),
        Triple(FeatureOptions.KEY_NO_TYPING_STATUS, "no_typing_status_enabled", defaults.copy(noTypingStatus = true)),
        Triple(FeatureOptions.KEY_FRIEND_ADDED_TIME, "friend_added_time_enabled", defaults.copy(friendAddedTime = true)))
    for ((key, literal, expected) in newMasters) {
        verify(key == literal && key in FeatureOptions.booleanKeys, "stable new master key: $key")
        verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(key to true))) == expected, "isolated master preference: $key")
        verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(key to false))) == defaults, "explicit false master: $key")
        verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(key to "true"))) == defaults, "wrong master preference type fails closed: $key")
        verify(FeatureOptions.fromBundle(Bundle().apply { putBoolean(key, true) }) == expected, "isolated master Bundle: $key")
        rejects("numeric master rejected: $key") { FeatureOptions.fromBundle(Bundle().apply { putInt(key, 1) }) }
        rejects("null master rejected: $key") { FeatureOptions.fromBundle(Bundle().apply { putString(key, null) }) }
        val corrupt = MemoryPrefs(mapOf(key to true, FeatureOptions.KEY_TIME_SIZE to Float.NaN))
        verify(FeatureOptions.fromPreferences(corrupt) == expected, "bad style preserves master: $key")
    }
    verify(defaults.timePattern == "yyyy年MM月dd日HH:mm:ss", "exact requested default pattern")
    verify(FeatureOptions.fromPreferences(null) == defaults, "null preferences default safely")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(emptyMap())) == defaults, "old remote group without new keys preserves defaults")
    verify(FeatureOptions.fromBundle(Bundle()) == defaults, "absent Bundle fields default safely")
    val newFeaturePrefs = FeatureOptions.fromPreferences(MemoryPrefs(mapOf(
        FeatureOptions.KEY_TIME_EVERY_MESSAGE to true,
        FeatureOptions.KEY_ROUND_AVATAR to true,
        FeatureOptions.KEY_GROUP_HISTORY to true,
        FeatureOptions.KEY_PROFILE_ID to true,
        FeatureOptions.KEY_GROUP_MONITOR to true,
        FeatureOptions.KEY_DISABLE_PAT to true,
        FeatureOptions.KEY_INVITE_DETAILS to true,
        FeatureOptions.KEY_MEMBER_TITLE to true)))
    verify(newFeaturePrefs.timeEveryMessage && newFeaturePrefs.roundAvatar && newFeaturePrefs.groupHistory && newFeaturePrefs.profileId && newFeaturePrefs.groupMonitor && newFeaturePrefs.disablePat && newFeaturePrefs.inviteDetails && newFeaturePrefs.memberTitle,
        "new switch keys read independently from preferences")

    verify(FeatureOptions.KEY_PROFILE_ID in FeatureOptions.booleanKeys && FeatureOptions.KEY_PROFILE_ID == "profile_id_enabled",
        "profile ID is the seventh stable Boolean key")
    val onlyProfile = FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_PROFILE_ID to true)))
    verify(onlyProfile == defaults.copy(profileId = true), "profile ID preference bit reads independently")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_PROFILE_ID to false))) == defaults,
        "explicit false profile ID preference stays off")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_PROFILE_ID to "true"))) == defaults,
        "wrong profile ID preference type fails closed")

    verify(FeatureOptions.KEY_GROUP_MONITOR == "group_member_monitor_enabled" &&
        FeatureOptions.KEY_GROUP_MONITOR in FeatureOptions.booleanKeys, "group monitor is the eighth stable Boolean key")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_GROUP_MONITOR to true))) ==
        defaults.copy(groupMonitor = true), "group monitor preference bit reads independently")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_GROUP_MONITOR to false))) == defaults,
        "explicit false group monitor preference stays off")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_GROUP_MONITOR to "true"))) == defaults,
        "wrong group monitor preference type fails closed")

    verify(FeatureOptions.KEY_DISABLE_PAT == "disable_pat_enabled" && FeatureOptions.KEY_DISABLE_PAT in FeatureOptions.booleanKeys,
        "disable pat is the ninth stable Boolean key")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_DISABLE_PAT to true))) == defaults.copy(disablePat = true),
        "disable pat preference bit reads independently")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_DISABLE_PAT to false))) == defaults,
        "explicit false disable pat preference stays off")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_DISABLE_PAT to "true"))) == defaults,
        "wrong disable pat preference type fails closed")

    verify(FeatureOptions.KEY_INVITE_DETAILS == "group_invite_details_enabled" && FeatureOptions.KEY_INVITE_DETAILS in FeatureOptions.booleanKeys,
        "invite details has a stable Boolean key")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_INVITE_DETAILS to true))) == defaults.copy(inviteDetails = true),
        "invite details preference bit reads independently")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_INVITE_DETAILS to false))) == defaults,
        "explicit false invite details preference stays off")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_INVITE_DETAILS to "true"))) == defaults,
        "wrong invite details preference type fails closed")

    verify(FeatureOptions.KEY_MEMBER_TITLE == "group_member_title_enabled" && FeatureOptions.KEY_MEMBER_TITLE in FeatureOptions.booleanKeys,
        "member title has a stable Boolean key")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_MEMBER_TITLE to true))) == defaults.copy(memberTitle = true),
        "member title preference bit reads independently")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_MEMBER_TITLE to false))) == defaults,
        "explicit false member title preference stays off")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_MEMBER_TITLE to "true"))) == defaults,
        "wrong member title preference type fails closed")

    val sample = FeatureOptions(antiRecall = true, messageTime = true, fakeCameraScan = true,
        timeEveryMessage = true, roundAvatar = true, groupHistory = true, profileId = true, groupMonitor = true, disablePat = true, inviteDetails = true, memberTitle = true,
        momentsNotify = true, momentsRetention = true, momentsFakeLike = true, momentsAds = true, localMessageEdit = true, localMessageTime = true, openDetails = true, articleAds = true,
        autoVoiceText = true, autoOriginalImage = true, noTypingStatus = true, friendAddedTime = true,
        timePattern = "yyyy/MM/dd HH:mm:ss", timePosition = "above_avatar", timeSize = 16f,
        timeLightColor = "#aBcDeF", timeDarkColor = "#ffABcd01", timeLightBackground = "#000000",
        timeDarkBackground = "#FF101010", marginLeft = -6, marginTop = 12, marginRight = 5, marginBottom = -1)
    verify(sample.validated(), "nondefault boundaries and case-insensitive hex valid")
    val bundle = Bundle().also(sample::writeTo)
    verify(FeatureOptions.fromBundle(bundle) == sample, "complete Bundle roundtrip")
    verify(bundle.keySet() == FeatureOptions.allowedTimeKeys + FeatureOptions.booleanKeys && bundle.keySet().size == 11 + FeatureOptions.booleanKeys.size,
        "reply includes exact 11 style keys and every feature key")
    verify(bundle.get(FeatureOptions.KEY_TIME_SIZE) is Float, "size serialized as Float")
    FeatureOptions.timeMarginKeys.forEach { verify(bundle.get(it) is Int, "margin serialized as Int: $it") }
    FeatureOptions.booleanKeys.forEach { verify(bundle.get(it) is Boolean, "feature serialized as Boolean: $it") }
    val style = Bundle().also(sample::writeTimeOptionsTo)
    verify(style.keySet() == FeatureOptions.allowedTimeKeys && style.keySet().size == 11, "style exact fields excludes feature bits")
    val parsedStyle = FeatureOptions.fromBundle(style)
    verify(FeatureOptions.booleanKeys.all { bits(parsedStyle).get(it) == false }, "style payload does not infer feature bits")
    val enabledStyle = bits(parsedStyle).apply { FeatureOptions.booleanKeys.forEach { putBoolean(it, true) } }
    verify(FeatureOptions.fromBundle(enabledStyle) == sample, "style fields roundtrip independently from every feature bit")
    FeatureOptions.booleanKeys.forEach { key ->
        val oneBit = Bundle().apply { putBoolean(key, true) }
        val parsed = FeatureOptions.fromBundle(oneBit)
        val written = bits(parsed)
        verify(FeatureOptions.booleanKeys.all { written.get(it) == (it == key) }, "Bundle bit is isolated: $key")
    }

    listOf("", "yyyy Q", "'unterminated", "y".repeat(101)).forEach { pattern ->
        verify(!defaults.copy(timePattern = pattern).validated(), "invalid format rejected: ${pattern.take(20)}")
    }
    verify(defaults.copy(timePattern = "y".repeat(100)).validated(), "pattern length100 allowed")
    verify(defaults.copy(timePattern = "yyyy '年' MM").validated(), "quoted SDF literals allowed")
    listOf("below", "ABOVE_AVATAR", "").forEach { verify(!defaults.copy(timePosition = it).validated(), "invalid position rejected") }
    listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 7.99f, 16.01f).forEach {
        verify(!defaults.copy(timeSize = it).validated(), "nonfinite/out-of-range size rejected")
    }
    verify(defaults.copy(timeSize = 8f).validated(), "size lower boundary valid")
    verify(defaults.copy(timeSize = 16f).validated(), "size upper boundary valid")
    listOf("red", "#FFF", "#1234567", "#GG000000", "123456", "#123456789").forEach {
        verify(!defaults.copy(timeLightColor = it).validated(), "invalid hex color rejected")
        verify(!defaults.copy(timeDarkColor = it).validated(), "invalid dark color rejected")
        verify(!defaults.copy(timeLightBackground = it).validated(), "invalid light background rejected")
        verify(!defaults.copy(timeDarkBackground = it).validated(), "invalid dark background rejected")
    }
    listOf(-1000, -7, 13, 1000, Int.MIN_VALUE, Int.MAX_VALUE).forEach { value ->
        val unbounded = defaults.copy(marginLeft = value, marginTop = value,
            marginRight = value, marginBottom = value)
        verify(unbounded.validated(), "signed Int margin accepted: $value")
        val typed = Bundle().also(unbounded::writeTimeOptionsTo)
        verify(FeatureOptions.fromBundle(typed) == unbounded, "full Int margin Bundle roundtrip: $value")
        verify(FeatureOptions.fromPreferences(MemoryPrefs(typed.keySet().associateWith { typed.get(it) })) == unbounded,
            "full Int margin preference roundtrip: $value")
    }
    val spacingCases = listOf(
        FeatureOptions.marginDpToLayoutPx(12, 2f) to 24,
        FeatureOptions.marginDpToLayoutPx(-7, 3f) to -21,
        FeatureOptions.marginDpToLayoutPx(Int.MAX_VALUE, 1f) to FeatureOptions.MAX_SAFE_LAYOUT_PX,
        FeatureOptions.marginDpToLayoutPx(Int.MIN_VALUE, 1f) to -FeatureOptions.MAX_SAFE_LAYOUT_PX,
        FeatureOptions.marginDpToLayoutPx(10, Float.NaN) to 0,
        FeatureOptions.marginDpToLayoutPx(10, Float.POSITIVE_INFINITY) to 0,
        FeatureOptions.safeLayoutSum(Int.MAX_VALUE, Int.MAX_VALUE) to FeatureOptions.MAX_SAFE_LAYOUT_PX,
        FeatureOptions.safeLayoutSum(Int.MIN_VALUE, Int.MIN_VALUE) to -FeatureOptions.MAX_SAFE_LAYOUT_PX,
        FeatureOptions.safeLayoutDifference(Int.MIN_VALUE, Int.MAX_VALUE) to -FeatureOptions.MAX_SAFE_LAYOUT_PX)
    spacingCases.forEachIndexed { index, (actual, expected) ->
        verify(actual == expected, "overflow-safe layout conversion/arithmetic case $index: $actual != $expected")
    }
    rejects("margin numeric type remains strict") {
        FeatureOptions.fromBundle(Bundle().apply { putLong(FeatureOptions.KEY_TIME_MARGIN_LEFT, 12L) })
    }
    rejects("string size cannot bypass Float validation") { FeatureOptions.fromBundle(Bundle().apply { putString(FeatureOptions.KEY_TIME_SIZE, "10") }) }
    rejects("Int size cannot bypass Float validation") { FeatureOptions.fromBundle(Bundle().apply { putInt(FeatureOptions.KEY_TIME_SIZE, 10) }) }
    rejects("Double size cannot bypass Float validation") { FeatureOptions.fromBundle(Bundle().apply { putDouble(FeatureOptions.KEY_TIME_SIZE, 10.0) }) }
    rejects("null string is not missing default") { FeatureOptions.fromBundle(Bundle().apply { putString(FeatureOptions.KEY_TIME_PATTERN, null) }) }
    FeatureOptions.booleanKeys.forEach { key ->
        rejects("string boolean is rejected: $key") {
            FeatureOptions.fromBundle(Bundle().apply { putString(key, "true") })
        }
    }
    rejects("numeric profile ID boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putInt(FeatureOptions.KEY_PROFILE_ID, 1) })
    }
    rejects("null profile ID boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putString(FeatureOptions.KEY_PROFILE_ID, null) })
    }
    verify(FeatureOptions.fromBundle(Bundle().apply { putBoolean(FeatureOptions.KEY_PROFILE_ID, false) }) == defaults,
        "false profile ID Bundle bit remains independent")
    rejects("numeric group monitor boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putInt(FeatureOptions.KEY_GROUP_MONITOR, 1) })
    }
    rejects("null group monitor boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putString(FeatureOptions.KEY_GROUP_MONITOR, null) })
    }
    verify(FeatureOptions.fromBundle(Bundle().apply { putBoolean(FeatureOptions.KEY_GROUP_MONITOR, false) }) == defaults,
        "false group monitor Bundle bit remains independent")
    rejects("numeric disable pat boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putInt(FeatureOptions.KEY_DISABLE_PAT, 1) })
    }
    rejects("null disable pat boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putString(FeatureOptions.KEY_DISABLE_PAT, null) })
    }
    verify(FeatureOptions.fromBundle(Bundle().apply { putBoolean(FeatureOptions.KEY_DISABLE_PAT, false) }) == defaults,
        "false disable pat Bundle bit remains independent")
    rejects("numeric invite details boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putInt(FeatureOptions.KEY_INVITE_DETAILS, 1) })
    }
    rejects("null invite details boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putString(FeatureOptions.KEY_INVITE_DETAILS, null) })
    }
    verify(FeatureOptions.fromBundle(Bundle().apply { putBoolean(FeatureOptions.KEY_INVITE_DETAILS, false) }) == defaults,
        "false invite details Bundle bit remains independent")
    rejects("numeric member title boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putInt(FeatureOptions.KEY_MEMBER_TITLE, 1) })
    }
    rejects("null member title boolean is rejected") {
        FeatureOptions.fromBundle(Bundle().apply { putString(FeatureOptions.KEY_MEMBER_TITLE, null) })
    }
    verify(FeatureOptions.fromBundle(Bundle().apply { putBoolean(FeatureOptions.KEY_MEMBER_TITLE, false) }) == defaults,
        "false member title Bundle bit remains independent")
    rejects("Long margin is rejected") { FeatureOptions.fromBundle(Bundle().apply { putLong(FeatureOptions.KEY_TIME_MARGIN_LEFT, 1L) }) }
    verify(!FeatureOptions.fromBundle(Bundle().apply { putFloat(FeatureOptions.KEY_TIME_SIZE, Float.NaN) }).validated(), "NaN survives type parse but fails semantic validation")

    val prefData = bundle.keySet().associateWith { bundle.get(it) }
    verify(FeatureOptions.fromPreferences(MemoryPrefs(prefData)) == sample, "prefs roundtrip matches Bundle key contract")
    verify(FeatureOptions.fromPreferences(MemoryPrefs(mapOf(FeatureOptions.KEY_TIME_SIZE to "oops"))) == defaults, "wrong optional preference type falls back")
    val timeA = Rules.timeKey("account-a", "peer", 10, 99, 1_800_000_000_000L, 1)
    val timeB = Rules.timeKey("account-b", "peer", 10, 99, 1_800_000_000_000L, 1)
    verify(timeA.matches(Regex("[0-9a-f]{64}")) && timeA == Rules.timeKey("account-a", "peer", 10, 99, 1_800_000_000_000L, 1),
        "time override key is stable and hashed")
    verify(timeA != timeB, "time override key is scoped to the current account")
    verify(Rules.validTime(0L) && Rules.validTime(4_102_444_800_000L) && !Rules.validTime(-1L) && !Rules.validTime(4_102_444_800_001L),
        "time override bounds reject negative and post-2100 values")
    val timeEntries = Rules.boundedTimes(mapOf(
        timeA to Rules.TimeEntry(1_800_000_000_000L, 1_700_000_000_000L),
        timeB to Rules.TimeEntry(1_800_000_000_000L - Rules.TTL - 1L, 1_700_000_000_000L)), 1_800_000_000_000L)
    verify(timeEntries.keys == setOf(timeA), "time override pruning removes expired entries")
    val corrupted = FeatureOptions.fromPreferences(MemoryPrefs(mapOf(
        FeatureOptions.KEY_ANTI_RECALL to true, FeatureOptions.KEY_PROFILE_ID to true,
        FeatureOptions.KEY_GROUP_MONITOR to true, FeatureOptions.KEY_DISABLE_PAT to true,
        FeatureOptions.KEY_INVITE_DETAILS to true, FeatureOptions.KEY_MEMBER_TITLE to true, FeatureOptions.KEY_TIME_SIZE to Float.NaN)))
    verify(corrupted == defaults.copy(antiRecall = true, profileId = true, groupMonitor = true, disablePat = true, inviteDetails = true, memberTitle = true), "bad style does not reset independent confirmed feature bits")
    println("PASS $checks FeatureOptions JVM assertions (typed Android test substitutes, not device IPC)")
}
