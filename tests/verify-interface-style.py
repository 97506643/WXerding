#!/usr/bin/env python3
"""Offline regression for the five native module interface styles.

Runs the exact ModuleUiStyle, SettingsHome and CapsuleSwitch Kotlin sources on
the JVM with inert Android doubles. Also checks the two overlay engines' four
UI sources and, by default, executes the Host's actual style picker/save methods
in a small session fixture (not a Python reimplementation of the callback).

No Gradle, Android SDK, APK, device, network or native business action is used.
The only output files are compiler fixtures under a temporary directory. The
Host session as a whole, real Android layout/rasterization, process death and
actual disk failure remain outside this test's scope. --components-only is an
explicit partial run for use while the Host wiring is being edited.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import hashlib
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[1]
ENV = Path('/root/workspace/blackearstud-build-env')
UI = Path('app/src/main/java/com/luckycry/blackearstud/ui')
HOSTS = ('v8080', 'v8081')
FILES = ('ModuleUiStyle.kt', 'SettingsHome.kt', 'CapsuleSwitch.kt', 'HostSettingsScreen.kt')
CHECKS = 0


def check(condition, label):
    global CHECKS
    CHECKS += 1
    if not condition:
        raise AssertionError(label)


@dataclass(frozen=True)
class Token:
    text: str
    start: int
    end: int


def lex(source):
    """Small Kotlin lexer: comments and quoted braces never become code tokens.

    Strings are retained as one token so wiring checks can inspect actual labels
    without accepting a matching word in a comment. This is not a Kotlin parser;
    production compilation below is the syntax/type check for executed sources.
    """
    result = []
    i = 0
    while i < len(source):
        start = i
        if source[i].isspace():
            i += 1
            continue
        if source.startswith('//', i):
            end = source.find('\n', i)
            i = len(source) if end < 0 else end + 1
            continue
        if source.startswith('/*', i):
            depth = 1
            i += 2
            while depth and i < len(source):
                if source.startswith('/*', i):
                    depth += 1
                    i += 2
                elif source.startswith('*/', i):
                    depth -= 1
                    i += 2
                else:
                    i += 1
            if depth:
                raise AssertionError('Unterminated Kotlin comment')
            continue
        if source.startswith('"""', i):
            end = source.find('"""', i + 3)
            if end < 0:
                raise AssertionError('Unterminated Kotlin raw string')
            i = end + 3
        elif source[i] in ('"', "'"):
            quote = source[i]
            i += 1
            while i < len(source):
                if source[i] == '\\':
                    i += 2
                elif source[i] == quote:
                    i += 1
                    break
                else:
                    i += 1
            else:
                raise AssertionError('Unterminated Kotlin string')
        elif source[i].isalpha() or source[i] in '_$':
            i += 1
            while i < len(source) and (source[i].isalnum() or source[i] in '_$'):
                i += 1
        elif source[i].isdigit():
            i += 1
            while i < len(source) and (source[i].isalnum() or source[i] in '_.'):
                i += 1
        else:
            i += 1
        result.append(Token(source[start:i], start, i))
    return result


def matching(tokens, index):
    pairs = {'(': ')', '[': ']', '{': '}'}
    stack = [pairs[tokens[index].text]]
    for end in range(index + 1, len(tokens)):
        value = tokens[end].text
        if value in pairs:
            stack.append(pairs[value])
        elif value in pairs.values():
            check(value == stack.pop(), 'Balanced Kotlin delimiters')
            if not stack:
                return end
    raise AssertionError('Unterminated Kotlin block')


def sequence(source, *values):
    """Match adjacent code tokens, ignoring formatting/comments."""
    tokens = [token.text for token in lex(source)]
    return any(tokens[i:i + len(values)] == list(values)
               for i in range(len(tokens) - len(values) + 1))


def methods(source):
    """Find block-bodied declarations, preserving the exact production text."""
    tokens = lex(source)
    result = {}
    for i, token in enumerate(tokens[:-2]):
        if token.text != 'fun' or tokens[i + 2].text != '(':
            continue
        end_args = matching(tokens, i + 2)
        body = end_args + 1
        while body < len(tokens) and tokens[body].text not in ('{', '=', 'fun', '}'):
            body += 1
        if body >= len(tokens) or tokens[body].text != '{':
            continue
        end = matching(tokens, body)
        name = tokens[i + 1].text
        result[name] = source[token.start:tokens[end].end]
    return result


def without_comments(source):
    return ' '.join(token.text for token in lex(source))


def normalize_host_version(source):
    # Only this one UI version literal may differ; never normalize logic,
    # namespace references, arbitrary 8080/8081 numbers, or whole source lines.
    tokens = lex(source)
    candidates = [t for t in tokens if t.text.startswith('"黑耳钉 ')
                  and 'libxposed API 102\\n微信 ' in t.text]
    check(len(candidates) == 1, 'Host has exactly one version text literal')
    token = candidates[0]
    check(re.fullmatch(r'"黑耳钉 [0-9A-Za-z.\-]+ · libxposed API 102\\n微信 '
                       r'(8\.0\.(80|81) / (3220|3240) / ARM64|8\.0\.80 / 8\.0\.81 · 3220 / ARM64)"', token.text) is not None,
          'Host version exception is limited to the expected display text')
    return source[:token.start] + '"<HOST_VERSION_TEXT>"' + source[token.end:]


