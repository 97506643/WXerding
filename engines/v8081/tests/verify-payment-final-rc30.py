#!/usr/bin/env python3
"""RC30 frozen offline regressions. No actual WeChat/device/network/call/send/payment operations."""
from pathlib import Path
import argparse,hashlib,json,subprocess,sys
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True);p.add_argument('--json-jar',type=Path,required=True);p.add_argument('--report',type=Path)
p.add_argument('--reverse',type=Path,default=Path('/root/workspace/reverse8080'))
p.add_argument('--android-jar',type=Path,default=Path('/root/workspace/blackearstud-build-env/sdk/platforms/android-37/android.jar'))
p.add_argument('--api-jar',type=Path,default=Path('/root/workspace/blackearstud-build-env/gradle-user/caches/9.7.1/transforms/20af241e5d13b2b8630037261a56f145/transformed/api-102.0.0-api.jar'))
a=p.parse_args();root=Path(__file__).resolve().parents[1];cache=a.cache.resolve();jsonjar=a.json_jar.resolve()
if not cache.is_dir() or not jsonjar.is_file():p.error('Existing Kotlin cache and org.json runtime required')
if a.report and a.report.exists():p.error('--report must be new')
manifest=root/'RC30_PRODUCTION_INPUTS.json'
if not manifest.is_file():p.error('RC30_PRODUCTION_INPUTS.json required')
expected=json.loads(manifest.read_text())
if not isinstance(expected,dict) or len(expected)!=158:p.error('Unexpected RC30 frozen inputs')
def fingerprint():return {str(q.relative_to(root)):hashlib.sha256(q.read_bytes()).hexdigest() for q in [*[x for x in (root/'app/src').rglob('*') if x.is_file()],root/'app/build.gradle.kts',*[x for x in (root/'tools/wechat-entry').rglob('*.java') if x.is_file()]]}
if fingerprint()!=expected:p.error('RC30 production inputs differ from frozen manifest')
ref=root/'tests/reference/RedPacketFakePacketCompat.java'
suites=[
 ('models-and-formats',['verify-payment-settings.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('audio-decode-substitutes',['verify-payment-audio-decode.py','--cache',str(cache)]),
 ('xml-runtime-substitutes',['verify-payment-xml-runtime.py','--cache',str(cache)]),
 ('favorite-runtime-substitutes',['verify-payment-favorite-runtime.py','--cache',str(cache)]),
 ('gift-runtime-substitutes',['verify-payment-gift-runtime.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('amr-encoder-substitutes',['verify-payment-amr-encoder.py','--cache',str(cache)]),
 ('confirmed-settings-substitutes',['verify-local-settings.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('reference-compatibility-data',['verify-hchat-fake-compat-reference.py','--reference',str(ref)]),
 ('payment-source-structure',['verify-payment-port.py']),('project-source-metadata',['verify-project.py']),
 ('settings-source-boundaries',['verify-host-settings-source.py']),('switch-source-composition',['verify-settings-switch-library.py']),
 ('image-result-observer',['verify-payment-image-observer.py','--cache',str(cache)]),
 ('voice-result-observer',['verify-payment-voice-observer.py','--cache',str(cache)]),
 ('voice-runtime-integration',['verify-payment-voice-runtime.py','--cache',str(cache)]),
 ('payment-settings-ui',['verify-payment-settings-ui.py']),
 ('feedback-runtime',['verify-payment-feedback.py','--cache',str(cache),'--json-jar',str(jsonjar)]),
 ('settings-scroll',['verify-payment-scroll.py']),('payment-target-ui',['verify-payment-target-ui.py']),
 ('liquid-bottom-bar',['verify-liquid-bottom-bar.py']),('lens-motion',['verify-liquid-lens-motion.py','--cache',str(cache)]),
 ('lens-drawable',['verify-liquid-lens-drawable.py','--cache',str(cache)]),
 ('lens-region',['verify-liquid-lens-region.py','--cache',str(cache)]),
 ('backdrop-sampler',['verify-liquid-backdrop-sampler.py','--cache',str(cache)]),
 ('liquid-material',['verify-liquid-material.py','--cache',str(cache)]),
 ('chat-quick-source',['verify-chat-quick-bar.py']),
 ('chat-quick-runtime',['verify-chat-quick-runtime.py','--cache',str(cache)]),
 ('pinned-composer-layout',['verify-chat-composer-dex.py','--reverse',str(a.reverse)]),
 ('chat-editor-ui',['verify-chat-quick-editor-ui.py','--cache',str(cache),'--android-jar',str(a.android_jar)]),
 ('chat-capsule-ui',['verify-chat-quick-chip-ui.py','--cache',str(cache),'--android-jar',str(a.android_jar)]),
 ('chat-direct-actions',['verify-chat-direct-actions.py','--cache',str(cache)]),
 ('pinned-chat-picker-targets',['verify-chat-entry-targets.py','--reverse',str(a.reverse)]),
 ('group-monitor-profile-links',['verify-group-monitor.py','--cache',str(cache)]),
 ('message-time-spacing-form',['verify-time-ui.py','--cache',str(cache),'--android-jar',str(a.android_jar)]),
 ('message-time-spacing-extreme-layout',['verify-chat-row.py','--cache',str(cache),'--android-jar',str(a.android_jar),'--api-jar',str(a.api_jar)]),
 ('host-navigation-scroll-restoration',['verify-host-navigation-scroll.py','--cache',str(cache)]),
 ('full-browser-chooser-jd-first',['verify-browser-chooser.py','--cache',str(cache),'--android-jar',str(a.android_jar),'--api-jar',str(a.api_jar),'--reverse',str(a.reverse)]),
 ('feature-option-conversion',['verify-feature-options.py','--cache',str(cache)]),
 ('web-menu-jd-display-map',['verify-web-menu.py','--cache',str(cache),'--android-jar',str(a.android_jar),'--api-jar',str(a.api_jar)]),
 ('web-menu-copy-link-display-map',['verify-web-menu-lower.py','--cache',str(cache),'--android-jar',str(a.android_jar),'--api-jar',str(a.api_jar)]),
 ('target-nonpayment-abi',['verify-host81-nonpayment.py']),
 ('target-parent-chat-settings-abi',['verify-host81-parent-bindings.py']),
 ('target-payment-abi',['verify-host81-payment.py']),
 ('target-apk-direct-declarations',['verify-host81-target-apk.py'])]
assert len(suites)==44,len(suites)
result={'version':'0.6.13-rc30-8081','versionCode':60,'productionInputs':len(expected),'productionUnchanged':False,'passed':False,'deviceVerified':False,'financialOperationsRun':False,'callsSendsOrBrowserLaunches':False,'suites':[]};code=0
for name,args in suites:
 print('\n=== '+name+' (offline substitutes/source static only) ===',flush=True)
 run=subprocess.run([sys.executable,str(root/'tests'/args[0]),*args[1:]],cwd=root)
 result['suites'].append({'name':name,'exitCode':run.returncode})
 if run.returncode:code=run.returncode if run.returncode>0 else 1;break
result['productionUnchanged']=fingerprint()==expected
result['passed']=not code and len(result['suites'])==len(suites) and result['productionUnchanged']
if a.report:
 with a.report.open('x',encoding='utf-8') as f:json.dump(result,f,ensure_ascii=False,indent=2)
print(json.dumps(result,ensure_ascii=False,indent=2));print('No device/render/network/call/send/payment/browser choice validation implied.')
sys.exit(0 if result['passed'] else code or 1)
