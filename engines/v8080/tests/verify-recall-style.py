#!/usr/bin/env python3
"""Real recall model/Draft JVM checks plus native UI SDK compile, not Android rendering.

Reuses only the literal Android substitute data from verify-local-settings.py; it
never executes that test as an import. No Gradle, device, grants or phone calls.
"""
from pathlib import Path
import argparse
import ast
import subprocess
import tempfile

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache', required=True, type=Path)
p.add_argument('--android-jar', type=Path)
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
base = root/'app/src/main/java/com/luckycry/blackearstud'
config, ui = base/'config', base/'ui'
form = (ui/'RecallStyleForm.kt').read_text()
picker = (ui/'TimeOptionsForm.kt').read_text()
checks = 0

def check(ok, label):
    global checks
    assert ok, label
    checks += 1

for forbidden in ('getSharedPreferences', 'ContentResolver', 'startActivity', 'ClipboardManager', 'XposedInterface'):
    check(forbidden not in form, 'recall form is draft-only: '+forbidden)
check('TimeOptionsForm.showColorPicker(' in form, 'one shared native color dialog')
check('internal fun showColorPicker(' in picker, 'shared picker is an accessible real method')
check('onSave(Bundle().also(it::writeTo))' in form, 'save delegates exactly model payload')
check('setNegativeButton("取消", null)' in picker, 'cancel has no confirmation callback')
check('owner.isAttachedToWindow' in picker and 'onConfirmed(argbHex(' in picker,
      'confirmation only from live owner, checked in shared picker')
check('owner.removeOnAttachStateChangeListener(detach)' in picker, 'shared picker detaches cleanup')
check('gravity = Gravity.CENTER' in form, 'both mode previews centered')
check('RecallStyleOptions().lightColor' in form and 'RecallStyleOptions().darkColor' in form,
      'reset is linked to real defaults')
check('textSize = options.textSize' in form and 'Color.parseColor(options.lightColor)' in form and
      'Color.parseColor(options.darkColor)' in form, 'previews use validated model')
print(f'PASS {checks} recall form/shared-picker source contracts (not rendering or touch)')

def jar(group, name, version):
    matches = list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
    assert len(matches) == 1, (name, matches)
    return str(matches[0])

compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
annotations = jar('org.jetbrains', 'annotations', '13.0')
reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
compile_cmd = ['java', '-cp', ':'.join([compiler, stdlib, coroutines, annotations, reflect]),
               'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
# Only extract class substitute source strings, not executable fixture logic.
tree = ast.parse((root/'tests/verify-local-settings.py').read_text())
stubs = ast.literal_eval(next(node.value for node in tree.body if isinstance(node, ast.Assign)
    and any(isinstance(target, ast.Name) and target.id == 'stubs' for target in node.targets)))

with tempfile.TemporaryDirectory(prefix='blackearstud-recall-style-') as temp:
    work = Path(temp)
    classes = work/'classes'
    classes.mkdir()
    java = []
    for name in ('android/os/Bundle.java', 'android/content/SharedPreferences.java', 'android/content/FakePreferences.java'):
        f = work/name
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(stubs[name])
        java.append(str(f))
    subprocess.run(['javac', '-d', str(classes)]+java, check=True)
    if a.android_jar:
        assert a.android_jar.is_file(), a.android_jar
        real = work/'real-sdk'
        real.mkdir()
        full = [ui/'TimeOptionsForm.kt', ui/'RecallStyleForm.kt', config/'FeatureOptions.kt', config/'RecallStyleOptions.kt']
        subprocess.run(compile_cmd+['-classpath', ':'.join([str(a.android_jar), stdlib, annotations]),
            '-d', str(real)]+list(map(str, full)), check=True)
        print('PASS actual RecallStyleForm + shared TimeOptionsForm + model compile against SDK (not Android execution)')
    test = work/'RecallStyleTest.kt'
    test.write_text('''package com.luckycry.blackearstud.ui
import android.os.Bundle
import android.content.FakePreferences
import com.luckycry.blackearstud.config.RecallStyleOptions as R
private var checks=0
private fun case(ok:Boolean){check(ok){"Recall style case $checks"};checks++}
private fun denied(block:()->Unit){try{block();error("Expected strict primitive error")}catch(_:IllegalArgumentException){checks++}}
fun main(){
 val initial=R()
 case(initial==R(10f,"#FF999999","#FFAAAAAA")&&initial.validated())
 case(R.allowedKeys==setOf("recall_notice_text_size","recall_notice_light_color","recall_notice_dark_color"))
 case(R.fromBundle(Bundle())==initial&&R.fromPreferences(null)==initial)
 val b=Bundle().also(initial::writeTo)
 case(b.keySet()==R.allowedKeys&&b.get(R.KEY_SIZE) is Float&&b.get(R.KEY_LIGHT) is String&&b.get(R.KEY_DARK) is String)
 case(initial.preferenceMap().keys==b.keySet()&&initial.preferenceMap().all{(k,v)->b.get(k)==v})
 for(size in listOf(8f,10f,14.5f,20f)){
  val value=R(size,"#123456","#80112233")
  case(value.validated())
  case(R.fromBundle(Bundle().also(value::writeTo))==value)
 }
 for(size in listOf(7.99f,20.01f,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY))case(!R(size).validated())
 for(color in listOf("#000000","#ffffff","#AABBCC","#00000000","#80abcDEF")){
  case(R(lightColor=color).validated());case(R(darkColor=color).validated())
 }
 for(color in listOf("","red","#FFF","#12345","#1234567","#123456789","#GG0000"," #123456","#123456 ","#123456,#abcdef")){
  case(!R(lightColor=color).validated());case(!R(darkColor=color).validated())
 }
 for(wrong in listOf<Any>(10,10L,10.0,true,"10"))denied{
  val bad=Bundle();when(wrong){is Int->bad.putInt(R.KEY_SIZE,wrong);is Long->bad.putLong(R.KEY_SIZE,wrong);is Double->bad.putDouble(R.KEY_SIZE,wrong);is Boolean->bad.putBoolean(R.KEY_SIZE,wrong);is String->bad.putString(R.KEY_SIZE,wrong)}
  R.fromBundle(bad)
 }
 for(key in listOf(R.KEY_LIGHT,R.KEY_DARK))for(wrong in listOf<Any>(10,10f,true))denied{
  val bad=Bundle();when(wrong){is Int->bad.putInt(key,wrong);is Float->bad.putFloat(key,wrong);is Boolean->bad.putBoolean(key,wrong)}
  R.fromBundle(bad)
 }
 denied{R.fromBundle(Bundle().apply{putString(R.KEY_LIGHT,null)})}
 val prefs=FakePreferences().apply{seed(R.KEY_SIZE,16f);seed(R.KEY_LIGHT,"#123456");seed(R.KEY_DARK,"#80112233")}
 case(R.fromPreferences(prefs)==R(16f,"#123456","#80112233"))
 for(invalid in listOf<Any>(30f,12,"bad",Float.NaN)){
  prefs.seed(R.KEY_SIZE,invalid);case(R.fromPreferences(prefs)==R())
 }
 prefs.seed(R.KEY_SIZE,10f);prefs.seed(R.KEY_DARK,"bad")
 case(R.fromPreferences(prefs)==R())
''')
    # Draft can be tested only when actual UI source can compile against SDK.
    draft = '''
 val d=RecallStyleForm.Draft(initial)
 case(d.options()==initial)
 for(size in listOf("8","10","14.5","20")){d.size=size;case(d.options()?.textSize==size.toFloat())}
 for(size in listOf("","bad","NaN","Infinity","7.9","20.1")){d.size=size;case(d.options()==null&&d.size==size)}
 d.size="12";d.light="#123456";d.dark="#80112233"
 val selected=d.options()!!;case(selected==R(12f,"#123456","#80112233")&&initial==R())
 val payload=Bundle().also(selected::writeTo)
 case(payload.keySet()==R.allowedKeys&&payload.keySet().size==3)
 case(!payload.containsKey("anti_recall_enabled")&&!payload.containsKey("time_size"))
 d.light="bad";case(d.options()==null&&d.light=="bad")
 d.light=initial.lightColor;d.dark="bad";case(d.options()==null)
 d.dark=initial.darkColor;d.size=initial.textSize.toString();case(d.options()==initial)
'''
    with test.open('a') as f:
        if a.android_jar:
            f.write(draft)
        f.write(' println("PASS $checks real RecallStyleOptions/Draft JVM assertions (Bundle/prefs substitutes; not Android rendering)")\n}\n')
    runtime = ':'.join([str(classes)]+([str(a.android_jar)] if a.android_jar else [])+[stdlib, annotations])
    sources = [config/'RecallStyleOptions.kt', test]
    if a.android_jar:
        sources += [ui/'RecallStyleForm.kt', ui/'TimeOptionsForm.kt', config/'FeatureOptions.kt']
    subprocess.run(compile_cmd+['-classpath', runtime, '-d', str(classes)]+list(map(str, sources)), check=True)
    subprocess.run(['java', '-cp', runtime, 'com.luckycry.blackearstud.ui.RecallStyleTestKt'], check=True)
    if not a.android_jar:
        print('SKIP Draft/UI SDK compilation: supply --android-jar')
print('BOUNDARY: no Dialog, color touch, real disk, Android layout, LSPosed, Gradle or phone operation')
