#!/usr/bin/env python3
"""Local-store/UI architecture boundaries only; not Android rendering or device tests."""
from pathlib import Path
import xml.etree.ElementTree as ET
import re
import tempfile
root=Path(__file__).resolve().parents[1]
base=root/'app/src/main/java/com/luckycry/blackearstud'
ui=(base/'ui/HostSettingsScreen.kt').read_text()
home=(base/'ui/SettingsHome.kt').read_text()
store=(base/'config/HostSettingsStore.kt').read_text()
main=(base/'xposed/BlackEarStudModule.kt').read_text()
icons=(base/'ui/SettingsIcons.kt').read_text()
manifest=ET.parse(root/'app/src/main/AndroidManifest.xml').getroot()
checks=0
def check(value,label):
 global checks
 assert value,label
 checks+=1

def section(source, start, end):
 first=source.find(start)
 if first < 0: return ""
 last=source.find(end, first+len(start))
 return "" if last < 0 else source[first:last]

def web_menu_reachability_errors(source):
 other=section(source, 'private fun otherSwitches()', 'private fun momentsTimeColors()')
 web=re.search(r'(?ms)^\s*Page\.WEB_MENU\s*->\s*\{(.*?)(?=^\s*Page\.[A-Z_]+\s*->)', source)
 home=section(source, 'private fun renderHome(', 'private fun paymentEntries()')
 errors=[]
 route=re.search(r'navigationRow\s*\(\s*"网页菜单排序"\s*,(?:(?!\)\s*\{).)*\)\s*\{\s*navigate\s*\(\s*Page\.WEB_MENU\s*\)\s*\}', other, re.S)
 old_switch=re.search(r'featureSwitch\s*\(\s*card\s*,\s*"网页菜单排序"\s*,', other)
 if not route or old_switch: errors.append('Other page must navigate through a clickable WebMenu row, not a JD toggle')
 if not web or not re.search(r'toggle\s*\(\s*"用京东打开置于最前"\s*,\s*state\.webMenuJdFirst\s*,\s*WebMenuOptions\.KEY_JD_FIRST\s*\)', web.group(1)):
  errors.append('Web menu page must contain the JD-first toggle')
 if not web or not re.search(r'toggle\s*\(\s*"复制链接置于最前"\s*,\s*state\.webMenuCopyFirst\s*,\s*WebMenuOptions\.KEY_COPY_FIRST\s*\)', web.group(1)):
  errors.append('Web menu page must contain the copy-link-first toggle')
 if not re.search(r'"复制链接置于最前"\s+to\s+Page\.WEB_MENU', home):
  errors.append('Home search aliases must route copy-link-first to WebMenu')
 version=re.search(r'^\s*versionName\s*=\s*"([^"]+)"', (root/'app/build.gradle.kts').read_text(), re.M)
 if not version or re.findall(r'黑耳钉 ([0-9]+\.[0-9]+\.[0-9]+-rc[0-9]+-8081) · libxposed',home)!=[version.group(1)]:
  errors.append('Home version display must identify exactly the configured build version')
 return errors

reachability_errors=web_menu_reachability_errors(ui)
check(not reachability_errors,'Web menu settings are reachable from Other and copy-first is searchable: '+repr(reachability_errors))
# Mutation guard: restoring the old inline JD switch must fail this scoped contract.
route_pattern=re.compile(r'navigationRow\s*\(\s*"网页菜单排序"\s*,(?:(?!\)\s*\{).)*\)\s*\{\s*navigate\s*\(\s*Page\.WEB_MENU\s*\)\s*\}', re.S)
mutated,mutations=route_pattern.subn('featureSwitch(card, "网页菜单排序", state.webMenuJdFirst, WebMenuOptions.KEY_JD_FIRST, "旧式直接开关")',ui,count=1)
check(mutations==1,'temporary legacy-switch mutation fixture created')
with tempfile.TemporaryDirectory(prefix='web-menu-reachability-mutation-') as temporary:
 fixture=Path(temporary)/'HostSettingsScreen.kt'
 fixture.write_text(mutated)
 mutation_errors=web_menu_reachability_errors(fixture.read_text())
 check(any('Other page must navigate' in error for error in mutation_errors),
       'reachability guard rejects a temporary mutation restoring the misleading legacy switch')
check('@JvmStatic fun show(activity: Activity)' in ui,'injected settings entry retained')
for forbidden in ('ContentResolver','BridgeConnection','sendBroadcast','startActivity','ResultReceiver','BOOTSTRAP_TIMEOUT','connectBridge','snapshotRetry','scheduleSnapshotRecovery'):
 check(forbidden not in ui,'no IPC/recovery dependency: '+forbidden)