def source_checks(sources, components_only):
    names = FILES[:-1] if components_only else FILES
    for name in names:
        left, right = (sources[host][name] for host in HOSTS)
        if name == 'HostSettingsScreen.kt':
            left, right = normalize_host_version(left), normalize_host_version(right)
        check(left == right, f'Two-engine parity: {name} (Host allows version text only)')
        legacy = ROOT / 'overlays/v8080/ui' / name
        if legacy.is_file():
            check(legacy.read_text(encoding='utf-8') == sources['v8080'][name],
                  f'Legacy v8080 UI mirror: {name}')
    style = sources['v8081']['ModuleUiStyle.kt']
    for forbidden in ('setBoolean', 'HostSettingsStore', 'WechatThemeOptions', 'FeatureOptions'):
        check(forbidden not in [t.text for t in lex(style)],
              'Style preference code has no business dependency: ' + forbidden)
    home = sources['v8081']['SettingsHome.kt']
    switch = sources['v8081']['CapsuleSwitch.kt']
    check(sequence(home, 'ModuleUiStyle', '.', 'tokens', '('), 'Home consumes actual style tokens')
    check(sequence(switch, 'ModuleUiStyle', '.', 'tokens', '('), 'Switch consumes actual style tokens')
    if components_only:
        return None
    host = sources['v8081']['HostSettingsScreen.kt']
    declarations = methods(host)
    check(sequence(host, 'private', 'val', 'styleEditable', 'get', '(', ')', '=', '!', 'closed', '&', '&', '!',
                   'state', '.', 'saving', '&', '&', '!', 'busy', '&', '&', '!', 'styleSaving'),
          'Actual picker editability includes session, business-save, busy and style-save guards')
    style_editable = [line.strip() for line in host.splitlines()
                      if re.match(r'\s*private\s+val\s+styleEditable\b', line)]
    check(len(style_editable) == 1, 'One extractable actual style editability property')
    save = [(name, body) for name, body in declarations.items()
            if sequence(body, 'ModuleUiStyle', '.', 'save', '(')]
    picker = [(name, body) for name, body in declarations.items()
              if sequence(body, 'setSingleChoiceItems', '(')
              and sequence(body, 'ModuleUiStyle', '.', 'Kind')]
    check(len(save) == len(picker) == 1, 'One actual interface picker and style save callback')
    save_name, save_method = save[0]
    picker_name, picker_method = picker[0]
    check(sequence(picker_method, save_name, '('), 'Picker calls style-specific save callback')
    check(sequence(save_method, 'Dispatchers', '.', 'IO'), 'Style save uses the IO dispatcher')
    for body in (save_method, picker_method):
        check(not any(t.text == '"setBoolean"' for t in lex(body)),
              'Style callbacks never dispatch business setBoolean')
        check(not any(t.text in ('request', 'settings', 'putBoolean', 'store') for t in lex(body)),
              'Style callbacks stay isolated from the business repository')
    tokens = lex(host)
    initializers = []
    for i, token in enumerate(tokens[:-9]):
        if token.text != 'var':
            continue
        j = i + 2
        while j < min(i + 12, len(tokens)) and tokens[j].text not in ('=', '{', '}'):
            j += 1
        if [t.text for t in tokens[j:j + 7]] == ['=', 'ModuleUiStyle', '.', 'read', '(', 'app', ')']:
            initializers.append((tokens[i + 1].text, host[token.start:tokens[j + 6].end]))
    check(len(initializers) == 1, 'Session style initializes from actual UI preferences')
    field, initializer = initializers[0]
    check(sequence(host, 'ModuleUiStyle', '.', 'tokens', '(', field, ',', 'night', ')'),
          'Session resolves tokens from the selected style and current night mode')
    for target in ('SettingsHome', 'CapsuleSwitch'):
        check(sequence(host, target, '.', 'moduleStyle', '=', field),
              'Session propagates confirmed selection to ' + target)
    check(sequence(host, 'CapsuleSwitch', '.', 'moduleStyle', '=', field,
                   'CapsuleSwitch', '.', 'moduleNight', '=', 'night'),
          'Host immediately propagates current night mode after switch style')
    for component in ('background', 'surface', 'ink', 'secondary'):
        check(sequence(host, 'styleTokens', '.', component),
              'Detail page consumes style token: ' + component)
    check(sequence(host, 'styleTokens', '.', 'cardRadiusDp'), 'Detail card geometry uses style token')
    for component in ('accent', 'track'):
        check(sequence(host, 'state', '.', 'colors', '.', component),
              'Existing custom business color is preserved: ' + component)
    owners = [(name, body) for name, body in declarations.items()
              if name != picker_name and any(t.text == '"界面风格"' for t in lex(body))
              and sequence(body, picker_name, '(')]
    check([name for name, _ in owners] == ['renderHome'], 'Only the home tabs own the picker')
    tabs = declarations['renderHome'].split('when (homeTab)', 1)
    check(len(tabs) == 2 and 'INTERFACE_STYLE' not in host and '界面风格' not in tabs[0],
          'The search entries and handler have no interface style shortcut')
    check(sequence(tabs[1].split('2 -> {', 1)[1], 'row', '(', '"界面风格"'),
          'The Settings tab owns the interface style row')
    check(any(sequence(body, field, '.', 'label') for _, body in owners),
          'Entry displays the confirmed selection label')
    check(host.count(picker_name + '()') == 2, 'Only one style picker call and its declaration')
    return dict(field=field, initializer=initializer, style_editable=style_editable[0],
                save_name=save_name, picker_name=picker_name, save=save_method, picker=picker_method)


