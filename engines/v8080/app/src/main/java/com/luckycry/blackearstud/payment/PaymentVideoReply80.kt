package com.luckycry.blackearstud.payment

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Official80 native ShowVideoUI caller -> d5.Xj -> Vj/Wj -> video task.
 * Only owned H264/AAC MP4, <=60s. No codec conversion, native private-file overwrite or retries.
 */
internal class PaymentVideoReply80(
    private val app: Application, private val loader: ClassLoader,
    private val report:(String,Throwable?)->Unit
) {
    private val services=PaymentServices80(loader)
    private val main=Handler(Looper.getMainLooper())
    private val warned=ConcurrentHashMap.newKeySet<String>()
    private val manager=loader.loadClass("lt5.d5")
    private val getter=loader.loadClass("ep3.w1").getDeclaredMethod("a").apply {
        check(java.lang.reflect.Modifier.isStatic(modifiers)&&returnType.name=="ep3.c1")
    }
    private val send=manager.getDeclaredMethod("Xj",Context::class.java,String::class.java,String::class.java,
        String::class.java,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,
        Boolean::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,String::class.java,String::class.java)
        .apply {check(returnType==Void.TYPE&&!java.lang.reflect.Modifier.isStatic(modifiers))}

    fun submit(talker:String,content:String,expectedAccount:String,isCurrent:()->Boolean):PaymentMediaReply80.Outcome {
        if(Looper.myLooper()===Looper.getMainLooper())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        fun current()=isCurrent()&&expectedAccount.isNotBlank()&&services.account()==expectedAccount
        if(talker.isBlank()||talker.length>256||talker.any{it.isWhitespace()||it.isISOControl()}||!current())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
        return try {
            val file=PaymentOwnedMediaFile.resolve(app.filesDir,content)?:return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val duration=validateTracks(file)
            if(!current())return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            val thumb=thumbnail(file)
            if(!current()||PaymentOwnedMediaFile.resolve(app.filesDir,content)!=file)return PaymentMediaReply80.Outcome.NOT_SUBMITTED
            // Files/hash/metadata are prepared on IO. Only the short native high-level entry runs on main,
            // matching the inspected host ShowVideoUI caller. Posting is not a delivery acknowledgement.
            val posted=main.post {
                if(!current())return@post
                try {
                    val service=getter.invoke(null)
                    if(!manager.isInstance(service)||!current())return@post
                    send.invoke(service,app,talker,file.absolutePath,thumb.absolutePath,1,duration,true,false,"",null)
                } catch(error:Throwable){failure("native_outcome_unknown",error)}
            }
            if(posted)PaymentMediaReply80.Outcome.SUBMITTED_UNKNOWN else PaymentMediaReply80.Outcome.NOT_SUBMITTED
        }catch(error:Throwable){failure("prepare",error);PaymentMediaReply80.Outcome.NOT_SUBMITTED}
    }
    private fun validateTracks(file:File):Int {
        val extractor=MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            check(extractor.trackCount in 1..4)
            var videos=0;var audio=0;var duration=0L
            for(i in 0 until extractor.trackCount){
                val format=extractor.getTrackFormat(i)
                val mime=format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/")-> {
                        check(mime=="video/avc" && ++videos==1)
                        val w=format.getInteger(MediaFormat.KEY_WIDTH);val h=format.getInteger(MediaFormat.KEY_HEIGHT)
                        check(w in 1..4096&&h in 1..4096&&w.toLong()*h<=8_847_360)
                        check(format.containsKey(MediaFormat.KEY_DURATION))
                        duration=format.getLong(MediaFormat.KEY_DURATION)
                        check(duration in 1..60_000_000L)
                    }
                    mime.startsWith("audio/")-> {
                        check(mime=="audio/mp4a-latm"&&++audio==1)
                        check(format.containsKey(MediaFormat.KEY_DURATION)&&format.getLong(MediaFormat.KEY_DURATION) in 1..60_000_000L)
                    }
                    else->error("Unsupported media track")
                }
            }
            check(videos==1)
            // Validate actual container metadata, not filename extension.
            val metadata=MediaMetadataRetriever()
            try {
                metadata.setDataSource(file.absolutePath)
                val mime=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
                check(mime in setOf("video/mp4","application/mp4"))
                val total=metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                check(total != null && total in 1..60_000L)
                duration=maxOf(duration,total*1000L)
            }finally{metadata.release()}
            return ((duration+999_999L)/1_000_000L).toInt().coerceIn(1,60)
        }finally{extractor.release()}
    }
    private fun thumbnail(file:File):File {
        val retriever=MediaMetadataRetriever()
        val bytes:ByteArray
        try {
            retriever.setDataSource(file.absolutePath)
            val source=retriever.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?:error("No video thumbnail")
            try {
                val scale=minOf(1.0,640.0/maxOf(source.width,source.height))
                val rendered=if(scale<1.0)Bitmap.createScaledBitmap(source,maxOf(1,(source.width*scale).toInt()),maxOf(1,(source.height*scale).toInt()),true)else source
                try {bytes=ByteArrayOutputStream().use{out->check(rendered.compress(Bitmap.CompressFormat.JPEG,80,out));out.toByteArray()}}
                finally{if(rendered!==source)rendered.recycle()}
            }finally{source.recycle()}
        }finally{retriever.release()}
        check(bytes.size in 1..1_048_576)
        val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
        val root=File(app.filesDir.canonicalFile,PaymentOwnedMediaFile.DIRECTORY)
        check(root.isDirectory&&root.absoluteFile==root.canonicalFile)
        val result=File(root,"$hash.jpg")
        check(result.absoluteFile==result.canonicalFile&&result.parentFile==root)
        if(result.exists())return PaymentOwnedMediaFile.resolve(app.filesDir,result.absolutePath)?:error("Existing thumbnail invalid")
        val entries=root.listFiles()?:error("Media cache unreadable")
        check(entries.size<4096)
        var total=0L
        for(entry in entries){
            check(entry.isFile&&entry.absoluteFile==entry.canonicalFile)
            total=Math.addExact(total,entry.length())
        }
        check(total<=128L*1024*1024-bytes.size)
        check(result.createNewFile())
        result.outputStream().use{it.write(bytes);it.flush()}
        return PaymentOwnedMediaFile.resolve(app.filesDir,result.absolutePath)?:error("Thumbnail verification failed")
    }
    private fun failure(stage:String,error:Throwable){if(warned.add(stage))runCatching{
        report("payment_video.$stage",IllegalStateException(error.javaClass.simpleName))
    }}
}