check('HostSettingsScreen.configure(store)' in main and 'preferences = store.preferences' in main,'one repository for hooks and settings')
check('withContext(Dispatchers.IO)' in ui and 'store.call(method, null, extras)' in ui,'writes run off-main against local repository')
check('"BlackEarStud-settings-init"' in main and 'Thread({' in main,'initial disk load/import off main')
check('scope.cancel()' in ui and 'unregisterActivityLifecycleCallbacks' in ui,'screen lifecycle cleanup')
check('WeakReference(this)' in ui and 'if (closed) return' in ui,'late completions cannot revive screen')
check('setConfirmedChecked(checked)' in ui,'switch reflects confirmed state, not failed write')
check('state.ready && !state.saving && !busy' in ui,'local health gates editing')
check('ConfirmedPreferences' in store and 'confirmed = next.toMap()' in store,'read facade separates failed Android commit cache')
check('if (ok) {' in store and 'dirty.addAll(touched)' in store,'failed raw writes are tracked for repair')
check('getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)' in store,'host-private settings, no external permission')
check('sanitize(legacy.all)' in store and 'seed.filterKeys {' in store and 'it !in occupied' in store and 'ChatQuickActionOptions.KEY_PERSONAL' in store and 'ChatQuickActionOptions.KEY_GROUP' in store and 'WebMenuOptions.KEY_COPY_FIRST' in store,'optional read-only seed never overwrites local presence or imports RC23 order keys')
check('legacy.edit' not in store and 'legacy?.edit' not in store,'old remote configuration never written or deleted')
check('LOCAL_SEED_' in ui and 'migrationNotice' in ui,'optional seed error separated from local availability')
check('val store = settings' in ui,'UI cannot create a second per-screen repository')
for name in ('getSnapshot','setBoolean','setDiceResult','setRpsResult','setGameMode','setSequences','setTimeOptions','setMemberTitleOptions','setMomentsNotifyOptions','setMomentsRetentionOptions','setMomentsFakeOptions','resetMomentsFakeOptions','setModuleTheme'):
 check(re.search(r'"'+name+r'"(?:,\s*"[^"]+")*\s*->', store), 'local operation allowlist '+name)
check('extras.keySet() == expected' in store,'strict exact settings payload')
check('Unsupported settings operation' in store,'unknown operations rejected')
for page in ('CONTACTS','PROFILE_ID','CHAT','OTHER','BEAUTY','GROUP','ANTI_RECALL','MESSAGE_TIME','TIME_OPTIONS','ROUND_AVATAR','GROUP_HISTORY','GROUP_MONITOR','DISABLE_PAT','INVITE_DETAILS','MEMBER_TITLE','MOMENTS','MOMENTS_NOTIFY','MOMENTS_RETENTION','MOMENTS_FAKE','MOMENTS_ADS','LOCAL_MESSAGE_EDIT','OPEN_DETAILS','ARTICLE_ADS','AUTO_VOICE_TEXT','AUTO_ORIGINAL_IMAGE','NO_TYPING_STATUS'):
 check('Page.'+page+' ->' in ui,'real page route '+page)
check('FeatureOptions.KEY_GROUP_MONITOR' in ui and 'GroupMonitorRuntime(this, host, preferences)' in main, 'monitor switch controls registered runtime')
check('PlusMenuEntry(this,' in main and 'HostSettingsScreen::show' in main, 'plus shortcut and settings share one screen')
check('FeatureOptions.KEY_ARTICLE_ADS' in ui and 'ArticleAdsRuntime(this, host, preferences)' in main, 'article ads switch controls registered runtime')
check('FeatureOptions.KEY_LOCAL_MESSAGE_EDIT' in ui and 'FeatureOptions.KEY_LOCAL_MESSAGE_TIME' in ui and
      'LocalMessageEditRuntime(this, host, preferences, localTimes' in main and
      'ChatRowRuntime(this, host, preferences, access, localTimes' in main,
      'independent local text/time switches share the local override store and row renderer')
chat_section=ui.split('private fun chatSwitches()',1)[1].split('private fun chatQuickActionEditor',1)[0]
check('featureSwitch(card, "修改聊天记录"' in chat_section and
      'featureSwitch(card, "修改消息时间"' in chat_section,
      'chat category shows separate local text/time switches')
check('Page.FRIEND_ADDED_TIME ->' in ui and 'FeatureOptions.KEY_FRIEND_ADDED_TIME' in ui and
      'FriendAddedTimeRuntime(this, host, preferences)' in main,'friend-time shares confirmed switch and runtime install')
check('PROFILE_ID, OPEN_DETAILS, FRIEND_ADDED_TIME -> CONTACTS' in ui and
      '"展示添加好友时间" to Page.FRIEND_ADDED_TIME' in ui,'friend-time category return and search route functional')
