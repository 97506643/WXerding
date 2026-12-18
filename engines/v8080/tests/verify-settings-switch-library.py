#!/usr/bin/env python3
"""Explicit source-composition boundaries; use verify-time-ui.py for real SDK compile.
Not Android rendering, touch, screen size or widget interaction execution.
"""
from pathlib import Path
import re
r=Path(__file__).resolve().parents[1]
s=(r/'app/src/main/java/com/luckycry/blackearstud/ui/HostSettingsScreen.kt').read_text();checks=0

def check(ok,label):
 global checks
 assert ok,label
 checks+=1

def section(name):
 part=s.split('private fun '+name+'(',1)[1]
 return part.split('\n        private fun ',1)[0]

expected={
 'chatSwitches':(['阻止消息折叠','禁止拍一拍','修改聊天记录','语音自动转文本','自动查看原图','不发送输入状态','聊天快捷栏'],['消息防撤回','消息显示时间']),
 'contactsSwitches':(['显示好友/群聊 ID','打开详情','展示添加好友时间'],[]),
 'groupSwitches':(['历史发言记录','群员监控','邀请详情'],['群员头衔']),
 'momentsSwitches':(['去除朋友圈广告','朋友圈详细发布时间'],['发布时间颜色']),
 'beautySwitches':(['圆形头像','底栏液态玻璃','底栏局部折射'],['微信主题']),
 'otherSwitches':(['模拟相机扫码','屏蔽文章广告'],['自定义骰子猜拳','网页菜单排序'])}
for fn,(switches,nav) in expected.items():
 body=section(fn)
 actual=re.findall(r'featureSwitch\(card, "([^"]+)"',body)
 check(actual==switches,'exact user-selected switch rows '+fn)
 for title in nav:check('navigationRow("'+title+'"' in body,'preserved detailed entry '+title)
 check('background = rounded()' in body and 'content?.addView(card' in body,'single compact category card '+fn)
for page,fn in [('CHAT','chatSwitches'),('CONTACTS','contactsSwitches'),('GROUP','groupSwitches'),('MOMENTS','momentsSwitches'),('BEAUTY','beautySwitches'),('OTHER','otherSwitches')]:
 check('Page.'+page+' -> '+fn+'()' in s,'explicit category route '+page)
moments=section('momentsSwitches')
for route in ['MOMENTS_NOTIFY','MOMENTS_RETENTION','MOMENTS_FAKE']:check('Page.'+route in moments,'three moments detail routes retained '+route)
check('Page.MOMENTS_ADS' not in moments,'ads row no longer navigates just to enable')
body=section('featureSwitch')
check('orientation = LinearLayout.HORIZONTAL' in body and 'LinearLayout.LayoutParams(0, -2, 1f)' in body,'labels use remaining width, switch stays right')
check('orientation = LinearLayout.VERTICAL' in body and 'text(description, 14, secondary)' in body,'description directly below each title')
check('setConfirmedChecked(checked); isEnabled = editable' in body,'switch reads only confirmed editable state')
check(body.count('request("setBoolean"')==1 and 'putString("key", key); putBoolean("value", value)' in body,'one typed save per switch callback')
check('setOnClickListener' not in body,'title does not unexpectedly toggle or navigate')
check('navigate(Page.WEB_MENU)' in section('otherSwitches') and '复制链接置于最前 / 用京东打开置于最前' in section('otherSwitches'),'web menu category opens the separate JD/copy-first settings page')
page=section('wechatThemePage')
check('Spinner(activity, Spinner.MODE_DROPDOWN)' in page,'actual dropdown spinner not a mock label')
check('setSelection(0, false)' in page and 'if (position <= 0) return' in page,'placeholder and initial selection are inert')
check('manager.savedThemes()' in page and 'manager.activeId()' in page,'dropdown uses persisted library and confirmed active marker')
check('manager.select(selected.id)' in page and 'manager.apply(' not in page,'dropdown only selects preview, not automatic apply')
check('最多保存10个' in page and '自动移除最早导入的未使用主题' in page and '保留当前主题' in page,'FIFO replacement and active protection stated explicitly')
check('setPositiveButton("移除")' in page and 'manager.remove(selected.id)' in page and 'manager.activeId() == selected.id' in page,'removal explicitly confirmed and active protected')
check('不会删除你原来的 ZIP' in page and '取消预览也会保留' in page,'private-copy deletion and preview persistence disclosed')
check('themeSelectionFinished' in s and 'showThemePreview' in s and 'WechatThemePanel.preview(' in s,'one explicit preview/apply flow reused')
check('request("setBoolean", Bundle().apply { putString("key", WechatThemeOptions.KEY_ENABLED); putBoolean("value", true) })' in section('showThemePreview'),'only successful explicit apply enables theme')
check('weakActivity' in section('showThemePreview') and 'if (closed)' in section('themeSelectionFinished'),'async preview callback checks owner lifecycle')
print(f'PASS {checks} switch-row/library source-composition checks (not rendering/widget execution)')
