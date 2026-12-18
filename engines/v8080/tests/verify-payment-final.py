#!/usr/bin/env python3
"""Run the RC9 offline payment suites from a clean source extraction.
Does not invoke Gradle, install/run APKs, load JNI, contact WeChat, or operate accounts/finances.
All Android/host/task/sender APIs in runtime suites are generated JVM substitutes.
Requires a local JDK, cached Kotlin dependencies, and the actual org.json runtime jar.
"""
from pathlib import Path
import argparse, hashlib, json, subprocess, sys

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True,help='Existing Kotlin modules-2/files-2.1 cache')
p.add_argument('--json-jar',type=Path,required=True,help='Actual org.json:json:20250517 jar')
p.add_argument('--report',type=Path,help='Optional NEW JSON result file; existing files are never overwritten')
a=p.parse_args();root=Path(__file__).resolve().parents[1]
cache=a.cache.resolve();jsonjar=a.json_jar.resolve()
if not cache.is_dir() or not jsonjar.is_file():p.error('Existing local compiler cache and org.json runtime are required')
if a.report and a.report.exists():p.error('--report must not overwrite an existing file')
manifest=root/'RC9_PRODUCTION_INPUTS.json'
if not manifest.is_file():p.error('Use the consolidated RC9 source containing RC9_PRODUCTION_INPUTS.json')
expected=json.loads(manifest.read_text())
if not isinstance(expected,dict) or len(expected)!=132:p.error('Unexpected RC9 production input manifest')
def fingerprint():
    paths=[q for q in (root/'app/src').rglob('*') if q.is_file()]+[root/'app/build.gradle.kts']
    return {str(q.relative_to(root)):hashlib.sha256(q.read_bytes()).hexdigest() for q in paths}
if fingerprint()!=expected:p.error('Production inputs differ from the signed RC9 candidate; do not call this the unchanged RC9 regression')
reference=root/'tests/reference/RedPacketFakePacketCompat.java'
if not reference.is_file():p.error('The fixed MIT reference utility must be present under tests/reference')
python=sys.executable
suites=[
 ('models-and-formats',['verify-payment-settings.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('audio-decode-substitutes',['verify-payment-audio-decode.py','--cache',str(cache)]),
 ('xml-runtime-substitutes',['verify-payment-xml-runtime.py','--cache',str(cache)]),
 ('favorite-runtime-substitutes',['verify-payment-favorite-runtime.py','--cache',str(cache)]),
 ('gift-runtime-substitutes',['verify-payment-gift-runtime.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('amr-encoder-substitutes',['verify-payment-amr-encoder.py','--cache',str(cache)]),
 ('confirmed-settings-substitutes',['verify-local-settings.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('reference-compatibility-data',['verify-hchat-fake-compat-reference.py','--reference',str(reference)]),
 ('payment-source-structure',['verify-payment-port.py']),
 ('project-source-metadata',['verify-project.py']),
 ('settings-source-boundaries',['verify-host-settings-source.py']),
 ('switch-source-composition',['verify-settings-switch-library.py']),
]
result={'version':'0.6.11-rc9','productionInputs':len(expected),'productionUnchanged':False,
        'passed':False,'completeReplication':False,'deviceVerified':False,'financialOperationsRun':False,'suites':[]}
exit_code=0
try:
    for name,args in suites:
        print('\n=== '+name+' (offline, synthetic/substitute/source scope only) ===',flush=True)
        completed=subprocess.run([python,str(root/'tests'/args[0]),*args[1:]],cwd=root)
        result['suites'].append({'name':name,'exitCode':completed.returncode})
        if completed.returncode!=0:
            exit_code=completed.returncode if completed.returncode>0 else 1
            break
    result['productionUnchanged']=fingerprint()==expected
    result['passed']=exit_code==0 and len(result['suites'])==len(suites) and result['productionUnchanged']
    if not result['passed'] and exit_code==0:exit_code=1
finally:
    if a.report:
        with a.report.open('x',encoding='utf-8') as stream:json.dump(result,stream,ensure_ascii=False,indent=2)
print(json.dumps(result,ensure_ascii=False,indent=2))
print('Offline checks are NOT full replication, actual Android/WeChat execution or device/financial validation.')
sys.exit(exit_code)
