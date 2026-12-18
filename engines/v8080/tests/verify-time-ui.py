#!/usr/bin/env python3
"""Compile real UI/FeatureOptions; run pure Draft tests. Not Android/device tests."""
from pathlib import Path
import argparse, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path,required=True)
a=p.parse_args()
root=Path(__file__).resolve().parents[1]
ui=root/'app/src/main/java/com/luckycry/blackearstud/ui'
config=root/'app/src/main/java/com/luckycry/blackearstud/config'
text=(ui/'HostSettingsScreen.kt').read_text()
form=(ui/'TimeOptionsForm.kt').read_text()
checks=0
def check(ok,label):
 global checks
 assert ok,label
 checks+=1
check('store.call(method, null, extras)' in text,'same-process settings operations')
check('withContext(Dispatchers.IO)' in text,'local commits off main')
check('connectBridge' not in text and 'BOOTSTRAP_TIMEOUT' not in text,'no connection dependency')
check('scope.cancel()' in text and 'if (closed) return' in text,'lifecycle cancellation')
for page in ('ANTI_RECALL','MESSAGE_TIME','FAKE_CAMERA','TIME_OPTIONS'):
 check('Page.'+page+' ->' in text,'route '+page)
for key in ('KEY_ANTI_RECALL','KEY_MESSAGE_TIME','KEY_FAKE_CAMERA_SCAN'):
 check('FeatureOptions.'+key in text,'typed feature key '+key)
check('FeatureOptions.fromBundle(bundle)' in text,'new bool keys decoded from snapshot')
check('timeDraft ?: TimeOptionsForm.Draft(state.features)' in text,'draft preserved across reads')
check('getSharedPreferences' not in text+form,'no new host preferences')
check('request("setTimeOptions", options)' in text,'style-only operation')
check('options.writeTimeOptionsTo(it)' in form and 'options.writeTo(' not in form,'no bools in style save')
check('SimpleDateFormat(draft.pattern' in form,'format preview')
check('"重置"' in form and '"保存设置"' in form,'reset and save')
for member in ('lightColor','darkColor','lightBackground','darkBackground','left','top','right','bottom'):
 check('draft.'+member in form,'form field '+member)
print('PASS',checks,'UI source boundary checks')

def jar(group,name,version):
 matches=list((a.cache/group/name/version).glob('*/'+name+'-'+version+'.jar'))
 assert len(matches)==1,(name,matches)
 return str(matches[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=jar('org.jetbrains','annotations','13.0')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
work=Path(tempfile.mkdtemp(prefix='blackearstud-time-ui-'));classes=work/'classes';classes.mkdir()
model=root/'app/src/main/java/com/luckycry/blackearstud/core/GameEmojiRules.java'
subprocess.run(['javac','-d',str(classes),str(model)],check=True)
test=work/'TimeDraftTest.kt'
test.write_text('''package com.luckycry.blackearstud.ui
import com.luckycry.blackearstud.config.FeatureOptions
private var checks=0
private fun test(ok:Boolean){check(ok){"draft case $checks"};checks++}
fun main(){
 val initial=FeatureOptions(antiRecall=true,messageTime=true,fakeCameraScan=true,profileId=true)
 val d=TimeOptionsForm.Draft(initial)
 test(d.options()?.timePattern=="yyyy年MM月dd日HH:mm:ss")
 test(d.options()?.timeSize==10f)
 test(d.options()?.messageTime==false)
 for(size in listOf("8","10.5","16")){d.size=size;test(d.options()!=null)}
 for(size in listOf("7","17","NaN","Infinity","bad","")){d.size=size;test(d.options()==null)}
 d.size="10";d.pattern="yyyy-MM-dd HH:mm:ss";test(d.options()!=null)
 d.pattern="'";test(d.options()==null);d.pattern=initial.timePattern
 for(position in listOf("below_message","above_avatar")){d.position=position;test(d.options()!=null)}
 d.position="invalid";test(d.options()==null);d.position="below_message"
 for(color in listOf("#AABBCC","#00AABBCC","#ffaabbcc")){d.lightColor=color;test(d.options()!=null)}
 for(color in listOf("red","#FFF","bad")){d.lightColor=color;test(d.options()==null)}
 d.lightColor=initial.timeLightColor
 // Margins no longer have an arbitrary +/- dp validation range.
 for(v in listOf("-1000","1000",Int.MIN_VALUE.toString(),Int.MAX_VALUE.toString())){
   d.left=v;d.top=v;d.right=v;d.bottom=v
   test(d.options()?.let{it.marginLeft==v.toInt()&&it.marginTop==v.toInt()&&it.marginRight==v.toInt()&&it.marginBottom==v.toInt()}==true)
  }
  for(v in listOf("2147483648","-2147483649","1.5","","--1")){d.left=v;test(d.options()==null)}
 d.left="1.5";test(d.options()==null);d.left="";test(d.options()==null)
 d.left="0";test(d.options()?.validated()==true)
 println("PASS $checks real TimeOptionsForm.Draft JVM assertions (no Android rendering)")
}
''')
# Keep this focused test on the actual form + value model. HostSettingsScreen composition
# and all production UI dependencies are compiled by the full Android Gradle build.
runtime=':'.join([str(classes),str(a.android_jar),stdlib,coroutines,annotations])
files=[ui/'TimeOptionsForm.kt',config/'FeatureOptions.kt',test]
subprocess.run(['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21',
 '-classpath',runtime,'-d',str(classes)]+[str(f) for f in files],check=True)
subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.ui.TimeDraftTestKt'],check=True)
print('Real UI Kotlin compile OK; temporary classes:',work)