# All Android APIs below are inert and intentionally local to this test. A false
# commit updates the fake's memory but not its disk map, reflecting the fact that
# Android SharedPreferences may expose a new memory value even when disk commit
# fails. The displayed-selection test must therefore observe the Session field,
# not infer success from a subsequent preferences read.
STUBS = {
    'Context.kt': r'''package android.content
import android.content.res.Resources
interface SharedPreferences {
 fun getString(key:String, defaultValue:String?):String?
 fun getBoolean(key:String, defaultValue:Boolean):Boolean
 fun edit():Editor
 interface Editor {
  fun putString(key:String,value:String?):Editor
  fun putBoolean(key:String,value:Boolean):Editor
  fun commit():Boolean
  fun apply()
 }
}
open class Context {
 val resources=Resources()
 val files=linkedMapOf<String,SharedPreferences>()
 val opened=mutableListOf<Pair<String,Int>>()
 var failOpen=false
 open fun getSharedPreferences(name:String,mode:Int):SharedPreferences {
  opened+=name to mode
  if(failOpen)error("INERT_OPEN_FAILURE")
  return files.getValue(name)
 }
 open fun getSystemService(name:String):Any?=android.view.inputmethod.InputMethodManager()
 companion object {const val MODE_PRIVATE=0;const val INPUT_METHOD_SERVICE="input"}
}
''',
    'Resources.kt': r'''package android.content.res
class ColorStateList(val value:Int) {companion object {fun valueOf(value:Int)=ColorStateList(value)}}
class DisplayMetrics {var density=1f}
class Configuration {
 var uiMode=0
 companion object {const val UI_MODE_NIGHT_MASK=48;const val UI_MODE_NIGHT_YES=32}
}
class Resources {val displayMetrics=DisplayMetrics();val configuration=Configuration()}
''',
    'Activity.kt': r'''package android.app
import android.content.Context
open class Application:Context()
open class Activity(val application:Application=Application()):Context() {
 var isFinishing=false;var isDestroyed=false
}
class AlertDialog {
 var title="";var choices=arrayOf<String>();var selected=-1;var isShowing=false
 var callback:((AlertDialog,Int)->Unit)?=null
 var dismissListener:((AlertDialog)->Unit)?=null
 fun show(){isShowing=true;all+=this}
 fun dismiss(){isShowing=false;dismissListener?.invoke(this)}
 fun choose(index:Int){callback?.invoke(this,index)}
 fun setOnDismissListener(listener:((AlertDialog)->Unit)?){dismissListener=listener}
 class Builder(val activity:Activity,val theme:Int=0) {
  private val dialog=AlertDialog()
  fun setTitle(title:String)=apply{dialog.title=title}
  fun setMessage(message:String)=this
  fun setSingleChoiceItems(choices:Array<String>,selected:Int,listener:(AlertDialog,Int)->Unit)=apply{
   dialog.choices=choices;dialog.selected=selected;dialog.callback=listener
  }
  fun setNegativeButton(label:String,listener:((AlertDialog,Int)->Unit)?)=this
  fun create()=dialog
 }
 companion object {val all=mutableListOf<AlertDialog>()}
}
''',
    'Android.kt': r'''package android
object R {object style {
 const val Theme_DeviceDefault_Dialog_Alert=1
 const val Theme_DeviceDefault_Light_Dialog_Alert=2
}}
''',
    'Build.kt': r'''package android.os
object Build {object VERSION {const val SDK_INT=35}}
''',
    'Graphics.kt': r'''package android.graphics
object Color {
 const val WHITE=-1
 fun parseColor(value:String):Int {
  val hex=value.removePrefix("#");return (hex.toLong(16) or if(hex.length==6)0xff000000L else 0L).toInt()
 }
}
class Typeface {companion object {
 val DEFAULT=Typeface();const val NORMAL=0;const val BOLD=1
 fun create(base:Typeface,style:Int)=Typeface()
 fun create(name:String,style:Int)=Typeface()
}}
class ColorFilter
open class Shader { enum class TileMode { CLAMP, REPEAT, MIRROR } }
class LinearGradient(x0:Float,y0:Float,x1:Float,y1:Float,colors:IntArray,stops:FloatArray?,tile:Shader.TileMode):Shader()
object PixelFormat { const val TRANSLUCENT=-3 }
class Rect { var left=0;var top=0;var right=0;var bottom=0
 fun width()=right-left;fun height()=bottom-top
}
class RectF { var left=0f;var top=0f;var right=0f;var bottom=0f
 constructor()
 constructor(l:Float,t:Float,r:Float,b:Float){left=l;top=t;right=r;bottom=b}
 fun set(l:Float,t:Float,r:Float,b:Float){left=l;top=t;right=r;bottom=b}
 fun set(other:RectF){left=other.left;top=other.top;right=other.right;bottom=other.bottom}
 fun inset(dx:Float,dy:Float){left+=dx;top+=dy;right-=dx;bottom-=dy}
 fun offset(dx:Float,dy:Float){left+=dx;right+=dx;top+=dy;bottom+=dy}
 fun width()=right-left;fun height()=bottom-top
}
class Paint(flags:Int) {
 enum class Style {FILL,STROKE}
 var color=0;var alpha=255;var style=Style.FILL;var strokeWidth=0f
 var shader:Shader?=null;var colorFilter:ColorFilter?=null
 companion object {const val ANTI_ALIAS_FLAG=1}
}
class Canvas {
 data class Op(val kind:String,val values:List<Float>,val color:Int,val alpha:Int,val style:Paint.Style,val stroke:Float)
 val ops=mutableListOf<Op>()
 fun drawRoundRect(l:Float,t:Float,r:Float,b:Float,rx:Float,ry:Float,p:Paint){ops+=Op("track",listOf(l,t,r,b,rx,ry),p.color,p.alpha,p.style,p.strokeWidth)}
 fun drawRoundRect(rect:RectF,rx:Float,ry:Float,p:Paint){ops+=Op("rect",listOf(rect.left,rect.top,rect.right,rect.bottom,rx,ry),p.color,p.alpha,p.style,p.strokeWidth)}
 fun drawCircle(x:Float,y:Float,r:Float,p:Paint){ops+=Op("thumb",listOf(x,y,r),p.color,p.alpha,p.style,p.strokeWidth)}
 fun save():Int=0
 fun restoreToCount(count:Int){}
 fun translate(dx:Float,dy:Float){}
 fun clipRect(l:Float,t:Float,r:Float,b:Float){}
}
''',
    'Drawable.kt': r'''package android.graphics.drawable
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Rect
open class Drawable {
 var bounds=Rect()
 fun invalidateSelf(){}
 open fun draw(canvas:Canvas){}
 open fun setAlpha(alpha:Int){}
 open fun setColorFilter(filter:ColorFilter?){}
 open fun getOpacity():Int=0
}
class GradientDrawable:Drawable() {
 companion object { const val RECTANGLE=0; const val OVAL=1 }
 var fill=0;var shape=RECTANGLE;var colors:IntArray?=null;var cornerRadius=0f;var cornerRadii:FloatArray?=null;var strokeWidth=0;var strokeColor=0
 fun setColor(color:Int){fill=color}
 fun setStroke(width:Int,color:Int){strokeWidth=width;strokeColor=color}
}
class RippleDrawable(val color:ColorStateList,val content:Drawable?,val mask:Drawable?):Drawable()
''',
    'View.kt': r'''package android.view
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.accessibility.*
open class View(val context:Context) {
 val resources get()=context.resources
 var width=56;var height=48;var measuredWidth=0;var measuredHeight=0
 var minimumHeight=0;var minimumWidth=0;var minHeight:Int get()=minimumHeight;set(v){minimumHeight=v}
 var isEnabled=true;var isClickable=false;var isFocusable=false;var isSelected=false
 var importantForAccessibility=0;var contentDescription:CharSequence?=null
 var background:Drawable?=null;@JvmField var backgroundColor=0;var backgroundTintList:Any?=null
 var elevation=0f;var translationZ=0f;var clipToOutline=false;var visibility=VISIBLE
 var layoutDirection=0;var layoutParams:ViewGroup.LayoutParams?=null;var parent:ViewGroup?=null
 var padding=intArrayOf(0,0,0,0);val windowToken=Any();var invalidations=0;var accessibilityEvents=0
 private var click:((View)->Unit)?=null
 fun setPadding(l:Int,t:Int,r:Int,b:Int){padding=intArrayOf(l,t,r,b)}
 fun setBackgroundColor(color:Int){backgroundColor=color}
 fun setAccessibilityHeading(value:Boolean){}
 fun setOnClickListener(callback:(View)->Unit){click=callback}
 open fun performClick():Boolean {click?.invoke(this);return true}
 fun requestFocus()=true
 open fun onMeasure(w:Int,h:Int){setMeasuredDimension(w,h)}
 fun setMeasuredDimension(w:Int,h:Int){measuredWidth=w;measuredHeight=h}
 fun resolveSize(size:Int,spec:Int)=if(spec==0)size else spec
 open fun onDraw(canvas:Canvas){}
 open fun drawableStateChanged(){}
 fun invalidate(){invalidations++}
 fun sendAccessibilityEvent(value:Int){accessibilityEvents++}
 open fun onInitializeAccessibilityNodeInfo(info:AccessibilityNodeInfo){}
 open fun onInitializeAccessibilityEvent(event:AccessibilityEvent){}
 companion object {
  const val IMPORTANT_FOR_ACCESSIBILITY_YES=1;const val IMPORTANT_FOR_ACCESSIBILITY_NO=2
  const val IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4
  const val LAYOUT_DIRECTION_RTL=1;const val VISIBLE=0;const val GONE=8
 }
}
open class ViewGroup(c:Context):View(c) {
 open class LayoutParams(var width:Int,var height:Int)
 val children=mutableListOf<View>()
 fun addView(view:View,params:LayoutParams=LayoutParams(-2,-2)){view.parent=this;view.layoutParams=params;children+=view}
 fun removeAllViews(){children.forEach{it.parent=null};children.clear()}
}
object Gravity {const val CENTER_VERTICAL=16;const val CENTER=17}
''',
    'Accessibility.kt': r'''package android.view.accessibility
class AccessibilityNodeInfo {var className:CharSequence="";var isCheckable=false;var isChecked=false}
class AccessibilityEvent {
 var className:CharSequence="";var isChecked=false
 companion object {const val TYPE_WINDOW_CONTENT_CHANGED=2048}
}
''',
    'Text.kt': r'''package android.text
interface Editable:CharSequence
interface TextWatcher {
 fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int)
 fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int)
 fun afterTextChanged(s:Editable?)
}
object TextUtils {enum class TruncateAt {END}}
object InputType {const val TYPE_CLASS_TEXT=1}
''',
    'Input.kt': r'''package android.view.inputmethod
import android.view.View
object EditorInfo {const val IME_ACTION_SEARCH=3;const val IME_FLAG_NO_EXTRACT_UI=268435456}
class InputMethodManager {
 fun showSoftInput(view:View,flags:Int)=true
 fun hideSoftInputFromWindow(token:Any,flags:Int)=true
 companion object {const val SHOW_IMPLICIT=1}
}
''',
    'Util.kt': r'''package android.util
object TypedValue {const val COMPLEX_UNIT_SP=2}
''',
    'Widgets.kt': r'''package android.widget
import android.content.Context
import android.graphics.Typeface
import android.text.*
import android.view.*
open class TextView(c:Context):View(c) {
 @JvmField var text:CharSequence=""
 var textSize=0f;@JvmField var textColor=0;var typeface=Typeface.DEFAULT;var includeFontPadding=false
 var gravity=0;var maxLines=0;var ellipsize:TextUtils.TruncateAt?=null
 fun setTextSize(unit:Int,value:Float){textSize=value}
 fun setTextColor(value:Int){textColor=value}
 open fun setText(value:CharSequence?){text=value?:""}
}
class EditText(c:Context):TextView(c) {
 var hint:CharSequence="";var hintColor=0;var imeOptions=0;var inputType=0;@JvmField var selection=0
 val watchers=mutableListOf<TextWatcher>();var editorAction:((TextView,Int,Any?)->Boolean)?=null
 fun setHintTextColor(value:Int){hintColor=value}
 fun setSingleLine(value:Boolean){}
 fun setSelection(value:Int){selection=value}
 fun addTextChangedListener(value:TextWatcher){watchers+=value}
 fun setOnEditorActionListener(value:(TextView,Int,Any?)->Boolean){editorAction=value}
 override fun setText(value:CharSequence?){super.setText(value);watchers.toList().forEach{it.onTextChanged(text,0,0,text.length)}}
}
class LinearLayout(c:Context):ViewGroup(c) {
 var orientation=VERTICAL;var gravity=0
 class LayoutParams(w:Int,h:Int,val weight:Float=0f):ViewGroup.LayoutParams(w,h) {
  var topMargin=0;var bottomMargin=0;var marginStart=0;var marginEnd=0
 }
 companion object {const val VERTICAL=1;const val HORIZONTAL=0}
}
''',
    'Icon.kt': r'''package com.luckycry.blackearstud.ui
import android.content.Context
import android.view.View
class SettingsIcon(c:Context,val kind:Kind,val color:Int):View(c) {
 enum class Kind {GRID,PLAY,PUZZLE,SETTINGS,SEARCH,CHEVRON,BACK}
}
''',
}


