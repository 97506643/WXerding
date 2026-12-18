package com.luckycry.blackearstud.payment

/** Optimistic-save fingerprints over synthetic settings maps only. */
fun main() {
    var checks=0
    fun case(ok:Boolean,label:String){check(ok){"Save token $checks: $label"};checks++}
    val red=PaymentPreferenceSchema.RED_PACKET
    val transfer=PaymentPreferenceSchema.TRANSFER
    val key=RedPacketSettings.KEY_ENABLE
    val empty=PaymentSettingsSnapshot.fingerprint(red,emptyMap<String,Any>())
    case(empty.matches(Regex("[a-f0-9]{64}")),"closed noncredential token format")
    case(empty==PaymentSettingsSnapshot.fingerprint(red,emptyMap<String,Any>()),"deterministic")
    case(empty!=PaymentSettingsSnapshot.fingerprint(transfer,emptyMap<String,Any>()),"feature scoped")
    val settings=linkedMapOf<String,Any>(key to true,RedPacketSettings.KEY_WHITELIST to "one|two",RedPacketSettings.KEY_DELAY_VALUE to 100)
    val token=PaymentSettingsSnapshot.fingerprint(red,settings)
    case(token==PaymentSettingsSnapshot.fingerprint(red,settings.entries.reversed().associate{it.toPair()}),"map order independent")
    case(token==PaymentSettingsSnapshot.fingerprint(red,settings+mapOf("unrelated" to "x", "transfer_auto_enable" to true)),"unrelated keys do not stale editor")
    case(token!=PaymentSettingsSnapshot.fingerprint(red,settings+mapOf(key to false)),"value change detected")
    case(empty!=PaymentSettingsSnapshot.fingerprint(red,mapOf(key to false)),"presence distinct from absent default")
    case(token!=PaymentSettingsSnapshot.fingerprint(red,settings+mapOf(RedPacketSettings.KEY_DELAY_VALUE to 100L)),"primitive type preserved")
    case(token!=PaymentSettingsSnapshot.fingerprint(red,settings+mapOf(RedPacketSettings.KEY_WHITELIST to "one\u0000two")),"framing not delimiter ambiguous")
    case(token!=PaymentSettingsSnapshot.fingerprint(red,settings+mapOf(RedPacketRuleConfig.KEY_BINDINGS to "[]")),"new-group rule update invalidates stale editor")
    case(token==PaymentSettingsSnapshot.fingerprint(red,settings+mapOf("hb_stats_count" to 1L)),"private stats do not stale rules")
    var denied=false
    try {PaymentSettingsSnapshot.fingerprint(red,mapOf(key to Any()))}catch(_:IllegalArgumentException){denied=true}
    case(denied,"unexpected primitive is rejected")
    val before=settings.toMap();PaymentSettingsSnapshot.fingerprint(red,settings)
    case(settings==before,"no mutation")
    for(feature in PaymentPreferenceSchema.featureIds) {
        val defaults=PaymentPreferenceSchema.defaults(feature)
        val initial=PaymentSettingsSnapshot.fingerprint(feature,defaults)
        for(field in PaymentPreferenceSchema.fields(feature)) {
            val changed:Any=when(val value=field.defaultValue){
                is Boolean -> !value
                is Int -> value+1
                is Long -> value+1L
                is String -> value+"changed"
                else -> error("Unknown primitive")
            }
            case(initial!=PaymentSettingsSnapshot.fingerprint(feature,defaults+mapOf(field.key to changed)),"field change included ${field.key}")
        }
    }
    println("PASS $checks real payment save-token checks; synthetic settings only, no host/storage/Android execution")
}
