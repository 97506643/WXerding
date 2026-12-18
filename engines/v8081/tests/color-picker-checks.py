#!/usr/bin/env python3
"""Compile real native color form; test pure coordinate/ARGB rules and source boundaries.
No Gradle, Android rendering, touch instrumentation, or installed application access.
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
form = root/'app/src/main/java/com/luckycry/blackearstud/ui/TimeOptionsForm.kt'
options = root/'app/src/main/java/com/luckycry/blackearstud/config/FeatureOptions.kt'
source = form.read_text()
checks = 0

def check(value, label):
    global checks
    assert value, label
    checks += 1

check('val colors = card("颜色 · 点击色块选色")' in source, 'tap-to-pick replaces HEX-first UI')
for title in ['浅色文字', '浅色背景', '深色文字', '深色背景']:
    check('colorField("'+title+'"' in source, 'shared picker for '+title)
check('swatch.setOnClickListener { openPicker() }' in source, 'swatch opens picker')
check('summary.setOnClickListener { openPicker() }' in source, 'row label is an additional large touch target')
check('LinearLayout.LayoutParams(dp(54), dp(48))' in source, 'swatch touch target at least48dp')
check('setOnClickListener { update(default) }' in source, 'reset retained')
check('private class SaturationValueView' in source and 'override fun onDraw(canvas: Canvas)' in source, 'native Canvas SV square')
check('Color.colorToHSV(initialColor, hsv)' in source and 'Color.HSVToColor(alpha, hsv)' in source, 'Android HSV conversion')
check('Color.WHITE,' in source and 'Color.TRANSPARENT, Color.BLACK' in source, 'saturation and value gradients')
check('val hue = SeekBar(activity)' in source and 'val opacity = SeekBar(activity)' in source, 'hue and alpha sliders')
check('max = 360' in source and 'max = 255' in source, 'slider ranges')
check('parent?.requestDisallowInterceptTouchEvent' in source, 'SV drag does not scroll parent')
check('MotionEvent.ACTION_CANCEL' in source and 'override fun performClick()' in source, 'gesture cancel/click handling')
check('setNegativeButton("取消", null)' in source, 'cancel has no draft mutation')
check('setPositiveButton("确认")' in source and 'onConfirmed(argbHex(Color.HSVToColor(alpha, hsv)))' in source, 'confirmation returns ARGB')
check(source.count('onConfirmed(') == 1, 'selection callback only invoked in positive handler')
check('owner.isAttachedToWindow' in source and 'activity.isDestroyed' in source, 'stale owner rejects callback')
check('onViewDetachedFromWindow(view: View) { picker.dismiss() }' in source, 'form removal dismisses picker')
check('owner.removeOnAttachStateChangeListener(detach)' in source, 'detach callback cleaned')
check('hex.removeTextChangedListener(watcher)' in source and 'square.changed = null' in source, 'picker listeners cleaned')
check('HEX（可选辅助' in source and 'refresh(syncHex = false)' in source, 'HEX optional and eight-digit typing preserved')
check('getSharedPreferences' not in source and 'startActivity' not in source, 'picker does not add storage or Activity transition')
print(f'PASS {checks} native color-picker source boundary checks (not rendering)')


def jar(group, name, version):
    paths = list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
    if len(paths) != 1:
        raise RuntimeError('Expected cached artifact '+name+' '+version)
    return str(paths[0])

compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
annotations = jar('org.jetbrains', 'annotations', '13.0')
coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
work = Path(tempfile.mkdtemp(prefix='blackearstud-color-picker-'))
classes = work/'classes'
classes.mkdir()
test = work/'ColorPickerMathTest.kt'
test.write_text('''package com.luckycry.blackearstud.ui
private var checks=0
private fun verify(value:Boolean){check(value){"Color picker case $checks"};checks++}
private fun position(x:Float,y:Float,w:Float,h:Float,s:Float,v:Float){
 val result=TimeOptionsForm.saturationValueAt(x,y,w,h)
 verify(kotlin.math.abs(result.first-s)<0.0001f)
 verify(kotlin.math.abs(result.second-v)<0.0001f)
}
fun main(){
 position(0f,0f,100f,100f,0f,1f)
 position(100f,0f,100f,100f,1f,1f)
 position(0f,100f,100f,100f,0f,0f)
 position(100f,100f,100f,100f,1f,0f)
 position(50f,50f,100f,100f,.5f,.5f)
 position(-20f,150f,100f,100f,0f,0f)
 position(300f,-1f,100f,100f,1f,1f)
 position(20f,20f,0f,0f,0f,1f)
 position(Float.NaN,Float.NaN,100f,100f,0f,1f)
 position(Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,100f,100f,0f,1f)
 position(1f,1f,Float.NaN,Float.POSITIVE_INFINITY,0f,1f)
 verify(TimeOptionsForm.argbHex(0)=="#00000000")
 verify(TimeOptionsForm.argbHex(-1)=="#FFFFFFFF")
 verify(TimeOptionsForm.argbHex(0x80123456.toInt())=="#80123456")
 verify(TimeOptionsForm.argbHex(0x00ABCDEF)=="#00ABCDEF")
 verify(TimeOptionsForm.argbHex(0xFF000000.toInt())=="#FF000000")
 println("PASS $checks real color-picker coordinate/ARGB JVM assertions (no Android color conversion/rendering)")
}
''')
runtime = ':'.join([str(classes),str(a.android_jar),stdlib,annotations])
subprocess.run(['java','-cp',':'.join([compiler,stdlib,reflect,annotations,coroutines]),
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21',
    '-classpath',runtime,'-d',str(classes),str(form),str(options),str(test)],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.ui.ColorPickerMathTestKt'],check=True)
print('Real TimeOptionsForm Kotlin compile OK; temporary classes:', classes)
