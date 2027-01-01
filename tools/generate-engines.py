#!/usr/bin/env python3
"""Deterministic compile namespace generation from hash-locked reviewed engines.
Only package/self-class relocation, root-callback extraction, entry asset and version
label are generated; reviewed overlays repair monitor rendering and split browser settings.
All other native bindings, settings keys and feature logic stay in locked snapshots.
"""
from pathlib import Path
import argparse, hashlib, json, re

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = 'com.luckycry.blackearstud'
PRESERVED_STRINGS = (
    PACKAGE + '.BuildConfig',
    PACKAGE + '.host.BlackEarStudEntry',
    PACKAGE + '.SettingsBridge',
)
# Reviewed new sources have no baseline file and must explicitly declare a null
# baseline hash in MANIFEST.json. Keep additions separate from replacement scope.
ADDITIVE_OVERLAYS = frozenset(
    label + '/app/src/main/java/com/luckycry/blackearstud/' + relative
    for label in ('v8080', 'v8081')
    for relative in ('ui/ModuleUiStyle.kt', 'ui/ModuleBackupArchive.kt', 'core/TaskbarShadeGate.kt',
                      'config/ComposerHintOptions.kt', 'ui/ComposerHintForm.kt',
                      'core/WechatThemeClubArchive.kt', 'xposed/WechatThemeClubPackage.kt',
                      'xposed/WechatThemeResourceRuntime.kt', 'xposed/WechatThemeClubRowRuntime.kt',
                      'xposed/WechatThemeClubSurfaceRuntime.kt', 'xposed/ThemeMuseRuntime.kt',
                      'xposed/ConversationDeleteRuntime.kt', 'config/LiquidGlassOptions.kt',
                      'xposed/WechatLiquidGlassRuntime.kt', 'config/WeKitPortKeys.kt',
                      'config/CloseFriendOptions.kt', 'xposed/CloseFriendRuntime.kt', 'xposed/CloseFriendShake.kt',
                      'xposed/CloseFriendPolicy.kt', 'ui/CloseFriendGate.kt', 'xposed/CloseFriendLists.kt',
                      'xposed/CloseFriendAlerts.kt', 'xposed/CloseFriendGestures.kt',
                      'xposed/CloseFriendPosts.kt', 'xposed/CloseFriendInteractions.kt',
                      'xposed/WeKitPortRuntime.kt', 'xposed/MomentsVideoTap.kt', 'xposed/DrawerBridge.kt',
                      'xposed/DrawerSwipe.kt', 'xposed/DrawerPage.kt', 'xposed/DrawerSymbol.kt',
                      'xposed/DrawerIdentity.kt', 'xposed/DrawerWeather.kt',
                      'xposed/DrawerActions.kt', 'xposed/DrawerExtras.kt')
)

def sha(data): return hashlib.sha256(data).hexdigest()

def render(label, relative, text, version):
    prefix = PACKAGE + '.' + label
    # Own identifiers and the one reflective self-type move; exact host row and
    # historical authority classifier remain stable across version upgrades.
    text = text.replace(PACKAGE, prefix)
    for value in PRESERVED_STRINGS:
        text = text.replace(value.replace(PACKAGE, prefix), value)
    if relative.name == 'BlackEarStudModule.kt':
        text = text.replace('import io.github.libxposed.api.XposedModule\n',
                            'import io.github.libxposed.api.XposedInterface\n')
        text = text.replace('import io.github.libxposed.api.XposedModuleInterface\n', '')
        original = 'class BlackEarStudModule : XposedModule() {'
        assert text.count(original) == 1
        text = text.replace(original, '''class BlackEarStudEngine(
    private val api: XposedInterface,
    private val processName: String?,
    private var legacyPreferences: SharedPreferences?
) : XposedInterface by api, com.luckycry.blackearstud.xposed.HostEngineRuntime {''')
        for line in ['    @Volatile private var processName: String? = null\n',
                     '    private var legacyPreferences: SharedPreferences? = null\n',
                     '    private val bootstrapRegistered = AtomicBoolean(false)\n']:
            assert text.count(line) == 1, line
            text = text.replace(line, '')
        start = text.index('    override fun onModuleLoaded(')
        end = text.index('    @Suppress("DEPRECATION")\n    private fun bootstrap(', start)
        text = text[:start] + text[end:]
        text = text.replace('    private fun bootstrap(host: Application)',
                            '    override fun bootstrap(host: Application)')
        assert text.count('assets/wechat-entry/classes.dex') == 1
        text = text.replace('assets/wechat-entry/classes.dex',
                            'assets/wechat-entry/' + label + '/classes.dex')
        text = text.replace('moduleApplicationInfo.sourceDir', 'api.moduleApplicationInfo.sourceDir')
    elif relative.name == 'HostSettingsScreen.kt':
        text, count = re.subn(r'黑耳钉 [0-9A-Za-z.\-]+ · libxposed API 102',
                              '黑耳钉 ' + version + ' · libxposed API 102', text)
        assert count in (0, 1)
        assert PACKAGE + '.BuildConfig.VERSION_NAME' in text
        assert PACKAGE + '.BuildConfig.VERSION_CODE' in text
        assert PACKAGE + '.BuildConfig.BUILD_TIME_UTC' in text
    return text

