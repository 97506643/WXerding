package com.luckycry.blackearstud.xposed

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.os.Build

/** Optional in-memory navigation-strip input. No window capture, persistence or network API here. */
internal interface LiquidGlassMaterial {
    fun setBackdrop(bitmap:Bitmap?,width:Float,height:Float)
    fun draw(canvas:Canvas,path:Path,rect:RectF,bend:Float,night:Boolean)
}

internal object LiquidGlassMaterials {
    fun create():LiquidGlassMaterial? {
        if(Build.VERSION.SDK_INT<33)return null
        return runCatching {
            Class.forName("com.luckycry.blackearstud.xposed.LiquidGlassMaterial33",true,
                LiquidGlassMaterials::class.java.classLoader).getDeclaredConstructor().newInstance() as LiquidGlassMaterial
        }.getOrNull()
    }
}