check('onSave = { payload ->' in ui and 'filterNot { it in keys }' in ui,'Moments form saves only its section, not stale unrelated draft values')
moments_page=ui.split('private fun momentsPage(',1)[1].split('private fun antiRecall()',1)[0]
preform=moments_page.split('val draft =',1)[0]
check('note(' not in preform and 'button(' not in preform,
      'notify/retention have no explanatory notes, counters or diagnostic actions before form')
check('momentsNotifySummary()' not in moments_page and '刷新提醒运行状态' not in moments_page,
      'notification technical block removed without touching the notification runtime')
for diagnostic in ('momentsRetentionSummary()', '刷新诊断计数', '刷新缓存保护', '512条', 'forceUpdateFlag', '删除状态待确认'):
 check(diagnostic not in moments_page,'retention technical UI removed: '+diagnostic)
check('toggle(page.title, enabled, key)' in moments_page and 'MomentsForm.build(' in moments_page,
      'retention still shows its master switch and functional configuration form')
check('MomentsForm.Section.RETENTION -> "setMomentsRetentionOptions" to MomentsOptions.retentionKeys' in moments_page and
      'request(operation, scoped)' in moments_page,'retention save still uses its exact confirmed-store section')
form=(base/'ui/MomentsForm.kt').read_text()
retention_form=form.split('Section.RETENTION -> {',1)[1].split('Section.FAKE_LIKE -> {',1)[0]
for control in ('显示朋友圈提示','朋友圈提示文案','朋友圈评论防撤回','显示评论提示','评论提示文案'):
 check(control in retention_form,'retention configuration retained: '+control)
check('显示自定义文案' in retention_form and '删除状态待确认' not in retention_form,
      'retention form uses compact custom-text hints instead of fixed technical labels')
retention_runtime=(base/'xposed/MomentsRetentionRuntime.kt').read_text()
check('private fun postNoticeLabel(): String = notice("moments_retain_post_text")' in retention_runtime,
      'post display uses custom text only, without appended fixed label')
check('mark(text.removePrefix(MomentsRetentionNoticeState.LABEL + " "), notice("moments_retain_comment_text"))' in retention_runtime,
      'new retained comments replace old module prefix with custom text only')
check('private fun installCompactCommentDisplay' in retention_runtime and
      'chain.args.toTypedArray().also { it[1] = replacement }' in retention_runtime,
      'old stored module prefixes migrate only through a cloned display-node argument')
check('setRecallStyle' in ui and 'RecallStyleForm.build' in ui, 'recall style controls persist through the confirmed local store')
check('FeatureOptions.KEY_PROFILE_ID' in ui and 'ProfileIdRuntime(this, preferences)' in main,'ID switch controls registered runtime')
check('SettingsHome.build' in ui and 'onQuery = { homeQuery = it }' in ui,'search updates locally, no whole page rewrite per keypress')
check('features.filter' in home and 'onEntry(entry.id)' in home,'real filtered route, not placeholder categories')
check('setDecorFitsSystemWindows(true)' in ui and 'fitsSystemWindows = false' in ui,'single window inset owner')
check('setTypeface(typeface, 1)' not in ui+home,'no extra faux-bold home or feature title')
for token in ('GRID','PLAY','PUZZLE','SETTINGS','SEARCH','CHEVRON','BACK'):
 check(token in icons,'native icon '+token)
for glyph in ('▦','▶','✚','⚙','⌕','›'):
 check(glyph not in ui+home,'not a font-symbol icon '+glyph)
check('Canvas' in icons and 'Path' in icons,'real scalable vector paths')
app=manifest.find('application')
for tag in ('provider','receiver','activity','service'):
 check(not app.findall(tag),'no module-app settings component '+tag)
check(not manifest.findall('uses-permission') and not manifest.findall('permission'),'no new Android/bridge permissions')
check('io.github.libxposed:service' not in (root/'app/build.gradle.kts').read_text(),'no packaged app-side service SDK')
theme=(base/'config/ModuleTheme.kt').read_text()
check('navigate(Page.MODULE_COLORS)' in ui and 'request("setModuleColors"' in ui and 'request("setModuleTheme"' not in ui,
      'manual color form replaces old palette-choice UI using confirmed save')
check('Color.parseColor(state.colors.accent)' in ui and 'accentOverride = accent, selectedOverride = selectedSurface' in ui,
      'theme derives from confirmed snapshot and reaches home navigation')
check('private val accent get()' in ui and 'onColor = switchTrack' in ui,
      'feature controls derive their accent from confirmed theme')
check('moduleTrackColor ?: onColor' in (base/'ui/CapsuleSwitch.kt').read_text() and 'CapsuleSwitch.moduleTrackColor = switchTrack' in ui,
      'capsule drawing consumes chosen accent without changing click semantics')
