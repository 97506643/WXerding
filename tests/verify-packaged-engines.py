#!/usr/bin/env python3
"""Inspect unified APK declarations, two exact settings-row assets and RC33 payloads."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import re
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
p.add_argument('--report', type=Path)
a = p.parse_args()
expected = json.loads((ROOT / 'tests/expected-entry-assets.json').read_text())
classes = {}
checks = 0

def ok(value, label):
    global checks
    assert value, label
    checks += 1

with zipfile.ZipFile(a.apk) as z:
    for name in z.namelist():
        if not name.startswith('classes') or not name.endswith('.dex') or '/' in name:
            continue
        data = z.read(name)
        descriptors = apkutil.dex_class_descriptors(data)
        for owner, value in dexutil.Dex(data).selected(descriptors):
            ok(owner not in classes, 'no duplicate main DEX class ' + owner)
            classes[owner] = value
    rootclass = 'Lcom/luckycry/blackearstud/xposed/BlackEarStudModule;'
    modules = {k for k, c in classes.items() if c['super'] == 'Lio/github/libxposed/api/XposedModule;'}
    ok(modules == {rootclass}, 'root is sole framework XposedModule')
    for label in ['v8080', 'v8081']:
        prefix = 'Lcom/luckycry/blackearstud/' + label + '/'
        owner = prefix + 'xposed/BlackEarStudEngine;'
        engine = classes[owner]
        ok(engine['super'] == 'Ljava/lang/Object;' and
           'Lcom/luckycry/blackearstud/xposed/HostEngineRuntime;' in engine['interfaces'], label + ' engine runtime ABI')
        ok('Lio/github/libxposed/api/XposedInterface;' in engine['interfaces'], label + ' framework interface delegation')
        methods = {m['name'] + m['proto'] for m in engine['methods']}
        ok('<init>(Lio/github/libxposed/api/XposedInterface;Ljava/lang/String;Landroid/content/SharedPreferences;)V' in methods,
           label + ' exact reflection constructor')
        ok('bootstrap(Landroid/app/Application;)V' in methods, label + ' public bootstrap ABI')
        ok(not any(n.startswith(('onModuleLoaded(', 'onPackageReady(')) for n in methods), label + ' no duplicate callbacks')
        original = ROOT / 'engines' / label / 'app/src/main/java/com/luckycry/blackearstud'
        for path in original.rglob('*'):
            if path.suffix not in {'.kt', '.java'}:
                continue
            package = 'com.luckycry.blackearstud.' + label + '.' + path.parent.relative_to(original).as_posix().replace('/', '.')
            for match in re.finditer(r'^(?:(?:public|private|internal|abstract|open|final|data|sealed|enum|annotation|value|fun)\s+)*(?:class|interface|object)\s+(\w+)', path.read_text(), re.M):
                name = 'BlackEarStudEngine' if match[1] == 'BlackEarStudModule' else match[1]
                descriptor = 'L' + package.replace('.', '/') + '/' + name + ';'
                ok(descriptor in classes, label + ' reviewed top-level declaration ' + descriptor)
        time_store = classes[prefix + 'xposed/LocalMessageTimeStore;']
        ok({'get', 'has', 'set'} <= {m['name'] for m in time_store['methods']},
           label + ' local-only timestamp persistence store packaged')
        local_edit = classes[prefix + 'xposed/LocalMessageEditRuntime;']
        ok({'showTime', 'parseTime'} <= {m['name'] for m in local_edit['methods']},
           label + ' strict local timestamp editor packaged')
        local_time_access = classes[prefix + 'xposed/ChatMessageAccess;']
        ok('localTimeKey' in {m['name'] for m in local_time_access['methods']},
           label + ' account/message-scoped time key packaged')
        feature_fields = {f['name'] for f in classes[prefix + 'config/FeatureOptions;']['fields']}
        ok('KEY_LOCAL_MESSAGE_TIME' in feature_fields,
           label + ' independent local-time setting packaged')
        monitor = classes[prefix + 'xposed/GroupMonitorRuntime;']
        ok(prefix + 'xposed/GroupMonitorRuntime$SystemRenderer;' in classes, label + ' actual native system renderer')
        ok(prefix + 'xposed/GroupMonitorRuntime$MemberSpan;' not in classes, label + ' old TextView-only span absent')
        ok(prefix + 'core/GroupMonitorRules$Presentation;' in classes, label + ' nickname link presentation present')
        ok(prefix + 'xposed/GroupMonitorRuntime$NativeNames;' in classes, label + ' bounded local nickname adapter present')
        entry = classes[prefix + 'xposed/GroupMonitorRuntime$Entry;']
        ok({'fallbackName', 'nameRequested'} <= {f['name'] for f in entry['fields']}, label + ' ephemeral legacy-name state packaged')
        rule_methods = {m['name'] for m in classes[prefix + 'core/GroupMonitorRules$Companion;']['methods']}
        ok({'displayName', 'usableName', 'isMonitorText', 'needsPersonalName', 'presentation'} <= rule_methods,
           label + ' nickname priority and both notice grammars packaged')
        ok({'installClicks', 'installRows', 'openProfile', 'applyOwned', 'scheduleRepair', 'cancelRepair', 'retainsDecoration'} <=
           {m['name'] for m in monitor['methods']}, label + ' bounded traversal-safe repair methods')
        pending = classes[prefix + 'xposed/GroupMonitorRuntime$Pending;']
        ok({'repairPass', 'repairAttempted'} <= {f['name'] for f in pending['fields']}, label + ' one-shot repair state')
        ok(prefix + 'xposed/ChatQuickBarRuntime$CapsuleStroke;' in classes, label + ' owned capsule outline state packaged')
        quickbar = classes[prefix + 'xposed/ChatQuickBarRuntime;']
        quick_names = {m['name'] for m in quickbar['methods']}
        ok({'applyComposerCapsule', 'restoreComposerCapsule', 'updateCapsuleBounds',
            'mountCapsuleBorder', 'unmountCapsuleBorder'} <= quick_names,
           label + ' draw-only capsule lifecycle packaged')
        ok({'capsuleSurface','setComposerBackground','releaseComposerBackground'} <= quick_names
           and not {'applyComposerCorners', 'restoreComposerCorners','hideCapsule'} & quick_names
            and prefix + 'xposed/ChatQuickBarRuntime$ComposerCorners;' not in classes,
           label + ' background styling never hides the border based on outer padding or clips child text')
        background = classes[prefix + 'xposed/ChatQuickBarRuntime$CapsuleBackground;']
        ok(background['super']=='Landroid/graphics/drawable/DrawableWrapper;'
           and {'draw','adoptDelegate','releaseDelegate'} <= {m['name'] for m in background['methods']}
           and 'setCapsuleColor' not in {m['name'] for m in background['methods']}
           and 'border' not in {f['name'] for f in background['fields']},
           label + ' native background proxy with bounded corners packaged')
        stroke = classes[prefix + 'xposed/ChatQuickBarRuntime$CapsuleStroke;']
        ok('border' in {f['name'] for f in stroke['fields']},
           label + ' owned footer overlay stroke state packaged')
        pages = {f['name'] for f in classes[prefix + 'ui/HostSettingsScreen$Page;']['fields']}
        ok('COMPOSER_CAPSULE' in pages and not {'MODULE_ACCENT', 'SWITCH_TRACK', 'MODULE_COLORS'} & pages,
           label + ' legacy module color routes removed; composer capsule editor retained')
        fields = {f['name'] for f in classes[prefix + 'ui/ModuleColorForm$Field;']['fields']}
        ok({'ACCENT', 'TRACK', 'COMPOSER_CAPSULE'} <= fields,
           label + ' legacy color schema retained for backup compatibility')
        styles = {f['name'] for f in classes[prefix + 'ui/ModuleUiStyle$Kind;']['fields']}
        ok({'WEUI', 'MATERIAL3', 'COUI', 'MIUIX', 'SHADCN'} <= styles, label + ' all interface styles packaged')
        transitions = {f['name'] for f in classes[prefix + 'ui/ModuleUiStyle$PageTransition;']['fields']}
        ok({'AOSP', 'FADE', 'NONE'} <= transitions, label + ' all page transitions packaged')
        style_methods = {m['name'] for m in classes[prefix + 'ui/ModuleUiStyle;']['methods']}
        ok({'read', 'save', 'readPageTransition', 'savePageTransition'} <= style_methods,
           label + ' real style and transition persistence packaged')
        backup = classes[prefix + 'ui/ModuleBackupArchive;']
        backup_methods = {m['name'] for m in backup['methods']}
        backup_fields = {f['name'] for f in backup['fields']}
        ok({'export', 'restore'} <= backup_methods and
           prefix + 'ui/ModuleBackupArchive$RestoreResult;' in classes,
           label + ' non-theme settings archive implementation packaged')
        ok(not {'listThemeFiles', 'validateThemeArchive', 'addTreeSources', 'safeThemeMeta', 'safeHost'} & backup_methods and
           'THEME_META_PREFS' not in backup_fields,
           label + ' packaged archive has no theme enumeration, validation, or metadata path')
        ok({'isBackupItem', 'isLegacyThemeItem', 'replaceCover'} <= backup_methods,
           label + ' packaged archive retains strict v2 items, v1 theme discard, and cover restore')
        store_methods = {m['name'] for m in classes[prefix + 'config/HostSettingsStore;']['methods']}
        ok({'backupSnapshot', 'restoreBackup'} <= store_methods, label + ' real backup store API packaged')
        session = classes[prefix + 'ui/HostSettingsScreen$Session;']
        session_methods = {m['name'] for m in session['methods']}
        ok({'launchBackupPicker', 'backupPickerReady', 'confirmBackupImportPicker',
            'chooseUiStyle', 'saveUiStyle', 'choosePageTransition', 'savePageTransition',
            'clearPageNavigationTransition', 'clearTabTransition'} <= session_methods and
           any(n.startswith('onBackupActivityResult') for n in session_methods) and
           'pendingBackupExport' in {f['name'] for f in session['fields']},
           label + ' actual settings actions and archive-result routing packaged')
        module_colors = classes[prefix + 'config/ModuleColorOptions;']
        ok('composerCapsule' in {f['name'] for f in module_colors['fields']} and
           'KEY_COMPOSER_CAPSULE' in {f['name'] for f in module_colors['fields']}, label + ' adjustable opaque capsule color preference packaged')
        installer = [m for m in engine['methods'] if m['name'] == 'installWebMenu']
        ok(len(installer) == 1 and installer[0]['proto'] == '(Landroid/app/Application;ZZZ)V', label + ' three independent startup flags')
        web = classes[prefix + 'config/WebMenuOptions;']
        ok('browserJdFirst' in {m['name'] for m in web['methods']} and
           'KEY_BROWSER_JD_FIRST' in {f['name'] for f in web['fields']}, label + ' independent browser setting API')
        state = classes[prefix + 'ui/HostSettingsScreen$State;']
        ok('browserJdFirst' in {f['name'] for f in state['fields']}, label + ' UI carries browser flag')
        data = z.read('assets/wechat-entry/' + label + '/classes.dex')
        value = expected[label]
        ok(hashlib.sha256(data).hexdigest() == value['sha256'], label + ' native row byte-identical to verified release')
        decls = set(apkutil.dex_class_descriptors(data))
        ok(decls == {'Lcom/luckycry/blackearstud/host/BlackEarStudEntry;'}, label + ' entry-only DEX')
        entry = dict(dexutil.Dex(data).selected(decls)).popitem()[1]
        ok(entry['super'] == value['super'], label + ' exact native row superclass')
        ok(sorted(m['name'] + m['proto'] for m in entry['methods']) == value['methods'], label + ' exact native overrides')
        ok(sorted((f['name'], f['type'], f['access']) for f in entry['fields']) == [tuple(x) for x in value['fields']],
           label + ' reflected public fields preserved')
    ok('Lcom/luckycry/blackearstud/host/BlackEarStudEntry;' not in classes, 'native row absent from parent main DEX')
    forbidden = ('Lna4/', 'Lfb4/', 'Lte4/', 'Llf4/', 'Lcom/tencent/mm/', 'Landroidx/appcompat/', 'Lio/github/libxposed/api/')
    ok(not any(owner.startswith(forbidden) for owner in classes), 'no host stubs or framework API bundled')
report = {'passed':True, 'checks':checks, 'mainClassCount':len(classes), 'moduleEntry':rootclass,
          'embeddedEntries':expected, 'apkSha256':hashlib.sha256(a.apk.read_bytes()).hexdigest(),
          'deviceVerified':False, 'scope':'APK declarations and exact assets; no ART or device behavior execution'}
if a.report:
    a.report.write_text(json.dumps(report, indent=2) + '\n')
print('PASS', checks, 'unified APK class/isolation/entry-payload checks; main classes', len(classes))
