package com.luckycry.blackearstud.payment

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** User-writable settings only. Does not expose counters, account caches or native identifiers. */
object PaymentPreferenceSchema {
    const val RED_PACKET = "auto_redpacket"
    const val GIFT = "auto_gift"
    const val TRANSFER = "auto_transfer"
    const val FAKE_BALANCE = "fake_wallet_balance"
    const val DETAILS = "hchat_red_packet_details"
    const val DETAILS_ENABLE = "red_packet_details_enable"
    private const val MAX_TEXT = 16_384
    private const val MAX_JSON = 262_144
    private const val MAX_ITEMS = 256
    private const val MAX_DEPTH = 16
    private const val MAX_DELAY = 600_000L

    enum class Type { BOOLEAN, INT, LONG, STRING }
    data class Field(val key: String, val type: Type, val defaultValue: Any,
                     val min: Long? = null, val max: Long? = null,
                     val choices: Set<String>? = null, val jsonKind: String? = null)

    private fun bool(key: String) = Field(key, Type.BOOLEAN, false)
    private fun int(key: String, default: Int = 0, min: Long = 0, max: Long = 2) =
        Field(key, Type.INT, default, min, max)
    private fun long(key: String, default: Long = 0, max: Long = MAX_DELAY) =
        Field(key, Type.LONG, default, 0, max)
    private fun text(key: String, default: String = "", choices: Set<String>? = null) =
        Field(key, Type.STRING, default, choices = choices)
    private fun json(key: String, kind: String) = Field(key, Type.STRING, "", jsonKind = kind)

