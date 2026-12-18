package com.luckycry.blackearstud.xposed

import com.luckycry.blackearstud.config.ChatQuickActionOptions

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.GridView
import android.widget.ListAdapter
import android.widget.TextView
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * Fixed 8.0.81 attachment model bridge. Never expands the plus panel or switches its page.
 * One native-adapter row is materialized offscreen, then the original item listener runs once.
 * This keeps the WHOLE native branch (including album/camera/VoIP preflight), not just u/h4 calls.
 * true means the original listener returned, NOT that an operation succeeded. Exceptions are unknown
 * results and propagate; no fallback click, second action or automatic retry is permitted.
 */
internal class ChatQuickActions80(private val loader:ClassLoader) {
    private data class Action(val semantic:Int,val key:String,val labels:List<Int>)
    private data class Page(val panel:View,val flipper:ViewGroup,val grid:GridView,
        val adapter:ListAdapter,val mapper:Any,val listener:AdapterView.OnItemClickListener,
        val index:Int,val capacity:Int,val nativeCount:Int,val boundary:Int)
    private data class Target(val page:Page,val position:Int,val id:Long)
    private var activating=false

    fun activate(footer:View,semantic:Int,stillCurrent:()->Boolean={true}):Boolean {
        if(Looper.myLooper()!==Looper.getMainLooper()||activating)return false
        val kind=currentKind(footer)?:return false
        if(!ChatQuickActionOptions.allowed(kind,semantic))return false
        activating=true
        try {
            if(!stillCurrent()||!footerReady(footer))return false
            val panel=runCatching{field(footer,"h") as? View}.getOrNull()?:return false
            if(!exact(panel,"AppPanel")||!ownerReady(footer,panel))return false
            // Native menu models may be GONE/unattached; only the user's actual composer must be live.
            // Do not make the model visible, add its rows to a window, or call the plus listener.
            val pages=runCatching{field(panel,"q") as? List<*>}.getOrNull()?:return false
            if(pages.isEmpty()&&!prepare(footer,panel,stillCurrent))return false
            // Ordinary WeChat often merges voice4 into the native video/voice chooser under2.
            // Select that existing entry only when the pinned native flags AND config prove it
            // is the chooser path. Never try2 as a fallback after rendering/dispatching4.
            val resolved=preflight{resolveSemantic(panel,semantic,kind)}?:return false
            val definition=ChatQuickActionOptions.action(resolved)?:return false
            val key=definition.holderKey?:return false
            if(definition.labelResources.isEmpty())return false
            val action=Action(resolved,key,definition.labelResources)
            val target=preflight{locate(panel,action)}?:return false
            if(!stillCurrent()||!footerReady(footer)||field(footer,"h")!==panel||!ownerReady(footer,panel))return false
            // getView is the real native adapter, not a fake holder/custom click target. Exceptions can
            // have native binding/reporting effects and must not be silently retried as preflight.
            val child=target.page.adapter.getView(target.position,null,target.page.grid)?:return false
            if(!nativeRow(child,action))return false
            val fresh=preflight{locate(panel,action)}?:return false
            val finalKind=currentKind(footer)?:return false
            if(!ChatQuickActionOptions.allowed(finalKind,semantic)||preflight{resolveSemantic(panel,semantic,finalKind)}!=resolved||
                !sameTarget(target,fresh)||!stillCurrent()||!footerReady(footer)||field(footer,"h")!==panel||!ownerReady(footer,panel))return false
            // Original AppGrid$1 receives its own adapter-generated row and valid native page-local
            // index/id. Calling the full listener retains all its native special-context/permission/
            // shared-location/conflict paths even while the attachment panel stays closed.
            fresh.page.listener.onItemClick(fresh.page.grid,child,fresh.position,fresh.id)
            return true
        } finally { activating=false }
    }

    /** Read-only routing; false native voice capability is never overwritten or synthesized. */
    private fun resolveSemantic(panel:View,requested:Int,kind:ChatQuickActionOptions.Kind):Int? {
        val enabled=field(panel,"i") as? BooleanArray?:return null
        if(requested!=4||enabled.getOrNull(4)==true)return requested
        if(kind!=ChatQuickActionOptions.Kind.PERSONAL||enabled.getOrNull(4)!=false||enabled.getOrNull(2)!=true)return null
        val capability=field(panel,"C")?:return null
        if(!exact(capability,"b0"))return null
        fun flag(name:String):Boolean? {
            val value=field(capability,name)?:return null
            if(!exact(value,"a0"))return null
            return field(value,"a") as? Boolean
        }
        // l=true means voice itself is allowed. m=false is the merge/display-mode bit set by
        // AppPanel.D (native zero.a().i()!=2), not a missing RECORD_AUDIO permission.
        if(flag("l")!=true||flag("m")!=false||flag("f")!=true||flag("g")!=true)return null
        if(!nativeMergedCallMenu())return null
        return 2
    }

