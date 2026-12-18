package com.luckycry.blackearstud.payment

import org.json.JSONArray
import org.json.JSONObject

/** Choice/caching behavior only; synthetic query data, no host, account or financial API. */
fun main() {
    var checks=0
    fun case(ok:Boolean,label:String){check(ok){"Account choice $checks: $label"};checks++}
    val ui=PaymentTransferAccountChoices
    val defaults=ui.options(emptyList(),ui.DEFAULT)
    case(defaults.map{it.key}==listOf(ui.DEFAULT,ui.LQT,ui.BUSINESS),"three real lookup policies")
    case(defaults.map{it.key}.toSet().size==3,"no duplicate policies")
    case(defaults.none{ui.validActualKey(it.key)},"preset is not fabricated actual account")
    val observed=listOf("1:0" to "零钱通", "2:7" to "经营账户 · 子账户")
    val choices=ui.options(observed,"2:7")
    case(choices.size==5&&choices.last().key=="2:7","actual response keys appended")
    case(choices.last().label.contains("本次操作仍需确认"),"historical choice labelled as hint")
    case(ui.options(observed+observed,"1:0").size==5,"exact duplicates removed")
    val original=ui.options(emptyList(),"123:456")
    case(original.last().key=="123:456"&&original.last().label.contains("未确认"),"old persisted key preserved without claiming available")
    case(ui.options(emptyList(),"unsupported-old-value").last().key=="unsupported-old-value","opening never rewrites old selection")
    for(key in listOf("0:0","1:1","2147483647:9223372036854775807"))case(ui.validActualKey(key),"valid exact integral key $key")
    for(key in listOf("",":","01:0","0:01","+1:0","-1:0","1:-1","1:0 ","2147483648:0","1:9223372036854775808","1:1:1","preset:lqt"))
        case(!ui.validActualKey(key),"malformed key rejected")
    for(bad in listOf(listOf("bad" to "name"),listOf("1:0" to ""),listOf("1:0" to "bad\u0000name"),
        listOf("1:0" to "x".repeat(601)),listOf("1:0" to "One","1:0" to "Conflicting"),List(257){"1:0" to "One"})) {
        case(ui.options(bad,ui.DEFAULT)==defaults,"malformed or incomplete hints cannot add targets")
    }
    var now=10L
    val catalog=PaymentTransferAccountChoices.Catalog{now}
    case(catalog.snapshot("a").isEmpty(),"empty catalog")
    case(catalog.publish("a",observed),"publish current account")
    val snapshot=catalog.snapshot("a")
    case(snapshot==observed,"correct account sees hints")
    case(catalog.snapshot("b").isEmpty(),"different account sees no hints")
    case(catalog.snapshot("a").isEmpty(),"observed account switch clears old partition")
    case(catalog.publish("a",observed),"fresh publish")
    now+=600000
    case(catalog.snapshot("a")==observed,"exact10min bound")
    now++
    case(catalog.snapshot("a").isEmpty(),"expired hints removed")
    case(catalog.publish("a",observed),"publish after expiry")
    now--
    case(catalog.snapshot("a").isEmpty(),"monotonic clock rollback fail closed")
    case(!catalog.publish("",observed),"missing owner refused")
    case(catalog.snapshot("a").isEmpty(),"refused publish does not retain old hints")
    for(values in listOf(listOf("bad" to "account"),List(257){"1:0" to "One"},listOf("1:0" to "One","1:0" to "Two"))) {
        catalog.publish("a",observed)
        case(!catalog.publish("a",values),"bad publish refused")
        case(catalog.snapshot("a").isEmpty(),"bad publish invalidates prior hints")
    }
    val mutable=mutableListOf("1:0" to "One")
    catalog.publish("a",mutable);mutable.add("2:0" to "Two")
    case(catalog.snapshot("a")==listOf("1:0" to "One"),"caller cannot mutate cached list")
    @Suppress("UNCHECKED_CAST")
    val exported=catalog.snapshot("a") as? MutableList<Pair<String,String>>
    runCatching {exported?.add("2:0" to "Other")}
    case(catalog.snapshot("a")==listOf("1:0" to "One"),"export cannot mutate internal hints")
    catalog.clear();case(catalog.snapshot("a").isEmpty(),"explicit dispose clear")
    // Same exact keys flow from native-style response parsing to hints and fresh action lookup.
    val json=JSONObject().put("channels",JSONArray().put(JSONObject().put("recv_channel_type",1)
        .put("recv_channel_name","零钱通").put("bind_serial","sensitive-binding")))
    val parsed=PaymentTransferAccounts.available(json)!!
    val actual=ui.options(parsed.map{it.key to it.name},ui.LQT)
    case(actual.any{it.key=="1:0"},"shared parser powers actual choices")
    case(actual.none{it.label.contains("sensitive-binding")},"UI contains no binding serial")
    case(PaymentTransferAccounts.find(json,ui.LQT)?.key=="1:0","preset matches fresh unique response")
    val unavailable=JSONObject(json.toString());unavailable.getJSONArray("channels").getJSONObject(0).put("recv_channel_avail_state",0)
    case(PaymentTransferAccounts.find(unavailable,"1:0")==null,"cached UI key never makes unavailable fresh target usable")
    case(PaymentTransferAccounts.available(unavailable)?.isEmpty()==true,"no unavailable actual choices")
    val other=JSONObject().put("channels",JSONArray().put(JSONObject().put("recv_channel_type",2).put("recv_channel_name","Other")))
    case(PaymentTransferAccounts.find(other,"1:0")==null,"old key not substituted for different fresh response")
    println("PASS $checks actual receive-account choice/catalog checks; synthetic data only, no Android/host/account/financial execution")
}