    private val redPacketFields: List<Field> = buildList {
        listOf("hb_auto_enable", "hb_skip_self", "hb_auto_close", "hb_block_new_group_enable",
            "hb_wish_enable", "hb_wish_random", "hb_fake_packet_enable", "hb_fake_packet_receive_enable",
            "hb_notify_system_enable", "hb_notify_toast_enable", "hb_notify_sound_enable",
            "hb_notify_vibrate_enable", "hb_announce_enable", "hb_notify_failed_system_enable",
            "hb_notify_failed_toast_enable", "hb_reply_enable", "hb_reply_random",
            "hb_reply_custom_enable").forEach { add(bool(it)) }
        add(int("hb_grab_mode", 1, max = 1))
        add(int("hb_check_times", 10, min = 3, max = 100))
        add(int("hb_auto_mode")); add(int("hb_auto_delay_mode"))
        add(int("hb_auto_delay_value", max = MAX_DELAY)); add(int("hb_auto_delay_unit", max = 1))
        add(int("hb_auto_delay_random_min", max = MAX_DELAY)); add(int("hb_auto_delay_random_max", max = MAX_DELAY))
        add(int("hb_kw_mode")); add(int("hb_notify_sound_mode", max = 1))
        add(int("hb_reply_delay_value", 1, max = MAX_DELAY)); add(int("hb_reply_delay_unit", 1, max = 1))
        add(int("hb_reply_type", 1, max = 9)); add(int("hb_reply_media_delay", max = MAX_DELAY))
        listOf("hb_auto_whitelist", "hb_auto_blacklist", "hb_keywords", "hb_wish_text",
            "hb_wish_templates", "hb_notify_sound_uri", "hb_notify_title", "hb_notify_failed_title",
            "hb_reply_media_paths").forEach { add(text(it)) }
        add(text("hb_notify_text", "抢到红包 {amount} 元"))
        add(text("hb_notify_toast_text", "抢到红包 {amount} 元"))
        add(text("hb_notify_failed_text", "未抢到红包")); add(text("hb_notify_failed_toast_text", "未抢到红包"))
        add(text("hb_announce_text", "抢到红包 {amount} 元"))
        add(text("hb_reply_text", "谢谢老板")); add(text("hb_reply_templates", "谢谢老板"))
        add(text("hb_time_format", PaymentTemplateTimeFormatter.DEFAULT_PATTERN))
        add(json(RedPacketRuleConfig.KEY_TEMPLATES, "redTemplates"))
        add(json(RedPacketRuleConfig.KEY_BINDINGS, "redBindings"))
        add(text(RedPacketRuleConfig.KEY_DEFAULT_TEMPLATE_ID))
        add(json("hb_reply_items_v1", "replies")); add(json("hb_reply_group_items_v1", "replies"))
    }
    private val giftFields = listOf(bool("gift_auto_enable"), bool("gift_log_enable"),
        int("gift_delay_value", max = MAX_DELAY), int("gift_delay_unit", max = 1))
    private val transferFields: List<Field> = buildList {
        listOf("transfer_auto_enable", "transfer_refund_rejected", "transfer_amount_enable",
            "transfer_reply_enable", "transfer_quiet_enable", "transfer_notify_system_enable",
            "transfer_notify_toast_enable", "transfer_notify_sound_enable", "transfer_notify_vibrate_enable",
            "transfer_announce_enable").forEach { add(bool(it)) }
        add(int("transfer_mode")); add(long("transfer_delay_ms")); add(int("transfer_delay_mode", 2))
        add(long("transfer_delay_random_min", AutoTransferSettings.DEFAULT_RANDOM_MIN_MS)); add(long("transfer_delay_random_max", AutoTransferSettings.DEFAULT_RANDOM_MAX_MS))
        add(int("transfer_amount_cond", 1)); add(int("transfer_amount_action", max = 1))
        add(int("transfer_keyword_mode")); add(int("transfer_quiet_start_second", max = 86_399))
        add(int("transfer_quiet_end_second", max = 86_399)); add(int("transfer_notify_sound_mode", max = 1))
        listOf("transfer_whitelist", "transfer_blacklist", "transfer_keywords", "transfer_notify_sound_uri")
            .forEach { add(text(it)) }
        add(text("transfer_receive_account", AutoTransferSettings.DEFAULT_RECEIVE_ACCOUNT))
        add(text("transfer_amount_value", "0")); add(text("transfer_reply_text", "谢谢老板"))
        add(text("transfer_notify_text", "已收款 {amount} 元")); add(text("transfer_notify_toast_text", "已收款 {amount} 元"))
        add(text("transfer_announce_text", "收到转账 {amount} 元"))
        add(text("transfer_time_format", PaymentTemplateTimeFormatter.DEFAULT_PATTERN))
        add(json(TransferRuleConfig.KEY_TEMPLATES, "transferTemplates"))
        add(json(TransferRuleConfig.KEY_BINDINGS, "transferBindings"))
        add(text(TransferRuleConfig.KEY_DEFAULT_TEMPLATE_ID))
        add(json("transfer_reply_items_v1", "replies")); add(json("transfer_reply_group_items_v1", "replies"))
    }
    private val fakeFields: List<Field> = buildList {
        listOf("fake_wallet_balance_enable", "fake_wallet_balance_enable_balance",
            "fake_wallet_balance_enable_lqt", "fake_wallet_balance_enable_business").forEach { add(bool(it)) }
        listOf("fake_wallet_balance_amount", "fake_wallet_lqt_amount", "fake_wallet_business_amount")
            .forEach { add(text(it, "0.00")) }
        listOf("fake_wallet_balance_mode_balance", "fake_wallet_balance_mode_lqt", "fake_wallet_balance_mode_business")
            .forEach { add(text(it, "fixed", setOf("fixed", "increase", "decrease"))) }
    }
    private val groups = linkedMapOf(RED_PACKET to redPacketFields, GIFT to giftFields,
        TRANSFER to transferFields, FAKE_BALANCE to fakeFields, DETAILS to listOf(bool(DETAILS_ENABLE)))

    val featureIds: Set<String> get() = groups.keys.toSet()
    fun fields(feature: String): List<Field> = groups[feature]?.toList()
        ?: throw IllegalArgumentException("Unknown payment feature: $feature")
    fun allowedKeys(feature: String): Set<String> = fields(feature).map { it.key }.toSet()
    fun fieldTypes(feature: String): Map<String, Type> = fields(feature).associate { it.key to it.type }
    fun defaults(feature: String): Map<String, Any> = fields(feature).associate { it.key to it.defaultValue }
    fun featureForKey(key: String): String? = groups.entries.firstOrNull { (_, fields) -> fields.any { it.key == key } }?.key