COMPONENT_TEST = r'''package com.luckycry.blackearstud.ui
import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.*
import android.view.*
import android.view.accessibility.*
import android.widget.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.pow
private var checks=0
internal fun ok(value:Boolean,label:String){check(value){"check ${checks+1}: $label"};checks++}
internal class Prefs:SharedPreferences {
 val memory=linkedMapOf<String,Any?>();val disk=linkedMapOf<String,Any?>()
 val writes=mutableListOf<Pair<String,Any?>>()
 var reads=0;var edits=0;var commits=0;var applies=0;var booleanWrites=0
  var fail="";var commitResult=true;var beforeCommit:(()->Unit)?=null;var afterCommit:(()->Unit)?=null
 var entered:CountDownLatch?=null;var release:CountDownLatch?=null
 override fun getString(key:String,defaultValue:String?):String? {
  reads++;if(fail=="read")error("INERT_READ_FAILURE")
  return if(memory.containsKey(key))memory[key] as String? else defaultValue
 }
 override fun getBoolean(key:String,defaultValue:Boolean)=memory[key] as? Boolean?:defaultValue
 override fun edit():SharedPreferences.Editor {
  edits++;if(fail=="edit")error("INERT_EDIT_FAILURE")
  return object:SharedPreferences.Editor {
   val pending=linkedMapOf<String,Any?>()
   override fun putString(key:String,value:String?):SharedPreferences.Editor {
    if(fail=="put")error("INERT_PUT_FAILURE");pending[key]=value;writes+=key to value;return this
   }
   override fun putBoolean(key:String,value:Boolean):SharedPreferences.Editor {
    booleanWrites++;pending[key]=value;return this
   }
   override fun commit():Boolean {
    commits++;beforeCommit?.invoke();entered?.countDown()
    check(release?.await(5,TimeUnit.SECONDS)!=false){"commit latch timed out"}
    if(fail=="commit")error("INERT_COMMIT_FAILURE")
     memory.putAll(pending);if(commitResult)disk.putAll(pending);afterCommit?.invoke();return commitResult
   }
   override fun apply(){applies++}
  }
 }
}
private const val PREFS="blackearstud_module_ui"
private const val KEY="interface_style"
private fun app(p:Prefs)=Application().apply{files[PREFS]=p;files["business"]=Prefs().apply{memory["enabled"]=true}}
private fun prefsChecks(){
 val p=Prefs();val app=app(p)
 ok(ModuleUiStyle.DEFAULT==ModuleUiStyle.Kind.MIUIX,"compatibility default stays Miuix")
 ok(ModuleUiStyle.read(app)==ModuleUiStyle.DEFAULT,"missing preference falls back")
 for(raw in listOf<Any?>("", "future-style", "WEUI", "Material3", null, 42, true)){
  p.memory[KEY]=raw
  ok(ModuleUiStyle.read(app)==ModuleUiStyle.DEFAULT,"unknown/corrupt $raw falls back without throwing")
 }
 p.fail="read";ok(ModuleUiStyle.read(app)==ModuleUiStyle.DEFAULT,"reader exception falls back");p.fail=""
 app.failOpen=true;ok(ModuleUiStyle.read(app)==ModuleUiStyle.DEFAULT,"preference-open exception falls back");app.failOpen=false
 ok(p.edits==0&&p.writes.isEmpty(),"all fallback reads are side-effect free")
 val kinds=ModuleUiStyle.Kind.values()
 ok(kinds.map{it.id}.toSet()==setOf("weui","material3","coui","miuix","shadcn"),"five stable preference ids")
 ok(kinds.map{it.label}.toSet().size==5&&kinds.all{it.summary.isNotBlank()},"five distinct labels and descriptions")
 for(kind in kinds){
  val previous=p.commits
  ok(ModuleUiStyle.save(app,kind),"save commits successfully for ${kind.id}")
  ok(p.commits==previous+1&&p.disk[KEY]==kind.id,"one synchronous commit persists exact id")
  ok(ModuleUiStyle.read(app)==kind,"actual read/save round trip ${kind.id}")
 }
 p.commitResult=false
 ok(!ModuleUiStyle.save(app,kinds.first()),"false commit is reported as failure")
 for(stage in listOf("edit","put","commit")){
  p.fail=stage;ok(!ModuleUiStyle.save(app,kinds.last()),"$stage exception is reported as failure")
 }
 p.fail="";app.failOpen=true
 ok(!ModuleUiStyle.save(app,kinds.last()),"save open exception is reported as failure")
 ok(p.writes.all{it.first==KEY}&&p.booleanWrites==0&&p.applies==0,"only style string is written, never business boolean/apply")
 ok(app.opened.all{it.first==PREFS&&it.second==Context.MODE_PRIVATE},"UI-only preference file and private mode")
 ok((app.files.getValue("business") as Prefs).memory==mapOf("enabled" to true),"unrelated business preferences unchanged")
}
private fun palette(t:ModuleUiStyle.Tokens)=listOf(t.background,t.surface,t.ink,t.secondary,t.search,t.selected,t.border)
private fun geometry(t:ModuleUiStyle.Tokens)=listOf(t.cardRadiusDp,t.searchRadiusDp,t.navRadiusDp,t.cardGapDp,t.titleSp,t.rowTitleSp,t.rowHeightDp,t.rowVerticalDp,t.switchWidthDp,t.switchHeightDp,t.switchThumbDp,t.divider,t.switchOutline)
private fun luminance(c:Int):Double {
 fun channel(v:Int):Double {val n=v/255.0;return if(n<=.04045)n/12.92 else ((n+.055)/1.055).pow(2.4)}
 return .2126*channel(c ushr 16 and 255)+.7152*channel(c ushr 8 and 255)+.0722*channel(c and 255)
}
private fun tokenChecks(){
 val kinds=ModuleUiStyle.Kind.values()
 for(night in listOf(false,true)){
  val all=kinds.map{ModuleUiStyle.tokens(it,night)}
  ok(all.map(::palette).toSet().size==5,"five distinct ${if(night)"dark" else "light"} palettes")
  ok(all.map(::geometry).toSet().size==5,"five distinct geometry signatures")
  for((kind,t) in kinds.zip(all)){
   ok(ModuleUiStyle.tokens(kind,night)===t,"tokens are cached immutable values")
   ok(palette(t).all{it ushr 24==255},"all ${kind.id} palette colors are opaque")
   val a=luminance(t.surface);val b=luminance(t.ink)
   ok((maxOf(a,b)+.05)/(minOf(a,b)+.05)>=4.5,"${kind.id} readable ink on surface")
   ok(t.cardRadiusDp>=0&&t.rowHeightDp>=48&&t.rowVerticalDp>0,"${kind.id} card and row dimensions are usable")
   ok(t.switchWidthDp in 1..56&&t.switchHeightDp in 1..48&&t.switchThumbDp in 1..t.switchHeightDp,"${kind.id} switch fits its touch target")
  }
 }
 for(kind in kinds){
  val light=ModuleUiStyle.tokens(kind,false);val dark=ModuleUiStyle.tokens(kind,true)
  ok(palette(light).zip(palette(dark)).all{it.first!=it.second},"all seven ${kind.id} colors change in night mode")
  ok(geometry(light)==geometry(dark),"${kind.id} night mode preserves layout geometry")
  ok(luminance(light.background)>luminance(dark.background),"${kind.id} dark background is darker")
 }
}
private fun descendants(v:View):List<View> = listOf(v)+(if(v is ViewGroup)v.children.flatMap(::descendants) else emptyList())
private fun blend(base:Int,tint:Int,amount:Float):Int {
 fun channel(v:Int,shift:Int)=(v ushr shift) and 0xff
 fun mix(a:Int,b:Int)=(a*(1f-amount)+b*amount+.5f).toInt().coerceIn(0,255)
 return (0xff shl 24) or (mix(channel(base,16),channel(tint,16)) shl 16) or
  (mix(channel(base,8),channel(tint,8)) shl 8) or mix(channel(base,0),channel(tint,0))
}
private fun homeChecks(){
 for(kind in ModuleUiStyle.Kind.values())for(night in listOf(false,true))for(density in listOf(1f,2f)){
  val a=Activity();a.resources.displayMetrics.density=density
  val root=LinearLayout(a);val nav=LinearLayout(a);val entered=mutableListOf<String>();val queries=mutableListOf<String>();val tabs=mutableListOf<Int>()
  val categories=listOf(SettingsHome.Entry("Alpha","one","A"),SettingsHome.Entry("Beta","two","B"))
  val features=listOf(SettingsHome.Entry("界面风格","五种布局","STYLE"),SettingsHome.Entry("Other","description","OTHER"))
  val accent=0xff123456.toInt();val selected=0xffabcdee.toInt();val t=ModuleUiStyle.tokens(kind,night)
  SettingsHome.moduleStyle=kind
  SettingsHome.build(a,root,nav,"",0,night,categories,features,{queries+=it},{entered+=it},{tabs+=it},accent,selected,versionLabel="test-1.2")
  ok(root.backgroundColor==t.background,"actual home background follows ${kind.id}/$night")
  val primary=blend(accent,t.ink,0.15f)
  val secondary=blend(accent,t.secondary,0.38f)
  val titleRow=root.children.first() as LinearLayout
  val title=titleRow.children.first() as TextView
  ok(title.text=="黑耳钉"&&title.textSize==t.titleSp.toFloat()&&title.textColor==primary,
     "home title follows selected typography and module theme color")
  val version=titleRow.children[1] as TextView
  ok(titleRow.children.size==2&&version.text=="test-1.2"&&version.textSize==13f&&version.textColor==secondary,
     "small module version label follows the title")
  ok((nav.background as GradientDrawable).fill==blend(t.surface,accent,0.06f)&&
     (nav.background as GradientDrawable).cornerRadius==t.navRadiusDp*density,
     "home nav follows selected radius and accent surface")
  ok(nav.children.size==3,"three home navigation tabs remain")
  val active=nav.children.first() as LinearLayout
  ok((active.children.last() as TextView).textColor==accent,"custom accent override survives interface style")
  ok(((active.background as RippleDrawable).content as GradientDrawable).fill==selected,"custom selected surface override survives")
  val inactiveTab=nav.children[1] as LinearLayout
  ok((inactiveTab.children.last() as TextView).textColor==blend(t.ink,accent,0.50f),
     "inactive navigation labels are tinted by the module theme color")
  nav.children[2].performClick();ok(tabs==listOf(2),"settings tab preserves callback")
  val search=descendants(root).filterIsInstance<EditText>().single()
  val searchShape=search.parent!!.background as GradientDrawable
  ok(searchShape.fill==blend(t.search,accent,0.15f)&&searchShape.cornerRadius==t.searchRadiusDp*density,
     "search tint and geometry follow style and module theme color")
  ok(search.textColor==primary&&search.hintColor==secondary,"search text and hint follow module theme color")
  val searchIcon=descendants(search.parent as ViewGroup).filterIsInstance<SettingsIcon>().single()
  ok(searchIcon.kind==SettingsIcon.Kind.SEARCH&&searchIcon.color==accent,"search icon follows module theme color")
  val sectionLabel=descendants(root).filterIsInstance<TextView>().single{it.text=="实用功能"}
  ok(sectionLabel.textColor==primary,"section heading follows module theme color")
  val card=root.children.last() as LinearLayout
  val rows=card.children.filterIsInstance<LinearLayout>()
  ok(rows.size==2&&rows.all{it.minimumHeight==(t.rowHeightDp*density).toInt()},"real home rows use token height")
  val rowTitle=descendants(rows[0]).filterIsInstance<TextView>().single{it.text=="Alpha"}
  val rowSubtitle=descendants(rows[0]).filterIsInstance<TextView>().single{it.text=="one"}
  val rowChevron=descendants(rows[0]).filterIsInstance<SettingsIcon>().single()
  ok(rowTitle.textColor==primary&&rowSubtitle.textColor==secondary&&rowChevron.color==secondary,
     "home row title, subtitle and chevron follow module theme color")
  if(kind==ModuleUiStyle.Kind.MATERIAL3){
   ok(card.background==null,"Expressive separates row cards")
   val shapes=rows.map{((it.background as RippleDrawable).content as GradientDrawable).cornerRadii!!}
   ok(shapes.all{it.toSet().size==2}&&!shapes[0].contentEquals(shapes[1]),"Expressive alternates asymmetric corners")
  }else{
   val shape=card.background as GradientDrawable
   ok(shape.fill==blend(t.surface,accent,0.035f)&&shape.cornerRadius==t.cardRadiusDp*density,
      "grouped card uses style radius and accent surface")
   if(kind==ModuleUiStyle.Kind.SHADCN)ok(shape.strokeWidth>0&&shape.strokeColor==t.border,"shadcn draws explicit card border")
  }
  ok(card.children.count{it !is LinearLayout}==1.takeIf{t.divider||t.cardGapDp>0}?:0,"divider/gap policy appears in actual view tree")
  search.setText("界面")
  val result=descendants(card).filterIsInstance<TextView>().single{it.text=="界面风格"}
  result.parent!!.parent!!.performClick()
  ok(entered==listOf("STYLE")&&queries==listOf("界面"),"search executes actual result and route callbacks")
  search.setText("no-match")
  ok(descendants(card).filterIsInstance<TextView>().any{it.text=="没有匹配的功能"},"unmatched search keeps its empty state")
  search.setText("")
  ok(descendants(card).filterIsInstance<TextView>().any{it.text=="Alpha"},"clearing search restores categories")
 }
}
private fun switchChecks(){
 val c=Context();val signatures=mutableSetOf<List<Float>>()
 for(kind in ModuleUiStyle.Kind.values())for(night in listOf(false,true)){
  CapsuleSwitch.moduleStyle=kind;CapsuleSwitch.moduleNight=night;CapsuleSwitch.moduleTrackColor=0xff123456.toInt()
  val s=CapsuleSwitch(c);val requests=mutableListOf<Boolean>();s.onToggle={requests+=it}
  s.onMeasure(0,0);ok(s.measuredWidth==56&&s.measuredHeight==48,"switch keeps 56x48dp touch target")
  s.performClick();ok(requests==listOf(true)&&!s.isChecked,"click requests true without optimistic checked mutation")
  s.setConfirmedChecked(true);s.performClick()
  ok(requests==listOf(true,false)&&s.isChecked,"only confirmed snapshot changes switch state")
  s.isEnabled=false;s.performClick();ok(requests.size==2,"disabled switch never requests business mutation");s.isEnabled=true
  val info=AccessibilityNodeInfo();s.onInitializeAccessibilityNodeInfo(info)
  ok(info.isCheckable&&info.isChecked&&info.className=="android.widget.Switch","native switch accessibility reflects confirmed state")
  for(checked in listOf(false,true))for(size in listOf(56 to 48,112 to 96,20 to 14,0 to 0)){
   s.setConfirmedChecked(checked);s.width=size.first;s.height=size.second
   c.resources.displayMetrics.density=if(size.first==112)2f else 1f
   val canvas=Canvas();s.layoutDirection=0;s.onDraw(canvas)
   val track=canvas.ops.first();val thumb=canvas.ops.last()
   ok(canvas.ops.all{it.values.all{v->v.isFinite()}},"${kind.id} draws finite coordinates at $size")
   ok(track.values[0]>=0&&track.values[1]>=0&&track.values[2]<=s.width&&track.values[3]<=s.height,"${kind.id} track stays within allocated bounds")
   ok(thumb.values[2]>=0&&thumb.values[0]-thumb.values[2]>=track.values[0]-.001f&&thumb.values[0]+thumb.values[2]<=track.values[2]+.001f,"${kind.id} thumb stays within track")
   val tokens=ModuleUiStyle.tokens(kind,night)
   ok(canvas.ops.count{it.style==Paint.Style.STROKE}==if(tokens.switchOutline&&size.first>0)1 else 0,"${kind.id} outline policy is rendered")
   if(checked)ok(track.color==CapsuleSwitch.moduleTrackColor,"confirmed custom track override is preserved")
   val rtl=Canvas();s.layoutDirection=View.LAYOUT_DIRECTION_RTL;s.onDraw(rtl)
   ok(abs(thumb.values[0]+rtl.ops.last().values[0]-s.width)<.001f,"${kind.id} RTL mirrors the thumb")
   if(!night&&checked&&size.first==56)signatures+=listOf(track.values[2]-track.values[0],track.values[3]-track.values[1],thumb.values[2])
  }
  s.width=56;s.height=48;c.resources.displayMetrics.density=1f;s.setConfirmedChecked(true);s.isEnabled=false
  val disabled=Canvas();s.onDraw(disabled)
  ok(disabled.ops.first().alpha<255&&disabled.ops.last().alpha<255,"disabled style has reduced visual alpha")
  s.isEnabled=true;s.useModuleTrackColor=false;s.onColor=0xff654321.toInt()
  val independent=Canvas();s.onDraw(independent)
  ok(independent.ops.first().color==s.onColor,"per-control track color remains independent")
 }
 ok(signatures.size==5,"all five actual rendered switch geometries differ")
}
fun main(){
 prefsChecks();tokenChecks();homeChecks();switchChecks()
 HOST_RUN
 println("PASS $checks interface-style JVM assertions")
}
'''


