package com.luckycry.blackearstud.payment

import org.json.JSONObject

/** Data-only synthetic callback cases. No host requests, wallet, network or Android API. */
fun main() {
    var checks=0
    fun case(ok:Boolean,label:String){check(ok){"Response policy $checks: $label"};checks++}
    fun packet(vararg extras:Pair<String,Any?>)=JSONObject().put("amount",123L).put("receiveStatus",2).apply {
        for((key,value)in extras)put(key,value?:JSONObject.NULL)
    }
    val confirmed=PaymentResponsePolicy.State.CONFIRMED
    val failed=PaymentResponsePolicy.State.FAILED
    val unknown=PaymentResponsePolicy.State.UNKNOWN
    val interactive=PaymentResponsePolicy.State.NEEDS_CONFIRMATION
    val valid=PaymentResponsePolicy.packet(0,packet())
    case(valid.state==confirmed&&valid.amountFen==123L,"personal amount confirmed")
    case(PaymentResponsePolicy.transfer(0,JSONObject()).state==confirmed,"native code0 operation acknowledgement remains supported")
    case(PaymentResponsePolicy.packet(-1,packet()).state==failed,"callback error takes precedence")
    case(PaymentResponsePolicy.common(0,null).state==unknown,"missing business data")
    for(key in listOf("retcode","ret_code")) {
        for(value in listOf<Any>(0,0L,"0"))case(PaymentResponsePolicy.packet(0,packet(key to value)).state==confirmed,"canonical zero $key")
        for(value in listOf<Any>(1,-1,Long.MAX_VALUE,"99","-3"))case(PaymentResponsePolicy.packet(0,packet(key to value)).state==failed,"nonzero code $key")
        for(value in listOf<Any>(true,false,0.0,0.1,"0.0","garbage",""," 0","00","+0","9223372036854775808",JSONObject.NULL,JSONObject())) {
            case(PaymentResponsePolicy.packet(0,packet(key to value)).state==unknown,"no optInt coercion $key")
        }
    }
    for(value in listOf<Any>(JSONObject.NULL,JSONObject(),JSONObject().put("left_button",JSONObject()).put("right_button",JSONObject()).put("win_type",0))) {
        case(PaymentResponsePolicy.packet(0,packet("intercept_win" to value)).state==confirmed,"official80 inactive intercept is not an interactive barrier")
        case(PaymentResponsePolicy.transfer(0,packet("intercept_win" to value)).state==interactive,"packet fix does not relax transfer confirmation")
    }
    for(key in listOf("intercept_win_after","real_name_info","half_page_info","left_button_continue","open_minimch_guide")) {
        for(value in listOf<Any>(JSONObject(),JSONObject().put("title","confirmation"),"continue-token",JSONObject.NULL,true,0)) {
            val json=packet(key to value)
            val expected = (key == "left_button_continue" && value == 0) ||
                (key == "real_name_info" && (value === JSONObject.NULL || value is JSONObject && value.length()==0))
            case(PaymentResponsePolicy.packet(0,json).state==(if(expected) confirmed else interactive),"packet confirmation policy $key")
            case(PaymentResponsePolicy.transfer(0,json).state==interactive,"transfer interactive $key")
        }
        case(PaymentResponsePolicy.packet(0,packet(key to "")).state==confirmed,"empty continuation string carries no token $key")
    }
    for(value in listOf<Any>(JSONObject().put("guide_flag",0),JSONObject().put("guide_flag","0"),JSONObject().put("guide_flag",""))) {
        case(PaymentResponsePolicy.packet(0,packet("real_name_info" to value)).state==confirmed,"inactive realname default")
    }
    val defaults = packet("intercept_win" to JSONObject(), "real_name_info" to JSONObject(), "left_button_continue" to 0, "half_page_info" to "")
    case(PaymentResponsePolicy.packet(0,defaults).amountFen==123L,"combined native inactive metadata still requires personal receipt")
    defaults.put("receiveStatus",1)
    case(PaymentResponsePolicy.packet(0,defaults).state==unknown,"inactive hints never supply missing personal receipt")
    for(value in listOf<Any>(JSONObject().put("win_type",1),JSONObject().put("win_type",0.0),JSONObject().put("win_type",JSONObject.NULL),"confirmation")) {
        case(PaymentResponsePolicy.packet(0,packet("intercept_win" to value)).state==interactive,"active intercept remains guarded")
    }
    for(value in listOf<Any>(JSONObject().put("guide_flag","1"),JSONObject().put("guide_flag","2"))) {
        case(PaymentResponsePolicy.packet(0,packet("real_name_info" to value)).state==interactive,"active real-name guide remains guarded")
    }
    case(PaymentResponsePolicy.packet(0,JSONObject().put("recAmount",1000).put("receiveStatus",2)).state==unknown,"aggregate never substitutes for personal amount")
    case(PaymentResponsePolicy.packet(0,JSONObject().put("receiveAmount",1000).put("receiveStatus",2)).state==unknown,"other field is not verified personal amount")
    case(PaymentResponsePolicy.packet(0,JSONObject().put("amount",1)).state==unknown,"missing status")
    for(value in listOf<Any>(0,1,3,-1,2.0,"2.0",true,JSONObject.NULL,"02"," 2")) {
        case(PaymentResponsePolicy.packet(0,packet("receiveStatus" to value)).state==unknown,"strict receive status")
    }
    for(value in listOf<Any>(0,-1,1.5,123.0,true,JSONObject.NULL,"01","1e2","1.0","+1"," 1","9223372036854775808")) {
        case(PaymentResponsePolicy.packet(0,packet("amount" to value)).state==unknown,"strict personal integer amount")
    }
    for(value in listOf<Any>(1,1L,"1",Long.MAX_VALUE,Long.MAX_VALUE.toString())) {
        case(PaymentResponsePolicy.packet(0,packet("amount" to value)).amountFen==value.toString().toLong(),"exact integer without rounding")
    }
    val sample=packet("half_page_info" to "confirmation-data","retcode" to 0)
    val before=sample.toString()
    repeat(4){PaymentResponsePolicy.packet(0,sample);PaymentResponsePolicy.transfer(0,sample)}
    case(sample.toString()==before,"classification does not mutate original callback JSON")
    case(PaymentResponsePolicy.packet(0,packet("retcode" to 1,"half_page_info" to "confirmation")).state==failed,"known failure not relabelled success")
    println("PASS $checks real payment response-policy cases; synthetic JSON only, no Android/host/financial execution")
}
