package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.SystemClock
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import com.luckycry.blackearstud.core.LiquidBackdropRegion
import java.lang.ref.WeakReference

/** Main-thread-only, bounded replay of the verified PAGE sibling; never decor/window/tab drawing. */
internal class LiquidBackdropSampler(activity:Activity,bar:View,panel:View) {
    private val owner=WeakReference(activity)
    private val barRef=WeakReference(bar)
    private val panelRef=WeakReference(panel)
    private var front:Bitmap?=null
    private var spare:Bitmap?=null
    private var lastCapture=Long.MIN_VALUE
    private var replaying=false
    private var failed=false
    private var generation=0L
    private val handler=Handler(Looper.getMainLooper())
    private var expiry:Runnable?=null
    val isReplaying get()=replaying

    fun clear(lens:LiquidGlassBottomBarDrawable?) {
        generation++
        expiry?.let(handler::removeCallbacks);expiry=null
        lens?.setBackdrop(null)
        // Do not recycle a Bitmap still referenced by a hardware display list. Erase then release references.
        for(bitmap in listOfNotNull(front,spare))runCatching{if(!bitmap.isRecycled)bitmap.eraseColor(Color.TRANSPARENT)}
        front=null;spare=null
    }
    fun capture(pager:View,lens:LiquidGlassBottomBarDrawable) {
        if(replaying||failed)return
        val activity=owner.get()?:return clear(lens)
        val bar=barRef.get()?:return clear(lens)
        val panel=panelRef.get()?:return clear(lens)
        val window=activity.window
        val now=SystemClock.uptimeMillis()
        if(Build.VERSION.SDK_INT<33||!lens.canUseBackdrop||!lens.wantsBackdrop||activity.isFinishing||activity.isDestroyed||
            !activity.hasWindowFocus()||window==null||window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0||
            !panel.isAttachedToWindow||!pager.isAttachedToWindow||!panel.isShown||!pager.isShown||
            panel.windowToken!==pager.windowToken||panel.parent!==bar||pager.parent!==bar.parent||
            pager.id!=0x7f0a4faf||pager.javaClass.name!="com.tencent.mm.ui.base.CustomViewPager"||
            panel.background!==lens||!axisAligned(panel)||!axisAligned(pager))return clear(lens)
        // Revalidate the subtree before throttle: a newly attached protected/browser surface must clear the old frame.
        if(!safeTree(pager))return clear(lens)
        if(lastCapture!=Long.MIN_VALUE&&now-lastCapture<100)return
        val p=IntArray(2);val q=IntArray(2);val d=IntArray(2)
        panel.getLocationInWindow(p);pager.getLocationInWindow(q)
        val decor=window.decorView;decor.getLocationInWindow(d)
        val visible=Rect();if(!pager.getLocalVisibleRect(visible))return clear(lens)
        val strip=LiquidBackdropRegion.Box(p[0],p[1],p[0]+panel.width,p[1]+panel.height)
        val page=LiquidBackdropRegion.Box(q[0],q[1],q[0]+pager.width,q[1]+pager.height)
        val vis=LiquidBackdropRegion.Box(q[0]+visible.left-pager.scrollX,q[1]+visible.top-pager.scrollY,q[0]+visible.right-pager.scrollX,q[1]+visible.bottom-pager.scrollY)
        val plan=LiquidBackdropRegion.plan(strip,page,vis,
            LiquidBackdropRegion.Box(d[0],d[1],d[0]+decor.width,d[1]+decor.height))?:return clear(lens)
        lastCapture=now
        val epoch=generation
        var target=spare
        try {
            if(target==null||target.isRecycled||target.width!=plan.width||target.height!=plan.height){
                target?.let{if(!it.isRecycled)it.eraseColor(Color.TRANSPARENT)}
                target=Bitmap.createBitmap(plan.width,plan.height,Bitmap.Config.ARGB_8888)
            }
            target.eraseColor(Color.TRANSPARENT)
            val canvas=Canvas(target)
            canvas.scale(plan.width/strip.width.toFloat(),plan.height/strip.height.toFloat())
            canvas.translate(-plan.source.left.toFloat(),-plan.source.top.toFloat())
            canvas.clipRect(plan.source.left,plan.source.top,plan.source.right,plan.source.bottom)
            canvas.translate(-pager.scrollX.toFloat(),-pager.scrollY.toFloat())
            replaying=true
            // Draw only the exact pager sibling into the clipped, tiny output. The bar is never hidden or replayed.
            pager.draw(canvas)
            // Reject empty/partial source rather than replacing it with unrelated page pixels.
            if(epoch!=generation||!lens.wantsBackdrop||!lens.canUseBackdrop||
                !activity.hasWindowFocus()||activity.isFinishing||activity.isDestroyed||
                window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE!=0||
                panel.background!==lens||!panel.isAttachedToWindow||!pager.isAttachedToWindow||
                !safeTree(pager)||!opaqueCoverage(target)){target.eraseColor(Color.TRANSPARENT);return clear(lens)}
            lens.setBackdrop(target)
            spare=front;front=target
            expiry?.let(handler::removeCallbacks)
            val weakLens=WeakReference(lens)
            expiry=Runnable{clear(weakLens.get())}.also{handler.postDelayed(it,400L)}
        }catch(_:Throwable){
            failed=true
            runCatching{target?.eraseColor(Color.TRANSPARENT)}
            clear(lens)
        }finally{replaying=false}
    }
    private fun axisAligned(view:View):Boolean {
        var current:View?=view
        repeat(24){
            val v=current?:return true
            if(!v.matrix.isIdentity||v.alpha!=1f)return false
            current=v.parent as? View
        }
        return false
    }
    private fun safeTree(root:View):Boolean {
        val queue=java.util.ArrayDeque<View>();queue.add(root);var visited=0
        while(queue.isNotEmpty()){
            val view=queue.removeFirst();if(++visited>1024)return false
            if(view is SurfaceView||view is TextureView||view is WebView||view.id==0x7f0a3dd1)return false
            if(view is ViewGroup){if(view.childCount>1024||visited+queue.size+view.childCount>1024)return false;for(i in 0 until view.childCount)queue.add(view.getChildAt(i))}
        }
        return true
    }
    private fun opaqueCoverage(bitmap:Bitmap):Boolean {
        for(y in 0..4)for(x in 0..8){
            val pixel=bitmap.getPixel(x*(bitmap.width-1)/8,y*(bitmap.height-1)/4)
            if(Color.alpha(pixel)<240)return false
        }
        return true
    }
}
