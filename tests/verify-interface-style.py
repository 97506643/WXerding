#!/usr/bin/env python3
"""Offline regression for the five native module interface styles.

Runs the exact ModuleUiStyle, SettingsHome (including WekitGlassNavBar) and
CapsuleSwitch Kotlin sources on the JVM with inert Android doubles. Uses the
actual lens motion and optional material factory; no API 33 shader is loaded.
ValueAnimator normally jumps to its endpoint; navigation-specific tests advance
its real listeners through an explicitly controlled fake clock. Also checks the two overlay engines' four
UI sources and, by default, executes the Host's actual style and page-transition
picker/save methods in a small session fixture (not a Python reimplementation).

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
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[1]
ENV = Path(os.environ.get('BLACK_EAR_STUD_BUILD_ENV', ROOT.parent / 'blackearstud-build-env'))
UI = Path('app/src/main/java/com/luckycry/blackearstud/ui')
HOSTS = ('v8080', 'v8081')
FILES = ('ModuleUiStyle.kt', 'SettingsHome.kt', 'CapsuleSwitch.kt', 'HostSettingsScreen.kt')
NAV_DEPS = (UI.parent / 'core/LiquidLensMotion.kt', UI.parent / 'xposed/LiquidGlassMaterials.kt')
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


def settings_tab(render_home):
    """Return the search prelude and the exact Settings branch, not later tabs."""
    tokens = lex(render_home)
    words = [t.text for t in tokens]

    def block(start, stop, prefix):
        positions = [i for i in range(start, stop - len(prefix) + 1)
                     if words[i:i + len(prefix)] == prefix]
        check(len(positions) == 1, 'One renderHome block: ' + ' '.join(prefix))
        pos = positions[0]
        end = matching(tokens, pos + len(prefix) - 1)
        check(end < stop, 'Settings branch stays within its parent block')
        return pos, end

    tabs, end = block(0, len(tokens), ['when', '(', 'homeTab', ')', '{'])
    branch, close = block(tabs + 5, end, ['SettingsHome', '.', 'TAB_SETTINGS', '-', '>', '{'])
    return render_home[:tokens[tabs].start], render_home[tokens[branch].start:tokens[close].end]


def settings_rows(settings):
    """Match each complete call in the Settings branch, including its action/key."""
    return {
        'UI 组件库': sequence(settings, 'settingsInfoRow', '(', '"UI 组件库"', ',', 'if', '(', 'styleSaving', ')',
                           '"正在保存…"', 'else', 'uiStyle', '.', 'label', ',', 'SettingsIcon', '.', 'Kind', '.',
                           'GRID', ',', 'styleEditable', ')', '{', 'chooseUiStyle', '(', ')', '}'),
        '页面过渡动画': sequence(settings, 'settingsInfoRow', '(', '"页面过渡动画"', ',', 'pageTransition', '.',
                             'label', ',', 'SettingsIcon', '.', 'Kind', '.', 'PLAY', ',', 'styleEditable', ')',
                             '{', 'choosePageTransition', '(', ')', '}'),
        '底栏样式': sequence(settings, 'settingsToggleRow', '(', '"底栏样式"', ',', '"液态玻璃"', ',', 'state',
                           '.', 'moduleNavGlass', ',', 'ModuleColorOptions', '.', 'KEY_NAV_GLASS', ')'),
    }


def current_version(gradle):
    return sequence(gradle, 'versionCode', '=', '84') and sequence(gradle, 'versionName', '=', '"2.0.11"')


def check_host_version(source):
    # The redesigned settings page reads its About values from BuildConfig and
    # deliberately no longer embeds the old host/version explanation paragraph.
    # Keep this check strict so a legacy literal cannot silently return.
    tokens = lex(source)
    legacy = [t for t in tokens if t.text.startswith('"黑耳钉 ')
              and 'libxposed API 102\\n微信 ' in t.text]
    check(not legacy, 'Legacy host/version explanation literal removed')
    code = ''.join(t.text for t in tokens)
    for field in ('VERSION_NAME', 'VERSION_CODE', 'BUILD_TIME_UTC'):
        check(f'com.luckycry.blackearstud.BuildConfig.{field}' in code,
              f'About section reads BuildConfig.{field}')


def source_checks(sources, components_only):
    canonical = sources['v8080']
    names = FILES[:-1] if components_only else FILES
    for name in names:
        left, right = (sources[host][name] for host in HOSTS)
        if name == 'HostSettingsScreen.kt':
            check_host_version(left)
            check_host_version(right)
        check(left == right, f'Two-engine parity: {name}')
        legacy = ROOT / 'overlays/v8080/ui' / name
        if legacy.is_file():
            check(legacy.read_text(encoding='utf-8') == sources['v8080'][name],
                  f'Legacy v8080 UI mirror: {name}')
    style = canonical['ModuleUiStyle.kt']
    for forbidden in ('setBoolean', 'HostSettingsStore', 'WechatThemeOptions', 'FeatureOptions'):
        check(forbidden not in [t.text for t in lex(style)],
              'Style preference code has no business dependency: ' + forbidden)
    home = canonical['SettingsHome.kt']
    switch = canonical['CapsuleSwitch.kt']
    check(sequence(home, 'ModuleUiStyle', '.', 'tokens', '('), 'Home consumes actual style tokens')
    check(sequence(switch, 'ModuleUiStyle', '.', 'tokens', '('), 'Switch consumes actual style tokens')
    check(sequence(home, 'private', 'val', 'springInterpolator', '=', 'Interpolator', '{') and
          sequence(home, 'animation', '.', 'interpolator', '=', 'springInterpolator'),
          'Native navigation uses a Wekit-style critically damped spring')
    check(sequence(home, 'touchGlow', '.', 'shader', '=', 'RadialGradient', '(') and
          sequence(home, 'pressProgress', '=', 'startProgress', '+'),
          'Native liquid navigation includes an animated interactive highlight')
    check(sequence(home, 'canvas', '.', 'scale', '(', '1f', '+', 'stretch', ',', '1f', '+', 'stretch'),
          'Native navigation adds restrained drag stretch feedback')
    if components_only:
        return None
    host = canonical['HostSettingsScreen.kt']
    declarations = methods(host)
    tokens = lex(host)
    words = [t.text for t in tokens]

    def property_line(prefix):
        positions = [i for i in range(len(words)) if words[i:i + len(prefix)] == prefix]
        check(len(positions) == 1, 'One actual Host property: ' + prefix[2])
        return host[tokens[positions[0]].start:].splitlines()[0]

    style_editable = property_line(['private', 'val', 'styleEditable'])
    check(sequence(style_editable, 'get', '(', ')', '=', '!', 'closed', '&', '&', '!',
                   'state', '.', 'saving', '&', '&', '!', 'busy', '&', '&', '!', 'styleSaving',
                   '&', '&', 'pendingBackupExport', '=', '=', 'null'),
          'Picker guards session, business save, busy, style save and pending backup')
    prelude, settings = settings_tab(declarations['renderHome'])
    check('INTERFACE_STYLE' not in ''.join(words) and not any(
        label in without_comments(prelude) for label in ('界面风格', 'UI 组件库', '页面过渡动画')),
        'Search entries and handlers have no shortcut to the settings pickers')
    initializers, callbacks = [], []
    for field, group, reader, writer, picker, saver in (
            ('uiStyle', 'Kind', 'read', 'save', 'chooseUiStyle', 'saveUiStyle'),
            ('pageTransition', 'PageTransition', 'readPageTransition', 'savePageTransition',
             'choosePageTransition', 'savePageTransition')):
        # Match exact Kotlin tokens, never a shared read*/save* prefix or a comment.
        initializers.append(property_line(['private', 'var', field, '=', 'ModuleUiStyle', '.', reader, '(', 'app', ')']))
        check([name for name, body in declarations.items()
               if sequence(body, 'ModuleUiStyle', '.', writer, '(')] == [saver],
              f'One actual {field} save callback')
        check([name for name, body in declarations.items() if sequence(body, 'setSingleChoiceItems', '(')
               and sequence(body, 'ModuleUiStyle', '.', group, '.', 'values', '(', ')')] == [picker],
              f'One actual {field} picker')
        check(sequence(declarations[picker], 'session', '.', saver, '(', 'selected', ')'),
              f'{field} picker calls its own save callback')
        check(sequence(declarations[saver], 'withContext', '(', 'Dispatchers', '.', 'IO', ')', '{',
                       'ModuleUiStyle', '.', writer, '('), f'{field} save uses the IO dispatcher')
        check(words.count(picker) == 2 and sequence(settings, '{', picker, '(', ')', '}'),
              f'Only the Settings tab invokes {picker}')
        for name in (picker, saver):
            body = declarations[name]
            check(not any(t.text in ('"setBoolean"', 'request', 'settings', 'putBoolean', 'store') for t in lex(body)),
                  f'{name} stays isolated from the business repository')
            callbacks.append(body)
    field = 'uiStyle'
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
    for label, wired in settings_rows(settings).items():
        check(wired, f'Settings {label} row displays its current value and invokes the correct action')
    # Source-level regression guards only: real animation rendering still needs a device.
    navigate_words = [t.text for t in lex(declarations['navigate'])]
    check(navigate_words.index('clearTabTransition') < navigate_words.index('capturePageNavigation'),
          'Page navigation clears the other animation before taking its snapshot')
    for name in ('switchHomeTab', 'beginTabTransition'):
        check(sequence(declarations[name], '{', 'clearPageNavigationTransition', '(', ')'),
              name + ' clears any page-navigation overlay first')
    check(sequence(declarations['beginTabTransition'], 'scroll', '.', 'translationX', '=', 'if', '(',
                   'pageTransition', '=', '=', 'ModuleUiStyle', '.', 'PageTransition', '.', 'AOSP', ')',
                   'transition', '.', 'direction', '*', 'width', '.', 'toFloat', '(', ')', 'else', '0f'),
          'Only AOSP starts an incoming tab off-screen')
    check(sequence(declarations['beginTabTransition'], 'scroll', '.', 'alpha', '=', 'if', '(',
                   'pageTransition', '=', '=', 'ModuleUiStyle', '.', 'PageTransition', '.', 'FADE', ')',
                   '0f', 'else', '1f'), 'Fade starts transparent rather than sliding')
    check(sequence(declarations['render'], 'swipeFrame', '?', '.', 'swipeEnabled', '=', 'page', '=', '=',
                   'Page', '.', 'HOME', '&', '&', '!', 'closed'),
          'No-animation mode does not disable swipe navigation')
    check(sequence(declarations['settleHomeSwipe'], 'switchHomeTab', '(', 'expectedTarget', ')'),
          'No-animation swipes still settle through normal tab selection')
    check(sequence(host, 'SettingsHome', '.', 'setNavigationDragListener', '(',
                   'homeNavigation', ',', ':', ':', 'updateNavigationSwipe', ')'),
          'Host receives real navigation-bar drag samples')
    check(sequence(declarations['beginTabTransition'], 'SettingsHome', '.', 'navigationPosition', '(',
                   'homeNavigation', ')') and
          sequence(declarations['beginTabTransition'], 'SettingsHome', '.', 'setNavigationTransition', '(',
                   'homeNavigation', ',', 'true', ')'),
          'Host takes ownership from the currently rendered navigation position')
    return dict(initializers='\n'.join(initializers), style_editable=style_editable, callbacks='\n'.join(callbacks))


# All Android APIs below are inert and intentionally local to this test. A false
# commit updates the fake's memory but not its disk map, reflecting the fact that
# Android SharedPreferences may expose a new memory value even when disk commit
# fails. The displayed-selection test must therefore observe the Session field,
# not infer success from a subsequent preferences read.
STUBS = {
    'Context.kt': r'''package android.content
import android.content.res.Resources
import android.content.pm.PackageManager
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
  val packageName="com.tencent.mm"
  val packageManager=PackageManager()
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
   fun setView(view:android.view.View)=this
   fun setPositiveButton(label:String,listener:((AlertDialog,Int)->Unit)?)=this
  fun setMessage(message:String)=this
  fun setSingleChoiceItems(choices:Array<String>,selected:Int,listener:(AlertDialog,Int)->Unit)=apply{
   dialog.choices=choices;dialog.selected=selected;dialog.callback=listener
  }
  fun setNegativeButton(label:String,listener:((AlertDialog,Int)->Unit)?)=this
   fun create()=dialog
   fun show()=dialog.also{it.show()}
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
object Build {
 const val MANUFACTURER="Test"
 const val MODEL="Phone"
 object VERSION {const val SDK_INT=35;const val RELEASE="15"}
}
object SystemClock {fun uptimeMillis()=System.nanoTime()/1_000_000L}
''',
    'PackageInfo.kt': r'''package android.content.pm
class PackageInfo {var versionName:String?="8.0.80";var versionCode=8080;var longVersionCode=8080L}
class PackageManager {fun getPackageInfo(name:String,flags:Int)=PackageInfo()}
''',
    'Animation.kt': r'''package android.animation
import android.view.animation.Interpolator
open class Animator
open class AnimatorListenerAdapter {
 open fun onAnimationStart(animation:Animator){}
 open fun onAnimationCancel(animation:Animator){}
 open fun onAnimationEnd(animation:Animator){}
}
class ValueAnimator private constructor(private val values:FloatArray):Animator() {
 var duration=300L;var interpolator:Any?=null
 var animatedValue:Float=values.first()
  private set
 var animatedFraction=0f
  private set
 var isRunning=false
  private set
 var isStarted=false
  private set
 private val updates=mutableListOf<(ValueAnimator)->Unit>()
 private val listeners=mutableListOf<AnimatorListenerAdapter>()
 fun addUpdateListener(listener:(ValueAnimator)->Unit){updates+=listener}
 fun addListener(listener:AnimatorListenerAdapter){listeners+=listener}
 fun removeAllUpdateListeners(){updates.clear()}
 fun removeAllListeners(){listeners.clear()}
 fun start(){
  isRunning=true;isStarted=true;active+=this;startCount++
  listeners.toList().forEach{it.onAnimationStart(this)}
  if(isRunning)step(if(autoFinish||duration==0L)1f else 0f)
 }
 private fun step(fraction:Float){
  if(!isRunning)return
  val raw=fraction.coerceIn(0f,1f)
  animatedFraction=(interpolator as? Interpolator)?.getInterpolation(raw)?:raw
  val segment=animatedFraction*(values.size-1)
  val index=segment.toInt().coerceIn(0,(values.size-2).coerceAtLeast(0))
  animatedValue=if(values.size==1)values.single() else
   values[index]+(values[index+1]-values[index])*(segment-index)
  updates.toList().forEach{it(this)}
  if(raw>=1f&&isRunning)finish()
 }
 private fun finish(){
  isRunning=false;isStarted=false;active-=this
  listeners.toList().forEach{it.onAnimationEnd(this)}
 }
 fun end(){if(isRunning)step(1f)}
 fun cancel(){
  if(!isStarted)return
  isRunning=false;isStarted=false;active-=this
  val snapshot=listeners.toList()
  snapshot.forEach{it.onAnimationCancel(this)}
  snapshot.forEach{it.onAnimationEnd(this)}
 }
 companion object {
  var autoFinish=true
  var startCount=0
   private set
  private val active=linkedSetOf<ValueAnimator>()
  val running:List<ValueAnimator> get()=active.toList()
  fun ofFloat(vararg values:Float):ValueAnimator {require(values.isNotEmpty());return ValueAnimator(values.copyOf())}
  // An absolute 0..1 time for each currently running animation, not business progress.
  fun advance(fraction:Float){active.toList().forEach{it.step(fraction)}}
  fun reset(){active.forEach{it.isRunning=false;it.isStarted=false};active.clear();autoFinish=true;startCount=0}
 }
}
''',
    'Interpolator.kt': r'''package android.view.animation
import kotlin.math.pow
fun interface Interpolator {fun getInterpolation(input:Float):Float}
class LinearInterpolator:Interpolator {override fun getInterpolation(input:Float)=input}
class DecelerateInterpolator(private val factor:Float=1f):Interpolator {
 override fun getInterpolation(input:Float)=1f-(1f-input).pow(2f*factor)
}
''',
    'Graphics.kt': r'''package android.graphics
object Color {
 const val WHITE=-1;const val BLACK=-16777216;const val TRANSPARENT=0;const val GRAY=-7829368
 fun red(c:Int)=c ushr 16 and 255
 fun green(c:Int)=c ushr 8 and 255
 fun blue(c:Int)=c and 255
 fun parseColor(value:String):Int {
  val hex=value.removePrefix("#");return (hex.toLong(16) or if(hex.length==6)0xff000000L else 0L).toInt()
 }
}
class Typeface {companion object {
 val DEFAULT=Typeface();const val NORMAL=0;const val BOLD=1
 fun create(base:Typeface,style:Int)=Typeface()
 fun create(name:String,style:Int)=Typeface()
}}
open class ColorFilter
class ColorMatrix {fun setSaturation(value:Float){}}
class ColorMatrixColorFilter(matrix:ColorMatrix):ColorFilter()
class Bitmap {
 enum class Config {ARGB_8888}
 val width=0;val height=0
 val isRecycled=false
 fun eraseColor(color:Int){}
 companion object {fun createBitmap(w:Int,h:Int,config:Config):Bitmap=error("No hardware backdrop in JVM test")}
}
class Outline {fun setRoundRect(l:Int,t:Int,r:Int,b:Int,radius:Float){}}
class Path {
 enum class Direction {CW}
 var roundRect=emptyList<Float>()
 fun reset(){roundRect=emptyList()}
 fun addRoundRect(l:Float,t:Float,r:Float,b:Float,rx:Float,ry:Float,direction:Direction){roundRect=listOf(l,t,r,b,rx,ry)}
 fun moveTo(x:Float,y:Float){};fun lineTo(x:Float,y:Float){};fun close(){}
 fun arcTo(oval:RectF,start:Float,sweep:Float,forceMoveTo:Boolean){}
 }
 open class Shader { enum class TileMode { CLAMP, REPEAT, MIRROR } }
 class LinearGradient(x0:Float,y0:Float,x1:Float,y1:Float,colors:IntArray,stops:FloatArray?,tile:Shader.TileMode):Shader()
 class RadialGradient(x:Float,y:Float,radius:Float,colors:IntArray,stops:FloatArray?,tile:Shader.TileMode):Shader()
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
class Paint(flags:Int=0) {
 enum class Style {FILL,STROKE}
 enum class Cap {ROUND};enum class Join {ROUND}
 var strokeCap:Cap?=null;var strokeJoin:Join?=null
 var color=0;var alpha=255;var style=Style.FILL;var strokeWidth=0f
 var shader:Shader?=null;var colorFilter:ColorFilter?=null
 companion object {const val ANTI_ALIAS_FLAG=1}
}
class Canvas(bitmap:Bitmap?=null) {
 data class Op(val kind:String,val values:List<Float>,val color:Int,val alpha:Int,val style:Paint.Style,val stroke:Float)
 val ops=mutableListOf<Op>()
  val isHardwareAccelerated=false
  fun setBitmap(bitmap:Bitmap?){}
  fun drawPath(path:Path,p:Paint){ops+=Op("path",path.roundRect,p.color,p.alpha,p.style,p.strokeWidth)}
  fun drawLine(x0:Float,y0:Float,x1:Float,y1:Float,p:Paint){}
  fun scale(x:Float,y:Float){}
  fun scale(x:Float,y:Float,pivotX:Float,pivotY:Float){}
 fun saveLayer(rect:RectF?,paint:Paint)=0
 fun restore(){}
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
abstract class ViewOutlineProvider {abstract fun getOutline(view:View,outline:android.graphics.Outline)}
class ViewConfiguration {
 val scaledTouchSlop=8
 companion object {fun get(c:Context)=ViewConfiguration()}
}
class MotionEvent(val actionMasked:Int,val x:Float,val y:Float) {
 companion object {const val ACTION_DOWN=0;const val ACTION_UP=1;const val ACTION_MOVE=2;const val ACTION_CANCEL=3}
}
class ViewTreeObserver {
 fun interface OnScrollChangedListener {fun onScrollChanged()}
 val isAlive=true
 val listeners=linkedSetOf<OnScrollChangedListener>()
 fun addOnScrollChangedListener(listener:OnScrollChangedListener){listeners+=listener}
 fun removeOnScrollChangedListener(listener:OnScrollChangedListener){listeners-=listener}
 fun dispatchOnScrollChanged(){listeners.toList().forEach{it.onScrollChanged()}}
}
open class View(val context:Context) {
 fun interface OnLayoutChangeListener {
  fun onLayoutChange(v:View,l:Int,t:Int,r:Int,b:Int,oldL:Int,oldT:Int,oldR:Int,oldB:Int)
 }
 val layoutListeners=linkedSetOf<OnLayoutChangeListener>()
 fun addOnLayoutChangeListener(listener:OnLayoutChangeListener){layoutListeners+=listener}
 fun removeOnLayoutChangeListener(listener:OnLayoutChangeListener){layoutListeners-=listener}
 val resources get()=context.resources
 var width=56;var height=48;var measuredWidth=0;var measuredHeight=0
 var minimumHeight=0;var minimumWidth=0;var minHeight:Int get()=minimumHeight;set(v){minimumHeight=v}
 var isEnabled=true;var isClickable=false;var isFocusable=false;var isSelected=false
 var importantForAccessibility=0;var contentDescription:CharSequence?=null
 var background:Drawable?=null;@JvmField var backgroundColor=0;var backgroundTintList:Any?=null
 var elevation=0f;var translationZ=0f;var clipToOutline=false;var visibility=VISIBLE
 var alpha=1f;var translationX=0f;var translationY=0f;var scaleX=1f;var scaleY=1f
 var pivotX=0f;var pivotY=0f;var scrollY=0
 var layoutDirection=0;var layoutParams:ViewGroup.LayoutParams?=null;var parent:ViewGroup?=null
 var padding=intArrayOf(0,0,0,0);val windowToken=Any();var invalidations=0;var accessibilityEvents=0
 var left=0;var right=0;val paddingLeft get()=padding[0];val paddingRight get()=padding[2]
 var outlineProvider:ViewOutlineProvider?=null;val viewTreeObserver=ViewTreeObserver();var isAttachedToWindow=false
 val postedCallbacks=mutableListOf<Runnable>()
 fun postOnAnimation(action:Runnable){postedCallbacks+=action}
 fun post(action:Runnable):Boolean {postedCallbacks+=action;return true}
 fun postDelayed(action:Runnable,delay:Long)=post(action)
 fun removeCallbacks(action:Runnable)=postedCallbacks.removeAll{it===action}
 fun runPostedCallbacks(){val pending=postedCallbacks.toList();postedCallbacks.clear();pending.forEach{it.run()}}
 fun setWillNotDraw(value:Boolean){}
 fun getLocationInWindow(out:IntArray){}
 fun postInvalidateOnAnimation(){invalidate()}
 open fun onAttachedToWindow(){isAttachedToWindow=true};open fun onDetachedFromWindow(){isAttachedToWindow=false}
 open fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){}
 open fun onTouchEvent(ev:MotionEvent)=false
 open fun draw(canvas:Canvas){onDraw(canvas)}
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
 val childCount get()=children.size
 fun getChildAt(index:Int)=children.getOrNull(index)
 fun requestDisallowInterceptTouchEvent(disallow:Boolean){}
 open fun onInterceptTouchEvent(ev:MotionEvent)=false
 open fun dispatchDraw(canvas:Canvas){}
 override fun draw(canvas:Canvas){super.draw(canvas);dispatchDraw(canvas)}
  fun addView(view:View,params:LayoutParams=LayoutParams(-2,-2)){addView(view,children.size,params)}
  fun addView(view:View,index:Int){addView(view,index,view.layoutParams?:LayoutParams(-2,-2))}
  fun addView(view:View,index:Int,params:LayoutParams){
   check(view.parent==null){"A view cannot have two parents"}
   view.parent=this;view.layoutParams=params;children.add(if(index<0)children.size else index,view)
  }
  fun indexOfChild(view:View)=children.indexOf(view)
  fun removeView(view:View){if(children.remove(view)){view.parent=null;if(view.isAttachedToWindow)view.onDetachedFromWindow()}}
  fun removeViewAt(index:Int){removeView(children[index])}
  fun removeAllViews(){children.toList().forEach(::removeView)}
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
  var isTextSelectable=false
 fun setTextSize(unit:Int,value:Float){textSize=value}
 fun setTextColor(value:Int){textColor=value}
  open fun setText(value:CharSequence?){text=value?:""}
  fun setTextIsSelectable(value:Boolean){isTextSelectable=value}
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
open class LinearLayout(c:Context):ViewGroup(c) {
 var orientation=VERTICAL;var gravity=0
 class LayoutParams(w:Int,h:Int,val weight:Float=0f):ViewGroup.LayoutParams(w,h) {
  var topMargin=0;var bottomMargin=0;var marginStart=0;var marginEnd=0
 }
 companion object {const val VERTICAL=1;const val HORIZONTAL=0}
}
open class FrameLayout(c:Context):ViewGroup(c) {
 class LayoutParams(w:Int,h:Int,var gravity:Int=0):ViewGroup.LayoutParams(w,h) {
  var topMargin=0;var bottomMargin=0;var marginStart=0;var marginEnd=0
 }
}
open class ScrollView(c:Context):ViewGroup(c)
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
import android.animation.ValueAnimator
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
import kotlin.math.roundToInt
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
private const val TRANSITION="page_transition_animation"
private fun app(p:Prefs)=Application().apply{files[PREFS]=p;files["business"]=Prefs().apply{memory["enabled"]=true}}
private fun prefsChecks(){
 val p=Prefs();val app=app(p)
 ok(ModuleUiStyle.DEFAULT==ModuleUiStyle.Kind.MATERIAL3,"new installs default to Material 3 Expressive")
 ok(ModuleUiStyle.read(app)==ModuleUiStyle.DEFAULT,"missing preference falls back")
 // Each file needs a cold read: ModuleUiStyle caches the last confirmed value per SharedPreferences.
 for(raw in listOf<Any?>("", "future-style", "WEUI", "Material3", null, 42, true)){
  val corrupt=Prefs().apply{memory[KEY]=raw}
  ok(ModuleUiStyle.read(app(corrupt))==ModuleUiStyle.DEFAULT,"unknown/corrupt $raw falls back without throwing")
  ok(corrupt.reads==1&&corrupt.edits==0,"invalid value is actually read without repair writes")
 }
 val broken=Prefs().apply{fail="read"}
 ok(ModuleUiStyle.read(app(broken))==ModuleUiStyle.DEFAULT&&broken.reads==1&&broken.edits==0,"reader exception falls back")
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
 ok(p.memory[KEY]==kinds.first().id&&p.disk[KEY]==kinds.last().id&&ModuleUiStyle.read(app)==kinds.last(),
    "uncommitted memory value never replaces the confirmed style")
 for(stage in listOf("edit","put","commit")){
  p.fail=stage;ok(!ModuleUiStyle.save(app,kinds.last()),"$stage exception is reported as failure")
 }
 p.fail="";app.failOpen=true
 ok(!ModuleUiStyle.save(app,kinds.last()),"save open exception is reported as failure")
 ok(p.writes.all{it.first==KEY}&&p.booleanWrites==0&&p.applies==0,"only style string is written, never business boolean/apply")
 ok(app.opened.all{it.first==PREFS&&it.second==Context.MODE_PRIVATE},"UI-only preference file and private mode")
 ok((app.files.getValue("business") as Prefs).memory==mapOf("enabled" to true),"unrelated business preferences unchanged")
}
private fun transitionChecks(){
 val values=ModuleUiStyle.PageTransition.values()
 val default=ModuleUiStyle.PageTransition.AOSP
 ok(ModuleUiStyle.KEY_PAGE_TRANSITION==TRANSITION,"stable page transition preference key")
 ok(values.map{it.id to it.label}==listOf("aosp" to "AOSP","fade" to "淡入淡出","none" to "无动画"),
    "three ordered transition ids and picker labels")
 val p=Prefs();val context=app(p)
 ok(ModuleUiStyle.readPageTransition(context)==default&&p.edits==0,"missing transition falls back without writes")
 for(raw in listOf<Any?>("","future","FADE"," none",null,42,true)){
  val invalid=Prefs().apply{memory[TRANSITION]=raw}
  ok(ModuleUiStyle.readPageTransition(app(invalid))==default&&invalid.reads==1&&invalid.edits==0,
     "unknown or corrupt transition $raw falls back to AOSP without rewriting")
 }
  val broken=Prefs().apply{fail="read"}
  ok(ModuleUiStyle.readPageTransition(app(broken))==default&&broken.reads==1&&broken.edits==0,
     "transition read failure falls back without repair")
  p.memory[KEY]="weui";p.disk[KEY]="weui"
 for(value in values){
  val previous=p.commits
  ok(ModuleUiStyle.savePageTransition(context,value)&&p.commits==previous+1&&
     p.disk==mapOf(KEY to "weui",TRANSITION to value.id),"${value.id} commits only the transition id")
  val reopened=app(Prefs().apply{memory.putAll(p.disk)})
  ok(ModuleUiStyle.readPageTransition(reopened)==value&&ModuleUiStyle.read(reopened)==ModuleUiStyle.Kind.WEUI,
     "${value.id} reloads alongside the existing style")
 }
  val confirmed=p.disk.toMap()
  p.commitResult=false
  ok(!ModuleUiStyle.savePageTransition(context,default)&&p.disk==confirmed,"false transition commit leaves disk unchanged")
  ok(p.memory[TRANSITION]==default.id&&ModuleUiStyle.readPageTransition(context)==values.last(),
     "failed transition commit cannot leak its in-memory candidate into a reopened page")
  p.commitResult=true
  for(stage in listOf("edit","put","commit")){
   p.fail=stage
   ok(!ModuleUiStyle.savePageTransition(context,default)&&p.disk==confirmed,"transition $stage exception is reported")
   ok(ModuleUiStyle.readPageTransition(context)==values.last(),"transition $stage exception preserves the confirmed reader value")
 }
 p.fail="";context.failOpen=true
 ok(ModuleUiStyle.readPageTransition(context)==default&&!ModuleUiStyle.savePageTransition(context,default),
    "transition preference open failure falls back and reports save failure")
 ok(p.writes.all{it.first==TRANSITION}&&p.booleanWrites==0&&p.applies==0&&
    context.opened.all{it==(PREFS to Context.MODE_PRIVATE)},"transition uses private UI preferences and synchronous commits only")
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
 val names=listOf("主页","功能","插件","日志","设置")
 val titles=listOf("黑耳钉","功能","插件","日志","设置")
 ok(listOf(SettingsHome.TAB_HOME,SettingsHome.TAB_FEATURES,SettingsHome.TAB_PLUGINS,SettingsHome.TAB_LOGS,
    SettingsHome.TAB_SETTINGS)==names.indices.toList(),"five host tab indices match navigation order")
 for(kind in ModuleUiStyle.Kind.values())for(night in listOf(false,true))for(density in listOf(1f,2f)){
  val a=Activity();a.resources.displayMetrics.density=density
  val root=LinearLayout(a);val nav=LinearLayout(a);val entered=mutableListOf<String>();val queries=mutableListOf<String>();val tabs=mutableListOf<Int>();var learned=0
  val categories=listOf(SettingsHome.Entry("Alpha","one","A"),SettingsHome.Entry("Beta","two","B"))
  val features=listOf(SettingsHome.Entry("圆形头像","点击进入设置","ROUND_AVATAR"),SettingsHome.Entry("Other","description","OTHER"))
  val customAccent=0xff123456.toInt();val customSelected=0xffabcdee.toInt();val t=ModuleUiStyle.tokens(kind,night)
  val wekit=kind==ModuleUiStyle.Kind.MATERIAL3
  val accent=if(wekit)Color.parseColor(if(night)"#99D4A2" else "#336940") else customAccent
  val selected=if(wekit)t.selected else customSelected
  val primary=if(wekit)t.ink else blend(accent,t.ink,0.15f)
  val secondary=if(wekit)t.secondary else blend(accent,t.secondary,0.38f)
  val inactive=if(wekit)t.secondary else blend(t.ink,accent,0.50f)
  val navFill=if(wekit)t.surface else blend(t.surface,accent,0.06f)
  val searchFill=if(wekit)t.search else blend(t.search,accent,0.15f)
  SettingsHome.moduleStyle=kind
  SettingsHome.resetNavigation()
  fun build(tab:Int,bar:LinearLayout=nav,glass:Boolean=false){
    SettingsHome.build(a,root,bar,"",tab,night,categories,features,{queries+=it},{entered+=it},{tabs+=it},customAccent,customSelected,glass,
     versionLabel="2.0.4 (77)",buildTimeLabel="2026/12/26 12:00:00",onLearnMore={learned++})
   val titleRow=root.children.first() as LinearLayout
   val title=titleRow.children.single() as TextView
   ok(title.text==titles[tab]&&title.textSize==t.titleSp.toFloat()&&title.textColor==primary,
      "${names[tab]} has the styled title without an embedded version label")
   ok(bar.children.map{it.contentDescription}==names,"five named navigation tabs remain in order")
   ok(bar.children.filter{it.isSelected}==listOf(bar.children[tab]),"only ${names[tab]} is selected")
   for((i,child) in bar.children.withIndex()){
    val label=(child as LinearLayout).children.last() as TextView
    ok(label.text==names[i]&&label.textColor==(if(i==tab)accent else inactive),"${names[i]} uses its active/inactive palette")
   }
   ok(descendants(root).filterIsInstance<EditText>().size==(if(tab==SettingsHome.TAB_FEATURES)1 else 0),
      "only Features owns the search field")
  }
  build(SettingsHome.TAB_HOME)
  ok(root.backgroundColor==t.background,"actual home background follows ${kind.id}/$night")
  ok((nav.background as GradientDrawable).fill==navFill&&
     (nav.background as GradientDrawable).cornerRadius==t.navRadiusDp*density,
     "plain home nav follows selected radius and surface")
  val active=nav.children.first() as LinearLayout
  ok(((active.background as RippleDrawable).content as GradientDrawable).fill==selected,"plain nav uses Material selection or custom override")
  nav.children.forEach{it.performClick()};ok(tabs==names.indices.toList(),"all five tabs preserve callbacks")
  val homeLabels=descendants(root).filterIsInstance<TextView>()
    ok(homeLabels.map{it.text}.containsAll(listOf("模块已激活","2.0.4 (77)","libxposed","设备信息","微信版本","模块版本",
      "构建时间","设备型号","Android 版本","加载环境","了解更多","黑耳钉使用说明"))&&
      homeLabels.none{it.text=="功能分类"||it.text=="常用功能"||it.text=="Alpha"||it.text=="Beta"},
      "home restores module status and device-information content")
   homeLabels.single{it.text=="黑耳钉使用说明"}.parent!!.parent!!.performClick()
   ok(learned==1&&entered.isEmpty()&&queries.isEmpty(),"learn-more row dispatches its dedicated callback")
  entered.clear()
  for(tab in listOf(SettingsHome.TAB_PLUGINS,SettingsHome.TAB_LOGS,SettingsHome.TAB_SETTINGS)){
   build(tab);ok(root.children.size==1,"${names[tab]} leaves content to the Host")
  }
  build(SettingsHome.TAB_FEATURES)
  val search=descendants(root).filterIsInstance<EditText>().single()
  val searchShape=search.parent!!.background as GradientDrawable
  ok(searchShape.fill==searchFill&&searchShape.cornerRadius==t.searchRadiusDp*density,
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
  search.setText("头像")
  val result=descendants(card).filterIsInstance<TextView>().single{it.text=="圆形头像"}
  result.parent!!.parent!!.performClick()
  ok(entered==listOf("ROUND_AVATAR")&&queries==listOf("头像")&&sectionLabel.text=="搜索结果","search executes actual result and route callbacks")
  search.setText("no-match")
  ok(descendants(card).filterIsInstance<TextView>().any{it.text=="没有匹配的功能"},"unmatched search keeps its empty state")
  search.setText("")
  ok(descendants(card).filterIsInstance<TextView>().any{it.text=="Alpha"}&&sectionLabel.text=="实用功能"&&
     queries==listOf("头像","no-match",""),"clearing search restores categories and updates query")

  // Supply synthetic slot bounds, not synthetic navigation logic. Exercise the
  // same custom view the Host creates, including its real non-GPU fallback.
  val bar=SettingsHome.createNavigation(a,root)
  fun drawBar():List<Canvas.Op>{
   bar.width=(328*density).toInt();bar.height=(64*density).toInt()
   bar.children.forEachIndexed{i,v->v.left=((4+i*64)*density).toInt();v.right=v.left+(64*density).toInt()}
   val canvas=Canvas();bar.draw(canvas);return canvas.ops
  }
  build(SettingsHome.TAB_HOME,bar)
  val plain=drawBar()
  ok(plain.map{it.color}==listOf(navFill,selected)&&plain.last().values.first()==6*density,
     "custom bar draws both the themed surface and selected pill")
  SettingsHome.setNavigationDrag(bar,.5f)
  val moving=drawBar().last().values
  ok(moving[0]>6*density&&moving[0]<38*density&&moving[2]-moving[0]>60*density,
     "real liquid lens moves and stretches between two tab slots")
  SettingsHome.setNavigationDrag(bar,null)
  ok(drawBar()==plain,"clearing drag restores the selected pill")
  build(SettingsHome.TAB_FEATURES,bar,true)
  val glass=drawBar()
  val tint=if(wekit)t.search else t.surface
  ok(bar.elevation==10*density&&glass.any{it.color==((tint and 0xffffff) or 0x66000000)}&&
     glass.last().values.first()==70*density,"glass fallback tints the capsule and draws the Features selection")
  for(enabled in listOf(false,true))navigationMotionChecks(a,night,density,enabled,customAccent,customSelected,accent,inactive)
 }
 println("PASS controlled real navigation: linear pill, retained drag, release/cancel, retarget, cached children and callbacks")
}
// The clock only drives Android listener callbacks. All navigation state,
// interpolation, touch arbitration, tab selection and drawing are production code.
private fun navigationMotionChecks(a:Activity,night:Boolean,density:Float,glass:Boolean,customAccent:Int,
                                   customSelected:Int,accent:Int,inactive:Int){
 val scope="${SettingsHome.moduleStyle.id}/night=$night/density=$density/glass=$glass"
 val source=LinearLayout(a);val root=LinearLayout(a)
 val replacement=LinearLayout(a)
 SettingsHome.resetNavigation()
 val bar=SettingsHome.createNavigation(a,source)
 val stale=mutableListOf<Int>();val picks=mutableListOf<Pair<Int,Float>>()
 fun position()=checkNotNull(SettingsHome.navigationPosition(bar)){"no live navigation position: $scope"}
 fun render(tab:Int,callback:(Int)->Unit){
  SettingsHome.build(a,root,bar,"",tab,night,emptyList(),emptyList(),{},{},callback,customAccent,customSelected,glass)
 }
  fun labels()=bar.children.map{((it as LinearLayout).children.last() as TextView).textColor}
  fun expectedLabel(index:Int,position:Float):Int {
   val weight=(1f-abs(position-index)).coerceIn(0f,1f)
   fun channel(shift:Int):Int {
    val from=(inactive ushr shift) and 255;val to=(accent ushr shift) and 255
    return (from+(to-from)*weight).roundToInt().coerceIn(0,255)
   }
   return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
  }
 fun selected(tab:Int){
  ok(bar.children.withIndex().filter{it.value.isSelected}.map{it.index}==listOf(tab),
     "$scope one accessible selected tab at $tab")
 }
 fun iconWeights(expected:Float){
  bar.children.forEachIndexed{index,tab->
   val icons=(tab as LinearLayout).children.first() as FrameLayout
   val active=(1f-abs(expected-index)).coerceIn(0f,1f)
   ok(icons.childCount==2&&abs(icons.children[1].alpha-active)<.0001f&&
      abs(icons.children[0].alpha-(1f-active))<.0001f,"$scope cached icon alpha follows the live pill at $index")
  }
 }
 fun pill(expected:Float,step:String):Float {
  val actual=position()
  ok(actual.isFinite()&&abs(actual-expected)<.0001f,"$scope $step position: expected $expected, got $actual")
  val canvas=Canvas();bar.draw(canvas)
  val values=canvas.ops.last().values
  val center=(values[0]+values[2])*.5f/density
  val width=(values[2]-values[0])/density
  ok(abs(center-(36f+64f*expected))<.005f,"$scope $step center moves linearly, got $center for $expected")
  ok(width in 59.99f..92f&&values[0]>=0f&&values[2]<=bar.width,"$scope $step stretch is bounded ($width)")
  iconWeights(expected)
  return width
 }
 fun settled(tab:Int){
  ok(abs(pill(tab.toFloat(),"settled $tab")-60f)<.005f,"$scope $tab settles at the unstretched width")
  selected(tab)
   ok(labels()==bar.children.indices.map{expectedLabel(it,tab.toFloat())},"$scope $tab final label colors")
  ok(ValueAnimator.running.isEmpty(),"$scope no old animation left after settling $tab")
 }
 fun intermediate(from:Float,target:Float,stage:String):Float {
  ValueAnimator.advance(.10f)
  val frame=position()
  ok(frame>minOf(from,target)&&frame<maxOf(from,target),"$scope $stage advances between $from and $target: $frame")
  pill(frame,stage)
  return frame
 }
 render(0){stale+=it}
 bar.width=(328*density).toInt();bar.height=(64*density).toInt()
 bar.children.forEachIndexed{i,v->v.left=((4+i*64)*density).toInt();v.right=v.left+(64*density).toInt()}
 bar.onAttachedToWindow()
 val original=descendants(bar)
 fun cached(){
  val current=descendants(bar)
  ok(bar.childCount==5&&current.size==original.size&&current.indices.all{current[it]===original[it]},
     "$scope repeated same-palette renders reuse all tabs, labels and icons")
 }
 // Record what the owner observes at the instant a click or release is delivered.
  val observe:(Int)->Unit={target->picks+=target to position()}
  val localSelect:(Int)->Unit={target->
   picks+=target to position()
   SettingsHome.selectNavigation(bar,target)
  }
 ValueAnimator.autoFinish=false
 try {
  settled(0)
  SettingsHome.setNavigationTransition(bar,true)
  val starts=ValueAnimator.startCount
  SettingsHome.setNavigationDrag(bar,.25f)
  val quarter=pill(.25f,"external quarter")
   render(0,observe);cached();pill(.25f,"same-target configure")
  SettingsHome.setNavigationBackdrop(bar,replacement)
  ok(source.viewTreeObserver.listeners.isEmpty()&&source.layoutListeners.isEmpty()&&
     replacement.viewTreeObserver.listeners.size==1&&replacement.layoutListeners.size==1,
     "$scope live backdrop replacement detaches the old scroll observer")
  SettingsHome.selectNavigation(bar,1);selected(1)
   render(1,observe);cached();pill(.25f,"new target preserves external progress")
  SettingsHome.setNavigationDrag(bar,.5f)
  val half=pill(.5f,"external half")
  ok(quarter>60f&&half>60f,"$scope drag has visible but bounded stretch")
  val colors=labels()
   ok(colors==bar.children.indices.map{expectedLabel(it,.5f)},
      "$scope label palette follows the pill with per-channel blend, not the incoming page")
  ok(ValueAnimator.startCount==starts,"$scope external progress owns its clock without a competing spring")
   SettingsHome.setNavigationDrag(bar,1f);SettingsHome.setNavigationDrag(bar,null)
   SettingsHome.setNavigationTransition(bar,false);settled(1)
  // Real click handlers must use the current render's callback. A repeated
  // render in the middle must not replace the spring or lose its start pose.
  fun click(tab:Int){
   val before=position();val count=picks.size
    render(bar.children.indexOfFirst{it.isSelected},localSelect)
    bar.children[tab].performClick()
   ok(stale.isEmpty()&&picks.size==count+1&&picks.last()==(tab to before),"$scope fresh callback for tab $tab")
   selected(tab);pill(before,"selection to $tab starts at visible position")
  }
  click(4)
  val outward=intermediate(1f,4f,"rapid click forward")
  val active=ValueAnimator.running.single();val count=ValueAnimator.startCount
   render(4,localSelect);cached();pill(outward,"reconfigure during spring")
  ok(ValueAnimator.running.single()===active&&ValueAnimator.startCount==count,"$scope same-target render retains its animator")
  click(0)
  ok(!active.isRunning&&ValueAnimator.running.size==1,"$scope retarget cancels old spring without settling it")
  val reverse=intermediate(outward,0f,"rapid reverse")
  click(3);intermediate(reverse,3f,"second retarget")
   ValueAnimator.advance(1f);settled(3);render(3,observe);cached()

  // Android starts routing MOVE events to the bar only after a horizontal
  // interception. Exercise these real methods, not a local gesture model.
  fun gesture(delta:Float,ending:Int,expectedTarget:Int){
   val before=position();val expected=before+delta;val beforePicks=picks.size
   val x=(36f+64f*before)*density;val y=30f*density
   ok(!bar.onInterceptTouchEvent(MotionEvent(MotionEvent.ACTION_DOWN,x,y)),"$scope down remains available to children")
   val sign=if(delta>0f)1f else -1f
   val capture=x+sign*12f*density
   ok(bar.onInterceptTouchEvent(MotionEvent(MotionEvent.ACTION_MOVE,capture,y)),"$scope horizontal drag intercepted past slop")
   val firstSample=before+sign*(12f*density-8f)/(64f*density)
   pill(firstSample,"slop crossing keeps post-slop motion")
   val finalX=x+sign*(8f+abs(delta)*64f*density)
   ok(bar.onTouchEvent(MotionEvent(MotionEvent.ACTION_MOVE,finalX,y)),"$scope real bar consumed move")
   pill(expected,"finger drag before release")
   ok(bar.onTouchEvent(MotionEvent(ending,finalX,y)),"$scope bar handled release/cancel")
   pill(expected,"release/cancel must not snap")
   if(ending==MotionEvent.ACTION_UP){
    ok(picks.size==beforePicks+1&&picks.last().first==expectedTarget&&abs(picks.last().second-expected)<.0001f,
       "$scope release callback observes the final live fraction before ownership transfers")
   }else{
    ok(picks.drop(beforePicks).all{it.first==expectedTarget},"$scope cancel and short drags do not commit a new tab")
   }
   intermediate(expected,expectedTarget.toFloat(),"spring after bar release/cancel")
   ValueAnimator.advance(1f);settled(expectedTarget);cached()
  }
  fun shortGesture(){
   val before=position();val count=picks.size
   val x=(36f+64f*before)*density;val y=30f*density
   ok(!bar.onInterceptTouchEvent(MotionEvent(MotionEvent.ACTION_DOWN,x,y)),"$scope short drag down remains child-owned")
   ok(!bar.onInterceptTouchEvent(MotionEvent(MotionEvent.ACTION_MOVE,x+7f,y)),"$scope motion below slop is not intercepted")
   ok(!bar.onInterceptTouchEvent(MotionEvent(MotionEvent.ACTION_UP,x+7f,y)),"$scope short drag never becomes a page transition")
   pill(before,"below-slop motion leaves pill stationary")
   ok(picks.size==count,"$scope below-slop motion sends no selection callback")
   ValueAnimator.advance(1f);settled(before.roundToInt())
  }
  shortGesture()
  gesture(.25f,MotionEvent.ACTION_UP,3)
  gesture(-.75f,MotionEvent.ACTION_CANCEL,3)
  gesture(-.75f,MotionEvent.ACTION_UP,2)
  ok(stale.isEmpty(),"$scope cached views never retain an obsolete callback")
  // A new drag can take over a spring before it reaches its logical target.
   render(2,localSelect);click(4);intermediate(2f,4f,"before drag takeover")
   gesture(-.25f,MotionEvent.ACTION_CANCEL,4)
   // A Host can take over during release without losing the final finger
   // sample. Re-delivery of the intercepting MOVE must not notify it twice.
   val dragStarts=mutableListOf<Float>();val dragSamples=mutableListOf<Pair<Float,Float>>()
   val hostReleases=mutableListOf<Pair<Int,Float>>()
   SettingsHome.setNavigationDragStartListener(bar){dragStarts+=it}
   SettingsHome.setNavigationDragListener(bar){dragSamples+=it to position()}
   render(4){target->
    hostReleases+=target to position()
    SettingsHome.setNavigationTransition(bar,true)
    SettingsHome.selectNavigation(bar,target)
   }
   val hostX=(36f+64f*4f)*density;val hostY=30f*density
   val intercept=MotionEvent(MotionEvent.ACTION_MOVE,hostX-12f*density,hostY)
   ok(!bar.onInterceptTouchEvent(MotionEvent(MotionEvent.ACTION_DOWN,hostX,hostY)),"$scope Host drag DOWN remains child-owned")
   ok(bar.onInterceptTouchEvent(intercept),"$scope Host drag crosses slop")
   ok(dragStarts==listOf(4f)&&dragSamples.size==1&&dragSamples.single().first==dragSamples.single().second,
      "$scope first drag sample is delivered after the live position is updated")
   ok(bar.onTouchEvent(intercept)&&dragSamples.size==1,"$scope re-delivered interception sample is deduplicated")
   val move=MotionEvent(MotionEvent.ACTION_MOVE,hostX-(8f+.65f*64f*density),hostY)
   ok(bar.onTouchEvent(move)&&dragSamples.size==2,"$scope new MOVE notifies the Host once")
   ok(bar.onTouchEvent(move)&&dragSamples.size==2,"$scope repeated MOVE is deduplicated")
   val upX=hostX-(8f+.75f*64f*density)
   ok(bar.onTouchEvent(MotionEvent(MotionEvent.ACTION_UP,upX,hostY)),"$scope Host receives the final UP sample")
   ok(dragSamples.size==3&&dragSamples.all{abs(it.first-it.second)<.0001f}&&
      hostReleases.size==1&&hostReleases.single().first==3&&abs(hostReleases.single().second-3.25f)<.0001f,
      "$scope Host sees distinct MOVE/UP samples and the final fraction before takeover")
   selected(3);pill(3.25f,"Host release takeover retains finger fraction")
   ValueAnimator.advance(1f)
   pill(3.25f,"Host owns settling without a competing local spring")
   ok(ValueAnimator.running.isEmpty(),"$scope no local position animation remains during Host takeover")
   SettingsHome.setNavigationDrag(bar,3.125f);pill(3.125f,"Host drives intermediate settling sample")
   SettingsHome.setNavigationDrag(bar,3f)
   SettingsHome.setNavigationTransition(bar,false)
   SettingsHome.setNavigationDrag(bar,null);settled(3)
   SettingsHome.setNavigationDragStartListener(bar,null)
   SettingsHome.setNavigationDragListener(bar,null)
   SettingsHome.setNavigationBackdrop(bar,null)
  ok(replacement.viewTreeObserver.listeners.isEmpty()&&replacement.layoutListeners.isEmpty(),
     "$scope clearing the backdrop removes its observers")
 } finally {
  bar.onDetachedFromWindow()
  ValueAnimator.reset()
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
 prefsChecks();transitionChecks();tokenChecks();homeChecks();switchChecks()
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
  private var homeTab=SettingsHome.TAB_SETTINGS
  private var pendingBackupExport:Boolean?=null
  STYLE_EDITABLE
  private val night=false
  INITIALIZERS
  val displayed get()=uiStyle
  val transition get()=pageTransition
  val renders=mutableListOf<ModuleUiStyle.Kind>()
  val notices=mutableListOf<String>()
  val events=mutableListOf<String>()
  private fun render(){renders+=uiStyle;events+="render:${uiStyle.id}:${if(styleSaving)"saving" else "ready"}"}
  private fun toast(value:String){notices+=value;events+="toast:$value"}
  fun openPicker(){chooseUiStyle()}
  fun openTransition(){choosePageTransition()}
  fun finish(){closed=true;picker?.setOnDismissListener(null);picker?.dismiss();picker=null;scope.cancel()}
  fun currentPicker()=picker
  fun setPage(value:String){page=value}
  fun setHomeTab(value:Int){homeTab=value}
  fun setBusy(value:Boolean){busy=value}
  fun setBusinessSaving(value:Boolean){state.saving=value}
  fun setStyleSaving(value:Boolean){styleSaving=value}
  fun startBackup(export:Boolean){pendingBackupExport=export}
  CALLBACKS
}
internal fun hostChecks(){
  // Calls the extracted production picker/save methods against the actual guards.
  for(transitionPicker in listOf(false,true))
  for(gate in listOf("closed","finishing","destroyed","page","tab","busy","business-saving","style-saving","export","import")){
   val p=Prefs().apply{memory["interface_style"]="miuix";memory["page_transition_animation"]="fade"}
   val app=Application().apply{files["blackearstud_module_ui"]=p}
   val activity=Activity(app);val main=MainQueue();val session=PickerSession(activity,main)
   if(transitionPicker)session.openTransition() else session.openPicker()
   val dialog=session.currentPicker()!!
   when(gate){
    "closed"->session.finish()
    "finishing"->activity.isFinishing=true
    "destroyed"->activity.isDestroyed=true
    "page"->session.setPage("BEAUTY")
    "tab"->session.setHomeTab(SettingsHome.TAB_FEATURES)
    "busy"->session.setBusy(true)
    "business-saving"->session.setBusinessSaving(true)
    "style-saving"->session.setStyleSaving(true)
    "export","import"->session.startBackup(gate=="export")
   }
   dialog.choose(if(transitionPicker)ModuleUiStyle.PageTransition.NONE.ordinal else ModuleUiStyle.Kind.COUI.ordinal)
   ok(session.displayed==ModuleUiStyle.Kind.MIUIX&&session.transition==ModuleUiStyle.PageTransition.FADE&&
      p.commits==0&&session.events.isEmpty(),"actual picker (transition=$transitionPicker) ignores stale/blocked $gate callback")
   if(gate!="closed")ok(dialog.isShowing,"guarded $gate callback does not dismiss the active picker")
   session.finish()
  }
  for(gate in listOf("closed","finishing","destroyed","busy","business-saving","style-saving","export","import")){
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
    "export","import"->session.startBackup(gate=="export")
   }
   val count=AlertDialog.all.size;session.openPicker();session.openTransition()
   ok(AlertDialog.all.size==count&&session.currentPicker()==null,"neither picker opens while $gate")
   session.finish()
  }

  for(success in listOf(true,false)){
   val p=Prefs().apply{memory["interface_style"]="weui";memory["page_transition_animation"]="fade";disk.putAll(memory);commitResult=success}
   val activity=Activity(Application().apply{files["blackearstud_module_ui"]=p})
   val main=MainQueue();val session=PickerSession(activity,main)
   session.openTransition();val dialog=session.currentPicker()!!
   val fade=ModuleUiStyle.PageTransition.FADE;val none=ModuleUiStyle.PageTransition.NONE
    ok(dialog.title=="页面过渡动画"&&dialog.choices.toList()==ModuleUiStyle.PageTransition.values().map{it.label}&&
       dialog.selected==fade.ordinal,"actual transition picker shows all choices and the stored value")
    dialog.choose(-1);dialog.choose(ModuleUiStyle.PageTransition.values().size)
    ok(dialog.isShowing&&p.commits==0&&session.events.isEmpty(),"transition picker ignores invalid indices")
    dialog.choose(none.ordinal)
   ok(!dialog.isShowing&&session.transition==fade&&session.events==listOf("render:weui:saving"),
      "pending transition save keeps the confirmed selection")
   main.until{session.notices.isNotEmpty()}
   val expected=if(success)none else fade
   ok(p.commits==1&&p.writes==listOf("page_transition_animation" to none.id)&&session.transition==expected&&
      p.disk["page_transition_animation"]==expected.id&&session.displayed==ModuleUiStyle.Kind.WEUI,
      "actual transition callback only publishes a successful selection")
    ok(session.notices.single()==(if(success)"页面过渡动画已更新" else "页面过渡动画保存失败，仍使用原设置"),
       "actual transition save reports its result")
    session.finish()
    val reopened=PickerSession(activity,MainQueue())
    ok(reopened.transition==expected,"reopened Host page never displays a failed transition candidate")
    reopened.finish()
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
    for host in HOSTS:
        paths[host].update({dep.name: ROOT / 'engines' / host / dep for dep in NAV_DEPS})
    sources = {host: {name: path.read_text(encoding='utf-8') for name, path in group.items()}
               for host, group in paths.items()}
    before = {path: hashlib.sha256(path.read_bytes()).hexdigest()
              for group in paths.values() for path in group.values()}
    gradle = ROOT / 'app/build.gradle.kts'
    before[gradle] = hashlib.sha256(gradle.read_bytes()).hexdigest()
    check(current_version(gradle.read_text(encoding='utf-8')), 'Module version 2.0.11 / 84')
    host = source_checks(sources, args.components_only)
    compiler, runtime = compiler_inputs(args)
    with tempfile.TemporaryDirectory(prefix='blackear-interface-style-') as folder:
        temp = Path(folder)
        fixture = dict(STUBS)
        for dep in NAV_DEPS:
            check(sources['v8080'][dep.name] == sources['v8081'][dep.name], f'Two-engine parity: {dep.name}')
            fixture[dep.name] = sources['v8080'][dep.name]
        for name in FILES[:-1]:
            fixture[name] = sources['v8080'][name]
        fixture['InterfaceStyleTest.kt'] = COMPONENT_TEST.replace('HOST_RUN', 'hostChecks()' if host else '')
        if host:
            value = HOST_FIXTURE
            for marker, replacement in [('INITIALIZERS', host['initializers']),
                                        ('STYLE_EDITABLE', host['style_editable']), ('CALLBACKS', host['callbacks'])]:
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
    print('LIMIT: No Android layout/rasterization, hardware glass shader, animation timing, complete Host session, lifecycle/process recreation or real disk failure.', flush=True)
    return 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except (AssertionError, OSError, subprocess.SubprocessError) as error:
        print('FAIL: ' + str(error), file=sys.stderr, flush=True)
        sys.exit(1)
