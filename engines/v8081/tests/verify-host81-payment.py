#!/usr/bin/env python3
"""Check frozen payment bindings against independent 8.0.81 declarations and source.
Offline only: never loads host code or executes Android/business operations.
"""
import argparse, hashlib, json, pathlib, re

ROOT = pathlib.Path(__file__).resolve().parents[1]
SNAPSHOT = ROOT/'tests/host81'

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--report',type=pathlib.Path)
    args=p.parse_args()
    manifest=json.loads((SNAPSHOT/'payment-bindings.json').read_text())
    metadata=json.loads((SNAPSHOT/'metadata.json').read_text())['classes']
    failures=[];count=0
    payment=ROOT/'app/src/main/java/com/luckycry/blackearstud/payment'
    for row in manifest['bindings']:
        owner=row['ownerNew'];section=row['section'];target=row['new']
        def key(m):return m['name']+(':'+m['type'] if section=='fields' else m['proto'])
        members=[m for m in metadata.get(owner,{}).get(section,[]) if key(m)==target]
        if len(members)!=1:failures.append(f'{owner}->{target}: declaration absent or ambiguous');continue
        member=members[0]
        if member['access']!=row['targetAccess']:failures.append(f'{owner}->{target}: access flags changed')
        if (member['access']&15)!=(row['oldAccess']&15):failures.append(f'{owner}->{target}: visibility/static incompatible')
        source=(payment/row['file']).read_text()
        expression=row.get('expectedSourceExpression') or row.get('sourceNeedle')
        if expression and expression not in source:failures.append(f'{row["file"]}: expected binding expression absent: {expression}')
        count+=1
    for name,expected in manifest['sourceHashes'].items():
        actual=hashlib.sha256((payment/name).read_bytes()).hexdigest()
        if actual!=expected:failures.append(name+': payment frozen source changed; refresh evidence intentionally')
    result=dict(passed=not failures,bindingCount=count,classCount=len(metadata),
        parserDirectBindings=manifest['parserDirectBindings'],explicitDynamicBindings=manifest['explicitDynamicBindings'],
        parserHandledSites=manifest['parserHandledSites'],unresolved=manifest['unresolved'],failures=failures,
        scope='Declared owner/prototype/type/access/static plus frozen payment source; offline substitutes only')
    if args.report:args.report.write_text(json.dumps(result,indent=2))
    print(json.dumps(result,indent=2))
    raise SystemExit(0 if result['passed'] else 1)

if __name__=='__main__':main()
