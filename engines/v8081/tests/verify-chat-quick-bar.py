#!/usr/bin/env python3
"""Auxiliary RC21 scope contracts only; actual runtime/dispatch behavior has separate JVM suites."""
from pathlib import Path
import re
r=Path(__file__).resolve().parents[1];b=r/'app/src/main/java/com/luckycry/blackearstud'
rt=(b/'xposed/ChatQuickBarRuntime.kt').read_text();actions=(b/'xposed/ChatQuickActions80.kt').read_text()
quick_options=(b/'config/ChatQuickActionOptions.kt').read_text();confirmation=(b/'ui/ChatQuickConfirmation.kt').read_text()
options=(b/'config/WechatThemeOptions.kt').read_text();store=(b/'config/HostSettingsStore.kt').read_text()
ui=(b/'ui/HostSettingsScreen.kt').read_text();module=(b/'xposed/BlackEarStudModule.kt').read_text();count=0
def ok(v,msg):
 global count
 assert v,msg;count+=1
ok('KEY_CHAT_QUICK_BAR = "chat_quick_bar_enabled"' in options,'independent boolean key')
ok('KEY_CHAT_QUICK_BAR' in store and 'preferences.getBoolean(WechatThemeOptions.KEY_CHAT_QUICK_BAR, false)' in store,'confirmed store reads explicit default off')
ok('val chatQuickBar: Boolean = false' in ui and 'bundle.getBoolean(WechatThemeOptions.KEY_CHAT_QUICK_BAR, false)' in ui,'UI default and state snapshot')
ok('featureSwitch(card, "聊天快捷栏"' in ui and 'SettingsHome.Entry("聊天", "9 项功能", "CHAT")' in ui,'chat settings entry/count')
ok('ChatQuickBarRuntime(this, host, store.preferences)' in module and 'chatQuickBarRuntime = runtime' in module,'isolated main-process runtime entry')
for n in ['ChatFooter','ChattingScrollLayout','ChattingUILayout']:
 ok(f'loader.loadClass("com.tencent.mm.pluginsdk.ui.chat.{n}")' in rt,'pinned '+n)
for literal in ['FOOTER_ID=0x7f0a4cbb','CHAT_LAYOUT_ID=0x7f0a10ba','CHAT_ROOT_ID=0x7f0a0f8c']:
 ok(literal in rt,'pinned ordinary composer id')
