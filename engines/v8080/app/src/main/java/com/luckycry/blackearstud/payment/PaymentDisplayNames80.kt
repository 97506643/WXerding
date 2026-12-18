package com.luckycry.blackearstud.payment

import android.database.Cursor
import android.os.Looper
import java.util.LinkedHashMap

/** Bounded current-account lookups; no main-thread database reads or persistent contact copies. */
internal class PaymentDisplayNames80(private val loader: ClassLoader) {
    private val services=PaymentServices80(loader)
    private val cache=object:LinkedHashMap<String,String>(64,.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,String>?)=size>256
    }
    private var account=""
    @Synchronized fun display(talker:String,id:String):String {
        if (id.isBlank() || id.length>256) return id
        val captured=services.account()
        if(captured.isBlank())return id
        if(account!=captured){cache.clear();account=captured}
        val key="$talker\u0000$id"
        cache[key]?.let{return it}
        if(Looper.myLooper()===Looper.getMainLooper())return id
        val resolved=runCatching {
            val (db,query)=database()
            val group=talker.endsWith("@chatroom")||talker.endsWith("@im.chatroom")
            if(group && id!=talker) roomName(db,query,talker,id).takeIf{it.isNotBlank()}
                ?: contactName(db,query,id)
            else contactName(db,query,id)
        }.getOrDefault(id).ifBlank{id}.take(160)
        if(services.account()!=captured)return id
        cache[key]=resolved
        return resolved
    }
    private fun database():Pair<Any,java.lang.reflect.Method> {
        val service=loader.loadClass("zp0.j1").getDeclaredMethod("v",Class::class.java)
            .invoke(null,loader.loadClass("gp3.c4"))
        val storage=loader.loadClass("com.tencent.mm.plugin.messenger.foundation.h2").getDeclaredMethod("Fj").invoke(service)
        val cls=loader.loadClass("com.tencent.mm.storage.k4")
        check(cls.isInstance(storage))
        val db=cls.getDeclaredField("d").apply{check(type.name=="gg5.k0");isAccessible=true}.get(storage)
            ?: error("contact database unavailable")
        val query=loader.loadClass("gg5.k0").getMethod("B",String::class.java,Array<String>::class.java)
        check(Cursor::class.java.isAssignableFrom(query.returnType))
        return db to query
    }
    private fun contactName(db:Any,query:java.lang.reflect.Method,id:String):String {
        val cursor=query.invoke(db,"SELECT conRemark,nickname FROM rcontact WHERE username=? LIMIT 1",arrayOf(id)) as? Cursor ?:return id
        cursor.use {
            if(!it.moveToFirst())return id
            return it.getString(it.getColumnIndexOrThrow("conRemark")).orEmpty().ifBlank {
                it.getString(it.getColumnIndexOrThrow("nickname")).orEmpty()
            }.ifBlank{id}
        }
    }
    private fun roomName(db:Any,query:java.lang.reflect.Method,group:String,id:String):String {
        val cursor=query.invoke(db,"SELECT roomdata FROM chatroom WHERE chatroomname=? LIMIT 1",arrayOf(group)) as? Cursor ?:return ""
        val bytes=cursor.use{if(it.moveToFirst())it.getBlob(it.getColumnIndexOrThrow("roomdata"))else null}?:return ""
        if(bytes.isEmpty()||bytes.size>2_000_000)return ""
        // Same fixed80 roomdata protobuf fields used by the independently verified GroupMonitorRuntime.
        val proto=loader.loadClass("vo.a")
        val parsed=loader.loadClass("com.tencent.mm.protobuf.f").getMethod("parseFrom",ByteArray::class.java)
            .invoke(proto.getConstructor().newInstance(),bytes)
        val members=proto.getDeclaredField("d").apply{isAccessible=true}.get(parsed) as? List<*>?:return ""
        if(members.size>5000)return ""
        val member=loader.loadClass("vo.b")
        val user=member.getDeclaredField("d").apply{check(type==String::class.java);isAccessible=true}
        val name=member.getDeclaredField("e").apply{check(type==String::class.java);isAccessible=true}
        for(row in members)if(member.isInstance(row)&&user.get(row)==id)return (name.get(row) as? String).orEmpty()
        return ""
    }
}
