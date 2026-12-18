package com.luckycry.blackearstud.payment

import org.json.JSONArray
import org.json.JSONObject

/** Bounded, type-preserving snapshot of callback JSON. A stringify/parse round-trip
 * can turn Double(1.0) into integer1 and defeat strict result/account classifiers.
 * This helper copies only JSON data; it performs no host/storage/network operation.
 */
internal object PaymentJsonSnapshot {
    fun copy(source: JSONObject): JSONObject {
        var nodes=0
        var characters=0L
        fun text(value:String) {
            characters+=value.length.toLong()
            require(characters<=2_097_152L) { "Callback text exceeds snapshot bound" }
        }
        fun visit(value:Any?,depth:Int):Any {
            require(depth<=24 && ++nodes<=16_384) { "Callback structure exceeds snapshot bound" }
            return when(value) {
                null, JSONObject.NULL -> JSONObject.NULL
                is JSONObject -> JSONObject().apply {
                    val keys=value.keys()
                    while(keys.hasNext()) {
                        val key=keys.next();text(key)
                        put(key,visit(value.opt(key),depth+1))
                    }
                }
                is JSONArray -> JSONArray().apply {
                    require(value.length()<=4096) { "Callback array exceeds snapshot bound" }
                    for(index in 0 until value.length())put(visit(value.opt(index),depth+1))
                }
                is String -> {text(value);value}
                is Boolean -> value
                is Number -> value // Preserve integral/floating classes; policies decide what is valid.
                else -> error("Unexpected callback JSON value")
            }
        }
        return visit(source,0) as JSONObject
    }
}
