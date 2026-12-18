#!/usr/bin/env python3
"""Run both immutable reviewed engine regression matrices; no device operations."""
from pathlib import Path
import argparse, hashlib, json, subprocess, sys
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--json-jar',type=Path,required=True)
p.add_argument('--report',type=Path,required=True)
a=p.parse_args();root=Path(__file__).resolve().parents[1];meta=json.loads((root/'engines/BASELINES.json').read_text())
assert not a.report.exists()
reports=[]
for label,runner in [('v8080','verify-payment-final-rc29.py'),('v8081','verify-payment-final-rc30.py')]:
 base=root/'engines'/label
 def check():
  for name,h in meta[label]['files'].items():assert hashlib.sha256((base/name).read_bytes()).hexdigest()==h,(label,name)
 check()
 report=a.report.with_name(a.report.stem+'_'+label+'.json');assert not report.exists()
 result=subprocess.run([sys.executable,str(base/'tests'/runner),'--cache',str(a.cache),
  '--json-jar',str(a.json_jar),'--report',str(report)],cwd=base)
 if result.returncode:raise SystemExit(result.returncode)
 check();v=json.loads(report.read_text());assert v['passed'] and v['productionUnchanged']
 reports.append({'engine':label,'suites':len(v['suites']),'report':report.name,'passed':True})
value={'passed':True,'matrices':reports,'totalSuites':sum(x['suites'] for x in reports),
       'snapshotsUnchanged':True,'deviceVerified':False}
a.report.write_text(json.dumps(value,indent=2)+'\n');print(json.dumps(value,indent=2))
