#!/usr/bin/env python3
"""Read-only exact host APK declaration/source checks for RC32's native system-tip renderer."""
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
spec = importlib.util.spec_from_file_location('dexdata', ROOT / 'engines/v8081/tests/verify-host81-target-apk.py')
mod = importlib.util.module_from_spec(spec); spec.loader.exec_module(mod)
contracts = json.loads((ROOT / 'tests/group-monitor/host-contracts.json').read_text())
checks = 0

def ok(v, label):
    global checks
    assert v, label
    checks += 1

def normalized(c):
    return {'access':c['access'], 'super':c['super'], 'interfaces':sorted(c['interfaces']),
            'fields':sorted((m['name'],m['type'],m['access']) for m in c['fields']),
            'methods':sorted((m['name'],m['proto'],m['access']) for m in c['methods'])}

results = []
for label, apk in [('v8080', a.apk8080), ('v8081', a.apk8081)]:
    record = contracts[label]
    before = apk.stat()
    ok(hashlib.sha256(apk.read_bytes()).hexdigest() == record['apkSha256'], label + ' exact supplied APK')
    classes = {}
    with zipfile.ZipFile(apk) as z:
        for name in z.namelist():
            if '/' in name or not name.startswith('classes') or not name.endswith('.dex'):
                continue
            for owner, value in mod.Dex(z.read(name)).selected(record['classes']):
                ok(owner not in classes, label + ' uniquely defined class ' + owner)
                classes[owner] = value
    ok(set(classes) == set(record['classes']), label + ' all native declarations exist')
    for owner, c in record['classes'].items():
        ok(normalized(c) == normalized(classes[owner]), label + ' exact type/member/static/access snapshot ' + owner)
    neat = 'Lcom/tencent/neattextview/textview/view/NeatTextView;'
    holder = classes[record['holder']]
    ok(holder['super'] == 'Lcom/tencent/mm/ui/chatting/viewitems/h0;', label + ' exact system holder subtype')
    ok(any(f['name']=='b' and f['type']==neat for f in holder['fields']), label + ' native Neat content field')
    ok(any(f['name']=='c' and f['type']=='Landroid/view/View;' for f in holder['fields']), label + ' system c root instead of convertView')
    ok(any(m['name']+m['proto']==record['bind'] and not m['access']&8 for m in classes[record['leaf']]['methods']), label + ' exact complete system binder')
    ok(classes[neat]['super']=='Landroid/view/View;', label + ' native content is not TextView')
    span = classes['Lcom/tencent/mm/pluginsdk/ui/span/z0;']
    ok(span['super']=='Landroid/text/style/ClickableSpan;', label + ' original native pressable span')
    for signature in ['<init>()V', 'setColor(II)V', 'onClick(Landroid/view/View;)V']:
        ok(any(m['name']+m['proto']==signature and m['access']&1 and not m['access']&8 for m in span['methods']), label + ' exact native span API ' + signature)
    generated = ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label
    runtime = (generated / 'xposed/GroupMonitorRuntime.kt').read_text()
    rules = (generated / 'core/GroupMonitorRules.kt').read_text()
    for token in [record['holder'][1:-1].replace('/','.'), record['leaf'][1:-1].replace('/','.'),
                  'val contentId = ' + hex(record['contentId']), 'getDeclaredField("c")',
                  'getDeclaredField("b")', 'getDeclaredMethod("getWrappedTextView")',
                  'java.lang.Boolean::class.java', 'TextView.BufferType.SPANNABLE, null',
                  'blackearstud.group_monitor.profile_link', 'synchronized(links)',
                  '.putExtra("Contact_Scene", 14)', '.putExtra("CONTACT_INFO_UI_SOURCE", 8)',
                  'getSpanStart(span)', 'getSpanEnd(span)', 'span_not_retained']:
        ok(token in runtime, label + ' effective source contract: ' + token)
    for forbidden in ['LinkMovementMethod','setOnTouchListener','setSpanClickCallback','convertView','rawQuery','execSQL','force_get_contact','Is_RoomOwner']:
        ok(forbidden not in runtime, label + ' no unsupported route/mutation: ' + forbidden)
    ok('private val memberId' not in runtime and 'member.field("d", String::class.java)' in runtime, label + ' preserve protocol username')
    ok('退群了' in rules and '修改群昵称为' in rules and '"wxid_"' not in rules,
       label + ' nickname-only notices preserve raw ID fallback without manufactured prefix')
    ok(apk.stat().st_size == before.st_size and apk.stat().st_mtime_ns == before.st_mtime_ns, label + ' original APK unchanged')
    results.append({'host':label,'nativeClasses':len(classes),'apkSha256':record['apkSha256']})
report = {'passed':True, 'checks':checks,'hosts':results,'deviceVerified':False,
          'scope':'Direct read-only APK declaration and effective source checks. Native method semantics are documented in packaged audit; no ART or business execution.'}
if a.report:
    a.report.write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps(report,indent=2))
