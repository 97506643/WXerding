#!/usr/bin/env python3
"""Compile actual ChatQuickBarRuntime + WechatThemeOptions; drive captured hooks on JVM.

Android/libxposed/native-action substitutes only. No Gradle, device, WeChat,
network, message sending or real calls. --cache points to Gradle artifact cache.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', required=True, type=Path)
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
actual = root / 'app/src/main/java/com/luckycry/blackearstud/xposed/ChatQuickBarRuntime.kt'
options = root / 'app/src/main/java/com/luckycry/blackearstud/config/WechatThemeOptions.kt'
action_options = root / 'app/src/main/java/com/luckycry/blackearstud/config/ChatQuickActionOptions.kt'


def jar(group, name, version):
    found = list((a.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    if len(found) != 1:
        raise RuntimeError(f'Expected one cached artifact {name}: {found}')
    return str(found[0])


stubs = {
'Context.kt': r'''package android.content
import android.content.res.Resources
open class Context {open val packageName="com.tencent.mm";val resources=Resources()}
open class ContextWrapper(var baseContext:Context?):Context()
interface SharedPreferences {
 fun getBoolean(key:String,defaultValue:Boolean):Boolean
 fun getString(key:String,defaultValue:String?):String?
 fun registerOnSharedPreferenceChangeListener(listener:OnSharedPreferenceChangeListener)
 fun unregisterOnSharedPreferenceChangeListener(listener:OnSharedPreferenceChangeListener)
 fun interface OnSharedPreferenceChangeListener {fun onSharedPreferenceChanged(p:SharedPreferences,key:String?)}
}
fun interface DialogInterface {fun dismiss()}
''',
'Resources.kt': r'''package android.content.res
class Configuration {var uiMode=0;companion object {const val UI_MODE_NIGHT_MASK=48;const val UI_MODE_NIGHT_YES=32}}
class DisplayMetrics {var density=1f;var widthPixels=320}
class Resources {val configuration=Configuration();val displayMetrics=DisplayMetrics()}
''',
'App.kt': r'''package android.app
import android.content.*
open class Application:Context() {
 interface ActivityLifecycleCallbacks {
  fun onActivityCreated(activity:Activity,savedInstanceState:android.os.Bundle?)
  fun onActivityStarted(activity:Activity)
  fun onActivityResumed(activity:Activity)
  fun onActivityPaused(activity:Activity)
  fun onActivityStopped(activity:Activity)
  fun onActivitySaveInstanceState(activity:Activity,outState:android.os.Bundle)
  fun onActivityDestroyed(activity:Activity)
 }
 val lifecycleCallbacks=mutableListOf<ActivityLifecycleCallbacks>();var registerCalls=0;var unregisterCalls=0
 fun registerActivityLifecycleCallbacks(c:ActivityLifecycleCallbacks){registerCalls++;lifecycleCallbacks+=c}
 fun unregisterActivityLifecycleCallbacks(c:ActivityLifecycleCallbacks){unregisterCalls++;lifecycleCallbacks.remove(c)}
 fun created(a:Activity){lifecycleCallbacks.toList().forEach{it.onActivityCreated(a,null)}}
 fun started(a:Activity){lifecycleCallbacks.toList().forEach{it.onActivityStarted(a)}}
 fun resumed(a:Activity){lifecycleCallbacks.toList().forEach{it.onActivityResumed(a)}}
 fun paused(a:Activity){a.focused=false;lifecycleCallbacks.toList().forEach{it.onActivityPaused(a)}}
 fun stopped(a:Activity){a.focused=false;lifecycleCallbacks.toList().forEach{it.onActivityStopped(a)}}
 fun saveState(a:Activity){lifecycleCallbacks.toList().forEach{it.onActivitySaveInstanceState(a,android.os.Bundle())}}
 fun destroyed(a:Activity){a.isDestroyed=true;lifecycleCallbacks.toList().forEach{it.onActivityDestroyed(a)}}
}
open class Activity:ContextWrapper(Application()) {
 var isFinishing=false;var isDestroyed=false
 val window=android.view.Window(this)
 var focused=true
  set(value){field=value;window.decorView.viewTreeObserver.dispatchWindowFocusChanged(value)}
 fun hasWindowFocus()=focused
}
class AlertDialog(private val owner:Activity):DialogInterface {
 init{created++}
 var isShowing=false;var dismisses=0
 var positive:((DialogInterface,Int)->Unit)?=null
 var negative:((DialogInterface,Int)->Unit)?=null
 var title="";var message=""
 fun show(){isShowing=true;owner.focused=false;all+=this}
 override fun dismiss(){isShowing=false;dismisses++}
 fun confirm(){positive?.invoke(this,-1);dismiss()}
 fun cancel(){negative?.invoke(this,-2);dismiss()}
 // Deliberately allow confirm() even after dismissal: stale callbacks must fail closed.
 class Builder(val owner:Activity){val dialog=AlertDialog(owner)
  fun setTitle(s:String)=apply{dialog.title=s};fun setMessage(s:String)=apply{dialog.message=s}
  fun setNegativeButton(s:String,l:((DialogInterface,Int)->Unit)?)=apply{dialog.negative=l}
  fun setPositiveButton(s:String,l:(DialogInterface,Int)->Unit)=apply{dialog.positive=l}
  fun create()=dialog
 }
 companion object {val all=mutableListOf<AlertDialog>();var created=0}
}
''',
'ConfirmStub.kt': r'''package com.luckycry.blackearstud.ui
import android.app.*
internal object ChatQuickConfirmation {
 fun create(activity:Activity,title:String,warning:String,onConfirm:()->Unit):AlertDialog = AlertDialog.Builder(activity)
  .setTitle(title).setMessage(warning).setNegativeButton("取消",null)
  .setPositiveButton("继续"){_,_->onConfirm()}.create()
}
''',
'ChipStub.kt': r'''package com.luckycry.blackearstud.ui
import android.app.Activity
import android.widget.Button
internal object ChatQuickActionChip {
 fun slotWidth(viewportPx:Int,density:Float):Int {
  val d=density.takeIf{it.isFinite()&&it>0f}?:1f
  fun dp(n:Int):Int=(n*d+.5f).toInt()
  return ((viewportPx.toLong()-2L*dp(8)-3L*dp(4))/4L).coerceIn(1L,Int.MAX_VALUE.toLong()).toInt()
 }
 fun create(activity:Activity,semantic:Int,title:String,night:Boolean):Button=Button(activity).apply{text=title}
}
''',
'Os.kt': r'''package android.os
class Bundle
class Looper {companion object {private val main=Looper();var current:Looper?=main;fun getMainLooper()=main;fun myLooper()=current}}
class Handler(looper:Looper){
 fun post(r:Runnable):Boolean {queue+=r;return true}
 fun postDelayed(r:Runnable,delayMillis:Long):Boolean {if(delayMillis<=0)return post(r);delayed+=Scheduled(r,SystemClock.elapsedRealtime()+delayMillis);return true}
 fun removeCallbacks(r:Runnable){queue.remove(r);delayed.removeAll{it.runnable===r}}
 companion object {
  data class Scheduled(val runnable:Runnable,val deadline:Long)
  val delayed=mutableListOf<Scheduled>()
  fun pendingDelayed():Int=delayed.size
  fun advanceClockBy(ms:Long){require(ms>=0);SystemClock.advance(ms);val due=delayed.filter{it.deadline<=SystemClock.elapsedRealtime()}.sortedBy{it.deadline};delayed.removeAll(due.toSet());due.forEach{queue+=it.runnable}}
  fun advanceTimeBy(ms:Long){advanceClockBy(ms);drain()}
 val queue=java.util.ArrayDeque<Runnable>()
 fun drain(){var count=0;while(queue.isNotEmpty()){check(++count<1000);queue.removeFirst().run()}}
}}
object SystemClock {var now=1000L;fun uptimeMillis()=now;fun elapsedRealtime()=now;fun advance(ms:Long){now+=ms};fun tick(){now+=1000}}
''',
'Graphics.kt': r'''package android.graphics
object Color {const val TRANSPARENT=0;const val WHITE=-1}
class Outline {var rounds=0;var clears=0;var lastRect=intArrayOf();var radius=0f;fun setEmpty(){clears++};fun setRoundRect(l:Int,t:Int,r:Int,b:Int,radius:Float){rounds++;lastRect=intArrayOf(l,t,r,b);this.radius=radius}}
class Rect
''',
'Drawable.kt': r'''package android.graphics.drawable
class GradientDrawable {var cornerRadius=0f;fun setColor(c:Int){}}
''',
'View.kt': r'''package android.view
import android.content.Context
open class ViewOutlineProvider {open fun getOutline(view:View,outline:android.graphics.Outline){}}
open class View(val context:Context) {
  class MeasureSpec {companion object {const val EXACTLY=1073741824;fun getSize(s:Int)=s and 0x3fffffff}}
  fun interface OnClickListener {fun onClick(view:View)}
 var id=0;var parent:ViewGroup?=null;var layoutParams:ViewGroup.LayoutParams?=null
 var isAttachedToWindow=false;var isShown=true;var translationY=0f;var visibility=VISIBLE;var minimumHeight=0;var width=0;var height=0;var padding=intArrayOf(0,0,0,0)
 var outlineProvider:ViewOutlineProvider?=null;var clipToOutline=false;var outlineInvalidations=0
 fun invalidateOutline(){outlineInvalidations++}
 var background:Any?=null;var overScrollMode=0;val viewTreeObserver=ViewTreeObserver()
 var click:((View)->Unit)?=null
 fun setOnClickListener(l:(View)->Unit){click=l};fun performClick(){click?.invoke(this)}
 fun setBackgroundColor(c:Int){};fun setPadding(l:Int,t:Int,r:Int,b:Int){padding=intArrayOf(l,t,r,b)}
 open fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){}
 fun resize(w:Int,h:Int){val ow=width;val oh=height;width=w;height=h;onSizeChanged(w,h,ow,oh)}
 companion object {const val VISIBLE=0;const val INVISIBLE=4;const val OVER_SCROLL_NEVER=2}
}
open class ViewGroup(c:Context):View(c) {
 val children=mutableListOf<View>();val childCount get()=children.size
 open class LayoutParams(var width:Int,var height:Int)
 fun getChildAt(i:Int)=children[i];fun indexOfChild(v:View)=children.indexOf(v)
 fun addView(v:View,p:LayoutParams)=addView(v,children.size,p)
 fun addView(v:View,i:Int,p:LayoutParams){check(v.parent==null);children.add(i,v);v.parent=this;v.layoutParams=p}
 fun removeView(v:View){if(children.remove(v))v.parent=null}
}
class ViewTreeObserver {
 var isAlive=true;val listeners=mutableListOf<OnPreDrawListener>();var adds=0;var removes=0
 fun interface OnPreDrawListener {fun onPreDraw():Boolean}
 fun addOnPreDrawListener(l:OnPreDrawListener){listeners+=l;adds++}
 fun removeOnPreDrawListener(l:OnPreDrawListener){check(listeners.remove(l));removes++}
 fun draw(){listeners.toList().forEach{check(it.onPreDraw())}}
 fun interface OnWindowFocusChangeListener {fun onWindowFocusChanged(hasFocus:Boolean)}
 val focusListeners=mutableListOf<OnWindowFocusChangeListener>()
 fun addOnWindowFocusChangeListener(l:OnWindowFocusChangeListener){focusListeners+=l}
 fun removeOnWindowFocusChangeListener(l:OnWindowFocusChangeListener){focusListeners.remove(l)}
 fun dispatchWindowFocusChanged(value:Boolean){focusListeners.toList().forEach{it.onWindowFocusChanged(value)}}
}
class Window(context:Context){val decorView=View(context)}
object Gravity {const val CENTER_VERTICAL=16}
''',
'Widget.kt': r'''package android.widget
import android.content.Context
import android.view.*
open class FrameLayout(c:Context):ViewGroup(c)
open class LinearLayout(c:Context):ViewGroup(c) {
 var orientation=HORIZONTAL;var isBaselineAligned=true;var gravity=0
 class LayoutParams(w:Int,h:Int):ViewGroup.LayoutParams(w,h){var marginEnd=0;var weight=0f;var topMargin=0}
 companion object {const val VERTICAL=1;const val HORIZONTAL=0}
}
open class HorizontalScrollView(c:Context):FrameLayout(c){var isHorizontalScrollBarEnabled=true}
class Button(c:Context):View(c){var text="";var textSize=0f;var isAllCaps=true;var minHeight=0;var minWidth=0;fun setTextColor(c:Int){}}
class Toast {fun show(){shows++};companion object{const val LENGTH_SHORT=0;var shows=0;fun makeText(c:Context,s:String,d:Int)=Toast()}}
''',
'Input.kt': r'''package lz5
interface i {fun i():android.view.View;fun p():android.view.View}
''',
'Native.kt': r'''package com.tencent.mm.pluginsdk.ui.chat
import android.content.Context
import android.widget.*
class ChatFooter(c:Context):FrameLayout(c) {
 val nativeOutline=android.view.ViewOutlineProvider()
  val input=android.view.View(c).apply{id=0x7f0a0f9b}
  val inputSurface=LinearLayout(c).apply{id=0x7f0a1c6b;outlineProvider=nativeOutline}
  val nativeVoiceOutline=android.view.ViewOutlineProvider()
  val voiceInput=Button(c).apply{id=0x7f0a71e4;outlineProvider=nativeVoiceOutline}
  val nativeTranscribeOutline=android.view.ViewOutlineProvider()
  val transcribeInput=android.view.View(c).apply{id=0x7f0a10c2;outlineProvider=nativeTranscribeOutline}
  init {inputSurface.addView(input,android.view.ViewGroup.LayoutParams(300,44));for(v in listOf(inputSurface,voiceInput,transcribeInput))addView(v,android.view.ViewGroup.LayoutParams(300,44))}
  fun getToSendEt():lz5.i=object:lz5.i{override fun i():android.view.View=input;override fun p():android.view.View=input}
  fun getVoiceRcdBtn():android.view.View=voiceInput
  fun getV2TBtnLayout():android.view.View=transcribeInput
  @JvmField var d="alice";var attaches=0;var detaches=0;var usernames=0
 var beforeNative:(()->Unit)?=null;var nativeFailure:Throwable?=null
 fun onAttachedToWindow(){attaches++;beforeNative?.invoke();nativeFailure?.let{throw it};isAttachedToWindow=true}
 fun onDetachedFromWindow(){detaches++;beforeNative?.invoke();nativeFailure?.let{throw it};isAttachedToWindow=false}
 fun setUserName(s:String){usernames++;beforeNative?.invoke();nativeFailure?.let{throw it};d=s}
}
class ChattingScrollLayout(c:Context):LinearLayout(c)
class ChattingUILayout(c:Context):FrameLayout(c)
class MassSendLayout(c:Context):FrameLayout(c)
''',
'Account.kt': r'''package o61
class z1 {companion object {@JvmField var account="account-A";@JvmStatic fun u():String=account}}
''',
'Actions.kt': r'''package com.luckycry.blackearstud.xposed
import android.view.View
internal class ChatQuickActions80(loader:ClassLoader) {
 fun activate(footer:View,semantic:Int,stillCurrent:()->Boolean={true}):Boolean {
  if(!stillCurrent())return false
  calls+=footer to semantic;callback?.invoke();return result
 }
 companion object {val calls=mutableListOf<Pair<View,Int>>();var result=true;var callback:(()->Unit)?=null}
}
''',
}
api = r'''package io.github.libxposed.api;
import java.lang.reflect.Executable;import java.util.List;
public interface XposedInterface {
 HookBuilder hook(Executable method);
 interface HookBuilder {HookBuilder setId(String id);HookHandle intercept(Hooker h);}
 interface HookHandle {void unhook();}
 interface Hooker {Object intercept(Chain c)throws Throwable;}
 interface Chain {Object getThisObject();List<Object> getArgs();Object proceed()throws Throwable;}
}
'''
test = r'''package com.luckycry.blackearstud.xposed
import android.app.*
import android.content.*
import android.os.*
import android.view.*
import android.widget.*
import com.tencent.mm.pluginsdk.ui.chat.*
import com.luckycry.blackearstud.config.WechatThemeOptions
import com.luckycry.blackearstud.config.ChatQuickActionOptions
import com.luckycry.blackearstud.ui.ChatQuickActionChip
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.*
import java.lang.ref.WeakReference
private var checks=0
private fun ok(v:Boolean,label:String){check(v){"check ${checks+1}: $label"};checks++}
private class Prefs:SharedPreferences {
 var enabled=false;var fail=false;var failRegister=false;val listeners=mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()
 val strings=mutableMapOf<String,String?>();val stringReads=mutableListOf<String>()
 override fun getBoolean(key:String,defaultValue:Boolean):Boolean {check(key==WechatThemeOptions.KEY_CHAT_QUICK_BAR&&!defaultValue);if(fail)error("PRIVATE_PREFS");return enabled}
 override fun getString(key:String,defaultValue:String?):String? {check(key==ChatQuickActionOptions.KEY_PERSONAL||key==ChatQuickActionOptions.KEY_GROUP);check(defaultValue==null);stringReads+=key;if(fail)error("PRIVATE_PREFS");return strings[key]}
 override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){if(failRegister)error("PRIVATE_REGISTER");listeners+=l}
 override fun unregisterOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listeners.remove(l)}
 fun change(v:Boolean,key:String?=WechatThemeOptions.KEY_CHAT_QUICK_BAR){enabled=v;listeners.toList().forEach{it.onSharedPreferenceChanged(this,key)}}
 fun changeString(key:String,value:String?){strings[key]=value;listeners.toList().forEach{it.onSharedPreferenceChanged(this,key)}}
}
private class Engine:X {
 val hooks=linkedMapOf<Method,X.Hooker>();val ids=mutableListOf<String>();var attempts=0;var failAt=0;var unhooks=0
 override fun hook(method:Executable):X.HookBuilder=object:X.HookBuilder {
  override fun setId(id:String):X.HookBuilder {ids+=id;return this}
  override fun intercept(h:X.Hooker):X.HookHandle {attempts++;if(attempts==failAt)error("PRIVATE_INSTALL");val m=method as Method;hooks[m]=h;return object:X.HookHandle{override fun unhook(){unhooks++;hooks.remove(m)}}}
 }
}
private class Call(val footer:ChatFooter,val values:List<Any?>,val method:Method):X.Chain {
 var proceeds=0
 override fun getThisObject():Any=footer
 override fun getArgs():List<Any?> = values
 override fun proceed():Any? {proceeds++;try{return method.invoke(footer,*values.toTypedArray())}catch(e:InvocationTargetException){throw e.targetException}}
}
private class Fixture(val engine:Engine=Engine(),val prefs:Prefs=Prefs()) {
 val app=Application();val reports=mutableListOf<String>();val runtime=ChatQuickBarRuntime(engine,app,prefs){s,e->reports+=s+e?.stackTraceToString()}
 init {runtime.install(ClassLoader.getSystemClassLoader())}
 fun run(t:Tree,name:String,args:List<Any?> = emptyList()):Call {
  val m=engine.hooks.keys.single{it.name==name};val c=Call(t.footer,args,m);val result=engine.hooks.getValue(m).intercept(c)
  ok(c.proceeds==1&&result==null,"$name native proceeds once and void result preserved");return c
 }
 fun attach(t:Tree)=run(t,"onAttachedToWindow")
 fun detach(t:Tree)=run(t,"onDetachedFromWindow")
 fun rename(t:Tree,s:String)=run(t,"setUserName",listOf(s))
 fun enable(v:Boolean){prefs.change(v);Handler.drain()}
 fun throws(t:Tree,name:String,args:List<Any?> = emptyList()) {
  val e=IllegalStateException("PRIVATE_NATIVE");t.footer.nativeFailure=e
  val m=engine.hooks.keys.single{it.name==name};val c=Call(t.footer,args,m)
  try{engine.hooks.getValue(m).intercept(c);error("native exception swallowed")}catch(thrown:Throwable){ok(thrown===e&&c.proceeds==1,"$name native exception identity and once preserved")}
  t.footer.nativeFailure=null
 }
}
private class Tree(val owner:Activity=Activity(),context:Context=owner,kind:String="ordinary") {
 val root:ViewGroup=when(kind){"wrong"->FrameLayout(owner);"mass"->MassSendLayout(owner);else->ChattingUILayout(owner)}
 val parent=ChattingScrollLayout(owner);val footer=ChatFooter(context)
 val before=View(owner);val after=View(owner)
 val nativeParams=LinearLayout.LayoutParams(321,89).apply{weight=2.5f;topMargin=17}
 val beforeParams=LinearLayout.LayoutParams(11,22);val afterParams=LinearLayout.LayoutParams(33,44)
 init {root.id=0x7f0a0f8c;parent.id=0x7f0a10ba;parent.orientation=LinearLayout.VERTICAL;footer.id=0x7f0a4cbb
 root.addView(parent,ViewGroup.LayoutParams(-1,-1));parent.addView(before,beforeParams);parent.addView(footer,nativeParams);parent.addView(after,afterParams)}
 fun bars()=parent.children.filterIsInstance<HorizontalScrollView>()
 fun bar()=bars().single()
 fun button(title:String,bar:ViewGroup=bar()):Button {
  fun walk(v:View):List<Button> = if(v is Button)listOf(v) else if(v is ViewGroup)v.children.flatMap{walk(it)} else emptyList()
  return walk(bar).single{it.text==title}
 }
 fun click(title:String){SystemClock.tick();button(title).performClick()}
 fun labels():List<String>{
  fun walk(v:View):List<Button> = if(v is Button)listOf(v) else if(v is ViewGroup)v.children.flatMap{walk(it)} else emptyList()
  return walk(bar()).map{it.text}
 }
 fun clean()=bars().isEmpty()&&footer.viewTreeObserver.listeners.isEmpty()
 fun nativeIntact()=parent.children.filterNot{it is HorizontalScrollView}==listOf(before,footer,after)&&footer.layoutParams===nativeParams&&before.layoutParams===beforeParams&&after.layoutParams===afterParams&&nativeParams.width==321&&nativeParams.height==89&&nativeParams.weight==2.5f&&nativeParams.topMargin==17
}
private fun field(o:Any,n:String):Any?=o.javaClass.getDeclaredField(n).apply{isAccessible=true}.get(o)
private fun noDirectFooterCapture(callback:Any,footer:View):Boolean = callback.javaClass.declaredFields.filterNot{Modifier.isStatic(it.modifiers)}.all{it.isAccessible=true;it.get(callback)!==footer}
private fun assertNoDialogOrFocus(t:Tree,dialogs:Int,delayed:Int,focus:Int,label:String){
 ok(AlertDialog.created==0&&AlertDialog.all.size==dialogs&&AlertDialog.all.none{it.isShowing},"$label creates/shows no confirmation dialog")
 ok(Handler.pendingDelayed()==delayed&&Handler.queue.isEmpty(),"$label queues no confirmation/deadline work")
 ok(t.owner.window.decorView.viewTreeObserver.focusListeners.size==focus,"$label adds no focus handoff listener")
}
private fun immediate(t:Tree,title:String,semantic:Int){
 val before=ChatQuickActions80.calls.size;val dialogs=AlertDialog.all.size;val delayed=Handler.pendingDelayed();val focus=t.owner.window.decorView.viewTreeObserver.focusListeners.size
 t.click(title)
 ok(ChatQuickActions80.calls.size==before+1&&ChatQuickActions80.calls.last()==t.footer to semantic,"$title immediately dispatches inert native semantic $semantic once")
 assertNoDialogOrFocus(t,dialogs,delayed,focus,title)
}
fun main(){
 val f=Fixture();val t=Tree()
 ok(f.engine.hooks.size==3&&f.prefs.listeners.size==1&&f.app.registerCalls==1&&f.app.lifecycleCallbacks.size==1,"three hooks, settings and owner-lifecycle callback registered")
 ok(f.engine.ids==listOf("onAttachedToWindow","onDetachedFromWindow","setUserName").map{"blackearstud.chat.quick_bar.$it"},"stable scoped hook IDs")
 f.runtime.install(ClassLoader.getSystemClassLoader());ok(f.engine.attempts==3&&f.app.registerCalls==1&&f.app.lifecycleCallbacks.size==1,"install and lifecycle registration are idempotent")
 f.attach(t);ok(t.footer.attaches==1&&t.clean(),"disabled native attach does not insert row")
 ok(t.footer.inputSurface.outlineProvider!==t.footer.nativeOutline&&t.footer.inputSurface.clipToOutline,"background-bearing text input parent clipped without drawable replacement")
 ok(t.footer.voiceInput.outlineProvider!==t.footer.nativeVoiceOutline&&t.footer.voiceInput.clipToOutline&&t.footer.transcribeInput.outlineProvider===t.footer.nativeTranscribeOutline&&!t.footer.transcribeInput.clipToOutline,"central hold-record button clipped; auxiliary V2T controls untouched")
 f.prefs.change(true);ok(t.clean()&&Handler.queue.size==1,"enable work is queued, not inline")
 Handler.drain();ok(t.bars().size==1,"enable binds already-attached footer")
 ok(t.parent.children==listOf(t.before,t.bar(),t.footer,t.after),"own row is adjacent before native footer")
 ok(t.nativeIntact(),"native hierarchy identities/layout params stay intact")
 ok(t.bar().layoutParams?.height==-2&&t.bar().layoutParams?.width==-1&&t.bar().minimumHeight==48,"owned capsule row wraps content and respects min height")
 val row=t.bar().children.single() as LinearLayout
 ok(!row.isBaselineAligned&&row.gravity==android.view.Gravity.CENTER_VERTICAL,"owned capsules use center-vertical geometry, not TextView baseline offsets")
 ok(t.parent.isBaselineAligned&&t.parent.gravity==0,"native composer parent baseline/gravity remain untouched")
 ok(row.children.size==4&&t.labels()==listOf("相册","拍摄","语音视频","文件"),"four default actions display with one unified call item")
 ok(row.children.all{it.layoutParams?.width==ChatQuickActionChip.slotWidth(320,1f)},"four default cells use equal viewport-sized slots")
 t.bar().resize(480,48)
 ok(row.children.all{it.layoutParams?.width==ChatQuickActionChip.slotWidth(480,1f)},"rotation/viewport resize updates every cell width")
 ok(f.prefs.stringReads.last()==ChatQuickActionOptions.KEY_PERSONAL,"personal footer reads only personal preference")
 val bar=t.bar();val listener=t.footer.viewTreeObserver.listeners.single();f.attach(t)
 ok(t.bar()===bar&&t.footer.viewTreeObserver.listeners.single()===listener,"repeated attach deduplicates bar/predraw")
 ok(noDirectFooterCapture(listener,t.footer),"predraw captures no strong footer")
 for(button in row.children.filterIsInstance<Button>())ok(noDirectFooterCapture(button.click!!,t.footer),"${button.text} listener captures no strong footer")
 val binding=(field(f.runtime,"bindings") as Map<*,*>).values.single()!!
 for(name in listOf("parent","bar","owner"))ok(field(binding,name) is WeakReference<*>,"binding $name is weak")
 ok(field(f.runtime,"bindings") is java.util.WeakHashMap<*,*>&&field(f.runtime,"observed") is java.util.WeakHashMap<*,*>,"footer indexes use weak keys")
 val start=ChatQuickActions80.calls.size;t.click("相册")
 ok(ChatQuickActions80.calls.size==start+1&&ChatQuickActions80.calls.last()==t.footer to 0,"album action invokes inert native semantic once")
 val duplicate=ChatQuickActions80.calls.size;t.button("相册").performClick();ok(ChatQuickActions80.calls.size==duplicate,"rapid duplicate is throttled")
 immediate(t,"拍摄",1);immediate(t,"文件",20);immediate(t,"语音视频",2)
 val legacyPersonal=ChatQuickActionOptions.read(ChatQuickActionOptions.Kind.PERSONAL,"20,4,2,0")
 ok(legacyPersonal==listOf(20,2,0),"legacy semantic4 becomes one semantic2 at first old-call position")
 f.prefs.changeString(ChatQuickActionOptions.KEY_PERSONAL,"22,6,12,16,20,0,1,2,4")
 val stale=t.button("相册");val beforeOrder=ChatQuickActions80.calls.size;stale.performClick()
 ok(ChatQuickActions80.calls.size==beforeOrder,"old rows reject changed config before queued refresh")
 ok(Handler.queue.size==1,"personal config change queues one refresh");Handler.drain()
 ok(t.labels()==listOf("音乐","位置","收藏","个人名片","文件","相册","拍摄","语音视频"),"legacy alias leaves exactly one unified personal call row")
 immediate(t,"语音视频",2)
 for((title,id) in listOf("位置" to 6,"收藏" to 12,"个人名片" to 16,"音乐" to 22))immediate(t,title,id)
 f.prefs.changeString(ChatQuickActionOptions.KEY_PERSONAL,null);Handler.drain()
 ok(t.labels()==listOf("相册","拍摄","语音视频","文件"),"missing personal config returns four defaults")
 f.prefs.changeString(ChatQuickActionOptions.KEY_PERSONAL,"-");Handler.drain();ok(t.clean(),"explicit empty setting removes row")
 for(raw in listOf("","00","0,0","3","3,4","6,99","0,,1","-1"," ","1,")){
  f.prefs.changeString(ChatQuickActionOptions.KEY_PERSONAL,raw);Handler.drain();ok(t.clean(),"malformed personalized value $raw fails closed")
 }
 f.prefs.changeString(ChatQuickActionOptions.KEY_PERSONAL,null);Handler.drain()
 t.owner.focused=false;val unfocusedBefore=ChatQuickActions80.calls.size;val dialogs=AlertDialog.all.size;t.click("语音视频")
 ok(ChatQuickActions80.calls.size==unfocusedBefore,"unfocused host rejects click");assertNoDialogOrFocus(t,dialogs,0,0,"unfocused call")
 t.owner.focused=true;immediate(t,"语音视频",2)
 // Group single-call defaults are semantic2; distinct MultiTalk3 can be explicitly configured.
 val group=Tree();group.footer.d="room@chatroom";f.prefs.changeString(ChatQuickActionOptions.KEY_GROUP,null);Handler.drain();f.attach(group)
 ok(f.prefs.stringReads.last()==ChatQuickActionOptions.KEY_GROUP,"group footer reads only group preference")
 ok(group.labels()==listOf("相册","拍摄","语音视频","文件"),"group default shows one unified chooser rather than duplicate call entries")
 immediate(group,"语音视频",2)
 f.prefs.changeString(ChatQuickActionOptions.KEY_GROUP,"3,20,0,2");Handler.drain()
 ok(group.labels()==listOf("语音通话","文件","相册","语音视频"),"optional MultiTalk remains distinct from the unified chooser")
 immediate(group,"语音通话",3);immediate(group,"语音视频",2)
 f.prefs.changeString(ChatQuickActionOptions.KEY_GROUP,"22,6,12,16,3,20,0,2");Handler.drain()
 for((title,id) in listOf("位置" to 6,"收藏" to 12,"个人名片" to 16,"音乐" to 22))immediate(group,title,id)
 f.prefs.changeString(ChatQuickActionOptions.KEY_GROUP,"4");Handler.drain();ok(group.clean(),"personal-only semantic4 stays invalid in group config")
 f.prefs.changeString(ChatQuickActionOptions.KEY_GROUP,null);Handler.drain();f.detach(group);ok(group.clean(),"group detach releases only owned row/listener")
 // Click guards remain active even with no dialog: stale order, session/account, hidden window, or disabled feature.
 val beforeAccount=ChatQuickActions80.calls.size;o61.z1.account="account-B";val dialogsBefore=AlertDialog.all.size;t.click("语音视频")
 ok(ChatQuickActions80.calls.size==beforeAccount,"account change blocks action before queued refresh");assertNoDialogOrFocus(t,dialogsBefore,0,0,"stale account")
 t.footer.viewTreeObserver.draw();Handler.drain();f.attach(t);ok(t.bars().size==1,"new account can bind again")
 t.owner.focused=false;val hiddenBefore=ChatQuickActions80.calls.size;t.click("相册")
 ok(ChatQuickActions80.calls.size==hiddenBefore,"unfocused user still receives no action");t.owner.focused=true
 t.footer.translationY=12f;t.footer.viewTreeObserver.draw();val translated=ChatQuickActions80.calls.size;t.click("语音视频")
 ok(ChatQuickActions80.calls.size==translated&&t.bar().visibility==View.INVISIBLE,"translated composer rejects calls and hides its bar")
 t.footer.translationY=0f;t.footer.isShown=false;t.footer.viewTreeObserver.draw();ok(t.bar().visibility==View.INVISIBLE,"hidden composer hides bar")
 val noShown=ChatQuickActions80.calls.size;t.click("语音视频");ok(ChatQuickActions80.calls.size==noShown,"hidden composer rejects direct risky action")
 t.footer.isShown=true;t.footer.viewTreeObserver.draw();ok(t.bar().visibility==View.VISIBLE,"visible composer restores bar")
 val oldId=t.footer.id;t.footer.id=1;val badIdCalls=ChatQuickActions80.calls.size;t.click("语音视频")
 ok(ChatQuickActions80.calls.size==badIdCalls,"changed footer ID rejects direct risky click before predraw");t.footer.id=oldId
 // Owner lifecycle registration stays present but direct actions never wait for a lifecycle/focus event.
 for((state,leave) in listOf<Pair<String,(Activity)->Unit>>("paused" to f.app::paused,"stopped" to f.app::stopped)){
  val beforeLifecycle=ChatQuickActions80.calls.size;leave(t.owner);t.click("语音视频")
  ok(ChatQuickActions80.calls.size==beforeLifecycle,"$state unfocused owner rejects direct call")
  assertNoDialogOrFocus(t,AlertDialog.all.size,0,0,state)
  f.app.resumed(t.owner);t.owner.focused=true;Handler.drain()
  ok(ChatQuickActions80.calls.size==beforeLifecycle,"$state lifecycle/focus return cannot dispatch without another click")
  immediate(t,"语音视频",2)
 }
 val beforeOther=ChatQuickActions80.calls.size;f.app.paused(Activity());Handler.drain()
 ok(ChatQuickActions80.calls.size==beforeOther&&t.owner.focused,"unrelated owner lifecycle neither dispatches nor unfocuses live owner")
 val destroyed=Tree();f.attach(destroyed);val destroyedButton=destroyed.button("语音视频");val destroyedBefore=ChatQuickActions80.calls.size;f.app.destroyed(destroyed.owner);SystemClock.tick();destroyedButton.performClick()
 ok(ChatQuickActions80.calls.size==destroyedBefore,"destroyed owner rejects direct risky click even if fake focus stays true");f.detach(destroyed)
 ChatQuickActions80.result=false;immediate(t,"语音视频",2);ChatQuickActions80.result=true
 val reentry=ChatQuickActions80.calls.size;ChatQuickActions80.callback={t.click("语音视频")};immediate(t,"语音视频",2);ChatQuickActions80.callback=null
 ok(ChatQuickActions80.calls.size==reentry+1,"inert native callback reentry is blocked by binding busy guard")
 val thrownBefore=ChatQuickActions80.calls.size;val throwDialogs=AlertDialog.all.size
 ChatQuickActions80.callback={error("PRIVATE_ACTIVATE")};t.click("语音视频");ChatQuickActions80.callback=null
 ok(ChatQuickActions80.calls.size==thrownBefore+1,"native outcome exception does not trigger retry or fallback")
 assertNoDialogOrFocus(t,throwDialogs,0,0,"native outcome unknown")
 val old=t.button("相册");val oldBar=t.bar();f.rename(t,"bob")
 ok(t.footer.d=="bob"&&t.bar()!==oldBar&&t.nativeIntact(),"rename clears then rebinds for new talker")
 val afterRename=ChatQuickActions80.calls.size;old.performClick();ok(ChatQuickActions80.calls.size==afterRename,"recycled button cannot target renamed talker")
 immediate(t,"语音视频",2)
 f.prefs.change(false);val disabled=ChatQuickActions80.calls.size;t.click("相册")
 ok(ChatQuickActions80.calls.size==disabled,"feature disabled blocks click before queued cleanup");Handler.drain();ok(t.clean(),"disable removes row and predraw")
 f.enable(true);ok(t.bars().size==1,"re-enable rebinds still-live composer")
 f.throws(t,"setUserName",listOf("charlie"));ok(t.clean()&&t.footer.d=="bob","throwing rename fails closed")
 f.attach(t);f.throws(t,"onDetachedFromWindow");ok(t.clean(),"throwing detach remains cleared")
 f.attach(t);f.detach(t);ok(t.clean()&&!t.footer.isAttachedToWindow&&t.nativeIntact(),"detach never modifies sibling or native params")
 ok(t.footer.inputSurface.outlineProvider===t.footer.nativeOutline&&!t.footer.inputSurface.clipToOutline,"detach restores only our exact input outline and clip state")
  ok(t.footer.voiceInput.outlineProvider===t.footer.nativeVoiceOutline&&!t.footer.voiceInput.clipToOutline&&t.footer.transcribeInput.outlineProvider===t.footer.nativeTranscribeOutline&&!t.footer.transcribeInput.clipToOutline,"detach restores hold-record button and never modifies auxiliary V2T controls")
 f.enable(false);f.enable(true);ok(t.clean(),"detached footer is not resurrected by feature toggle")
 val throwAttach=Tree();f.throws(throwAttach,"onAttachedToWindow");ok(throwAttach.clean(),"throwing attach never mounts")
 val offMain=Tree();Looper.current=null;f.attach(offMain);ok(offMain.clean(),"off-main attach leaves host alone");Looper.current=Looper.getMainLooper()
 for(kind in listOf("wrong","mass")){val bad=Tree(kind=kind);f.attach(bad);ok(bad.clean()&&bad.nativeIntact(),"$kind root rejected despite copied IDs")}
 for(which in listOf("root","parent","footer","horizontal")){
  val bad=Tree();when(which){"root"->bad.root.id=1;"parent"->bad.parent.id=1;"footer"->bad.footer.id=1;else->bad.parent.orientation=LinearLayout.HORIZONTAL}
  f.attach(bad);ok(bad.clean(),"bad $which rejects row insertion")
 }
 for(context in listOf<Context>(Application(),Activity().apply{isFinishing=true},Activity().apply{isDestroyed=true})){
  val bad=Tree(context=context);f.attach(bad);ok(bad.clean(),"unusable Activity context refuses mount")
 }
 val wrappedOwner=Activity();val wrapped=Tree(wrappedOwner,ContextWrapper(ContextWrapper(wrappedOwner)));f.attach(wrapped)
 ok(wrapped.bars().size==1,"wrapped live Activity binds");f.detach(wrapped)
 val prefBad=Tree();f.attach(prefBad);val prefButton=prefBad.button("相册");val beforePref=ChatQuickActions80.calls.size
 f.prefs.fail=true;SystemClock.tick();prefButton.performClick();prefBad.footer.viewTreeObserver.draw();Handler.drain()
 ok(prefBad.clean()&&ChatQuickActions80.calls.size==beforePref,"settings read failure rejects action");f.prefs.fail=false;f.detach(prefBad)
 for(failAt in 1..3){val e=Engine().apply{this.failAt=failAt};val bad=Fixture(e)
  ok(e.hooks.isEmpty()&&e.unhooks==failAt-1&&bad.prefs.listeners.isEmpty(),"partial Xposed install rollback $failAt")
  e.failAt=0;bad.runtime.install(ClassLoader.getSystemClassLoader());ok(e.hooks.size==3,"install retry $failAt")
 }
 // Actual outline geometry and native-state preservation; all widgets remain substitutes.
 val visual=Tree();val originalBackground=Any();val voiceBackground=Any()
 visual.footer.inputSurface.background=originalBackground;visual.footer.voiceInput.background=voiceBackground
 visual.footer.voiceInput.text="可按住 转文字";val nativeVoiceClick:(View)->Unit={}
 visual.footer.voiceInput.setOnClickListener(nativeVoiceClick);visual.footer.inputSurface.setPadding(7,8,9,10)
 f.attach(visual)
 val outlineProvider=visual.footer.inputSurface.outlineProvider!!
 val outline=android.graphics.Outline();visual.footer.inputSurface.resize(300,44);outlineProvider.getOutline(visual.footer.inputSurface,outline)
 ok(outline.rounds==1&&outline.radius==18f&&outline.lastRect.contentEquals(intArrayOf(0,0,300,44)),"actual central surface clips to its full-size native 18dp outline")
 visual.footer.inputSurface.resize(100,6);outlineProvider.getOutline(visual.footer.inputSurface,outline)
 ok(outline.radius==3f,"outline radius is capped by half the smallest actual native dimension")
 visual.footer.inputSurface.resize(0,0);outlineProvider.getOutline(visual.footer.inputSurface,outline)
 ok(outline.clears==1,"unmeasured view uses empty outline without invalid bounds")
 ok(visual.footer.inputSurface.background===originalBackground&&visual.footer.voiceInput.background===voiceBackground,"native stateful drawable identities remain intact")
 ok(visual.footer.voiceInput.text=="可按住 转文字"&&visual.footer.voiceInput.click===nativeVoiceClick&&visual.footer.inputSurface.padding.contentEquals(intArrayOf(7,8,9,10)),"native placeholder, callback and padding remain intact")
 f.attach(visual);ok(visual.footer.inputSurface.outlineProvider===outlineProvider,"duplicate bind does not stack outline providers")
 val replacement=android.view.ViewOutlineProvider();visual.footer.inputSurface.outlineProvider=replacement;visual.footer.inputSurface.clipToOutline=false
 f.detach(visual)
 ok(visual.footer.inputSurface.outlineProvider===replacement&&!visual.footer.inputSurface.clipToOutline,"detach respects a later native outline replacement")
 ok(visual.footer.voiceInput.outlineProvider===visual.footer.nativeVoiceOutline&&!visual.footer.voiceInput.clipToOutline,"detach restores the still-owned voice surface")
 val unknownVisual=Tree();unknownVisual.footer.inputSurface.id=1;unknownVisual.footer.voiceInput.id=2;f.attach(unknownVisual)
 ok(unknownVisual.footer.inputSurface.outlineProvider===unknownVisual.footer.nativeOutline&&unknownVisual.footer.voiceInput.outlineProvider===unknownVisual.footer.nativeVoiceOutline,"mismatched central IDs receive no speculative clipping");f.detach(unknownVisual)
 f.enable(false);val offVisual=Tree();f.attach(offVisual);f.app.destroyed(offVisual.owner)
 ok(offVisual.footer.inputSurface.outlineProvider===offVisual.footer.nativeOutline&&!offVisual.footer.inputSurface.clipToOutline&&offVisual.footer.voiceInput.outlineProvider===offVisual.footer.nativeVoiceOutline,"destroyed owner restores corners even with no quickbar binding")
 f.detach(offVisual);f.enable(true)
 ok(f.reports.none{it.contains("PRIVATE_")},"host/native private exceptions do not escape logs")
 ok(AlertDialog.created==0&&AlertDialog.all.isEmpty()&&Handler.pendingDelayed()==0&&Handler.queue.isEmpty(),"all risky and ordinary calls create no dialog or delayed confirmation work")
 ok(t.owner.window.decorView.viewTreeObserver.focusListeners.isEmpty(),"no activity focus handoff listener remains")
 println("PASS $checks actual ChatQuickBarRuntime JVM assertions: direct no-dialog dispatch; native actions count-only")
}
'''

stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
annotations = jar('org.jetbrains', 'annotations', '13.0')
compiler = [jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'),
            stdlib, annotations,
            jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
            jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]
with tempfile.TemporaryDirectory(prefix='blackearstud-chat-quick-runtime-') as tmp:
    work = Path(tmp)
    classes = work / 'classes'
    classes.mkdir()
    api_file = work / 'XposedInterface.java'
    api_file.write_text(api)
    subprocess.run(['javac', '-d', str(classes), str(api_file)], check=True)
    sources = []
    for name, text in {**stubs, 'RuntimeTest.kt': test}.items():
        target = work / name
        target.write_text(text)
        sources.append(str(target))
    cp = ':'.join([str(classes), stdlib, annotations])
    subprocess.run(['java', '-cp', ':'.join(compiler),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '21',
                    '-classpath', cp, '-d', str(classes),
                    str(actual), str(options), str(action_options), *sources], check=True)
    subprocess.run(['java', '-cp', cp,
                    'com.luckycry.blackearstud.xposed.RuntimeTestKt'], check=True)

# Auxiliary source contracts, not a replacement for execution above. These avoid
# relying on nondeterministic System.gc() to assert collection on this JVM.
text = actual.read_text()
for required in ('WeakHashMap<View,Boolean>', 'WeakHashMap<View,Binding>',
                 'WeakReference(footer)', 'WeakReference(parent)',
                 'WeakReference(bar)', 'WeakReference(owner)'):
    assert required in text, required
binding_body = text.split('private class Binding(', 1)[1].split('private val main=', 1)[0]
assert 'val footer:' not in binding_body and 'var footer:' not in binding_body
print('PASS 7 auxiliary weak-ownership source contracts')
print('BOUNDARY: actual runtime/options compiled; Android lifecycle/view/dialog/Handler and libxposed are JVM fakes.')
print('BOUNDARY: native actions are count-only ChatQuickActions80 stub; not native adapter/permission integration.')
print('BOUNDARY: no device, WeChat, rendering/layout measurement, actual GC proof, message send or call; no Gradle.')
