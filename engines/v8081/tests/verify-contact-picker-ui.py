#!/usr/bin/env python3
"""Compile actual picker/dialog/rules against SDK; pure selection checks, not Android rendering."""
from pathlib import Path
import argparse,subprocess,tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
base=root/'app/src/main/java/com/luckycry/blackearstud'
helper=base/'ui/MomentsContactSelectionDialog.kt';picker=base/'xposed/MomentsContactPicker.kt';rules=base/'core/MomentsFakeLikeRules.kt'
s=helper.read_text();q=picker.read_text();checks=0
def check(ok,label):
 global checks
 assert ok,label
 checks+=1
for marker in ('ListView(activity)','BaseAdapter()','convertView is LinearLayout','minimumHeight = dp(72)',
 'LinearLayout.LayoutParams(dp(48), dp(48))','label(16f, ink)','label(12f, secondary)',
 'Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)','includeFontPadding = false','TextUtils.TruncateAt.END',
 'hint = "搜索昵称或 ID"','已选 ${state.count}','清空已选','500','cornerRadius = dp(radius)',
 'dp(560)','metrics.heightPixels * .75f','SOFT_INPUT_ADJUST_RESIZE','SelectionMark','InitialAvatar'):
 check(marker in s,'UI source contract '+marker)
for forbidden in ('ScrollView(', 'setMultiChoiceItems(', 'R.layout', 'Typeface.BOLD', 'getSharedPreferences', 'java.net', 'HttpURLConnection'):
 check(forbidden not in s,'No expensive/implicit side effect '+forbidden)
check('holder.avatar.setImageDrawable(null); holder.boundId = ""' in s,'recycled avatar reset before loading')
check('holder.boundId == value.id' in s and 'bindAvatar(holder.avatar, value)' in s,'avatar binding is identity checked and only for displayed row')
check('avatar?.invoke(null, view, contact.id, .5f, false)' in q,'verified native avatar bool/radius contract')
check('Modifier.isStatic(modifiers)' in q,'strict static native avatar ABI')
check(q.count('sameAccount()')>=6,'account checked before/after load and before UI/confirm/avatar')
for marker in ('onActivityStopped','onActivityDestroyed','unregisterActivityLifecycleCallbacks','removeTextChangedListener',
 'list.adapter = null','adapter?.dispose()','avatars.clear()','isCurrent()','dialog.isShowing','accepted = true'):
 check(marker in s,'lifecycle/selection contract '+marker)
check('selected.size <= 500' in q,'picker callback bounds preserved')
check('val chosen = initial.filter' in s and 'fun selected(): Set<String> = LinkedHashSet(chosen)' in s,'selection preserves valid unavailable IDs without exposing mutable set')
check('SELECT username,conRemark,nickname,type,verifyFlag,encryptUsername FROM rcontact' in q and 'ORDER BY username LIMIT 5000' in q,'unchanged bounded contact lookup')
print('PASS',checks,'contact picker source/style/lifecycle contracts (not actual callbacks/rendering)',flush=True)
def jar(g,n,v):
 f=list((a.cache/g/n/v).glob('*/'+n+'-'+v+'.jar'));assert len(f)==1,(n,f);return str(f[0])
stdlib=jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20');annotations=jar('org.jetbrains','annotations','13.0')
compiler=['java','-cp',':'.join([jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20'),stdlib,annotations,jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2'),jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')]),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
with tempfile.TemporaryDirectory(prefix='blackearstud-picker-ui-') as d:
 work=Path(d);classes=work/'classes';classes.mkdir();test=work/'SelectionTest.kt'
 test.write_text('''package com.luckycry.blackearstud.ui
import com.luckycry.blackearstud.core.MomentsFakeLikeRules as R
private var checks=0
private fun ck(value:Boolean){check(value){"selection case $checks"};checks++}
fun main(){
 val people=listOf(R.Like("alice","Alice Example"),R.Like("bob","同名"),R.Like("charlie","同名",false),R.Like("alice","DUP"),R.Like("bad name","INVALID"))
 val state=ContactSelectionState(people,linkedSetOf("alice","not_in_candidates"))
 ck(state.count==2);ck(state.filtered("").size==3);ck(state.filtered("  ALICE ").map{it.id}==listOf("alice"))
 ck(state.filtered("同名").map{it.id}==listOf("bob","charlie"));ck(state.filtered("CHARLIE").single().id=="charlie")
 ck(state.filtered("no matching contact").isEmpty());ck(state.selected()==setOf("alice","not_in_candidates"))
 for(query in listOf("a","B","同名","charlie","unknown","","  ")){
  val before=state.selected();state.filtered(query);ck(state.selected()==before)
  ck("not_in_candidates" in state.selected())
 }
 ck(state.toggle("bob"));ck(state.contains("bob"));ck(state.toggle("bob"));ck(!state.contains("bob"))
 ck(!state.toggle("invalid id"));ck(!state.toggle("group@chatroom"));ck(!state.toggle("gh_service"))
 val leaked=state.selected() as MutableSet<String>;leaked.clear();ck(state.count==2)
 val many=(0 until 500).map{"user_$it"}.toSet();val full=ContactSelectionState(emptyList(),many)
 ck(full.count==500&&full.canConfirm);ck(!full.toggle("new_user"));ck(full.count==500)
 for(i in 0 until 50){ck(full.toggle("user_$i"));ck(full.count==499);ck(full.toggle("new_$i"));ck(full.count==500);ck(!full.toggle("over_limit_$i"))}
 val tooMany=ContactSelectionState(emptyList(),many+"extra")
 ck(tooMany.count==501&&!tooMany.canConfirm);ck(tooMany.toggle("extra"));ck(tooMany.canConfirm)
 ck(!tooMany.toggle("over"));tooMany.clear();ck(tooMany.count==0&&tooMany.canConfirm)
 val initial=linkedSetOf("alice");val owned=ContactSelectionState(people,initial);initial.clear();ck(owned.contains("alice"))
 val mutableCandidates=people.toMutableList();val snapshot=ContactSelectionState(mutableCandidates,emptySet());mutableCandidates.clear();ck(snapshot.filtered("").size==3)
 val bounded=ContactSelectionState((0 until 5100).map{R.Like("contact_$it","Contact $it")},emptySet());ck(bounded.filtered("").size==5000)
 state.clear();ck(state.count==0);ck(state.filtered("").size==3)
 println("PASS $checks real ContactSelectionState JVM assertions (not Android rendering/touch/lifecycle)")
}''')
 runtime=':'.join([str(classes),str(a.android_jar),stdlib,annotations])
 subprocess.run(compiler+['-classpath',runtime,'-d',str(classes),str(rules),str(helper),str(picker),str(test)],check=True)
 subprocess.run(['java','-cp',runtime,'com.luckycry.blackearstud.ui.SelectionTestKt'],check=True)
print('PASS actual picker + selection Dialog + rules compile against SDK; no phone/Gradle or real contacts used')