    private fun nativeMergedCallMenu():Boolean {
        val zeroType=loader.loadClass("com.tencent.mm.plugin.zero.a")
        val apiType=loader.loadClass("lf5.e")
        val registry=loader.loadClass("jr0.i1")
        val zero=registry.getDeclaredMethod("v",Class::class.java).apply{isAccessible=true}.invoke(null,apiType)?:return false
        if(!zeroType.isInstance(zero))return false
        val mode=zeroType.getDeclaredMethod("a").apply{isAccessible=true}.invoke(zero)?:return false
        val config=zeroType.getDeclaredMethod("b").apply{isAccessible=true}.invoke(zero)?:return false
        if(!loader.loadClass("zp.e").isInstance(mode)||!loader.loadClass("zp.j").isInstance(config))return false
        val modeValue=loader.loadClass("zp.e").getDeclaredMethod("i").apply{isAccessible=true}.invoke(mode) as? Int?:return false
        val voiceMenu=loader.loadClass("zp.j").getDeclaredMethod("c",String::class.java,Int::class.javaPrimitiveType)
            .apply{isAccessible=true}.invoke(config,"EnableVoiceVoipFromPlugin",1) as? Int?:return false
        return modeValue!=2&&voiceMenu==1
    }

    private fun currentKind(footer:View):ChatQuickActionOptions.Kind? = preflight {
        if(!exact(footer,"ChatFooter"))return@preflight null
        val talker=(field(footer,"d") as? String)?.takeIf{it.isNotBlank()&&it.length<=512}?:return@preflight null
        if(talker.endsWith("@chatroom")) ChatQuickActionOptions.Kind.GROUP else ChatQuickActionOptions.Kind.PERSONAL
    }

    private fun ownerReady(footer:View,panel:View):Boolean=preflight{
        val talker=field(footer,"d") as? String?:return@preflight false
        val delegate=field(panel,"o")?:return@preflight false
        val type=loader.loadClass(PREFIX+"x5")
        if(!type.isInstance(delegate)||talker.isBlank()||talker.length>512)return@preflight false
        if(type.getDeclaredMethod("c").apply{isAccessible=true}.invoke(delegate)!=talker)return@preflight false
        val currentContext=type.getDeclaredMethod("a").apply{isAccessible=true}.invoke(delegate)
        if(!loader.loadClass("sp5.d").isInstance(currentContext))return@preflight false
        val listener=field(panel,"m")?:return@preflight false
        if(listener.javaClass!==loader.loadClass("com.tencent.mm.ui.chatting.s4"))return@preflight false
        val chatting=field(listener,"b")?:return@preflight false
        if(chatting.javaClass!==loader.loadClass("com.tencent.mm.ui.chatting.h4"))return@preflight false
        field(chatting,"j")===currentContext
    }==true

