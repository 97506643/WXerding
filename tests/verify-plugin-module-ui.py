#!/usr/bin/env python3
"""Static checks for Hchat-style plugin runtime, bottom glass, module background color and tabs."""
from pathlib import Path
import runpy
ROOT = Path(__file__).resolve().parents[1]
# Share the comment-aware Kotlin lexer and exact row contracts, not the JVM runner.
style = runpy.run_path(str(ROOT / 'tests/verify-interface-style.py'))
sequence = style['sequence']
checks = 0

def ok(cond, label):
    global checks
    checks += 1
    if not cond:
        raise SystemExit('FAIL: ' + label)

plugin = ROOT / 'app/src/main/java/com/luckycry/plugin'
store = (plugin / 'PluginStore.kt').read_text()
runtime = (plugin / 'PluginRuntime.kt').read_text()
api = (plugin / 'PluginScriptApi.kt').read_text()
engine = (plugin / 'engine/PluginScriptEngine.kt').read_text()
native = (plugin / 'PluginNative.kt').read_text()
bshrs = (ROOT / 'app/src/main/java/bshrs/Bridge.java').read_text()
bsh = (ROOT / 'app/src/main/java/me/yun/bsh/rust/BshEngine.java').read_text()
gradle = (ROOT / 'app/build.gradle.kts').read_text()
ok('BlackEarStud/脚本插件' in store and 'LEGACY_PLUGIN_ROOT_NAME' in store and 'Hchat/脚本插件' in store and 'main.java' in store and 'info.prop' in store, 'BlackEarStud plugin directory with legacy Hchat migration')
ok('fun importUri' in store and 'ZipInputStream' in store and '..' in store, 'ZIP/script import with traversal rejection')
ok('setMasterEnabled' in store and 'setEnabled' in store and 'list(' in store, 'plugin switch and listing storage')
ok('PluginScriptEngine' in runtime and 'BeanShell-Rust' in runtime, 'runtime uses BeanShell-Rust engine')
ok('onHandleMsg' in runtime and 'onClickSendBtn' in runtime and 'onUnload' in runtime and 'openSettings' in runtime,
   'plugin lifecycle and callbacks wired')
ok('SQLiteDatabase' in runtime and 'ContentValues' in runtime, 'message storage hooks wired')
ok('com.tencent.mm.pluginsdk.ui.chat.r2' in runtime and 'com.tencent.mm.pluginsdk.ui.chat.z1' in runtime,
   'both host send-button listener classes wired')
ok('onActivityResult' in runtime and 'ACTION_OPEN_DOCUMENT' in runtime and 'REQUEST_IMPORT' in runtime,
   'plugin file import picker wired')
ok('hookBefore' in api and 'hookAfter' in api and 'hookReplace' in api and 'unhookAll' in api, 'plugin hook API')
ok('getString' in api and 'putString' in api and 'firstMethod' in api and 'findClass' in api, 'plugin config/reflection API')
ok('libbsh_rs' in native and 'System.load' in native and 'BshEngine.setLibraryLoader' in native, 'native engine library loader')
ok('BshEngine' in engine and 'ScriptSyntaxValidator' in engine, 'script engine wrapper')
ok((plugin / 'engine/preprocess/DefaultArgsDesugar.java').is_file(), 'BeanShell preprocessing sources present')
ok((plugin / 'PluginHookParam.java').is_file() and (plugin / 'PluginMessage.kt').is_file(), 'plugin hook/message beans present')
native_lib = ROOT / 'app/src/main/jniLibs/arm64-v8a/libbsh_rs.so'
ok(native_lib.is_file() and native_lib.stat().st_size > 500_000, 'libbsh_rs.so packaged')
ok('package bshrs;' in bshrs, 'BeanShell Rust JNI bridge present')
ok('me.yun.bsh.rust' in bsh, 'BeanShell Rust engine class present')
ok('dalvik-dx' in gradle, 'dalvik-dx dependency for generated script classes')

for label in ('v8080', 'v8081'):
    base = ROOT / 'overlays' / label / 'app/src/main/java/com/luckycry/blackearstud'
    ui = (base / 'ui/HostSettingsScreen.kt').read_text()
    home = (base / 'ui/SettingsHome.kt').read_text()
    form = (base / 'ui/ModuleColorForm.kt').read_text()
    options = (base / 'config/ModuleColorOptions.kt').read_text()
    hoststore = (base / 'config/HostSettingsStore.kt').read_text()
    module = (base / 'xposed/BlackEarStudModule.kt').read_text()
    ok('PluginEntry' in ui and 'configurePlugins' in ui and 'pluginPage()' in ui, label + ' plugin page wiring')
    ok('导入插件（main.java / ZIP）' in ui and '启用脚本插件' in ui and '删除插件' in ui, label + ' plugin management UI')
    ok('listOf("主页", "功能", "插件", "日志", "设置")' in home and '"娱乐"' not in home, label + ' entertainment tab removed')
    ok('SettingsIcon.Kind.PUZZLE' in home and 'SettingsIcon.Kind.SETTINGS' in home, label + ' plugin/settings tabs kept')
    ok('LiquidGlassNavDrawable' in home and 'bottomGlass' in home, label + ' bottom glass drawable')
    ok('backgroundOverride' not in home and 'customBackground' not in home, label + ' background color override removed')
    ok('MODULE_BACKGROUND' not in ui and '模块背景色' not in ui, label + ' module background color page removed')
    render_home = style['methods'](ui)['renderHome']
    prelude, settings = style['settings_tab'](render_home)
    for title, wired in style['settings_rows'](settings).items():
        ok(wired, f'{label} Settings row and binding: {title}')
    ok(sequence(prelude, 'bottomGlass', '=', 'state', '.', 'moduleNavGlass') and
       sequence(home, 'navigation', '.', 'configure', '(', 'target', '=', 'selectedTab', ',',
                'previous', '=', 'previousTab', ',', 'glass', '=', 'bottomGlass'),
       label + ' persisted glass setting reaches the real bottom navigation')
    ok('KEY_BACKGROUND' not in options and 'KEY_NAV_GLASS' in options,
       label + ' background option keys removed')
    ok(sequence(options, 'KEY_NAV_GLASS', '=', '"module_nav_liquid_glass_enabled"'),
       label + ' bottom glass preference keeps its stable persisted key')
    ok('BACKGROUND(' not in form, label + ' background form field removed')
    ok('setModuleBackgroundColor' not in hoststore and 'KEY_BACKGROUND_ENABLED' not in hoststore and 'KEY_NAV_GLASS' in hoststore,
       label + ' background persistence removed')
    ok('0x66FAFAFA' in home and '0x66121212' in home and '0x40FFFFFF' in home,
       label + ' module bottom glass uses v0.2.8 layered translucent material')
    ok('configurePlugins(' in module and 'com.luckycry.plugin.PluginRuntime' in module, label + ' module installs plugin runtime')
ok(style['current_version'](gradle), 'v36 version preserved: 2.0.10 / 83')
gen = ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud/v8080/xposed/BlackEarStudEngine.kt'
if gen.is_file():
    text = gen.read_text()
    ok('com.luckycry.plugin.PluginRuntime' in text and 'configurePlugins' in text,
       'generated engine keeps common plugin package and wiring')
print('PASS', checks, 'plugin runtime / tabs / glass / background checks')
