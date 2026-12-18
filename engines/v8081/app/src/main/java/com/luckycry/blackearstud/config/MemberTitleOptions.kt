package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle

/** Local display-only nickname badge style. No role, message or authority is modified. */
data class MemberTitleOptions(
    val showMembers: Boolean = true,
    val ownerName: String = "群主", val adminName: String = "管理员", val memberName: String = "群员",
    val ownerBackground: String = "#F59E0B", val ownerText: String = "#FFFFFF",
    val adminBackground: String = "#22C55E", val adminText: String = "#FFFFFF",
    val memberBackground: String = "#64748B", val memberText: String = "#FFFFFF",
    val customBackground: String = "#3B82F6", val customText: String = "#FFFFFF",
    val textSize: Float = 10f, val cornerRadius: Int = 4,
    val paddingHorizontal: Int = 4, val paddingVertical: Int = 1,
    val gap: Int = 4, val offsetY: Int = 0, val customRules: String = ""
) {
    fun validated(): Boolean = listOf(ownerName, adminName, memberName).all(::validTitle) &&
        listOf(ownerBackground, ownerText, adminBackground, adminText, memberBackground, memberText, customBackground, customText).all(::validColor) &&
        textSize.isFinite() && textSize in 8f..16f && cornerRadius in 0..12 && paddingHorizontal in 0..12 &&
        paddingVertical in 0..6 && gap in 0..16 && offsetY in -8..8 && parseRules(customRules) != null

    fun customTitle(room: String, member: String): String? = parseRules(customRules)?.get(room to member)
    fun preferenceMap(): Map<String, Any> = linkedMapOf(
        PREFIX+"show_members" to showMembers, PREFIX+"owner_name" to ownerName, PREFIX+"admin_name" to adminName,
        PREFIX+"member_name" to memberName, PREFIX+"owner_background" to ownerBackground, PREFIX+"owner_text" to ownerText,
        PREFIX+"admin_background" to adminBackground, PREFIX+"admin_text" to adminText,
        PREFIX+"member_background" to memberBackground, PREFIX+"member_text" to memberText,
        PREFIX+"custom_background" to customBackground, PREFIX+"custom_text" to customText,
        PREFIX+"text_size" to textSize, PREFIX+"corner_radius" to cornerRadius,
        PREFIX+"padding_horizontal" to paddingHorizontal, PREFIX+"padding_vertical" to paddingVertical,
        PREFIX+"gap" to gap, PREFIX+"offset_y" to offsetY, PREFIX+"custom_rules" to customRules)
    fun writeTo(bundle: Bundle) {
        preferenceMap().forEach { (key, value) -> when(value) {
            is Boolean -> bundle.putBoolean(key,value); is String -> bundle.putString(key,value)
            is Int -> bundle.putInt(key,value); is Float -> bundle.putFloat(key,value)
        } }
    }
    companion object {
        const val PREFIX = "member_title_"
        const val KEY_TEXT_SIZE = PREFIX+"text_size"
        val booleanKeys: Set<String> = setOf(PREFIX+"show_members")
        val floatKeys: Set<String> = setOf(KEY_TEXT_SIZE)
        val intKeys: Set<String> = setOf(PREFIX+"corner_radius", PREFIX+"padding_horizontal", PREFIX+"padding_vertical", PREFIX+"gap", PREFIX+"offset_y")
        val stringKeys: Set<String> = setOf(PREFIX+"owner_name", PREFIX+"admin_name", PREFIX+"member_name",
            PREFIX+"owner_background", PREFIX+"owner_text", PREFIX+"admin_background", PREFIX+"admin_text",
            PREFIX+"member_background", PREFIX+"member_text", PREFIX+"custom_background", PREFIX+"custom_text", PREFIX+"custom_rules")
        val allowedKeys: Set<String> = booleanKeys + floatKeys + intKeys + stringKeys
        private val hex = Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
        fun validColor(value: String): Boolean { val colors=value.split(','); return colors.size in 1..2 && colors.all(hex::matches) }
        fun validTitle(value: String): Boolean = value.isNotBlank() && value.codePointCount(0,value.length) in 1..8 && value.none(Char::isISOControl)
        fun validId(value: String): Boolean = value.length in 1..256 && value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_-.@" }
        fun isRoom(value: String) = validId(value) && (value.endsWith("@chatroom") || value.endsWith("@im.chatroom"))
        fun parseRules(value: String): Map<Pair<String,String>,String>? {
            if (value.length > 16_384) return null
            val lines=value.lineSequence().filter { it.isNotBlank() }.toList()
            if (lines.size > 256) return null
            val result=linkedMapOf<Pair<String,String>,String>()
            for(line in lines) {
                val eq=line.indexOf('='); val bar=line.indexOf('|')
                if (bar<=0 || eq<=bar+1) return null
                val room=line.substring(0,bar); val member=line.substring(bar+1,eq); val title=line.substring(eq+1)
                if (!isRoom(room) || !validId(member) || isRoom(member) || !validTitle(title) || result.put(room to member,title)!=null) return null
            }
            return result
        }
        @Suppress("DEPRECATION") fun fromBundle(bundle: Bundle): MemberTitleOptions {
            val defaults=MemberTitleOptions().preferenceMap()
            fun raw(name:String):Any = if (bundle.containsKey(PREFIX+name)) bundle.get(PREFIX+name)
                ?: throw IllegalArgumentException("Invalid title option") else defaults.getValue(PREFIX+name)
            fun text(name:String)=raw(name) as? String ?: throw IllegalArgumentException("Invalid title primitive")
            fun number(name:String)=raw(name) as? Int ?: throw IllegalArgumentException("Invalid title primitive")
            return MemberTitleOptions(raw("show_members") as? Boolean ?: throw IllegalArgumentException("Invalid title primitive"),
                text("owner_name"),text("admin_name"),text("member_name"),text("owner_background"),text("owner_text"),
                text("admin_background"),text("admin_text"),text("member_background"),text("member_text"),text("custom_background"),text("custom_text"),
                raw("text_size") as? Float ?: throw IllegalArgumentException("Invalid title primitive"),
                number("corner_radius"),number("padding_horizontal"),number("padding_vertical"),number("gap"),number("offset_y"),text("custom_rules"))
        }
        fun fromPreferences(prefs: SharedPreferences?): MemberTitleOptions {
            if (prefs==null) return MemberTitleOptions()
            return runCatching {
                val b=Bundle(); val all=prefs.all
                for(key in allowedKeys) if(all.containsKey(key)) when(val value=all[key]) {
                    is Boolean -> b.putBoolean(key,value); is String -> b.putString(key,value)
                    is Int -> b.putInt(key,value); is Float -> b.putFloat(key,value)
                    else -> throw IllegalArgumentException("Invalid title primitive")
                }
                fromBundle(b).takeIf { it.validated() } ?: MemberTitleOptions()
            }.getOrDefault(MemberTitleOptions())
        }
    }
}
