/* Hchat MIT reference b9863a7be030823f1d53ec0f1db69b07c4d74fec.
 * Copyright (c) 2026 Hchat contributors; see LICENSE-HCHAT-MIT.
 * Exact official80 storage/sender paths independently read. Never fabricates favorite objects.
 */
package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.Context
import android.os.Looper
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/** Reads only on explicit picker requests; submit rereads a real local-ID object in the current account. */
internal class PaymentFavoriteReply80(
    private val app: Application,
    private val loader: ClassLoader,
    private val report: (String,Throwable?)->Unit
) {
    data class Item(val localId: Long,val title: String,val type: Int,val updatedMillis: Long)
    data class Page(val items: List<Item>,val nextOffset: Int,val hasMore: Boolean,val limitReached: Boolean)
    private val services=PaymentServices80(loader)
    private val main=android.os.Handler(Looper.getMainLooper())
    private val warnings=ConcurrentHashMap.newKeySet<String>()
    private val serviceType=loader.loadClass("xg2.x6")
    private val implementation=loader.loadClass("com.tencent.mm.plugin.fav.n")
    private val storeType=loader.loadClass("xg2.v5")
    private val itemType=loader.loadClass("xg2.y3")
    private val base=loader.loadClass("tm.o3")
    private val resolver=loader.loadClass("dn5.n0").getDeclaredMethod("c",Class::class.java).apply { check(Modifier.isStatic(modifiers)) }
    private val storageGetter=implementation.getDeclaredMethod("qk").apply { check(returnType==storeType) }
    private val getLocal=storeType.getDeclaredMethod("H",Long::class.javaPrimitiveType).apply { check(returnType==itemType) }
    private val list=storeType.getDeclaredMethod("ha",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,
        List::class.java,Set::class.java,loader.loadClass("xg2.t5")).apply { check(List::class.java.isAssignableFrom(returnType)) }
    private val localId=base.getDeclaredField("field_localId").apply { check(type==Long::class.javaPrimitiveType) }
    private val kind=base.getDeclaredField("field_type").apply { check(type==Int::class.javaPrimitiveType) }
    private val updated=base.getDeclaredField("field_updateTime").apply { check(type==Long::class.javaPrimitiveType) }
    private val xml=base.getDeclaredField("field_xml").apply { check(type==String::class.java) }
    private val cachedApi by lazy { CachedApi() }
    private val cachedVoice by lazy { PaymentVoiceReply80(app,loader,report) }
    private val cachedVideo by lazy { PaymentVideoReply80(app,loader,report) }
    private val nativeSend=loader.loadClass("com.tencent.mm.plugin.fav.ui.m8").getDeclaredMethod("g",
        Context::class.java,String::class.java,String::class.java,Boolean::class.javaPrimitiveType,itemType,Runnable::class.java)
        .apply { check(Modifier.isStatic(modifiers)&&returnType==Void.TYPE) }
    init { check(base.isAssignableFrom(itemType)) }
    fun account():String=services.account()
    fun reference(account:String,localId:Long):String {
        require(account.isNotBlank()&&localId>0L)
        return "favorite:${accountHash(account)}:$localId"
    }
    private fun accountHash(account:String)=java.security.MessageDigest.getInstance("SHA-256")
        .digest(account.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    fun supported(type:Int)=type in setOf(1,2,5,8) || (type in setOf(3,4) && runCatching { cachedApi;true }.getOrDefault(false))
    fun typeLabel(type:Int)=when(type){1->"文字";2->"图片";3->"本地缓存AMR语音（发送时校验）";4->"本地缓存MP4视频（发送时校验）";5->"网页";8->"文件";else->"暂不支持类型$type"}

    private fun storage(expected:String):Any {
        check(expected.isNotBlank()&&account()==expected) { "Favorite account unavailable" }
        val service=resolver.invoke(null,serviceType)
        check(implementation.isInstance(service)) { "Favorite service unavailable" }
        val storage=storageGetter.invoke(service)?:error("Favorite storage unavailable")
        check(storeType.isInstance(storage)&&account()==expected) { "Favorite account changed" }
        return storage
    }

    /** Prefix pagination intentionally avoids a3.R0: that method may start a network batch download. */
    fun loadPage(expectedAccount:String,offset:Int=0):Page {
        check(Looper.myLooper()!==Looper.getMainLooper()) { "Favorite lookup requires IO" }
        require(offset in 0 until MAX_ITEMS && offset%PAGE_SIZE==0)
        val limit=minOf(MAX_ITEMS+1,offset+PAGE_SIZE+1)
        val current=storage(expectedAccount)
        val rows=list.invoke(current,-1,limit,emptyList<Any>(),emptySet<Any>(),null) as? List<*>
            ?:error("Favorite local list unavailable")
        check(rows.size<=limit&&account()==expectedAccount) { "Favorite list changed account or exceeded bound" }
        val items=ArrayList<Item>()
        for(row in rows.drop(offset).take(PAGE_SIZE)) {
            if(row==null||!itemType.isInstance(row))continue
            val id=localId.getLong(row)
            val type=kind.getInt(row)
            if(id<=0)continue
            val raw=xml.get(row) as? String
            val title=if(raw!=null&&raw.length<=262144) sequenceOf("title","datatitle","desc")
                .map{XmlValueReader.getTagValue(raw,it)}.firstOrNull{it.isNotBlank()}.orEmpty() else ""
            val time=updated.getLong(row)
            items+=Item(id,title.replace('\n',' ').replace('\r',' ').take(128).ifBlank { "${typeLabel(type)}收藏 #$id" },
                type,if(time in 1..9999999999L)time*1000 else time)
        }
        check(account()==expectedAccount) { "Favorite account changed" }
        val next=minOf(MAX_ITEMS,offset+PAGE_SIZE)
        val more=rows.size>offset+PAGE_SIZE
        return Page(items.distinctBy{it.localId},next,more&&next<MAX_ITEMS,more&&next>=MAX_ITEMS)
    }

    /** Must run off main: K resolves the selected native item afresh; no cached cross-account objects. */
    fun submit(talker:String,content:String,expectedAccount:String,isCurrent:()->Boolean={true}):PaymentMediaReply80.Outcome {
        // Favorite local IDs are account-local. A bare saved ID must not resolve a different
        // person's item after account switching: explicit picker binds an opaque account digest.
        val reference=Regex("favorite:([a-f0-9]{64}):([1-9][0-9]{0,18})").matchEntire(content)
            ?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        if(reference.groupValues[1]!=accountHash(expectedAccount))return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        val id=reference.groupValues[2].toLongOrNull()?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        if(talker.isBlank()||talker.length>256||talker.any{it.isWhitespace()||it.isISOControl()}||
            !isCurrent()||account()!=expectedAccount||expectedAccount.isBlank())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        val native=try {
            if(Looper.myLooper()===Looper.getMainLooper())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val row=getLocal.invoke(storage(expectedAccount),id)
            if(!itemType.isInstance(row)||localId.getLong(row)!=id||!supported(kind.getInt(row)))
                return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            row
        } catch(error:Throwable){failure("lookup",error);return PaymentMediaReply80.Outcome.NOT_SUBMITTED}
        if(!isCurrent()||account()!=expectedAccount)return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        // Native j6 has no voice branch; native video can fall back to CDN. Neither route is
        // used for3/4: only a verified existing ordinary cache file can become an owned input.
        val selectedType=kind.getInt(native)
        if(selectedType in setOf(3,4))return submitCached(talker,native,id,selectedType,expectedAccount,isCurrent)
        return try {
            // Match host UI caller threading; preparation and local lookup stay on IO.
            // This void entry schedules j6.run; neither posting nor its callback proves delivery.
            val posted=main.post {
                if(isCurrent()&&account()==expectedAccount)try {
                    nativeSend.invoke(null,app,talker,"",false,native,null)
                }catch(error:Throwable){failure("native_outcome_unknown",error)}
            }
            if(posted)PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN else PaymentMediaReply80.Outcome.NOT_SUBMITTED
        } catch(error:Throwable){failure("submission_unknown",error);PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN}
    }
    private fun submitCached(talker:String,row:Any,id:Long,type:Int,expected:String,isCurrent:()->Boolean):PaymentMediaReply80.Outcome {
        fun current()=expected.isNotBlank()&&isCurrent()&&account()==expected
        return try {
            if(Looper.myLooper()===Looper.getMainLooper()||!current())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val api=cachedApi
            val data=api.describe(row,type)?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            // D selects the host's one active favorite root. It may initialize host mappings;
            // it is not advertised as a pure getter. Do not call y/s, scan alternate roots,
            // translate a VFS URI, or invoke a download when it is not an ordinary local path.
            val root=api.localRoot()?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(!current())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val copy=PaymentFavoriteCachedMedia.materialize(app.filesDir,root,data,::current)
                ?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(!current()||api.localRoot()!=root)return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val fresh=getLocal.invoke(storage(expected),id)?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            if(!itemType.isInstance(fresh)||localId.getLong(fresh)!=id||kind.getInt(fresh)!=type||
                api.describe(fresh,type)!=data||!current())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            // A copy is not validation/delivery. Voice checks actual AMR frames; video validates
            // actual tracks/container/time before any native send. Neither consumes CDN metadata.
            if(type==3)cachedVoice.submit(talker,copy.path,expected,::current)
            else cachedVideo.submit(talker,copy.path,expected,::current)
        }catch(error:Throwable){failure("cache_prepare",error);PaymentMediaReply80.Outcome.NOT_SUBMITTED}
    }
    private inner class CachedApi {
        private val protoType=loader.loadClass("ci5.ws0")
        private val dataType=loader.loadClass("ci5.xr0")
        private val proto=base.getDeclaredField("field_favProto").apply{check(type==protoType)}
        private val items=protoType.getDeclaredField("f").apply{check(type==java.util.LinkedList::class.java)}
        private val type=dataType.getDeclaredField("I").apply{check(type==Int::class.javaPrimitiveType)}
        private val id=dataType.getDeclaredField("T").apply{check(type==String::class.java)}
        private val extension=dataType.getDeclaredField("K").apply{check(type==String::class.java)}
        private val md5=dataType.getDeclaredField("M").apply{check(type==String::class.java)}
        private val size=dataType.getDeclaredField("R").apply{check(type==Long::class.javaPrimitiveType)}
        private val root=loader.loadClass("xg2.a3").getDeclaredMethod("F").apply {
            check(Modifier.isStatic(modifiers)&&returnType==String::class.java)
        }
        fun localRoot():java.io.File? {
            val value=root.invoke(null) as? String?:return null
            if(value.length !in 2..4096||value.any{it.isISOControl()}||!value.startsWith("/"))return null
            val raw=java.io.File(value)
            // Canonicalize only the trusted root, then reject symlinks in all metadata-derived
            // descendants. Existing Android /sdcard aliases are allowed; VFS schemes are not.
            return raw.canonicalFile.takeIf{it.isAbsolute&&it.parentFile!=null&&it.isDirectory}
        }
        fun describe(row:Any,selected:Int):PaymentFavoriteCachedMedia.Data? {
            if(selected !in setOf(3,4))return null
            val p=proto.get(row)?:return null
            if(!protoType.isInstance(p))return null
            val list=items.get(p) as? List<*>?:return null
            if(list.size!=1)return null
            val data=list[0]?:return null
            if(!dataType.isInstance(data)||type.getInt(data)!=selected)return null
            return PaymentFavoriteCachedMedia.Data(selected,id.get(data) as? String?:return null,
                extension.get(data) as? String?:"",md5.get(data) as? String?:return null,size.getLong(data))
        }
    }
    private fun failure(stage:String,error:Throwable){if(warnings.add(stage))runCatching {
        report("payment_favorite.$stage",IllegalStateException(error.javaClass.simpleName))
    }}
    companion object { const val PAGE_SIZE=20;const val MAX_ITEMS=1000 }
}
