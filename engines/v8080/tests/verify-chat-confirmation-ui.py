#!/usr/bin/env python3
"""Focused JVM UI-contract tests for ChatQuickConfirmation; no host actions or device UI."""
from pathlib import Path
import argparse
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True, help='Gradle module artifact cache')
p.add_argument('--android-jar', type=Path, required=True, help='Android 37 SDK android.jar for production-source compile')
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
source = root / 'app/src/main/java/com/luckycry/blackearstud/ui/ChatQuickConfirmation.kt'
assert source.is_file() and a.android_jar.is_file()
assert 'setOnDismissListener' not in source.read_text(), 'parent must own the dismiss/focus handoff'


def jar(group, name, version):
    found = list((a.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    assert len(found) == 1, (name, found)
    return found[0]

stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
annotations = jar('org.jetbrains', 'annotations', '13.0')
compiler_cp = ':'.join(map(str, [
    jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib, annotations,
    jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
    jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
]))
compiler = ['java', '-cp', compiler_cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib', '-no-reflect', '-jvm-target', '21']

# First compile the actual production source against the real SDK API surface.
with tempfile.TemporaryDirectory(prefix='chat-confirmation-sdk-') as temporary:
    out = Path(temporary) / 'classes'
    out.mkdir()
    cp = ':'.join(map(str, [a.android_jar.resolve(), stdlib, annotations]))
    subprocess.run(compiler + ['-classpath', cp, '-d', str(out), str(source)], check=True)

stubs = {
'android/content/Context.kt': r'''package android.content
import android.content.res.Resources
open class Context(val resources: Resources = Resources())
interface DialogInterface {
 fun interface OnShowListener { fun onShow(dialog: DialogInterface) }
 fun interface OnDismissListener { fun onDismiss(dialog: DialogInterface) }
}''',
'android/content/res/Configuration.kt': r'''package android.content.res
class Configuration(var uiMode: Int = 0) {
 companion object { const val UI_MODE_NIGHT_MASK = 0x30; const val UI_MODE_NIGHT_YES = 0x20 }
}
class Resources(val displayMetrics: android.util.DisplayMetrics = android.util.DisplayMetrics(),
                val configuration: Configuration = Configuration())
class ColorStateList(val defaultColor: Int) {
 companion object { fun valueOf(color: Int) = ColorStateList(color) }
}''',
'android/util/DisplayMetrics.kt': r'''package android.util
class DisplayMetrics(var widthPixels: Int = 1080, var heightPixels: Int = 1920, var density: Float = 3f)''',
'android/graphics/Color.kt': r'''package android.graphics
object Color {
 const val WHITE: Int = -1
 const val TRANSPARENT: Int = 0
 fun parseColor(value: String): Int = value.removePrefix("#").let { s ->
   val n = s.toLong(16)
   when (s.length) { 6 -> (0xff000000L or n).toInt(); 8 -> n.toInt(); else -> error("bad color") }
 }
}''',
'android/graphics/Typeface.kt': r'''package android.graphics
class Typeface(val family: String, val style: Int) {
 companion object {
  const val NORMAL = 0
  @JvmField val DEFAULT = Typeface("system-default", NORMAL)
  @JvmStatic fun create(base: Typeface?, style: Int): Typeface = Typeface(base?.family ?: "system-default", style)
  @JvmStatic fun create(family: String?, style: Int): Typeface = Typeface(family ?: "system-default", style)
 }
}''',
'android/graphics/Vector.kt': r'''package android.graphics
class Paint(flags: Int = 0) {
 var color=0; var strokeWidth=0f; var strokeCap=Cap.ROUND; var strokeJoin=Join.ROUND; var style=Style.FILL
 enum class Cap { ROUND }; enum class Join { ROUND }; enum class Style { FILL, STROKE }
 companion object { const val ANTI_ALIAS_FLAG=1 }
}
class Path {
 val commands=mutableListOf<String>()
 fun moveTo(x:Float,y:Float){commands+="move"};fun lineTo(x:Float,y:Float){commands+="line"}
 fun cubicTo(x1:Float,y1:Float,x2:Float,y2:Float,x3:Float,y3:Float){commands+="cubic"}
 fun close(){commands+="close"}
}
class Canvas {
 val shapes=mutableListOf<String>(); var saves=0;var restores=0
 fun save():Int{ saves++;return saves };fun translate(x:Float,y:Float){};fun scale(x:Float,y:Float){}
 fun drawPath(p:Path,paint:Paint){shapes+="path:${paint.style}:${p.commands.joinToString()}:${paint.color}"}
 fun drawLine(x:Float,y:Float,x2:Float,y2:Float,p:Paint){shapes+="line"}
 fun drawCircle(x:Float,y:Float,r:Float,p:Paint){shapes+="circle"}
 fun restoreToCount(c:Int){restores++}
}''',
'android/graphics/drawable/Drawable.kt': r'''package android.graphics.drawable
open class Drawable
class ColorDrawable(val color: Int) : Drawable()
class GradientDrawable : Drawable() {
 var colorValue: Int = 0
 var cornerRadius: Float = 0f
 fun setColor(color: Int) { colorValue = color }
}
class RippleDrawable(val ripple: android.content.res.ColorStateList, val content: Drawable?, val mask: Drawable?) : Drawable()''',
'android/view/View.kt': r'''package android.view
import android.content.Context
import android.graphics.drawable.Drawable
open class View(val context: Context) {
 var background: Drawable? = null
 var backgroundTintList: android.content.res.ColorStateList? = null
 var backgroundTintMode: Any? = null
 var layoutParams: ViewGroup.LayoutParams? = null
 var overScrollMode: Int = 0
 var padding = intArrayOf(0,0,0,0)
 val paddingLeft get()=padding[0];val paddingTop get()=padding[1];val paddingRight get()=padding[2];val paddingBottom get()=padding[3]
 var width=100;var height=100;var importantForAccessibility=0
 var measuredHeight=0;var syntheticHeight=0;var lastHeightSpec=0
 fun measure(w:Int,h:Int){lastHeightSpec=h;onMeasure(w,h)}
 fun draw(canvas:android.graphics.Canvas){onDraw(canvas)}
 open fun onDraw(canvas:android.graphics.Canvas){}
 private var listener: OnClickListener? = null
 fun setPadding(left: Int, top: Int, right: Int, bottom: Int) { padding = intArrayOf(left,top,right,bottom) }
 fun setOnClickListener(value: OnClickListener?) { listener = value }
 fun performClick(): Boolean { listener?.onClick(this); return listener != null }
 fun interface OnClickListener { fun onClick(view: View) }
 object MeasureSpec {
  const val UNSPECIFIED = 0
  const val EXACTLY = 0x40000000
  const val AT_MOST = -0x80000000
  fun getMode(value: Int) = value and -0x40000000
  fun getSize(value: Int) = value and 0x3fffffff
  fun makeMeasureSpec(size: Int, mode: Int) = (size and 0x3fffffff) or mode
 }
 companion object { const val OVER_SCROLL_IF_CONTENT_SCROLLS = 1;const val IMPORTANT_FOR_ACCESSIBILITY_NO=2 }
 open fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {measuredHeight=syntheticHeight}
}''',
'android/view/ViewGroup.kt': r'''package android.view
import android.content.Context
open class ViewGroup(context: Context) : View(context) {
 companion object { fun getChildMeasureSpec(spec:Int,padding:Int,size:Int)=View.MeasureSpec.makeMeasureSpec((View.MeasureSpec.getSize(spec)-padding).coerceAtLeast(0),View.MeasureSpec.EXACTLY) }
 open class LayoutParams(var width: Int, var height: Int) {
  companion object { const val MATCH_PARENT = -1; const val WRAP_CONTENT = -2 }
 }
 val children = mutableListOf<View>()
 open fun addView(child: View) { children += child }
 open fun addView(child: View, params: LayoutParams) { child.layoutParams = params; children += child }
}''',
'android/view/Gravity.kt': r'''package android.view
object Gravity { const val CENTER = 17; const val START = 0x00800003; const val CENTER_VERTICAL = 0x10 }''',
'android/view/Window.kt': r'''package android.view
import android.graphics.drawable.Drawable
class Window {
 var background: Drawable? = null
 var width = 0
 var height = 0
 fun setBackgroundDrawable(drawable: Drawable?) { background = drawable }
 fun setLayout(width: Int, height: Int) { this.width = width; this.height = height }
}''',
'android/view/WindowManager.kt': r'''package android.view
interface WindowManager { class LayoutParams { companion object { const val WRAP_CONTENT = -2 } } }''',
'android/widget/LinearLayout.kt': r'''package android.widget
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
open class LinearLayout(context: Context) : ViewGroup(context) {
 var orientation = 0
 var gravity = Gravity.CENTER
 class LayoutParams(width: Int, height: Int, var weight: Float = 0f) : ViewGroup.LayoutParams(width,height) {
  var marginEnd = 0;var marginStart=0;var topMargin=0
  fun setMargins(left: Int, top: Int, right: Int, bottom: Int) { marginEnd = right }
 }
 companion object { const val HORIZONTAL = 0; const val VERTICAL = 1 }
 override fun addView(child: View) { super.addView(child) }
 fun addView(child: View, params: LayoutParams) { super.addView(child, params) }
}''',
'android/widget/TextView.kt': r'''package android.widget
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
open class TextView(context: Context) : View(context) {
 var text: CharSequence = ""
 var textSize = 0f
 var textColorValue = 0
 var gravity = Gravity.CENTER
 var typeface: Typeface? = Typeface("inherited-calligraphic", 3)
 var includeFontPadding = true
 var lineSpacingExtra = 0f
 var lineSpacingMultiplier = 1f
 var isAllCaps = false
 var minWidth = 0
 var minimumHeight = 0
 var stateListAnimator: Any? = null
 var elevation = 0f
 fun setTextColor(value: Int) { textColorValue = value }
 fun setLineSpacing(extra: Float, multiplier: Float) { lineSpacingExtra = extra; lineSpacingMultiplier = multiplier }
}''',
'android/widget/Button.kt': r'''package android.widget
import android.content.Context
class Button(context: Context) : TextView(context)''',
'android/widget/ScrollView.kt': r'''package android.widget
import android.content.Context
import android.view.View
import android.view.ViewGroup
open class ScrollView(context: Context) : ViewGroup(context) {
 var isFillViewport = false
 var clipToPadding = true
 override fun addView(child: View) { super.addView(child) }
 override fun addView(child: View, params: ViewGroup.LayoutParams) { super.addView(child, params) }
}''',
'android/app/Activity.kt': r'''package android.app
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.DisplayMetrics
class Activity(val night: Boolean = false, width: Int = 1080, height: Int = 1920, density: Float = 3f) : Context(
 Resources(DisplayMetrics(width,height,density), Configuration(if (night) Configuration.UI_MODE_NIGHT_YES else 0))) {
 var isFinishing = false
 var isDestroyed = false
}''',
'android/app/AlertDialog.kt': r'''package android.app
import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.view.Window
class AlertDialog internal constructor(val context: Context, val theme: Int, val contentView: View) : DialogInterface {
 val window = Window()
 var isShowing = false; private set
 var cancelableState = true
 var outsideCancelableState = false
 private var showListener: DialogInterface.OnShowListener? = null
 private var dismissListener: DialogInterface.OnDismissListener? = null
 fun setCancelable(value: Boolean) { cancelableState = value }
 fun setCanceledOnTouchOutside(value: Boolean) { outsideCancelableState = value }
 fun setOnShowListener(value: DialogInterface.OnShowListener?) { showListener = value }
 fun setOnDismissListener(value: DialogInterface.OnDismissListener?) { dismissListener = value }
 fun show() { isShowing = true; showListener?.onShow(this) }
 fun dismiss() { if (!isShowing) return; isShowing = false; dismissListener?.onDismiss(this) }
 fun cancel() { if (cancelableState) dismiss() }
 class Builder(val context: Context, val theme: Int) {
  private var view: View? = null
  fun setView(view: View) = apply { this.view = view }
  fun create() = AlertDialog(context, theme, checkNotNull(view))
 }
}''',
'android/R.kt': r'''package android
object R { object style { const val Theme_DeviceDefault_Dialog_Alert = 1; const val Theme_DeviceDefault_Light_Dialog_Alert = 2 } }''',
}

test = r'''package com.luckycry.blackearstud.ui
import android.app.Activity
import android.app.AlertDialog
import android.R
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.View
import android.view.ViewGroup

private fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) view.children.flatMap(::all) else emptyList()
private fun buttons(dialog: AlertDialog) = all(dialog.contentView).filterIsInstance<Button>()
private var checks = 0
private fun verify(condition: Boolean, message: String) { check(condition) { message }; checks++ }

fun main() {
 val longWarning = (1..120).joinToString(" ") { "长字体警告内容$it" }
 for (night in listOf(false, true)) {
  val activity = Activity(night=night, width=1080, height=1920, density=3f)
  lateinit var dialog: AlertDialog
  var called = 0
  var dismissNotices = 0
  var callbackSawShowing = false
  dialog = ChatQuickConfirmation.create(activity, "需要确认", longWarning) {
   called++
   callbackSawShowing = dialog.isShowing
  }
  verify(dialog.theme == if (night) R.style.Theme_DeviceDefault_Dialog_Alert else R.style.Theme_DeviceDefault_Light_Dialog_Alert, "day/night dialog theme")
  verify(dialog.cancelableState && dialog.outsideCancelableState, "cancel/back/outside remains available")
  val views = all(dialog.contentView)
  val title = views.filterIsInstance<TextView>().single { it.text == "需要确认" }
  val body = views.filterIsInstance<TextView>().single { it.text == longWarning }
  verify(title.textSize == 21f && body.textSize == 15f, "readable 21sp title and 15sp body")
  verify(title.typeface?.family == "sans-serif-medium" && body.typeface?.family == "sans-serif" && title.typeface?.style == Typeface.NORMAL && body.typeface?.style == Typeface.NORMAL, "system sans face overrides inherited decorative face")
  verify(!title.isAllCaps && !body.isAllCaps, "body and title remain plain readable text")
  verify(views.filterIsInstance<ScrollView>().single() is CappedScrollView, "warning text uses adaptive capped scroll view")
  val cap = views.filterIsInstance<CappedScrollView>().single().maxHeightPx
  verify(cap in 1..1140, "large body has a bounded adaptive height: $cap")
  val card = dialog.contentView.background as GradientDrawable
  verify(card.cornerRadius >= 20f * activity.resources.displayMetrics.density, "rounded card surface")
  verify(card.colorValue == Color.parseColor(if (night) "#202329" else "#FFFFFF"), "day/night card surface")
  verify(views.filterIsInstance<TextView>().any { it.text == "操作确认" }, "small explicit operation-confirmation badge")
   verify(views.filterIsInstance<TextView>().any { it.text == "继续前，请确认当前聊天及操作对象" }, "calm context reminder in scroll content")
   val riskParent=views.filterIsInstance<LinearLayout>().single { it.children.contains(body) }
   verify((riskParent.background as GradientDrawable).colorValue == Color.parseColor(if(night) "#342E25" else "#FFF7EB"), "full warning uses subtle day/night risk surface")
   verify(body.text == longWarning && body.lineSpacingMultiplier > 1f, "entire risk text preserved with readable spacing")
   val emblem=views.filterIsInstance<ConfirmationEmblem>().single()
   verify(!emblem.call && emblem.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO, "decorative generic emblem stays outside spoken content")
   val emblemCanvas=android.graphics.Canvas();emblem.draw(emblemCanvas)
   verify(emblemCanvas.shapes.size == 3 && emblemCanvas.saves == emblemCanvas.restores, "warning emblem uses vector paths not font glyphs")
   val pair = buttons(dialog)
  verify(pair.map { it.text.toString() } == listOf("取消", "继续"), "balanced neutral cancel and explicit confirm labels")
  val left = pair[0].layoutParams as LinearLayout.LayoutParams
  val right = pair[1].layoutParams as LinearLayout.LayoutParams
  verify(left.width == 0 && right.width == 0 && left.weight == right.weight && left.weight == 1f, "two equally weighted actions")
  verify(left.height == ViewGroup.LayoutParams.WRAP_CONTENT && right.height == ViewGroup.LayoutParams.WRAP_CONTENT, "button row wraps enlarged labels instead of clipping at a fixed height")
  verify(pair.all { it.minimumHeight >= 48 * activity.resources.displayMetrics.density }, "large accessible minimum button targets")
  val cancelFill=(pair[0].background as android.graphics.drawable.RippleDrawable).content as GradientDrawable
  val confirmFill=(pair[1].background as android.graphics.drawable.RippleDrawable).content as GradientDrawable
  verify(cancelFill.colorValue == Color.parseColor(if (night) "#333841" else "#F0F2F4") && confirmFill.colorValue == Color.parseColor("#087A50"), "cancel and continue retain explicit theme-independent fills")
  verify(pair.all { it.backgroundTintList == null && it.backgroundTintMode == null }, "host background tint cannot recolor explicit action buttons")
  verify(pair.all { it.textColorValue != 0 }, "button text color is explicitly set")
  dialog.setOnDismissListener { dismissNotices++ } // Parent owns its dismiss/focus handoff.
  dialog.show()
  val expectedMaxWidth = minOf(360 * 3, 1080 - 32 * 3)
  verify(dialog.window.width == expectedMaxWidth && dialog.window.width <= 360 * 3, "wide display respects 360dp width cap")
  verify(dialog.window.height == -2, "dialog height adapts to content")
  verify((dialog.window.background as ColorDrawable).color == Color.TRANSPARENT, "rounded card is not covered by the default dialog panel")
  pair[1].performClick()
  verify(called == 1 && callbackSawShowing, "confirm is invoked once while card is still visible")
  verify(!dialog.isShowing, "confirm dismisses after callback")
  verify(dismissNotices == 1, "parent dismiss listener remains installed and fires after confirm")
  pair[1].performClick()
  verify(called == 1, "stale/double confirm after close is ignored")
 }
 val narrow = Activity(night=false, width=300, height=700, density=1f)
 val narrowDialog = ChatQuickConfirmation.create(narrow, "风险", "请确认") {}
 narrowDialog.show()
 verify(narrowDialog.window.width == 268 && narrowDialog.window.width <= 360, "narrow display leaves side margins")
 val cancelButtons = buttons(narrowDialog)
 var cancelCalls = 0
 val cancelled = ChatQuickConfirmation.create(narrow, "取消测试", "不得执行") { cancelCalls++ }
 val staleConfirm = buttons(cancelled).single { it.text == "继续" }
 cancelled.show()
 buttons(cancelled).single { it.text == "取消" }.performClick()
 verify(!cancelled.isShowing && cancelCalls == 0, "cancel never confirms")
 staleConfirm.performClick()
 verify(cancelCalls == 0, "stale confirm click after cancel never dispatches")
 val back = ChatQuickConfirmation.create(narrow, "返回测试", "返回应取消") { cancelCalls++ }
 back.show(); back.cancel()
 buttons(back).single { it.text == "继续" }.performClick()
 verify(cancelCalls == 0, "back/outside cancellation never confirms")
 // Reserve enlarged action rows before computing the scroll budget.
  val sized = ChatQuickConfirmation.create(narrow, "视频通话确认", "可能立即呼叫；群语音还可能直接加入会议。") {}
  val card=sized.contentView as ConfirmationCard
  val scroll=card.children.filterIsInstance<CappedScrollView>().single()
  val actionRow=card.children.filterIsInstance<LinearLayout>().single()
  actionRow.syntheticHeight=184
  card.measure(View.MeasureSpec.makeMeasureSpec(268,View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.AT_MOST))
  verify(scroll.maxHeightPx == 138, "large-font action row reserved before scroll sizing")
  verify(card.children.last() === actionRow, "actions stay outside warning scroll region")
  actionRow.syntheticHeight=60
  card.measure(View.MeasureSpec.makeMeasureSpec(268,View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.AT_MOST))
  verify(scroll.maxHeightPx <= 380, "wide layouts do not create a huge message slab")
  val callEmblem=all(card).filterIsInstance<ConfirmationEmblem>().single()
  val callCanvas=android.graphics.Canvas();callEmblem.draw(callCanvas)
  verify(callEmblem.call && callCanvas.shapes.size==1 && callCanvas.shapes.single().contains("cubic"), "call confirmation uses a native vector handset emblem")
  verify(all(card).filterIsInstance<TextView>().any{it.text == "可能立即呼叫；群语音还可能直接加入会议。"}, "call and direct-conference risk is never shortened")
  verify(buttons(sized).all { it.typeface?.family == "sans-serif-medium" }, "buttons request named sans family instead of OEM DEFAULT")
  var failedCalls=0
  val throwing=ChatQuickConfirmation.create(narrow,"异常测试","完整风险") { failedCalls++;error("callback error") }
  throwing.show()
  try {buttons(throwing).last().performClick();error("expected callback error")} catch (_:IllegalStateException) {}
  verify(failedCalls==1&&!throwing.isShowing, "callback failure still dismisses in finally")
  buttons(throwing).last().performClick();verify(failedCalls==1,"failed callback consumes positive action")
  var finishingCalls=0
  val finishing=ChatQuickConfirmation.create(narrow,"关闭中","不得执行") { finishingCalls++ }
  finishing.show();narrow.isFinishing=true;buttons(finishing).last().performClick()
  verify(finishingCalls==0,"finishing Activity cannot accept positive action")
  println("PASS $checks ChatQuickConfirmation UI/action assertions; Android Dialog/View rendering and native dispatch are substitutes only")
}'''

with tempfile.TemporaryDirectory(prefix='chat-confirmation-ui-') as tmp:
    work = Path(tmp)
    sources = []
    for name, text in stubs.items():
        path = work / 'stubs' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    test_path = work / 'ChatQuickConfirmationTest.kt'
    test_path.write_text(test)
    classes = work / 'classes'
    classes.mkdir()
    cp = ':'.join(map(str, [stdlib, annotations]))
    compile_cmd = compiler + ['-classpath', cp, '-d', str(classes)] + list(map(str, sources)) + [str(source), str(test_path)]
    subprocess.run(compile_cmd, check=True)
    subprocess.run(['java', '-cp', ':'.join(map(str, [classes, stdlib, annotations])),
                    'com.luckycry.blackearstud.ui.ChatQuickConfirmationTestKt'], check=True)
print('PASS actual ChatQuickConfirmation production source compiled against Android 37 SDK')
