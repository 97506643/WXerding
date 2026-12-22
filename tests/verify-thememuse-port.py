#!/usr/bin/env python3
"""Static APK checks for the byte-preserved themeMuse (com.thememuse 0.1.0) port.

The seven original DEX files must be packaged unchanged under assets/thememuse and
the original libdexkit.so under lib/arm64-v8a. Root DEX must carry the reflection
bridge and the new HostSettingsScreen page for both engine namespaces. No device,
ART or WeChat process is executed.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import sys
import zipfile

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[1]

def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    value = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(value)
    return value

apkutil = module('apkutil', ROOT / 'tests/verify-apk.py')
dexutil = module('dexdeclarations', ROOT / 'engines/v8081/tests/verify-host81-target-apk.py')
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--apk', type=Path, default=ROOT / 'app/build/outputs/apk/debug/app-debug.apk')
p.add_argument('--reference', type=Path, default=Path('/sdcard/Download/DSH-Go/微信模块/themeMuse-reference.apk'))
p.add_argument('--report', type=Path)
a = p.parse_args()
checks = 0

def ok(value, label):
    global checks
    assert value, label
    checks += 1

def sha(data):
    return hashlib.sha256(data).hexdigest()

dex_names = ['classes.dex'] + ['classes%d.dex' % n for n in range(2, 8)]
with zipfile.ZipFile(a.reference) as ref, zipfile.ZipFile(a.apk) as apk:
    names = apk.namelist()
    ok(len(names) == len(set(names)), 'APK has no duplicate ZIP entries')
    for name in dex_names:
        ok('assets/thememuse/' + name in names, 'packaged original DEX ' + name)
        ok(apk.read('assets/thememuse/' + name) == ref.read(name),
           'themeMuse DEX is byte-identical ' + name)
    ok({n for n in names if n.startswith('assets/thememuse/')} ==
       {'assets/thememuse/' + n for n in dex_names}, 'only the seven original themeMuse DEX assets are packaged')
    ok('lib/arm64-v8a/libdexkit.so' in names and apk.read('lib/arm64-v8a/libdexkit.so') ==
       ref.read('lib/arm64-v8a/libdexkit.so'), 'original arm64 libdexkit.so is byte-identical')
    reference_sha = sha(a.reference.read_bytes())
    ok(reference_sha == '865b6b03cc375f0f632738c7f115d9afed8b61a921f6cd27f0cf44babae75cb2',
       'themeMuse reference APK identity')
    root_dex = sorted(n for n in names if '/' not in n and n.endswith('.dex'))
    descriptors = set()
    classes = {}
    for name in root_dex:
        data = apk.read(name)
        found = apkutil.dex_class_descriptors(data)
        descriptors.update(found)
        for owner, value in dexutil.Dex(data).selected(found):
            ok(owner not in classes, 'no duplicate root class ' + owner)
            classes[owner] = value
    ok(not any(n.startswith('Lcom/immx/') for n in descriptors),
       'themeMuse classes are not baked into root DEX')
    ok(not any(n.startswith('Lio/github/libxposed/api/') for n in descriptors),
       'libxposed API stays compileOnly')
    for label in ('v8080', 'v8081'):
        prefix = 'Lcom/luckycry/blackearstud/' + label + '/'
        runtime = classes.get(prefix + 'xposed/ThemeMuseRuntime;')
        ok(runtime is not None, label + ' reflection bridge packaged')
        runtime_methods = {m['name'] for m in runtime['methods']}
        ok({'install', 'themeStatus', 'fontStatus', 'pickTheme', 'pickFont', 'clearTheme',
            'clearFont', 'splashEnabled', 'setSplash', 'fontEnabled', 'setFontEnabled',
            'addListener', 'removeListener', 'savedThemes', 'selectSavedTheme', 'currentThemeName',
            'currentThemeKey', 'previewCurrentTheme'} <= runtime_methods,
           label + ' themeMuse bridge and saved-theme API packaged')
        page = classes.get(prefix + 'ui/HostSettingsScreen$Page;')
        ok(page is not None and 'THEME' in {f['name'] for f in page['fields']},
           label + ' Beauty > Theme page enum packaged')
        engine_src = (ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label /
                      'xposed/BlackEarStudEngine.kt').read_text()
        ok(engine_src.count('ThemeMuseRuntime.install(this, host, api.moduleApplicationInfo.sourceDir)') == 2,
           label + ' engine installs themeMuse in main and tools processes')
        ui_src = (ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label /
                  'ui/HostSettingsScreen.kt').read_text()
        runtime_src = (ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label /
                       'xposed/ThemeMuseRuntime.kt').read_text()
        ok('选择过的主题（' in ui_src and '当前主题 · 点按切换' in ui_src and 'showThemeMusePicker' in ui_src,
           label + ' styled saved-theme selector packaged')
        ok('themeMuseRow("导入主题"' in ui_src and 'navigationRow("微信主题"' not in ui_src,
           label + ' import row renamed and legacy WeChat theme row removed')
        ok('主题预览' in ui_src and '预览当前主题' in ui_src and 'maybePreviewImportedTheme' in ui_src,
           label + ' import auto-preview and manual preview row packaged')
        ok('气泡（左）' in runtime_src and '气泡（右）' in runtime_src,
           label + ' chat bubble preview assets packaged')
        ok('选择已保存主题' in ui_src and '当前正在使用' in ui_src and 'showThemeMusePicker' in ui_src,
           label + ' styled saved-theme picker packaged')
    expected_assets = {'assets/wechat-entry/' + label + '/classes.dex' for label in ('v8080', 'v8081')}
    ok({n for n in names if n.startswith('assets/wechat-entry/') and n.endswith('.dex')} == expected_assets,
       'existing version-specific settings-row assets preserved')
    report = {
        'passed': True, 'checks': checks,
        'apk': str(a.apk.resolve()), 'apkSha256': sha(a.apk.read_bytes()),
        'themeMuseReferenceSha256': reference_sha,
        'preservedDex': {name: sha(apk.read('assets/thememuse/' + name)) for name in dex_names},
        'preservedNativeSha256': sha(apk.read('lib/arm64-v8a/libdexkit.so')),
        'rootDexCount': len(root_dex), 'deviceVerified': False,
        'scope': 'Byte-identical themeMuse DEX/native assets, root class/method descriptors and generated '
                 'engine wiring; no ART/WeChat runtime execution.'
    }
if a.report:
    a.report.write_text(json.dumps(report, indent=2) + '\n')
print('PASS', checks, 'themeMuse asset identity and packaged bridge checks; main classes', len(classes))