    /** Validates one value without writing storage. Unknown keys and wrong exact primitive types fail. */
    fun validate(feature: String, key: String, value: Any?): Boolean = runCatching {
        checkedValue(fields(feature).firstOrNull { it.key == key }
            ?: throw IllegalArgumentException("Unknown payment setting: $key"), value)
        true
    }.getOrDefault(false)

    /** Validates all entries before callers commit. Returns only supplied keys; does not overwrite defaults. */
    fun sanitize(feature: String, values: Map<String, *>): Map<String, Any> {
        require(values.size <= fields(feature).size) { "Too many settings" }
        val declared = fields(feature).associateBy { it.key }
        return values.mapValues { (key, value) ->
            checkedValue(declared[key] ?: throw IllegalArgumentException("Unknown payment setting: $key"), value)
        }.also { checked ->
            fun range(minKey: String, maxKey: String) {
                val min = checked[minKey] as? Number; val max = checked[maxKey] as? Number
                if (min != null && max != null) require(min.toLong() <= max.toLong()) { "Invalid delay range" }
            }
            fun unitLimit(valueKey: String, unitKey: String) {
                val value = checked[valueKey] as? Number; val unit = checked[unitKey] as? Int
                if (value != null && unit != null) require(value.toLong() <= if (unit == 1) MAX_DELAY / 1000 else MAX_DELAY) { "Delay exceeds limit" }
            }
            range("hb_auto_delay_random_min", "hb_auto_delay_random_max")
            range("transfer_delay_random_min", "transfer_delay_random_max")
            unitLimit("hb_auto_delay_value", "hb_auto_delay_unit")
            unitLimit("hb_reply_delay_value", "hb_reply_delay_unit")
            unitLimit("gift_delay_value", "gift_delay_unit")
        }
    }

    private fun checkedValue(field: Field, value: Any?): Any {
        when (field.type) {
            Type.BOOLEAN -> require(value is Boolean) { "${field.key}: expected Boolean" }
            Type.INT -> require(value is Int && value.toLong() in field.min!!..field.max!!) { "${field.key}: invalid Int" }
            Type.LONG -> require(value is Long && value in field.min!!..field.max!!) { "${field.key}: invalid Long" }
            Type.STRING -> {
                require(value is String) { "${field.key}: expected String" }
                require(value.length <= if (field.jsonKind == null) MAX_TEXT else MAX_JSON) { "${field.key}: too long" }
                require(field.choices == null || value in field.choices) { "${field.key}: invalid option" }
                if (field.jsonKind != null && value.isNotBlank()) checkArray(value, field.jsonKind)
                if (field.key.endsWith("time_format")) require(PaymentTemplateTimeFormatter.isValidPattern(value)) { "Invalid time format" }
                if (field.key in amountKeys) require(decimalPattern.matches(value)) { "Invalid nonnegative amount" }
            }
        }
        return requireNotNull(value)
    }
    private val decimalPattern = Regex("\\d{1,12}(?:\\.\\d{1,2})?")
    private val amountKeys = setOf("transfer_amount_value", "fake_wallet_balance_amount", "fake_wallet_lqt_amount", "fake_wallet_business_amount")

    private val templateKeys = setOf("id", "name", "enabled", "grabMode", "delayMode", "delayMs", "randomMinMs", "randomMaxMs",
        "skipSelf", "listMode", "whitelist", "blacklist", "keywordMode", "keywords", "quietEnabled", "quietStartSecond",
        "quietEndSecond", "quietStartMinute", "quietEndMinute", "replyMode", "replyText", "replyDelayMs", "replyRandom", "replySteps",
        "groupReplySteps", "notificationConfigured", "notifySystemEnabled", "notifyToastEnabled", "notifySoundEnabled", "notifySoundMode",
        "notifyVibrateEnabled", "notifySoundUri", "notifyText", "notifyToastText", "notifyFailedSystemEnabled", "notifyFailedToastEnabled",
        "notifyFailedText", "notifyFailedToastText", "announceEnabled", "announceText")
    private val transferTemplateKeys = (templateKeys - setOf("grabMode", "skipSelf", "replyMode", "replyText", "replyDelayMs", "replyRandom",
        "notifyFailedSystemEnabled", "notifyFailedToastEnabled", "notifyFailedText", "notifyFailedToastText", "quietStartMinute", "quietEndMinute")) +
        setOf("receiveAccount", "amountEnabled", "amountCondition", "amountValue", "amountAction", "refundRejected")
    private val booleanJsonKeys = setOf("enabled", "skipSelf", "quietEnabled", "replyRandom", "random", "notificationConfigured",
        "notifySystemEnabled", "notifyToastEnabled", "notifySoundEnabled", "notifyVibrateEnabled", "notifyFailedSystemEnabled",
        "notifyFailedToastEnabled", "announceEnabled", "customRules", "amountEnabled", "refundRejected")
    private val integerJsonKeys = setOf("grabMode", "delayMode", "delayMs", "randomMinMs", "randomMaxMs", "listMode", "keywordMode",
        "quietStartSecond", "quietEndSecond", "quietStartMinute", "quietEndMinute", "replyMode", "replyDelayMs", "notifySoundMode",
        "mode", "amountCondition", "amountAction")

