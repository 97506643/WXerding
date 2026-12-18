#!/usr/bin/env python3
"""Actual chip/vector SDK37 compile and measurement-order probes, not Android rendering.
The probe models wrapping policy and first measurement timing, not a font engine.
"""
import argparse
import ast
import subprocess
import tempfile
from pathlib import Path

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', required=True, type=Path)
p.add_argument('--android-jar', required=True, type=Path)
p.add_argument('--chip-source', type=Path, help='Baseline/mutant source for a discriminating check')
a = p.parse_args()
r = Path(__file__).resolve().parents[1]
base = r / 'app/src/main/java/com/luckycry/blackearstud/ui'
actual = [a.chip_source or base / 'ChatQuickActionChip.kt', base / 'ChatQuickActionIcons.kt']
module = ast.parse((r / 'tests/verify-chat-quick-editor-ui.py').read_text())
stubs = next(ast.literal_eval(n.value) for n in module.body if isinstance(n, ast.Assign)
             and any(isinstance(t, ast.Name) and t.id == 'stubs' for t in n.targets))
stubs['Graphics.kt'] += '''
class ColorFilter
object PixelFormat{const val TRANSLUCENT=-3}
class Rect(var left:Int=0,var top:Int=0,var right:Int=0,var bottom:Int=0){fun width()=right-left;fun height()=bottom-top}
'''
assert 'fun create(family:String,style:Int)' in stubs['Graphics.kt']
stubs['Drawable.kt'] = stubs['Drawable.kt'].replace('open class Drawable', '''open class Drawable {
 val bounds=android.graphics.Rect()
 open fun draw(canvas:android.graphics.Canvas){}
 open fun setAlpha(alpha:Int){}
 open fun setColorFilter(filter:android.graphics.ColorFilter?){}
 open fun getOpacity()=0
 fun setBounds(l:Int,t:Int,r:Int,b:Int){bounds.left=l;bounds.top=t;bounds.right=r;bounds.bottom=b}
}''')
stubs['View.kt'] = stubs['View.kt'].replace('open fun onDraw(canvas:android.graphics.Canvas){}', '''open fun onDraw(canvas:android.graphics.Canvas){}
 fun draw(canvas:android.graphics.Canvas)=onDraw(canvas)
 fun layout(l:Int,t:Int,r:Int,b:Int){width=r-l;height=b-t}
 class MeasureSpec{companion object{
  const val EXACTLY=1073741824;const val AT_MOST=Int.MIN_VALUE;const val UNSPECIFIED=0
  fun getSize(s:Int)=s and 0x3fffffff;fun getMode(s:Int)=s and (3 shl 30)
  fun makeMeasureSpec(n:Int,m:Int)=n or m
 }}''')
stubs['Widget.kt'] += '''
// A lifecycle/layout-policy probe, not Android TextView or a real font engine.
class ChipPaint(val button:Button){
 val textScaleX get()=button.textScaleX
 val unscaledGlyphWidth get()=button.textSize*button.context.resources.displayMetrics.scaledDensity*button.fontWidthFactor
 fun measureText(title:String):Float=title.length*unscaledGlyphWidth*textScaleX
}
open class Button(c:android.content.Context):TextView(c){
 val paint=ChipPaint(this);var textScaleX=1f;var fontWidthFactor=1f
 var singleLinePolicy=false;var horizontalScrolling=false
 fun setSingleLine(value:Boolean){singleLinePolicy=value;horizontalScrolling=value;maxLines=if(value)1 else Int.MAX_VALUE}
 val compoundPaddingLeft get()=padding[0]+(relative[0]?.bounds?.width()?:0)+compoundDrawablePadding
 val compoundPaddingRight get()=padding[2]
 var measuredWidth=0;var measuredHeight=0;var scaleAtMeasure=0f;var widthAtMeasure=0f;var layoutLines=0;var measures=0
 open fun onMeasure(ws:Int,hs:Int){
  measures++;scaleAtMeasure=textScaleX;widthAtMeasure=paint.measureText(text.toString())
  val wanted=kotlin.math.ceil(widthAtMeasure).toInt()+compoundPaddingLeft+compoundPaddingRight
  measuredWidth=when(MeasureSpec.getMode(ws)){MeasureSpec.EXACTLY->MeasureSpec.getSize(ws);MeasureSpec.AT_MOST->minOf(wanted,MeasureSpec.getSize(ws));else->wanted}
  val capacity=(measuredWidth-compoundPaddingLeft-compoundPaddingRight).coerceAtLeast(1)
  layoutLines=if(horizontalScrolling)1 else kotlin.math.ceil(widthAtMeasure/capacity).toInt().coerceAtLeast(1)
  measuredHeight=maxOf(minimumHeight,kotlin.math.ceil(textSize*context.resources.displayMetrics.scaledDensity).toInt()+padding[1]+padding[3])
 }
 open fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int){}
 fun resize(w:Int,h:Int){val ow=width;val oh=height;width=w;height=h;onSizeChanged(w,h,ow,oh)}
 fun measureAndLayout(w:Int){onMeasure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));resize(measuredWidth,measuredHeight)}
 var isAllCaps=false;var minWidth=0;var minHeight=0;var compoundDrawablePadding=0
 var backgroundTintList:Any?=Any();var backgroundTintMode:Any?=Any();var stateListAnimator:Any?=Any();var elevation=3f
 var relative=arrayOfNulls<android.graphics.drawable.Drawable>(4)
 fun setCompoundDrawablesRelative(a:android.graphics.drawable.Drawable?,b:android.graphics.drawable.Drawable?,c:android.graphics.drawable.Drawable?,d:android.graphics.drawable.Drawable?){relative=arrayOf(a,b,c,d)}
}
'''
stubs['Text.kt'] = '''package android.text
class TextPaint(source:android.widget.ChipPaint){
 private val glyphWidth=source.unscaledGlyphWidth;var textScaleX=source.textScaleX
 fun measureText(title:String)=title.length*glyphWidth*textScaleX
}
'''

