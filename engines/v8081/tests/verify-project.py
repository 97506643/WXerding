#!/usr/bin/env python3
"""Source/metadata checks only; not a substitute for an Android build."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
checks = 0

def check(value, label):
    global checks
    if not value:
        raise AssertionError(label)
    checks += 1

for path in root.glob('app/src/main/**/*.xml'):
    ET.parse(path)
    checks += 1

metadata = root / 'app/src/main/resources/META-INF/xposed'
props = dict(line.split('=', 1) for line in (metadata/'module.prop').read_text().splitlines() if '=' in line)
check(props.get('minApiVersion') == '102', 'minimum API102')
check(props.get('targetApiVersion') == '102', 'target API102')
check(props.get('staticScope') == 'true', 'static scope')
check(props.get('autoHotReload') == 'false', 'no unsupported hot-reload promise')
check((metadata/'scope.list').read_text().strip() == 'com.tencent.mm', 'WeChat only')
entry = (metadata/'java_init.list').read_text().strip()
check((root/'app/src/main/java'/Path(*entry.split('.'))).with_suffix('.kt').is_file(), 'entry exists')

build = (root/'app/build.gradle.kts').read_text()
check('compileOnly("io.github.libxposed:api:102.0.0")' in build, 'API is compileOnly')
check('io.github.libxposed:service' not in build, 'no module-app service dependency')
check('applicationId = "com.luckycry.blackearstud"' in build, 'independent package')
check('versionCode = 60' in build and 'versionName = "0.6.13-rc30-8081"' in build, 'candidate host-entry version')
check('RC30_PRODUCTION_INPUTS.json' in (root/'tests/verify-payment-final-rc30.py').read_text() and 'RC30' in (root/'FEATURES_0613_RC30.md').read_text(), 'RC30 runner and limitations included')
check('ChatQuickConfirmation' not in (root/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatQuickBarRuntime.kt').read_text(), 'quick actions contain no module confirmation path')
check(all(name in (root/'tests/verify-payment-final-rc30.py').read_text() for name in ('verify-chat-quick-editor-ui.py','verify-chat-quick-chip-ui.py','verify-host-navigation-scroll.py','verify-group-monitor.py','verify-time-ui.py','verify-chat-composer-dex.py','verify-host81-parent-bindings.py','verify-host81-nonpayment.py','verify-host81-payment.py','verify-host81-target-apk.py')), 'RC30 native routing, composer and retained feature regressions included')
check((root/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatQuickBarRuntime.kt').is_file() and (root/'app/src/main/java/com/luckycry/blackearstud/xposed/ChatQuickActions80.kt').is_file() and (root/'app/src/main/java/com/luckycry/blackearstud/config/ChatQuickActionOptions.kt').is_file(), 'catalog, configurable chat runtime and native dispatcher included')
check((root/'app/src/main/java/com/luckycry/blackearstud/xposed/WebMenuLowerRuntime.kt').is_file() and 'KEY_COPY_FIRST' in (root/'app/src/main/java/com/luckycry/blackearstud/config/WebMenuOptions.kt').read_text(), 'lower WebView copy-link promotion runtime included')
liquid=(root/'app/src/main/java/com/luckycry/blackearstud/xposed/WechatLiquidBottomBarRuntime.kt').read_text()
check('底栏液态玻璃' in (root/'app/src/main/java/com/luckycry/blackearstud/ui/HostSettingsScreen.kt').read_text() and 'verify-liquid-bottom-bar.py' in (root/'tests/verify-payment-final-rc17.py').read_text(), 'RC17 glass beauty option and regression runner are included')
check((root/'gradle/wrapper/gradle-wrapper.jar').is_file(), 'wrapper exists')
check((root/'app/src/main/java/com/luckycry/blackearstud/ui/SettingsActivity.kt').is_file() is False,
      'standalone Activity removed')
manifest = ET.parse(root/'app/src/main/AndroidManifest.xml').getroot()
android = '{http://schemas.android.com/apk/res/android}'
check(not manifest.findall('uses-permission'), 'no additional Android permissions')
app = manifest.find('application')
check(app.get(android+'allowBackup') == 'false', 'backup disabled')
activities = app.findall('activity')
check(not activities, 'no Activity handshake or standalone launcher')
check(not app.findall('receiver'), 'no connection broadcast receiver')
check(not app.findall('provider'), 'no exported settings IPC provider')
check(not app.findall('service'), 'no module-app settings service')
check(not manifest.findall('permission'), 'no bridge signature permission')
sources = list(root.glob('app/src/main/java/**/*.kt')) + list(root.glob('app/src/main/java/**/*.java'))
entry_java = (root/'tools/wechat-entry/src/com/luckycry/blackearstud/host/BlackEarStudEntry.java').read_text()
check('extends lf4.f' in entry_java and 'return "黑耳钉"' in entry_java, 'host row uses verified jump-item class')
check('onOpen' in entry_java and 'void p8(Context context' in entry_java, 'host row click bridge')
build = (root/'app/build.gradle.kts').read_text()
check('tasks.register<JavaCompile>("compileWechatEntry")' in build and 'tasks.register<JavaExec>("dexWechatEntry")' in build,
      'isolated host row DEX built')
settings = next(p.read_text() for p in sources if p.name == 'BlackEarStudSettings.kt')
check('DEFAULT_UNFOLD_LONG_TEXT = false' in settings, 'unfold default off')
check('DEFAULT_GAME_EMOJI_ENABLED = false' in settings, 'games default off')
local = next(p.read_text() for p in sources if p.name == 'HostSettingsStore.kt')
check('synchronized(lock)' in local, 'serial confirmed local transactions')
check('ConfirmedPreferences' in local and 'editor.commit()' in local, 'runtime sees only confirmed commits')
runtime = next(p.read_text() for p in sources if p.name == 'GameEmojiRuntime.kt')
check('chain.proceed(args)' in runtime, 'replacement args passed to API102')
check('sequenceState.useNext' in runtime, 'sequence connected')
check('Type.ORIGIN' in runtime, 'manual replay no recursion')
check('dialogOwner.get() === activity' in runtime, 'explicit dialog owner tracking')
check('activityGeneration != generation' in runtime, 'stale pending choice cancelled')
host = (root/'app/src/main/java/com/luckycry/blackearstud/xposed/WechatSettingsEntry.kt').read_text()
check('InMemoryDexClassLoader(ByteBuffer.wrap(bytes), loader)' in host, 'host classloader-backed setting row')
check('HashMap<Any?, Any?>(original).apply' in host, 'non-destructive host collection copy')
check('sortingAnchor.get() !== chain.thisObject' in host and 'items.none { entry.isInstance(it) }' in host,
      'only splice location while sorting a list containing our row')
check('add(nativeAnchor)' in host and 'sortingAnchor.remove()' in host,
      'sample predecessor before our row and clear thread-local sort context')
text = '\n'.join(p.read_text() for p in sources)
check('de.robv.android.xposed' not in text, 'no legacy API')
check('h.Hchat.' not in text, 'no Hchat runtime dependency')
entry_source = (root/'app/src/main/java'/Path(*entry.split('.'))).with_suffix('.kt').read_text()
check('code != 3240L' in entry_source and 'info.versionName != "8.0.81"' in entry_source, 'strict host version gate')
check('Process.is64Bit()' in entry_source, '64-bit gate')
check('TextFoldRules.shouldRestore' in entry_source, 'tested text rule connected')
ui=(root/'app/src/main/java/com/luckycry/blackearstud/ui/HostSettingsScreen.kt').read_text()
for route in ('Page.BEAUTY ->', 'Page.GROUP ->', 'Page.ROUND_AVATAR ->', 'Page.GROUP_HISTORY ->', 'Page.CONTACTS ->', 'Page.PROFILE_ID ->', 'Page.GROUP_MONITOR ->', 'Page.DISABLE_PAT ->', 'Page.INVITE_DETAILS ->', 'Page.MEMBER_TITLE ->', 'Page.MOMENTS ->', 'Page.MOMENTS_NOTIFY ->', 'Page.MOMENTS_RETENTION ->', 'Page.MOMENTS_FAKE ->', 'Page.MOMENTS_ADS ->', 'Page.LOCAL_MESSAGE_EDIT ->', 'Page.OPEN_DETAILS ->', 'Page.ARTICLE_ADS ->', 'Page.AUTO_VOICE_TEXT ->', 'Page.AUTO_ORIGINAL_IMAGE ->', 'Page.NO_TYPING_STATUS ->'):
    check(route in ui, 'new category/feature route '+route)
check('Page.FRIEND_ADDED_TIME ->' in ui and 'FeatureOptions.KEY_FRIEND_ADDED_TIME' in ui,
      'independent friend-time route and switch connected')
check('FriendAddedTimeRuntime(this, host, preferences)' in entry_source and 'friendAddedTimeRuntime = runtime' in entry_source,
      'friend-time runtime installed using shared confirmed settings')
check('SettingsHome.Entry("联系人", "3 项功能", "CONTACTS")' in ui and '精确到秒；没有有效记录时显示未知' in ui,
      'contact count and second-resolution native timestamp feature visible')
check('每条消息都显示时间' in ui and 'FeatureOptions.KEY_TIME_EVERY_MESSAGE' in ui, 'every-message switch connected')
home=(root/'app/src/main/java/com/luckycry/blackearstud/ui/SettingsHome.kt').read_text()
check('addTextChangedListener' in home and 'features.filter' in home, 'homepage search is functional')
check('homeNavigation' in ui and 'homeTab = index' in ui, 'homepage navigation is interactive')
moments_page = ui.split('private fun momentsPage(', 1)[1].split('private fun antiRecall()', 1)[0]
preform = moments_page.split('val draft =', 1)[0]
check('note(' not in preform and 'button(' not in preform,
      'notification and retention pages have no additional explanatory/diagnostic content')
check('momentsRetentionSummary()' not in moments_page and '刷新诊断计数' not in moments_page and
      '刷新缓存保护' not in moments_page and 'requestUiUpdate' not in ui,
      'settings do not expose retention counters or refresh actions')
check('toggle(page.title, enabled, key)' in moments_page and 'MomentsForm.build(' in moments_page and
      '"setMomentsRetentionOptions" to MomentsOptions.retentionKeys' in moments_page and
      'request(operation, scoped)' in moments_page,
      'retention master switch, configuration form and scoped save preserved')
check('FeatureOptions.booleanKeys' in local, 'every typed switch saved via the same local transaction')
check('preferences = store.preferences' in entry_source and 'HostSettingsScreen.configure(store)' in entry_source, 'hooks and UI share the same store')
check('HostSettingsStore(host, legacyPreferences)' in entry_source, 'host context owns local settings')
for forbidden in ('ContentResolver', 'sendBroadcast', 'startActivity', 'BOOTSTRAP_TIMEOUT', 'connectBridge'):
    check(forbidden not in ui, 'panel cannot depend on connection mechanism '+forbidden)
for p in sources:
    check(not any(line.rstrip() != line for line in p.read_text().splitlines()), 'no trailing whitespace: '+p.name)
print(f'PASS {checks} source/metadata checks (not Kotlin/Android compilation)')
