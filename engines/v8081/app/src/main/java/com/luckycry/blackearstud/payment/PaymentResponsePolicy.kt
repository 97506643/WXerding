package com.luckycry.blackearstud.payment

import org.json.JSONObject

/** Pure classification of an already identity/account-correlated native response.
 * No queue submission, parsing side effects, retries or account lookup live here.
 * Native callback code0 is an operation acknowledgement, not independent wallet reconciliation.
 */
internal object PaymentResponsePolicy {
    enum class State { CONFIRMED, FAILED, UNKNOWN, NEEDS_CONFIRMATION }
    data class Decision(val state: State, val reason: String, val amountFen: Long? = null)

    // Verified in official80 n0.onGYNetEnd and the luckymoney response handlers.
    // Presence of an interactive structure is deliberately conservative: it is not
    // permission to bypass the native page or claim success from a partial response.
    private val confirmationKeys = setOf("intercept_win", "intercept_win_after", "real_name_info",
        "half_page_info", "left_button_continue", "open_minimch_guide")
    private val returnKeys = setOf("retcode", "ret_code")
    private val signedInteger = Regex("-?(?:0|[1-9][0-9]*)")

    fun common(code: Int, json: JSONObject?): Decision = classifyCommon(code,json,false)

    private fun classifyCommon(code: Int, json: JSONObject?, packetResponse: Boolean): Decision {
        if (code != 0) return Decision(State.FAILED,"微信业务回调返回失败")
        if (json == null) return Decision(State.UNKNOWN,"微信未返回可核实的业务数据")
        for (key in returnKeys) if (json.has(key)) {
            val value = integer(json.opt(key))
                ?: return Decision(State.UNKNOWN,"业务返回码类型不明确")
            if (value != 0L) return Decision(State.FAILED,"微信业务数据返回失败")
        }
        for (key in confirmationKeys) if (json.has(key)) {
            // Empty strings carry no continuation token. All structured, null or
            // malformed values remain guarded rather than relying on optString coercion.
            val value = json.opt(key)
            if (packetResponse && inactivePacketHint(key,value)) continue
            if (value !is String || value.isNotBlank())
                return Decision(State.NEEDS_CONFIRMATION,"微信要求额外页面或身份确认，未计成功")
        }
        return Decision(State.CONFIRMED,"")
    }

    /** Exact80 packet handlers parse these two hints via optJSONObject. Empty/null
     * metadata and explicit inactive flags are NOT a request for another UI. Keep
     * unknown types/flags guarded, and do not apply packet semantics to transfers.
     * half_page_info stays string-only: JSONObject.NULL can stringify as "null".
     */
    private fun inactivePacketHint(key:String,value:Any?):Boolean = when(key) {
        "intercept_win" -> when(value) {
            null, JSONObject.NULL -> true
            is JSONObject -> value.length()==0 || (value.has("win_type") && integer(value.opt("win_type"))==0L)
            else -> false
        }
        "real_name_info" -> when(value) {
            null, JSONObject.NULL -> true
            is JSONObject -> value.length()==0 || (value.has("guide_flag") &&
                (value.opt("guide_flag")=="" || integer(value.opt("guide_flag"))==0L))
            else -> false
        }
        "left_button_continue" -> integer(value)==0L // An inactive half-page option, not an independent continuation.
        else -> false
    }

    fun packet(code: Int, json: JSONObject?): Decision {
        val base = classifyCommon(code,json,true)
        if (base.state != State.CONFIRMED) return base
        val response = checkNotNull(json)
        val status = integer(response.opt("receiveStatus"))
            ?: return Decision(State.UNKNOWN,"未取得明确的领取状态")
        if (status != 2L) return Decision(State.UNKNOWN,"微信未确认本人已领取")
        // amount is personal (e1.q); recAmount is aggregate (e1.s), never a fallback.
        val amount = integer(response.opt("amount"))
            ?: return Decision(State.UNKNOWN,"未取得明确的本人实收金额")
        if (amount <= 0L) return Decision(State.UNKNOWN,"未取得正数的本人实收金额")
        return Decision(State.CONFIRMED,"",amount)
    }

    fun transfer(code: Int, json: JSONObject?): Decision = common(code,json)

    /** Exact integral primitives or canonical decimal strings only. Reject coercion,
     * floating-point rounding, booleans, JSON null and overflow as unknown.
     */
    private fun integer(value: Any?): Long? = when (value) {
        is Int -> value.toLong()
        is Long -> value
        is Short -> value.toLong()
        is Byte -> value.toLong()
        is String -> if (value.length <= 20 && signedInteger.matches(value)) value.toLongOrNull() else null
        else -> null
    }
}
