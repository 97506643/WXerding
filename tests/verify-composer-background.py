#!/usr/bin/env python3
"""Verify exact composer background runtime bytes with typed JVM Android doubles.

Both engines run by default. No device, WeChat, APK build, business actions, or
pixel renderer is used. A second compile uses actual Android37/API102 signatures.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
LEGACY = runpy.run_path(str(ROOT / 'tests/verify-composer-capsule.py'))
CONTRACTS = LEGACY['CONTRACTS']
HOSTS = LEGACY['HOSTS']
BASE = LEGACY['BASE']
ENV = LEGACY['ENV']
PREVIOUS = ROOT / 'outputs/round-color-v2/previous-runtime-v8080.kt'
PREVIOUS_SHA256 = '02564241dd5e36fb47d926ba3e9caf283779723c3c23e1ce1c050ecfe7771e50'

# Java provides real Android-style getter/setter signatures, including nullable
# DrawableWrapper delegates and Kotlin overrides of getAlpha()/setAlpha().
JAVA_STUBS = {
'android/graphics/Rect.java': r'''package android.graphics;
public class Rect {public int left,top,right,bottom;public Rect(){} public Rect(int l,int t,int r,int b){set(l,t,r,b);} public Rect(Rect r){set(r);} public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;} public void set(Rect r){set(r.left,r.top,r.right,r.bottom);} public int width(){return right-left;} public int height(){return bottom-top;} public String toString(){return left+","+top+","+right+","+bottom;}}
''',
'android/graphics/RectF.java': r'''package android.graphics;
public class RectF {public float left,top,right,bottom;public RectF(){} public RectF(RectF r){set(r.left,r.top,r.right,r.bottom);} public void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}}
''',
'android/graphics/Path.java': r'''package android.graphics;
public class Path {public enum Direction{CW,CCW} public RectF rect;public float rx,ry;public void rewind(){rect=null;} public void reset(){rewind();} public void addRoundRect(RectF r,float x,float y,Direction d){rect=new RectF(r);rx=x;ry=y;}}
''',
'android/graphics/Canvas.java': r'''package android.graphics;
import java.util.*;
public class Canvas {
 public static class Event {public final String kind;public final int depth;public final float radius;public final int color,alpha; public final Rect bounds;
  Event(String k,int d,float r,int c,int a,Rect b){kind=k;depth=d;radius=r;color=c;alpha=a;bounds=b==null?null:new Rect(b);}}
 public final List<Event> events=new ArrayList<>();private final ArrayList<Integer> stack=new ArrayList<>();private int depth=0;
 public int getClipDepth(){return depth;} public int getSaveCount(){return stack.size()+1;}
 public int save(){int count=getSaveCount();stack.add(depth);events.add(new Event("save",depth,0,0,0,null));return count;}
 public boolean clipPath(Path p){depth++;events.add(new Event("clip",depth,p.rx,0,0,null));return true;}
 public void restoreToCount(int n){if(n<1||n>stack.size())throw new AssertionError("bad restore "+n);while(stack.size()>=n)depth=stack.remove(stack.size()-1);events.add(new Event("restore",depth,0,0,0,null));}
 public void record(String kind,float radius,int color,int alpha,Rect bounds){events.add(new Event(kind,depth,radius,color,alpha,bounds));}
}
''',
'android/graphics/ColorFilter.java': 'package android.graphics; public class ColorFilter {}',
'android/graphics/PorterDuff.java': 'package android.graphics; public class PorterDuff {public enum Mode{SRC_IN,MULTIPLY,SRC_ATOP}}',
'android/graphics/PixelFormat.java': 'package android.graphics; public class PixelFormat {public static final int TRANSLUCENT=-3;}',
'android/content/res/ColorStateList.java': 'package android.content.res; public class ColorStateList {public final int color;private ColorStateList(int c){color=c;} public static ColorStateList valueOf(int c){return new ColorStateList(c);}}',
'android/graphics/drawable/Drawable.java': r'''package android.graphics.drawable;
import android.graphics.*;import android.content.res.ColorStateList;import java.lang.ref.WeakReference;import java.util.Arrays;
public class Drawable {
 public interface Callback {void invalidateDrawable(Drawable who);void scheduleDrawable(Drawable who,Runnable what,long when);void unscheduleDrawable(Drawable who,Runnable what);}
 private WeakReference<Callback> callback;private final Rect bounds=new Rect();private int alpha=255,level=0,layoutDirection=0;private int[] state=new int[0];private boolean visible=true;
 public ColorStateList tintList;public PorterDuff.Mode tintMode;public ColorFilter colorFilter;public int jumps=0,stateCalls=0,levelCalls=0;
 public void draw(Canvas c){} public int getAlpha(){return alpha;} public void setAlpha(int a){alpha=a;invalidateSelf();} public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 public Rect getBounds(){return bounds;}public void setBounds(Rect r){setBounds(r.left,r.top,r.right,r.bottom);}public void setBounds(int l,int t,int r,int b){bounds.set(l,t,r,b);onBoundsChange(bounds);}protected void onBoundsChange(Rect r){}
 public Callback getCallback(){return callback==null?null:callback.get();}public void setCallback(Callback c){callback=c==null?null:new WeakReference<>(c);}
 public void invalidateSelf(){Callback c=getCallback();if(c!=null)c.invalidateDrawable(this);}public void scheduleSelf(Runnable r,long t){Callback c=getCallback();if(c!=null)c.scheduleDrawable(this,r,t);}public void unscheduleSelf(Runnable r){Callback c=getCallback();if(c!=null)c.unscheduleDrawable(this,r);}
 public int[] getState(){return state;}public boolean setState(int[] s){stateCalls++;if(Arrays.equals(state,s))return false;state=s.clone();return onStateChange(state);}protected boolean onStateChange(int[] s){return true;}public boolean isStateful(){return true;}
 public int getLevel(){return level;}public boolean setLevel(int l){levelCalls++;if(level==l)return false;level=l;return onLevelChange(l);}protected boolean onLevelChange(int l){return true;}
 public int getLayoutDirection(){return layoutDirection;}public boolean setLayoutDirection(int d){layoutDirection=d;return onLayoutDirectionChanged(d);}public boolean onLayoutDirectionChanged(int d){return true;}
 public boolean isVisible(){return visible;}public boolean setVisible(boolean v,boolean restart){boolean changed=visible!=v;visible=v;return changed;}public boolean getPadding(Rect r){return false;}
 public void setColorFilter(ColorFilter f){colorFilter=f;}public ColorFilter getColorFilter(){return colorFilter;}public void setTint(int c){setTintList(ColorStateList.valueOf(c));}public void setTintList(ColorStateList c){tintList=c;}public void setTintMode(PorterDuff.Mode m){tintMode=m;}public void jumpToCurrentState(){jumps++;}public int getIntrinsicWidth(){return -1;}public int getIntrinsicHeight(){return -1;}
}
''',
'android/graphics/drawable/DrawableWrapper.java': r'''package android.graphics.drawable;
import android.graphics.*;import android.content.res.ColorStateList;
public class DrawableWrapper extends Drawable implements Drawable.Callback {
 private Drawable drawable;public DrawableWrapper(Drawable d){setDrawable(d);}public Drawable getDrawable(){return drawable;}
 public void setDrawable(Drawable d){if(drawable!=null)drawable.setCallback(null);drawable=d;if(d!=null){d.setCallback(this);d.setVisible(isVisible(),true);d.setState(getState());d.setLevel(getLevel());d.setBounds(getBounds());d.setLayoutDirection(getLayoutDirection());}invalidateSelf();}
 public void draw(Canvas c){if(drawable!=null)drawable.draw(c);}protected void onBoundsChange(Rect r){if(drawable!=null)drawable.setBounds(r);}protected boolean onStateChange(int[] s){return drawable!=null&&drawable.setState(s);}protected boolean onLevelChange(int l){return drawable!=null&&drawable.setLevel(l);}public boolean onLayoutDirectionChanged(int d){return drawable!=null&&drawable.setLayoutDirection(d);}
 public void setAlpha(int a){if(drawable!=null)drawable.setAlpha(a);}public int getAlpha(){return drawable==null?255:drawable.getAlpha();}public boolean setVisible(boolean v,boolean restart){boolean result=super.setVisible(v,restart);if(drawable!=null)result=drawable.setVisible(v,restart)||result;return result;}
 public boolean getPadding(Rect r){return drawable!=null&&drawable.getPadding(r);}public void setColorFilter(ColorFilter f){if(drawable!=null)drawable.setColorFilter(f);}public ColorFilter getColorFilter(){return drawable==null?null:drawable.getColorFilter();}public void setTintList(ColorStateList c){if(drawable!=null)drawable.setTintList(c);}public void setTintMode(PorterDuff.Mode m){if(drawable!=null)drawable.setTintMode(m);}public void jumpToCurrentState(){if(drawable!=null)drawable.jumpToCurrentState();}public boolean isStateful(){return drawable!=null&&drawable.isStateful();}
 public int getIntrinsicWidth(){return drawable==null?-1:drawable.getIntrinsicWidth();}public int getIntrinsicHeight(){return drawable==null?-1:drawable.getIntrinsicHeight();}
 public void invalidateDrawable(Drawable d){invalidateSelf();}public void scheduleDrawable(Drawable d,Runnable r,long t){scheduleSelf(r,t);}public void unscheduleDrawable(Drawable d,Runnable r){unscheduleSelf(r);}
}
''',
'android/graphics/drawable/GradientDrawable.java': r'''package android.graphics.drawable;
import android.graphics.*;
public class GradientDrawable extends Drawable {private float cornerRadius;public int fillColor,strokeWidth,strokeColor;public void setColor(int c){fillColor=c;}public void setStroke(int w,int c){strokeWidth=w;strokeColor=c;}public void setCornerRadius(float r){cornerRadius=r;}public float getCornerRadius(){return cornerRadius;}public void draw(Canvas c){c.record("border",cornerRadius,strokeColor,getAlpha(),getBounds());}}
''',
}

VIEW = r'''package android.view
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
open class ViewOutlineProvider {open fun getOutline(view:View,outline:android.graphics.Outline){}}
class ViewOverlay {
 val drawables=mutableListOf<Drawable>();val added=mutableListOf<Drawable>();val removed=mutableListOf<Drawable>();var failAdd=false
 fun add(d:Drawable){if(failAdd)error("INERT_OVERLAY_ADD_FAILURE");drawables+=d;added+=d}
 fun remove(d:Drawable){drawables.remove(d);removed+=d}
}
open class View(val context:Context):Drawable.Callback {
 class MeasureSpec {companion object {const val EXACTLY=1073741824;fun getSize(s:Int)=s and 0x3fffffff}}
 fun interface OnClickListener {fun onClick(view:View)}
 fun interface OnLayoutChangeListener {fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,ol:Int,ot:Int,or:Int,ob:Int)}
 var id=0;var parent:ViewGroup?=null;var layoutParams:ViewGroup.LayoutParams?=null
 private var attachedOverride:Boolean?=null;private var shownOverride=true
 var isAttachedToWindow:Boolean get()=attachedOverride?:parent?.isAttachedToWindow?:false;set(value){attachedOverride=value}
 var isShown:Boolean get()=shownOverride&&visibility==VISIBLE&&(parent?.isShown?:true);set(value){shownOverride=value}
 var translationX=0f;var translationY=0f;var left=0;var top=0;var scrollX=0;var scrollY=0
 var visibility=VISIBLE;var minimumHeight=0;var width=0;var height=0;var padding=intArrayOf(0,0,0,0);var paddingCalls=0
 val paddingLeft get()=padding[0];val paddingTop get()=padding[1];val paddingRight get()=padding[2];val paddingBottom get()=padding[3]
 var outlineWrites=0;var clipWrites=0
 var outlineProvider:ViewOutlineProvider?=null;set(v){outlineWrites++;field=v}
 var clipToOutline=false;set(v){clipWrites++;field=v}
 var outlineInvalidations=0;fun invalidateOutline(){outlineInvalidations++}
 var alpha=1f;var scaleX=1f;var scaleY=1f;var rotation=0f;var rotationX=0f;var rotationY=0f
 var invalidations=0;var schedules=0;var unschedules=0;fun invalidate(){invalidations++}
 override fun invalidateDrawable(who:Drawable){invalidations++}
 override fun scheduleDrawable(who:Drawable,what:Runnable,whenMillis:Long){schedules++}
 override fun unscheduleDrawable(who:Drawable,what:Runnable){unschedules++}
 var failBackgroundOnce=false;var failBackgroundAfterAssignOnce=false;var backgroundSets=0
 var drawableState=intArrayOf(1,16842919);var backgroundTintList:Any?=Any();var backgroundTintMode:Any?=Any()
 var background:Drawable?=null
  set(value){
   if(failBackgroundOnce){failBackgroundOnce=false;error("INERT_BACKGROUND_SET_FAILURE")}
   field?.callback=null;field=value;backgroundSets++
   value?.let{it.callback=this;it.state=drawableState;it.setVisible(visibility==VISIBLE,false);it.setBounds(0,0,width,height)
    val r=Rect();if(it.getPadding(r))setPadding(r.left,r.top,r.right,r.bottom)}
   if(failBackgroundAfterAssignOnce){failBackgroundAfterAssignOnce=false;error("INERT_BACKGROUND_POST_ASSIGN_FAILURE")}
  }
 var overScrollMode=0;var viewTreeObserver=ViewTreeObserver();val overlay=ViewOverlay()
 var click:((View)->Unit)?=null;var clickWrites=0;var touchListener:Any?=Any();var inputListener:Any?=Any();var focusListener:Any?=Any();var isEnabled=true
 val layoutListeners=mutableListOf<OnLayoutChangeListener>();var layoutListenerAdds=0;var layoutListenerRemoves=0
 fun setOnClickListener(l:(View)->Unit){click=l;clickWrites++};fun performClick(){click?.invoke(this)}
 fun addOnLayoutChangeListener(l:OnLayoutChangeListener){layoutListeners+=l;layoutListenerAdds++}
 fun removeOnLayoutChangeListener(l:OnLayoutChangeListener){if(layoutListeners.remove(l))layoutListenerRemoves++}
 fun setBackgroundColor(c:Int){};fun setPadding(l:Int,t:Int,r:Int,b:Int){paddingCalls++;padding=intArrayOf(l,t,r,b)}
 open fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int){}
 fun resize(w:Int,h:Int){val ow=width;val oh=height;width=w;height=h;background?.setBounds(0,0,w,h);onSizeChanged(w,h,ow,oh);layoutListeners.toList().forEach{it.onLayoutChange(this,0,0,w,h,0,0,ow,oh)}}
 fun getLocationInWindow(p:IntArray){var x=left+translationX;var y=top+translationY;var n=parent;while(n!=null){x+=n.left+n.translationX-n.scrollX;y+=n.top+n.translationY-n.scrollY;n=n.parent};p[0]=x.toInt();p[1]=y.toInt()}
 protected open fun onDraw(c:Canvas){};protected open fun dispatchDraw(c:Canvas){}
 fun draw(c:Canvas){background?.setBounds(0,0,width,height);background?.draw(c);onDraw(c);dispatchDraw(c);overlay.drawables.toList().forEach{it.draw(c)}}
 companion object {const val VISIBLE=0;const val INVISIBLE=4;const val GONE=8;const val OVER_SCROLL_NEVER=2}
}
open class ViewGroup(c:Context):View(c) {
 val children=mutableListOf<View>();val childCount get()=children.size
 open class LayoutParams(var width:Int,var height:Int)
 fun getChildAt(i:Int)=children[i];fun indexOfChild(v:View)=children.indexOf(v)
 fun addView(v:View,p:LayoutParams)=addView(v,children.size,p)
 fun addView(v:View,i:Int,p:LayoutParams){check(v.parent==null);children.add(i,v);v.parent=this;v.layoutParams=p}
 fun removeView(v:View){if(children.remove(v))v.parent=null}
 override fun dispatchDraw(c:Canvas){children.filter{it.visibility==VISIBLE}.forEach{it.draw(c)}}
}
class ViewTreeObserver {
 var isAlive=true;val listeners=mutableListOf<OnPreDrawListener>();var adds=0;var removes=0;var failAdd=false
 fun interface OnPreDrawListener {fun onPreDraw():Boolean}
 fun addOnPreDrawListener(l:OnPreDrawListener){if(failAdd)error("INERT_PREDRAW_ADD_FAILURE");listeners+=l;adds++}
 fun removeOnPreDrawListener(l:OnPreDrawListener){check(listeners.remove(l));removes++}
 fun draw(){listeners.toList().forEach{check(it.onPreDraw())}}
 fun interface OnWindowFocusChangeListener {fun onWindowFocusChanged(hasFocus:Boolean)}
 val focusListeners=mutableListOf<OnWindowFocusChangeListener>()
 fun addOnWindowFocusChangeListener(l:OnWindowFocusChangeListener){focusListeners+=l};fun removeOnWindowFocusChangeListener(l:OnWindowFocusChangeListener){focusListeners.remove(l)}
 fun dispatchWindowFocusChanged(value:Boolean){focusListeners.toList().forEach{it.onWindowFocusChanged(value)}}
}
class Window(context:Context){val decorView=View(context)}
object Gravity {const val CENTER_VERTICAL=16}
'''


def fixture_stubs(label, generated):
    """Export shared fixture map. Compile .java entries before .kt entries."""
    stubs = LEGACY['fixture_stubs'](label, generated)
    stubs.update(JAVA_STUBS)
    stubs['View.kt'] = VIEW
    stubs['Graphics.kt'] = '''package android.graphics
object Color {const val TRANSPARENT=0;const val WHITE=-1}
class Outline {var rounds=0;var clears=0;var lastRect=intArrayOf();var radius=0f;fun setEmpty(){clears++};fun setRoundRect(l:Int,t:Int,r:Int,b:Int,radius:Float){rounds++;lastRect=intArrayOf(l,t,r,b);this.radius=radius}}
'''
    del stubs['Drawable.kt']
    widget = stubs['Widget.kt']
    widget = widget.replace('class Button(c:Context):View(c)', 'class Button(c:Context):TextView(c)')
    # Button originally owns text; the actual inner editor is the only text/cursor draw probe.
    stubs['Widget.kt'] = widget
    native = stubs['Native.kt']
    native = native.replace('val input=NativeEdit(c)', 'val innerEdit=NativeEdit(c);val input=FrameLayout(c)')
    native = native.replace('init {inputSurface.addView(input,',
                            'init {input.addView(innerEdit,android.view.ViewGroup.LayoutParams(300,44));inputSurface.addView(input,')
    native = native.replace('var textColorState:Any=Any()}', '''var textColorState:Any=Any()
 override fun onDraw(c:android.graphics.Canvas){c.record("text",0f,0,255,null);c.record("cursor",0f,0,255,null)}
}''')
    stubs['Native.kt'] = native
    return stubs


TEST = r'''package PACKAGE.xposed
import android.app.*
import android.content.*
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.os.*
import android.view.*
import android.widget.*
import com.tencent.mm.pluginsdk.ui.chat.*
import PACKAGE.config.*
import io.github.libxposed.api.XposedInterface as X
import java.lang.ref.WeakReference
import java.lang.reflect.*
private var checks=0
private fun ok(v:Boolean,label:String){check(v){"check ${checks+1}: $label"};checks++}
private const val KEY="composer_capsule_color"
private fun argb(s:String)=(0xff000000L or s.removePrefix("#").toLong(16)).toInt()
private class Prefs:SharedPreferences {
 var quick=false;var badType=false;val values=mutableMapOf<String,String?>();val listeners=mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>();val reads=mutableListOf<String>()
 override fun getBoolean(k:String,d:Boolean)=quick
 override fun getString(k:String,d:String?):String?{reads+=k;if(k==KEY&&badType)throw ClassCastException("INERT");return if(values.containsKey(k))values[k] else d}
 override fun registerOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listeners+=l}
 override fun unregisterOnSharedPreferenceChangeListener(l:SharedPreferences.OnSharedPreferenceChangeListener){listeners.remove(l)}
 fun color(s:String?){values[KEY]=s;listeners.toList().forEach{it.onSharedPreferenceChanged(this,KEY)}}
 fun quick(v:Boolean){quick=v;listeners.toList().forEach{it.onSharedPreferenceChanged(this,WechatThemeOptions.KEY_CHAT_QUICK_BAR)}}
}
private class Engine:X {
 val hooks=linkedMapOf<Method,X.Hooker>();var attempts=0;var failAt=0;var unhooks=0;var first:((Method,X.Hooker)->Unit)?=null
 override fun hook(method:Executable):X.HookBuilder=object:X.HookBuilder{
  override fun setId(s:String):X.HookBuilder=this
  override fun intercept(h:X.Hooker):X.HookHandle{attempts++;if(attempts==failAt)error("INERT_INSTALL_FAILURE");val m=method as Method;hooks[m]=h;if(attempts==1)first?.invoke(m,h);return object:X.HookHandle{override fun unhook(){unhooks++;hooks.remove(m)}}}
 }
}
private class Call(val footer:ChatFooter,val method:Method,val arguments:List<Any?>):X.Chain {
 var proceeds=0;override fun getThisObject():Any=footer;override fun getArgs()=arguments
 override fun proceed():Any?{proceeds++;try{return method.invoke(footer,*arguments.toTypedArray())}catch(e:InvocationTargetException){throw e.targetException}}
}
private class F(val prefs:Prefs=Prefs(),val engine:Engine=Engine()) {
 val app=Application();val reports=mutableListOf<String>();val runtime=ChatQuickBarRuntime(engine,app,prefs){s,e->reports+=s+":"+e?.javaClass?.simpleName}
 init{runtime.install(ClassLoader.getSystemClassLoader())}
 fun invoke(t:T,n:String,args:List<Any?> = emptyList()){val m=engine.hooks.keys.single{it.name==n};val c=Call(t.footer,m,args);engine.hooks.getValue(m).intercept(c);ok(c.proceeds==1,"$n preserves native exactly once")}
 fun attach(t:T)=invoke(t,"onAttachedToWindow");fun detach(t:T)=invoke(t,"onDetachedFromWindow");fun rename(t:T)=invoke(t,"setUserName",listOf("bob"));fun drain(){Handler.drain()}
}
private class NativeBg(val label:String,val nativePadding:IntArray=intArrayOf(7,8,9,10)):Drawable(){
 var failDraw=false
 override fun draw(c:Canvas){c.record("native:$label",0f,0,alpha,bounds);if(failDraw)error("INERT_NATIVE_DRAW_FAILURE")}
 override fun getPadding(r:Rect):Boolean{r.set(nativePadding[0],nativePadding[1],nativePadding[2],nativePadding[3]);return true}
 override fun getIntrinsicWidth()=77;override fun getIntrinsicHeight()=33
}
private class T(val owner:Activity=Activity(),wrong:Boolean=false){
 val root:ViewGroup=if(wrong)FrameLayout(owner) else ChattingUILayout(owner);val parent=ChattingScrollLayout(owner);val footer=ChatFooter(owner)
 val q=footer.inputSurface;val voice=footer.voiceInput;val outer=footer.input;val inner=footer.innerEdit
 val qNative=NativeBg("q");val voiceNative=NativeBg("voice")
 init {root.id=0x7f0a0f6e;parent.id=0x7f0a109a;parent.orientation=LinearLayout.VERTICAL;footer.id=0x7f0a4be6
  root.addView(parent,ViewGroup.LayoutParams(-1,-1));parent.addView(footer,ViewGroup.LayoutParams(300,60))
  q.resize(300,44);outer.resize(300,44);inner.resize(300,44);voice.resize(72,44)
  q.background=qNative;voice.background=voiceNative;q.setPadding(0,0,0,0);voice.setPadding(0,0,0,0);outer.setPadding(0,0,0,0)
  qNative.level=3701;voiceNative.level=930;qNative.layoutDirection=1;voiceNative.layoutDirection=1
  qNative.setTint(0x123456);voiceNative.setTint(0x654321);qNative.setTintMode(PorterDuff.Mode.MULTIPLY)
  qNative.colorFilter=ColorFilter();voice.text="按住说话";outer.touchListener=Any();q.setOnClickListener{};voice.setOnClickListener{}
 }
 fun predraw(){footer.viewTreeObserver.draw()}
 fun qShape()=q.background as DrawableWrapper
 fun vShape()=voice.background as DrawableWrapper
 fun bars()=parent.children.filterIsInstance<HorizontalScrollView>()
 fun draw(view:View=q)=Canvas().also{view.draw(it)}
}
private class State(val t:T){
 val views=listOf<View>(t.q,t.voice,t.outer,t.inner,t.footer.transcribeInput,t.footer.innerTranscribe,t.footer.plusButton,t.footer.audioButton)
 val padding=views.map{it.padding.copyOf()};val outlines=views.map{it.outlineProvider};val clip=views.map{it.clipToOutline}
 val outlineWrites=views.map{it.outlineWrites};val clipWrites=views.map{it.clipWrites};val clickWrites=views.map{it.clickWrites}
 val touches=views.map{it.touchListener};val inputs=views.map{it.inputListener};val focus=views.map{it.focusListener};val clicks=views.map{it.click}
 val parents=views.map{it.parent};val params=views.map{it.layoutParams};val tints=views.map{it.backgroundTintList};val modes=views.map{it.backgroundTintMode}
 val draft=t.inner.text;val conn=t.inner.inputConnection;val type=t.inner.inputType;val ime=t.inner.imeOptions;val textColors=t.inner.textColorState;val wrapper=t.footer.getToSendEt()
 fun intact()=views.indices.all{i->val v=views[i];v.padding.contentEquals(padding[i])&&v.outlineProvider===outlines[i]&&v.clipToOutline==clip[i]&&v.outlineWrites==outlineWrites[i]&&v.clipWrites==clipWrites[i]&&v.clickWrites==clickWrites[i]&&v.touchListener===touches[i]&&v.inputListener===inputs[i]&&v.focusListener===focus[i]&&v.click===clicks[i]&&v.parent===parents[i]&&v.layoutParams===params[i]&&v.backgroundTintList===tints[i]&&v.backgroundTintMode===modes[i]}&&t.inner.text===draft&&t.inner.inputConnection===conn&&t.inner.inputType==type&&t.inner.imeOptions==ime&&t.inner.textColorState===textColors&&t.footer.getToSendEt()===wrapper&&wrapper.k()===t.outer
}
private fun expectedBorder(t:T,view:View):Rect {
 val f=IntArray(2);val v=IntArray(2);t.footer.getLocationInWindow(f);view.getLocationInWindow(v)
 return Rect(v[0]-f[0],v[1]-f[1],v[0]-f[0]+view.width,v[1]-f[1]+view.height)
}
private fun borderOrNull(c:Canvas,t:T,view:View):Canvas.Event? {
 val e=expectedBorder(t,view)
 return c.events.singleOrNull{it.kind=="border"&&it.bounds!=null&&it.bounds.left==e.left&&it.bounds.top==e.top&&it.bounds.right==e.right&&it.bounds.bottom==e.bottom}
}
private fun borderAt(c:Canvas,t:T,view:View)=borderOrNull(c,t,view)?:error("missing capsule overlay border")
private fun round(t:T,color:String,r:Float=22f,alpha:Int=255,view:View=t.q):Canvas {
 val c=t.draw(t.footer);val events=c.events;val b=borderAt(c,t,view)
 ok(b.radius==r&&b.color==argb(color)&&b.alpha==alpha,"full selected 2dp overlay border radius=$r alpha=$alpha")
 val natives=events.filter{it.kind.startsWith("native:")}
 ok(natives.size==2&&natives.all{it.depth==1},"both native backgrounds draw inside their rounded wrapper clip")
 val borders=events.filter{it.kind=="border"}
 ok(borders.size==2&&borders.all{it.depth==0},"both capsule borders draw in the unclipped footer overlay")
 val firstBorder=events.indexOfFirst{it.kind=="border"}
 ok(firstBorder>events.indexOfLast{it.kind.startsWith("native:")}&&firstBorder>events.indexOfLast{it.kind=="text"}&&
    firstBorder>events.indexOfLast{it.kind=="cursor"},"footer overlay borders draw last, after native backgrounds, text and cursor")
 ok(c.clipDepth==0&&c.saveCount==1,"background leaves caller canvas unchanged")
 val text=events.single{it.kind=="text"};val cursor=events.single{it.kind=="cursor"}
 ok(text.depth==0&&cursor.depth==0,"child text and cursor draw without capsule clip")
 return c
}
private fun states(f:F,t:T):List<*> {val field=f.runtime.javaClass.getDeclaredField("composerStrokes").apply{isAccessible=true};return (field.get(f.runtime) as java.util.WeakHashMap<*,*>)[t.footer] as List<*>}
private fun ownership(f:F,t:T){
 val states=states(f,t);ok(states.size==2,"exactly two ownership records")
 for(s in states){val value=s!!;val fields=value.javaClass.declaredFields.associateBy{it.name}
   for(name in listOf("target","host","observer"))ok(fields.getValue(name).apply{isAccessible=true}.get(value) is WeakReference<*>,"state $name is weak")
   val shape=fields.getValue("drawable").apply{isAccessible=true}.get(value)
   ok(shape is DrawableWrapper&&shape !is WeakReference<*>,"state strongly keeps wrapper across theme replacement until next frame")
   val border=fields.getValue("border").apply{isAccessible=true}.get(value)
   ok(border is GradientDrawable&&border in t.footer.overlay.drawables,"state owns one live footer overlay border")
   val listener=fields.getValue("listener").apply{isAccessible=true}.get(value)
   ok(listener is ViewTreeObserver.OnPreDrawListener,"state exposes its registered predraw observer")
   val captured=listener.javaClass.declaredFields.filter{!Modifier.isStatic(it.modifiers)}.map{it.isAccessible=true;it.get(listener)}
   ok(captured.none{it is View||it is Drawable||it is ViewTreeObserver||it===value},"observer callback does not strongly capture any View, drawable, state or observer")
   ok(shape.javaClass.declaredFields.filter{!Modifier.isStatic(it.modifiers)}.none{it.isAccessible=true;it.get(shape) is View},"background wrapper contains no strong View reference")
 }
}
private fun negative(){
 val f=F();val t=T();val s=State(t);f.attach(t);val shapes=t.footer.overlay.drawables.filterIsInstance<GradientDrawable>()
 ok(shapes.size==2,"previous implementation installs both old overlay shapes")
 ok(!shapes.first().isVisible&&shapes.first().bounds.width()==0,"REPRODUCED old outer zero-padding gap hides input capsule")
 ok(t.q.background===t.qNative&&t.voice.background===t.voiceNative,"REPRODUCED old backgrounds remain native rectangular delegates")
 ok(t.draw(t.voice).events.none{it.kind=="clip"},"REPRODUCED old voice rectangle never receives round background clip")
 ok(s.intact(),"negative control keeps actual outer+nested edit fixture")
 println("PASS $checks previous composer negative-control assertions")
}
private fun suite(){
 val p=Prefs().apply{values[KEY]="#12aBcD"};val f=F(p);val t=T();val native=State(t)
 val qPadding=t.q.paddingCalls;val vPadding=t.voice.paddingCalls;val nativeTint=t.qNative.tintList;val nativeFilter=t.qNative.colorFilter
 f.attach(t)
 ok(t.outer.children.single()===t.inner,"actual getter returns outer container with nested text control")
 ok(t.qShape().drawable===t.qNative&&t.vShape().drawable===t.voiceNative,"only verified surface and voice receive single delegate wrappers")
 ok(t.outer.background==null&&t.inner.background==null&&t.footer.plusButton.background==null&&t.footer.transcribeInput.background==null,"editor and adjacent decoys get no background replacement")
 ok(KEY in p.reads&&t.bars().isEmpty(),"startup reads saved color while quick bar disabled")
 val qs=t.qShape();val vs=t.vShape();round(t,"12ABCD");round(t,"12ABCD",view=t.voice)
 val strokes=t.footer.overlay.drawables.filterIsInstance<GradientDrawable>()
 ok(strokes.size==2&&strokes.all{it.strokeWidth==2}&&qs.javaClass.declaredFields.none{it.name=="border"},"wrapper clips backgrounds while the footer overlay owns two 2dp strokes")
 ok(t.q.padding.contentEquals(intArrayOf(0,0,0,0))&&t.voice.padding.contentEquals(intArrayOf(0,0,0,0))&&t.q.paddingCalls>qPadding&&t.voice.paddingCalls>vPadding,"background installation restores zero padding copied by native View setter")
 ok(t.qNative.level==3701&&t.voiceNative.level==930&&t.qNative.state.contentEquals(t.q.drawableState),"native nonzero level and host pressed state survive adoption")
 ok(t.qNative.tintList===nativeTint&&t.qNative.colorFilter===nativeFilter&&t.qNative.tintMode==PorterDuff.Mode.MULTIPLY,"adoption retains native tint and color filter")
 ok(t.qNative.callback===qs&&qs.callback===t.q&&t.voiceNative.callback===vs&&vs.callback===t.voice,"callback chain repaired after View clears original callback")
 ok(native.intact(),"install keeps all native outline/clipping/listeners/text/IME/padding state")
 ownership(f,t)
 val callbacks=t.footer.viewTreeObserver.listeners.toList();val strokeList=t.footer.overlay.drawables.toList();val strokeAdds=t.footer.overlay.added.size
 p.color(" #FFaAbBcC ");f.drain()
 ok(t.qShape()===qs&&t.vShape()===vs&&t.footer.viewTreeObserver.listeners==callbacks&&t.footer.overlay.drawables==strokeList&&t.footer.overlay.added.size==strokeAdds,"live color update reuses wrappers, overlay strokes and exact observers in place")
 round(t,"AABBCC");round(t,"AABBCC",view=t.voice);ok(native.intact(),"live color preserves native input and gesture state")
 f.rename(t);ok(t.qShape()===qs&&t.footer.viewTreeObserver.listeners==callbacks&&t.footer.overlay.drawables==strokeList,"ordinary rebind never stacks wrappers, strokes or observers")
 p.quick(true);f.drain();val bar=t.bars().single();p.color("#010203");f.drain();ok(t.bars().single()===bar&&t.qShape()===qs,"color update leaves quick bar mounted");p.quick(false);f.drain()
 for(d in listOf(1,2,3)){
  val dense=T();dense.owner.resources.displayMetrics.density=d.toFloat();dense.q.resize(300*d,44*d);dense.outer.resize(300*d,44*d);dense.inner.resize(300*d,44*d);val df=F();df.attach(dense)
  dense.predraw();round(dense,"BFC7D5",22f*d)
  dense.q.resize(300*d,144*d);dense.outer.resize(300*d,144*d);dense.inner.resize(300*d,144*d);dense.inner.lineCount=6;dense.predraw();round(dense,"BFC7D5",22f*d)
  ok(borderAt(dense.draw(dense.footer),dense,dense.q).radius<dense.q.height/2f,"six-line 144dp remains capped at22dp, not large oval")
  dense.q.resize(100*d,20*d);dense.outer.resize(100*d,20*d);dense.predraw();round(dense,"BFC7D5",10f*d);df.detach(dense)
 }
 val invalidations=t.q.invalidations;t.qNative.invalidateSelf();t.qNative.scheduleSelf(Runnable{},20);t.qNative.unscheduleSelf(Runnable{})
 ok(t.q.invalidations>invalidations&&t.q.schedules==1&&t.q.unschedules==1,"delegate invalidation and scheduling reach native host")
 qs.state=intArrayOf(16842910,16842919);qs.level=123;qs.setTint(0x778899);qs.setTintMode(PorterDuff.Mode.SRC_ATOP);val filter=ColorFilter();qs.setColorFilter(filter);qs.jumpToCurrentState()
 ok(t.qNative.state.contentEquals(qs.state),"pressed/state calls delegate unchanged")
 ok(t.qNative.level==123,"level call delegates unchanged")
 ok(t.qNative.tintList.color==0x778899&&t.qNative.tintMode==PorterDuff.Mode.SRC_ATOP,"tint calls delegate unchanged")
 ok(t.qNative.colorFilter===filter,"color filter call delegates unchanged")
 ok(t.qNative.jumps==1,"jump call delegates unchanged")
 ok(qs.getIntrinsicWidth()==77&&qs.getIntrinsicHeight()==33&&qs.isStateful,"native intrinsic and selector behavior delegate")
 val priorInvalidations=t.q.invalidations;qs.alpha=128;ok(t.qNative.alpha==128&&t.q.invalidations>priorInvalidations,"explicit wrapper alpha reaches native delegate and invalidates host");round(t,"010203");qs.alpha=255
 t.outer.visibility=View.GONE;t.predraw();val hidden=t.draw(t.footer)
 ok(hidden.events.single{it.kind=="native:q"}.depth==0&&borderOrNull(hidden,t,t.q)==null&&borderOrNull(hidden,t,t.voice)!=null,"hidden outer leaves q native background unrounded and removes only q overlay border")
 t.outer.visibility=View.VISIBLE;t.predraw();round(t,"010203")
 t.qNative.failDraw=true;val thrown=Canvas();ok(runCatching{t.footer.draw(thrown)}.isFailure&&thrown.clipDepth==0&&thrown.saveCount==1&&thrown.events.none{it.kind=="border"},"native draw exception restores canvas and propagates before the overlay border");t.qNative.failDraw=false
 val replacement=NativeBg("theme",intArrayOf(11,12,13,14)).apply{level=880;alpha=0};t.q.background=replacement;t.q.setPadding(0,0,0,0);t.predraw()
 ok(t.qShape()===qs&&qs.drawable===replacement&&replacement.callback===qs&&t.qNative.callback==null,"predraw rewraps latest native theme background without wrapper stack")
 ok(replacement.level==880&&replacement.alpha==0&&t.q.padding.contentEquals(intArrayOf(0,0,0,0)),"rewrap retains new level/native transparency and restores padding")
 round(t,"010203");ok(t.footer.viewTreeObserver.listeners==callbacks,"theme rewrap keeps exact observer registrations")
 f.detach(t);ok(t.q.background===replacement&&t.voice.background===t.voiceNative&&replacement.callback===t.q&&t.voiceNative.callback===t.voice,"detach restores latest original and native callback chain")
 ok(t.footer.overlay.drawables.filterIsInstance<GradientDrawable>().isEmpty(),"detach removes both owned overlay strokes")
 ok(qs.drawable==null&&vs.drawable==null&&t.footer.viewTreeObserver.listeners.isEmpty(),"detach releases delegates and all owned observers")
 ok(native.intact(),"detach leaves native outline/clipping/text/listeners/IME/padding identical")
 val replaced=T();val rf=F();rf.attach(replaced);val other=NativeBg("unobserved");replaced.q.background=other;val otherPadding=replaced.q.padding.copyOf();rf.detach(replaced)
 ok(replaced.q.background===other&&other.callback===replaced.q&&replaced.q.padding.contentEquals(otherPadding),"detach before predraw preserves unobserved host background and padding replacement")
 val reused=T();val reuseF=F();reuseF.attach(reused);val elsewhere=View(reused.owner);elsewhere.background=reused.qNative;reused.q.background=NativeBg("new");reuseF.detach(reused)
 ok(reused.qNative.callback===elsewhere,"release preserves callback when native drawable has been reused elsewhere")
 val doomed=T();val df=F();df.attach(doomed);df.app.destroyed(doomed.owner)
 ok(doomed.q.background===doomed.qNative&&doomed.voice.background===doomed.voiceNative&&doomed.footer.viewTreeObserver.listeners.isEmpty()&&doomed.footer.overlay.drawables.filterIsInstance<GradientDrawable>().isEmpty(),"owner destroy restores both native backgrounds and removes observers and strokes")
 for(after in listOf(false,true)){
  val broken=T();val bf=F();if(after)broken.q.failBackgroundAfterAssignOnce=true else broken.q.failBackgroundOnce=true
  bf.attach(broken);ok(broken.q.background===broken.qNative&&broken.qNative.callback===broken.q,"background installation failure rolls original/callback back afterAssign=$after")
  ok(borderOrNull(broken.draw(broken.footer),broken,broken.q)==null,"failed background installation removes that target's overlay stroke afterAssign=$after")
  ok(broken.q.padding.contentEquals(intArrayOf(0,0,0,0)),"failed installation restores padding afterAssign=$after")
  bf.detach(broken);ok(broken.footer.viewTreeObserver.listeners.isEmpty()&&broken.footer.overlay.drawables.filterIsInstance<GradientDrawable>().isEmpty(),"failed installation callback and remaining strokes are cleaned afterAssign=$after")
 }
 val observer=T();val of=F();observer.footer.viewTreeObserver.failAdd=true;of.attach(observer)
 ok(observer.q.background===observer.qNative&&observer.voice.background===observer.voiceNative&&observer.footer.viewTreeObserver.listeners.isEmpty()&&observer.footer.overlay.drawables.filterIsInstance<GradientDrawable>().isEmpty(),"observer registration failure does not mutate native backgrounds or install strokes")
 val rollback=T();val engine=Engine().apply{failAt=2};engine.first={m,h->val c=Call(rollback.footer,m,emptyList());h.intercept(c)};val rb=F(engine=engine)
 ok(engine.hooks.isEmpty()&&engine.unhooks==1&&rb.prefs.listeners.isEmpty()&&rb.app.lifecycleCallbacks.isEmpty(),"partial install unhooks and unregisters")
 ok(rollback.q.background===rollback.qNative&&rollback.voice.background===rollback.voiceNative&&rollback.footer.viewTreeObserver.listeners.isEmpty()&&rollback.footer.overlay.drawables.filterIsInstance<GradientDrawable>().isEmpty(),"partial install rolls back already installed backgrounds, observers and strokes")
 val bad=T();bad.q.id=7;bad.voice.id=8;F().attach(bad);ok(bad.q.background===bad.qNative&&bad.voice.background===bad.voiceNative,"unknown target IDs fail closed")
 val badRoot=T(wrong=true);F().attach(badRoot);ok(badRoot.q.background===badRoot.qNative,"unknown parent container fails closed")
 val reparent=T();val reparentF=F();reparentF.attach(reparent);reparent.q.removeView(reparent.outer);reparent.predraw();ok(reparent.q.background===reparent.qNative&&borderOrNull(reparent.draw(reparent.footer),reparent,reparent.q)==null,"invalid outer parent releases owned wrapper and q overlay border at predraw");reparentF.detach(reparent)
 val transparent=T();transparent.qNative.alpha=0;val tf=F();tf.attach(transparent);round(transparent,"BFC7D5");ok(transparent.qNative.alpha==0,"transparent delegate stays transparent while selected border stays opaque")
 val nullBg=T();nullBg.q.background=null;nullBg.voice.background=null;val nf=F();nf.attach(nullBg);val nc=nullBg.draw(nullBg.footer)
 ok(borderAt(nc,nullBg,nullBg.q).alpha==255&&borderAt(nc,nullBg,nullBg.voice).alpha==255&&nc.events.none{it.kind.startsWith("native:")},"null native backgrounds still draw both opaque overlay borders")
 nf.detach(nullBg);ok(nullBg.q.background==null&&nullBg.voice.background==null&&nullBg.footer.overlay.drawables.filterIsInstance<GradientDrawable>().isEmpty(),"null delegates restore null and remove overlay strokes")
 val corrupt=T();val cp=Prefs();val cf=F(cp);cf.attach(corrupt)
 for(raw in listOf<String?>(null,"bad","#80FFFFFF","#00123456","#12345","")){cp.color(raw);cf.drain();ok(borderAt(corrupt.draw(corrupt.footer),corrupt,corrupt.q).color==argb("BFC7D5"),"invalid preference $raw falls back to opaque default")}
 cp.badType=true;cp.color("#123456");cf.drain();ok(borderAt(corrupt.draw(corrupt.footer),corrupt,corrupt.q).color==argb("BFC7D5"),"wrong preference primitive safely defaults")
 ok(AlertDialog.created==0&&Handler.pendingDelayed()==0&&Handler.queue.isEmpty(),"no dialogs, delayed actions or queued business work")
 println("PASS $checks composer background JVM assertions")
}
fun main(args:Array<String>){if(args.firstOrNull()=="negative")negative() else suite()}
'''


def materialize_stubs(src, label, generated):
    """Return (java_files, kotlin_files); Java must compile first."""
    java, kotlin = [], []
    for name, text in fixture_stubs(label, generated).items():
        dest = src / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_text(text)
        (java if dest.suffix == '.java' else kotlin).append(dest)
    return java, kotlin


def run(command):
    proc = subprocess.run(list(map(str, command)), text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(proc.stdout, end='', flush=True)
    if proc.returncode:
        raise RuntimeError(f'command exited {proc.returncode}: {command[0]}\n{proc.stdout}')
    return proc.stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--target', choices=['overlay', 'generated'], default='generated')
    parser.add_argument('--host', choices=['both', *HOSTS], default='both')
    parser.add_argument('--cache', type=Path, default=ENV / 'gradle-user-home/caches/modules-2/files-2.1')
    parser.add_argument('--android-jar', type=Path, default=ENV / 'android-sdk/platforms/android-37.0/android.jar')
    parser.add_argument('--api-jar', type=Path, default=ENV / 'lib/libxposed-api-102.0.0.jar')
    parser.add_argument('--report', type=Path)
    args = parser.parse_args()
    report = dict(passed=False, target=args.target, scope='Exact runtime/options bytes; JVM typed drawing/state/ownership doubles plus actual Android37/API102 compile. No device, pixel rendering, WeChat, APK build or business execution.', results=[])
    try:
        for p in (args.android_jar, args.api_jar):
            if not p.is_file():
                raise AssertionError('missing actual Android37/API102 compile input: ' + str(p))
        jar = LEGACY['jar']
        stdlib = jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
        annotations = jar(args.cache, 'org.jetbrains', 'annotations', '13.0')
        compiler = [jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib, annotations,
                    jar(args.cache, 'org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
                    jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]
        compiler_cmd = ['java', '-cp', ':'.join(map(str, compiler)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
        hosts = HOSTS if args.host == 'both' else (args.host,)
        # The old runtime is never patched, regenerated, or silently skipped.
        if not PREVIOUS.is_file() or LEGACY['digest'](PREVIOUS) != PREVIOUS_SHA256:
            raise AssertionError('pinned previous runtime evidence missing or changed: ' + str(PREVIOUS))
        jobs = [(host, args.target, False) for host in hosts] + [('v8080', 'overlay', True)]
        with tempfile.TemporaryDirectory(prefix='blackear-composer-background-') as temp:
            for label, target, negative in jobs:
                case = label + ('-previous' if negative else '')
                actual = LEGACY['source_paths'](label, target)
                if negative:
                    actual[0] = PREVIOUS
                hashes = {str(p): LEGACY['digest'](p) for p in actual}
                namespace = BASE + ('.' + label if target == 'generated' else '')
                host = Path(temp) / case
                src = host / 'src';src.mkdir(parents=True)
                classes = host / 'classes';classes.mkdir()
                projected = []
                for i, path in enumerate(actual):
                    dest = src / ('ChatQuickBarRuntime.kt' if negative and i == 0 else path.name)
                    dest.write_bytes(path.read_bytes())
                    assert LEGACY['digest'](dest) == LEGACY['digest'](path), 'production bytes modified'
                    projected.append(dest)
                text = TEST.replace('PACKAGE', namespace)
                for key in ('root', 'parent', 'footer', 'edit', 'surface', 'voice'):
                    text = text.replace(CONTRACTS['v8080'][key], CONTRACTS[label][key])
                text = text.replace('wrapper.k()', 'wrapper.' + CONTRACTS[label]['inputMethod'] + '()')
                test = src / 'ComposerBackgroundTest.kt';test.write_text(text)
                java, kotlin = materialize_stubs(src, label, target == 'generated')
                api = src / 'XposedInterface.java';api.write_text(LEGACY['literal_assignment'](ROOT / 'engines/v8080/tests/verify-chat-quick-runtime.py', 'api'))
                print('VERIFY', case, target, 'exact sources', flush=True)
                run(['javac', '-d', classes, *java, api])
                cp = ':'.join(map(str, [classes, stdlib, annotations]))
                run([*compiler_cmd, '-classpath', cp, '-d', classes, *projected, *kotlin, test])
                output = run(['java', '-cp', cp, namespace + '.xposed.ComposerBackgroundTestKt', *(['negative'] if negative else [])])
                marker = re.search(r'PASS (\d+) (?:composer background JVM|previous composer negative-control) assertions', output)
                if not marker:
                    raise AssertionError('missing explicit pass marker for ' + case)
                result = dict(host=label, target=target, negativeControl=negative, sourceHashes=hashes,
                              jvmAssertions=int(marker.group(1)), productionBytesUnchanged=True)
                if not negative:
                    sdk = host / 'sdk';sdk.mkdir()
                    chip = src / 'SdkCompileChip.kt';chip.write_text(f'''package {namespace}.ui
import android.app.Activity
import android.widget.Button
internal object ChatQuickActionChip {{ fun slotWidth(viewportPx:Int,density:Float)=viewportPx; fun create(activity:Activity,semantic:Int,title:String,night:Boolean)=Button(activity).apply{{text=title}} }}''')
                    actions = src / 'SdkCompileActions.kt';actions.write_text(f'''package {namespace}.xposed
import android.view.View
internal class ChatQuickActions80(loader:ClassLoader) {{ fun activate(footer:View,semantic:Int,stillCurrent:()->Boolean={{true}})=stillCurrent() }}''')
                    sdk_cp = ':'.join(map(str, [args.android_jar, args.api_jar, stdlib, annotations]))
                    run([*compiler_cmd, '-classpath', sdk_cp, '-d', sdk, *projected, chip, actions])
                    result['actualSdk'] = 'Android37/API102'
                for source, dest in zip(actual, projected):
                    if LEGACY['digest'](source) != LEGACY['digest'](dest):
                        raise AssertionError('production input changed during test: ' + str(source))
                report['results'].append(result)
                print('PASS', case, 'background regression', flush=True)
        report['passed'] = True
    except Exception as error:
        report['error'] = str(error)
        raise
    finally:
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            args.report.write_text(json.dumps(report, indent=2) + '\n')
        print(json.dumps(report, indent=2), flush=True)


if __name__ == '__main__':
    main()
