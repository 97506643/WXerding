package com.luckycry.blackearstud.payment

import org.json.JSONArray
import org.json.JSONObject

fun main() {
    var checks=0
    fun case(ok:Boolean,label:String){check(ok){"JSON snapshot $checks: $label"};checks++}
    fun rejected(label:String,block:()->Unit){var thrown=false;try{block()}catch(_:IllegalArgumentException){thrown=true};case(thrown,label)}
    val nested=JSONObject().put("string","text").put("null",JSONObject.NULL)
    val array=JSONArray().put(nested).put(1).put(1L).put(1.0).put(true)
    val source=JSONObject().put("nested",nested).put("array",array).put("amount",1.0).put("receiveStatus",2)
    val copy=PaymentJsonSnapshot.copy(source)
    case(copy!==source,"new root")
    case(copy.getJSONObject("nested")!==nested,"new nested object")
    case(copy.getJSONArray("array")!==array,"new nested array")
    case(copy.getJSONArray("array").getJSONObject(0)!==nested,"aliased child copied")
    case(copy.opt("amount") is Double,"floating primitive class preserved")
    case(copy.getJSONArray("array").opt(1) is Int,"Int preserved")
    case(copy.getJSONArray("array").opt(2) is Long,"Long preserved")
    case(copy.getJSONArray("array").opt(3) is Double,"Double preserved")
    case(copy.getJSONArray("array").opt(4) is Boolean,"Boolean preserved")
    case(copy.getJSONObject("nested").isNull("null"),"JSON null preserved")
    nested.put("string","changed");array.put("new")
    case(copy.getJSONObject("nested").getString("string")=="text","original mutation isolated")
    case(copy.getJSONArray("array").length()==5,"array mutation isolated")
    copy.getJSONObject("nested").put("string","copy")
    case(nested.getString("string")=="changed","copy mutation isolated")
    case(PaymentResponsePolicy.packet(0,copy).state==PaymentResponsePolicy.State.UNKNOWN,"snapshot cannot coerce a floating amount into income")
    for(value in listOf<Any>(0.0,1.0,0.25,true,JSONObject.NULL,"00")) {
        val response=JSONObject().put("retcode",value).put("amount",1).put("receiveStatus",2)
        val result=PaymentResponsePolicy.packet(0,PaymentJsonSnapshot.copy(response))
        case(result.state==PaymentResponsePolicy.State.UNKNOWN,"strict classifier survives snapshot")
    }
    val precise=JSONObject().put("amount",Long.MAX_VALUE).put("receiveStatus",2)
    case(PaymentResponsePolicy.packet(0,PaymentJsonSnapshot.copy(precise)).amountFen==Long.MAX_VALUE,"integer precision retained")
    rejected("array bound"){PaymentJsonSnapshot.copy(JSONObject().put("array",JSONArray().apply{repeat(4097){put(0)}}))}
    rejected("total text budget"){PaymentJsonSnapshot.copy(JSONObject().put("large","x".repeat(2_097_153)))}
    var deep=JSONObject().put("data",1)
    repeat(25){deep=JSONObject().put("child",deep)}
    rejected("depth bound"){PaymentJsonSnapshot.copy(deep)}
    val nodes=JSONArray();repeat(6){nodes.put(JSONArray().apply{repeat(3000){put(0)}})}
    rejected("node budget"){PaymentJsonSnapshot.copy(JSONObject().put("nodes",nodes))}
    val cycle=JSONObject();cycle.put("self",cycle)
    rejected("cycle terminates at depth bound"){PaymentJsonSnapshot.copy(cycle)}
    println("PASS $checks real callback JSON snapshot checks; synthetic data only, no host/Android execution")
}
