#!/usr/bin/env python3
"""Structural checks for the native payment settings layout and save invariants.
Not an Android view/rendering, screenshot, host-store, account or business test.
"""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=root/'app/src/main/java/com/luckycry/blackearstud/ui/PaymentSettingsPanel.kt'
source=ui.read_text();checks=0
def check(value,label):
 global checks
 assert value,label
 checks+=1
check('Dialog(activity, if (dark) android.R.style.Theme_Material_NoActionBar' in source,'uses non-floating no-actionbar window theme')
check('requestWindowFeature(Window.FEATURE_NO_TITLE)' in source,'custom in-panel toolbar replaces legacy title chrome')
check('setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)' in source,'full-screen settings surface')
check('setDecorFitsSystemWindows(true)' in source and 'SOFT_INPUT_ADJUST_RESIZE' in source,'system bars and keyboard handled by window shell')
check('root.addView(toolbar)' in source and 'root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))' in source,'fixed top bar and single weighted scroll area')
check('root.addView(feedback)' in source and 'root.addView(button("返回")' not in source,'compact fixed status footer, no legacy gray return button')
check('private var selectedPage: String? = null' in source and 'private fun navigate(page: String?)' in source,'separate category section navigation')
check('if (busy || !live()) return' in source and 'if (busy) return' in source,'navigation is blocked during save and on stale page')
check('action(settings, if(name == "核心功能")' in source and 'navigate(name)' in source,'home shows concise categories and opens dedicated group pages')
check('action(extra, "运行统计"' in source and 'page == "运行统计"' in source,'statistics has its own concise page and empty state')
check('page == "使用说明"' not in source and 'setOnClickListener { navigate("使用说明") }' not in source,'payment settings have no help page/navigation copy')
check('text("说明"' not in source and '适配状态：Hook 已安装' not in source and 'state = status?.invoke' not in source,'no top-right help or top adapter status remains')
check('"留言" -> "红包详情留言与候选"' in source and '"留言" -> "祝福内容与随机候选"' not in source,'wish/thank-you category is renamed 留言')
check('"启用留言规则"' in source and '"留言内容"' in source and '"留言列表"' in source,'wish settings labels are renamed without removing fields')
check('text("说明"' not in source and '说明\", 14f, accent)' not in source,'no upper-right help affordance remains')
check('适配状态：Hook 已安装' not in source and 'state = status?.invoke' not in source,'top status line is removed')
check('"留言" -> "红包详情留言与候选"' in source and '!(red && name == "留言")' not in source,'wish configuration is renamed 留言 and its category remains visible')
check('maxLines = 2; ellipsize = TextUtils.TruncateAt.END' in source,'long row summaries are bounded')
check('minimumHeight = dp(if(summary.isBlank()) 56 else 68)' in source,'compact bounded row height')
check('private fun touchBackground(color: Int) = RippleDrawable(' in source and 'isFocusable = true' in source,'consistent feedback and keyboard/accessibility affordance')
check('setConfirmedChecked(current as Boolean)' in source and 'onToggle = { checked -> commitReplyOptions(mapOf(field.key to checked))' in source,'switch reflects confirmed save; simple reply normalization precedes original commit')
check('expectedSettings=com.luckycry.blackearstud.payment.PaymentSettingsSnapshot.fingerprint(feature,prefs.all)' in source,'successful commit refreshes settings snapshot')
check('draftEpoch++' in source and 'formEpoch!=draftEpoch' in source,'nested drafts invalidated only by confirmed write')
check('save(feature, clean,expectedSettings)' in source,'existing compare-and-set save API preserved')
check('dialog.setOnCancelListener' not in source or '取消编辑不会保存' in source,'no draft-publish side effect on leaving the page')
check('groupCard(content,"当前全局回复")' not in source and '将回复文字应用到群聊和私聊' not in source,'red reply page has no redundant diagnostics or separate apply action')
check('if(page == "回复设置" && transfer)' in source and 'if(page == "回复设置" && (red || transfer))' not in source,'global multi-step list is not shown on simple red reply page; transfer is preserved')
check('(!red || it.key != "hb_reply_templates")' in source,'legacy red reply candidates are not a second editable source')
check('RedPacketRuleConfig.simpleTextReplyUpdates(prefs.all,updates)' in source and '.setPositiveButton("保存") { _, _ -> commit(patch,finished) }' in source,'simple reply changes normalize both routes then explicitly confirm via original CAS commit')
check('commitReplyOptions(selectionUpdates(field.key, selected))' in source and 'commitReplyOptions(updates) { success ->' in source,'switch, choice and text/numeric save entry points all normalize simple reply')
print(f'PASS {checks} payment-settings UI structure/save-contract checks (not Android rendering or device comparison)')
