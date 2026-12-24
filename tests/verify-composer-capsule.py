#!/usr/bin/env python3
"""Compile the exact composer runtime/options and exercise overlay ownership on JVM fakes.

No Gradle, device, WeChat, network, message send, or real native action is used.
--target generated reads the effective generated namespace sources byte-for-byte;
--target overlay reads the runtime template plus the actual reviewed option overlay.
Android view/overlay/geometry/predraw/listener and host-action APIs are inert test doubles.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ENV = Path('/root/workspace/blackearstud-build-env')
HOSTS = ('v8080', 'v8081')
CONTRACTS = {
    'v8080': dict(inputPackage='nu5', inputMethod='k', root='0x7f0a0f6e', parent='0x7f0a109a', footer='0x7f0a4be6',
                  edit='0x7f0a0f7d', surface='0x7f0a1c3e', voice='0x7f0a7053'),
    'v8081': dict(inputPackage='lz5', inputMethod='p', root='0x7f0a0f8c', parent='0x7f0a10ba', footer='0x7f0a4cbb',
                  edit='0x7f0a0f9b', surface='0x7f0a1c6b', voice='0x7f0a71e4'),
}
BASE = 'com.luckycry.blackearstud'


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run(command):
    proc = subprocess.run(list(map(str, command)), text=True, stdout=subprocess.PIPE,
                         stderr=subprocess.STDOUT)
    print(proc.stdout, end='', flush=True)
    proc.check_returncode()
    return proc.stdout


def literal_assignment(path, name):
    tree = ast.parse(path.read_text(), filename=str(path))
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == name for t in node.targets):
            return ast.literal_eval(node.value)
    raise AssertionError(f'missing literal {name} in {path}')


def replace_once(text, old, new, label):
    if text.count(old) != 1:
        raise AssertionError(f'fixture patch expected one {label}, found {text.count(old)}')
    return text.replace(old, new)


def fixture_stubs(label, generated):
    # Read only the existing runner's literal Android/libxposed fixture; never import or execute it.
    source = ROOT / 'engines' / label / 'tests/verify-chat-quick-runtime.py'
    contract = CONTRACTS[label]
    stubs = literal_assignment(source, 'stubs')
    namespace = BASE + ('.' + label if generated else '')
    stubs = {name: text.replace(BASE, namespace) for name, text in stubs.items()}

    stubs['Os.kt'] = replace_once(
        stubs['Os.kt'], 'class Bundle',
        'class Bundle {private val values=mutableMapOf<String,Any?>();'
        'fun putString(key:String,value:String?){values[key]=value};fun putInt(key:String,value:Int){values[key]=value};'
        'fun get(key:String):Any?=values[key];fun containsKey(key:String)=values.containsKey(key)}',
        'Bundle methods')
    stubs['Resources.kt'] = replace_once(
        stubs['Resources.kt'],
        'class Configuration {var uiMode=0;companion object {const val UI_MODE_NIGHT_MASK=48;const val UI_MODE_NIGHT_YES=32}}',
        'class Configuration {var uiMode=0;companion object {const val UI_MODE_NIGHT_MASK=48;const val UI_MODE_NIGHT_YES=32}}\n'
        'class ColorStateList(val defaultColor:Int){companion object{fun valueOf(color:Int)=ColorStateList(color)}}',
        'ColorStateList fixture')

    drawable = '''package android.graphics.drawable
import android.graphics.Canvas
class DrawableBounds(var left:Int=0,var top:Int=0,var right:Int=0,var bottom:Int=0) {
 fun width()=right-left;fun height()=bottom-top
 fun set(l:Int,t:Int,r:Int,b:Int){left=l;top=t;right=r;bottom=b}
 fun set(other:DrawableBounds){set(other.left,other.top,other.right,other.bottom)}
 fun contentEquals(values:IntArray)=left==values[0]&&top==values[1]&&right==values[2]&&bottom==values[3]
 operator fun get(index:Int)=when(index){0->left;1->top;2->right;3->bottom;else->error("bounds index")}
 fun copyOf()=intArrayOf(left,top,right,bottom)
}
open class Drawable {
 var callback:Any?=null;var bounds=DrawableBounds();var alpha=255;var isVisible=true
 var state=intArrayOf();var level=0;var layoutDirection=0;var padding=intArrayOf(0,0,0,0)
 fun setBounds(l:Int,t:Int,r:Int,b:Int){bounds.set(l,t,r,b)}
 fun setVisible(value:Boolean,restart:Boolean):Boolean {val changed=isVisible!=value;isVisible=value;return changed}
 open fun setState(value:IntArray):Boolean{state=value;return true}
 open fun setLevel(value:Int):Boolean{level=value;return true}
 open fun setLayoutDirection(value:Int):Boolean{layoutDirection=value;return true}
 open fun invalidateSelf(){}
 open fun draw(canvas:Canvas){}
}
open class DrawableWrapper(drawable:Drawable?):Drawable() {
 private var delegate:Drawable?=null
 var drawable:Drawable?
  get()=delegate
  set(value){
   delegate?.let{if(it.callback===this)it.callback=null}
   delegate=value
   if(value!=null){
    value.callback=this;value.state=state;value.level=level
    value.bounds.set(bounds);value.layoutDirection=layoutDirection
    value.setVisible(isVisible,false)
   }
  }
 init{this.drawable=drawable}
 override fun draw(canvas:Canvas){delegate?.draw(canvas)}
}
class GradientDrawable:Drawable() {
 var cornerRadius=0f;var fillColor=0;var strokeWidth=0;var strokeColor=0
 fun setColor(c:Int){fillColor=c};fun setStroke(width:Int,color:Int){strokeWidth=width;strokeColor=color}
}
'''
    stubs['Drawable.kt'] = drawable
    stubs['Graphics.kt'] = '''package android.graphics
 object Color {const val TRANSPARENT=0;const val WHITE=-1;fun parseColor(value:String):Int{val raw=value.removePrefix("#");return (0xff000000L or raw.toLong(16)).toInt()}}
class Outline {var rounds=0;var clears=0;var lastRect=intArrayOf();var radius=0f;fun setEmpty(){clears++};fun setRoundRect(l:Int,t:Int,r:Int,b:Int,radius:Float){rounds++;lastRect=intArrayOf(l,t,r,b);this.radius=radius}}
class Rect
class RectF(var left:Float=0f,var top:Float=0f,var right:Float=0f,var bottom:Float=0f){
 fun set(l:Float,t:Float,r:Float,b:Float){left=l;top=t;right=r;bottom=b}
}
class Path {
 enum class Direction{CW,CCW}
 fun rewind(){};fun addRoundRect(rect:RectF,rx:Float,ry:Float,direction:Direction){}
}
class Canvas {fun save():Int=0;fun clipPath(path:Path):Boolean=true;fun restoreToCount(count:Int){}}
'''

    view = stubs['View.kt']
    view = replace_once(view, 'open class ViewOutlineProvider',
        '''class ViewOverlay {
 val drawables=mutableListOf<android.graphics.drawable.Drawable>()
 val added=mutableListOf<android.graphics.drawable.Drawable>();val removed=mutableListOf<android.graphics.drawable.Drawable>()
 var failAdd=false
 fun add(drawable:android.graphics.drawable.Drawable){if(failAdd)error("INERT_OVERLAY_ADD_FAILURE");drawables+=drawable;added+=drawable}
 fun remove(drawable:android.graphics.drawable.Drawable){drawables.remove(drawable);removed+=drawable}
}
open class ViewOutlineProvider''', 'ViewOverlay fixture')
    view = replace_once(view, '  fun interface OnClickListener {fun onClick(view:View)}',
        '''  fun interface OnClickListener {fun onClick(view:View)}
  fun interface OnLayoutChangeListener {fun onLayoutChange(v:View,left:Int,top:Int,right:Int,bottom:Int,oldLeft:Int,oldTop:Int,oldRight:Int,oldBottom:Int)}''',
        'layout-listener interface')
    view = replace_once(view,
        'fun invalidateOutline(){outlineInvalidations++}\n var background:Any?=null;var overScrollMode=0;val viewTreeObserver=ViewTreeObserver()',
        '''  fun invalidateOutline(){outlineInvalidations++};var invalidations=0;fun invalidate(){invalidations++}
  private var backgroundValue:android.graphics.drawable.Drawable?=null
  var background:android.graphics.drawable.Drawable?
   get()=backgroundValue
   set(value){
    val previous=backgroundValue
    if(previous!=null&&previous.callback===this)previous.callback=null
    backgroundValue=value
    if(value!=null){
     value.callback=this;value.state=drawableState
     value.setVisible(visibility==VISIBLE,false);value.setBounds(0,0,width,height)
     setPadding(value.padding[0],value.padding[1],value.padding[2],value.padding[3])
    }
   }
  var overScrollMode=0;val viewTreeObserver=ViewTreeObserver()
  val overlay=ViewOverlay();val layoutListeners=mutableListOf<OnLayoutChangeListener>()
  var layoutListenerAdds=0;var layoutListenerRemoves=0;var touchListener:Any?=null
  var backgroundTintList:Any?=Any();var backgroundTintMode:Any?=Any();var drawableState=intArrayOf(1,2,3)
  var inputListener:Any?=Any();var focusListener:Any?=Any();var isEnabled=true''',
        'overlay/listener state')
    view = replace_once(view,
        'fun setOnClickListener(l:(View)->Unit){click=l};fun performClick(){click?.invoke(this)}',
        '''  fun setOnClickListener(l:(View)->Unit){click=l};fun performClick(){click?.invoke(this)}
  fun addOnLayoutChangeListener(l:OnLayoutChangeListener){layoutListeners+=l;layoutListenerAdds++}
  fun removeOnLayoutChangeListener(l:OnLayoutChangeListener){if(layoutListeners.remove(l))layoutListenerRemoves++}''',
        'layout listener API')
    view = replace_once(view,
        'fun resize(w:Int,h:Int){val ow=width;val oh=height;width=w;height=h;onSizeChanged(w,h,ow,oh)}',
        '''  fun resize(w:Int,h:Int){val ow=width;val oh=height;width=w;height=h;onSizeChanged(w,h,ow,oh)
   layoutListeners.toList().forEach{it.onLayoutChange(this,0,0,w,h,0,0,ow,oh)}}''',
        'layout dispatch')
    view = replace_once(view,
        'companion object {const val VISIBLE=0;const val INVISIBLE=4;const val OVER_SCROLL_NEVER=2}',
        'companion object {const val VISIBLE=0;const val INVISIBLE=4;const val GONE=8;const val OVER_SCROLL_NEVER=2}',
        'GONE constant')
    view = replace_once(view,
        'var isAttachedToWindow=false;var isShown=true;var translationY=0f;',
        '''private var attachedOverride:Boolean?=null;private var shownOverride=true
  var isAttachedToWindow:Boolean
   get()=attachedOverride?:parent?.isAttachedToWindow?:false
   set(value){attachedOverride=value}
  var isShown:Boolean
   get()=shownOverride&&visibility==VISIBLE&&(parent?.isShown?:true)
   set(value){shownOverride=value}
  var left=0;var top=0;var scrollX=0;var scrollY=0;var translationX=0f;var translationY=0f
  val paddingLeft get()=padding[0];val paddingTop get()=padding[1]
  val paddingRight get()=padding[2];val paddingBottom get()=padding[3]
  var alpha=1f;var scaleX=1f;var scaleY=1f;var rotation=0f;var rotationX=0f;var rotationY=0f
  fun getLocationInWindow(location:IntArray){
   var x=left+translationX;var y=top+translationY;var node=parent
   while(node!=null){x+=node.left+node.translationX-node.scrollX;y+=node.top+node.translationY-node.scrollY;node=node.parent}
   location[0]=kotlin.math.round(x).toInt();location[1]=kotlin.math.round(y).toInt()
  }
  ''', 'typed geometry, attachment and ancestor visibility APIs')
    view = replace_once(view,
        'fun addOnPreDrawListener(l:OnPreDrawListener){listeners+=l;adds++}',
        'var failAdd=false;fun addOnPreDrawListener(l:OnPreDrawListener){if(failAdd)error("INERT_PREDRAW_ADD_FAILURE");listeners+=l;adds++}',
        'predraw registration failure fixture')
    stubs['View.kt'] = view
    stubs['Widget.kt'] += '''
open class TextView(c:Context):View(c) {
 var lineCount=1
 var hint:CharSequence?=null
 var hintTextColors=android.content.res.ColorStateList.valueOf(0xff777777.toInt())
 val currentHintTextColor get()=hintTextColors.defaultColor
 fun setHintTextColor(color:Int){hintTextColors=android.content.res.ColorStateList.valueOf(color)}
 fun setHintTextColor(colors:android.content.res.ColorStateList){hintTextColors=colors}
 val compoundPaddingLeft get()=paddingLeft
 val compoundPaddingRight get()=paddingRight
 val totalPaddingTop get()=paddingTop
 val totalPaddingBottom get()=paddingBottom
}
'''

    native = stubs['Native.kt']
    native = replace_once(native, 'import android.widget.*',
        'import android.widget.*\nimport android.view.View\n'
        'class NativeEdit(c:Context):TextView(c) {var text:Any=StringBuilder("unsent draft");'
        'var inputConnection:Any=Any();var inputType=147457;var imeOptions=4;var textColorState:Any=Any()}',
        'native edit input state')
    native = replace_once(native, 'val input=android.view.View(c).apply{id=' + contract['edit'] + '}',
        'val input=NativeEdit(c).apply{id=' + contract['edit'] + '}\n'
        '  val innerInput=TextView(c).apply{hint="可按住 转文字"}', 'native edit type')
    wrapper_type = contract['inputPackage'] + '.i'
    wrapper_body = ('object:' + wrapper_type + '{override fun i():android.view.View=innerInput;override fun ' +
                    contract['inputMethod'] + '():android.view.View=input}')
    native = replace_once(native,
        'fun getToSendEt():' + wrapper_type + '=object:' + wrapper_type +
        '{override fun i():android.view.View=input;override fun ' + contract['inputMethod'] + '():android.view.View=input}',
        '@JvmField val Q:' + wrapper_type + '=' + wrapper_body + ';fun getToSendEt():' + wrapper_type + '=Q',
        'persistent Q wrapper')
    native = replace_once(native,
        'val voiceInput=Button(c).apply{id=' + contract['voice'] + ';outlineProvider=nativeVoiceOutline}',
        'val voiceInput=Button(c).apply{id=' + contract['voice'] + ';outlineProvider=nativeVoiceOutline};@JvmField val p=voiceInput',
        'native p target identity')
    native = replace_once(native,
        'val inputSurface=LinearLayout(c).apply{id=' + contract['surface'] + ';outlineProvider=nativeOutline}',
        'val inputSurface=LinearLayout(c).apply{id=' + contract['surface'] + ';outlineProvider=nativeOutline}\n'
        '   val plusButton=Button(c).apply{id=0x7f0a7001;text="＋"}\n'
        '   val audioButton=Button(c).apply{id=0x7f0a7002;text="audio"}',
        'native Q/+p decoys')
    native = replace_once(native,
        'val transcribeInput=android.view.View(c).apply{id=0x7f0a10c2;outlineProvider=nativeTranscribeOutline}',
        '''   val transcribeInput=FrameLayout(c).apply{id=0x7f0a10c2;outlineProvider=nativeTranscribeOutline}
   val innerTranscribe=View(c).apply{id=0x7f0a7003}''',
        'transcribe decoy')
    native = replace_once(native,
        'init {inputSurface.addView(input,android.view.ViewGroup.LayoutParams(300,44));for(v in listOf(inputSurface,voiceInput,transcribeInput))addView(v,android.view.ViewGroup.LayoutParams(300,44))}',
        'init {inputSurface.addView(input,android.view.ViewGroup.LayoutParams(300,44));inputSurface.addView(innerInput,android.view.ViewGroup.LayoutParams(300,44));transcribeInput.addView(innerTranscribe,android.view.ViewGroup.LayoutParams(40,30));'
        'for(v in listOf(inputSurface,voiceInput,transcribeInput,plusButton,audioButton))addView(v,android.view.ViewGroup.LayoutParams(300,44))}',
        'native child tree')
    stubs['Native.kt'] = native
    return stubs


TEST = r'''package PACKAGE.xposed
import android.app.*
import android.content.*
import android.graphics.drawable.*
import android.os.*
import android.view.*
import android.widget.*
import com.tencent.mm.pluginsdk.ui.chat.*
import PACKAGE.config.*
import io.github.libxposed.api.XposedInterface as X
import java.lang.reflect.*

private var checks=0
private fun ok(value:Boolean,label:String){check(value){"check ${checks+1}: $label"};checks++}
private const val CAPSULE="composer_capsule_color"
private const val DEFAULT_CAPSULE="#BFC7D5"
private fun argb(rgb:String)=((0xFF000000L or rgb.toLong(16)).toInt())
private class Prefs:SharedPreferences {
 var quick=false;var corruptCapsuleType=false;val booleans=mutableMapOf<String,Boolean>()
 val strings=mutableMapOf<String,String?>()
 val listeners=mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()
 val reads=mutableListOf<String>()
 override fun getBoolean(key:String,defaultValue:Boolean):Boolean {
  if(key==WechatThemeOptions.KEY_CHAT_QUICK_BAR)return quick
  if(key==ComposerHintOptions.KEY_ENABLED)return booleans[key]?:defaultValue
  error("Unexpected boolean preference key")
 }
 override fun getString(key:String,defaultValue:String?):String? {
  reads+=key
  if(key==CAPSULE&&corruptCapsuleType)throw ClassCastException("INERT_PREFERENCE_TYPE")
  return if(strings.containsKey(key))strings[key] else defaultValue
 }
 override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listeners+=l}
 override fun unregisterOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listeners.remove(l)}
 fun setQuickBar(value:Boolean){quick=value;listeners.toList().forEach{it.onSharedPreferenceChanged(this,WechatThemeOptions.KEY_CHAT_QUICK_BAR)}}
 fun setColor(value:String?){strings[CAPSULE]=value;listeners.toList().forEach{it.onSharedPreferenceChanged(this,CAPSULE)}}
 fun setHintEnabled(value:Boolean){booleans[ComposerHintOptions.KEY_ENABLED]=value;listeners.toList().forEach{it.onSharedPreferenceChanged(this,ComposerHintOptions.KEY_ENABLED)}}
 fun setHintText(value:String){strings[ComposerHintOptions.KEY_TEXT]=value;listeners.toList().forEach{it.onSharedPreferenceChanged(this,ComposerHintOptions.KEY_TEXT)}}
 fun setHintColor(value:String){strings[ComposerHintOptions.KEY_COLOR]=value;listeners.toList().forEach{it.onSharedPreferenceChanged(this,ComposerHintOptions.KEY_COLOR)}}
}
private class Engine:X {
 val hooks=linkedMapOf<Method,X.Hooker>();val ids=mutableListOf<String>();var attempts=0;var failAt=0;var unhooks=0
 var afterFirstHook:((Method,X.Hooker)->Unit)?=null
 override fun hook(method:Executable):X.HookBuilder=object:X.HookBuilder {
  override fun setId(id:String):X.HookBuilder {ids+=id;return this}
  override fun intercept(h:X.Hooker):X.HookHandle {
   attempts++;if(attempts==failAt)error("INSTALL_FIXTURE_FAILURE")
   val m=method as Method;hooks[m]=h
   if(attempts==1)afterFirstHook?.invoke(m,h)
   return object:X.HookHandle{override fun unhook(){unhooks++;hooks.remove(m)}}
  }
 }
}
private class Call(val footer:ChatFooter,val values:List<Any?>,val method:Method):X.Chain {
 var proceeds=0
 override fun getThisObject():Any=footer
 override fun getArgs():List<Any?> = values
 override fun proceed():Any? {proceeds++;try{return method.invoke(footer,*values.toTypedArray())}catch(e:InvocationTargetException){throw e.targetException}}
}
private class Fixture(val prefs:Prefs=Prefs(),val engine:Engine=Engine()) {
 val app=Application();val reports=mutableListOf<String>()
 val runtime=ChatQuickBarRuntime(engine,app,prefs){stage,error->reports+=stage+":"+error?.javaClass?.name}
 init {runtime.install(ClassLoader.getSystemClassLoader())}
 fun invoke(tree:Tree,name:String,args:List<Any?> = emptyList()):Call {
  val method=engine.hooks.keys.single{it.name==name};val call=Call(tree.footer,args,method)
  val result=engine.hooks.getValue(method).intercept(call)
  ok(call.proceeds==1&&result==null,"$name proceeds once")
  return call
 }
 fun attach(tree:Tree)=invoke(tree,"onAttachedToWindow")
 fun detach(tree:Tree)=invoke(tree,"onDetachedFromWindow")
 fun rename(tree:Tree,name:String)=invoke(tree,"setUserName",listOf(name))
 fun drain(){Handler.drain()}
}
private class Tree(val owner:Activity=Activity(),kind:String="ordinary") {
  val root:ViewGroup=if(kind=="wrong")FrameLayout(owner) else ChattingUILayout(owner)
  val parent=ChattingScrollLayout(owner);val footer=ChatFooter(owner)
  val before=View(owner);val after=View(owner)
  val nativeHostOverlay=addNativeOverlay(footer)
 init {root.id=0x7f0a0f6e;parent.id=0x7f0a109a;parent.orientation=LinearLayout.VERTICAL;footer.id=0x7f0a4be6
  root.addView(parent,ViewGroup.LayoutParams(-1,-1));parent.addView(before,ViewGroup.LayoutParams(10,10));parent.addView(footer,ViewGroup.LayoutParams(300,60));parent.addView(after,ViewGroup.LayoutParams(10,10))
  footer.inputSurface.width=300;footer.inputSurface.height=44;footer.voiceInput.width=72;footer.voiceInput.height=44
  footer.input.width=280;footer.input.height=32;footer.plusButton.width=40;footer.plusButton.height=40;footer.audioButton.width=40;footer.audioButton.height=40
  footer.input.left=10;footer.input.top=6;footer.input.setPadding(2,2,2,2)
 }
 fun bars()=parent.children.filterIsInstance<HorizontalScrollView>()
 fun bar()=bars().single()
 fun shapes(view:View)=view.overlay.drawables.filterIsInstance<GradientDrawable>()
 fun moduleShapes(view:View,owned:Collection<GradientDrawable>)=shapes(view).filter{it in owned}
}
private class NativeState(val tree:Tree) {
 val views=listOf(tree.footer.input,tree.footer.inputSurface,tree.footer.voiceInput,tree.footer.transcribeInput,
   tree.footer.innerTranscribe,tree.footer.plusButton,tree.footer.audioButton)
 val backgrounds=views.map{it.background};val tints=views.map{it.backgroundTintList};val tintModes=views.map{it.backgroundTintMode}
 val drawableStates=views.map{it.drawableState};val clicks=views.map{it.click};val touches=views.map{it.touchListener}
 val inputListeners=views.map{it.inputListener};val focusListeners=views.map{it.focusListener};val enabled=views.map{it.isEnabled}
 val parents=views.map{it.parent};val params=views.map{it.layoutParams};val paddings=views.map{it.padding.copyOf()}
 val outlines=views.map{it.outlineProvider};val clips=views.map{it.clipToOutline}
 val wrapper=tree.footer.getToSendEt();val edit=tree.footer.input;val editText=edit.text;val connection=edit.inputConnection
 val type=edit.inputType;val ime=edit.imeOptions;val textColors=edit.textColorState;val voiceText=tree.footer.voiceInput.text
 fun intact(wrapped:Boolean=false):Boolean=views.indices.all{i->val v=views[i]
   val bg=if(wrapped&&(i==1||i==2))(v.background as? DrawableWrapper)?.drawable===backgrounds[i]
     else v.background===backgrounds[i]
   bg&&v.backgroundTintList===tints[i]&&
   v.backgroundTintMode===tintModes[i]&&v.drawableState===drawableStates[i]&&v.click===clicks[i]&&v.touchListener===touches[i]&&
   v.inputListener===inputListeners[i]&&v.focusListener===focusListeners[i]&&v.isEnabled==enabled[i]&&
   v.outlineProvider===outlines[i]&&v.clipToOutline==clips[i]&&
   v.parent===parents[i]&&v.layoutParams===params[i]&&v.padding.contentEquals(paddings[i])}&&
   tree.footer.getToSendEt()===wrapper&&tree.footer.Q===wrapper&&tree.footer.p===tree.footer.voiceInput&&
   wrapper.k()===edit&&edit.text===editText&&edit.inputConnection===connection&&
   edit.inputType==type&&edit.imeOptions==ime&&edit.textColorState===textColors&&tree.footer.voiceInput.text==voiceText
}
private class NativeBg(val label:String):Drawable() {
 init{padding=intArrayOf(2,3,4,5)}
}
private fun setupNative(tree:Tree):Map<View,Drawable> {
 val f=tree.footer
 val bg=mapOf<View,Drawable>(f.inputSurface to NativeBg("native-q"),f.voiceInput to NativeBg("native-voice"))
 bg.forEach{(v,value)->v.background=value}
 f.inputSurface.setPadding(7,8,9,10)
 f.inputSurface.setOnClickListener{ }
 f.input.touchListener=Any();f.inputSurface.touchListener=Any();f.voiceInput.touchListener=Any()
 f.voiceInput.text="按住说话"
 f.voiceInput.setOnClickListener{ }
 return bg
}
private fun addNativeOverlay(view:View):GradientDrawable=GradientDrawable().apply{setColor(0x12345678);view.overlay.add(this)}
private fun capsules(tree:Tree)=tree.footer.overlay.drawables.filterIsInstance<GradientDrawable>().filter{it!==tree.nativeHostOverlay}
private fun strokeBorders(fixture:Fixture,footer:View):List<GradientDrawable> {
 val field=fixture.runtime.javaClass.getDeclaredField("composerStrokes").apply{isAccessible=true}
 val states=(field.get(fixture.runtime) as java.util.WeakHashMap<*,*>)[footer] as? List<*>?:return emptyList()
 return states.mapNotNull{state->
  val value=state?:return@mapNotNull null
  val border=value.javaClass.declaredFields.first{it.name=="border"}.apply{isAccessible=true}.get(value)
  border as? GradientDrawable
 }
}
private fun qCapsule(tree:Tree)=capsules(tree).first()
private fun voiceCapsule(tree:Tree)=capsules(tree).last()
private fun nativePredraw(view:View):android.view.ViewTreeObserver.OnPreDrawListener {
 val listener=android.view.ViewTreeObserver.OnPreDrawListener{true};view.viewTreeObserver.addOnPreDrawListener(listener);return listener
}
private fun predraw(tree:Tree)=tree.footer.viewTreeObserver.draw()
private fun assertHidden(shape:GradientDrawable,label:String){
 ok(!shape.isVisible&&shape.bounds.contentEquals(intArrayOf(0,0,0,0)),"$label hides and clears stale bounds")
}
private fun assertBounds(shape:GradientDrawable,l:Int,t:Int,w:Int,h:Int,label:String){
 ok(shape.isVisible&&shape.bounds.contentEquals(intArrayOf(l,t,l+w,t+h)),"$label maps full bounds to footer coordinates")
}
private fun nativeLayout(view:View):View.OnLayoutChangeListener {
 val listener=View.OnLayoutChangeListener{_,_,_,_,_,_,_,_,_->}
 view.addOnLayoutChangeListener(listener);return listener
}
private fun colorOf(value:String)=argb(value.removePrefix("#"))
private fun assertTargetShape(view:View,shape:GradientDrawable,color:String,label:String){
 ok(shape.fillColor==android.graphics.Color.TRANSPARENT,"$label transparent fill")
 ok(shape.strokeWidth==2&&shape.strokeColor==colorOf(color),"$label full opaque 2px capsule stroke ${color}")
 ok(shape.cornerRadius==minOf(minOf(view.width,view.height)/2f,22f),"$label radius is the 22dp-bounded capsule")
 ok(shape.isVisible&&shape.bounds.contentEquals(intArrayOf(0,0,view.width,view.height)),"$label bounds match native view")
}
private fun mainColorOptionChecks(){
 val default=ModuleColorOptions()
 ok(default.composerCapsule==ModuleColorOptions.DEFAULT_COMPOSER_CAPSULE&&default.composerCapsule==DEFAULT_CAPSULE,"actual ModuleColorOptions default capsule")
 ok(ModuleColorOptions.normalizeColor("#bfc7d5")=="#BFC7D5","actual options normalize lowercase hex")
 ok(ModuleColorOptions.normalizeColor("  #ff123abc  ")=="#123ABC","actual options normalize opaque ARGB hex")
 ok(ModuleColorOptions.normalizeColor("#00123456")==null&&ModuleColorOptions.normalizeColor("BFC7D5")==null,"actual options reject transparent/invalid values")
 val mixed=ModuleColorOptions(accent="#abcDEF",track="#FF102030",composerCapsule="#ff00aBcD").normalized()
 ok(mixed==ModuleColorOptions("#ABCDEF","#102030","#00ABCD"),"actual options normalize case and ARGB across fields")
 ok(ModuleColorOptions.KEY_COMPOSER_CAPSULE in ModuleColorOptions.allowedKeys,"actual options allowlist contains composer key")
 ok(ModuleColorOptions().preferenceMap()[ModuleColorOptions.KEY_COMPOSER_CAPSULE]==DEFAULT_CAPSULE,"actual options persist default capsule")
 val bundle=Bundle();ModuleColorOptions(composerCapsule="#FF010203").writeTo(bundle)
 ok(bundle.get(ModuleColorOptions.KEY_COMPOSER_CAPSULE)=="#010203","actual options bundle uses normalized capsule")
 ok(ModuleColorOptions.fromBundle(bundle).composerCapsule=="#010203","actual options bundle round-trip preserves opaque capsule")
 val legacy=Bundle().apply{putString(ModuleTheme.KEY,"purple")};val legacyOptions=ModuleColorOptions.fromBundle(legacy)
 ok(legacyOptions.accent=="#7956C5"&&legacyOptions.composerCapsule==DEFAULT_CAPSULE,"legacy palette import retains independent fixed capsule default")
 val wrongPrimitive=Bundle().apply{putInt(ModuleColorOptions.KEY_COMPOSER_CAPSULE,7)}
 ok(runCatching{ModuleColorOptions.fromBundle(wrongPrimitive)}.exceptionOrNull() is IllegalArgumentException,"actual options reject non-string capsule primitive")
 for(raw in listOf("#abcdef"," #FF123abc ","#000000","#FFFFFF")){
  val normalized=ModuleColorOptions(composerCapsule=raw).normalized()
  ok(normalized!=null&&normalized.validated()&&normalized.composerCapsule==ModuleColorOptions.normalizeColor(raw),"actual options accepted HEX/ARGB case normalization $raw")
 }
 for(raw in listOf("#80FFFFFF","#00000000","BFC7D5","#FFF","#GGGGGG","")){
  val invalid=ModuleColorOptions(composerCapsule=raw)
  ok(!invalid.validated()&&invalid.normalized()==null,"actual options fail closed for invalid capsule $raw")
 }
}
private fun mainComposerHintChecks(){
  val defaults=ComposerHintOptions()
  ok(defaults.text==ComposerHintOptions.DEFAULT_TEXT&&defaults.color==ComposerHintOptions.DEFAULT_COLOR,"composer hint defaults preserve the native prompt and capsule color")
  ok(ComposerHintOptions.normalizeText("  按住说话  ")=="  按住说话  ","composer hint text preserves surrounding whitespace")
  ok(ComposerHintOptions.normalizeText("\u0000") == null&&ComposerHintOptions.normalizeText(" ")==null,"composer hint rejects controls and blank text")
  ok(ComposerHintOptions.normalizeText("x".repeat(49))==null,"composer hint enforces the 48-character limit")
  val options=ComposerHintOptions("按住说话转文字","#ff123456").normalized()
  ok(options==ComposerHintOptions("按住说话转文字","#123456"),"composer hint normalizes text and opaque HEX color")
  val bundle=Bundle();ComposerHintOptions("按住说话","#123456").writeTo(bundle)
  ok(ComposerHintOptions.fromBundle(bundle)==ComposerHintOptions("按住说话","#123456"),"composer hint Bundle round-trip preserves both fields")
  val wrong=Bundle().apply{putInt(ComposerHintOptions.KEY_TEXT,7)}
  ok(runCatching{ComposerHintOptions.fromBundle(wrong)}.exceptionOrNull() is IllegalArgumentException,"composer hint rejects non-string Bundle primitives")
  val prefs=Prefs();prefs.strings[ComposerHintOptions.KEY_TEXT]="偏好提示";prefs.strings[ComposerHintOptions.KEY_COLOR]="#abcdef"
  ok(ComposerHintOptions.fromPreferences(prefs)==ComposerHintOptions("偏好提示","#ABCDEF"),"composer hint reads and normalizes preference text/color")
}
 fun main(){
   mainColorOptionChecks()
   mainComposerHintChecks()
  val prefs=Prefs();val f=Fixture(prefs);val tree=Tree();val backgrounds=setupNative(tree)
  val nativeQ=addNativeOverlay(tree.footer.inputSurface);val nativeVoice=addNativeOverlay(tree.footer.voiceInput)
  val nativeQLayout=nativeLayout(tree.footer.inputSurface);val nativeVoiceLayout=nativeLayout(tree.footer.voiceInput)
  val nativeDraw=nativePredraw(tree.footer)
  val initialNativeState=NativeState(tree)
  val nativeQClick=tree.footer.inputSurface.click;val nativeVoiceClick=tree.footer.voiceInput.click
   val nativeQTouch=tree.footer.inputSurface.touchListener;val nativeVoiceTouch=tree.footer.voiceInput.touchListener
   val nativeEditOutline=tree.footer.inputSurface.outlineProvider;val nativeVoiceOutline=tree.footer.nativeVoiceOutline
   val nativeHint=tree.footer.innerInput.hint;val nativeHintColors=tree.footer.innerInput.hintTextColors
   f.attach(tree)
   ok(tree.footer.innerInput.hint==nativeHint&&tree.footer.innerInput.hintTextColors===nativeHintColors,"custom composer prompt is disabled by default and leaves native editor state untouched")
   prefs.setHintEnabled(true);Handler.drain()
   ok(tree.footer.innerInput.hint==ComposerHintOptions.DEFAULT_TEXT&&tree.footer.innerInput.currentHintTextColor==0xffBFC7D5.toInt(),"enabled composer prompt applies default text and color to the inner native editor")
   ok(tree.footer.input.hint==null,"composer prompt does not write the outer flex-edit wrapper")
   prefs.setHintText("按住说话转文字");prefs.setHintColor("#123456");Handler.drain()
   ok(tree.footer.innerInput.hint=="按住说话转文字"&&tree.footer.innerInput.currentHintTextColor==0xff123456.toInt(),"composer prompt text/color preferences update the live editor")
   prefs.setHintEnabled(false);Handler.drain()
   ok(tree.footer.innerInput.hint==nativeHint&&tree.footer.innerInput.hintTextColors===nativeHintColors,"disabling composer prompt restores the original native editor state")
   ok(tree.bars().isEmpty(),"capsule installs while chat quick-bar preference is disabled")
  ok(tree.footer.inputSurface.outlineProvider===nativeEditOutline&&tree.footer.voiceInput.outlineProvider===nativeVoiceOutline,"no native outline substitution")
  ok(!tree.footer.inputSurface.clipToOutline&&!tree.footer.voiceInput.clipToOutline,"native editor and voice keep their clipping policy")
  ok(capsules(tree).size==2,"exact Q surface and native voice/+p get two strokes in common footer overlay")
  val qShape=qCapsule(tree);val voiceShape=voiceCapsule(tree)
  assertTargetShape(tree.footer.inputSurface,qShape,DEFAULT_CAPSULE,"Q surface")
  assertTargetShape(tree.footer.voiceInput,voiceShape,DEFAULT_CAPSULE,"native voice/+p")
  ok(tree.footer.overlay.drawables==listOf(tree.nativeHostOverlay,qShape,voiceShape)&&
    tree.footer.inputSurface.overlay.drawables==listOf(nativeQ)&&tree.footer.voiceInput.overlay.drawables==listOf(nativeVoice),
    "strokes belong to ancestor overlay after its children, never to clipped input/microphone overlays")
  ok(tree.footer.input.overlay.drawables.isEmpty()&&tree.footer.plusButton.overlay.drawables.isEmpty()&&
    tree.footer.audioButton.overlay.drawables.isEmpty()&&tree.footer.transcribeInput.overlay.drawables.isEmpty()&&
    tree.footer.innerTranscribe.overlay.drawables.isEmpty(),"edit, plus, audio and inner-transcribe decoys receive no capsule")
  val qWrapper=tree.footer.inputSurface.background as DrawableWrapper
  val voiceWrapper=tree.footer.voiceInput.background as DrawableWrapper
  ok(qWrapper.drawable===backgrounds[tree.footer.inputSurface]&&voiceWrapper.drawable===backgrounds[tree.footer.voiceInput]&&
    qWrapper.callback===tree.footer.inputSurface&&voiceWrapper.callback===tree.footer.voiceInput&&
    qWrapper.drawable?.callback===qWrapper&&voiceWrapper.drawable?.callback===voiceWrapper,
    "exact native backgrounds are adopted by wrapper delegates without copying or replacing them")
  ok(initialNativeState.intact(true),"hierarchy, drafts, touch and IME state remain identical while backgrounds are wrapped")
  ok(tree.footer.inputSurface.click===nativeQClick&&tree.footer.voiceInput.click===nativeVoiceClick&&
    tree.footer.inputSurface.touchListener===nativeQTouch&&tree.footer.voiceInput.touchListener===nativeVoiceTouch&&
    tree.footer.voiceInput.text=="按住说话"&&tree.footer.inputSurface.padding.contentEquals(intArrayOf(7,8,9,10)),"native click/touch/text/padding/input state remains unchanged")
  ok(tree.footer.inputSurface.layoutListeners==listOf(nativeQLayout)&&tree.footer.voiceInput.layoutListeners==listOf(nativeVoiceLayout),
    "capsules do not add or replace native target layout listeners")
  ok(tree.footer.viewTreeObserver.listeners.size==3&&tree.footer.viewTreeObserver.listeners.first()===nativeDraw,
    "two typed predraw callbacks coexist with native observer callback")

  // Weak ownership must hold even though a registered callback is strongly retained by its observer.
  val statesField=f.runtime.javaClass.getDeclaredField("composerStrokes").apply{isAccessible=true}
  val statesMap=statesField.get(f.runtime) as java.util.WeakHashMap<*,*>
  val states=statesMap[tree.footer] as List<*>
  ok(states.size==2,"runtime keeps one weak stroke state per exact native target")
  for(state in states){
   val value=state!!;val fields=value.javaClass.declaredFields.associateBy{it.name}
   for(name in listOf("target","host","observer")){
    val field=fields.getValue(name).apply{isAccessible=true}
    ok(field.get(value) is java.lang.ref.WeakReference<*>,"stroke state $name uses weak reference")
   }
   for(name in listOf("drawable","border")){
    val field=fields.getValue(name).apply{isAccessible=true}.get(value)
    ok(field!=null&&field !is java.lang.ref.WeakReference<*>,
      "stroke state $name is a strong drawable owned by the runtime")
   }
   val listener=fields.getValue("listener").apply{isAccessible=true}.get(value)
   ok(listener is android.view.ViewTreeObserver.OnPreDrawListener,"state retains typed predraw callback for exact removal")
   val captured=listener.javaClass.declaredFields.filter{!java.lang.reflect.Modifier.isStatic(it.modifiers)}.map{it.isAccessible=true;it.get(listener)}
   ok(captured.none{it is View||it is GradientDrawable||it is Drawable||it is android.view.ViewTreeObserver},
    "registered predraw callback never strongly captures target, host, drawable or observer")
  }

  prefs.setQuickBar(true);f.drain();val bar=tree.bar()
  ok(tree.bars().size==1,"quick bar is mounted independently of capsule overlays")
 val row=bar.children.single() as LinearLayout;val album=row.children.filterIsInstance<Button>().single{it.text=="相册"}
 val nativeActionsBefore=ChatQuickActions80.calls.size;album.performClick()
  ok(ChatQuickActions80.calls.size==nativeActionsBefore+1&&ChatQuickActions80.calls.last()==tree.footer to 0,
    "actual runtime row still invokes the inert native semantic once after capsule installation")
  prefs.setColor("#12aBcD");f.drain()
  val qAfterColor=qCapsule(tree);val voiceAfterColor=voiceCapsule(tree)
  ok(capsules(tree).size==2&&qAfterColor===qShape&&voiceAfterColor===voiceShape,"color update reuses exactly two owned footer strokes")
  assertTargetShape(tree.footer.inputSurface,qAfterColor,"#12ABCD","updated Q surface")
  assertTargetShape(tree.footer.voiceInput,voiceAfterColor,"#12ABCD","updated native voice/+p")
  ok(tree.bar()===bar,"capsule color update does not clear/rebuild quick bar")
  ok(initialNativeState.intact(true),"capsule color update preserves native input, wrapper, draft and listeners")
  ok(tree.footer.overlay.removed.isEmpty()&&
    tree.footer.overlay.added==listOf(tree.nativeHostOverlay,qShape,voiceShape)&&
    tree.footer.inputSurface.overlay.removed.isEmpty()&&tree.footer.voiceInput.overlay.removed.isEmpty(),
    "color update mutates stroke color without removing or adding overlays")
  val updatedQOutline=tree.footer.inputSurface.outlineProvider;val updatedDraws=tree.footer.viewTreeObserver.listeners.toList()
  prefs.setColor(" #FF12abcd ");f.drain()
  ok(qCapsule(tree)===qAfterColor&&tree.footer.viewTreeObserver.listeners==updatedDraws&&
    tree.footer.inputSurface.outlineProvider===updatedQOutline&&tree.bar()===bar,
    "equivalent opaque ARGB/case update keeps exact overlay, predraw listener, corner provider and bar identities")
  ok(qWrapper.drawable===backgrounds[tree.footer.inputSurface]&&voiceWrapper.drawable===backgrounds[tree.footer.voiceInput],
    "color update leaves original host backgrounds adopted behind the wrappers")
  ok(tree.footer.inputSurface.layoutListeners==listOf(nativeQLayout)&&tree.footer.voiceInput.layoutListeners==listOf(nativeVoiceLayout),
    "color update leaves exact native target layout listeners unchanged")
  val replacementQBg=NativeBg("replacement-q").apply{padding=intArrayOf(7,8,9,10)}
  val replacementVoiceBg=NativeBg("replacement-voice").apply{padding=intArrayOf(0,0,0,0)}
  tree.footer.inputSurface.background=replacementQBg;tree.footer.voiceInput.background=replacementVoiceBg
  val replacedNativeState=NativeState(tree)
  tree.footer.inputSurface.resize(240,38);tree.footer.input.resize(220,26);tree.footer.voiceInput.resize(58,32);predraw(tree)
  ok(qAfterColor.bounds.contentEquals(intArrayOf(0,0,240,38))&&qAfterColor.cornerRadius==19f,"Q overlay follows host relayout with a bounded radius")
  ok(voiceAfterColor.bounds.contentEquals(intArrayOf(0,0,58,32))&&voiceAfterColor.cornerRadius==16f,"voice overlay follows later host size/layout changes at predraw")
  ok(tree.footer.inputSurface.background===qWrapper&&tree.footer.voiceInput.background===voiceWrapper&&
    qWrapper.drawable===replacementQBg&&voiceWrapper.drawable===replacementVoiceBg&&
    replacementQBg.callback===qWrapper&&replacementVoiceBg.callback===voiceWrapper&&
    backgrounds[tree.footer.inputSurface]!!.callback==null,
    "host background replacement is adopted by the same wrapper without copying the drawable")
  ok(tree.footer.inputSurface.padding.contentEquals(intArrayOf(7,8,9,10))&&tree.footer.voiceInput.padding.contentEquals(intArrayOf(0,0,0,0)),
    "adopting a replacement background never lets drawable padding alter native layout")
  ok(replacedNativeState.intact(true)&&qCapsule(tree)===qAfterColor,"native redraw/background replacement does not reset host input/listeners or capsule ownership")
  prefs.setQuickBar(false);f.drain()
  ok(tree.bars().isEmpty()&&capsules(tree).size==2,"disabling old quick-bar preference leaves capsule overlays installed")
  prefs.setQuickBar(true);f.drain();ok(tree.bars().size==1,"quick bar can rebind without stacking capsules")

  val firstRenameQ=qCapsule(tree);val firstRenameVoice=voiceCapsule(tree)
  f.rename(tree,"bob")
  ok(tree.footer.d=="bob"&&tree.bar()!==bar,"setUserName clears and rebinds quick bar after native talker change")
  ok(qCapsule(tree)===firstRenameQ&&voiceCapsule(tree)===firstRenameVoice,"ordinary footer rebind reuses capsule state without duplicate overlay")
  tree.footer.removeView(tree.footer.inputSurface);f.rename(tree,"carol")
  ok(capsules(tree).size==1&&capsules(tree).single()!==firstRenameQ,"removed Q target loses owned footer stroke after rebind")
  ok(tree.footer.inputSurface.background===replacementQBg,"removed Q target gets its current native background back")
  ok(tree.footer.inputSurface.layoutListeners==listOf(nativeQLayout),"removed Q keeps exact native layout callback")
  tree.footer.addView(tree.footer.inputSurface,ViewGroup.LayoutParams(300,44));f.rename(tree,"dave")
  ok(capsules(tree).size==2,"re-added Q target receives one stroke after footer rebind")
  ok((tree.footer.inputSurface.background as? DrawableWrapper)?.drawable===replacementQBg&&
    (tree.footer.voiceInput.background as? DrawableWrapper)?.drawable===replacementVoiceBg,
    "re-added Q and voice targets adopt their current native backgrounds")

  // Check the four corners of a full-width multiline draft against the inner stroke.
  for(d in listOf(1,2,3)){
   val tall=Tree();setupNative(tall);tall.owner.resources.displayMetrics.density=d.toFloat()
   val surface=tall.footer.inputSurface;val edit=tall.footer.input;val mic=tall.footer.voiceInput
   val plus=tall.footer.plusButton;val audio=tall.footer.audioButton
   surface.left=48*d;surface.top=4*d;surface.resize(202*d,144*d)
   audio.left=0;audio.width=40*d;plus.left=256*d;plus.width=40*d
   edit.left=8*d;edit.top=6*d;edit.resize(186*d,132*d);edit.setPadding(2*d,2*d,2*d,2*d)
   edit.lineCount=6;edit.text=StringBuilder("https://example.invalid/".repeat(8))
   mic.visibility=View.GONE;mic.clipToOutline=true
   val native=NativeState(tall);f.attach(tall);predraw(tall)
   val ring=qCapsule(tall)
   ok(capsules(tall).size==1&&capsules(tall).single()===ring,"hidden voice does not mount an overlay border at density $d")
   assertBounds(ring,48*d,4*d,202*d,144*d,"six-line editor at density $d")
   ok(ring.cornerRadius==22f*d&&ring.strokeWidth==2*d,"multiline radius caps at 22dp and stroke scales in dp")
   ok(ring.bounds[0]>=audio.left+audio.width&&ring.bounds[2]<=plus.left,"border stays clear of both side controls")
   val tallWrapper=surface.background as DrawableWrapper
   ok(tall.footer.overlay.drawables.any{it===ring}&&surface.overlay.drawables.isEmpty()&&tallWrapper.drawable!=null,
     "border is drawn in footer overlay after children, never inside the clipped surface wrapper")
   edit.scrollY=48*d;predraw(tall);assertBounds(ring,48*d,4*d,202*d,144*d,"scroll inside multiline input")
   ok(ring.cornerRadius==22f*d,"scrolling inside the draft does not change the capsule radius")
   edit.scrollY=0;edit.lineCount=2;surface.resize(202*d,44*d);edit.resize(186*d,32*d);predraw(tall)
   ok(ring.cornerRadius==22f*d,"two lines in a short box still use the 22dp cap")
   edit.lineCount=1;predraw(tall);ok(ring.cornerRadius==22f*d,"line-count changes never alter the capsule radius")
   edit.translationX=-7f*d;predraw(tall);ok(ring.isVisible&&ring.cornerRadius==22f*d&&
     ring.bounds.contentEquals(intArrayOf(48*d,4*d,48*d+202*d,4*d+44*d)),"descendant text translation does not shrink the surface capsule")
   edit.translationX=0f;edit.visibility=View.GONE;mic.visibility=View.VISIBLE;predraw(tall)
   assertHidden(ring,"hidden editor inside a still visible surface")
   ok(capsules(tall).size==1,"voice-only mode mounts exactly one overlay border")
   val record=capsules(tall).single()
   ok(record.isVisible&&record.cornerRadius==minOf(minOf(mic.width,mic.height)/2f,22f*d),"voice-only capsule is visible with its bounded radius")
   edit.visibility=View.VISIBLE;mic.visibility=View.GONE;predraw(tall)
   ok(ring.isVisible&&capsules(tall).single()===ring&&native.intact(true),
     "text, padding, IME, original clip flags and listeners survive mode changes")
   assertHidden(record,"hidden voice while editing")
   f.detach(tall);ok(native.intact(false)&&capsules(tall).isEmpty(),"mixed native clip states survive detach with original backgrounds")
  }

  // Translated/scrolled nested parents must be mapped into footer-local coordinates every frame.
  val geometry=Tree();val geometryBg=setupNative(geometry);val outer=FrameLayout(geometry.owner);val inner=FrameLayout(geometry.owner)
  val q=geometry.footer.inputSurface;val voice=geometry.footer.voiceInput
  geometry.root.left=100;geometry.root.top=200;geometry.parent.left=20;geometry.parent.top=30
  geometry.parent.scrollX=3;geometry.parent.scrollY=4;geometry.footer.left=11;geometry.footer.top=17
  geometry.footer.scrollX=2;geometry.footer.scrollY=3
  geometry.footer.removeView(q);geometry.footer.removeView(voice);geometry.footer.addView(outer,ViewGroup.LayoutParams(400,60))
  outer.addView(inner,ViewGroup.LayoutParams(320,50));inner.addView(q,ViewGroup.LayoutParams(300,44));outer.addView(voice,ViewGroup.LayoutParams(72,44))
  outer.left=13;outer.top=9;outer.translationX=4f;outer.translationY=6f;outer.scrollX=5;outer.scrollY=7
  inner.left=7;inner.top=4;inner.translationX=2f;inner.translationY=3f;inner.scrollX=1;inner.scrollY=2
  q.left=5;q.top=3;q.translationX=6f;q.translationY=8f
  voice.left=211;voice.top=8;voice.translationX=1f;voice.translationY=2f
  val geometryNative=NativeState(geometry);f.attach(geometry);val geoQ=qCapsule(geometry);val geoVoice=voiceCapsule(geometry)
  assertBounds(geoQ,29,21,300,44,"nested input with translations and ancestor scroll")
  assertBounds(geoVoice,222,15,72,44,"nested microphone with sibling offset")
  val geoWrapper=q.background as DrawableWrapper
  ok(geoWrapper.drawable===geometryBg[q]&&(voice.background as? DrawableWrapper)?.drawable===geometryBg[voice],
    "nested targets adopt their native backgrounds without copying")
  outer.left+=10;outer.top+=12;outer.scrollX+=3;outer.scrollY+=4;inner.translationX+=7f;inner.translationY+=9f;q.translationX-=2f;q.translationY+=1f
  predraw(geometry)
  assertBounds(geoQ,41,39,300,44,"predraw follows ancestor movement without target layout event")
  assertBounds(geoVoice,229,23,72,44,"predraw follows scrolled common ancestor")
  geometry.parent.translationX=40f;geometry.parent.translationY=70f;geometry.footer.translationX=8f;predraw(geometry)
  assertBounds(geoQ,41,39,300,44,"ancestor and host window offset cancels during host-local conversion")
  ok(qCapsule(geometry)===geoQ&&voiceCapsule(geometry)===geoVoice,"geometry updates reuse owned drawables")
  geometry.footer.alpha=.2f;geometry.parent.alpha=.4f;predraw(geometry)
  ok(geoQ.alpha==255&&geoVoice.alpha==255,"host/above-host alpha is not double-multiplied by overlay drawables")
  q.alpha=.5f;inner.alpha=.5f;outer.alpha=.5f;predraw(geometry)
  ok(geoQ.alpha==32&&geoVoice.alpha==128,"stroke alpha multiplies exact target-to-host descendant chain")
  q.alpha=0f;predraw(geometry);assertHidden(geoQ,"zero effective target alpha")
  q.alpha=1f;inner.alpha=1f;outer.alpha=1f;predraw(geometry)
  ok(geoQ.alpha==255&&geoQ.isVisible,"alpha restoration revives exact existing drawable")
  for(value in listOf(View.INVISIBLE,View.GONE)){
   q.visibility=value;predraw(geometry);assertHidden(geoQ,"input visibility $value")
   q.visibility=View.VISIBLE;predraw(geometry);assertBounds(geoQ,41,39,300,44,"input visible again")
  }
  outer.visibility=View.GONE;predraw(geometry);assertHidden(geoQ,"hidden common ancestor input");assertHidden(geoVoice,"hidden common ancestor voice")
  outer.visibility=View.VISIBLE;q.isShown=false;predraw(geometry);assertHidden(geoQ,"not-shown native target");q.isShown=true
  q.width=0;predraw(geometry);assertHidden(geoQ,"zero width input");q.width=300
  q.height=0;predraw(geometry);assertHidden(geoQ,"zero height input");q.height=44
  q.isAttachedToWindow=false;predraw(geometry);assertHidden(geoQ,"detached target");q.isAttachedToWindow=true
  geometry.footer.isAttachedToWindow=false;predraw(geometry);assertHidden(geoQ,"detached footer host");geometry.footer.isAttachedToWindow=true
   val qLayoutParams=q.layoutParams!!
   inner.removeView(q);geometry.parent.addView(q,qLayoutParams);predraw(geometry)
   assertHidden(geoQ,"target reparented outside footer despite attached state")
   ok(q.background===geometryBg[q],"reparented-away target gets its native background back")
   geometry.parent.removeView(q);inner.addView(q,qLayoutParams);predraw(geometry)
   assertBounds(geoQ,41,39,300,44,"target reparented back into exact footer")
   ok(q.background===geoWrapper&&geoWrapper.drawable===geometryBg[q],"reparented-back target is adopted by the same wrapper")
  for(target in listOf<View>(q,inner,geometry.footer,geometry.parent)){
   target.scaleX=.9f;predraw(geometry);assertHidden(geoQ,"nonstandard ancestor/target scaleX");target.scaleX=1f
   target.scaleY=1.1f;predraw(geometry);assertHidden(geoQ,"nonstandard ancestor/target scaleY");target.scaleY=1f
   target.rotation=5f;predraw(geometry);assertHidden(geoQ,"nonstandard ancestor/target rotation");target.rotation=0f
   target.rotationX=4f;predraw(geometry);assertHidden(geoQ,"nonstandard ancestor/target rotationX");target.rotationX=0f
   target.rotationY=3f;predraw(geometry);assertHidden(geoQ,"nonstandard ancestor/target rotationY");target.rotationY=0f
  }
  predraw(geometry);assertBounds(geoQ,41,39,300,44,"identity transforms restore current bounds")
  ok(geometryNative.intact(true),"geometry, visibility and alpha synchronization does not mutate native backgrounds/input state")
  f.detach(geometry)
  ok(geometryNative.intact(false)&&capsules(geometry).isEmpty()&&geometry.footer.viewTreeObserver.listeners.isEmpty(),
    "nested geometry detach restores native backgrounds and removes owned overlays and all owned predraw callbacks")

  // Gone/offscreen targets are not used as a reason to reject the host's composer or quick-bar bind.
  val hidden=Tree();val hiddenBg=setupNative(hidden);hidden.footer.isShown=false;hidden.footer.inputSurface.isShown=false;hidden.footer.voiceInput.visibility=View.GONE
  f.attach(hidden)
  ok(capsules(hidden).isEmpty()&&hidden.bars().size==1&&
    (hidden.footer.inputSurface.background as? DrawableWrapper)?.drawable===hiddenBg[hidden.footer.inputSurface]&&
    (hidden.footer.voiceInput.background as? DrawableWrapper)?.drawable===hiddenBg[hidden.footer.voiceInput],
    "gone/offscreen native targets adopt backgrounds without overlay borders and keep quick-bar binding")
  val hiddenBorders=strokeBorders(f,hidden.footer)
  ok(hiddenBorders.size==2,"hidden targets still keep their two owned stroke states for later reveal")
  for(border in hiddenBorders)assertHidden(border,"initially hidden target")
  hidden.footer.viewTreeObserver.draw();ok(hidden.bar().visibility==View.INVISIBLE,"ordinary quick-bar predraw hides only its own row for hidden host")
  f.detach(hidden)
  ok(capsules(hidden).isEmpty()&&hidden.footer.inputSurface.background===hiddenBg[hidden.footer.inputSurface]&&
    hidden.footer.voiceInput.background===hiddenBg[hidden.footer.voiceInput]&&hidden.footer.viewTreeObserver.listeners.isEmpty(),
    "hidden target detach restores backgrounds and releases owned overlays/callbacks")

 // Unknown exact container/IDs fail closed without touching siblings or native state.
 val badId=Tree();val badIdBg=setupNative(badId);badId.footer.inputSurface.id=7;badId.footer.voiceInput.id=8
 val badOutline=badId.footer.inputSurface.outlineProvider
 f.attach(badId)
  ok(capsules(badId).isEmpty()&&badId.footer.inputSurface.outlineProvider===badOutline&&
    badId.footer.inputSurface.background===badIdBg[badId.footer.inputSurface]&&
    badId.footer.voiceInput.background===badIdBg[badId.footer.voiceInput]&&strokeBorders(f,badId.footer).isEmpty(),
    "unknown target IDs get no speculative wrapper, overlay or clip")
  val badRoot=Tree(kind="wrong");val badRootBg=setupNative(badRoot);f.attach(badRoot)
  ok(capsules(badRoot).isEmpty()&&badRoot.footer.inputSurface.background===badRootBg[badRoot.footer.inputSurface]&&
    badRoot.footer.voiceInput.background===badRootBg[badRoot.footer.voiceInput]&&strokeBorders(f,badRoot.footer).isEmpty(),
    "unknown host container receives no wrappers or overlays")

 // Normal detach restores preexisting outlines/backgrounds and removes only our overlay/listener.
 val detached=Tree();val detachedBg=setupNative(detached);val detachedQNative=addNativeOverlay(detached.footer.inputSurface)
  val detachedVoiceNative=addNativeOverlay(detached.footer.voiceInput);val detachedQListener=nativeLayout(detached.footer.inputSurface)
  val detachedVoiceListener=nativeLayout(detached.footer.voiceInput)
  val detachedNativeDraw=nativePredraw(detached.footer)
  val oldQOutline=detached.footer.inputSurface.outlineProvider;val oldVoiceOutline=detached.footer.voiceInput.outlineProvider
  f.attach(detached);val detachedQOwned=qCapsule(detached);val detachedDraws=detached.footer.viewTreeObserver.listeners.toList()
  f.detach(detached)
  ok(capsules(detached).isEmpty()&&detached.footer.overlay.drawables==listOf(detached.nativeHostOverlay),"detach removes only module-owned footer capsule drawables")
  ok(detached.footer.inputSurface.overlay.drawables==listOf(detachedQNative)&&detached.footer.voiceInput.overlay.drawables==listOf(detachedVoiceNative),"preexisting native overlay drawables survive detach")
  ok(detached.footer.inputSurface.layoutListeners==listOf(detachedQListener)&&detached.footer.voiceInput.layoutListeners==listOf(detachedVoiceListener),"detach preserves exact native target layout listeners")
  ok(detached.footer.viewTreeObserver.listeners==listOf(detachedNativeDraw),"detach removes owned predraw callbacks only")
 val releasedBounds=detachedQOwned.bounds.copyOf();detached.footer.inputSurface.left+=20;predraw(detached)
  ok(!detachedQOwned.isVisible&&detachedQOwned.bounds.contentEquals(releasedBounds)&&detachedDraws.drop(1).none{it in detached.footer.viewTreeObserver.listeners},
    "detached observer clears and no longer updates released drawable")
 ok(detached.footer.inputSurface.outlineProvider===oldQOutline&&!detached.footer.inputSurface.clipToOutline&&
   detached.footer.voiceInput.outlineProvider===oldVoiceOutline&&!detached.footer.voiceInput.clipToOutline,"detach restores preexisting outline providers and clipping")
 ok(detached.footer.inputSurface.background===detachedBg[detached.footer.inputSurface]&&detached.footer.voiceInput.background===detachedBg[detached.footer.voiceInput],"detach leaves native backgrounds intact")

 // Respect host replacements made after installation, including non-owned native outline/listener state.
 val replaced=Tree();setupNative(replaced);val replacedQNative=addNativeOverlay(replaced.footer.inputSurface)
 val hostQListener=nativeLayout(replaced.footer.inputSurface);f.attach(replaced)
 val hostOutline=ViewOutlineProvider();replaced.footer.inputSurface.outlineProvider=hostOutline;replaced.footer.inputSurface.clipToOutline=false
 val hostBg=NativeBg("host").apply{padding=intArrayOf(7,8,9,10)};replaced.footer.inputSurface.background=hostBg
  f.detach(replaced)
 ok(replaced.footer.inputSurface.outlineProvider===hostOutline&&!replaced.footer.inputSurface.clipToOutline&&replaced.footer.inputSurface.background===hostBg,"detach respects host outline/background replacements")
  ok(replaced.footer.inputSurface.overlay.drawables==listOf(replacedQNative)&&replaced.footer.inputSurface.layoutListeners==listOf(hostQListener),"detach preserves host overlay and layout listener while removing module state")
  ok(capsules(replaced).isEmpty()&&replaced.footer.viewTreeObserver.listeners.isEmpty(),"host replacements do not prevent footer-owned stroke and observer cleanup")

 // Owner destruction follows the same weak ownership contract.
 val doomed=Tree();val doomedBg=setupNative(doomed);val doomedQNative=addNativeOverlay(doomed.footer.inputSurface)
 val doomedVoiceNative=addNativeOverlay(doomed.footer.voiceInput);val doomedNativeLayout=nativeLayout(doomed.footer.inputSurface)
 val doomedQOutline=doomed.footer.inputSurface.outlineProvider;val doomedVoiceOutline=doomed.footer.voiceInput.outlineProvider
 f.attach(doomed);f.app.destroyed(doomed.owner)
  ok(capsules(doomed).isEmpty()&&doomed.footer.overlay.drawables==listOf(doomed.nativeHostOverlay),"activity destruction releases owned footer overlays only")
 ok(doomed.footer.inputSurface.overlay.drawables==listOf(doomedQNative)&&doomed.footer.voiceInput.overlay.drawables==listOf(doomedVoiceNative)&&
   doomed.footer.inputSurface.layoutListeners==listOf(doomedNativeLayout),"activity destruction removes only module-owned overlay/listener state")
 ok(doomed.footer.inputSurface.outlineProvider===doomedQOutline&&!doomed.footer.inputSurface.clipToOutline&&
   doomed.footer.voiceInput.outlineProvider===doomedVoiceOutline&&!doomed.footer.voiceInput.clipToOutline,"activity destruction restores preexisting outline providers and clipping")
 ok(doomed.footer.inputSurface.background===doomedBg[doomed.footer.inputSurface]&&
   doomed.footer.voiceInput.background===doomedBg[doomed.footer.voiceInput],"activity destruction restores original native backgrounds")
 ok(doomed.bars().isEmpty()&&doomed.footer.viewTreeObserver.listeners.isEmpty(),"activity destruction releases quick-bar row and predraw listener")

 // Corrupt preference falls back to the fixed opaque default.
  val corrupt=Tree();setupNative(corrupt);val corruptPrefs=Prefs().apply{setColor("corrupt")};val corruptFixture=Fixture(corruptPrefs)
  corruptFixture.attach(corrupt)
  ok(qCapsule(corrupt).strokeColor==colorOf(DEFAULT_CAPSULE)&&voiceCapsule(corrupt).strokeColor==colorOf(DEFAULT_CAPSULE),"corrupt capsule preference falls back to #BFC7D5")
 for(raw in listOf<String?>("#00123456","#80BFC7D5","#GG0000","",null,"#12345")){
  corruptPrefs.setColor(raw);corruptFixture.drain()
   ok(qCapsule(corrupt).strokeColor==colorOf(DEFAULT_CAPSULE),"invalid/null preference $raw keeps fixed opaque fallback")
 }
 corruptPrefs.corruptCapsuleType=true;corruptPrefs.setColor("#123456");corruptFixture.drain()
  ok(qCapsule(corrupt).strokeColor==colorOf(DEFAULT_CAPSULE),"corrupt non-string preference safely falls back")

  // Failed overlay/callback registration never clears host overlays or leaks a temporary callback.
  val unsupported=Tree();val unsupportedBg=setupNative(unsupported);val unsupportedNative=addNativeOverlay(unsupported.footer.inputSurface)
   val unsupportedNativeListener=nativeLayout(unsupported.footer.inputSurface);val unsupportedNativeDraw=nativePredraw(unsupported.footer)
   unsupported.footer.overlay.failAdd=true
   val unsupportedFixture=Fixture();unsupportedFixture.attach(unsupported)
   ok(capsules(unsupported).isEmpty()&&unsupported.footer.inputSurface.overlay.drawables==listOf(unsupportedNative)&&
     unsupported.footer.inputSurface.layoutListeners==listOf(unsupportedNativeListener)&&unsupported.footer.viewTreeObserver.listeners==listOf(unsupportedNativeDraw),
     "failed footer overlay add preserves all native state and unregisters temporary predraw callbacks")
   ok(unsupported.footer.inputSurface.background===unsupportedBg[unsupported.footer.inputSurface]&&
     unsupported.footer.voiceInput.background===unsupportedBg[unsupported.footer.voiceInput],
     "failed footer overlay add installs no background wrapper")
   unsupportedFixture.detach(unsupported)
  val unsupportedObserver=Tree();val observerBg=setupNative(unsupportedObserver);unsupportedObserver.footer.viewTreeObserver.failAdd=true
  val observerFixture=Fixture();observerFixture.attach(unsupportedObserver)
  ok(capsules(unsupportedObserver).isEmpty()&&unsupportedObserver.footer.viewTreeObserver.listeners.isEmpty()&&
    unsupportedObserver.footer.inputSurface.background===observerBg[unsupportedObserver.footer.inputSurface]&&
    unsupportedObserver.footer.voiceInput.background===observerBg[unsupportedObserver.footer.voiceInput],
    "failed typed predraw registration leaves no owned wrapper, overlay or callback")
  observerFixture.detach(unsupportedObserver)

 // Exercise install rollback after the first hook has temporarily attached a footer and drawn overlays.
 val rollbackTree=Tree();val rollbackBg=setupNative(rollbackTree);val rollbackQNative=addNativeOverlay(rollbackTree.footer.inputSurface)
 val rollbackVoiceNative=addNativeOverlay(rollbackTree.footer.voiceInput);val rollbackQListener=nativeLayout(rollbackTree.footer.inputSurface)
 val rollbackVoiceListener=nativeLayout(rollbackTree.footer.voiceInput);val rollbackQOutline=rollbackTree.footer.inputSurface.outlineProvider
 val rollbackEngine=Engine().apply{failAt=2}
 rollbackEngine.afterFirstHook={method,hooker->if(method.name=="onAttachedToWindow"){
  val call=Call(rollbackTree.footer,emptyList(),method);val result=hooker.intercept(call)
  ok(call.proceeds==1&&result==null,"rollback setup attachment proceeds once")
 }}
 val rollbackPrefs=Prefs();val rollbackApp=Application();val rollbackReports=mutableListOf<String>()
 val rollbackRuntime=ChatQuickBarRuntime(rollbackEngine,rollbackApp,rollbackPrefs){stage,error->rollbackReports+=stage+":"+error?.javaClass?.name}
 rollbackRuntime.install(ClassLoader.getSystemClassLoader())
  ok(rollbackEngine.hooks.isEmpty()&&rollbackEngine.unhooks==1&&rollbackPrefs.listeners.isEmpty()&&rollbackApp.lifecycleCallbacks.isEmpty(),"failed runtime install unhooks and unregisters partial state")
  ok(capsules(rollbackTree).isEmpty()&&rollbackTree.footer.inputSurface.overlay.drawables==listOf(rollbackQNative)&&rollbackTree.footer.voiceInput.overlay.drawables==listOf(rollbackVoiceNative),"failed runtime install removes temporary owned footer overlays only")
  ok(rollbackTree.footer.inputSurface.layoutListeners==listOf(rollbackQListener)&&rollbackTree.footer.voiceInput.layoutListeners==listOf(rollbackVoiceListener),"failed runtime install removes temporary owned listeners only")
  ok(rollbackTree.footer.viewTreeObserver.listeners.isEmpty(),"failed runtime install removes temporary typed predraw callbacks")
 ok(rollbackTree.footer.inputSurface.outlineProvider===rollbackQOutline&&rollbackTree.footer.voiceInput.outlineProvider===rollbackTree.footer.nativeVoiceOutline&&
   !rollbackTree.footer.inputSurface.clipToOutline&&!rollbackTree.footer.voiceInput.clipToOutline,"failed runtime install restores original corners/clipping")
 ok(rollbackTree.footer.inputSurface.background===rollbackBg[rollbackTree.footer.inputSurface]&&rollbackTree.footer.voiceInput.background===rollbackBg[rollbackTree.footer.voiceInput]&&
   rollbackReports.none{it.contains("INSTALL_FIXTURE_FAILURE")},"failed install preserves native backgrounds and does not expose private exception")

 // Actual option reader treats malformed preferences as the same opaque default.
 val optionPrefs=Prefs().apply{strings[ModuleColorOptions.KEY_COMPOSER_CAPSULE]="not-hex"}
 ok(ModuleColorOptions.fromPreferences(optionPrefs).composerCapsule==DEFAULT_CAPSULE,"actual ModuleColorOptions preference parser falls back on corrupt capsule")
 ok(f.reports.none{it.contains("PRIVATE")},"runtime reports do not include native/private exception text")
 ok(AlertDialog.created==0&&AlertDialog.all.isEmpty()&&Handler.pendingDelayed()==0&&Handler.queue.isEmpty(),
   "all execution remains inert with no dialogs, delayed confirmation or pending main work")
 println("PASS $checks composer capsule JVM assertions")
}
'''


def source_paths(label, target):
    relroot = Path('com/luckycry/blackearstud')
    names = [
        Path('xposed/ChatQuickBarRuntime.kt'),
        Path('config/ModuleColorOptions.kt'),
        Path('config/ComposerHintOptions.kt'),
        Path('config/ModuleTheme.kt'),
        Path('config/ChatQuickActionOptions.kt'),
        Path('config/WechatThemeOptions.kt'),
    ]
    if target == 'generated':
        base = ROOT / 'app/build/generated/source/engines' / relroot / label
        paths = [base / name for name in names]
    else:
        base = ROOT / 'engines' / label / 'app/src/main/java' / relroot
        overlay_base = ROOT / 'overlays' / label / 'app/src/main/java' / relroot
        paths = []
        for name in names:
            candidate = overlay_base / name
            if name in {Path('xposed/ChatQuickBarRuntime.kt'), Path('config/ModuleColorOptions.kt'),
                        Path('config/ComposerHintOptions.kt')}:
                if not candidate.is_file():
                    raise AssertionError('overlay target requires reviewed source: ' + str(candidate))
                paths.append(candidate)
            else:
                paths.append(candidate if candidate.is_file() else base / name)
    missing = [str(path) for path in paths if not path.is_file()]
    if missing:
        hint = ' (run the engine generator first)' if target == 'generated' else ''
        raise AssertionError('missing ' + target + ' inputs' + hint + ': ' + ', '.join(missing))
    return paths


def jar(cache, group, name, version):
    found = list((cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    if not found:
        local = ENV / 'lib' / f'{name}-{version}.jar'
        if local.is_file():
            found = [local]
    if len(found) != 1:
        raise AssertionError(f'Expected one cached artifact {name}-{version}: {found}')
    return found[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--target', choices=['overlay', 'generated'], default='generated')
    parser.add_argument('--host', choices=['both', *HOSTS], default='both')
    parser.add_argument('--cache', type=Path, default=ENV / 'gradle-user-home/caches/modules-2/files-2.1')
    parser.add_argument('--android-jar', type=Path, default=ENV / 'android-sdk/platforms/android-37.0/android.jar')
    parser.add_argument('--api-jar', type=Path, default=ENV / 'lib/libxposed-api-102.0.0.jar')
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()

    for path in (args.android_jar, args.api_jar):
        if not path.is_file():
            raise AssertionError('Missing actual Android37/API102 compile input: ' + str(path))
    stdlib = jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    annotations = jar(args.cache, 'org.jetbrains', 'annotations', '13.0')
    compiler = [jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'),
                stdlib, annotations,
                jar(args.cache, 'org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
                jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]
    compiler_cmd = ['java', '-cp', ':'.join(map(str, compiler)),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
    hosts = HOSTS if args.host == 'both' else (args.host,)
    results = []

    with tempfile.TemporaryDirectory(prefix='blackear-composer-capsule-') as temp:
        temp_root = Path(temp)
        for label in hosts:
            actual = source_paths(label, args.target)
            hashes = {str(path): digest(path) for path in actual}
            namespace = BASE + ('.' + label if args.target == 'generated' else '')
            host_root = temp_root / label
            src = host_root / 'src'; classes = host_root / 'classes'; classes.mkdir(parents=True)
            projected = []
            for path in actual:
                dest = src / path.name
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(path.read_bytes())
                if digest(path) != digest(dest):
                    raise AssertionError('production source projection changed bytes: ' + str(path))
                projected.append(dest)
            test_text = TEST.replace('PACKAGE', namespace)
            for key in ('root', 'parent', 'footer', 'edit', 'surface', 'voice'):
                test_text = test_text.replace(CONTRACTS['v8080'][key], CONTRACTS[label][key])
            test_text = test_text.replace('wrapper.k()', 'wrapper.' + CONTRACTS[label]['inputMethod'] + '()')
            test_file = src / 'ComposerCapsuleTest.kt';test_file.write_text(test_text)
            stub_files = []
            for name, text in fixture_stubs(label, args.target == 'generated').items():
                dest = src / name;dest.parent.mkdir(parents=True, exist_ok=True);dest.write_text(text);stub_files.append(dest)
            api_file = host_root / 'XposedInterface.java';api_file.write_text(literal_assignment(ROOT / 'engines/v8080/tests/verify-chat-quick-runtime.py', 'api'))
            run(['javac', '-d', classes, api_file])
            classpath = ':'.join(map(str, [classes, stdlib, annotations]))
            print('VERIFY', label, args.target, 'composer capsule JVM fakes', flush=True)
            run([*compiler_cmd, '-classpath', classpath, '-d', classes, *projected, *stub_files, test_file])
            output = run(['java', '-cp', classpath, namespace + '.xposed.ComposerCapsuleTestKt'])
            marker = re.search(r'PASS (\d+) composer capsule JVM assertions', output)
            if not marker:
                raise AssertionError('missing explicit composer-capsule pass marker')

            # Compile byte-identical tested production sources against the real Android 37/API 102 signatures.
            sdk = host_root / 'actual-sdk';sdk.mkdir()
            sdk_chip = src / 'SdkCompileChip.kt'
            sdk_chip.write_text(f'''package {namespace}.ui
import android.app.Activity
import android.widget.Button
internal object ChatQuickActionChip {{ fun slotWidth(viewportPx:Int,density:Float)=viewportPx; fun create(activity:Activity,semantic:Int,title:String,night:Boolean)=Button(activity).apply{{text=title}} }}
''')
            sdk_actions = src / 'SdkCompileActions.kt'
            sdk_actions.write_text(f'''package {namespace}.xposed
import android.view.View
internal class ChatQuickActions80(loader:ClassLoader) {{ fun activate(footer:View,semantic:Int,stillCurrent:()->Boolean={{true}})=stillCurrent() }}
''')
            sdk_cp = ':'.join(map(str, [args.android_jar, args.api_jar, stdlib, annotations]))
            run([*compiler_cmd, '-classpath', sdk_cp, '-d', sdk, *projected, sdk_chip, sdk_actions])
            for path, dest in zip(actual, projected):
                if digest(path) != digest(dest):
                    raise AssertionError('production input changed during test: ' + str(path))
            results.append(dict(host=label, target=args.target, sourceHashes=hashes,
                                assertions=int(marker.group(1)), jvmAssertions=int(marker.group(1)), actualSdk='Android37/API102',
                                productionBytesUnchanged=True))
            print('PASS', label, 'composer capsule JVM + actual Android37/API102 compilation', flush=True)

    report = dict(passed=len(results) == len(hosts),
                  scope='Exact runtime and ModuleColorOptions sources; JVM-only Android/view/overlay/layout/API substitutes, plus Android37/API102 signature compilation. No device, rendering, WeChat, or business execution.',
                  results=results)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
