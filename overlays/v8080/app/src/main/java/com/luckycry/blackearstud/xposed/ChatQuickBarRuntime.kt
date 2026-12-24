package com.luckycry.blackearstud.xposed

import com.luckycry.blackearstud.config.ChatQuickActionOptions

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.config.ComposerHintOptions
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
    /** Only the background is rounded. Children, text, cursor and native hit targets are never clipped. */
    private class CapsuleBackground(private val density:Float):DrawableWrapper(null){
        private val path=Path()
        private val rect=RectF()
        fun cornerRadius(width:Int,height:Int)=minOf(min(width,height)/2f,22f*density)
        var active=true
            set(value){if(field!=value){field=value;invalidateSelf()}}
        fun adoptDelegate(native:Drawable?){
            // DrawableWrapper.setDrawable copies its own state into the delegate.
            // Seed it first so adopting a theme selector does not reset its native level.
            if(native!=null){
                state=native.state;level=native.level;bounds=native.bounds
                layoutDirection=native.layoutDirection;setVisible(native.isVisible,false)
            }
            drawable=native
        }
        fun releaseDelegate():Drawable?{
            val native=drawable
            val previous=native?.callback
            drawable=null
            // A theme may have reused its drawable elsewhere; keep that newer callback.
            if(previous!==this)native?.callback=previous
            return native
        }
        override fun draw(canvas:Canvas){
            if(!active){super.draw(canvas);return}
            val b=bounds
            if(b.width()<=0||b.height()<=0)return
            val radius=cornerRadius(b.width(),b.height())
            rect.set(b.left.toFloat(),b.top.toFloat(),b.right.toFloat(),b.bottom.toFloat())
            path.rewind();path.addRoundRect(rect,radius,radius,Path.Direction.CW)
            val checkpoint=canvas.save()
            try{canvas.clipPath(path);super.draw(canvas)}finally{canvas.restoreToCount(checkpoint)}
        }
    }
    private class CapsuleStroke(
        val target:WeakReference<View>,val host:WeakReference<View>,
        val drawable:CapsuleBackground,val border:GradientDrawable,
        val observer:WeakReference<ViewTreeObserver>,
        var color:Int,val stroke:Int,val density:Float
    ){
        var listener:ViewTreeObserver.OnPreDrawListener?=null
        var mounted=false
    }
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
    private val composerStrokes=WeakHashMap<View,List<CapsuleStroke>>()
    private val composerHintWatchers=WeakHashMap<View,ViewTreeObserver.OnPreDrawListener>()
    private class ComposerHintState(
        val footer:WeakReference<View>,
        val target:WeakReference<TextView>,
        var nativeText:String,
        var nativeColors:ColorStateList
    ){
        var appliedText:String?=null
        var appliedColor:Int?=null
    }
    private val composerHints=WeakHashMap<TextView,ComposerHintState>()
    private val warnings=HashSet<String>()
    private lateinit var footerType:Class<*>
    private lateinit var parentType:Class<*>
    private lateinit var rootType:Class<*>
    private lateinit var talkerField:Field
    private lateinit var accountMethod:Method
    private lateinit var sendInputType:Class<*>
    private lateinit var sendInputGetter:Method
    private lateinit var sendInputView:Method
    private lateinit var sendInputTextView:Method
    private lateinit var voiceInputGetter:Method
    private lateinit var actions:ChatQuickActions80
    private var generation=0L
    private var installed=false
    // Strong registration reference: SharedPreferences implementations may retain listeners weakly.
    private val settings=SharedPreferences.OnSharedPreferenceChangeListener { _,key->
        if(key==null||key==CAPSULE_COLOR_KEY)main.post{
            safe("capsule_settings"){for(footer in observed.keys.toList())applyComposerCapsule(footer)}
        }
        if(key==null||key==ComposerHintOptions.KEY_ENABLED||key==ComposerHintOptions.KEY_TEXT||key==ComposerHintOptions.KEY_COLOR)main.post{
            safe("composer_hint_settings"){for(footer in observed.keys.toList())applyComposerHint(footer)}
        }
        if(key==null||key==WechatThemeOptions.KEY_CHAT_QUICK_BAR||
            key==ChatQuickActionOptions.KEY_PERSONAL||key==ChatQuickActionOptions.KEY_GROUP)main.post{
            safe("settings"){
                generation++
                for(footer in observed.keys.toList()){clear(footer);if(enabled())bind(footer)}
            }
        }
    }

    // No action is deferred across lifecycle. Release only the module's row and strokes.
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
            sendInputType=loader.loadClass("nu5.i")
            sendInputGetter=footerType.getDeclaredMethod("getToSendEt").apply { check(returnType===sendInputType&&!Modifier.isStatic(modifiers));isAccessible=true }
            sendInputView=sendInputType.getDeclaredMethod("k").apply { check(returnType===View::class.java&&!Modifier.isStatic(modifiers));isAccessible=true }
            sendInputTextView=sendInputType.getDeclaredMethod("i").apply { check(returnType===View::class.java&&!Modifier.isStatic(modifiers));isAccessible=true }
            voiceInputGetter=footerType.getDeclaredMethod("getVoiceRcdBtn").apply { check(returnType===View::class.java&&!Modifier.isStatic(modifiers));isAccessible=true }
            parentType=loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout")
            rootType=loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
            check(footerType.superclass===FrameLayout::class.java&&parentType.superclass===LinearLayout::class.java)
            talkerField=footerType.getDeclaredField("d").apply{check(type===String::class.java&&!Modifier.isStatic(modifiers));isAccessible=true}
            accountMethod=loader.loadClass("w41.z1").getDeclaredMethod("u").apply{check(returnType===String::class.java&&Modifier.isStatic(modifiers));isAccessible=true}
            actions=ChatQuickActions80(loader)
            for(name in listOf("onAttachedToWindow","onDetachedFromWindow","setUserName")){
                val method=if(name=="setUserName")footerType.getDeclaredMethod(name,String::class.java) else footerType.getDeclaredMethod(name)
                check(method.declaringClass===footerType&&method.returnType==Void.TYPE&&!Modifier.isStatic(method.modifiers))
                handles+=api.hook(method).setId("blackearstud.chat.quick_bar.$name").intercept{chain->
                    val footer=(chain.thisObject as? View)?.takeIf{it.javaClass===footerType}
                    if(mainThread()&&footer!=null&&name!="onAttachedToWindow")safe("release_before"){
                        clear(footer)
                        if(name=="onDetachedFromWindow"){
                            restoreComposerCapsule(footer)
                            restoreComposerHint(footer)
                            stopComposerHintWatcher(footer)
                            observed.remove(footer)
                        }
                    }
                    val result=chain.proceed() // Original exceptions and exactly-once behavior are preserved.
                    if(mainThread()&&footer!=null&&name!="onDetachedFromWindow")safe("bind_after"){
                        if(footer.isAttachedToWindow){
                            applyComposerCapsule(footer) // Draw-only color stroke, independent of the chat quick-action bar.
                            applyComposerHint(footer)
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
            for(footer in composerStrokes.keys.toList())restoreComposerCapsule(footer)
            for(state in composerHints.values.toList())restoreComposerHintState(state)
            for(footer in composerHintWatchers.keys.toList())stopComposerHintWatcher(footer)
            composerHints.clear()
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
    /** Track the actual editor so a hidden/reparented editor cannot leave a stale border. */
    private fun capsuleTargets(footer:View):List<View>{
        if(parent(footer)==null)return emptyList()
        val targets=ArrayList<View>(2)
        val wrapper=runCatching{sendInputGetter.invoke(footer)}.getOrNull()
        if(wrapper!=null&&sendInputType.isInstance(wrapper)){
            val edit=runCatching{sendInputView.invoke(wrapper) as? View}.getOrNull()
            val surface=edit?.parent as? LinearLayout
            if(edit?.id==COMPOSER_INPUT_ID&&surface?.id==COMPOSER_SURFACE_ID&&inputInside(footer,surface))targets.add(edit)
        }
        val voice=runCatching{voiceInputGetter.invoke(footer) as? View}.getOrNull()
        if(voice?.id==VOICE_INPUT_ID&&inputInside(footer,voice))targets.add(voice)
        return targets
    }
    /** The visible prompt belongs to the native editor, not the hold-to-record button. */
    private fun composerEditor(footer:View):TextView?{
        if(parent(footer)==null)return null
        val wrapper=runCatching{sendInputGetter.invoke(footer)}.getOrNull()?:return null
        if(!sendInputType.isInstance(wrapper))return null
        val inner=runCatching{sendInputTextView.invoke(wrapper) as? View}.getOrNull()?:return null
        val edit=inner as? TextView?:return null
        return edit.takeIf{inputInside(footer,edit)}
    }
    private fun ensureComposerHintWatcher(footer:View){
        if(composerHintWatchers.containsKey(footer))return
        val observer=footer.viewTreeObserver
        if(!observer.isAlive)return
        val weakFooter=WeakReference(footer)
        val listener=ViewTreeObserver.OnPreDrawListener{
            safe("composer_hint_predraw"){
                val live=weakFooter.get()
                if(live!=null&&observed.containsKey(live))applyComposerHint(live)
            }
            true
        }
        val added=runCatching{observer.addOnPreDrawListener(listener);true}.getOrDefault(false)
        if(added)composerHintWatchers[footer]=listener
    }
    private fun stopComposerHintWatcher(footer:View){
        val listener=composerHintWatchers.remove(footer)?:return
        runCatching{footer.viewTreeObserver.removeOnPreDrawListener(listener)}
    }
    private fun restoreComposerHintState(state:ComposerHintState){
        val target=state.target.get()?:return
        val appliedText=state.appliedText
        if(appliedText!=null&&target.hint?.toString()==appliedText)target.hint=state.nativeText
        val appliedColor=state.appliedColor
        if(appliedColor!=null&&target.currentHintTextColor==appliedColor)target.setHintTextColor(state.nativeColors)
        state.appliedText=null;state.appliedColor=null
    }
    private fun restoreComposerHint(footer:View){
        for((target,state) in composerHints.entries.toList()){
            if(state.footer.get()!==footer)continue
            restoreComposerHintState(state)
            composerHints.remove(target)
        }
    }
    private fun applyComposerHint(footer:View){
        try{
            val enabled=prefs.getBoolean(ComposerHintOptions.KEY_ENABLED,false)
            if(!enabled){
                stopComposerHintWatcher(footer)
                if(composerHints.values.any{it.footer.get()===footer})restoreComposerHint(footer)
                return
            }
            ensureComposerHintWatcher(footer)
            val target=composerEditor(footer)
            if(target==null){restoreComposerHint(footer);return}
            val options=ComposerHintOptions.fromPreferences(prefs).normalized()?:ComposerHintOptions()
            val color=Color.parseColor(options.color)
            val state=composerHints[target]?:ComposerHintState(
                WeakReference(footer),WeakReference(target),target.hint?.toString().orEmpty(),target.hintTextColors
            ).also{composerHints[target]=it}
            // If WeChat changed its own placeholder while enabled, remember the native value before
            // reapplying the custom one so disabling the feature restores the latest host text.
            state.appliedText?.let{if(target.hint?.toString()!=it)state.nativeText=target.hint?.toString().orEmpty()}
            state.appliedColor?.let{if(target.currentHintTextColor!=it)state.nativeColors=target.hintTextColors}
            if(target.hint?.toString()!=options.text)target.hint=options.text
            if(target.currentHintTextColor!=color)target.setHintTextColor(color)
            state.appliedText=options.text;state.appliedColor=color
        }catch(error:Throwable){failure("composer_hint",error)}
    }
    private fun capsuleColor():Int{
        val raw=runCatching{prefs.getString(CAPSULE_COLOR_KEY,CAPSULE_DEFAULT)}.getOrNull()?:CAPSULE_DEFAULT
        val value=raw.trim().uppercase(java.util.Locale.ROOT)
        val rgb=when{
            value.matches(Regex("#[0-9A-F]{6}"))->value.substring(1)
            value.matches(Regex("#FF[0-9A-F]{6}"))->value.substring(3)
            else->CAPSULE_DEFAULT.substring(1)
        }
        return (0xFF000000L or rgb.toLong(16)).toInt()
    }
    private fun capsuleSurface(input:View):View?=when(input.id){
            COMPOSER_INPUT_ID -> (input.parent as? LinearLayout)?.takeIf{it.id==COMPOSER_SURFACE_ID}
            VOICE_INPUT_ID -> input
            else -> null
    }
    private fun setComposerBackground(surface:View,background:Drawable?){
        // setBackground can copy padding from a drawable. Never let it change composer layout.
        val left=surface.paddingLeft;val top=surface.paddingTop
        val right=surface.paddingRight;val bottom=surface.paddingBottom
        try{surface.background=background}
        finally{
            if(surface.paddingLeft!=left||surface.paddingTop!=top||surface.paddingRight!=right||surface.paddingBottom!=bottom)
                surface.setPadding(left,top,right,bottom)
            // View detaches the old native background after DrawableWrapper has adopted it.
            if(background is CapsuleBackground)background.drawable?.callback=background
        }
    }
    private fun releaseComposerBackground(surface:View,shape:CapsuleBackground){
        val native=shape.releaseDelegate()
        if(surface.background===shape)setComposerBackground(surface,native)
        else if(surface.background===native)native?.callback=surface
    }
    private fun mountCapsuleBorder(footer:View,state:CapsuleStroke):Boolean{
        if(state.mounted)return true
        val added=runCatching{footer.overlay.add(state.border);true}.getOrDefault(false)
        if(added)state.mounted=true
        return added
    }
    private fun unmountCapsuleBorder(footer:View,state:CapsuleStroke){
        if(state.mounted)runCatching{footer.overlay.remove(state.border)}
        state.mounted=false
        state.border.setVisible(false,false)
        state.border.setBounds(0,0,0,0)
        state.border.alpha=0
    }
    private fun capsuleTransformIsIdentity(footer:View,surface:View):Boolean{
        var node:View?=surface
        var reachesFooter=false
        var depth=0
        while(node!=null&&depth++<32){
            if(node===footer)reachesFooter=true
            if(node.scaleX!=1f||node.scaleY!=1f||node.rotation!=0f||node.rotationX!=0f||node.rotationY!=0f)return false
            node=node.parent as? View
        }
        return reachesFooter
    }
    private fun capsuleOpacity(surface:View,footer:View):Float{
        var opacity=1f
        var node:View?=surface
        var depth=0
        while(node!=null&&node!==footer&&depth++<16){
            if(!node.alpha.isFinite())return 0f
            opacity*=node.alpha.coerceIn(0f,1f)
            node=node.parent as? View
        }
        return if(node===footer)opacity else 0f
    }
    private fun updateCapsuleBounds(footer:View,input:View,surface:View,state:CapsuleStroke){
        val shape=state.drawable
        if(!footer.isAttachedToWindow||capsuleSurface(input)!==surface||!inputInside(footer,input)){
            releaseComposerBackground(surface,shape);unmountCapsuleBorder(footer,state);return
        }
        if(surface.background!==shape){
            // A native theme/state refresh can replace the background while the chat stays open.
            shape.releaseDelegate()
            shape.adoptDelegate(surface.background)
            setComposerBackground(surface,shape)
        }
        val visible=footer.isShown&&input.isAttachedToWindow&&input.isShown&&surface.isAttachedToWindow&&
            surface.isShown&&surface.width>0&&surface.height>0
        val opacity=if(visible)capsuleOpacity(surface,footer) else 0f
        shape.active=visible
        if(!visible||opacity<=0f||!capsuleTransformIsIdentity(footer,surface)){
            unmountCapsuleBorder(footer,state);return
        }
        if(!mountCapsuleBorder(footer,state)){
            shape.active=false
            unmountCapsuleBorder(footer,state)
            return
        }
        val footerLocation=IntArray(2);val surfaceLocation=IntArray(2)
        footer.getLocationInWindow(footerLocation);surface.getLocationInWindow(surfaceLocation)
        val left=surfaceLocation[0]-footerLocation[0];val top=surfaceLocation[1]-footerLocation[1]
        state.border.setBounds(left,top,left+surface.width,top+surface.height)
        state.border.cornerRadius=state.drawable.cornerRadius(surface.width,surface.height)
        state.border.alpha=(opacity*255f+.5f).toInt().coerceIn(0,255)
        state.border.setVisible(true,false)
    }
    private fun restoreComposerCapsule(footer:View){
        val states=composerStrokes.remove(footer)?:return
        for(state in states){
            val host=state.host.get()
            val observer=state.observer.get()?.takeIf{it.isAlive}?:host?.viewTreeObserver?.takeIf{it.isAlive}
            val listener=state.listener
            if(listener!=null)runCatching{observer?.removeOnPreDrawListener(listener)}
            unmountCapsuleBorder(footer,state)
            val shape=state.drawable
            runCatching{if(host!=null)releaseComposerBackground(host,shape) else shape.releaseDelegate()}
        }
    }
    private fun applyComposerCapsule(footer:View){
        try{
            val owner=activity(footer.context)?:return
            val targets=capsuleTargets(footer);val color=capsuleColor()
            val previous=composerStrokes[footer]
            if(previous!=null&&previous.size==targets.size&&previous.all{state->
                targets.any{it===state.target.get()}&&state.host.get()===state.target.get()?.let(::capsuleSurface)&&
                    state.observer.get()===footer.viewTreeObserver&&footer.viewTreeObserver.isAlive
            }){
                for(state in previous){
                    val input=state.target.get()?:continue;val surface=state.host.get()?:continue
                    state.border.setStroke(state.stroke,color);state.color=color
                    updateCapsuleBounds(footer,input,surface,state)
                }
                return
            }
            restoreComposerCapsule(footer)
            if(targets.isEmpty())return
            val density=owner.resources.displayMetrics.density.takeIf{it.isFinite()&&it>0f}?:1f
            val stroke=(2f*density+.5f).toInt().coerceAtLeast(1)
            val states=ArrayList<CapsuleStroke>();composerStrokes[footer]=states
            for(target in targets){
                val surface=capsuleSurface(target)?:continue
                val shape=CapsuleBackground(density)
                val border=GradientDrawable().apply{setColor(Color.TRANSPARENT);setStroke(stroke,color)}
                val weakTarget=WeakReference(target);val weakHost=WeakReference(surface)
                val weakFooter=WeakReference(footer)
                val observer=footer.viewTreeObserver
                val state=CapsuleStroke(weakTarget,weakHost,shape,border,WeakReference(observer),color,stroke,density)
                val weakState=WeakReference(state)
                val listener=ViewTreeObserver.OnPreDrawListener{
                    safe("composer_capsule_predraw"){
                        val liveState=weakState.get()
                        if(liveState!=null){
                            val current=weakTarget.get();val host=weakHost.get();val liveFooter=weakFooter.get()
                            if(host!=null&&liveFooter!=null&&current!=null)updateCapsuleBounds(liveFooter,current,host,liveState)
                            else{
                                if(host!=null)releaseComposerBackground(host,liveState.drawable)
                                if(liveFooter!=null)unmountCapsuleBorder(liveFooter,liveState)
                            }
                        }
                    }
                    true
                }
                state.listener=listener
                if(!observer.isAlive)continue
                val added=runCatching{observer.addOnPreDrawListener(listener);true}.getOrDefault(false)
                if(!added)continue
                if(!mountCapsuleBorder(footer,state)){
                    runCatching{observer.removeOnPreDrawListener(listener)}
                    continue
                }
                val applied=runCatching{shape.adoptDelegate(surface.background);setComposerBackground(surface,shape);updateCapsuleBounds(footer,target,surface,state);true}
                    .onFailure{failure("composer_background",it)}.getOrDefault(false)
                if(!applied){
                    runCatching{releaseComposerBackground(surface,shape)}
                    unmountCapsuleBorder(footer,state)
                    runCatching{observer.removeOnPreDrawListener(listener)}
                    continue
                }
                // Keep the drawable alive across a theme background replacement until preDraw.
                // Drawable callbacks are weak, so this state still cannot retain a native View.
                states.add(state)
            }
            if(states.isEmpty())composerStrokes.remove(footer)
        }catch(error:Throwable){failure("composer_capsule",error)}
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
                clear(footer);restoreComposerCapsule(footer);restoreComposerHint(footer);stopComposerHintWatcher(footer);observed.remove(footer)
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
        const val CAPSULE_COLOR_KEY="composer_capsule_color"
        const val CAPSULE_DEFAULT="#BFC7D5"
        const val FOOTER_ID=0x7f0a4be6
        const val COMPOSER_INPUT_ID=0x7f0a0f7d
        const val COMPOSER_SURFACE_ID=0x7f0a1c3e
        const val VOICE_INPUT_ID=0x7f0a7053
        const val CHAT_LAYOUT_ID=0x7f0a109a
        const val CHAT_ROOT_ID=0x7f0a0f6e
    }
}
