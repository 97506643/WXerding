/* Adapted from Hchat TransferReceiveAccountStore, MIT; see LICENSE-HCHAT-MIT.
 * Copyright (c) 2026 Hchat contributors. No fabricated or cross-account cached targets.
 */
package com.luckycry.blackearstud.payment

import org.json.JSONArray
import org.json.JSONObject

/** Pure bounded query-response parsing. Incomplete/ambiguous data never selects an account. */
internal object PaymentTransferAccounts {
    data class Account(val type: Int, val subId: Long, val serial: String, val name: String) {
        val key: String get() = "$type:$subId"
    }
    /** Full parse or null; aliases remain so preset matching sees all native labels. */
    fun available(response: JSONObject): List<Account>? = runCatching {
        val result = ArrayList<Account>()
        var nodes = 0
        fun number(value: Any?): Long = when(value) {
            is Int -> value.toLong()
            is Long -> value
            is String -> {
                require(value.matches(Regex("(?:0|[1-9][0-9]{0,18})")))
                value.toLong()
            }
            else -> error("Account numeric field malformed")
        }.also { require(it >= 0L) }
        fun text(value: Any?): String {
            require(value is String && value.length <= 256 && value.none { it.isISOControl() })
            return value.trim()
        }
        fun add(account: Account) {
            require(result.size < 256)
            // A duplicate key with a different bank binding is conflicting, not a candidate
            // to silently discard using distinctBy. Labels may legitimately be aliases.
            require(result.none { it.key == account.key && it.serial != account.serial })
            result += account
        }
        fun walk(value: Any?, depth: Int) {
            require(depth <= 20 && ++nodes <= 16_384)
            when (value) {
                is JSONObject -> {
                    if (value.has("recv_channel_type") || value.has("recv_channel_name")) {
                        require(value.has("recv_channel_type") && value.has("recv_channel_name"))
                        val available = if(value.has("recv_channel_avail_state")) number(value.opt("recv_channel_avail_state")) else 1L
                        if (available == 1L) {
                            val name = text(value.opt("recv_channel_name"))
                            require(name.isNotBlank())
                            val type = number(value.opt("recv_channel_type")).also { require(it <= Int.MAX_VALUE) }.toInt()
                            val serial = if(value.has("bind_serial")) text(value.opt("bind_serial")) else ""
                            val sub = value.optJSONObject("sub_recv_channel_info")
                            if(value.has("sub_recv_channel_info")) require(sub != null)
                            val default = if(sub?.has("default_sub_recv_channel_id") == true) number(sub.opt("default_sub_recv_channel_id")) else 0L
                            add(Account(type,default,serial,name))
                            val list = sub?.optJSONArray("sub_recv_channel_list")
                            if(sub?.has("sub_recv_channel_list") == true) require(list != null)
                            if(list != null) {
                                require(list.length() <= 256)
                                for(i in 0 until list.length()) {
                                    val item = list.optJSONObject(i) ?: error("Invalid sub-account")
                                    val subName = text(item.opt("name"))
                                    require(subName.isNotBlank())
                                    add(Account(type,number(item.opt("id")),serial,"$name · $subName"))
                                }
                            }
                        }
                    }
                    val keys = value.keys()
                    while (keys.hasNext()) walk(value.opt(keys.next()),depth+1)
                }
                is JSONArray -> {
                    require(value.length() <= 512)
                    for(i in 0 until value.length()) walk(value.opt(i),depth+1)
                }
            }
        }
        walk(response,0)
        result.toList()
    }.getOrNull()
    fun find(response: JSONObject, selected: String): Account? {
        if (selected.isBlank() || selected.length > 256) return null
        val parsed=available(response) ?: return null
        val candidates = parsed.filter {
            when (selected) {
                "preset:lqt" -> it.name.replace(" ","").contains("零钱通")
                "preset:business" -> it.name.contains("经营") || it.name.contains("商户")
                else -> it.key == selected
            }
        }.distinctBy { it.key }
        // At no point may truncated traversal make an apparently unique match.
        return candidates.singleOrNull()
    }
}
