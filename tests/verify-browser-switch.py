#!/usr/bin/env python3
"""RC33 browser switch: actual effective config/store, extracted complete UI State and installer.

Android preferences/Bundle use literal fixtures from the immutable local-settings
suite; payment/config validators remain real. No SQL, device, network or Gradle.
Default generated target verifies relocated namespaces after parent generation;
--target overlay verifies the new raw overlays before generator integration.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ENV = Path('/root/workspace/blackearstud-build-env')
PACKAGE = 'com.luckycry.blackearstud'
CONFIG = ['HostSettingsStore', 'FeatureOptions', 'MemberTitleOptions', 'MomentsOptions',
          'RecallStyleOptions', 'ModuleTheme', 'WechatThemeOptions', 'ChatQuickActionOptions',
          'WebMenuOptions', 'ModuleColorOptions', 'ComposerHintOptions', 'MomentsTimeOptions']
PAYMENT = ['RedPacketSettings', 'RedPacketRuleConfig', 'PaymentTemplateTimeFormatter',
           'AutoTransferSettings', 'TransferRuleConfig', 'PaymentPreferenceSchema', 'PaymentSettingsSnapshot']


def block(text, marker):
    """Return one balanced Kotlin block; quoted braces/comments do not affect depth."""
    start = text.index(marker)
    opening = text.index('{', start)
    depth = 0
    token = re.compile(r'"(?:\\.|[^"\\])*"|//[^\n]*|/\*.*?\*/|[{}]', re.S)
    for match in token.finditer(text, opening):
        if match.group() == '{':
            depth += 1
        elif match.group() == '}':
            depth -= 1
            if depth == 0:
                return text[start:match.end()]
    raise AssertionError('Unbalanced source: ' + marker)


def source_contracts(label, ui, module, store, options, module_colors, form, generated):
    page = block(ui, 'Page.WEB_MENU -> {')
    switches = re.findall(r'toggle\("([^"]+)", state\.(\w+), WebMenuOptions\.(\w+)\)', page)
    assert switches == [('网页外部应用栏京东置首', 'webMenuJdFirst', 'KEY_JD_FIRST'),
                        ('复制链接置于最前', 'webMenuCopyFirst', 'KEY_COPY_FIRST'),
                        ('浏览器选择网格京东置首', 'browserJdFirst', 'KEY_BROWSER_JD_FIRST')], switches
    assert '修改后需完全结束微信全部进程再重开' in page
    assert '浏览器选择网格由下方独立开关控制' in page
    assert '"浏览器选择网格京东置首" to Page.WEB_MENU' in ui
    assert '网页外部应用栏京东置首 / 复制链接置首 / 浏览器选择网格京东置首' in ui
    installer = block(module, 'private fun installWebMenu(')
    for bit, runtime in [('jdFirst', 'WebMenuRuntime'), ('browserJdFirst', 'BrowserChooserRuntime'), ('copyFirst', 'WebMenuLowerRuntime')]:
        assert re.search(r'if \(' + bit + r'\) runCatching \{\s*' + runtime + r'\(this\)', installer)
        assert installer.count(runtime + '(this)') == 1
    tools = block(module, 'if (processName == "$WECHAT_PACKAGE:tools") {')
    for name in ['jdFirst', 'copyFirst', 'browserJdFirst']:
        assert f'val {name} = snapshot?.let(WebMenuOptions::{name}) ?: false' in tools
    assert 'installWebMenu(host, jdFirst, copyFirst, browserJdFirst)' in tools
    assert 'HostSettingsStore(host' not in tools and '.edit(' not in tools
    assert tools.endswith('return\n        }')
    main = block(module, 'private fun installFeatures(')
    assert re.search(r'installWebMenu\(host, WebMenuOptions.jdFirst\(store.preferences\), WebMenuOptions.copyFirst\(store.preferences\),\s*WebMenuOptions.browserJdFirst\(store.preferences\)\)', main)
    assert 'startup snapshot in both processes; changes require full restart' in main
    color_page = block(ui, 'private fun colorEditor(')
    assert 'Page.COMPOSER_CAPSULE -> colorEditor(ModuleColorForm.Field.COMPOSER_CAPSULE, state.colors.composerCapsule)' in ui
    assert 'ModuleColorForm.build(activity, root, field, draft' in color_page and 'setModuleColors' in color_page
    assert '聊天输入栏胶囊外圈颜色' in form
    assert 'ModuleColorOptions.DEFAULT_COMPOSER_CAPSULE' in form and 'putString(field.key, color)' in form
    assert 'setStroke' in form and 'setColor(surface)' in form
    assert 'KEY_COMPOSER_CAPSULE = "composer_capsule_color"' in module_colors
    assert 'DEFAULT_COMPOSER_CAPSULE = "#BFC7D5"' in module_colors and 'ModuleColorOptions.DEFAULT_COMPOSER_CAPSULE' in form
    assert 'KEY_COMPOSER_CAPSULE to value.composerCapsule' in module_colors
    assert 'ModuleColorOptions.fromPreferences(preferences).writeTo(this)' in store
    baseline = (ROOT / 'engines' / label / 'app/src/main/java/com/luckycry/blackearstud/xposed/BlackEarStudModule.kt').read_text()
    assert block(module, 'if (info.versionName !=') == block(baseline, 'if (info.versionName !=')
    raw = (ROOT / 'overlays' / label / 'app/src/main/java/com/luckycry/blackearstud/xposed/BlackEarStudModule.kt').read_text()
    marker = '    @Suppress("DEPRECATION")\n    private fun bootstrap('
    assert raw[:raw.index(marker)] == baseline[:baseline.index(marker)], 'raw generator wrapper drift'
    assert ('class BlackEarStudEngine(' if generated else 'class BlackEarStudModule : XposedModule() {') in module
    assert 'override fun contains(key: String?)' in store
    assert 'putBoolean(WebMenuOptions.KEY_BROWSER_JD_FIRST, WebMenuOptions.browserJdFirst(preferences))' in store
    assert 'const val KEY_BROWSER_JD_FIRST = "browser_chooser_jd_first"' in options
    return installer


TEST = r'''import android.content.Context
import android.content.FakePreferences
import android.os.Bundle
import PACKAGE.config.*

STATE

private var checks = 0
private fun ck(value: Boolean) { check(value) { "browser case $checks" }; checks++ }
private fun bit(store: HostSettingsStore, key: String, value: Boolean) = store.call("setBoolean", extras=Bundle().apply {
    putString("key", key); putBoolean("value", value)
})
private fun snapshot(store: HostSettingsStore) = store.call("getSnapshot")
private class Application { val classLoader: ClassLoader = javaClass.classLoader }
private class Log { companion object { const val ERROR = 6 } }
private open class Runtime(val router: Router, val name: String) { fun install(loader: ClassLoader) { router.installed.add(name) } }
private class WebMenuRuntime(router: Router, report: (String, Throwable) -> Unit): Runtime(router,"web")
private class BrowserChooserRuntime(router: Router, report: (String, Throwable) -> Unit): Runtime(router,"browser")
private class WebMenuLowerRuntime(router: Router, report: (String, Throwable) -> Unit): Runtime(router,"copy")
private class Router {
    val installed = mutableSetOf<String>()
    var webMenuRuntime: WebMenuRuntime? = null
    var browserChooserRuntime: BrowserChooserRuntime? = null
    var webMenuLowerRuntime: WebMenuLowerRuntime? = null
    val TAG = "fixture"
    fun log(level: Int, tag: String, stage: String, error: Throwable) { throw AssertionError(stage, error) }
    INSTALLER
}
private fun colorChecks() {
    val raw = FakePreferences().apply { seed(ModuleTheme.KEY, "green") }
    val store = HostSettingsStore(Context(raw))
    val accent = ModuleColorOptions.KEY_ACCENT
    val track = ModuleColorOptions.KEY_TRACK
    val capsule = ModuleColorOptions.KEY_COMPOSER_CAPSULE
    val inherited = ModuleTheme.option("green").lightAccent
    fun colors(b: Bundle) = State.read(b).colors
    fun save(vararg pairs: Pair<String, String>) = store.call("setModuleColors", extras=Bundle().apply {
        for ((key,value) in pairs) putString(key,value)
    })
    val events = mutableListOf<String>()
    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key -> events.add(key) }
    store.preferences.registerOnSharedPreferenceChangeListener(listener)
    ck(colors(save(capsule to "#ff12ab34")) == ModuleColorOptions(inherited,inherited,"#12AB34"))
    ck(!raw.disk.containsKey(track) && !raw.disk.containsKey(accent))
    ck(colors(save(track to "#abc123")) == ModuleColorOptions(inherited,"#ABC123","#12AB34"))
    val expected = ModuleColorOptions("#123456","#ABC123","#12AB34")
    ck(colors(save(accent to "#123456")) == expected)
    ck(events == listOf(capsule,track,accent))
    ck(colors(snapshot(HostSettingsStore(Context(raw.restart())))) == expected)
    val writes = raw.writes
    for (invalid in listOf(Bundle(), Bundle().apply { putInt(track,42) },
            Bundle().apply { putString(capsule,"#7F010203") }, Bundle().apply { putString("unknown","#112233") },
            Bundle().apply { putString(accent,"#112233"); putString(capsule,"#ABCDEF") },
            Bundle().apply { putString(accent,"#112233"); putString(track,"bad") })) {
        ck(runCatching { store.call("setModuleColors", extras=invalid) }.exceptionOrNull() is IllegalArgumentException)
    }
    ck(raw.writes == writes && colors(snapshot(store)) == expected)
    raw.fail = true
    val failed = save(capsule to "#FF0000")
    ck(!failed.getBoolean("ok") && colors(failed) == expected && events.size == 3)
    raw.fail = false
    val repaired = expected.copy(track="#555555")
    ck(colors(save(track to repaired.track)) == repaired)
    ck(colors(snapshot(HostSettingsStore(Context(raw.restart())))) == repaired)
    val legacy = expected.copy(accent="#444444",track="#555555")
    ck(colors(save(accent to legacy.accent,track to legacy.track)) == legacy)
    ck(colors(snapshot(HostSettingsStore(Context(raw.restart())))) == legacy)
    val full = ModuleColorOptions("#ABCDEF","#123456","#654321")
    ck(colors(save(accent to full.accent,track to full.track,capsule to full.composerCapsule)) == full)
    store.preferences.unregisterOnSharedPreferenceChangeListener(listener)
    println("PASS $checks color checks: single-key saves, notifications, restart, failure, legacy and full updates")
}
fun main() {
    colorChecks()
    val old = WebMenuOptions.KEY_JD_FIRST
    val browser = WebMenuOptions.KEY_BROWSER_JD_FIRST
    val copy = WebMenuOptions.KEY_COPY_FIRST
    ck(setOf(old,browser,copy).size == 3)
    // Raw tools preferences and confirmed main preferences must agree, including corruption.
    val absent = Any()
    for (oldValue in listOf(absent,false,true,"true",1,1L,1f)) {
        for (browserValue in listOf(absent,false,true,"true","",0,1L,1f)) {
            for (copyValue in listOf(false,true)) {
                val raw = FakePreferences().apply {
                    if (oldValue !== absent) seed(old, oldValue)
                    if (browserValue !== absent) seed(browser, browserValue)
                    seed(copy, copyValue)
                }
                val webExpected = oldValue == true
                val expected = if (browserValue === absent) webExpected else browserValue == true
                ck(WebMenuOptions.jdFirst(raw) == webExpected)
                ck(WebMenuOptions.browserJdFirst(raw) == expected)
                val store = HostSettingsStore(Context(raw))
                ck(WebMenuOptions.browserJdFirst(store.preferences) == expected)
                ck(store.preferences.contains(browser) == (browserValue !== absent))
                val snap = snapshot(store)
                ck(snap.getBoolean(old) == webExpected && snap.getBoolean(browser) == expected && snap.getBoolean(copy) == copyValue)
                ck(raw.writes == 0)
                val state = State.read(snap)
                ck(state.webMenuJdFirst == webExpected && state.browserJdFirst == expected && state.webMenuCopyFirst == copyValue)
            }
        }
    }
    val empty = HostSettingsStore(Context())
    ck(!empty.preferences.contains(browser) && !snapshot(empty).getBoolean(browser))
    ck(!bit(empty,old,true).getBoolean(browser) && empty.preferences.contains(browser))
    ck(!bit(empty,browser,false).getBoolean(browser) && empty.preferences.contains(browser))
    ck(!bit(empty,old,false).getBoolean(browser))
    ck(!bit(empty,old,true).getBoolean(browser) && snapshot(empty).getBoolean(old))
    ck(bit(empty,browser,true).getBoolean(browser))
    ck(bit(empty,old,false).getBoolean(browser) && !snapshot(empty).getBoolean(old))
    // An upgrade retains the old enabled grid when the web app-bar switch changes.
    val upgradeRaw = FakePreferences().apply { seed(old,true) }
    val upgrade = HostSettingsStore(Context(upgradeRaw))
    ck(!upgrade.preferences.contains(browser) && snapshot(upgrade).getBoolean(browser))
    upgradeRaw.fail = true
    val rejected = bit(upgrade,old,false)
    ck(!rejected.getBoolean("ok") && rejected.getBoolean(old) && rejected.getBoolean(browser))
    ck(!upgrade.preferences.contains(browser) && upgradeRaw.memory[old] == false && upgradeRaw.memory[browser] == true)
    ck(upgradeRaw.disk[old] == true && !upgradeRaw.disk.containsKey(browser))
    upgradeRaw.fail = false
    ck(bit(upgrade,copy,true).getBoolean("ok") && upgradeRaw.memory[old] == true && !upgradeRaw.memory.containsKey(browser))
    val frozen = bit(upgrade,old,false)
    ck(frozen.getBoolean("ok") && !frozen.getBoolean(old) && frozen.getBoolean(browser))
    ck(upgrade.preferences.contains(browser) && upgradeRaw.disk[old] == false && upgradeRaw.disk[browser] == true)
    ck(WebMenuOptions.browserJdFirst(HostSettingsStore(Context(upgradeRaw.restart())).preferences))
    ck(!bit(upgrade,browser,false).getBoolean(browser))
    ck(!bit(upgrade,old,true).getBoolean(browser) && snapshot(upgrade).getBoolean(old))
    // Successful writes, restart, denied primitives, optimistic failed commit isolation/repair.
    val raw = FakePreferences().apply { seed(old,true) }
    val store = HostSettingsStore(Context(raw))
    raw.fail = true
    ck(!bit(store,browser,false).getBoolean("ok") && !store.preferences.contains(browser))
    ck(snapshot(store).getBoolean(browser) && raw.memory[browser] == false)
    raw.fail = false
    ck(bit(store,copy,true).getBoolean("ok") && !raw.memory.containsKey(browser))
    ck(WebMenuOptions.browserJdFirst(HostSettingsStore(Context(raw.restart())).preferences))
    ck(!bit(store,browser,false).getBoolean(browser))
    val restarted = HostSettingsStore(Context(raw.restart()))
    ck(restarted.preferences.contains(browser) && !WebMenuOptions.browserJdFirst(restarted.preferences))
    val writes = raw.writes
    try {
        store.call("setBoolean", extras=Bundle().apply { putString("key",browser); putString("value","true") })
        error("invalid boolean accepted")
    } catch (_: IllegalArgumentException) { ck(raw.writes == writes) }
    // Existing legacy old key still seeds/inherits; new independent key never came from legacy.
    val seeded = HostSettingsStore(Context(), FakePreferences().apply { seed(old,true); seed(browser,false) })
    ck(WebMenuOptions.jdFirst(seeded.preferences) && WebMenuOptions.browserJdFirst(seeded.preferences))
    ck(!seeded.preferences.contains(browser))
    val corrupt = HostSettingsStore(Context(FakePreferences().apply { seed(old,true); seed(browser,"bad") }),
        FakePreferences().apply { seed(browser,true) })
    ck(corrupt.preferences.contains(browser) && !WebMenuOptions.browserJdFirst(corrupt.preferences))
    // Complete actual positional State reader: every field is supplied and checked by equality.
    val booleanKeys = listOf(WechatThemeOptions.KEY_ENABLED,WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR,
        WechatThemeOptions.KEY_LIQUID_REFRACTION,WechatThemeOptions.KEY_CHAT_QUICK_BAR,old,copy,browser,MomentsTimeOptions.KEY_ENABLED)
    for (mask in 0..255) {
        val b = Bundle().apply {
            putBoolean("serviceReady",true); putBoolean("saving",true)
            putBoolean("unfoldLongText",true); putBoolean("gameEmojiEnabled",true)
            putInt("diceResult",6); putInt("rpsResult",3); putString("gameMode","sequence")
            putString("diceSequence","654321"); putString("rpsSequence","321")
            FeatureOptions(antiRecall=true,profileId=true).writeTo(this)
            MemberTitleOptions().writeTo(this); MomentsOptions().writeTo(this); RecallStyleOptions().writeTo(this)
            putString(ModuleTheme.KEY,"green")
            ModuleColorOptions("#123456","#ABCDEF").writeTo(this)
            putString(MomentsTimeOptions.KEY_LIGHT,"#112233"); putString(MomentsTimeOptions.KEY_DARK,"#445566")
            putString(ChatQuickActionOptions.KEY_PERSONAL,"20,0,6"); putString(ChatQuickActionOptions.KEY_GROUP,"3,20,0")
            for ((index,key) in booleanKeys.withIndex()) putBoolean(key, mask and (1 shl index) != 0)
        }
        fun on(i: Int) = mask and (1 shl i) != 0
        val expected = State(ready=true,saving=true,unfold=true,games=true,dice=6,rps=3,mode="sequence",
            diceSequence="654321",rpsSequence="321",features=FeatureOptions(antiRecall=true,profileId=true),
            titles=MemberTitleOptions(),moments=MomentsOptions(),recallStyle=RecallStyleOptions(),moduleTheme="green",
            wechatThemeEnabled=on(0),liquidBottomBar=on(1),liquidRefraction=on(2),chatQuickBar=on(3),
            webMenuJdFirst=on(4),webMenuCopyFirst=on(5),browserJdFirst=on(6),colors=ModuleColorOptions("#123456","#ABCDEF"),
            momentsDetailedTime=on(7),momentsTimeLight="#112233",momentsTimeDark="#445566",
            personalQuickActions="20,0,6",groupQuickActions="3,20,0")
        ck(State.read(b) == expected)
    }
    for (web in listOf(false,true)) for (browserOn in listOf(false,true)) for (copyOn in listOf(false,true)) {
        val router = Router()
        router.installWebMenu(Application(),web,copyOn,browserOn)
        ck(router.installed == buildSet { if(web)add("web");if(browserOn)add("browser");if(copyOn)add("copy") })
    }
    println("PASS $checks actual config/store + complete State + independent installer JVM assertions")
}
'''


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--target', choices=['overlay', 'generated'], default='generated')
    p.add_argument('--host', choices=['both', 'v8080', 'v8081'], default='both')
    p.add_argument('--cache', type=Path, default=ENV / 'gradle-user/caches/modules-2/files-2.1')
    json_jar = ENV / 'lib/json-20250517.jar'
    p.add_argument('--json-jar', type=Path, default=json_jar if json_jar.is_file() else ENV / 'payment-test/json-20250517.jar')
    p.add_argument('--report', type=Path)
    a = p.parse_args()
    assert a.json_jar.is_file(), 'Existing real org.json JAR required (no downloads)'
    def jar(group, name, version):
        found = list((a.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
        local = ENV / 'lib' / f'{name}-{version}.jar'
        if not found and local.is_file():
            return local
        assert len(found) == 1, (name, found)
        return found[0]
    compiler = jar('org.jetbrains.kotlin','kotlin-compiler-embeddable','2.4.20')
    stdlib = jar('org.jetbrains.kotlin','kotlin-stdlib','2.4.20')
    coroutines = jar('org.jetbrains.kotlinx','kotlinx-coroutines-core-jvm','1.10.2')
    annotations = jar('org.jetbrains','annotations','13.0')
    reflect = jar('org.jetbrains.kotlin','kotlin-reflect','1.6.10')
    compiler_cmd = ['java','-cp',':'.join(map(str,[compiler,stdlib,coroutines,annotations,reflect])),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','21']
    results = []
    with tempfile.TemporaryDirectory(prefix='blackear-rc33-browser-') as tmp:
        for label in ['v8080','v8081'] if a.host == 'both' else [a.host]:
            baseline = ROOT / 'engines' / label / 'app/src/main/java/com/luckycry/blackearstud'
            generated = a.target == 'generated'
            prefix = PACKAGE + ('.' + label if generated else '')
            effective = ROOT / ('app/build/generated/source/engines/com/luckycry/blackearstud/' + label if generated
                                else 'overlays/' + label + '/app/src/main/java/com/luckycry/blackearstud')
            def source(name):
                path = effective / name
                if not path.is_file() and not generated:
                    path = baseline / name
                assert path.is_file(), 'Generate effective sources first: ' + str(path)
                return path
            module = source('xposed/BlackEarStudEngine.kt' if generated else 'xposed/BlackEarStudModule.kt').read_text()
            ui = source('ui/HostSettingsScreen.kt').read_text()
            store = source('config/HostSettingsStore.kt').read_text()
            options = source('config/WebMenuOptions.kt').read_text()
            module_colors = source('config/ModuleColorOptions.kt').read_text()
            form = source('ui/ModuleColorForm.kt').read_text()
            installer = source_contracts(label,ui,module,store,options,module_colors,form,generated)
            tree = ast.parse((ROOT / 'engines' / label / 'tests/verify-local-settings.py').read_text())
            assignment = next(n for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id == 'stubs' for t in n.targets))
            stubs = ast.literal_eval(assignment.value)
            bundle = stubs['android/os/Bundle.java']
            bundle = bundle.replace('private final Map', '''public boolean getBoolean(String k,boolean d){return containsKey(k)?getBoolean(k):d;}
public int getInt(String k,int d){return containsKey(k)?getInt(k):d;}
public String getString(String k,String d){return containsKey(k)?getString(k):d;}
private final Map''')
            stubs['android/os/Bundle.java'] = bundle
            stage = Path(tmp) / label
            classes = stage / 'classes'; classes.mkdir(parents=True)
            def put(name,text):
                path = stage / 'src' / name; path.parent.mkdir(parents=True,exist_ok=True); path.write_text(text); return path
            java = [put(name,text) for name,text in stubs.items()]
            java += [source('core/GameEmojiRules.java'),source('payment/XmlValueReader.java'),source('payment/RedPacketParser.java')]
            subprocess.run(list(map(str,['javac','-d',classes,*java])),check=True)
            constants = re.findall(r'^    const val .+$',source('config/BlackEarStudSettings.kt').read_text(),re.M)
            mock = put('BlackEarStudSettings.kt','package '+prefix+'.config\nobject BlackEarStudSettings {\n'+'\n'.join(constants)+'\n}\n')
            state = block(ui,'private data class State(')
            test = TEST.replace('PACKAGE',prefix).replace('STATE',state).replace('INSTALLER',installer.replace('private fun installWebMenu','fun installWebMenu'))
            test_file = put('BrowserSwitchTest.kt',test)
            actual = [source('config/'+name+'.kt') for name in CONFIG] + [source('payment/'+name+'.kt') for name in PAYMENT]
            runtime = ':'.join(map(str,[classes,stdlib,annotations,a.json_jar]))
            print('VERIFY',label,a.target,'actual effective browser switch sources',flush=True)
            subprocess.run(list(map(str,[*compiler_cmd,'-classpath',runtime,'-d',classes,mock,test_file,*actual])),check=True)
            subprocess.run(['java','-cp',runtime,'BrowserSwitchTestKt'],check=True)
            results.append({'host':label,'target':a.target,'passed':True,
                            'sources':{str(path.relative_to(ROOT)):hashlib.sha256(path.read_bytes()).hexdigest() for path in actual},
                            'stateSha256':hashlib.sha256(state.encode()).hexdigest(),
                            'installerSha256':hashlib.sha256(installer.encode()).hexdigest()})
    report = {'passed':True,'target':a.target,'hosts':results,'deviceVerified':False,
              'coverage':['independent color saves, legacy updates, invalid payloads and failed commits',
                          'absent/inherit/explicit on/off/corrupt main/tools parity','confirmed commit failure/restart/legacy',
                          'complete positional State parsing (256 combinations)','installer (8 combinations)',
                          'three-toggle UI and exact main/tools routing source contracts']}
    if a.report:
        assert not a.report.exists(), 'Refuse overwriting existing report'
        a.report.write_text(json.dumps(report,indent=2)+'\n')
    print('PASS browser switch:',a.target,', '.join(r['host'] for r in results),'(JVM substitutes; no device actions)')


if __name__ == '__main__':
    main()