HOST_FIXTURE = r'''package com.luckycry.blackearstud.ui
import android.app.*
import java.lang.ref.WeakReference
import java.util.concurrent.*
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.*
private class MainQueue:CoroutineDispatcher() {
 val queue=LinkedBlockingQueue<Runnable>()
 override fun dispatch(context:CoroutineContext,block:Runnable){queue.put(block)}
 fun tick(){checkNotNull(queue.poll(5,TimeUnit.SECONDS)){"main callback timed out"}.run()}
 fun until(done:()->Boolean){val end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while(!done()){check(System.nanoTime()<end){"main completion timed out"};tick()}}
}
private class PickerSession(activity:Activity,dispatcher:CoroutineDispatcher) {
  private class PickerState { var saving=false }
  private val owner=WeakReference(activity)
  private val app=activity.application
  private val scope=CoroutineScope(SupervisorJob()+dispatcher)
  private var picker:AlertDialog?=null
  private var closed=false
  private var busy=false
  private var styleSaving=false
  private val state=PickerState()
  private var page="HOME"
  private var homeTab=0
  STYLE_EDITABLE
  private val night=false
  private val editable get()=!closed&&!busy&&!styleSaving
  INITIALIZER
  val displayed get()=STYLE_FIELD
  val renders=mutableListOf<ModuleUiStyle.Kind>()
  val notices=mutableListOf<String>()
  val events=mutableListOf<String>()
  private fun render(){renders+=STYLE_FIELD;events+="render:${STYLE_FIELD.id}:${if(styleSaving)"saving" else "ready"}"}
  private fun toast(value:String){notices+=value;events+="toast:$value"}
  fun openPicker(){PICKER_NAME()}
  fun finish(){closed=true;picker?.setOnDismissListener(null);picker?.dismiss();picker=null;scope.cancel()}
  fun currentPicker()=picker
  fun setPage(value:String){page=value}
  fun setHomeTab(value:Int){homeTab=value}
  fun setBusy(value:Boolean){busy=value}
  fun setBusinessSaving(value:Boolean){state.saving=value}
  fun setStyleSaving(value:Boolean){styleSaving=value}
  PICKER_METHOD
  SAVE_METHOD
}
internal fun hostChecks(){
  // Calls the extracted production picker/save methods against the actual guards.
  for(gate in listOf("closed","finishing","destroyed","page","tab","busy","business-saving","style-saving")){
   val p=Prefs();p.memory["interface_style"]="miuix"
   val app=Application().apply{files["blackearstud_module_ui"]=p}
   val activity=Activity(app);val main=MainQueue();val session=PickerSession(activity,main)
   session.openPicker();val dialog=session.currentPicker()!!
   when(gate){
    "closed"->session.finish()
    "finishing"->activity.isFinishing=true
    "destroyed"->activity.isDestroyed=true
    "page"->session.setPage("BEAUTY")
    "tab"->session.setHomeTab(1)
    "busy"->session.setBusy(true)
    "business-saving"->session.setBusinessSaving(true)
    "style-saving"->session.setStyleSaving(true)
   }
   dialog.choose(ModuleUiStyle.Kind.COUI.ordinal)
   ok(session.displayed==ModuleUiStyle.Kind.MIUIX&&p.commits==0&&session.events.isEmpty(),"actual picker ignores stale/blocked $gate callback")
   if(gate!="closed")ok(dialog.isShowing,"guarded $gate callback does not dismiss the active picker")
   session.finish()
  }
  for(gate in listOf("closed","finishing","destroyed","busy","business-saving","style-saving")){
   val p=Prefs();p.memory["interface_style"]="miuix"
   val app=Application().apply{files["blackearstud_module_ui"]=p}
   val activity=Activity(app);val session=PickerSession(activity,MainQueue())
   when(gate){
    "closed"->session.finish()
    "finishing"->activity.isFinishing=true
    "destroyed"->activity.isDestroyed=true
    "busy"->session.setBusy(true)
    "business-saving"->session.setBusinessSaving(true)
    "style-saving"->session.setStyleSaving(true)
   }
   val count=AlertDialog.all.size;session.openPicker()
   ok(AlertDialog.all.size==count&&session.currentPicker()==null,"actual picker does not open while $gate")
   session.finish()
  }

  // Invalid indices leave the real picker callback inert; choosing the current
  // style (even repeatedly) never creates a redundant preference write/redraw.
  run{
   val p=Prefs();p.memory["interface_style"]="miuix"
   val app=Application().apply{files["blackearstud_module_ui"]=p}
   val session=PickerSession(Activity(app),MainQueue());session.openPicker();val dialog=session.currentPicker()!!
   dialog.choose(-1);dialog.choose(ModuleUiStyle.Kind.values().size)
   ok(dialog.isShowing&&p.commits==0&&session.events.isEmpty(),"actual picker ignores out-of-range style indices")
   dialog.choose(ModuleUiStyle.Kind.MIUIX.ordinal);dialog.choose(ModuleUiStyle.Kind.MIUIX.ordinal)
   ok(!dialog.isShowing&&p.commits==0&&p.writes.isEmpty()&&session.events.isEmpty()&&session.notices.isEmpty(),"actual picker treats repeated current-style selections as no-op")
   session.finish()
  }

  for(outcome in listOf("success","false","exception")){
   val p=Prefs();p.memory["interface_style"]="miuix"
   val app=Application().apply{files["blackearstud_module_ui"]=p}
   val activity=Activity(app);val main=MainQueue();val session=PickerSession(activity,main)
   val before=session.displayed;val target=ModuleUiStyle.Kind.COUI
  session.openPicker();val dialog=AlertDialog.all.last()
   ok(dialog.choices.size==5&&ModuleUiStyle.Kind.values().all{kind->dialog.choices.any{it.contains(kind.label)}},"actual Host picker lists every style")
   ok(dialog.selected==before.ordinal,"actual Host picker checks the confirmed selection")
   dialog.dismiss();ok(session.displayed==before&&p.commits==0,"picker cancellation performs no write")
   session.openPicker();val active=AlertDialog.all.last()
   p.commitResult=outcome!="false";if(outcome=="exception")p.fail="commit"
   p.entered=CountDownLatch(1);p.release=CountDownLatch(1)
   p.beforeCommit={session.events+="commit:${target.id}";ok(session.displayed==before,"displayed selection is unchanged at commit entry");ok(Thread.currentThread().name!="main","commit executes on worker thread")}
   active.choose(target.ordinal)
   ok(session.displayed==before&&p.commits==0&&session.events==listOf("render:miuix:saving"),"selection stays confirmed and renders saving state before queued IO work")
   main.tick();check(p.entered!!.await(5,TimeUnit.SECONDS)){"IO commit did not start"}
   ok(session.displayed==before&&session.renders.all{it==before},"no optimistic display while IO commit is pending")
   active.choose(target.ordinal)
   ok(p.commits==1&&session.displayed==before,"duplicate callback while saving cannot dispatch a second commit")
   p.release!!.countDown()
   main.until{session.notices.isNotEmpty()}
   val expected=if(outcome=="success")target else before
   ok(session.displayed==expected&&session.renders.last()==expected,"actual Host $outcome completion displays only confirmed style")
   ok(p.commits==1&&p.booleanWrites==0&&p.writes==listOf("interface_style" to target.id),"actual Host style save is isolated from business mutations")
   ok(session.notices.isNotEmpty(),"actual Host reports save result")
   val expectedToast=if(outcome=="success")"界面风格已更新" else "界面风格保存失败，仍使用原风格"
   ok(session.events==listOf("render:miuix:saving","commit:coui","render:${expected.id}:ready","toast:$expectedToast"),"actual Host $outcome sequences pending render, commit, confirmed render and notice")
   session.finish()
  }

  // A finished session must ignore an in-flight save completion. The durable
  // preference can still commit, but a stale UI callback cannot redraw or toast.
  run{
   val p=Prefs();p.memory["interface_style"]="miuix"
   val app=Application().apply{files["blackearstud_module_ui"]=p}
   val activity=Activity(app);val main=MainQueue();val session=PickerSession(activity,main)
   val before=session.displayed;val target=ModuleUiStyle.Kind.COUI
   session.openPicker();session.currentPicker()!!.choose(target.ordinal)
   p.entered=CountDownLatch(1);p.release=CountDownLatch(1);val committed=CountDownLatch(1)
   p.beforeCommit={session.events+="commit:${target.id}"}
   p.afterCommit={committed.countDown()}
   main.tick();check(p.entered!!.await(5,TimeUnit.SECONDS)){"stale-completion IO commit did not start"}
   session.finish();p.release!!.countDown()
   check(committed.await(5,TimeUnit.SECONDS)){"stale-completion IO commit did not finish"}
   ok(p.disk["interface_style"]==target.id,"closed session allows already-started preference commit to finish")
   ok(session.displayed==before&&session.events==listOf("render:miuix:saving","commit:coui")&&session.notices.isEmpty(),"closed session ignores stale save completion without redraw or toast")
  }
}
'''