def generated():
    manifest = json.loads((ROOT / 'engines/BASELINES.json').read_text())
    build = (ROOT / 'app/build.gradle.kts').read_text()
    version = re.search(r'versionName\s*=\s*"([^"]+)"', build).group(1)
    outputs = {}; audit = {}
    overlay_file = ROOT / 'overlays/MANIFEST.json'
    overlays = json.loads(overlay_file.read_text())['files']
    permitted = {label + '/app/src/main/java/com/luckycry/blackearstud/' + name
    for label in ('v8080', 'v8081')
    for name in ('config/MomentsOptions.kt', 'ui/MomentsForm.kt', 'xposed/MomentsFakeLikeRuntime.kt',
                 'core/LocalMessageEditRules.kt', 'xposed/LocalMessageEditRuntime.kt',
                 'core/GroupMonitorRules.kt', 'xposed/GroupMonitorRuntime.kt', 'xposed/InviteDetailsRuntime.kt',
                 'xposed/LiquidGlassBottomBarDrawable.kt',
                 'xposed/WechatThemeBackgroundRuntime.kt', 'core/TaskbarShadeGate.kt',
                 'config/WebMenuOptions.kt', 'config/HostSettingsStore.kt', 'config/ModuleColorOptions.kt',
                              'ui/HostSettingsScreen.kt', 'ui/ModuleColorForm.kt',
                               'ui/SettingsHome.kt', 'ui/CapsuleSwitch.kt', 'ui/WechatThemePanel.kt',
                              'config/RecallStyleOptions.kt', 'ui/RecallStyleForm.kt', 'xposed/ChatRowRuntime.kt',
                               'xposed/BlackEarStudModule.kt', 'xposed/ChatQuickBarRuntime.kt',
                                'xposed/WechatThemeManager.kt', 'xposed/WechatThemeSnapshot.kt',
                                'xposed/WechatLiquidBottomBarRuntime.kt',
                               'xposed/WechatThemeChatRuntime.kt', 'ui/WechatThemePanel.kt')}
    assert set(overlays) <= permitted | ADDITIVE_OVERLAYS, 'overlay outside reviewed settings and runtime scope'
    actual_overlays = {str(p.relative_to(ROOT / 'overlays')) for p in (ROOT / 'overlays').rglob('*')
                       if p.is_file() and p.suffix in {'.kt', '.java'}}
    assert actual_overlays == set(overlays), ('unlisted or missing overlay', actual_overlays ^ set(overlays))
    for name, record in overlays.items():
        p = ROOT / 'overlays' / name
        label, baseline_name = name.split('/', 1)
        if name in ADDITIVE_OVERLAYS:
            assert baseline_name not in manifest[label]['files'], ('additive overlay shadows baseline', name)
            assert record['baselineSha256'] is None, ('additive overlay must have null baseline hash', name)
        else:
            assert record['baselineSha256'] == manifest[label]['files'][baseline_name]
        assert not p.is_symlink() and sha(p.read_bytes()) == record['sha256'], ('overlay drift', name)
    for label in ('v8080', 'v8081'):
        base = ROOT / 'engines' / label
        for name, expected in manifest[label]['files'].items():
            p = base / name
            assert p.is_file() and not p.is_symlink() and sha(p.read_bytes()) == expected, ('baseline drift', label, name)
        for source_root, extensions in [('app/src/main/java', {'.kt', '.java'}),
                                        ('tools/wechat-entry', {'.java'})]:
            expected_sources = {n for n in manifest[label]['files']
                                if n.startswith(source_root + '/') and Path(n).suffix in extensions}
            actual_sources = {str(p.relative_to(base)) for p in (base / source_root).rglob('*')
                              if p.is_file() and p.suffix in extensions}
            assert actual_sources == expected_sources, ('unlisted or missing source', label,
                                                         actual_sources ^ expected_sources)
        records = []
        source_relatives = {p.relative_to(base / 'app/src/main/java')
                            for p in (base / 'app/src/main/java').rglob('*')
                            if p.is_file() and p.suffix in ('.kt', '.java')}
        additive_relatives = {Path(name).relative_to(label + '/app/src/main/java')
                              for name in set(overlays) & ADDITIVE_OVERLAYS
                              if name.startswith(label + '/')}
        assert not source_relatives & additive_relatives, ('additive overlay shadows source', label)
        for relative in sorted(source_relatives | additive_relatives):
            source = base / 'app/src/main/java' / relative
            overlay_name = label + '/app/src/main/java/' + str(relative)
            effective = ROOT / 'overlays' / overlay_name if overlay_name in overlays else source
            text = effective.read_text()
            result = render(label, relative, text, version)
            relocated = Path('com/luckycry/blackearstud') / label / relative.relative_to('com/luckycry/blackearstud')
            if relocated.name == 'BlackEarStudModule.kt':
                relocated = relocated.with_name('BlackEarStudEngine.kt')
            assert str(relocated) not in outputs
            outputs[str(relocated)] = result
            records.append({'source':str(relative),'generated':str(relocated),
                            'sourceSha256':None if relative in additive_relatives else sha(source.read_bytes()),
                            'effectiveSource': str(effective.relative_to(ROOT)),
                            'effectiveSourceSha256':sha(text.encode()),'generatedSha256':sha(result.encode())})
        audit[label] = records
    return outputs, {'version':version,'engines':audit,'preservedStrings':list(PRESERVED_STRINGS)}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=ROOT / 'app/build/generated/source/engines')
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args(); outputs, audit = generated()
    target = args.output.resolve()
    assert target != ROOT and target.name == 'engines'
    if args.check:
        assert target.is_dir()
        existing = {str(p.relative_to(target)) for p in target.rglob('*') if p.is_file()}
        assert existing == set(outputs) | {'GENERATION.json'}, ('generated file set differs', existing ^ set(outputs))
        for relative, text in outputs.items(): assert (target / relative).read_text() == text, relative
        assert json.loads((target / 'GENERATION.json').read_text()) == audit
        print('PASS generated source matches', len(outputs), 'locked engine sources')
        return
    target.mkdir(parents=True, exist_ok=True)
    existing = {str(p.relative_to(target)) for p in target.rglob('*') if p.is_file()}
    assert existing <= set(outputs) | {'GENERATION.json'}, 'unexpected generated files; use a fresh build directory'
    for relative, text in outputs.items():
        path = target / relative; path.parent.mkdir(parents=True, exist_ok=True)
        if not path.exists() or path.read_text() != text: path.write_text(text)
    audit_path = target / 'GENERATION.json'
    audit_text = json.dumps(audit, ensure_ascii=False, indent=2) + '\n'
    if not audit_path.exists() or audit_path.read_text() != audit_text: audit_path.write_text(audit_text)
    print('PASS generated', len(outputs), 'isolated engine sources from reviewed snapshots')

if __name__ == '__main__': main()
