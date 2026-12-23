package com.luckycry.plugin

import android.content.ContentValues
import java.util.Collections

/** Script message bean for messages observed at the storage layer. */
class PluginMessage(values: Map<String, Any?>) {
    private val map = values
    private val talkerValue = text("talker")
    private val contentValue = rawText("content")
    private val sendValue = number("isSend") == 1L
    private val typeValue = number("type").toInt()
    private val msgIdValue = number("msgId")
    private val msgSvrIdValue = number("msgSvrId")
    private val createTimeValue = number("createTime")

    private fun rawText(key: String): String = map[key]?.toString().orEmpty()

    private fun text(key: String): String = rawText(key)

    private fun number(key: String): Long = when (val value = map[key]) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull() ?: 0L
        else -> 0L
    }

    private fun senderFromContent(): String {
        if (!talkerValue.endsWith("@chatroom", ignoreCase = true)) return talkerValue
        val lineEnd = contentValue.indexOf('\n')
        if (lineEnd <= 0) return ""
        return contentValue.substring(0, lineEnd).trim().removeSuffix(":")
    }

    fun getXml(): String = contentValue
    fun getTalker(): String = talkerValue
    fun getTalkerId(): String = talkerValue
    fun getSender(): String = senderFromContent()
    fun getSendTalker(): String = getSender()
    fun getSenderId(): String = getSender()
    fun getContent(): String {
        if (talkerValue.endsWith("@chatroom", ignoreCase = true)) {
            val lineEnd = contentValue.indexOf('\n')
            if (lineEnd > 0) return contentValue.substring(lineEnd + 1).trim()
        }
        return contentValue
    }
    fun getText(): String = getContent()
    fun getMsgId(): Long = msgIdValue
    fun getMsgSvrId(): Long = msgSvrIdValue
    fun getMsgType(): String = if (typeValue > 0) typeValue.toString() else ""
    fun getType(): String = getMsgType()
    fun getCreateTime(): Long = createTimeValue
    fun getCreateTimeSeconds(): Long = if (createTimeValue > 100000000000L) createTimeValue / 1000L else createTimeValue
    fun getMsgSource(): String = text("msgSource")
    fun getAtUserList(): List<String> = Collections.emptyList()
    fun getSelfWxId(): String = ""
    fun getSource(): String = "message_db"
    fun getKind(): String = if (sendValue) "send" else "receive"
    fun getNativeUrl(): String = ""
    fun getMessage(): Any? = this
    fun getStoredMessage(): Any? = this
    fun getImageMsg(): Any? = null
    fun getVideoMsg(): Any? = null
    fun getQuoteMsg(): Any? = null
    fun getFileMsg(): Any? = null
    fun getTransferMsg(): Any? = null
    fun getPatMsg(): Any? = null
    fun isSend(): Boolean = sendValue
    fun isSelf(): Boolean = sendValue
    fun isGroupChat(): Boolean = talkerValue.endsWith("@chatroom", ignoreCase = true)
    fun isChatroom(): Boolean = isGroupChat()
    fun isImChatroom(): Boolean = talkerValue.endsWith("@im.chatroom", ignoreCase = true)
    fun isPrivateChat(): Boolean = !isGroupChat()
    fun isOpenIM(): Boolean = talkerValue.endsWith("@openim", ignoreCase = true)
    fun isOfficialAccount(): Boolean = talkerValue.startsWith("gh_")
    fun isText(): Boolean = typeValue == 1
    fun isImage(): Boolean = typeValue == 3
    fun isVoice(): Boolean = typeValue == 34
    fun isVideo(): Boolean = typeValue == 43 || typeValue == 62
    fun isAppMsg(): Boolean = typeValue == 49
    fun isApp(): Boolean = isAppMsg()
    fun isEmoji(): Boolean = typeValue == 47
    fun isLocation(): Boolean = typeValue == 48
    fun isSystem(): Boolean = typeValue in 10000..19999 || typeValue == 10002
    fun isRedPacket(): Boolean = typeValue == 49 && contentValue.contains("wcpay", ignoreCase = true)
    fun isRedBag(): Boolean = isRedPacket()
    fun isTransfer(): Boolean = typeValue == 49 && contentValue.contains("transfers", ignoreCase = true)
    fun isQuote(): Boolean = typeValue == 49 && contentValue.contains("refermsg", ignoreCase = true)
    fun isFile(): Boolean = typeValue == 49 && contentValue.contains("appattach", ignoreCase = true)
    fun isLink(): Boolean = typeValue == 49 && contentValue.contains("weburl", ignoreCase = true)
    fun isMusic(): Boolean = typeValue == 49 && contentValue.contains("music", ignoreCase = true)
    fun isNote(): Boolean = typeValue == 49 && contentValue.contains("record", ignoreCase = true)
    fun isShareCard(): Boolean = typeValue == 42
    fun isVoip(): Boolean = typeValue == 50 || typeValue == 53
    fun isVoipVoice(): Boolean = typeValue == 34 && contentValue.contains("voip", ignoreCase = true)

    companion object {
        fun from(values: ContentValues): PluginMessage {
            val map = HashMap<String, Any?>()
            for (key in values.keySet()) map[key] = values.get(key)
            return PluginMessage(map)
        }
    }
}
