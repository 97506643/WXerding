#!/usr/bin/env python3
"""Compile actual custom switch against SDK; test pure geometry, not Android pixels/touch."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',required=True,type=Path)
p.add_argument('--android-jar',required=True,type=Path)
a=p.parse_args()
root=Path(__file__).resolve().parents[1]
ui=root/'app/src/main/java/com/luckycry/blackearstud/ui'
source=(ui/'CapsuleSwitch.kt').read_text();host=(ui/'HostSettingsScreen.kt').read_text()
checks=0
def check(ok,label):
 global checks
 assert ok,label
 checks+=1
for marker in ('Paint.ANTI_ALIAS_FLAG','canvas.drawRoundRect','canvas.drawCircle','0xff3480ff','Color.WHITE',
               '50f * scale','28f * scale','10f * scale','setConfirmedChecked','info.isCheckable = true',
               'info.isChecked = isChecked','override fun performClick()', 'if (!isEnabled) return false'):
 check(marker in source,'native switch contract '+marker)
click=source[source.index('override fun performClick()'):source.index('override fun drawableStateChanged')]
check('isChecked =' not in click,'request-only click cannot optimistically change checked state')
check('onToggle?.invoke(!isChecked)' in click,'requested state is inverse of confirmed state')
check('CapsuleSwitch(activity)' in host and 'setConfirmedChecked(checked)' in host,'all feature switches use one control')
check('Switch(activity)' not in host.replace('CapsuleSwitch(activity)',''),'no system switch fallback')
check('trackTintList' not in host and 'thumbTintList' not in host,'no device theme dependent switch tint')
check('LinearLayout.LayoutParams(dp(56), dp(48))' in host,'touch area is >=48dp while pill is 50x28')
check('card.setOnClickListener { if (editable) control.performClick() }' in host,'whole card targets same confirmed transaction')
print('PASS',checks,'switch integration/source checks (not rendering)')
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
compiler=jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
coroutines=jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
annotations=jar('org.jetbrains','annotations','13.0')
reflect=jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
with tempfile.TemporaryDirectory(prefix='blackearstud-capsule-') as d:
 work=Path(d);classes=work/'classes';classes.mkdir();test=work/'CapsuleTest.kt'
 test.write_text('''package com.luckycry.blackearstud.ui
import kotlin.math.abs
private var checks=0
private fun near(a:Float,b:Float){check(abs(a-b)<0.001f){"$a != $b"};checks++}
fun main(){
 for(d in listOf(.75f,1f,2f,3.2722f,4f)) {
  val off=CapsuleGeometry.shape(56*d,48*d,d,false,false)
  val on=CapsuleGeometry.shape(56*d,48*d,d,true,false)
  near(on.right-on.left,50*d);near(on.bottom-on.top,28*d)
  near(on.radius,14*d);near(on.thumbRadius,10*d)
  near(off.thumbX-off.left,14*d);near(on.thumbX-on.left,36*d)
  near(on.thumbY,(on.top+on.bottom)/2)
  val rtl=CapsuleGeometry.shape(56*d,48*d,d,true,true)
  near(rtl.thumbX,off.thumbX)
  for(w in listOf(0f,20*d,50*d)) for(h in listOf(0f,10*d,28*d)) {
   val s=CapsuleGeometry.shape(w,h,d,true,false)
   check(s.left>=-.001f&&s.top>=-.001f&&s.right<=w+.001f&&s.bottom<=h+.001f);checks++
   check(s.thumbRadius>=0f&&s.radius>=s.thumbRadius);checks++
  }
 }
 println("PASS $checks real CapsuleGeometry JVM assertions (not Android draw/touch)")
}''')
 runtime=':'.join([str(classes),str(a.android_jar),stdlib,annotations])
 subprocess.run(['java','-cp',':'.join([compiler,stdlib,coroutines,annotations,reflect]),
  'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21',
  '-classpath',runtime,'-d',str(classes),str(ui/'CapsuleSwitch.kt'),str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.ui.CapsuleTestKt'],check=True)
print('PASS actual CapsuleSwitch SDK compilation; no Android rendering or phone operation')