    private fun checkArray(raw: String, kind: String) {
        checkDepth(raw)
        StrictJson(raw).check()
        val tokener = JSONTokener(raw)
        val array = tokener.nextValue()
        require(array is JSONArray && tokener.nextClean() == '\u0000') { "Expected one JSON array" }
        checkItems(array, kind)
    }
    private fun checkItems(array: JSONArray, kind: String) {
        require(array.length() <= MAX_ITEMS) { "Too many JSON items" }
        val ids = HashSet<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: throw IllegalArgumentException("Expected object item")
            val allowed = when (kind) {
                "redTemplates" -> templateKeys
                "transferTemplates" -> transferTemplateKeys
                "redBindings" -> setOf("id", "targetId", "label", "enabled", "templateId", "customRules", "overrideRule")
                "transferBindings" -> setOf("id", "targetId", "label", "enabled", "templateId")
                "replies" -> setOf("id", "mode", "content", "delayMs", "random")
                else -> throw IllegalArgumentException("Unknown JSON kind")
            }
            checkObject(obj, allowed)
            if (kind.endsWith("Bindings")) {
                require(obj.optString("targetId").isNotBlank()) { "Empty binding target" }
                require(ids.add(obj.getString("targetId").trim())) { "Duplicate binding target" }
            } else if (kind.endsWith("Templates")) {
                require(obj.optString("id").isNotBlank()) { "Empty template id" }
                require(ids.add(obj.getString("id"))) { "Duplicate template id" }
            } else if (kind == "replies") {
                require(obj.optInt("mode", 0) in 1..9 && obj.optString("content").isNotBlank()) { "Empty reply step" }
            }
        }
    }
    private fun checkObject(obj: JSONObject, allowed: Set<String>) {
        for (key in obj.keys()) {
            require(key in allowed) { "Unknown JSON setting: $key" }
            val value = obj.get(key)
            when {
                key in booleanJsonKeys -> require(value is Boolean) { "$key: expected Boolean" }
                key in integerJsonKeys -> {
                    require(value is Int || value is Long) { "$key: expected integer" }
                    val n = (value as Number).toLong()
                    val max = when (key) {
                        "grabMode", "notifySoundMode", "amountAction" -> 1L
                        "delayMode", "listMode", "keywordMode", "amountCondition" -> 2L
                        "replyMode", "mode" -> 9L
                        "quietStartSecond", "quietEndSecond" -> 86_399L
                        "quietStartMinute", "quietEndMinute" -> 1_439L
                        else -> MAX_DELAY
                    }
                    require(n in 0..max) { "$key: out of range" }
                }
                key == "replySteps" || key == "groupReplySteps" -> {
                    require(value is JSONArray) { "$key: expected array" }; checkItems(value, "replies")
                }
                key == "overrideRule" -> {
                    require(value is JSONObject) { "Expected override rule" }; checkObject(value, templateKeys)
                }
                else -> require(value is String && value.length <= MAX_TEXT) { "$key: invalid text" }
            }
        }
        if (obj.has("amountValue")) require(decimalPattern.matches(obj.getString("amountValue"))) { "Invalid template amount" }
        if (obj.has("randomMinMs") && obj.has("randomMaxMs")) require(obj.getLong("randomMinMs") <= obj.getLong("randomMaxMs")) { "Invalid delay range" }
    }
    /** org.json is deliberately permissive; persisted configuration accepts RFC-style JSON only. */
    private class StrictJson(private val raw: String) {
        private var position = 0
        fun check() { value(0); whitespace(); require(position == raw.length) { "Trailing JSON data" } }
        private fun whitespace() { while (position < raw.length && raw[position] in " \t\r\n") position++ }
        private fun take(ch: Char): Boolean { whitespace(); return if (position < raw.length && raw[position] == ch) { position++; true } else false }
        private fun value(depth: Int) {
            require(depth <= MAX_DEPTH) { "JSON nesting too deep" }; whitespace()
            require(position < raw.length) { "Missing JSON value" }
            when (raw[position]) {
                '{' -> {
                    position++; val names = HashSet<String>()
                    if (!take('}')) do {
                        whitespace(); val key = string()
                        require(names.add(key)) { "Duplicate JSON key" }
                        require(take(':')) { "Missing JSON colon" }; value(depth + 1)
                        if (take('}')) break
                        require(take(',')) { "Missing JSON comma" }
                    } while (true)
                }
                '[' -> {
                    position++; var count = 0
                    if (!take(']')) do {
                        require(++count <= MAX_ITEMS) { "Too many JSON items" }; value(depth + 1)
                        if (take(']')) break
                        require(take(',')) { "Missing JSON comma" }
                    } while (true)
                }
                '"' -> string()
                't' -> literal("true")
                'f' -> literal("false")
                'n' -> literal("null")
                else -> number()
            }
        }
        private fun literal(value: String) {
            require(raw.startsWith(value, position)) { "Invalid JSON literal" }; position += value.length
        }
        private fun string(): String {
            require(take('"')) { "Expected quoted JSON string" }; val start = position - 1
            while (position < raw.length) {
                val c = raw[position++]
                if (c == '"') return JSONTokener(raw.substring(start, position)).nextValue() as String
                require(c.code >= 0x20) { "Control character in JSON string" }
                if (c == '\\') {
                    require(position < raw.length) { "Incomplete JSON escape" }
                    when (raw[position++]) {
                        '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> Unit
                        'u' -> {
                            require(position + 4 <= raw.length && raw.substring(position, position + 4).all { it in "0123456789abcdefABCDEF" }) { "Invalid Unicode escape" }
                            position += 4
                        }
                        else -> throw IllegalArgumentException("Invalid JSON escape")
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }
        private fun number() {
            val start = position
            if (position < raw.length && raw[position] == '-') position++
            require(position < raw.length) { "Invalid JSON number" }
            if (raw[position] == '0') position++ else {
                require(raw[position] in '1'..'9') { "Invalid JSON number" }
                while (position < raw.length && raw[position] in '0'..'9') position++
            }
            if (position < raw.length && raw[position] == '.') {
                position++; val digits = position
                while (position < raw.length && raw[position] in '0'..'9') position++
                require(position > digits) { "Invalid JSON fraction" }
            }
            if (position < raw.length && raw[position] in "eE") {
                position++; if (position < raw.length && raw[position] in "+-") position++
                val digits = position
                while (position < raw.length && raw[position] in '0'..'9') position++
                require(position > digits) { "Invalid JSON exponent" }
            }
            require(position > start) { "Invalid JSON value" }
        }
    }

    /** Bound nesting before invoking org.json, so hostile input cannot overflow its recursive parser. */
    private fun checkDepth(raw: String) {
        var depth = 0; var quoted = false; var escaped = false
        for (ch in raw) {
            if (quoted) {
                if (escaped) escaped = false else if (ch == '\\') escaped = true else if (ch == '"') quoted = false
            } else when (ch) {
                '"' -> quoted = true
                '[', '{' -> { depth++; require(depth <= MAX_DEPTH) { "JSON nesting too deep" } }
                ']', '}' -> { depth--; require(depth >= 0) { "Unbalanced JSON" } }
            }
        }
        require(!quoted && depth == 0) { "Unbalanced JSON" }
    }
}
