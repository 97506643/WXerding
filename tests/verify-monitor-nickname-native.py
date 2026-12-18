#!/usr/bin/env python3
"""Read-only APK declaration and closed local nickname lookup contract checks."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import sys
import zipfile
sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--report', type=Path)
p.add_argument('--apk8080', type=Path, default=Path('/root/workspace/reverse8080/weixin8080android3220_arm64.apk'))
p.add_argument('--apk8081', type=Path, default=Path('/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk'))
a = p.parse_args()
spec = importlib.util.spec_from_file_location('native_dex', ROOT / 'engines/v8081/tests/verify-host81-target-apk.py')
mod = importlib.util.module_from_spec(spec); spec.loader.exec_module(mod)
contracts = json.loads((ROOT / 'tests/group-monitor/nickname-host-contracts.json').read_text())
checks = 0

def ok(value, why):
    global checks
    assert value, why
    checks += 1

def norm(c):
    return {'access':c['access'], 'super':c['super'], 'interfaces':sorted(c['interfaces']),
            'fields':sorted((f['name'], f['type'], f['access']) for f in c['fields']),
            'methods':sorted((m['name'], m['proto'], m['access']) for m in c['methods'])}

hosts = []
for label, apk, manager, database, method, prefix in [
    ('v8080', a.apk8080, 'Lcom/tencent/mm/storage/b3;', 'Lgg5/k0;', 'B', 'ai5'),
    ('v8081', a.apk8081, 'Lcom/tencent/mm/storage/c3;', 'Lel5/k0;', 'C', 'ym5')]:
    before = apk.stat(); record = contracts[label]
    ok(hashlib.sha256(apk.read_bytes()).hexdigest() == record['apkSha256'], label + ' exact host APK')
    classes = {}
    with zipfile.ZipFile(apk) as z:
        for name in z.namelist():
            if '/' not in name and name.startswith('classes') and name.endswith('.dex'):
                for owner, value in mod.Dex(z.read(name)).selected(record['classes']):
                    ok(owner not in classes, label + ' unique class ' + owner); classes[owner] = value
    ok(set(classes) == set(record['classes']), label + ' all nickname ABI classes')
    for owner, c in record['classes'].items():
        ok(norm(c) == norm(classes[owner]), label + ' exact native definition ' + owner)
    ok(any(f['name'] == 'd' and f['type'] == database and f['access'] & 17 == 17 and not f['access'] & 8
           for f in classes[manager]['fields']), label + ' existing room manager final database field')
    proto = '(Ljava/lang/String;[Ljava/lang/String;)Landroid/database/Cursor;'
    ok(any(m['name'] == method and m['proto'] == proto and m['access'] & 1 and not m['access'] & 8
           for m in classes[database]['methods']), label + ' exact two-argument query interface')
    for name in ['d0', 'b0']:
        ok(any(m['name'] == method and m['proto'] == proto and m['access'] & 1 and not m['access'] & 8
               for m in classes['L' + prefix + '/' + name + ';']['methods']), label + ' audited wrapper query ' + name)
    generated = ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label
    runtime = (generated / 'xposed/GroupMonitorRuntime.kt').read_text()
    rules = (generated / 'core/GroupMonitorRules.kt').read_text()
    adapter = runtime[runtime.index('private inner class NativeNames('):runtime.index('    private class Native(')]
    for token in ['SELECT username,nickname FROM rcontact WHERE username=? LIMIT 2', 'arrayOf(member)',
                  'getType(username) != Cursor.FIELD_TYPE_STRING', 'getType(nickname) != Cursor.FIELD_TYPE_STRING',
                  'cursor.getString(username) != member', 'if (cursor.moveToNext()) return null',
                  'finally { cursor.close() }', 'Modifier.isFinal(modifiers)', 'check(!mainThread())',
                  '"' + prefix + '.d0"', '"' + prefix + '.b0"']:
        ok(token in adapter, label + ' closed lookup source contract ' + token)
    for forbidden in ['locator', 'Fj', 'Sj', 'field_alias', 'conRemark', 'newInstance', 'execSQL', 'UPDATE ', 'ALTER ', 'force_get', 'ContactInfoUI']:
        ok(forbidden not in adapter, label + ' no name-path initialization/fetch/mutation ' + forbidden)
    for token in ['captureNativeNames(chain.thisObject, account, generation)', 'nameLookupCurrent(',
                  'namesContextCurrent(context)', 'GroupMonitorRules.isMonitorText', 'GroupMonitorRules.needsPersonalName',
                  'renderedStart', 'renderedEnd', 'label.isAttachedToWindow && label.isShown']:
        ok(token in runtime, label + ' guarded nickname upgrade ' + token)
    for token in ['private fun escapeName', 'private fun canonicalName', '修改群昵称为', '退群了', 'repeatsRealMember']:
        ok(token in rules, label + ' canonical nickname-only presentation ' + token)
    ok('private const val KEY = "group_member_monitor_enabled"' in runtime, label + ' original feature key')
    ok(apk.stat().st_size == before.st_size and apk.stat().st_mtime_ns == before.st_mtime_ns, label + ' host file unchanged')
    hosts.append({'host':label, 'apkSha256':record['apkSha256'], 'classes':len(classes)})
report = {'passed':True, 'checks':checks, 'hosts':hosts, 'deviceVerified':False,
          'scope':'Pinned APK declarations and effective source. Success-path query method evidence is packaged separately; no real contact/database/ART execution.'}
if a.report:
    a.report.write_text(json.dumps(report, indent=2) + '\n')
print(json.dumps(report, indent=2))
