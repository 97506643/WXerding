package com.luckycry.blackearstud.payment

import android.content.SharedPreferences
import org.json.JSONObject
import java.security.MessageDigest

/** Write-ahead, hash-only guard. Unknown operation outcomes stay reserved across restarts.
 * A full/corrupt journal fails closed rather than evicting potentially active transfers.
 */
internal class PaymentAttemptJournal(private val prefs: SharedPreferences, private val namespace: String) {
    @Synchronized fun reserve(account: String, identity: String): Boolean {
        return try {
            fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            if (account.isBlank()) return false
            val partition = "$namespace.${hash(account)}"
            val id = hash(identity)
            val raw = prefs.getString(partition, "{}").orEmpty()
            if (raw.length > 262_144) return false
            val data = JSONObject(raw)
            // Unknown outcomes never expire into an automatic retry. At capacity fail closed.
            if (data.has(id) || data.length() >= 4096) return false
            data.put(id, System.currentTimeMillis())
            // Durable reservation precedes the irreversible native queue invocation.
            prefs.edit().putString(partition,data.toString()).commit()
        } catch (_: Throwable) { false }
    }
    companion object { const val PREFS_NAME = "blackearstud.payment.operation-ledger.v1" }
}
