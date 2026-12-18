#!/usr/bin/env python3
"""Compile actual editor/icons/catalog with SDK37, then inert UI/Draft interaction contracts.
No Android measure/render, screenshot comparison, device, WeChat, prefs writes or native actions.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', type=Path, required=True)
p.add_argument('--android-jar', type=Path, required=True)
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
base = root / 'app/src/main/java/com/luckycry/blackearstud'
production = [base / 'ui/ChatQuickActionEditor.kt', base / 'ui/ChatQuickActionIcons.kt', base / 'config/ChatQuickActionOptions.kt']
assert all(path.is_file() for path in production) and a.android_jar.is_file()


def jar(group, name, version):
    paths = list((a.cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    assert len(paths) == 1, (name, paths)
    return str(paths[0])


stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
annotations = jar('org.jetbrains', 'annotations', '13.0')
compiler = ['java', '-cp', ':'.join([
    jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib, annotations,
    jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
    jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]),
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']

stubs = {
'Context.kt': r'''package android.content
import android.content.res.Resources
open class Context {val resources=Resources()}
''',
'Resources.kt': r'''package android.content.res
class ColorStateList(val defaultColor:Int){companion object{fun valueOf(color:Int)=ColorStateList(color)}}
class Resources {val displayMetrics=DisplayMetrics()}
class DisplayMetrics {var density=1f;var scaledDensity=1f;var widthPixels=320;var heightPixels=640}
''',
'Activity.kt': r'''package android.app
open class Activity:android.content.Context()
''',
'Graphics.kt': r'''package android.graphics
object Color {const val WHITE=-1}
class Typeface(val family:String,val style:Int){companion object{val DEFAULT=Typeface("system",0);const val NORMAL=0;fun create(base:Typeface,style:Int)=Typeface(base.family,style);fun create(family:String,style:Int)=Typeface(family,style)}}
class Paint(flags:Int=0){var color=0;var style=Style.FILL;var strokeWidth=0f;var strokeCap=Cap.ROUND;var strokeJoin=Join.ROUND;enum class Style{FILL,STROKE};enum class Cap{ROUND};enum class Join{ROUND};companion object{const val ANTI_ALIAS_FLAG=1}}
class Path {var operations=0;fun reset(){operations=0};fun moveTo(x:Float,y:Float){operations++};fun lineTo(x:Float,y:Float){operations++};fun cubicTo(a:Float,b:Float,c:Float,d:Float,e:Float,f:Float){operations++};fun close(){operations++}}
class RectF {fun set(a:Float,b:Float,c:Float,d:Float){}}
class Canvas {var primitives=0;var saves=0;var restores=0;fun save():Int{ saves++;return saves};fun translate(x:Float,y:Float){};fun scale(x:Float,y:Float){};fun drawRoundRect(rect:RectF,x:Float,y:Float,p:Paint){primitives++};fun drawCircle(x:Float,y:Float,r:Float,p:Paint){primitives++};fun drawLine(a:Float,b:Float,c:Float,d:Float,p:Paint){primitives++};fun drawPath(path:Path,p:Paint){check(path.operations>0);primitives++};fun drawOval(a:Float,b:Float,c:Float,d:Float,p:Paint){primitives++};fun restoreToCount(n:Int){restores++}}
''',
'Drawable.kt': r'''package android.graphics.drawable
open class Drawable
class GradientDrawable:Drawable(){var cornerRadius=0f;var fill=0;fun setColor(color:Int){fill=color}}
class RippleDrawable(val colors:android.content.res.ColorStateList,val content:Drawable?,val mask:Drawable?):Drawable()
''',
'View.kt': r'''package android.view
import android.content.Context
open class View(val context:Context){var isEnabled=true;var isFocusable=false;var alpha=1f;var minimumWidth=0;var minimumHeight=0;var contentDescription:CharSequence?=null;var importantForAccessibility=0;var background:android.graphics.drawable.Drawable?=null;var layoutParams:ViewGroup.LayoutParams?=null;var width=48;var height=48;var parent:ViewGroup?=null;var click:((View)->Unit)?=null;var padding=intArrayOf(0,0,0,0)
 fun setOnClickListener(listener:(View)->Unit){click=listener};fun performClick(){if(isEnabled)click?.invoke(this)};fun setPadding(a:Int,b:Int,c:Int,d:Int){padding=intArrayOf(a,b,c,d)}
 open fun onDraw(canvas:android.graphics.Canvas){}
 companion object{const val IMPORTANT_FOR_ACCESSIBILITY_NO=2}
}
open class ViewGroup(c:Context):View(c){open class LayoutParams(var width:Int,var height:Int);val children=mutableListOf<View>();fun addView(v:View,p:LayoutParams){check(v.parent==null);v.layoutParams=p;v.parent=this;children+=v}}
object Gravity{const val CENTER_VERTICAL=16;const val CENTER=17;const val END=8388613}
''',
'Widget.kt': r'''package android.widget
import android.content.Context
import android.view.*
open class LinearLayout(c:Context):ViewGroup(c){var orientation=VERTICAL;var gravity=0;class LayoutParams(w:Int,h:Int,var weight:Float=0f):ViewGroup.LayoutParams(w,h){var marginStart=0;var marginEnd=0;var topMargin=0};companion object{const val VERTICAL=1;const val HORIZONTAL=0}}
open class FrameLayout(c:Context):ViewGroup(c){class LayoutParams(w:Int,h:Int,var gravity:Int=0):ViewGroup.LayoutParams(w,h)}
open class TextView(c:Context):View(c){var text:CharSequence="";var textSize=0f;var typeface:android.graphics.Typeface?=android.graphics.Typeface("inherited-decorative",3);var includeFontPadding=false;var gravity=0;var textColorValue=0;var maxLines=Int.MAX_VALUE;var ellipsize:Any?=null;fun setTextColor(color:Int){textColorValue=color};fun setLineSpacing(extra:Float,multi:Float){}}
''',
}

test = r'''package com.luckycry.blackearstud.ui
import android.app.Activity
import android.view.*
import android.widget.*
import android.graphics.*
import android.graphics.drawable.*
import com.luckycry.blackearstud.config.ChatQuickActionOptions as A
private var count=0
private fun checkUi(ok:Boolean,label:String){check(ok){"test ${count+1}: $label"};count++}
private fun all(v:View):List<View> = listOf(v)+if(v is ViewGroup)v.children.flatMap(::all) else emptyList()
private class Fixture(val kind:A.Kind=A.Kind.PERSONAL,val night:Boolean=false,initial:String?=null,val enabled:Boolean=true){
 val owner=Activity();val draft=A.Draft(kind,initial);var current=true;var changes=0;var saves=0;var cancels=0;var savedValue:String?=null
 lateinit var root:LinearLayout
 init{render()}
 fun render(){root=LinearLayout(owner);ChatQuickActionEditor.build(owner,root,draft,enabled,night,if(night)-1 else -0xe0e0e1,if(night)-0x444445 else -0x979798,0xff3480ff.toInt(),if(night)0xff242426.toInt() else -1,{current},{changes++;render()},{saves++;savedValue=draft.value()},{cancels++})}
 fun byDesc(s:String)=all(root).single{it.contentDescription?.toString()==s}
 fun label(s:String)=all(root).filterIsInstance<TextView>().single{it.text.toString()==s}
 fun click(s:String){byDesc(s).performClick()}
}
fun main(){
 for(night in listOf(false,true)){
  val f=Fixture(night=night);val initial=f.draft.value();val expected=f.draft.expected
  checkUi(f.draft.ids==listOf(0,1,2,20),"four canonical personal defaults preserved")
  val up=f.byDesc("上移相册");val down=f.byDesc("下移文件")
  checkUi(!up.isEnabled&&!down.isEnabled&&up.alpha<1f&&down.alpha<1f,"end-point arrow controls disabled and visibly muted")
  checkUi(up.minimumHeight>=48&&up.minimumWidth>=48,"equal icon control accessible minimum target")
  val targets=listOf("上移拍摄","下移拍摄","移除拍摄").map(f::byDesc)
  checkUi(targets.all{it.layoutParams?.width==48&&it.layoutParams?.height==48},"three equal rounded touch targets")
  checkUi(targets.all{it.background is RippleDrawable},"controls have explicit pressed rounded backgrounds, not host button bevels")
  val title=f.label("相册");val labels=title.parent as LinearLayout;val leading=labels.parent as LinearLayout;val card=leading.parent as LinearLayout
  checkUi(card.orientation==LinearLayout.VERTICAL&&card.children.size==2&&card.children[0]===leading,"title row separate from sorting controls")
  checkUi(title.layoutParams?.width==-1&&title.layoutParams?.height==-2&&title.maxLines==Int.MAX_VALUE&&title.ellipsize==null,"full-width wrapping title never ellipsized or forced to screenshot height")
  checkUi(title.typeface?.family=="sans-serif"&&title.textSize==17f,"readable system title independent of inherited font")
  val badge=(leading.children.first() as FrameLayout).background as GradientDrawable
  checkUi(badge.fill==A.action(0)!!.semantic.let(ChatQuickActionIcon::badgeColor),"album badge is assigned its own semantic blue")
  checkUi(all(leading).any{it is ChatQuickActionIcon&&it.kind==ChatQuickActionIcon.Kind.ALBUM},"leading badge draws local album vector")
  checkUi((card.background as GradientDrawable).cornerRadius>=20f,"rounded selected card")
  checkUi(all(f.root).filterIsInstance<TextView>().none{it.text.toString().startsWith("1. ")},"plain numbered title replaced by badge with secondary position")
  up.click?.invoke(up);down.click?.invoke(down)
  checkUi(f.draft.value()==initial&&f.changes==0&&f.saves==0,"disabled arrows inert even if callback invoked directly")
  f.click("上移拍摄")
  checkUi(f.draft.ids.take(2)==listOf(1,0)&&f.changes==1&&f.saves==0,"up changes draft order only and rebuilds")
  f.click("下移拍摄")
  checkUi(f.draft.value()==initial&&f.changes==2&&f.saves==0,"down restores order without a save")
  f.click("移除文件")
  checkUi(20 !in f.draft.ids&&f.saves==0,"remove changes only real draft")
  val fileAdd=all(f.root).single{it.contentDescription?.toString()?.startsWith("添加文件，")==true}
  checkUi(fileAdd.background is RippleDrawable&&all(fileAdd).any{it is ChatQuickActionIcon&&it.kind==ChatQuickActionIcon.Kind.ADD},"addable row has local plus glyph and rounded feedback")
  fileAdd.performClick()
  checkUi(f.draft.value()==initial&&f.saves==0,"add appends to same draft without implicit save")
  f.click("全部取消")
  checkUi(f.draft.value()=="-"&&f.saves==0,"clear explicit empty selection stays a draft")
  checkUi(all(f.root).filterIsInstance<TextView>().any{it.text.toString().contains("保存空列表后")},"empty state explains hidden bar")
  f.click("恢复默认顺序")
  checkUi(f.draft.value()==initial&&f.draft.expected==expected&&f.saves==0,"restore retains captured CAS expected")
  f.click("保存此类型配置")
  checkUi(f.saves==1&&f.savedValue==initial,"only explicit save triggers parent save callback")
  f.click("取消未保存修改")
  checkUi(f.cancels==1&&f.saves==1,"cancel invokes navigation without save")
  val stale=f.byDesc("上移拍摄");f.current=false
  val before=f.draft.value();val changes=f.changes
  stale.click?.invoke(stale);f.click("全部取消");f.click("保存此类型配置");f.click("取消未保存修改")
  checkUi(f.draft.value()==before&&f.changes==changes&&f.saves==1&&f.cancels==1,"current/closed/saving gate prevents every stale operation")
  checkUi(all(f.root).filterIsInstance<TextView>().none{it.text.toString().contains("灰色项目")},"notes no longer claim unavailable rows are grey selectable controls")
 }
 val off=Fixture(enabled=false);val before=off.draft.value()
 val clickables=all(off.root).filter{it.click!=null}
 checkUi(clickables.isNotEmpty()&&clickables.all{!it.isEnabled},"saving/not-editable state disables every control")
 clickables.forEach{it.click?.invoke(it)}
 checkUi(off.draft.value()==before&&off.changes==0&&off.saves==0&&off.cancels==0,"disabled callbacks cannot mutate/save/cancel")
 val personal=Fixture(initial="-");val group=Fixture(kind=A.Kind.GROUP,initial="-")
 checkUi(all(personal.root).count{it.contentDescription?.toString()?.startsWith("添加语音视频，")==true}==1,"personal has exactly one unified call action")
 checkUi(all(group.root).count{it.contentDescription?.toString()?.startsWith("添加语音视频，")==true}==1,"group default exposes one unified native chooser")
 checkUi(all(group.root).count{it.contentDescription?.toString()?.startsWith("添加语音通话")==true}==1,"group retains optional distinctly named MultiTalk action")
 checkUi(all(personal.root).none{it.contentDescription?.toString()?.contains("MultiTalk")==true},"personal does not offer group MultiTalk")
 checkUi(all(personal.root).filterIsInstance<TextView>().none{it.text.toString() in setOf("视频通话","语音通话")}&&all(group.root).filterIsInstance<TextView>().count{it.text.toString()=="语音通话"}==1,"personal legacy labels removed and group voice is exactly four characters")
 checkUi(!personal.draft.toggle(4)&&!group.draft.toggle(4),"personal legacy4 cannot be directly added")
 val groupAdd=all(group.root).single{it.contentDescription?.toString()?.startsWith("添加语音通话")==true};groupAdd.performClick()
 checkUi(group.draft.value()=="3"&&personal.draft.value()=="-"&&group.saves==0,"optional group MultiTalk keeps native semantic3")
 val personalAdd=all(personal.root).single{it.contentDescription?.toString()?.startsWith("添加语音视频，")==true};personalAdd.performClick()
 checkUi(personal.draft.value()=="2"&&group.draft.value()=="3"&&personal.saves==0,"personal combined2 and optional group MultiTalk3 stay distinct")
 for((kind,raw,want)in listOf(Triple(A.Kind.PERSONAL,"4,20,2,0","2,20,0"),Triple(A.Kind.PERSONAL,"20,2,0,4","20,2,0"),Triple(A.Kind.PERSONAL,"4","2"),Triple(A.Kind.GROUP,"2,20,3,0","2,20,3,0"),Triple(A.Kind.GROUP,"20,3,0,2","20,3,0,2"),Triple(A.Kind.GROUP,"2","2"))){
  val migrated=Fixture(kind=kind,initial=raw)
  checkUi(migrated.draft.value()==want&&migrated.draft.expected==want&&A.normalize(kind,raw)==want,"legacy alias migrates at first position: $raw")
  checkUi(all(migrated.root).filterIsInstance<TextView>().count{it.text.toString()=="语音视频"}==1,"one default call title after migration")
  checkUi(migrated.saves==0&&migrated.changes==0,"migration never writes implicitly")
 }
 for((kind,raw)in listOf(A.Kind.PERSONAL to "4,4",A.Kind.PERSONAL to "2,2",A.Kind.PERSONAL to "4,99",A.Kind.GROUP to "2,2",A.Kind.GROUP to "4"))
  checkUi(A.normalize(kind,raw)==null&&A.read(kind,raw).isEmpty(),"invalid raw aliases fail closed before normalization")
 val colors=mutableSetOf<Int>()
 for(id in listOf(0,1,2,3,4,6,12,16,20,22)){
  val c=Canvas();val icon=ChatQuickActionIcon(Activity(),ChatQuickActionIcon.forSemantic(id),Color.WHITE);icon.onDraw(c)
  colors+=ChatQuickActionIcon.badgeColor(id)
  checkUi(c.primitives>0&&c.saves==1&&c.restores==1,"semantic $id has real bounded vector drawing")
 }
 checkUi(colors.size==9&&ChatQuickActionIcon.badgeColor(3)==ChatQuickActionIcon.badgeColor(4),"distinct colorful semantic badges, shared teal only for voice modes")
 for(kind in listOf(ChatQuickActionIcon.Kind.UP,ChatQuickActionIcon.Kind.DOWN,ChatQuickActionIcon.Kind.REMOVE,ChatQuickActionIcon.Kind.ADD)){
  val c=Canvas();ChatQuickActionIcon(Activity(),kind,Color.WHITE).onDraw(c);checkUi(c.primitives>0,"control $kind is a vector not a font glyph")
 }
 println("PASS $count actual quick-action editor/icons/Draft substitute interaction and vector contracts")
}'''

with tempfile.TemporaryDirectory(prefix='quick-action-editor-ui-') as tmp:
    work = Path(tmp)
    sdk = work / 'sdk'
    sdk.mkdir()
    real_cp = ':'.join([str(a.android_jar.resolve()), stdlib, annotations])
    subprocess.run(compiler + ['-classpath', real_cp, '-d', str(sdk)] + list(map(str, production)), check=True)
    print('PASS actual ChatQuickActionEditor/Icons/catalog sources compile against Android37 SDK')
    classes = work / 'classes'
    classes.mkdir()
    sources = []
    for name, value in {**stubs, 'EditorTest.kt': test}.items():
        path = work / name
        path.write_text(value)
        sources.append(path)
    cp = ':'.join([stdlib, annotations])
    subprocess.run(compiler + ['-nowarn', '-classpath', cp, '-d', str(classes)] + list(map(str, production + sources)), check=True)
    subprocess.run(['java', '-cp', ':'.join([str(classes), stdlib, annotations]), 'com.luckycry.blackearstud.ui.EditorTestKt'], check=True)

# Targeted callsite contracts: editor styling must not take over persistence/navigation.
host = (base / 'ui/HostSettingsScreen.kt').read_text()
start = host.index('        private fun chatQuickActionEditor(')
end = host.index('        private fun contactsSwitches()', start)
body = host[start:end]
for token in ['if (!state.ready)', 'state.groupQuickActions else state.personalQuickActions',
              'ChatQuickActionOptions.Draft(kind, saved)', '!closed && editable && page == currentPage && chatQuickActionsDraft === draft',
              'ChatQuickActionEditor.build(', 'if (current()) request("setChatQuickActionOptions"',
              'putString("order", draft.value()); putString("expected", draft.expected)',
              'putString("kind", if (kind == ChatQuickActionOptions.Kind.GROUP) "group" else "personal")',
              'onCancel = { if (current()) navigate(Page.CHAT_QUICK_ACTIONS) }']:
    assert token in body, token
helper = production[0].read_text()
for forbidden in ['SharedPreferences', 'HostSettingsStore', 'request(', 'startActivity', 'performItemClick', 'setPositiveButton']:
    assert forbidden not in helper, forbidden
print('PASS editor retains actual Draft/CAS and owner guards; presentation helper has no persistence/host action API')
print('BOUNDARY: synthetic Views/Canvas record interactions and paths only; no Android layout measurement, screenshot/device rendering, WeChat actions, or actual host persistence implied.')
