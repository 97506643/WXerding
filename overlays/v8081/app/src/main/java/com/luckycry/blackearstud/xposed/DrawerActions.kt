package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.atomic.AtomicBoolean

internal object DrawerActions {
    fun start(a: Activity, action: String): Boolean {
        val screens = when (action) {
            "profile" -> listOf("setting.ui.setting_new.CommonSettingsUI")
            "status" -> listOf("textstatus.ui.TextStatusDoWhatActivityV2","textstatus.ui.TextStatusDoWhatActivity")
            "friend" -> listOf("subapp.ui.pluginapp.AddMoreFriendsUI")
            "moments" -> listOf("sns.ui.improve.ImproveSnsTimelineUI")
            "channels" -> listOf("finder.ui.FinderHomeAffinityUI","finder.ui.FinderHomeUI")
            "wechat" -> listOf("setting.ui.setting_new.MainSettingsUI")
            "favorites" -> listOf("fav.ui.FavoriteIndexUI")
            "scan" -> listOf("scanner.ui.BaseScanUI")
            "pay" -> listOf("offline.ui.WalletOfflineCoinPurseUI","mall.ui.MallIndexUIv2")
            "wallet" -> listOf("mall.ui.MallIndexUIv2")
            else -> return false
        }
        return screens.any { suffix ->
            val intent = Intent().setClassName(a.packageName, "com.tencent.mm.plugin.$suffix")
            if (suffix.endsWith("MallIndexUIv2")) intent.putExtra("key_not_goto_launcher_ui_when_back",true)
            if (action=="profile") intent.putExtra("key_config_item","SettingGroup_Main_PersonalInfo")
            if (action=="status") intent.putExtra("KEY_IS_ENTER",true)
            runCatching { a.startActivity(intent) }.isSuccess
        }
    }
    private val busy = AtomicBoolean(false)
    fun markRead(host: Application) {
        if(!busy.compareAndSet(false,true)) return
        Thread({
            val msg = runCatching { nativeRead(host.classLoader) }.getOrElse { "未能读取会话列表" }
            busy.set(false)
            Handler(Looper.getMainLooper()).post { Toast.makeText(host,msg,Toast.LENGTH_SHORT).show() }
        },"blackear-read").start()
    }
    // Use the host's ordinary conversation-menu operation; never delete rows or issue SQL updates.
    private fun nativeRead(loader:ClassLoader):String {
        val lookup=loader.loadClass("o61.i9").getMethod("b")
        val store=lookup.returnType.getMethod("s").invoke(lookup.invoke(null)) ?: error("No storage")
        val cls=loader.loadClass("com.tencent.mm.storage.n4")
        check(cls.isInstance(store))
        val query=cls.getMethod("B",Integer.TYPE,List::class.java,String::class.java,java.lang.Boolean.TYPE)
        val mark=cls.getMethod("e0",String::class.java)
        check(mark.returnType==java.lang.Boolean.TYPE)
        val conversations=linkedSetOf<String>()
        (query.invoke(store,0,null,"*",false) as Cursor).use { c ->
            val user=c.getColumnIndexOrThrow("username")
            val counts=listOf("unReadCount","unReadMuteCount","atCount").map(c::getColumnIndex).filter { it>=0 }
            check(counts.isNotEmpty())
            while(c.moveToNext()) {
                if(counts.any { c.getInt(it)>0 }) c.getString(user)?.takeIf { it.isNotBlank() }?.let(conversations::add)
            }
        }
        if(conversations.isEmpty()) return "没有未读会话"
        val done=conversations.count { runCatching { mark.invoke(store,it)==true }.getOrDefault(false) }
        return "已标为已读：$done / ${conversations.size} 个会话"
    }
}