    private fun prepare(footer:View,panel:View,stillCurrent:()->Boolean):Boolean {
        val flipper=preflight{field(panel,"r") as? ViewGroup}?:return false
        if(flipper.javaClass!==loader.loadClass("com.tencent.mm.ui.base.MMFlipper"))return false
        val screenMethod=flipper.javaClass.getDeclaredMethod("getCurScreen").apply{isAccessible=true}
        val screen=screenMethod.invoke(flipper) as? Int?:return false
        val ready=preflight{
            !panel.isShown&&intField(panel,"B")==-1&&intField(panel,"D")==0&&intField(panel,"A")==screen&&
                field(panel,"C")!=null&&field(panel,"o")!=null&&field(panel,"m")!=null&&field(panel,"s")!=null
        }==true
        if(!ready||!stillCurrent()||!footerReady(footer)||!ownerReady(footer,panel))return false
        val width=intField(panel,"t")?:return false
        val height=intField(panel,"u")?:return false
        if(width>0&&height>0){
            if(width !in 1..4096||height !in 1..2048)return false
            // An already measured native model can initialize once without displaying it.
            val init=panel.javaClass.getDeclaredMethod("r",panel.javaClass).apply{isAccessible=true}
            invokeNative(init,null,panel)
        }else{
            // In a genuinely cold chat, use the native internal height and native OnMeasureListener.
            // F() is the verified native orientation/height setup, not an attachment-panel show call.
            val measureListener=preflight{field(flipper,"s")}?:return false
            if(!exact(measureListener,"h")||field(measureListener,"a")!==panel)return false
            val arrange=panel.javaClass.getDeclaredMethod("F").apply{isAccessible=true}
            invokeNative(arrange,panel)
            val frame=panel.findViewById<View>(0x7f0a055e)?:return false
            val nativeHeight=frame.layoutParams?.height?:return false
            val nativeWidth=footer.width
            if(nativeWidth !in 1..4096||nativeHeight !in 1..2048||!stillCurrent()||
                field(footer,"h")!==panel||field(panel,"r")!==flipper||field(flipper,"s")!==measureListener||
                field(measureListener,"a")!==panel||intField(panel,"B")!=-1||intField(panel,"D")!=0||
                intField(panel,"A")!=screen||screenMethod.invoke(flipper)!=screen||!ownerReady(footer,panel))return false
            // The original flipper measures, then its original g listener writes t/u and invokes r.
            // No visibility, listener, cached page or raw dimension fields are modified here.
            flipper.measure(View.MeasureSpec.makeMeasureSpec(nativeWidth,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(nativeHeight,View.MeasureSpec.EXACTLY))
        }
        val result=preflight{field(panel,"q") as? List<*>}?:return false
        return result.isNotEmpty()&&result.size<=16&&field(footer,"h")===panel&&
            screenMethod.invoke(flipper)==screen&&stillCurrent()&&footerReady(footer)&&ownerReady(footer,panel)
    }

    private fun locate(panel:View,action:Action):Target? {
        val enabled=field(panel,"i") as? BooleanArray?:return null
        if(action.semantic !in enabled.indices||!enabled[action.semantic])return null
        val capacity=intField(panel,"z")?:return null
        val count=intField(panel,"w")?:return null
        val boundary=intField(panel,"x")?:return null
        if(capacity !in 1..128||count !in 1..128||boundary<count)return null
        val flipper=field(panel,"r") as? ViewGroup?:return null
        if(flipper.javaClass!==loader.loadClass("com.tencent.mm.ui.base.MMFlipper"))return null
        val pages=field(panel,"q") as? List<*>?:return null
        if(pages.isEmpty()||pages.size>16||pages.size!=flipper.childCount)return null
        val mapper=field(panel,"V")?:return null
        if(!exact(mapper,"n")||field(mapper,"a")!==panel)return null
        val map=mapper.javaClass.getDeclaredMethod("a",Int::class.javaPrimitiveType).apply{isAccessible=true}
        var target:Target?=null
        var examined=0
        for(index in pages.indices) {
            val grid=pages[index] as? GridView?:return null
            if(!exact(grid,"AppGrid")||grid.parent!==flipper||flipper.getChildAt(index)!==grid||
                intField(grid,"i")!=index||intField(grid,"g")!=capacity||intField(grid,"m")!=count||
                intField(grid,"f")!=boundary||field(grid,"d")!==mapper)return null
            val adapter=grid.adapter?:return null
            if(adapter!==field(grid,"n")||!exact(adapter,"c")||field(adapter,"i")!==grid||adapter.count !in 0..capacity)return null
            val listener=grid.onItemClickListener?:return null
            if(listener!==field(grid,"r")||!exact(listener,"a")||field(listener,"d")!==grid)return null
            val page=Page(panel,flipper,grid,adapter,mapper,listener,index,capacity,count,boundary)
            for(position in 0 until adapter.count) {
                if(++examined>256)return null
                val global=index.toLong()*capacity+position
                if(global>=count)continue // no service/dynamic entries outside the standard native range
                val mapped=map.invoke(mapper,global.toInt()) as? Int?:return null
                if(mapped!=action.semantic)continue
                if(!adapter.isEnabled(position))return null
                val info=adapter.javaClass.getDeclaredMethod("c",Int::class.javaPrimitiveType).apply{isAccessible=true}.invoke(adapter,position)
                if(info!=null&&loader.loadClass(PREFIX+"y").isInstance(info))return null
                if(target!=null)return null
                target=Target(page,position,adapter.getItemId(position))
            }
        }
        return target
    }
    private fun nativeRow(child:View,action:Action):Boolean=preflight{
        if(child.parent!=null||!child.isEnabled)return@preflight false
        val holder=child.tag?:return@preflight false
        if(!exact(holder,"e")||field(holder,"d")!==child||field(holder,"p")!=action.key)return@preflight false
        val label=field(holder,"e") as? TextView?:return@preflight false
        label===child.findViewById<View>(0x7f0a0543)&&label.isEnabled&&
            action.labels.any { label.text.toString()==label.context.getString(it) }
    }==true
    private fun sameTarget(a:Target,b:Target):Boolean {
        val p=a.page;val q=b.page
        return a.position==b.position&&a.id==b.id&&p.panel===q.panel&&p.flipper===q.flipper&&
            p.grid===q.grid&&p.adapter===q.adapter&&p.mapper===q.mapper&&p.listener===q.listener&&
            p.index==q.index&&p.capacity==q.capacity&&p.nativeCount==q.nativeCount&&p.boundary==q.boundary
    }
    private fun footerReady(footer:View)=exact(footer,"ChatFooter")&&footer.id==0x7f0a4cbb&&
        footer.isAttachedToWindow&&footer.isShown&&footer.isEnabled&&footer.windowVisibility==View.VISIBLE&&
        footer.alpha>0f&&footer.windowToken!=null
    private fun exact(value:Any,name:String)=value.javaClass===loader.loadClass(PREFIX+name)
    private fun field(value:Any,name:String):Any?=value.javaClass.getField(name).apply{isAccessible=true}.get(value)
    private fun intField(value:Any,name:String)=field(value,name) as? Int
    private fun <T>preflight(block:()->T):T?=try{block()}catch(_:Exception){null}
    private fun invokeNative(method:Method,receiver:Any?,vararg args:Any?):Any?=try{method.invoke(receiver,*args)}
        catch(error:InvocationTargetException){throw(error.targetException?:error)}
    private companion object {const val PREFIX="com.tencent.mm.pluginsdk.ui.chat."}
}
