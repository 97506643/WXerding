package com.luckycry.blackearstud.xposed

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import com.luckycry.blackearstud.core.LiquidLensMotion
import com.luckycry.blackearstud.core.LiquidLensContour
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** iOS-inspired glass capsule and animated selected lens behind the native tab children. */
internal class LiquidGlassBottomBarDrawable : Drawable() {
    private val trackPaint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackEdge=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
    private val trackSheen=Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackShadowFar=Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackShadowNear=Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensShadow=Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensBody=Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensEdge=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
    private val lensGloss=Paint(Paint.ANTI_ALIAS_FLAG)
    private val specularStreak=Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensRim=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE}
    private val trackRect=RectF();private val trackShadowRect=RectF();private val lensRect=RectF();private val glossRect=RectF()
    private val lensPath=Path();private val offsetPath=Path()
    private var barWidth=0f;private var barHeight=0f;private var density=1f;private var night=false
    private var lefts=FloatArray(4);private var rights=FloatArray(4)
    private var selected=-1;private var pose=LiquidLensMotion.Pose(0f,1f);private var bend=0f
    private var animator:ValueAnimator?=null;private var initialized=false
    private var currentAlpha=255;private var currentFilter:ColorFilter?=null
    private var iosStyle=true
    private var material:LiquidGlassMaterial?=LiquidGlassMaterials.create()
    private var followingPage=false
    var onMotionFinished:(()->Unit)?=null
    val canUseBackdrop get()=material!=null
    val wantsBackdrop get()=initialized&&(animator!=null||followingPage)
    fun setBackdrop(bitmap:Bitmap?){
        runCatching { material?.setBackdrop(bitmap,barWidth,barHeight) }.onFailure{material=null}
        invalidateSelf()
    }
    /** iOS style (true) vs Miuix style (false) liquid-glass palette. */
    fun setIosStyle(ios:Boolean){
        if(iosStyle==ios)return
        iosStyle=ios;updatePalette()
    }
    fun followPage(position:Int,offset:Float){
        if(!initialized||position !in 0..3||!offset.isFinite()||offset !in 0f..1f||position==3&&offset>0f)return
        cancelMotion()
        val next=(position+1).coerceAtMost(3)
        val a=target(position);val b=target(next)
        // Native scroll progress is linear in page space, so the bubble tracks the page rather than lagging it.
        val stretch=kotlin.math.sin(Math.PI*offset).toFloat()*kotlin.math.min(a.width*.12f,kotlin.math.abs(b.center-a.center)*.12f)
        val w=(a.width+(b.width-a.width)*offset+stretch).coerceAtMost(barWidth)
        val c=a.center+(b.center-a.center)*offset
        pose=LiquidLensMotion.safe(LiquidLensMotion.Pose(c-w*.5f,c+w*.5f),barWidth)
        bend=kotlin.math.sin(Math.PI*offset).toFloat()*.55f
        followingPage=offset>0f
        if(!followingPage){selected=position;onMotionFinished?.invoke()}
        invalidateSelf()
    }

    fun configure(width:Int,height:Int,density:Float,isNight:Boolean,slotLeft:FloatArray,slotRight:FloatArray,index:Int){
        if(width<=0||height<=0||!density.isFinite()||density<=0f||index !in 0..3||slotLeft.size!=4||slotRight.size!=4)return
        if(slotLeft.indices.any{!slotLeft[it].isFinite()||!slotRight[it].isFinite()||slotRight[it]<=slotLeft[it]})return
        val dimensionsChanged=barWidth!=width.toFloat()||barHeight!=height.toFloat()||this.density!=density
        val paletteChanged=night!=isNight
        val slotsChanged=!lefts.contentEquals(slotLeft)||!rights.contentEquals(slotRight)
        val first=!initialized
        barWidth=width.toFloat();barHeight=height.toFloat();this.density=density;night=isNight
        lefts=slotLeft.copyOf();rights=slotRight.copyOf()
        if(first||dimensionsChanged||slotsChanged){
            cancelMotion();setBackdrop(null);onMotionFinished?.invoke()
            pose=target(index);selected=index;initialized=true
        }else if(followingPage){selected=index}else if(index!=selected){animateTo(index)}else if(animator==null){pose=LiquidLensMotion.safe(pose,barWidth)}
        if(paletteChanged||dimensionsChanged||first)updatePalette()
        invalidateSelf()
    }

    private fun target(index:Int)=LiquidLensMotion.safe(LiquidLensMotion.Pose(lefts[index],rights[index]),barWidth)
    private fun animateTo(index:Int){
        val from=LiquidLensMotion.safe(pose,barWidth);val to=target(index)
        selected=index;cancelMotion()
        ValueAnimator.ofFloat(0f,1f).also{anim->
            animator=anim;anim.duration=390L;anim.interpolator=LinearInterpolator()
            anim.addUpdateListener{value->
                if(animator!==anim)return@addUpdateListener
                val f=(value.animatedValue as Float).coerceIn(0f,1f)
                val state=LiquidLensMotion.sample(from,to,f,barWidth)
                pose=state.pose;bend=state.bend;invalidateSelf()
            }
            anim.addListener(object:android.animation.AnimatorListenerAdapter(){
                override fun onAnimationEnd(animation:android.animation.Animator){if(animator===anim){pose=to;bend=0f;animator=null;onMotionFinished?.invoke();invalidateSelf()}}
                override fun onAnimationCancel(animation:android.animation.Animator){if(animator===anim)animator=null}
            })
            anim.start()
        }
    }
    private fun cancelMotion(){
        val old=animator;animator=null
        old?.removeAllUpdateListeners();old?.removeAllListeners();old?.cancel();bend=0f;followingPage=false
    }
    fun stop(){cancelMotion();if(initialized)pose=target(selected);setBackdrop(null);onMotionFinished?.invoke();invalidateSelf()}
    override fun setVisible(visible:Boolean,restart:Boolean):Boolean {
        if(!visible)stop()
        return super.setVisible(visible,restart)
    }
    private fun dp(x:Float)=x*density

    private fun updatePalette(){
        val h=barHeight.coerceAtLeast(1f)
        if(iosStyle)trackPaint.shader=LinearGradient(0f,0f,0f,h,
            if(night)intArrayOf(0xBD393C43.toInt(),0xA922242A.toInt(),0xC7353840.toInt())
            else intArrayOf(0xBFFFFFFF.toInt(),0xA9EEF2F7.toInt(),0xC5FAFBFF.toInt()),null,Shader.TileMode.CLAMP)
        else trackPaint.shader=LinearGradient(0f,0f,0f,h,
            if(night)intArrayOf(0xE6353840.toInt(),0xE62A2D33.toInt())
            else intArrayOf(0xEDF5F6F8.toInt(),0xEDE3E6EB.toInt()),null,Shader.TileMode.CLAMP)
        trackSheen.shader=LinearGradient(0f,0f,0f,h,
            if(night)intArrayOf(0x55FFFFFF,0x14FFFFFF,0x00FFFFFF)
            else intArrayOf(0x8CFFFFFF.toInt(),0x22FFFFFF,0x00FFFFFF),null,Shader.TileMode.CLAMP)
        trackShadowFar.color=if(night)0x36000000 else 0x14788A9E
        trackShadowNear.color=if(night)0x26000000 else 0x1C788A9E
        lensShadow.shader=LinearGradient(0f,0f,0f,h,
            if(night)intArrayOf(0x08FFFFFF,0x166D798B,0x36161B24)
            else intArrayOf(0x26FFFFFF,0x188A97AB,0x34788A9E),null,Shader.TileMode.CLAMP)
        if(iosStyle)lensBody.shader=LinearGradient(0f,0f,0f,h,
            if(night)intArrayOf(0xF2959DA9.toInt(),0xDC545C68.toInt(),0xEA2D323A.toInt())
            else intArrayOf(0xF2FFFFFF.toInt(),0xE7FFFFFF.toInt(),0xDCE4ECF8.toInt()),null,Shader.TileMode.CLAMP)
        else lensBody.shader=LinearGradient(0f,0f,0f,h,
            if(night)intArrayOf(0xFF4A4F58.toInt(),0xFF34383F.toInt())
            else intArrayOf(0xFFFFFFFF.toInt(),0xFFE9ECF1.toInt()),null,Shader.TileMode.CLAMP)
        lensGloss.shader=LinearGradient(0f,0f,0f,h,
            if(night)intArrayOf(0x60FFFFFF,0x30FFFFFF,0x00FFFFFF)
            else intArrayOf(0x70FFFFFF,0x28FFFFFF,0x00FFFFFF),null,Shader.TileMode.CLAMP)
        trackEdge.color=if(night)0x96FFFFFF.toInt() else 0xE8FFFFFF.toInt();trackEdge.strokeWidth=dp(1f)
        lensEdge.color=if(night)0xF0FFFFFF.toInt() else Color.WHITE;lensEdge.strokeWidth=dp(1.25f)
        lensRim.color=if(night)0xB0FFFFFF.toInt() else 0x70FFFFFF;lensRim.strokeWidth=dp(1f)
        setAlpha(currentAlpha);setColorFilter(currentFilter)
    }

    private fun makeLensPath(out:Path,rect:RectF,amount:Float){
        val pieces=LiquidLensContour.segments(rect.left,rect.top,rect.right,rect.bottom,amount)
        out.reset();out.moveTo(pieces[0].from.x,pieces[0].from.y)
        for(c in pieces)out.cubicTo(c.c1.x,c.c1.y,c.c2.x,c.c2.y,c.to.x,c.to.y)
        out.close()
    }

    override fun draw(canvas:Canvas){
        if(!initialized||barWidth<=0f||barHeight<=0f)return
        val b=bounds;val save=canvas.save();canvas.clipRect(b)
        canvas.translate(b.left.toFloat(),b.top.toFloat())
        val unit=dp(1f);trackRect.set(unit,unit,barWidth-unit,barHeight-unit)
        val trackRadius=trackRect.height()*.5f
        trackShadowRect.set(trackRect)
        trackShadowRect.inset(-dp(.75f),-dp(.5f));trackShadowRect.offset(0f,dp(.75f))
        canvas.drawRoundRect(trackShadowRect,trackRadius+dp(1f),trackRadius+dp(1f),trackShadowFar)
        trackShadowRect.offset(0f,-dp(.5f))
        canvas.drawRoundRect(trackShadowRect,trackRadius+dp(.75f),trackRadius+dp(.75f),trackShadowNear)
        canvas.drawRoundRect(trackRect,trackRadius,trackRadius,trackPaint)
        canvas.drawRoundRect(trackRect,trackRadius,trackRadius,trackEdge)
        val strip=RectF(trackRect.left+unit*2,trackRect.top+unit*2,trackRect.right-unit*2,trackRect.top+trackRect.height()*.55f)
        canvas.drawRoundRect(strip,trackRadius,trackRadius,trackSheen)

        val safe=LiquidLensMotion.safe(pose,barWidth);val inset=dp(4f)
        if(safe.width<=inset*2||barHeight<=inset*2){canvas.restoreToCount(save);return}
        lensRect.set(safe.left+inset,inset,safe.right-inset,barHeight-inset)
        makeLensPath(lensPath,lensRect,bend)
        offsetPath.set(lensPath);offsetPath.offset(0f,dp(2f));canvas.drawPath(offsetPath,lensShadow)
        canvas.drawPath(lensPath,lensBody)
        if(canvas.isHardwareAccelerated&&currentAlpha==255&&currentFilter==null)try {
            material?.draw(canvas,lensPath,lensRect,bend,night)
        }catch(_:Throwable){material=null} // This process falls back permanently on unsupported GPU/shader.
        canvas.drawPath(lensPath,lensEdge)
        val clip=canvas.save();canvas.clipPath(lensPath)
        val glossWidth=lensRect.width()*.76f;val glossLeft=lensRect.centerX()-glossWidth*.5f
        glossRect.set(glossLeft,lensRect.top+unit*2,glossLeft+glossWidth,lensRect.top+lensRect.height()*.67f)
        canvas.drawOval(glossRect,lensGloss)
        val streakWidth=glossWidth*.62f;val streakLeft=lensRect.centerX()-streakWidth*.5f
        val streakHeight=(lensRect.height()*.13f).coerceAtLeast(unit*2)
        specularStreak.shader=LinearGradient(streakLeft,lensRect.top+unit*3,streakLeft+streakWidth,lensRect.top+unit*3,
            intArrayOf(Color.TRANSPARENT,if(night)0xDFFFFFFF.toInt() else Color.WHITE,Color.TRANSPARENT),floatArrayOf(0f,.5f,1f),Shader.TileMode.CLAMP)
        val streak=RectF(streakLeft,lensRect.top+unit*3,streakLeft+streakWidth,lensRect.top+unit*3+streakHeight)
        canvas.drawRoundRect(streak,streakHeight*.5f,streakHeight*.5f,specularStreak)
        val inner=RectF(lensRect.left+unit*2,lensRect.top+unit*2,lensRect.right-unit*2,lensRect.bottom-unit*2)
        canvas.drawRoundRect(inner,max(0f,lensRect.height()*.5f-unit*2),max(0f,lensRect.height()*.5f-unit*2),lensRim)
        canvas.restoreToCount(clip);canvas.restoreToCount(save)
    }
    override fun setAlpha(alpha:Int){currentAlpha=alpha.coerceIn(0,255);listOf(trackPaint,trackEdge,trackSheen,lensShadow,lensBody,lensEdge,lensGloss,specularStreak,lensRim).forEach{it.alpha=alpha.coerceIn(0,255)};invalidateSelf()}
    override fun setColorFilter(colorFilter:ColorFilter?){currentFilter=colorFilter;listOf(trackPaint,trackEdge,trackSheen,lensShadow,lensBody,lensEdge,lensGloss,specularStreak,lensRim).forEach{it.colorFilter=colorFilter};invalidateSelf()}
    @Deprecated("Deprecated by Android Drawable API") override fun getOpacity():Int=PixelFormat.TRANSLUCENT
}
