package com.luckycry.blackearstud.payment

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest

/** Deterministic optimistic-save token over exactly one confirmed payment feature.
 * Includes primitive types and key presence; excludes statistics, account IDs and other features.
 * This is a stale-draft detector, not a credential, signature or distributed transaction lock.
 */
internal object PaymentSettingsSnapshot {
    const val EXPECTED_KEY = "__payment_expected_v1"
    fun fingerprint(feature: String, values: Map<String, *>): String {
        val keys = PaymentPreferenceSchema.allowedKeys(feature).sorted()
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { data ->
            fun text(value: String) {
                val raw=value.toByteArray(Charsets.UTF_8)
                data.writeInt(raw.size); data.write(raw)
            }
            text("BlackEarStud-payment-snapshot-v1");text(feature)
            for(key in keys) {
                text(key)
                if(!values.containsKey(key)) data.writeByte(0)
                else when(val value=values[key]) {
                    is Boolean -> { data.writeByte(1);data.writeBoolean(value) }
                    is Int -> { data.writeByte(2);data.writeInt(value) }
                    is Long -> { data.writeByte(3);data.writeLong(value) }
                    is String -> { data.writeByte(4);text(value) }
                    else -> throw IllegalArgumentException("Invalid payment snapshot primitive")
                }
            }
        }
        return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray())
            .joinToString(""){"%02x".format(it.toInt() and 255)}
    }
}
