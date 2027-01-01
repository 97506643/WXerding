package com.luckycry.blackearstud.config

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import com.luckycry.blackearstud.core.GameEmojiRules
import com.luckycry.blackearstud.payment.PaymentPreferenceSchema
import com.luckycry.blackearstud.payment.PaymentSettingsSnapshot
import com.luckycry.blackearstud.xposed.CloseFriendRuntime
import org.json.JSONArray
import java.util.WeakHashMap

/**
 * WeChat-process settings. Construct once with the host Application, on IO, and
 * share [preferences] with every runtime and UI. No IPC/service is involved.
 * [legacy] is only an optional, read-only API-102 preference seed.
 *
 * Android commit() can update its memory map even when disk writing fails. Never
 * expose that map: only successful commits advance the confirmed read facade.
 * Failed disk writes cannot be guaranteed durable across process death; this is
 * deliberately not a claim of transactional crash recovery on Android.
 */
internal class HostSettingsStore(context: Context, private val legacy: SharedPreferences? = null) {
    companion object {
        const val PREFS_NAME = "blackearstud.host.settings.v1"
        const val KEY_DELETE_CONVERSATION_KEEP_HISTORY = "delete_conversation_keep_history_enabled"
        const val KEY_LOCAL_MESSAGE_TIME = "local_message_time_enabled"
        private const val MIGRATED = "host_settings_legacy_seeded_v1"
        private val booleanKeys = FeatureOptions.booleanKeys + CloseFriendOptions.booleanKeys + setOf(
            BlackEarStudSettings.KEY_UNFOLD_LONG_TEXT, BlackEarStudSettings.KEY_GAME_EMOJI_ENABLED,
            WechatThemeOptions.KEY_ENABLED, WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR, WechatThemeOptions.KEY_LIQUID_REFRACTION, WechatThemeOptions.KEY_CHAT_QUICK_BAR,
            WebMenuOptions.KEY_JD_FIRST, WebMenuOptions.KEY_BROWSER_JD_FIRST, WebMenuOptions.KEY_COPY_FIRST,
            MomentsTimeOptions.KEY_ENABLED, MomentsOptions.KEY_FAKE_SWIPE_MENU,
            KEY_DELETE_CONVERSATION_KEEP_HISTORY, KEY_LOCAL_MESSAGE_TIME,
            ComposerHintOptions.KEY_ENABLED,
            ModuleColorOptions.KEY_NAV_GLASS) + LiquidGlassOptions.allowedKeys + WeKitPortKeys.booleanKeys
    }

    private val appContext = context.applicationContext
    private val lock = Any()
    private var local: SharedPreferences? = null
    private var healthy = false
    private var confirmed: Map<String, Any> = emptyMap()
    // Presence, not truthiness: even a local false (or malformed local key) wins.
    private val occupied = mutableSetOf<String>()
    private val dirty = mutableSetOf<String>()
    private val listeners = WeakHashMap<SharedPreferences.OnSharedPreferenceChangeListener, Boolean>()
    private var migrationError = ""

    val preferences: SharedPreferences = ConfirmedPreferences()

    /** A consistent, sanitized host-settings snapshot for the module backup format. */
    fun backupSnapshot(): Map<String, Any> = synchronized(lock) {
        check(healthy) { "Settings storage is unavailable" }
        confirmed.filterKeys { it != MIGRATED && it != CloseFriendOptions.KEY_DATA && it != CloseFriendOptions.KEY_CONTROLS &&
            it != CloseFriendOptions.KEY_TEMP_REVEAL_UNTIL && !CloseFriendOptions.isTempRevealKey(it) }.toMap()
    }

    /** Replace host settings only after the caller has validated the complete archive. */
    fun restoreBackup(values: Map<String, Any>): Boolean {
        val notifications = mutableSetOf<String>()
        val ok = synchronized(lock) {
            if (!healthy || values.size > 512) return@synchronized false
            val clean = runCatching { sanitize(values) }.getOrNull() ?: return@synchronized false
            if (clean.keys != values.keys || values.keys.any { it == MIGRATED || it == CloseFriendOptions.KEY_DATA || it == CloseFriendOptions.KEY_CONTROLS ||
                    it == CloseFriendOptions.KEY_TEMP_REVEAL_UNTIL || CloseFriendOptions.isTempRevealKey(it) }) return@synchronized false
            // An ordinary preferences ZIP must not disclose or replace private lists or search commands.
            val next = clean + confirmed.filterKeys { it == CloseFriendOptions.KEY_DATA || it == CloseFriendOptions.KEY_CONTROLS } + (MIGRATED to true)
            notifications.addAll(confirmed.keys + next.keys)
            notifications.removeAll { confirmed[it] == next[it] }
            commit(next)
        }
        if (ok) {
            val observers = synchronized(lock) { listeners.keys.toList() }
            for (key in notifications) for (observer in observers) {
                try { observer.onSharedPreferenceChanged(preferences, key) } catch (_: RuntimeException) { }
            }
        }
        return ok
    }

