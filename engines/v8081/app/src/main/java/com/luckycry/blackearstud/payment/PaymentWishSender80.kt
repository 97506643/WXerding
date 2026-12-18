/* Adapted from Hchat RedPacketWishSender, MIT b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * Constructor semantics verified against official80 g6: sendId,wishing,receiveId,ver.
 */
package com.luckycry.blackearstud.payment

import android.app.Application

/** Result-triggered optional blessing; accepted means queue submission, not server success. */
internal class PaymentWishSender80(app: Application,loader: ClassLoader) {
    private val services = PaymentServices80(loader)
    private val journal = PaymentAttemptJournal(app.getSharedPreferences(PaymentAttemptJournal.PREFS_NAME,0),"wish")
    private val constructor = loader.loadClass("com.tencent.mm.plugin.luckymoney.model.g6")
        .getDeclaredConstructor(String::class.java,String::class.java,String::class.java,String::class.java)
    fun send(account: String,sendId: String,receiveId: String,version: String,text: String): Boolean {
        if (account.isBlank() || services.account() != account || sendId.isBlank() || receiveId.isBlank()) return false
        require(sendId.length <= 256 && receiveId.length <= 256 && version.length <= 64 && text.length in 1..16384)
        if (!journal.reserve(account,"$sendId:$receiveId")) return false
        if (services.account() != account) return false
        val request=constructor.newInstance(sendId,text,receiveId,version.ifBlank { "v1.0" })
        if (services.account() != account) return false
        return services.send(request)
    }
}
