#!/usr/bin/env python3
"""Structural checks for the local friend/group picker. Not a View rendering test."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/luckycry/blackearstud/ui/PaymentTargetPicker.kt').read_text();n=0
def check(v,msg):
 global n
 assert v,msg;n+=1
check('Theme_Material_NoActionBar' in s and 'Theme_Material_Light_NoActionBar' in s,'nonfloating themed root')
check('选择好友或群聊' in s and '确定' in s and '取消选择' in s,'compact title/cancel/confirm header')
check('MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT' in s and 'SOFT_INPUT_ADJUST_RESIZE' in s,'full screen and keyboard resize')
check('listOf("全部","好友","群聊","标签")' in s,'all directory filters retained')
check('选择好友标签' in s and 'selectedLabelId' in s,'local contact-label filter retained')
check('selected.map{it to (labels[it]?:it)}' in s and 'target.id' in s,'tags expand to and persist actual target IDs, not labels')
check('footer.addView(text(' not in s,'no usage/explanatory copy is placed below the picker list')
check('已选 ${selected.size} 项' in s,'selected count shown')
check('全选当前' in s and '取消当前' in s and '清空已选' in s,'bulk operations retained')
check('selected.remove(target.id)' in s and 'selected.add(target.id)' in s,'individual toggles retained')
check('runCatching { directory.loadTargets() }' in s,'uses original local directory reader')
check('directory.currentAccount() != account' in s and '!sameAccount()' in s,'stale account results/clicks fail closed')
check('未显示截断名单' in s,'incomplete directory never shown as complete')
check('finalCallbackCalled=false' in s and 'done(result)' in s,'confirm callback guarded to one invocation')
check('search.removeTextChangedListener(watcher)' in s and 'list.adapter=null' in s,'dismiss detaches row/search data')
check('Theme_Material_NoActionBar' in s and 'shape(surface' in s and '○' in s and '✓' in s and 'CheckBox' not in s,'rows use a custom selection affordance, no native checkbox styling')
print(f'PASS {n} target picker UI source-contract checks; not Android rendering/layout/device testing')