test = r'''package com.luckycry.blackearstud.ui
import android.app.Activity
import android.graphics.Canvas
import android.graphics.drawable.*
import android.view.View.MeasureSpec
private var count=0
private fun ok(v:Boolean,m:String){check(v){m};count++}
fun main(){
 val labels=mapOf(0 to "相册",1 to "拍摄",2 to "语音视频",3 to "语音通话",6 to "位置",12 to "收藏",16 to "个人名片",20 to "文件",22 to "音乐")
 for(night in listOf(false,true))for((semantic,title)in labels){
  val chip=ChatQuickActionChip.create(Activity(),semantic,title,night)
  ok(chip.text.toString()==title&&chip.contentDescription?.toString()==title,"semantic label/accessibility preserved")
  ok(chip.relative[0]!=null&&chip.relative.drop(1).all{it==null}&&chip.compoundDrawablePadding==3,"bounded leading picture separated from text")
  ok(chip.typeface?.family=="sans-serif-medium"&&!chip.isAllCaps&&chip.textSize==12f,"explicit readable sans family")
  ok(chip.minimumHeight==44&&chip.minimumWidth==0&&chip.padding[1]==6&&chip.padding[0]==3,"content-height capsule has accessible minimum")
  ok(chip.backgroundTintList==null&&chip.backgroundTintMode==null&&chip.stateListAnimator==null&&chip.elevation==0f,"native bevel/tint suppressed locally only")
  val background=chip.background as RippleDrawable
  ok((background.content as GradientDrawable).fill==if(night)0xFF30343B.toInt() else 0xFFE9EBEE.toInt(),"day/night capsule surface")
  val c=Canvas();chip.relative[0]!!.draw(c)
  ok(c.primitives>0&&c.saves==c.restores,"actual semantic vector is drawn with balanced canvas state")
  ok(chip.maxLines==1&&chip.ellipsize==null&&chip.includeFontPadding,"single-line policy has no explicit ellipsis")
  ok(chip.relative[0]!!.bounds.width()==16&&chip.relative[0]!!.bounds.height()==16,"leading icon compact 16dp")
  ok(chip.click==null,"visual helper never dispatches an action itself")
  var click=0;chip.setOnClickListener{click++};chip.performClick();ok(click==1,"caller retains exactly-one click ownership")
 }
 for(density in listOf(.75f,.85f,1f,1.1f,1.15f,1.5f,2f,2.75f,3f,4f))for(vdp in listOf(320,360,393,480)){
  fun dp(n:Int):Int=(n*density+.5f).toInt()
  val viewport=dp(vdp);val width=ChatQuickActionChip.slotWidth(viewport,density)
  val used=4L*width+2L*dp(8)+3L*dp(4)
  ok(width>0&&used<=viewport&&viewport-used in 0L..3L,"four actual slots fit ${vdp}dp at scale $density")
  ok(width==(viewport-2*dp(8)-3*dp(4))/4,"slot width matches exact four-item budget")
 }
 for(d in listOf(0f,-1f,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY))ok(ChatQuickActionChip.slotWidth(393,d)==ChatQuickActionChip.slotWidth(393,1f),"invalid density fallback")
 for(v in listOf(Int.MIN_VALUE,-1,0,1,Int.MAX_VALUE))for(d in listOf(1f,4f,Float.MAX_VALUE))ok(ChatQuickActionChip.slotWidth(v,d)>=1,"extreme slot inputs remain positive")
 for(available in listOf(24f,40f,55f,72f))for(measured in listOf(16f,48f,76f,200f)){
  val scale=ChatQuickActionChip.labelScale(available,measured)
  ok(scale>0f&&scale<=1f&&measured*scale<=available+.001f,"owned single label fits measured text capacity")
 }
 val fitted=ChatQuickActionChip.create(Activity(),2,"语音视频",false)
 fitted.measureAndLayout(66)
 ok(fitted.scaleAtMeasure<1f&&fitted.widthAtMeasure<=66-fitted.compoundPaddingLeft-fitted.compoundPaddingRight,"first TextView measure already sees a fitted complete label; no late onSizeChanged repair")
 ok(fitted.singleLinePolicy&&fitted.horizontalScrolling&&fitted.layoutLines==1,"real single-line policy forbids a hidden second line, not merely maxLines clipping")
 fitted.measureAndLayout(110);ok(fitted.scaleAtMeasure==1f,"wider viewport restores original font width before layout")
 val recovered=fitted.textScaleX
 fitted.measureAndLayout(110);ok(fitted.textScaleX==recovered,"repeated measurement does not compound compression")
 fitted.context.resources.displayMetrics.scaledDensity=2f
 fitted.measureAndLayout(110);ok(fitted.scaleAtMeasure<1f&&fitted.widthAtMeasure<=110-fitted.compoundPaddingLeft-fitted.compoundPaddingRight,"font-scale change refits at identical dimensions without onSizeChanged")
 fitted.context.resources.displayMetrics.scaledDensity=1f
 fitted.measureAndLayout(110);ok(fitted.scaleAtMeasure==1f,"restoring font metrics resets scale at identical dimensions")
 for(density in listOf(.75f,.85f,1f,1.1f,1.15f,1.5f,2f,2.75f,3f,4f))for(fontScale in listOf(1f,1.3f,1.6f,2f))for(fontWidth in listOf(1f,1.137f,1.4f))for(vdp in listOf(280,320,360,393,480)){
  val owner=Activity();owner.resources.displayMetrics.density=density;owner.resources.displayMetrics.scaledDensity=density*fontScale
  val width=ChatQuickActionChip.slotWidth((vdp*density+.5f).toInt(),density)
  val chips=labels.map{(semantic,title)->ChatQuickActionChip.create(owner,semantic,title,false).apply{fontWidthFactor=fontWidth;measureAndLayout(width)}}
  for(chip in chips){
   val capacity=width-chip.compoundPaddingLeft-chip.compoundPaddingRight
   ok(chip.measures==1&&chip.layoutLines==1&&chip.widthAtMeasure<=capacity-.49f,"complete first-pass label with rounding reserve at ${vdp}dp/$density/$fontScale/$fontWidth")
   ok(chip.text.toString()==chip.contentDescription?.toString()&&chip.textScaleX>0f&&chip.textScaleX<=1f,"full semantic title/accessibility unchanged by fitting")
  }
  ok(chips.map{it.measuredHeight}.distinct().size==1,"same font metrics yield equal one-line capsule heights regardless of title length")
 }
 val bounded=ChatQuickActionChip.create(Activity(),2,"语音视频",false)
 bounded.onMeasure(MeasureSpec.makeMeasureSpec(66,MeasureSpec.AT_MOST),0)
 ok(bounded.scaleAtMeasure<1f&&bounded.layoutLines==1,"bounded wrap-content measurement respects maximum width")
 bounded.onMeasure(MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED),0)
 ok(bounded.scaleAtMeasure==1f&&bounded.layoutLines==1,"unbounded width restores natural text width")
 println("PASS $count actual chat-capsule/vector measurement-policy substitute assertions; not Android font/layout/render or host actions")
}'''

