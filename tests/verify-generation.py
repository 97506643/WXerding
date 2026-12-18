#!/usr/bin/env python3
"""Verify effective generated source and immutable baselines, including scoped RC32 overlays."""
from pathlib import Path
import collections
import hashlib
import importlib.util
import json
import re
import sys
import tempfile
sys.dont_write_bytecode = True
root = Path(__file__).resolve().parents[1]
meta = json.loads((root / 'engines/BASELINES.json').read_text())
overlays = json.loads((root / 'overlays/MANIFEST.json').read_text())['files']
generated = root / 'app/build/generated/source/engines'
version = re.search(r'versionName\s*=\s*"([^"]+)"', (root / 'app/build.gradle.kts').read_text()).group(1)
count = 0

def ok(value, message):
    global count
    assert value, message
    count += 1

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def literals(text):
    return collections.Counter(re.findall(r'"(?:\\.|[^"\\])*"', text))

for label in ['v8080', 'v8081']:
    base = root / 'engines' / label
    prefix = 'com.luckycry.blackearstud.' + label
    actual = {str(p.relative_to(base)) for folder in ['app/src/main/java', 'tools/wechat-entry']
              for p in (base / folder).rglob('*') if p.suffix in {'.kt', '.java'} and p.is_file()}
    expected = {n for n in meta[label]['files'] if Path(n).suffix in {'.kt', '.java'}
                and (n.startswith('app/src/main/java/') or n.startswith('tools/wechat-entry/'))}
    ok(actual == expected, label + ' exact compiler inputs')
    for name, value in meta[label]['files'].items():
        ok(digest(base / name) == value, label + ' locked baseline ' + name)
    for source in (base / 'app/src/main/java/com/luckycry/blackearstud').rglob('*'):
        if source.suffix not in {'.kt', '.java'}:
            continue
        relative = source.relative_to(base / 'app/src/main/java/com/luckycry/blackearstud')
        target = generated / 'com/luckycry/blackearstud' / label / relative
        if source.name == 'BlackEarStudModule.kt':
            target = target.with_name('BlackEarStudEngine.kt')
        overlay_name = label + '/app/src/main/java/com/luckycry/blackearstud/' + str(relative)
        effective = root / 'overlays' / overlay_name if overlay_name in overlays else source
        if overlay_name in overlays:
            record = overlays[overlay_name]
            ok(digest(source) == record['baselineSha256'], label + ' overlay baseline ' + str(relative))
            ok(digest(effective) == record['sha256'], label + ' overlay effective source ' + str(relative))
        original = effective.read_text()
        text = target.read_text()
        normalized = text.replace(prefix, 'com.luckycry.blackearstud')
        if source.name == 'BlackEarStudModule.kt':
            start = original.index('    @Suppress("DEPRECATION")\n    private fun bootstrap(')
            expected = original[start:].replace('private fun bootstrap(host: Application)', 'override fun bootstrap(host: Application)')
            expected = expected.replace('moduleApplicationInfo.sourceDir', 'api.moduleApplicationInfo.sourceDir')
            expected = expected.replace('assets/wechat-entry/classes.dex', 'assets/wechat-entry/' + label + '/classes.dex')
            after = normalized.index('    @Suppress("DEPRECATION")\n    override fun bootstrap(')
            ok(normalized[after:] == expected, label + ' original bootstrap and feature installation preserved')
            ok('override fun onModuleLoaded' not in text and 'override fun onPackageReady' not in text
               and 'blackearstud.bootstrap' not in text, label + ' no duplicate framework callbacks')
            ok('XposedInterface by api' in text and 'com.luckycry.blackearstud.xposed.HostEngineRuntime' in text,
               label + ' framework delegation')
            continue
        expected = original
        if source.name == 'HostSettingsScreen.kt':
            expected = re.sub(r'黑耳钉 0\.6\.13-rc(?:29|30-8081) · libxposed API 102',
                              '黑耳钉 ' + version + ' · libxposed API 102', original)
        ok(normalized == expected, label + ' effective feature body preserved ' + str(relative))
        before = literals(expected)
        if source.name == 'LiquidGlassMaterials.kt':
            key = '"com.luckycry.blackearstud.xposed.LiquidGlassMaterial33"'
            replacement = '"' + prefix + '.xposed.LiquidGlassMaterial33"'
            before[replacement] += before[key]
            del before[key]
        ok(before == literals(text), label + ' all effective identity/host/storage strings preserved ' + str(relative))
    ok('"com.luckycry.blackearstud.host.BlackEarStudEntry"' in
       (generated / 'com/luckycry/blackearstud' / label / 'xposed/WechatSettingsEntry.kt').read_text(), label + ' row identity')
    ok('"com.luckycry.blackearstud.SettingsBridge"' in
       (generated / 'com/luckycry/blackearstud' / label / 'core/BridgeFailureRules.java').read_text(), label + ' legacy authority')

spec = importlib.util.spec_from_file_location('generator', root / 'tools/generate-engines.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
with tempfile.TemporaryDirectory(prefix='blackear-source-lock-') as temp:
    stage = Path(temp)
    (stage / 'app').mkdir()
    (stage / 'app/build.gradle.kts').write_text('versionName = "' + version + '"')
    info = {}
    for label in ['v8080', 'v8081']:
        base = stage / 'engines' / label
        source = base / 'app/src/main/java/com/luckycry/blackearstud/Fixture.kt'
        source.parent.mkdir(parents=True)
        source.write_text('package com.luckycry.blackearstud\nclass Fixture\n')
        (base / 'tools/wechat-entry').mkdir(parents=True)
        info[label] = {'files': {str(source.relative_to(base)): digest(source)}}
    (stage / 'engines/BASELINES.json').write_text(json.dumps(info))
    (stage / 'overlays').mkdir()
    (stage / 'overlays/MANIFEST.json').write_text(json.dumps({'files': {}}))
    module.ROOT = stage
    ok(len(module.generated()[0]) == 2, 'controlled mutation baseline valid')
    for name in ['engines/v8080/app/src/main/java/com/luckycry/blackearstud/Unlisted.kt',
                 'engines/v8080/tools/wechat-entry/Unlisted.java',
                 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/Unlisted.kt']:
        extra = stage / name
        extra.parent.mkdir(parents=True, exist_ok=True)
        extra.write_text('class Unlisted {}')
        try:
            module.generated()
            raise AssertionError('extra compiler input accepted')
        except AssertionError as error:
            ok('unlisted or missing' in str(error), 'reject unlisted input: ' + name)
        ok(extra.resolve().is_relative_to(stage.resolve()) and extra.name.startswith('Unlisted'), 'disposable mutation path verified')
        extra.unlink()
print('PASS', count, 'baseline/overlay locks, effective source and identity contracts; no device operations')
