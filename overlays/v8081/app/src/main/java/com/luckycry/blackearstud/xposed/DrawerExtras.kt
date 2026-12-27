package com.luckycry.blackearstud.xposed

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal object DrawerExtras {
    private val poems = listOf(
        "行到水穷处，坐看云起时。" to "王维《终南别业》",
        "且将新火试新茶，诗酒趁年华。" to "苏轼《望江南》",
        "海上生明月，天涯共此时。" to "张九龄《望月怀远》",
        "春水碧于天，画船听雨眠。" to "韦庄《菩萨蛮》",
        "山光悦鸟性，潭影空人心。" to "常建《题破山寺后禅院》"
    )
    fun localQuote(last:String) = poems.filterNot { it.first==last }.random()
    fun quote(prefs:SharedPreferences): Pair<String,String> {
        val value = prefs.getString("quote",null)
        if (prefs.getBoolean("onlineQuote",false) && !value.isNullOrBlank()) return value to prefs.getString("from",null).orEmpty()
        return localQuote("")
    }
    fun onlineQuote(prefs:SharedPreferences):Pair<String,String> {
        val connection = URL("https://v1.hitokoto.cn/?encode=json&max_length=80").openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout=4500; connection.readTimeout=5000; connection.instanceFollowRedirects=false
            check(connection.responseCode==200)
            val bytes=ByteArray(16384)
            var offset=0
            connection.inputStream.use { input ->
                while (offset<bytes.size) {
                    val n=input.read(bytes,offset,bytes.size-offset)
                    if(n<0) break
                    offset+=n
                }
            }
            require(offset in 1 until bytes.size)
            val root=JSONObject(String(bytes,0,offset,Charsets.UTF_8))
            val line=root.getString("hitokoto").trim(); require(line.length in 1..160)
            val source=listOf("from_who","from").mapNotNull { k -> root.optString(k).takeIf { !it.isBlank() && it!="null" } }.joinToString(" · ").take(64)
            if (prefs.getBoolean("onlineQuote",false)) prefs.edit().putString("quote",line).putString("from",source).putLong("quoteAt",System.currentTimeMillis()).apply()
            return line to source
        } finally { connection.disconnect() }
    }
    private fun imageFile(context:Context) = AtomicFile(File(context.noBackupFilesDir,"blackear.drawer.cover.png"))
    @Synchronized fun clearImage(context:Context) = imageFile(context).delete()
    @Synchronized fun readImage(context:Context) = imageFile(context).openRead().use { BitmapFactory.decodeStream(it) }
    @Synchronized fun importImage(context:Context,uri:Uri):Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds=true }
        val input = context.contentResolver
        input.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
        val w=opts.outWidth; val h=opts.outHeight
        require(w>0 && h>0 && w.toLong()*h<=50_000_000 && maxOf(w,h)<=minOf(w,h)*100)
        opts.inJustDecodeBounds=false; opts.inSampleSize=1
        while (maxOf(w,h)/opts.inSampleSize>1920) opts.inSampleSize*=2
        val bmp = checkNotNull(input.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) })
        val file=imageFile(context)
        val out=file.startWrite()
        try { check(bmp.compress(Bitmap.CompressFormat.PNG,100,out)); file.finishWrite(out) }
        catch(e:Exception) { file.failWrite(out); throw e }
        return bmp
    }
}
