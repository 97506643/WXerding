package com.luckycry.blackearstud.xposed

import com.luckycry.blackearstud.config.ChatQuickActionOptions

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import com.luckycry.blackearstud.config.WechatThemeOptions
import com.luckycry.blackearstud.ui.ChatQuickActionChip
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.min

/** Own sibling only; native composer, permissions and attachment dispatcher remain authoritative. */
internal class ChatQuickBarRuntime(
    private val api:XposedInterface,
    private val app:Application,
    private val prefs:SharedPreferences,
    private val report:(String,Throwable?)->Unit
) {
    private data class Identity(val account:String,val talker:String)
    private data class ComposerCorners(val input:WeakReference<View>,val previous:ViewOutlineProvider?,val previousClip:Boolean,val applied:ViewOutlineProvider)
    private class Binding(parent:LinearLayout,bar:View,owner:Activity,val identity:Identity,val generation:Long,val actionIds:List<Int>){
        val parent=WeakReference(parent);val bar=WeakReference(bar);val owner=WeakReference(owner)
        var observer:WeakReference<ViewTreeObserver>?=null
        var listener:ViewTreeObserver.OnPreDrawListener?=null
        var busy=false;var refreshPending=false
        var lastClick=0L
    }
    private val main=Handler(Looper.getMainLooper())
    private val observed=WeakHashMap<View,Boolean>()
    private val bindings=WeakHashMap<View,Binding>()
    private val composerCorners=WeakHashMap<View,List<ComposerCorners>>()
    private val warnings=HashSet<String>()
    private lateinit var footerType:Class<*>
    private lateinit var parentType:Class<*>
    private lateinit var rootType:Class<*>
    private lateinit var talkerField:Field
    private lateinit var accountMethod:Method
    private lateinit var sendInputType:Class<*>
    private lateinit var sendInputGetter:Method
    private lateinit var sendInputView:Method
    private lateinit var voiceInputGetter:Method
    private lateinit var actions:ChatQuickActions80
    private var generation=0L
    private var installed=false
    // Strong registration reference: SharedPreferences implementations may retain listeners weakly.
    private val settings=SharedPreferences.OnSharedPreferenceChangeListener { _,key->
        if(key==null||key==WechatThemeOptions.KEY_CHAT_QUICK_BAR||
            key==ChatQuickActionOptions.KEY_PERSONAL||key==ChatQuickActionOptions.KEY_GROUP)main.post{
            safe("settings"){
                generation++
                for(footer in observed.keys.toList()){clear(footer);if(enabled())bind(footer)}
            }
        }
    }

    // No action is deferred across lifecycle. Destroyed owners only release our own row and clip state.
    private val lifecycle=object:Application.ActivityLifecycleCallbacks {
        override fun onActivityPaused(activity:Activity)=Unit
        override fun onActivityStopped(activity:Activity)=Unit
        override fun onActivityDestroyed(activity:Activity)=releaseForOwner(activity)
        override fun onActivityCreated(activity:Activity,state:Bundle?)=Unit
        override fun onActivityStarted(activity:Activity)=Unit
        override fun onActivityResumed(activity:Activity)=Unit
        override fun onActivitySaveInstanceState(activity:Activity,state:Bundle)=Unit
    }

    @Synchronized fun install(loader:ClassLoader){
        if(installed)return
        val handles=ArrayList<XposedInterface.HookHandle>();var registered=false;var watchingOwners=false
        try{
            check(app.packageName=="com.tencent.mm")
            footerType=loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
            sendInputType=loader.loadClass("lz5.i")
            sendInputGetter=footerType.getDeclaredMethod("getToSendEt").apply { check(returnType===sendInputType&&!Modifier.isStatic(modifiers));isAccessible=true }
            sendInputView=sendInputType.getDeclaredMethod("p").apply { check(returnType===View::class.java&&!Modifier.isStatic(modifiers));isAccessible=true }
            voiceInputGetter=footerType.getDeclaredMethod("getVoiceRcdBtn").apply { check(returnType===View::class.java&&!Modifier.isStatic(modifiers));isAccessible=true }
            parentType=loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout")
            rootType=loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
            check(footerType.superclass===FrameLayout::class.java&&parentType.superclass===LinearLayout::class.java)
            talkerField=footerType.getDeclaredField("d").apply{check(type===String::class.java&&!Modifier.isStatic(modifiers));isAccessible=true}
            accountMethod=loader.loadClass("o61.z1").getDeclaredMethod("u").apply{check(returnType===String::class.java&&Modifier.isStatic(modifiers));isAccessible=true}
            actions=ChatQuickActions80(loader)
            for(name in listOf("onAttachedToWindow","onDetachedFromWindow","setUserName")){
                val method=if(name=="setUserName")footerType.getDeclaredMethod(name,String::class.java) else footerType.getDeclaredMethod(name)
                check(method.declaringClass===footerType&&method.returnType==Void.TYPE&&!Modifier.isStatic(method.modifiers))
                handles+=api.hook(method).setId("blackearstud.chat.quick_bar.$name").intercept{chain->
                    val footer=(chain.thisObject as? View)?.takeIf{it.javaClass===footerType}
                    if(mainThread()&&footer!=null&&name!="onAttachedToWindow")safe("release_before"){
                        clear(footer)
                        if(name=="onDetachedFromWindow"){
                            restoreComposerCorners(footer)
                            observed.remove(footer)
                        }
                    }
                    val result=chain.proceed() // Original exceptions and exactly-once behavior are preserved.
                    if(mainThread()&&footer!=null&&name!="onDetachedFromWindow")safe("bind_after"){
                        if(footer.isAttachedToWindow){
                            applyComposerCorners(footer) // Visual-only outline clip; original editor/background stays intact.
                            observed[footer]=true;bind(footer)
                        }
                    }
                    result
                }
            }
            app.registerActivityLifecycleCallbacks(lifecycle);watchingOwners=true
            prefs.registerOnSharedPreferenceChangeListener(settings);registered=true
            installed=true
        }catch(error:Throwable){
            if(watchingOwners)runCatching{app.unregisterActivityLifecycleCallbacks(lifecycle)}
            if(registered)runCatching{prefs.unregisterOnSharedPreferenceChangeListener(settings)}
            handles.asReversed().forEach{runCatching{it.unhook()}}
            for(footer in bindings.keys.toList())clear(footer)
            for(footer in composerCorners.keys.toList())restoreComposerCorners(footer)
            observed.clear();failure("install",error)
        }
    }
    private fun identity(footer:View):Identity?{
        val talker=(talkerField.get(footer) as? String)?.takeIf{it.isNotBlank()&&it.length<=512}?:return null
        val account=(accountMethod.invoke(null) as? String)?.takeIf{it.isNotBlank()&&it.length<=512}?:return null
        return Identity(account,talker)
    }
    private fun parent(footer:View):LinearLayout?{
        if(footer.javaClass!==footerType||footer.id!=FOOTER_ID||!footer.isAttachedToWindow)return null
        val parent=(footer.parent as? LinearLayout)?.takeIf{it.javaClass===parentType&&it.id==CHAT_LAYOUT_ID&&it.orientation==LinearLayout.VERTICAL}?:return null
        var node:View?=parent
        repeat(8){
            val value=node?:return null
            if(value.javaClass===rootType&&value.id==CHAT_ROOT_ID)return parent
            node=value.parent as? View
        }
        return null
    }
    private fun valid(footer:View,b:Binding):Boolean{
        val owner=b.owner.get()?:return false
        val bar=b.bar.get()?:return false
        val parent=parent(footer)?:return false
        return enabled()&&b.generation==generation&&!owner.isFinishing&&!owner.isDestroyed&&
            activity(footer.context)===owner&&parent===b.parent.get()&&bar.parent===parent&&
            parent.indexOfChild(bar)+1==parent.indexOfChild(footer)&&identity(footer)==b.identity&&
            readOrder(kind(b.identity))==b.actionIds
    }
    private fun bind(footer:View){
        if(!enabled()){clear(footer);return}
        val parent=parent(footer)?:return clear(footer)
        val owner=activity(footer.context)?:return clear(footer)
        val identity=identity(footer)?:return clear(footer)
        val kind=kind(identity)
        val actionIds=readOrder(kind)
        if(actionIds.isEmpty()){clear(footer);return}
        val old=bindings[footer]
        if(old!=null&&valid(footer,old))return
        clear(footer)
        val bar=makeBar(owner,footer,kind,actionIds)
        val binding=Binding(parent,bar,owner,identity,generation,actionIds)
        bindings[footer]=binding
        try{
            parent.addView(bar,parent.indexOfChild(footer),LinearLayout.LayoutParams(-1,-2))
            val weak=WeakReference(footer)
            val listener=ViewTreeObserver.OnPreDrawListener{
                safe("predraw"){
                    val current=weak.get()
                    if(current!=null&&bindings[current]===binding){
                        if(!valid(current,binding)){
                            binding.bar.get()?.visibility=View.INVISIBLE
                            if(!binding.refreshPending){
                                binding.refreshPending=true
                                main.post{safe("stale_cleanup"){
                                    weak.get()?.let{if(bindings[it]===binding)clear(it)}
                                }}
                            }
                        }else{
                            // Hide only our row during unsupported translated/hidden input modes.
                            binding.bar.get()?.visibility=if(current.isShown&&current.translationY==0f)View.VISIBLE else View.INVISIBLE
                        }
                    }
                }
                true
            }
            binding.listener=listener;binding.observer=WeakReference(footer.viewTreeObserver)
            footer.viewTreeObserver.addOnPreDrawListener(listener)
        }catch(error:Throwable){clear(footer);throw error}
    }
    private fun inputInside(footer:View,input:View):Boolean {
        var node:View?=input
        repeat(16){val current=node?:return false;if(current===footer)return true;node=current.parent as? View}
        return false
    }
    private fun restoreComposerCorners(footer:View){
        val states=composerCorners.remove(footer)?:return
        for(state in states){
            val input=state.input.get()?:continue
            if(input.outlineProvider===state.applied){
                input.outlineProvider=state.previous;input.clipToOutline=state.previousClip;input.invalidateOutline()
            }
        }
    }
    /** Fixed native central surfaces only: the edit's background parent and hold-to-speak button.
     * Keep the original stateful Drawable, text, touch listeners, paddings and IME behavior intact. */
    private fun applyComposerCorners(footer:View){
        try{
            if(parent(footer)==null)return
            val owner=activity(footer.context)?:return
            val targets=ArrayList<View>(2)
            val wrapper=sendInputGetter.invoke(footer)
            if(wrapper!=null&&sendInputType.isInstance(wrapper)){
                val edit=sendInputView.invoke(wrapper) as? View
                val surface=edit?.parent as? LinearLayout
                if(edit?.id==COMPOSER_INPUT_ID&&surface?.id==COMPOSER_SURFACE_ID&&inputInside(footer,surface))targets.add(surface)
            }
            val voice=voiceInputGetter.invoke(footer) as? android.widget.Button
            if(voice?.id==VOICE_INPUT_ID&&inputInside(footer,voice))targets.add(voice)
            val old=composerCorners[footer]
            if(old!=null&&old.size==targets.size&&old.indices.all{old[it].input.get()===targets[it]&&targets[it].outlineProvider===old[it].applied})return
            restoreComposerCorners(footer)
            val radius=(owner.resources.displayMetrics.density*18f).takeIf{it.isFinite()&&it>0f}?:18f
            val states=ArrayList<ComposerCorners>()
            composerCorners[footer]=states
            for(input in targets){
                val rounded=object:ViewOutlineProvider(){
                    override fun getOutline(view:View,outline:Outline){
                        if(view.width<=0||view.height<=0){outline.setEmpty();return}
                        outline.setRoundRect(0,0,view.width,view.height,min(radius,min(view.width,view.height)/2f))
                    }
                }
                states.add(ComposerCorners(WeakReference(input),input.outlineProvider,input.clipToOutline,rounded))
                input.outlineProvider=rounded;input.clipToOutline=true;input.invalidateOutline()
            }
        }catch(error:Throwable){failure("composer_corners",error)}
    }
    private fun makeBar(owner:Activity,footer:View,kind:ChatQuickActionOptions.Kind,actionIds:List<Int>):View{
        val scroll=object:HorizontalScrollView(owner){
            override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
                super.onSizeChanged(w,h,oldw,oldh)
                if(w>0&&w!=oldw){
                    val row=getChildAt(0) as? LinearLayout?:return
                    val width=ChatQuickActionChip.slotWidth(w,owner.resources.displayMetrics.density)
                    for(i in 0 until row.childCount){
                        val child=row.getChildAt(i);val params=child.layoutParams?:continue
                        if(params.width!=width){params.width=width;child.layoutParams=params}
                    }
                }
            }
        }.apply{
            isHorizontalScrollBarEnabled=false;overScrollMode=View.OVER_SCROLL_NEVER
            minimumHeight=dp(owner,48)
            setBackgroundColor(Color.TRANSPARENT)
        }
        val row=LinearLayout(owner).apply{
            orientation=LinearLayout.HORIZONTAL
            isBaselineAligned=false;gravity=Gravity.CENTER_VERTICAL
            setPadding(dp(owner,8),dp(owner,2),dp(owner,8),dp(owner,2))
        }
        val weakFooter=WeakReference(footer);val weakBar=WeakReference<View>(scroll)
        val night=owner.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
        for((index,semantic) in actionIds.withIndex()){
            val action=ChatQuickActionOptions.action(semantic)?:continue
            if(!ChatQuickActionOptions.allowed(kind,semantic)) continue
            val button=ChatQuickActionChip.create(owner,semantic,action.title,night).apply{
                setOnClickListener{safe("click"){
                    val current=weakFooter.get()?:return@safe
                    val binding=bindings[current]?:return@safe
                    if(binding.bar.get()!==weakBar.get()||!valid(current,binding)||!current.isShown||current.translationY!=0f)return@safe
                    val activity=binding.owner.get()?:return@safe
                    if(!activity.hasWindowFocus()||binding.busy)return@safe
                    val now=android.os.SystemClock.uptimeMillis()
                    if(binding.lastClick!=0L&&now-binding.lastClick<450L)return@safe
                    binding.lastClick=now
                    // No duplicate module dialog: retain the native action's existing checks.
                    dispatch(current,binding,action)

                }}
            }
            val width=ChatQuickActionChip.slotWidth(footer.width.takeIf{it>0}?:owner.resources.displayMetrics.widthPixels,owner.resources.displayMetrics.density)
            row.addView(button,LinearLayout.LayoutParams(width,-2).apply{marginEnd=if(index+1<actionIds.size)dp(owner,4) else 0})
        }
        scroll.addView(row,ViewGroup.LayoutParams(-2,-2))
        return scroll
    }
    private fun dispatch(footer:View,binding:Binding,action:ChatQuickActionOptions.Action){
        if(binding.busy||!valid(footer,binding)||binding.owner.get()?.hasWindowFocus()!=true||!footer.isShown||footer.translationY!=0f)return
        binding.busy=true
        try{
            if(!ChatQuickActionOptions.allowed(kind(binding.identity),action.semantic))return
            val semantic=action.semantic
            val handled=actions.activate(footer,semantic){
                bindings[footer]===binding&&valid(footer,binding)&&binding.owner.get()?.hasWindowFocus()==true
            }
            if(!handled)binding.owner.get()?.let{toast(it,"当前聊天暂不支持${action.title}，或微信功能尚未就绪；没有展开＋菜单") }
        }catch(error:Throwable){
            binding.owner.get()?.let{toast(it,"调用结果未知，请检查微信界面，不要重复操作")}
            failure("dispatch_unknown",error)
        }finally{binding.busy=false}
    }
    private fun releaseForOwner(owner:Activity)=safe("owner_destroyed"){
        // Direct clicks have no queued operation; destroyed owners release only our UI state.
        if(owner.isDestroyed)for(footer in observed.keys.toList()){
            if(contextOwner(footer.context)===owner||bindings[footer]?.owner?.get()===owner){
                clear(footer);restoreComposerCorners(footer);observed.remove(footer)
            }
        }
    }

    private fun clear(footer:View){
        val binding=bindings.remove(footer)?:return
        binding.listener?.let{listener->binding.observer?.get()?.takeIf{it.isAlive}?.removeOnPreDrawListener(listener)}
        binding.listener=null
        val bar=binding.bar.get();val parent=binding.parent.get()
        if(bar!=null&&parent!=null&&bar.parent===parent)parent.removeView(bar)
    }
    private fun activity(context:Context?):Activity?=contextOwner(context)?.takeUnless{it.isFinishing||it.isDestroyed}
    private fun contextOwner(context:Context?):Activity?{
        var current=context
        repeat(8){when(val c=current){is Activity->return c;is ContextWrapper->current=c.baseContext;else->return null}}
        return null
    }
    private fun enabled()=runCatching{prefs.getBoolean(WechatThemeOptions.KEY_CHAT_QUICK_BAR,false)}.getOrDefault(false)
    private fun kind(identity:Identity)=if(identity.talker.endsWith("@chatroom")) ChatQuickActionOptions.Kind.GROUP else ChatQuickActionOptions.Kind.PERSONAL
    private fun readOrder(kind:ChatQuickActionOptions.Kind):List<Int>{
        val raw=try{prefs.getString(ChatQuickActionOptions.key(kind),null)}catch(_:Exception){return emptyList()}
        return ChatQuickActionOptions.read(kind,raw)
    }
    private fun mainThread()=Looper.myLooper()===Looper.getMainLooper()
    private fun dp(owner:Activity,value:Int)=(value*owner.resources.displayMetrics.density+.5f).toInt()
    private fun toast(owner:Activity,text:String)=Toast.makeText(owner,text,Toast.LENGTH_SHORT).show()
    private fun safe(stage:String,action:()->Unit){try{action()}catch(error:Throwable){failure(stage,error)}}
    private fun failure(stage:String,error:Throwable){if(warnings.add(stage))runCatching{report("chat_quick_bar.$stage",IllegalStateException(error.javaClass.name))}}
    private companion object{
        const val FOOTER_ID=0x7f0a4cbb
        const val COMPOSER_INPUT_ID=0x7f0a0f9b
        const val COMPOSER_SURFACE_ID=0x7f0a1c6b
        const val VOICE_INPUT_ID=0x7f0a71e4
        const val CHAT_LAYOUT_ID=0x7f0a10ba
        const val CHAT_ROOT_ID=0x7f0a0f8c
    }
}
