import android.content.SharedPreferences
import com.luckycry.blackearstud.payment.*
import java.lang.reflect.Proxy
import java.util.function.LongSupplier

private var checks = 0
private fun case(value: Boolean, label: String) { check(value) { "Case $checks: $label" }; checks++ }
private fun denied(label: String, body: () -> Unit) {
    var failed = false
    try { body() } catch (_: IllegalArgumentException) { failed = true }
    case(failed, label)
}
private fun prefs(vararg pairs: Pair<String, Any>): SharedPreferences {
    val values = pairs.toMap()
    return Proxy.newProxyInstance(SharedPreferences::class.java.classLoader,
        arrayOf(SharedPreferences::class.java)) { _, method, args ->
        when (method.name) {
            "getAll" -> HashMap(values)
            "contains" -> values.containsKey(args!![0])
            "getBoolean", "getString", "getInt", "getLong" -> values[args!![0]] ?: args[1]
            "edit" -> throw UnsupportedOperationException("Confirmed read-only preferences")
            "toString" -> "OfflinePreferences"
            "hashCode" -> values.hashCode()
            "equals" -> false
            else -> throw UnsupportedOperationException(method.name)
        }
    } as SharedPreferences
}
fun main() {
    val schema = PaymentPreferenceSchema
    val ids = listOf(schema.RED_PACKET, schema.GIFT, schema.TRANSFER, schema.FAKE_BALANCE, schema.DETAILS)
    case(schema.featureIds == ids.toSet(), "feature IDs")
    for (id in ids) {
        val fields = schema.fields(id)
        case(fields.size == fields.map { it.key }.toSet().size, "$id unique keys")
        case(schema.allowedKeys(id) == fields.map { it.key }.toSet(), "$id allowed keys")
        case(schema.defaults(id).values.none { it == true }, "$id no enabled default")
        case(schema.sanitize(id, schema.defaults(id)) == schema.defaults(id), "$id valid defaults")
        for (field in fields) {
            case(schema.validate(id, field.key, field.defaultValue), "default ${field.key}")
            case(schema.featureForKey(field.key) == id, "owner ${field.key}")
            case(!schema.validate(id, field.key, null), "reject null ${field.key}")
            case(!schema.validate(id, field.key, Any()), "reject object ${field.key}")
            when (field.type) {
                PaymentPreferenceSchema.Type.BOOLEAN -> case(!schema.validate(id, field.key, "true"), "reject boolean string")
                PaymentPreferenceSchema.Type.INT -> {
                    case(!schema.validate(id, field.key, -1), "reject negative Int")
                    case(!schema.validate(id, field.key, 0L), "reject Long for Int")
                    case(!schema.validate(id, field.key, Int.MAX_VALUE), "reject excessive Int")
                }
                PaymentPreferenceSchema.Type.LONG -> {
                    case(!schema.validate(id, field.key, -1L), "reject negative Long")
                    case(!schema.validate(id, field.key, 0), "reject Int for Long")
                    case(!schema.validate(id, field.key, Long.MAX_VALUE), "reject excessive Long")
                }
                PaymentPreferenceSchema.Type.STRING -> case(!schema.validate(id, field.key, "x".repeat(262_145)), "reject huge string")
            }
        }
        denied("unknown key") { schema.sanitize(id, mapOf("untrusted" to true)) }
    }
    denied("unknown feature") { schema.fields("other") }
    case(schema.featureForKey("hb_stats_amount") == null, "stats are not user-writable")
    case(schema.featureForKey("transfer_receive_accounts") == null, "account cache is not user-writable")
    case(schema.sanitize(schema.GIFT, mapOf("gift_log_enable" to true)).size == 1, "patch does not fill defaults")
    denied("wrong delay range") { schema.sanitize(schema.RED_PACKET, mapOf("hb_auto_delay_random_min" to 10, "hb_auto_delay_random_max" to 5)) }
    denied("wrong transfer delay range") { schema.sanitize(schema.TRANSFER, mapOf("transfer_delay_random_min" to 10L, "transfer_delay_random_max" to 5L)) }
    denied("seconds delay limit") { schema.sanitize(schema.GIFT, mapOf("gift_delay_value" to 601, "gift_delay_unit" to 1)) }
    case(schema.sanitize(schema.GIFT, mapOf("gift_delay_value" to 600, "gift_delay_unit" to 1)).size == 2, "seconds delay boundary")
    for (bad in listOf("{", "{}", "[", "[null]", "[1]", "[{id:1}]", "[{\"id\":\"x\",}]", "[{},]", "[] trailing", "['x']",
        "[{\"id\":\"x\",\"enabled\":\"true\"}]", "[{\"id\":\"x\",\"enabled\":true,\"enabled\":false}]",
        "[{\"id\":\"x\",\"delayMs\":-1}]", "[{\"id\":\"x\",\"delayMs\":1.5}]", "[{\"id\":\"x\",\"unknown\":0}]",
        "[{\"id\":\"x\",\"grabMode\":9}]", "[{\"id\":\"x\"},{\"id\":\"x\"}]")) {
        case(!schema.validate(schema.RED_PACKET, RedPacketRuleConfig.KEY_TEMPLATES, bad), "reject malformed/invalid template")
    }
    val deep = "[".repeat(17) + "0" + "]".repeat(17)
    case(!schema.validate(schema.RED_PACKET, RedPacketRuleConfig.KEY_TEMPLATES, deep), "depth bound")
    case(!schema.validate(schema.RED_PACKET, RedPacketRuleConfig.KEY_TEMPLATES, "[" + (0..256).joinToString(",") { "{\"id\":\"$it\"}" } + "]"), "item bound")
    val raw = """[{"id":"a","name":"Template","enabled":true,"grabMode":1,"replySteps":[{"id":"r","mode":1,"content":"hello","delayMs":1,"random":false}]}]"""
    case(schema.validate(schema.RED_PACKET, RedPacketRuleConfig.KEY_TEMPLATES, raw), "valid nested template")
    val templates = RedPacketRuleConfig.parseTemplates(raw)
    case(templates.size == 1 && templates[0].replySteps.size == 1, "real template parsing")
    case(RedPacketRuleConfig.parseTemplates(RedPacketRuleConfig.encodeTemplates(templates)) == templates, "real template round trip")
    val loader = PaymentPreferenceSchema::class.java.classLoader!!
    val defaults = RedPacketSettings(loader)
    case(!defaults.isEnabled() && defaults.getHostPreferences() == null, "no prefs fails closed")
    val defaultRule = RedPacketRuleResolver(defaults).resolve("group@chatroom", "sender")
    case(!defaultRule.enabled && defaultRule.delayMs == 0L, "empty rule disabled")
    val bindings = """[{"targetId":"group@chatroom","label":"Group","enabled":true,"templateId":"a"}]"""
    val injected = prefs("hb_auto_enable" to true, RedPacketRuleConfig.KEY_TEMPLATES to raw, RedPacketRuleConfig.KEY_BINDINGS to bindings)
    val settings = RedPacketSettings(loader, null, injected)
    case(settings.getHostPreferences() === injected, "exact injected prefs")
    val rule = RedPacketRuleResolver(settings).resolve("group@chatroom", "sender")
    case(rule.enabled && rule.sourceName == "Group" && rule.replySteps.size == 1, "binding rule selected")
    case(RedPacketRuleConfig.targetMatches("sender", "group@chatroom", "sender").not(), "binding is session not group member")
    case(RedPacketRuleConfig.targetMatches("sender", "", "sender"), "sender fallback only with missing session")
    val disabled = bindings.replace("true", "false")
    case(!RedPacketRuleResolver(RedPacketSettings(loader, null, prefs(RedPacketRuleConfig.KEY_TEMPLATES to raw, RedPacketRuleConfig.KEY_BINDINGS to disabled))).resolve("group@chatroom", "sender").enabled, "disabled binding fails closed")
    val missing = bindings.replace("\"a\"", "\"missing\"")
    case(!RedPacketRuleResolver(RedPacketSettings(loader, null, prefs(RedPacketRuleConfig.KEY_TEMPLATES to raw, RedPacketRuleConfig.KEY_BINDINGS to missing))).resolve("group@chatroom", "sender").enabled, "missing template fails closed")
    val filter = RedPacketFilter(settings)
    case(filter.getRejectReason("me", "group@chatroom", "", null, "me", rule.copy(skipSelf = true)) == "自己发的红包", "skip own")
    case(filter.getRejectReason("a", "group@chatroom", "", "b", "me", rule) == "不是发给我的专属红包", "exclusive recipient")
    case(filter.getRejectReason("a", "group@chatroom", "", null, "me", rule.copy(listMode = 1, whitelist = "group@chatroom")) == null, "group white list")
    case(filter.getRejectReason("a", "group@chatroom", "", null, "me", rule.copy(listMode = 2, blacklist = "a")) == "黑名单", "sender blacklist")
    case(XmlValueReader.getTagValue("<x>A&amp;B</x>", "x") == "A&B", "XML entities")
    case(XmlValueReader.getTagValue("<x><![CDATA[A\n<b>]]></x>", "x") == "A\n<b>", "CDATA preserved")
    case(XmlValueReader.getTagValue("<!-- <x>fake</x> --><x>real</x>", "x") == "real", "comment not field")
    case(RedPacketParser.redPacketKeywordText("<sendertitle>给你发了一个红包</sendertitle><wishing>hi</wishing>") == "hi", "exclude generic text")
    case(FakeWalletBalanceSettings.resolveAmount("100", "12.63", "increase") == "112.63", "increase")
    case(FakeWalletBalanceSettings.resolveAmount("100", "12.63", "decrease") == "0.00", "floor")
    case(FakeWalletBalanceSettings.normalizeAmount("1.235") == "1.24", "half up")
    case(FakeWalletBalanceSettings.resolveAmount("100", "12.63", "fixed") == "100.00", "fixed display")
    case(PaymentTemplateTimeFormatter.isValidPattern("yyyy-MM-dd"), "valid time pattern")
    case(!PaymentTemplateTimeFormatter.isValidPattern("'"), "bad time pattern")
    var now = 0L
    val state = RedPacketState(LongSupplier { now })
    case(state.markDetected("weixin://x?sendid=1", "a", "text", "g"), "first detection")
    case(!state.markDetected("weixin://x?sendid=1", "a", "text", "g"), "dedup detection")
    state.finishDetectedPacket("weixin://x?sendid=1")
    case(state.contentMap.isEmpty() && state.talkerMap.isEmpty(), "finish releases contents")
    case(!state.markDetected("weixin://x?sendid=1", "a", "text", "g"), "finished dedup")
    now = RedPacketState.RECENT_KEY_TTL_MS + 1
    case(state.markDetected("weixin://x?sendid=1", "a", "text", "g"), "TTL expiry")
    // Legacy reply switch gates both stored lists; template reply rules remain independent.
    val replyJson="""[{"id":"reply","mode":1,"content":"hello","delayMs":0,"random":false}]"""
    for(enabled in listOf(false,true)) {
        val redLegacy=RedPacketSettings(loader,null,prefs(RedPacketSettings.KEY_ENABLE to true,
            RedPacketSettings.KEY_REPLY_ENABLE to enabled,RedPacketSettings.KEY_REPLY_ITEMS to replyJson,
            RedPacketSettings.KEY_REPLY_GROUP_ITEMS to replyJson))
        val redRule=RedPacketRuleResolver(redLegacy).resolve("g@chatroom","sender")
        case(redRule.replySteps.isNotEmpty()==enabled,"red private reply follows legacy switch")
        case(redRule.groupReplySteps.isNotEmpty()==enabled,"red group reply follows legacy switch")
        val trLegacy=AutoTransferSettings(loader,null,prefs(AutoTransferSettings.KEY_ENABLE to true,
            AutoTransferSettings.KEY_REPLY_ENABLE to enabled,AutoTransferSettings.KEY_REPLY_ITEMS to replyJson,
            AutoTransferSettings.KEY_REPLY_GROUP_ITEMS to replyJson))
        val trRule=TransferRuleResolver(trLegacy).resolve("g@chatroom","sender")
        case(trRule.replySteps.isNotEmpty()==enabled,"transfer private reply follows legacy switch")
        case(trRule.groupReplySteps.isNotEmpty()==enabled,"transfer group reply follows legacy switch")
    }
    val packetTemplate=RedPacketSettings(loader,null,prefs(RedPacketSettings.KEY_ENABLE to true,
        RedPacketSettings.KEY_REPLY_ENABLE to false,RedPacketRuleConfig.KEY_TEMPLATES to raw,
        RedPacketRuleConfig.KEY_DEFAULT_TEMPLATE_ID to "a"))
    case(RedPacketRuleResolver(packetTemplate).resolve("friend","sender").replySteps.isNotEmpty(),"template steps not disabled by legacy global switch")
    val transferTemplate="""[{"id":"t","name":"Transfer","enabled":true,"replySteps":[{"id":"r","mode":1,"content":"hi","delayMs":0,"random":false}]}]"""
    val trTemplate=AutoTransferSettings(loader,null,prefs(AutoTransferSettings.KEY_ENABLE to true,
        AutoTransferSettings.KEY_REPLY_ENABLE to false,TransferRuleConfig.KEY_TEMPLATES to transferTemplate,
        TransferRuleConfig.KEY_DEFAULT_TEMPLATE_ID to "t"))
    case(TransferRuleResolver(trTemplate).resolve("friend","sender").replySteps.isNotEmpty(),"transfer template independent replies")
    val random=TransferRuleResolver(AutoTransferSettings(loader,null,prefs(AutoTransferSettings.KEY_DELAY_MODE to TransferRuleConfig.DELAY_RANDOM)))
        .resolve("friend","sender")
    case(random.randomMinMs==schema.defaults(schema.TRANSFER)[AutoTransferSettings.KEY_DELAY_RANDOM_MIN],"runtime random minimum matches UI")
    case(random.randomMaxMs==schema.defaults(schema.TRANSFER)[AutoTransferSettings.KEY_DELAY_RANDOM_MAX],"runtime random maximum matches UI")
    repeat(20){case(random.nextDelayMillis() in 500L..3000L,"fresh random mode not zero")}
    val balanceKeys=listOf(FakeWalletBalanceSettings.KEY_BALANCE_ENABLE,FakeWalletBalanceSettings.KEY_LQT_ENABLE,FakeWalletBalanceSettings.KEY_BUSINESS_ENABLE)
    for(legacy in listOf(false,true))for(child in listOf<Boolean?>(null,false,true))for(balanceKey in balanceKeys){
        val values=mutableListOf<Pair<String,Any>>(FakeWalletBalanceSettings.KEY_ENABLE to legacy)
        if(child!=null)values.add(balanceKey to child)
        case(FakeWalletBalanceSettings.isAccountEnabled(prefs(*values.toTypedArray()),balanceKey)==(child?:legacy),"balance effective switch fallback")
    }
    val gift = GiftSettings(loader, null, injected)
    case(!gift.putBoolean("gift_auto_enable", true), "readonly writer fails not success")
    println("PASS $checks payment configuration/model checks; Android APIs substituted, no device/host/financial operations")
}
