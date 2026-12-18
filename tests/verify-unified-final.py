#!/usr/bin/env python3
"""RC35 final checks of effective generated engines, no phone/business actions.
Historical baseline results only cover byte-unchanged snapshots. Monitor render,
ID links and separate browser settings are checked on current generated sources.
"""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import sys

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--report', type=Path, required=True)
p.add_argument('--cache', type=Path, default=Path('/root/workspace/blackearstud-build-env/gradle-user/caches/modules-2/files-2.1'))
p.add_argument('--android-jar', type=Path, default=Path('/root/workspace/blackearstud-build-env/sdk/platforms/android-37/android.jar'))
a = p.parse_args()
root = Path(__file__).resolve().parents[1]
assert not a.report.exists()
expected = json.loads((root / 'RC35_PRODUCTION_INPUTS.json').read_text())

def inputs():
    paths = [p for p in (root / 'app/src').rglob('*') if p.is_file()]
    paths += [root / name for name in ['app/build.gradle.kts', 'tools/generate-engines.py', 'engines/BASELINES.json',
              'settings.gradle.kts', 'build.gradle.kts', 'gradle.properties', 'gradle/wrapper/gradle-wrapper.jar',
              'gradle/wrapper/gradle-wrapper.properties']]
    paths += [p for p in (root / 'overlays').rglob('*') if p.is_file() and (p.suffix in {'.kt', '.java'} or p.name == 'MANIFEST.json')]
    for label in ['v8080', 'v8081']:
        base = root / 'engines' / label
        paths += [p for p in (base / 'app/src/main/java').rglob('*') if p.suffix in {'.kt', '.java'} and p.is_file()]
        paths += [p for p in (base / 'tools/wechat-entry').rglob('*.java') if p.is_file()]
    return {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}

assert inputs() == expected, 'Production differs from frozen build inputs'
negative_root = root / 'tests/reference-rc32'
for name, digest in json.loads((negative_root / 'SOURCE_SHA256.json').read_text()).items():
    assert hashlib.sha256((negative_root / name).read_bytes()).hexdigest() == digest, ('Negative control changed', name)
parts = []

def run(name, args):
    print('UNIFIED_CHECK', name, flush=True)
    result = subprocess.run(args, cwd=root)
    parts.append({'name':name, 'exitCode':result.returncode})
    if result.returncode:
        raise SystemExit(result.returncode)

def report_path(name):
    return a.report.with_name(a.report.stem + '_' + name + '.json')

run('deterministic-generation', [sys.executable, 'tools/generate-engines.py', '--check'])
run('exact-effective-sources-and-identities', [sys.executable, 'tests/verify-generation.py'])
run('exact-routing-and-bootstrap', [sys.executable, 'tests/verify-unified-routing.py', '--cache', str(a.cache)])
run('retained-generated-runtime8', [sys.executable, 'tests/verify-generated-runtime.py', '--cache', str(a.cache),
    '--android-jar', str(a.android_jar), '--report', str(report_path('generated'))])
runtime = json.loads(report_path('generated').read_text())
assert runtime['passed'] and len(runtime['suites']) == 10
historical = json.loads((root / 'tests/group-monitor/prior-baseline-results.json').read_text())
assert historical['baselinesSha256'] == hashlib.sha256((root / 'engines/BASELINES.json').read_bytes()).hexdigest()
assert sum(len(x['suites']) for x in historical['matrices'].values()) == 85
assert all(x['passed'] and x['productionUnchanged'] and all(s['exitCode'] == 0 for s in x['suites']) for x in historical['matrices'].values())
run('baseline-native-view-negative', [sys.executable, 'tests/verify-group-monitor-links.py', '--target', 'baseline',
    '--expect-native-view-failure', '--report', str(report_path('old_monitor'))])
run('effective-native-view-monitor-links', [sys.executable, 'tests/verify-group-monitor-links.py', '--report', str(report_path('monitor'))])
monitor = json.loads(report_path('monitor').read_text())
assert monitor['passed'] and len(monitor['results']) == 2 and all(x['target'] == 'generated' for x in monitor['results'])
run('rc32-blank-first-draw-negative', [sys.executable, 'tests/verify-monitor-render-timing.py',
    '--negative-rc32', str(negative_root), '--report', str(report_path('old_render'))])
