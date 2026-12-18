package com.luckycry.blackearstud.xposed

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader

/** API33 material. The only optional image input is the exact pager's transient navigation-strip crop. */
@TargetApi(33)
internal class LiquidGlassMaterial33 : LiquidGlassMaterial {
    private val light=RuntimeShader(LIGHT)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=light}
    private val imagePaint=Paint(Paint.ANTI_ALIAS_FLAG)
    private var image:RuntimeShader?=null
    private var frame:Bitmap?=null
    private var frameWidth=0f
    private var frameHeight=0f

    override fun setBackdrop(bitmap:Bitmap?,width:Float,height:Float){
        if(bitmap==null||bitmap.isRecycled||!width.isFinite()||!height.isFinite()||width<=0f||height<=0f){
            imagePaint.shader=null;image=null;frame=null;frameWidth=0f;frameHeight=0f;return
        }
        // Replace only the image input during a transition; avoid recompiling AGSL for every sample.
        val warp=image?:RuntimeShader(REFRACTION)
        val input=BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        input.setLocalMatrix(Matrix().apply{setScale(width/bitmap.width,height/bitmap.height)})
        warp.setInputShader("backdrop",input)
        warp.setFloatUniform("stripSize",width,height)
        imagePaint.shader=warp;image=warp;frame=bitmap;frameWidth=width;frameHeight=height
    }
    override fun draw(canvas:Canvas,path:Path,rect:RectF,bend:Float,night:Boolean){
        if(!canvas.isHardwareAccelerated||rect.width()<=0||rect.height()<=0)return
        val warp=image
        if(warp!=null&&frame?.isRecycled==false&&frameWidth>0&&frameHeight>0){
            uniforms(warp,rect,bend,night)
            canvas.drawPath(path,imagePaint)
        }
        uniforms(light,rect,bend,night)
        canvas.drawPath(path,paint)
    }
    private fun uniforms(shader:RuntimeShader,rect:RectF,bend:Float,night:Boolean){
        shader.setFloatUniform("origin",rect.left,rect.top)
        shader.setFloatUniform("size",rect.width(),rect.height())
        shader.setFloatUniform("bend",bend.coerceIn(-1f,1f))
        shader.setFloatUniform("night",if(night)1f else 0f)
    }
    companion object {
        private const val LIGHT="""
            uniform float2 origin; uniform float2 size;
            uniform float bend; uniform float night;
            half4 main(float2 frag) {
                float2 uv=(frag-origin)/max(size,float2(1.0));
                float2 q=(uv-0.5)*2.0;
                float dome=sqrt(max(0.0,1.0-min(1.0,dot(q,q)*0.48)));
                float2 refracted=uv+q*(0.11+0.09*abs(bend))*dome;
                refracted.x+=bend*0.07*(1.0-q.y*q.y);
                float edge=pow(clamp(length(q)*0.70,0.0,1.0),5.0);
                float distance=(refracted.y-0.20+0.05*sin(refracted.x*6.28))*11.0;
                float streak=exp(-distance*distance);
                half3 color=mix(half3(0.90,0.94,1.0),half3(0.32,0.38,0.47),half(night));
                half alpha=half(clamp(0.06+0.18*edge+0.18*streak,0.0,0.42));
                return half4(color*alpha,alpha);
            }
        """
        private const val REFRACTION="""
            uniform shader backdrop;
            uniform float2 stripSize; uniform float2 origin; uniform float2 size;
            uniform float bend; uniform float night;
            half4 main(float2 frag) {
                float2 center=origin+size*0.5;
                float2 q=(frag-center)/max(size*0.5,float2(1.0));
                float dome=sqrt(max(0.0,1.0-clamp(dot(q,q)*0.48,0.0,1.0)));
                // Convex magnification and mild direction-dependent refraction, strictly inside source strip.
                float2 sampleAt=center+(frag-center)*(1.0-0.13*dome);
                sampleAt.x+=bend*size.x*0.035*dome;
                sampleAt=clamp(sampleAt,float2(0.0),max(float2(0.0),stripSize-float2(0.5)));
                half4 base=backdrop.eval(sampleAt);
                half3 tint=mix(half3(0.96,0.98,1.0),half3(0.22,0.25,0.30),half(night));
                return half4(mix(base.rgb,tint*base.a,half(0.14)),base.a);
            }
        """
    }
}
