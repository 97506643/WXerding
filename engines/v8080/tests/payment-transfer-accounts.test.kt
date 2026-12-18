package com.luckycry.blackearstud.payment

import org.json.JSONArray
import org.json.JSONObject

fun main() {
    var checks=0
    fun case(ok:Boolean,label:String){check(ok){"Account response $checks: $label"};checks++}
    fun channel(type:Any=1,name:Any="零钱通",serial:Any="bind-one")=JSONObject()
        .put("recv_channel_type",type).put("recv_channel_name",name).put("bind_serial",serial)
    fun response(vararg items:JSONObject)=JSONObject().put("channels",JSONArray(items.toList()))
    val first=channel()
    case(PaymentTransferAccounts.find(response(first),"preset:lqt")?.key=="1:0","unique preset")
    case(PaymentTransferAccounts.find(response(first),"1:0")?.serial=="bind-one","exact actual key")
    case(PaymentTransferAccounts.find(response(first),"default")==null,"no fabricated default account")
    case(PaymentTransferAccounts.find(response(first),"")==null,"blank selection")
    case(PaymentTransferAccounts.find(response(first),"x".repeat(257))==null,"bounded selection")
    case(PaymentTransferAccounts.find(response(first,JSONObject(first.toString())),"1:0")!=null,"same payload repeated is not ambiguity")
    case(PaymentTransferAccounts.find(response(first,channel(serial="other-bank")),"1:0")==null,"conflicting same key serial never discarded")
    case(PaymentTransferAccounts.find(response(first,channel(2)),"preset:lqt")==null,"multiple preset IDs rejected")
    case(PaymentTransferAccounts.find(response(channel(name="经营账户")),"preset:business")!=null,"business preset")
    case(PaymentTransferAccounts.find(response(channel().put("recv_channel_avail_state",0)),"1:0")==null,"unavailable excluded")
    for(field in listOf("recv_channel_type","recv_channel_avail_state"))for(value in listOf<Any>(true,1.0,"1.0","01"," 1",-1,JSONObject.NULL)) {
        case(PaymentTransferAccounts.find(response(channel().put(field,value)),"1:0")==null,"strict numeric field $field")
    }
    for(field in listOf("recv_channel_name","bind_serial"))for(value in listOf<Any>(1,true,JSONObject.NULL,"bad\u0000value","x".repeat(257))) {
        case(PaymentTransferAccounts.find(response(channel().put(field,value)),"1:0")==null,"strict account string $field")
    }
    case(PaymentTransferAccounts.find(response(channel().put("recv_channel_type",Long.MAX_VALUE)),"1:0")==null,"type overflow")
    val sub=JSONObject().put("default_sub_recv_channel_id",12L)
        .put("sub_recv_channel_list",JSONArray().put(JSONObject().put("id",12L).put("name","基金A")))
    val withSub=channel().put("sub_recv_channel_info",sub)
    case(PaymentTransferAccounts.find(response(withSub),"1:12")?.subId==12L,"sub/default ID alias remains one binding")
    case(PaymentTransferAccounts.find(response(withSub),"preset:lqt")!=null,"sub/default same key is not ambiguous")
    sub.getJSONArray("sub_recv_channel_list").put(JSONObject().put("id",13L).put("name","基金B"))
    case(PaymentTransferAccounts.find(response(withSub),"preset:lqt")==null,"genuinely distinct subaccounts ambiguous")
    case(PaymentTransferAccounts.find(response(withSub),"1:13")?.subId==13L,"explicit subaccount selection")
    for(value in listOf<Any>(true,"not-object",JSONObject.NULL)) {
        case(PaymentTransferAccounts.find(response(channel().put("sub_recv_channel_info",value)),"1:0")==null,"invalid subaccount container")
    }
    val truncated=JSONArray().put(channel())
    repeat(512){truncated.put(JSONObject())}
    case(PaymentTransferAccounts.find(JSONObject().put("channels",truncated),"1:0")==null,"overbound array cannot produce apparently unique partial match")
    var deep:JSONObject=channel()
    repeat(21){deep=JSONObject().put("nested",deep)}
    case(PaymentTransferAccounts.find(response(first).put("hidden",deep),"1:0")==null,"depth truncation is failure, not partial success")
    val oversized=JSONArray()
    repeat(257){oversized.put(channel(it,"Channel-$it"))}
    case(PaymentTransferAccounts.find(JSONObject().put("channels",oversized),"1:0")==null,"candidate count incomplete fails closed")
    val huge=JSONArray()
    repeat(40){huge.put(JSONArray().apply{repeat(512){put(0)}})}
    case(PaymentTransferAccounts.find(response(first).put("extra",huge),"1:0")==null,"overall node budget")
    val before=withSub.toString();PaymentTransferAccounts.find(response(withSub),"1:13")
    case(withSub.toString()==before,"read-only parsing")
    println("PASS $checks real receive-account query-policy checks; synthetic JSON only, no host or account access")
}
