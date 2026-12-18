#!/usr/bin/env python3
"""Run RC17 offline payment regression from a clean complete source extraction.
No Gradle, APK/JNI execution, phone, WeChat, real account/media/message/network or financial operation.
Android/host/task APIs in JVM integration tests are synthetic substitutes.
"""
from pathlib import Path
import argparse, hashlib, json, subprocess, sys
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--json-jar',type=Path,required=True)
p.add_argument('--report',type=Path)
a=p.parse_args();root=Path(__file__).resolve().parents[1];cache=a.cache.resolve();jsonjar=a.json_jar.resolve()
if not cache.is_dir() or not jsonjar.is_file():p.error('Existing Kotlin cache and org.json runtime required')
if a.report and a.report.exists():p.error('--report must be a new file')
manifest=root/'RC17_PRODUCTION_INPUTS.json'
if not manifest.is_file():p.error('RC17_PRODUCTION_INPUTS.json is required')
expected=json.loads(manifest.read_text())
if not isinstance(expected,dict) or len(expected)!=135:p.error('Unexpected RC17 frozen production/build input count')
def fingerprint():
    paths=[q for q in (root/'app/src').rglob('*') if q.is_file()]+[root/'app/build.gradle.kts']
    return {str(q.relative_to(root)):hashlib.sha256(q.read_bytes()).hexdigest() for q in paths}
if fingerprint()!=expected:p.error('Production/build inputs differ from the frozen RC17 candidate')
reference=root/'tests/reference/RedPacketFakePacketCompat.java'
if not reference.is_file():p.error('Fixed MIT reference utility missing')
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
 ('image-result-observer',['verify-payment-image-observer.py','--cache',str(cache)]),
 ('voice-result-observer',['verify-payment-voice-observer.py','--cache',str(cache)]),
 ('voice-runtime-integration',['verify-payment-voice-runtime.py','--cache',str(cache)]),
 ('payment-settings-ui',['verify-payment-settings-ui.py']),
 ('feedback-runtime',['verify-payment-feedback.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('settings-scroll',['verify-payment-scroll.py']),
 ('payment-target-ui',['verify-payment-target-ui.py']),
 ('liquid-bottom-bar',['verify-liquid-bottom-bar.py']),
]
result={'version':'0.6.12-rc17','versionCode':46,'productionInputs':len(expected),'productionUnchanged':False,
        'passed':False,'completeReplication':False,'deviceVerified':False,'financialOperationsRun':False,'suites':[]}
code=0
try:
    for name,args in suites:
        print('\n=== '+name+' (offline, synthetic/substitute/source scope only) ===',flush=True)
        completed=subprocess.run([sys.executable,str(root/'tests'/args[0]),*args[1:]],cwd=root)
        result['suites'].append({'name':name,'exitCode':completed.returncode})
        if completed.returncode!=0:
            code=completed.returncode if completed.returncode>0 else 1
            break
    result['productionUnchanged']=fingerprint()==expected
    result['passed']=code==0 and len(result['suites'])==len(suites) and result['productionUnchanged']
    if not result['passed'] and code==0:code=1
finally:
    if a.report:
        with a.report.open('x',encoding='utf-8') as stream:json.dump(result,stream,ensure_ascii=False,indent=2)
print(json.dumps(result,ensure_ascii=False,indent=2))
print('Offline checks are NOT full replication, actual Android/WeChat execution, media upload/delivery, device or financial validation.')
sys.exit(code)