for field in ('lightAccent','darkAccent','lightSelected','darkSelected'):
 check(field in theme,'four colour themes supply day/night palette '+field)
check('mapOf(ModuleTheme.KEY to theme)' in store and 'ModuleTheme.isValid(theme)' in store,
      'store validates and updates only module theme key')
check('putString(ModuleTheme.KEY' in store and 'values[ModuleTheme.KEY] as? String' in store,
      'theme snapshot and reload sanitize exact primitive type')
check('method == "setModuleColors"' in ui and 'toast("模块颜色已更新")' in ui,'confirmed custom color save updates module without restart prompt')
check('Page.WECHAT_THEME -> wechatThemePage()' in ui and 'ROUND_AVATAR, WECHAT_THEME -> BEAUTY' in ui,
      'importable WeChat theme lives only under Beauty with correct back route')
check('SettingsHome.Entry("美化", "4 项功能", "BEAUTY")' in ui and '"微信主题" to Page.WECHAT_THEME' in ui,
      'theme is counted and searchable, distinct from module palette')
check('WechatThemeOptions.KEY_ENABLED' in store and 'putBoolean(WechatThemeOptions.KEY_ENABLED' in store,
      'theme master uses same confirmed store and defaults off')
check('WechatThemePanel.preview' in ui and 'manager.pick(activity)' in ui and '恢复微信原样' in ui,
      'user initiates chooser then preview/apply, with an explicit disable action')
check('WechatThemeBackgroundRuntime' in main and 'WechatThemeChatRuntime' in main and 'manager.install(host.classLoader)' in main,
      'both exact visual runtimes and user result bridge are installed')
check('部分原生行和点击底色可能遮挡背景' in ui,'partial visual coverage is disclosed before applying')
check('button("主题适配诊断", true)' in ui and 'backgrounds::diagnostics' in main,
      'diagnostics is an explicit theme-page action backed by registered runtime structure')
check('主题结构诊断（无聊天文字）' in ui and 'setTextIsSelectable(true)' in ui,
      'diagnostic structure is visible/selectable, not silently exported')
check('Page.WEB_MENU ->' in ui and 'FAKE_CAMERA, GAMES, ARTICLE_ADS, WEB_MENU -> OTHER' in ui,
      'web ordering has an independent Other route and back target')
check('"网页菜单排序" to Page.WEB_MENU' in ui and 'SettingsHome.Entry("其他", "4 项功能", "OTHER")' in ui,
      'web ordering counted and searchable')
check('val webMenuJdFirst: Boolean = false' in ui and 'val webMenuCopyFirst: Boolean = false' in ui and 'bundle.getBoolean(WebMenuOptions.KEY_JD_FIRST, false)' in ui and 'bundle.getBoolean(WebMenuOptions.KEY_COPY_FIRST, false)' in ui,
      'web menu settings decode both confirmed flag defaults false')
check('toggle("用京东打开置于最前", state.webMenuJdFirst, WebMenuOptions.KEY_JD_FIRST)' in ui and
      'toggle("复制链接置于最前", state.webMenuCopyFirst, WebMenuOptions.KEY_COPY_FIRST)' in ui and
      'putBoolean(WebMenuOptions.KEY_JD_FIRST' in store and 'putBoolean(WebMenuOptions.KEY_COPY_FIRST' in store,
      'JD and copy-link toggles use separate confirmed flags')
check('完全结束微信全部进程再重开' in ui and '不提供应用网格的全部自定义排序' in ui,
      'startup consistency and current ordering boundary disclosed')
check('(processName != WECHAT_PACKAGE && processName != "$WECHAT_PACKAGE:tools")' in main,
      'only main and exact manifest-pinned tools process accepted')
tools_branch=main.split('if (processName == "$WECHAT_PACKAGE:tools") {',1)[1].split('// The only disk read/optional import',1)[0]
check('Thread({' in tools_branch and 'WebMenuOptions::jdFirst' in tools_branch and 'WebMenuOptions::copyFirst' in tools_branch,
      'tools reads both independent startup flags off main')
check('HostSettingsStore(host' not in tools_branch and 'installFeatures(' not in tools_branch and 'installWebMenu(host, jdFirst, copyFirst)' in tools_branch and 'return' in tools_branch,
      'tools never constructs or migrates settings and installs only independently enabled menu runtimes')
check('installWebMenu(host, WebMenuOptions.jdFirst(store.preferences), WebMenuOptions.copyFirst(store.preferences))' in main,
      'main uses both successful-commit confirmed startup snapshots')
print(f'PASS {checks} local-settings and native UI source boundary checks (not rendering/device tests)')