    init {
        try {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val values = raw.all
            occupied.addAll(values.keys)
            confirmed = sanitize(values) + if (values[MIGRATED] == true) mapOf(MIGRATED to true) else emptyMap()
            local = raw
            healthy = true
            // No observers exist during construction.
            migrate()
        } catch (_: Exception) {
            // No exception message, key value, account identifier or chat content escapes.
            confirmed = emptyMap()
            healthy = false
        }
    }

    /** Synchronous and serialized, including validation, revision selection and disk commit. Call on IO. */
    fun call(method: String, arg: String? = null, extras: Bundle? = null, stillCurrent: (() -> Boolean)? = null): Bundle {
        val notifications = mutableSetOf<String>()
        val result = synchronized(lock) {
            fun contextCurrent() = stillCurrent == null || runCatching(stillCurrent).getOrDefault(false)
            if (!contextCurrent()) return@synchronized snapshot(false, "LOCAL_CONTEXT_CHANGED")
            // Validate before any storage side effect, exactly as the old narrow call contract.
            val updates = operation(method, arg, extras)
            if (!healthy) return@synchronized snapshot(false, "LOCAL_READ_FAILED")
            notifications.addAll(migrate())
            if (method == "getSnapshot") {
                snapshot(true, migrationError)
            } else {
                // Recheck after optional migration and immediately before disk write. Account
                // changes are not globally atomic with Android commit; no stronger claim is made.
                if (!contextCurrent()) return@synchronized snapshot(false, "LOCAL_CONTEXT_CHANGED")
                if (method == "setPaymentOptionsIfUnchanged") {
                    require(extras?.getString(PaymentSettingsSnapshot.EXPECTED_KEY) ==
                        PaymentSettingsSnapshot.fingerprint(checkNotNull(arg),confirmed)) { "Payment settings changed; reopen the editor" }
                }
                val next = confirmed.toMutableMap().apply { putAll(updates) }
                if (method == "setSequences") {
                    val previous = confirmed[BlackEarStudSettings.KEY_SEQUENCE_REVISION] as? Long ?: 0L
                    if (previous == Long.MAX_VALUE) return@synchronized snapshot(false, "LOCAL_REVISION_EXHAUSTED")
                    next[BlackEarStudSettings.KEY_SEQUENCE_REVISION] = maxOf(System.currentTimeMillis(), previous + 1L)
                }
                val changed = next.keys.filter { confirmed[it] != next[it] }
                if (commit(next)) {
                    notifications.addAll(changed)
                    snapshot(true, "")
                } else snapshot(false, "LOCAL_COMMIT_FAILED")
            }
        }
        // Never invoke client code while holding our transaction lock.
        val observers = synchronized(lock) { listeners.keys.toList() }
        for (key in notifications) for (observer in observers) {
            try { observer.onSharedPreferenceChanged(preferences, key) } catch (_: RuntimeException) { }
        }
        return result
    }

    private fun migrate(): Set<String> {
        if (!healthy || confirmed[MIGRATED] == true || legacy == null) return emptySet()
        val seed = try { sanitize(legacy.all) } catch (_: Exception) {
            migrationError = "LOCAL_SEED_READ_FAILED"
            return emptySet()
        }
        // New ordering and capsule color keys must not be imported from the remote legacy schema.
        val missing = seed.filterKeys {
            it !in occupied && it != ChatQuickActionOptions.KEY_PERSONAL &&
                it != ChatQuickActionOptions.KEY_GROUP && it != WebMenuOptions.KEY_COPY_FIRST &&
                it != WebMenuOptions.KEY_BROWSER_JD_FIRST &&
                it != ModuleColorOptions.KEY_COMPOSER_CAPSULE && it != RecallStyleOptions.KEY_NOTICE &&
                it != KEY_DELETE_CONVERSATION_KEEP_HISTORY && it != ComposerHintOptions.KEY_ENABLED &&
                it != KEY_LOCAL_MESSAGE_TIME &&
                it !in CloseFriendOptions.booleanKeys && it != CloseFriendOptions.KEY_CONTROLS && it != CloseFriendOptions.KEY_DATA && it != CloseFriendOptions.KEY_TEMP_REVEAL_UNTIL && !CloseFriendOptions.isTempRevealKey(it) &&
                it !in ComposerHintOptions.allowedKeys
        }
        val next = confirmed + missing + (MIGRATED to true)
        return if (commit(next)) {
            migrationError = ""
            missing.keys
        } else {
            migrationError = "LOCAL_SEED_COMMIT_FAILED"
            emptySet()
        }
    }