def jar(g, n, v):
    paths = list((a.cache / g / n / v).glob('*/' + n + '-' + v + '.jar'))
    assert len(paths) == 1, (n, paths)
    return str(paths[0])

stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
ann = jar('org.jetbrains', 'annotations', '13.0')
compiler = ['java', '-cp', ':'.join([
    jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib, ann,
    jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
    jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')]),
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
with tempfile.TemporaryDirectory(prefix='blackear-chip-ui-') as tmp:
    w = Path(tmp)
    sdk = w / 'sdk'
    sdk.mkdir()
    subprocess.run(compiler + ['-classpath', ':'.join([str(a.android_jar), stdlib, ann]),
                   '-d', str(sdk)] + list(map(str, actual)), check=True)
    cls = w / 'classes'
    cls.mkdir()
    sources = []
    for name, content in {**stubs, 'ChipTest.kt': test}.items():
        file = w / name
        file.write_text(content)
        sources.append(str(file))
    subprocess.run(compiler + ['-nowarn', '-classpath', ':'.join([stdlib, ann]),
                   '-d', str(cls)] + list(map(str, actual)) + sources, check=True)
    subprocess.run(['java', '-cp', ':'.join([str(cls), stdlib, ann]),
                    'com.luckycry.blackearstud.ui.ChipTestKt'], check=True)
print('PASS actual capsule + vector sources compile against Android37 SDK')