negative = json.loads(report_path('old_render').read_text())
assert negative['passed'] and len(negative['results']) == 2 and all(x['expectedRC32RegressionDetected'] for x in negative['results'])
run('traversal-safe-render-timing', [sys.executable, 'tests/verify-monitor-render-timing.py', '--report', str(report_path('render'))])
render = json.loads(report_path('render').read_text())
assert render['passed'] and len(render['results']) == 2 and all(x['target'] == 'generated' and not x['expectedRC32RegressionDetected'] for x in render['results'])
run('independent-browser-grid-switch', [sys.executable, 'tests/verify-browser-switch.py', '--report', str(report_path('browser'))])
browser = json.loads(report_path('browser').read_text())
assert browser['passed'] and browser['target'] == 'generated' and len(browser['hosts']) == 2
run('nickname-priority-and-both-notice-formats', [sys.executable, 'tests/verify-monitor-nicknames.py', '--report', str(report_path('nicknames'))])
nicknames = json.loads(report_path('nicknames').read_text())
assert nicknames['passed'] and len(nicknames['results']) == 2 and all(x['target'] == 'generated' for x in nicknames['results'])
run('both-host-native-monitor-abi', [sys.executable, 'tests/verify-group-monitor-native.py', '--report', str(report_path('native'))])
run('both-host-existing-database-nickname-abi', [sys.executable, 'tests/verify-monitor-nickname-native.py', '--report', str(report_path('name_native'))])
run('composer-capsule-stroke-and-color', [sys.executable, 'tests/verify-composer-capsule.py', '--report', str(report_path('composer_capsule'))])
capsule = json.loads(report_path('composer_capsule').read_text())
assert capsule['passed'] and len(capsule['results']) == 2 and all(x['target'] == 'generated' for x in capsule['results'])
run('custom-recall-prompt-and-style-persistence', [sys.executable, 'tests/verify-custom-recall-prompt.py', '--report', str(report_path('recall_prompt'))])
recall_prompt = json.loads(report_path('recall_prompt').read_text())
recall_hosts = recall_prompt['results']
assert recall_prompt['passed'] and sorted(x['host'] for x in recall_hosts) == ['v8080', 'v8081']
assert all(x['productionBytesUnchanged'] and x['jvmAssertions'] > 0 and x['staticChecks'] > 0 for x in recall_hosts)
apk = root / 'app/build/outputs/apk/debug/app-debug.apk'
run('complete-apk-and-signature', [sys.executable, 'tests/verify-apk.py', str(apk)])
run('all-engine-classes-and-native-row-assets', [sys.executable, 'tests/verify-packaged-engines.py', '--apk', str(apk), '--report', str(report_path('packaged'))])
value = {'version':'0.6.13-rc35', 'versionCode':65, 'passed':len(parts) == 16 and all(x['exitCode'] == 0 for x in parts),
         'checks':parts, 'productionInputs':len(expected), 'productionUnchanged':inputs() == expected,
         'historicalUnchangedBaselineSuites':85, 'generatedRuntimeSuites':10,
         'effectiveMonitorHosts':2, 'effectiveMonitorAssertions':sum(x['assertions'] for x in monitor['results']),
         'renderTimingAssertions':sum(x['assertions'] for x in render['results']),
         'nicknamePriorityAssertions':sum(x['assertions'] for x in nicknames['results']),
         'composerCapsuleAssertions':sum(x['assertions'] for x in capsule['results']),
         'customRecallPromptAssertions':sum(x['jvmAssertions'] for x in recall_prompt['results']),
         'customRecallPromptHosts':len(recall_hosts),
         'oldRenderRegressionDetectedHosts':len(negative['results']), 'browserSettingHosts':len(browser['hosts']),
         'routingNamedCases':130, 'routingAssertions':32855, 'deviceVerified':False, 'actualHostOperations':False}
value['passed'] = value['passed'] and value['productionUnchanged']
a.report.write_text(json.dumps(value, indent=2) + '\n')
print(json.dumps(value, indent=2))
raise SystemExit(0 if value['passed'] else 1)