ok('value.javaClass===rootType&&value.id==CHAT_ROOT_ID' in rt and 'repeat(8)' in rt,'bounded exact ordinary root check excludes mass-send root')
ok('"onAttachedToWindow","onDetachedFromWindow","setUserName"' in rt and 'chain.proceed()' in rt,'verified native lifecycle observed once')
ok('parent.addView(bar,parent.indexOfChild(footer),LinearLayout.LayoutParams' in rt,'owned row is an adjacent sibling, not overlay')
ok('if(bar!=null&&parent!=null&&bar.parent===parent)parent.removeView(bar)' in rt,'release removes only own sibling')
ok('prefs.unregisterOnSharedPreferenceChangeListener(settings)' in rt and 'handles.asReversed()' in rt,'partial installation rollback')
ok('identity(footer)==b.identity' in rt and 'b.generation==generation' in rt,'account/session/generation checked before user actions')
ok('removeOnPreDrawListener' in rt and 'restoreComposerCorners(footer)' in rt and 'input.outlineProvider=rounded' in rt and 'input.clipToOutline=true' in rt,'owned row observer plus exact edit-field rounded-outline cleanup/restoration')
ok('WeakHashMap<View,Binding>' in rt and 'WeakReference(footer)' in rt,'weak ownership')
ok('ChatQuickConfirmation.create(' not in rt and 'awaitFocusThenDispatch(' not in rt and 'dispatch(current,binding,action)' in rt and '可能立即呼叫' not in rt,'quick actions bypass only the duplicate module confirmation and directly dispatch the native action once')
ok('!activity.hasWindowFocus()' in rt and 'binding.busy' in rt and 'lastClick' in rt,'single click still requires live focused chat, per-session busy lock and duplicate throttle')
ok('ChatQuickConfirmation' not in rt and 'onConfirm()' in confirmation,'legacy confirmation widget is not routed into quick action clicks')
ok('groupOnly = true' in quick_options and 'personalOnly = true' in quick_options,'native group MultiTalk3 and hidden legacy personal4 stay kind-specific')
ok('KEY_PERSONAL' in rt and 'KEY_GROUP' in rt and 'readOrder(kind)' in rt and 'ChatQuickActionOptions.read(kind,raw)' in rt,'per-kind runtime configuration goes through actual pure options catalog')
ok('readOrder(kind(b.identity))==b.actionIds' in rt and 'actionIds.isEmpty()' in rt,'click freshness checks captured order and empty selection has no bar')
ok('generation++' in rt and 'key==ChatQuickActionOptions.KEY_PERSONAL' in rt and 'key==ChatQuickActionOptions.KEY_GROUP' in rt,'both action preference keys queue binding refresh')
ok('selectableIds = setOf(0, 1, 2, 3, 4, 6, 12, 16, 20, 22)' in quick_options,'only ten reviewed native semantic IDs selectable')
ok('listOf(0, 1, 2, 20)' in quick_options and quick_options.count('listOf(0, 1, 2, 20)')>=2,'four defaults use combined native2 for both chat kinds')
ok('fun visible(kind: Kind, semantic: Int)' in quick_options and 'semantic != 4' in quick_options and 'kind == Kind.GROUP && semantic == 2' not in quick_options,'personal legacy4 hidden; group combined2 visible')
ok('kind == Kind.PERSONAL && id == 4' in quick_options and 'kind == Kind.GROUP && id == 2' not in quick_options and '}.distinct()' in quick_options,'only personal legacy4 migrates at first position')
ok('Action(2, "语音视频"' in quick_options and 'Action(3, "语音通话"' in quick_options,'personal chooser and group MultiTalk have distinct labels')
ok('ChatQuickActionChip.slotWidth(' in rt and 'override fun onSizeChanged' in rt and 'params.width=width' in rt,'four-slot widths adapt to viewport changes')
chip=(b/'ui/ChatQuickActionChip.kt').read_text()
ok('setSingleLine(true)' in chip and 'override fun onMeasure' in chip and 'override fun onSizeChanged' not in chip,'actual single-line mode and fit are established before TextView layout')
ok(chip.index('if (next != textScaleX) textScaleX = next')<chip.index('super.onMeasure(') and 'TextPaint(paint).apply { textScaleX = 1f }' in chip,'unscaled font measurement feeds first super.onMeasure without accumulated compression')
ok('isBaselineAligned=false;gravity=Gravity.CENTER_VERTICAL' in rt and '2L * dp(8)' in chip,'owned row aligns capsule boxes and four slots match actual separately rounded padding')
ok('Risk.LOCATION' in quick_options and 'Risk.SHARE' in quick_options and 'Risk.CALL' in quick_options,'risk metadata remains distinct from native routing; no additional module confirmation')
ok('"位置"' in quick_options and '"收藏"' in quick_options and '"个人名片"' in quick_options and '"音乐"' in quick_options,'all added actions have native semantic titles in actual pure catalog')
ok('"dispatch_unknown"' in rt and '调用结果未知' in rt,'native error is not reported as success and not automatically retried')
ok('adapter.getView(target.position,null,target.page.grid)' in actions and 'listener.onItemClick(' in actions,'original native getView and complete branch dispatcher')
ok('.performItemClick(' not in actions and '.performClick()' not in actions and '.measure(' in actions,'closed menu direct path, bounded native cold preparation only')
for semantic,key,label in [(0,'album','0x7f100436'),(1,'camera','0x7f100432'),(2,'voip_video','0x7f100448'),(3,'voip_voice','0x7f10044a'),(4,'voip_voice','0x7f10044a'),(6,'location','0x7f100430'),(12,'favorite','0x7f100428'),(16,'contact_card','0x7f100423'),(20,'file','0x7f100429'),(22,'music','0x7f100435')]:
 ok(f'Action({semantic},' in quick_options and f'"{key}"' in quick_options and label in quick_options,'catalog semantic/key/native-resource '+str(semantic))
ok('ChatQuickActionOptions.action(resolved)' in actions and 'definition.holderKey' in actions and 'definition.labelResources' in actions,'bridge validates the resolved existing native holder and resource labels')
ok('nativeMergedCallMenu()' in actions and 'EnableVoiceVoipFromPlugin' in actions and 'resolveSemantic(panel,semantic,finalKind)' in actions,'merged voice chooser is native-config guarded and revalidated')
ok('ChatQuickActionChip.create(owner,semantic,action.title,night)' in rt and 'minimumHeight=dp(owner,48)' in rt,'chat quickbar uses icon capsule helper with adaptive owned height')
ok('index.toLong()*capacity+position' in actions and 'mapper,"a"' in actions and 'getItemId' in actions,'native layout position and semantic are distinct')
ok('Target(page,position' in actions and 'sameTarget(target,fresh)' in actions and 'holder' in actions,'double-check current native page/holder instead of fake row')
ok('isAccessible=true' in actions and 'ownerReady(footer,panel)' in actions and 'sp5.d' in actions,'package-private host access and exact current-chat context')
ok('intField(panel,"D")==0' in actions and 'flipper.measure(' in actions,'cold model prepare uses original measure callback and refuses unsupported mode')
ok('PaymentMediaReply80' not in rt+actions and 'VoipEvent' not in rt+actions and 'startActivity' not in rt+actions,'no sender/direct-call bypass')
ok('setLastText' not in rt+actions and 'getEditingLength' not in rt+actions and 'E4' not in rt+actions,'no input text capture/modification')
print(f'PASS {count} chat quick-bar source scope contracts; no Android UI/send/call verification implied')