def compiler_inputs(args):
    def jar(group, name, version):
        direct = args.kotlin_lib / f'{name}-{version}.jar'
        if direct.is_file():
            return direct
        found = list((args.kotlin_cache / group / name / version).glob(f'*/{name}-{version}.jar'))
        check(len(found) == 1, f'Missing/ambiguous cached Kotlin tool: {name}-{version}; use --kotlin-lib or --kotlin-cache')
        return found[0]
    check(shutil.which(args.java) is not None or Path(args.java).is_file(), 'A Java 21+ executable is available')
    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    annotations = jar('org.jetbrains', 'annotations', '13.0')
    coroutine = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    compiler = [jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib,
                annotations, coroutine, jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]
    return compiler, [stdlib, annotations, coroutine]


def run(command):
    result = subprocess.run(list(map(str, command)), stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, timeout=180)
    if result.stdout:
        print(result.stdout, end='', flush=True)
    print(f'[exit code: {result.returncode}]', flush=True)
    result.check_returncode()
    return result.stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--components-only', action='store_true', help='Explicit partial run, omitting Host contracts/execution')
    parser.add_argument('--kotlin-lib', type=Path, default=ENV / 'lib')
    parser.add_argument('--kotlin-cache', type=Path, default=ENV / 'gradle-user-home/caches/modules-2/files-2.1')
    parser.add_argument('--java', default='java')
    args = parser.parse_args()
    print('JVM fakes + source wiring; no Android device, SDK, Gradle, network, or APK validation.', flush=True)
    if args.components_only:
        print('PARTIAL RUN: Host wiring/save execution explicitly omitted.', flush=True)
    paths = {host: {name: ROOT / 'overlays' / host / UI / name for name in FILES} for host in HOSTS}
    sources = {host: {name: path.read_text(encoding='utf-8') for name, path in group.items()}
               for host, group in paths.items()}
    before = {path: hashlib.sha256(path.read_bytes()).hexdigest()
              for group in paths.values() for path in group.values()}
    host = source_checks(sources, args.components_only)
    compiler, runtime = compiler_inputs(args)
    with tempfile.TemporaryDirectory(prefix='blackear-interface-style-') as folder:
        temp = Path(folder)
        fixture = dict(STUBS)
        for name in FILES[:-1]:
            fixture[name] = sources['v8081'][name]
        fixture['InterfaceStyleTest.kt'] = COMPONENT_TEST.replace('HOST_RUN', 'hostChecks()' if host else '')
        if host:
            value = HOST_FIXTURE
            for marker, replacement in [('INITIALIZER', host['initializer']), ('STYLE_FIELD', host['field']),
                                        ('STYLE_EDITABLE', host['style_editable']),
                                        ('PICKER_NAME', host['picker_name']), ('PICKER_METHOD', host['picker']),
                                        ('SAVE_METHOD', host['save'])]:
                value = value.replace(marker, replacement)
            fixture['HostPickerTest.kt'] = value
        files = []
        for name, value in fixture.items():
            path = temp / name
            path.write_text(value, encoding='utf-8')
            files.append(path)
        out = temp / 'classes'
        run([args.java, '-cp', ':'.join(map(str, compiler)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
             '-nowarn', '-no-stdlib', '-no-reflect', '-jvm-target', '21',
             '-classpath', ':'.join(map(str, runtime)), '-d', out, *files])
        output = run([args.java, '-cp', ':'.join(map(str, [out, *runtime])),
                      'com.luckycry.blackearstud.ui.InterfaceStyleTestKt'])
        check(re.search(r'PASS \d+ interface-style JVM assertions', output) is not None,
              'JVM harness reached its success marker')
    check(all(hashlib.sha256(path.read_bytes()).hexdigest() == digest for path, digest in before.items()),
          'Production inputs were unchanged during this run')
    print(f'PASS {CHECKS} source/tool/input checks; ' + ('PARTIAL components only' if args.components_only else 'both engines, four UI sources'), flush=True)
    print('LIMIT: Android layout/rasterization, complete Host session, lifecycle/process recreation and real disk failure are not executed.', flush=True)
    return 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except (AssertionError, OSError, subprocess.SubprocessError) as error:
        print('FAIL: ' + str(error), file=sys.stderr, flush=True)
        sys.exit(1)