    /** Also repairs optimistic leftovers from earlier failed commits before another commit. */
    private fun commit(next: Map<String, Any>): Boolean {
        val removed = (confirmed.keys + dirty).filter { it !in next }
        val touched = next.keys + dirty + removed
        val ok = try {
            val editor = checkNotNull(local).edit()
            for (key in removed) editor.remove(key)
            for ((key, value) in next) when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
            }
            editor.commit()
        } catch (_: Exception) { false }
        if (ok) {
            confirmed = next.toMap()
            occupied.addAll(next.keys)
            dirty.clear()
        } else dirty.addAll(touched)
        return ok
    }

    @Suppress("DEPRECATION")
    private fun operation(method: String, arg: String?, extras: Bundle?): Map<String, Any> {
        fun keys(expected: Set<String>) {
            require(arg == null && extras != null && extras.keySet() == expected) { "Invalid settings parameters" }
        }
        fun value(key: String): Any = extras?.get(key) ?: throw IllegalArgumentException("Invalid settings primitive")
        fun string(key: String): String = value(key) as? String ?: throw IllegalArgumentException("Invalid settings primitive")
        return when (method) {
            "getSnapshot" -> {
                require(arg == null && (extras == null || extras.isEmpty)) { "Invalid settings parameters" }
                emptyMap()
            }
            "setCloseFriendControls" -> {
                keys(setOf("value", "expected"))
                val key = CloseFriendOptions.KEY_CONTROLS
                val old = preferences.getString(key, null) ?: CloseFriendOptions.Controls().encode()
                require(old == string("expected")) { "Close-friend controls changed" }
                val next = requireNotNull(CloseFriendOptions.Controls.parse(string("value")))
                mapOf(key to next.encode())
            }
            "setCloseFriendList" -> {
                keys(setOf("account", "ids", "expected"))
                val account = string("account")
                require(CloseFriendRuntime.accountTag(appContext.classLoader) == account) { "WeChat account changed; reopen the list" }
                fun readIds(raw: String): List<String> {
                    val payload = JSONArray(raw)
                    require(payload.length() <= 500) { "Close-friend list is too large" }
                    val ids = ArrayList<String>(payload.length())
                    for (index in 0 until payload.length()) {
                        val id = payload.get(index) as? String ?: throw IllegalArgumentException("Invalid contact ID")
                        require(CloseFriendOptions.validId(id)) { "Invalid contact ID" }
                        ids += id
                    }
                    require(ids.distinct().size == ids.size) { "Duplicate contact ID" }
                    return ids
                }
                val ids = readIds(string("ids"))
                val expected = readIds(string("expected"))
                val saved = CloseFriendOptions.read(preferences)
                require(saved.ids(account) == expected.toSet()) { "Close-friend list changed; reopen the editor" }
                buildMap<String, Any> {
                    put(CloseFriendOptions.KEY_DATA, saved.withIds(account, ids).encode())
                    // A new list must not inherit a previous temporary reveal.
                    if (ids.toSet() != expected.toSet()) put(CloseFriendOptions.tempRevealKey(account), 0L)
                }
            }
            "setLong" -> {
                keys(setOf("account", "key", "value"))
                val account = string("account")
                require(CloseFriendRuntime.accountTag(appContext.classLoader) == account) { "WeChat account changed; reopen the editor" }
                val key = string("key")
                require(key == CloseFriendOptions.tempRevealKey(account)) { "Invalid long key" }
                val until = value("value") as? Long ?: throw IllegalArgumentException("Invalid settings primitive")
                val now = System.currentTimeMillis()
                require(until == 0L || (CloseFriendOptions.remainingMs(until, now) > 0L &&
                    CloseFriendOptions.read(preferences).ids(account).isNotEmpty())) { "Invalid temporary display window" }
                mapOf(key to until)
            }
            "setChatQuickActionOptions" -> {
                keys(setOf("kind", "order", "expected"))
                val kind = when (string("kind")) {
                    "personal" -> ChatQuickActionOptions.Kind.PERSONAL
                    "group" -> ChatQuickActionOptions.Kind.GROUP
                    else -> throw IllegalArgumentException("Invalid chat kind")
                }
                val key = ChatQuickActionOptions.key(kind)
                val previous = ChatQuickActionOptions.encode(ChatQuickActionOptions.read(kind, confirmed[key] as? String))
                require(string("expected") == previous) { "Chat action settings changed; reopen the editor" }
                val normalized = ChatQuickActionOptions.normalize(kind, string("order"))
                    ?: throw IllegalArgumentException("Invalid chat action order")
                mapOf(key to normalized)
            }
            "setBoolean" -> {
                keys(setOf("key", "value"))
                val key = string("key")
                require(key in booleanKeys) { "Invalid boolean key" }
                val bit = value("value") as? Boolean ?: throw IllegalArgumentException("Invalid settings primitive")
                // Editing the old app-bar switch must not also change an inherited grid value.
                // Freeze the prior effective grid bit in this same confirmed commit.
                if (key == WebMenuOptions.KEY_JD_FIRST && !preferences.contains(WebMenuOptions.KEY_BROWSER_JD_FIRST)) {
                    mapOf(key to bit, WebMenuOptions.KEY_BROWSER_JD_FIRST to WebMenuOptions.browserJdFirst(preferences))
                } else mapOf(key to bit)
            }
            "blockPaymentGroup" -> {
                keys(setOf("expected", "bindings"))
                require(string("expected") == (confirmed[com.luckycry.blackearstud.payment.RedPacketRuleConfig.KEY_BINDINGS] as? String ?: "")) { "Payment rules changed" }
                val patch = mapOf(com.luckycry.blackearstud.payment.RedPacketRuleConfig.KEY_BINDINGS to string("bindings"))
                PaymentPreferenceSchema.sanitize(PaymentPreferenceSchema.RED_PACKET, patch)
            }
            "setPaymentOptions", "setPaymentOptionsIfUnchanged" -> {
                require(arg in PaymentPreferenceSchema.featureIds && extras != null && !extras.isEmpty) { "Invalid payment feature" }
                val feature = checkNotNull(arg)
                val compared = method == "setPaymentOptionsIfUnchanged"
                if (compared) {
                    val expected = extras.get(PaymentSettingsSnapshot.EXPECTED_KEY) as? String
                    require(expected != null && expected.matches(Regex("[a-f0-9]{64}")) &&
                        expected == PaymentSettingsSnapshot.fingerprint(feature,confirmed)) { "Payment settings changed; reopen the editor" }
                }
                val keys=extras.keySet().filter { !compared || it != PaymentSettingsSnapshot.EXPECTED_KEY }
                require(keys.isNotEmpty()) { "Empty payment update" }
                val patch = PaymentPreferenceSchema.sanitize(feature, keys.associateWith { extras.get(it) })
                val candidate = PaymentPreferenceSchema.defaults(feature) +
                    confirmed.filterKeys { it in PaymentPreferenceSchema.allowedKeys(feature) } + patch
                PaymentPreferenceSchema.sanitize(feature, candidate) // validate merged cross-field constraints before disk I/O
                patch
            }
            "setModuleColors" -> {
                require(arg == null && extras != null) { "Invalid settings parameters" }
                val supplied = extras.keySet()
                val legacyKeys = setOf(ModuleColorOptions.KEY_ACCENT, ModuleColorOptions.KEY_TRACK)
                require((supplied.size == 1 && supplied.first() in ModuleColorOptions.allowedKeys) ||
                    supplied == legacyKeys || supplied == ModuleColorOptions.allowedKeys) {
                    "Invalid settings parameters"
                }
                // call() merges only these keys into the latest confirmed state under lock.
                supplied.associateWith { key ->
                    ModuleColorOptions.normalizeColor(string(key)) ?: throw IllegalArgumentException("Invalid module color")
                }
            }
            "setComposerHintOptions" -> {
                require(arg == null && extras != null && extras.keySet() == ComposerHintOptions.allowedKeys) {
                    "Invalid composer hint parameters"
                }
                val options = try { ComposerHintOptions.fromBundle(extras).normalized() }
                    catch (_: IllegalArgumentException) { null }
                    ?: throw IllegalArgumentException("Invalid composer hint options")
                options.preferenceMap()
            }
            "setMomentsTimeColors" -> {
                keys(MomentsTimeOptions.allowedColorKeys)
                MomentsTimeOptions.allowedColorKeys.associateWith { key ->
                    MomentsTimeOptions.normalizeColor(string(key)) ?: throw IllegalArgumentException("Invalid time color")
                }
            }
            "setModuleTheme" -> {
                keys(setOf("value"))
                val theme = string("value")
                require(ModuleTheme.isValid(theme)) { "Invalid module theme" }
                mapOf(ModuleTheme.KEY to theme)
            }
            "setDiceResult", "setRpsResult" -> {
                keys(setOf("value"))
                val result = value("value") as? Int ?: throw IllegalArgumentException("Invalid settings primitive")
                val dice = method == "setDiceResult"
                require(result in if (dice) 1..6 else 1..3) { "Invalid game result" }
                mapOf((if (dice) BlackEarStudSettings.KEY_DICE_RESULT else BlackEarStudSettings.KEY_RPS_RESULT) to result)
            }
            "setGameMode" -> {
                keys(setOf("value"))
                val mode = string("value")
                require(validMode(mode)) { "Invalid game mode" }
                mapOf(BlackEarStudSettings.KEY_GAME_MODE to mode)
            }
            "setSequences" -> {
                keys(setOf("dice", "rps"))
                val dice = string("dice")
                val rps = string("rps")
                require(GameEmojiRules.validSequence(GameEmojiRules.Game.DICE, dice) &&
                    GameEmojiRules.validSequence(GameEmojiRules.Game.RPS, rps)) { "Invalid game sequence" }
                mapOf(BlackEarStudSettings.KEY_DICE_SEQUENCE to dice, BlackEarStudSettings.KEY_RPS_SEQUENCE to rps)
            }
            "setMomentsNotifyOptions", "setMomentsRetentionOptions", "setMomentsFakeOptions" -> {
                val group = when (method) {
                    "setMomentsNotifyOptions" -> MomentsOptions.notifyKeys
                    "setMomentsRetentionOptions" -> MomentsOptions.retentionKeys
                    else -> MomentsOptions.fakeKeys
                }
                keys(group)
                val options = try { MomentsOptions.fromBundle(checkNotNull(extras)) }
                    catch (_: IllegalArgumentException) { throw IllegalArgumentException("Invalid moments style primitive") }
                require(options.validated()) { "Invalid moments options" }
                options.preferenceMap().filterKeys { it in group }
            }
            "setMomentsOptions" -> {
                keys(MomentsOptions.allowedKeys)
                val options = try { MomentsOptions.fromBundle(checkNotNull(extras)) }
                    catch (_: IllegalArgumentException) { throw IllegalArgumentException("Invalid moments style primitive") }
                require(options.validated()) { "Invalid moments options" }
                options.preferenceMap()
            }
            "resetMomentsFakeOptions" -> {
                require(arg == null && (extras == null || extras.isEmpty)) { "Invalid settings parameters" }
                MomentsOptions().preferenceMap().filterKeys { it in MomentsOptions.fakeKeys }
            }
            "setRecallStyle" -> {
                val legacyKeys = setOf(RecallStyleOptions.KEY_SIZE, RecallStyleOptions.KEY_LIGHT, RecallStyleOptions.KEY_DARK)
                require(arg == null && extras != null &&
                    (extras.keySet() == RecallStyleOptions.allowedKeys || extras.keySet() == legacyKeys)) {
                    "Invalid recall style parameters"
                }
                val options = RecallStyleOptions.fromBundle(checkNotNull(extras))
                require(options.validated()) { "Invalid recall style" }
                val complete = if (RecallStyleOptions.KEY_NOTICE in extras.keySet()) options
                    else options.copy(noticeText = RecallStyleOptions.fromPreferences(preferences).noticeText)
                complete.preferenceMap()
            }
            "setMemberTitleOptions" -> {
                keys(MemberTitleOptions.allowedKeys)
                val options = try { MemberTitleOptions.fromBundle(checkNotNull(extras)) }
                    catch (_: IllegalArgumentException) { throw IllegalArgumentException("Invalid title style primitive") }
                require(options.validated()) { "Invalid title style" }
                options.preferenceMap()
            }
            "setTimeOptions" -> {
                keys(FeatureOptions.allowedTimeKeys)
                val options = try { FeatureOptions.fromBundle(checkNotNull(extras)) }
                    catch (_: IllegalArgumentException) { throw IllegalArgumentException("Invalid time style primitive") }
                require(options.validated()) { "Invalid time style" }
                FeatureOptions.allowedTimeKeys.associateWith { value(it) }
            }
            else -> throw IllegalArgumentException("Unsupported settings operation")
        }
    }

    /** Known, exact primitive types only. An invalid style group never discards valid switches. */
    private fun sanitize(values: Map<String, *>): Map<String, Any> {
        val result = mutableMapOf<String, Any>()
        for (key in booleanKeys) (values[key] as? Boolean)?.let { result[key] = it }
        CloseFriendOptions.Controls.parse(values[CloseFriendOptions.KEY_CONTROLS] as? String)?.let {
            result[CloseFriendOptions.KEY_CONTROLS] = it.encode()
        }
        (values[CloseFriendOptions.KEY_DATA] as? String)?.let(CloseFriendOptions::parse)
            ?.let { result[CloseFriendOptions.KEY_DATA] = it.encode() }
        for ((key, value) in values) if (CloseFriendOptions.isTempRevealKey(key)) {
            (value as? Long)?.takeIf { CloseFriendOptions.remainingMs(it) > 0L }
                ?.let { result[key] = it }
        }
        // Preserve presence for this inheriting switch: corruption must fail closed,
        // not become an absent key that inherits an enabled web-app bar preference.
        if (values.containsKey(WebMenuOptions.KEY_BROWSER_JD_FIRST)) {
            result[WebMenuOptions.KEY_BROWSER_JD_FIRST] = values[WebMenuOptions.KEY_BROWSER_JD_FIRST] as? Boolean ?: false
        }
        for (kind in ChatQuickActionOptions.Kind.entries) {
            val key = ChatQuickActionOptions.key(kind)
            if (values.containsKey(key)) {
                // A corrupted present key must not silently re-enable default buttons.
                result[key] = (values[key] as? String)?.let { ChatQuickActionOptions.normalize(kind, it) } ?: "-"
            }
        }
        (values[BlackEarStudSettings.KEY_DICE_RESULT] as? Int)?.takeIf { it in 1..6 }
            ?.let { result[BlackEarStudSettings.KEY_DICE_RESULT] = it }
        (values[BlackEarStudSettings.KEY_RPS_RESULT] as? Int)?.takeIf { it in 1..3 }
            ?.let { result[BlackEarStudSettings.KEY_RPS_RESULT] = it }
        (values[BlackEarStudSettings.KEY_GAME_MODE] as? String)?.takeIf(::validMode)
            ?.let { result[BlackEarStudSettings.KEY_GAME_MODE] = it }
        for ((key, game) in listOf(BlackEarStudSettings.KEY_DICE_SEQUENCE to GameEmojiRules.Game.DICE,
            BlackEarStudSettings.KEY_RPS_SEQUENCE to GameEmojiRules.Game.RPS)) {
            (values[key] as? String)?.takeIf { GameEmojiRules.validSequence(game, it) }?.let { result[key] = it }
        }
        (values[BlackEarStudSettings.KEY_SEQUENCE_REVISION] as? Long)?.takeIf { it >= 0L }
            ?.let { result[BlackEarStudSettings.KEY_SEQUENCE_REVISION] = it }
        val style = Bundle()
        val styleValues = mutableMapOf<String, Any>()
        for (key in FeatureOptions.allowedTimeKeys) {
            val value = values[key]
            when {
                key in FeatureOptions.timeStringKeys && value is String -> style.putString(key, value)
                key in FeatureOptions.timeMarginKeys && value is Int -> style.putInt(key, value)
                key == FeatureOptions.KEY_TIME_SIZE && value is Float -> style.putFloat(key, value)
                else -> continue
            }
            styleValues[key] = checkNotNull(value)
        }
        if (FeatureOptions.fromBundle(style).validated()) result.putAll(styleValues)
        val titles = Bundle()
        val titleValues = mutableMapOf<String, Any>()
        var titleTypesValid = true
        for (key in MemberTitleOptions.allowedKeys) {
            if (!values.containsKey(key)) continue
            val value = values[key]
            when {
                key in MemberTitleOptions.stringKeys && value is String -> titles.putString(key, value)
                key in MemberTitleOptions.intKeys && value is Int -> titles.putInt(key, value)
                key in MemberTitleOptions.floatKeys && value is Float -> titles.putFloat(key, value)
                key in MemberTitleOptions.booleanKeys && value is Boolean -> titles.putBoolean(key, value)
                else -> { titleTypesValid = false; continue }
            }
            titleValues[key] = checkNotNull(value)
        }
        if (titleTypesValid && runCatching { MemberTitleOptions.fromBundle(titles).validated() }.getOrDefault(false)) {
            result.putAll(titleValues)
        }
        for (group in listOf(MomentsOptions.notifyKeys, MomentsOptions.retentionKeys, MomentsOptions.fakeKeys)) {
            val candidate = Bundle()
            val accepted = mutableMapOf<String, Any>()
            var validTypes = true
            for (key in group) {
                if (!values.containsKey(key)) continue
                val value = values[key]
                when {
                    key in MomentsOptions.stringKeys && value is String -> candidate.putString(key, value)
                    key in MomentsOptions.booleanKeys && value is Boolean -> candidate.putBoolean(key, value)
                    key in MomentsOptions.intKeys && value is Int -> candidate.putInt(key, value)
                    else -> { validTypes = false; continue }
                }
                accepted[key] = checkNotNull(value)
            }
            if (validTypes && runCatching { MomentsOptions.fromBundle(candidate).validated() }.getOrDefault(false)) result.putAll(accepted)
        }
        val recall = Bundle()
        var recallValid = true
        val legacyRecallKeys = RecallStyleOptions.allowedKeys - RecallStyleOptions.KEY_NOTICE
        for (key in legacyRecallKeys) if (values.containsKey(key)) {
            when (val value = values[key]) {
                is Float -> if (key == RecallStyleOptions.KEY_SIZE) recall.putFloat(key, value) else recallValid = false
                is String -> if (key != RecallStyleOptions.KEY_SIZE) recall.putString(key, value) else recallValid = false
                else -> recallValid = false
            }
        }
        if (recallValid && runCatching { RecallStyleOptions.fromBundle(recall).validated() }.getOrDefault(false)) {
            result.putAll(RecallStyleOptions.fromBundle(recall).preferenceMap().filterKeys { it in values })
        }
        (values[RecallStyleOptions.KEY_NOTICE] as? String)?.takeIf(RecallStyleOptions::validNotice)
            ?.let { result[RecallStyleOptions.KEY_NOTICE] = it }
        for (key in ModuleColorOptions.allowedKeys + MomentsTimeOptions.allowedColorKeys) {
            (values[key] as? String)?.let(ModuleColorOptions::normalizeColor)?.let { result[key] = it }
        }
        val composerHintBundle = Bundle()
        var composerHintValid = true
        for (key in ComposerHintOptions.allowedKeys) {
            if (!values.containsKey(key)) continue
            when (val value = values[key]) {
                is String -> composerHintBundle.putString(key, value)
                else -> composerHintValid = false
            }
        }
        val composerHint = if (composerHintValid) runCatching {
            ComposerHintOptions.fromBundle(composerHintBundle).normalized()
        }.getOrNull() else null
        if (composerHint != null) {
            composerHint.preferenceMap().filterKeys { it in values }.let(result::putAll)
        }
        (values[ModuleTheme.KEY] as? String)?.takeIf(ModuleTheme::isValid)
            ?.let { result[ModuleTheme.KEY] = it }
        for (feature in PaymentPreferenceSchema.featureIds) {
            val candidate = values.filterKeys { it in PaymentPreferenceSchema.allowedKeys(feature) }
            // A malformed payment group must not accidentally reactivate a default rule.
            runCatching { PaymentPreferenceSchema.sanitize(feature, candidate) }.getOrNull()?.let(result::putAll)
        }
        return result
    }

    private fun validMode(mode: String) = mode == BlackEarStudSettings.MODE_FIXED ||
        mode == BlackEarStudSettings.MODE_SEQUENCE || mode == BlackEarStudSettings.MODE_MANUAL

    private fun snapshot(ok: Boolean, error: String): Bundle = Bundle().apply {
        putBoolean("ok", ok)
        putString("errorCode", error)
        putBoolean("serviceReady", healthy)
        putBoolean("saving", false)
        putBoolean("unfoldLongText", preferences.getBoolean(BlackEarStudSettings.KEY_UNFOLD_LONG_TEXT, false))
        putBoolean("gameEmojiEnabled", preferences.getBoolean(BlackEarStudSettings.KEY_GAME_EMOJI_ENABLED, false))
        putInt("diceResult", preferences.getInt(BlackEarStudSettings.KEY_DICE_RESULT, 1))
        putInt("rpsResult", preferences.getInt(BlackEarStudSettings.KEY_RPS_RESULT, 1))
        putString("gameMode", preferences.getString(BlackEarStudSettings.KEY_GAME_MODE, BlackEarStudSettings.MODE_FIXED))
        putString("diceSequence", preferences.getString(BlackEarStudSettings.KEY_DICE_SEQUENCE, "123456"))
        putString("rpsSequence", preferences.getString(BlackEarStudSettings.KEY_RPS_SEQUENCE, "123"))
        putLong("sequenceRevision", preferences.getLong(BlackEarStudSettings.KEY_SEQUENCE_REVISION, 0L))
        FeatureOptions.fromPreferences(preferences).writeTo(this)
        MemberTitleOptions.fromPreferences(preferences).writeTo(this)
        MomentsOptions.fromPreferences(preferences).writeTo(this)
        putBoolean(MomentsOptions.KEY_FAKE_SWIPE_MENU, preferences.getBoolean(MomentsOptions.KEY_FAKE_SWIPE_MENU, false))
        putBoolean(KEY_DELETE_CONVERSATION_KEEP_HISTORY, preferences.getBoolean(KEY_DELETE_CONVERSATION_KEEP_HISTORY, false))
        putBoolean(KEY_LOCAL_MESSAGE_TIME, preferences.getBoolean(KEY_LOCAL_MESSAGE_TIME, false))
        val closeFriendAccount = CloseFriendRuntime.accountTag(appContext.classLoader).orEmpty()
        val closeFriendIds = if (closeFriendAccount.isBlank()) emptySet() else CloseFriendOptions.read(preferences).ids(closeFriendAccount)
        for (option in CloseFriendOptions.Switch.entries) putBoolean(option.key, preferences.getBoolean(option.key, option.default))
        putString(CloseFriendOptions.KEY_CONTROLS, preferences.getString(CloseFriendOptions.KEY_CONTROLS, null))
        putString("closeFriendAccount", closeFriendAccount)
        putString("closeFriendIds", JSONArray(closeFriendIds.sorted()).toString())
        putLong(CloseFriendOptions.KEY_TEMP_REVEAL_UNTIL,
            closeFriendAccount.takeIf { it.isNotBlank() }?.let { preferences.getLong(CloseFriendOptions.tempRevealKey(it), 0L) } ?: 0L)
        putBoolean(CloseFriendOptions.KEY_HIDE_CONVERSATIONS,
            preferences.getBoolean(CloseFriendOptions.KEY_HIDE_CONVERSATIONS, CloseFriendOptions.DEFAULT_HIDE_CONVERSATIONS))
        putBoolean(CloseFriendOptions.KEY_HIDE_CONTACTS,
            preferences.getBoolean(CloseFriendOptions.KEY_HIDE_CONTACTS, CloseFriendOptions.DEFAULT_HIDE_CONTACTS))
        putBoolean(CloseFriendOptions.KEY_HIDE_HISTORY,
            preferences.getBoolean(CloseFriendOptions.KEY_HIDE_HISTORY, CloseFriendOptions.DEFAULT_HIDE_HISTORY))
        putBoolean(CloseFriendOptions.KEY_HIDE_AT_SOMEONE,
            preferences.getBoolean(CloseFriendOptions.KEY_HIDE_AT_SOMEONE, CloseFriendOptions.DEFAULT_HIDE_AT_SOMEONE))
        putBoolean(CloseFriendOptions.KEY_SHAKE_TO_HIDE,
            preferences.getBoolean(CloseFriendOptions.KEY_SHAKE_TO_HIDE, CloseFriendOptions.DEFAULT_SHAKE_TO_HIDE))
        putBoolean(ModuleColorOptions.KEY_NAV_GLASS, preferences.getBoolean(ModuleColorOptions.KEY_NAV_GLASS, true))
        RecallStyleOptions.fromPreferences(preferences).writeTo(this)
        putString(ModuleTheme.KEY, preferences.getString(ModuleTheme.KEY, ModuleTheme.DEFAULT))
        putBoolean(WechatThemeOptions.KEY_ENABLED, preferences.getBoolean(WechatThemeOptions.KEY_ENABLED, false))
        putBoolean(WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR, preferences.getBoolean(WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR, false))
        putBoolean(WechatThemeOptions.KEY_LIQUID_REFRACTION, preferences.getBoolean(WechatThemeOptions.KEY_LIQUID_REFRACTION, false))
        putBoolean(WechatThemeOptions.KEY_CHAT_QUICK_BAR, preferences.getBoolean(WechatThemeOptions.KEY_CHAT_QUICK_BAR, false))
        putBoolean(ComposerHintOptions.KEY_ENABLED, preferences.getBoolean(ComposerHintOptions.KEY_ENABLED, false))
        for (kind in ChatQuickActionOptions.Kind.entries) {
            val key = ChatQuickActionOptions.key(kind)
            val fallback = ChatQuickActionOptions.encode(ChatQuickActionOptions.default(kind))
            putString(key, preferences.getString(key, fallback) ?: fallback)
        }
        putBoolean(WebMenuOptions.KEY_JD_FIRST, WebMenuOptions.jdFirst(preferences))
        putBoolean(WebMenuOptions.KEY_BROWSER_JD_FIRST, WebMenuOptions.browserJdFirst(preferences))
        putBoolean(WebMenuOptions.KEY_COPY_FIRST, WebMenuOptions.copyFirst(preferences))
        MomentsTimeOptions.writeTo(this, preferences)
        ModuleColorOptions.fromPreferences(preferences).writeTo(this)
        ComposerHintOptions.fromPreferences(preferences).writeTo(this)
        for ((key, value) in LiquidGlassOptions.fromPreferences(preferences).preferenceMap()) {
            putBoolean(key, value as Boolean)
        }
    }

    private inner class ConfirmedPreferences : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = synchronized(lock) { HashMap(confirmed) }
        override fun contains(key: String?): Boolean = synchronized(lock) { confirmed.containsKey(key) }
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = read(key, defValue)
        override fun getInt(key: String?, defValue: Int): Int = read(key, defValue)
        override fun getLong(key: String?, defValue: Long): Long = read(key, defValue)
        override fun getFloat(key: String?, defValue: Float): Float = read(key, defValue)
        override fun getString(key: String?, defValue: String?): String? = synchronized(lock) {
            if (confirmed.containsKey(key)) confirmed[key] as String else defValue
        }
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = synchronized(lock) {
            if (confirmed.containsKey(key)) throw ClassCastException("Not a string set")
            defValues?.toMutableSet()
        }
        override fun edit(): SharedPreferences.Editor = throw UnsupportedOperationException("Use HostSettingsStore.call")
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) synchronized(lock) { listeners[listener] = true }
        }
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            synchronized(lock) { listeners.remove(listener) }
        }
        private inline fun <reified T> read(key: String?, default: T): T = synchronized(lock) {
            if (confirmed.containsKey(key)) confirmed[key] as T else default
        }
    }
}
