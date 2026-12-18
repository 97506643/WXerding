#!/usr/bin/env python3
"""Verify scoped host ABI snapshots directly against supplied 18-DEX APK, read-only.
Only DEX declarations are parsed; code is never loaded/executed, APK never installed.
"""
from pathlib import Path
import argparse, hashlib, json, re, struct, zipfile

class Dex:
    def __init__(self,data):
        self.d=data
        assert data[:4]==b'dex\n'
        self.u=lambda o:struct.unpack_from('<I',data,o)[0]
        self.h=lambda o:struct.unpack_from('<H',data,o)[0]
        ns,so,nt,to,np,po,nf,fo,nm,mo,self.nc,self.co=struct.unpack_from('<12I',data,56)
        self.strings=[]
        for i in range(ns):
            p=self.u(so+4*i);_,p=self.uleb(p);e=data.index(0,p)
            self.strings.append(data[p:e].decode('utf-8','replace'))
        self.types=[self.strings[self.u(to+4*i)] for i in range(nt)]
        self.protos=[]
        for i in range(np):
            _,rt,off=struct.unpack_from('<III',data,po+12*i)
            ps=[] if not off else [self.types[self.h(off+4+2*k)] for k in range(self.u(off))]
            self.protos.append('('+''.join(ps)+')'+self.types[rt])
        self.fields=[]
        for i in range(nf):
            c,t,n=struct.unpack_from('<HHI',data,fo+8*i)
            self.fields.append((self.types[c],self.strings[n],self.types[t]))
        self.methods=[]
        for i in range(nm):
            c,p,n=struct.unpack_from('<HHI',data,mo+8*i)
            self.methods.append((self.types[c],self.strings[n],self.protos[p]))
    def uleb(self,p):
        v=0;s=0
        while True:
            b=self.d[p];p+=1;v|=(b&127)<<s
            if b&128==0:return v,p
            s+=7;assert s<35
    def selected(self,targets):
        for i in range(self.nc):
            c,acc,sup,interfaces,src,ann,cd,sv=struct.unpack_from('<8I',self.d,self.co+32*i)
            owner=self.types[c]
            if owner not in targets:continue
            fs=[];ms=[]
            if cd:
                p=cd;counts=[]
                for _ in range(4):v,p=self.uleb(p);counts.append(v)
                for count in counts[:2]:
                    idx=0
                    for _ in range(count):
                        v,p=self.uleb(p);idx+=v;a,p=self.uleb(p)
                        decl,n,t=self.fields[idx];assert decl==owner
                        fs.append({'name':n,'type':t,'access':a})
                for count in counts[2:]:
                    idx=0
                    for _ in range(count):
                        v,p=self.uleb(p);idx+=v;a,p=self.uleb(p);off,p=self.uleb(p)
                        decl,n,t=self.methods[idx];assert decl==owner
                        ms.append({'name':n,'proto':t,'access':a})
            ints=[] if not interfaces else [self.types[self.h(interfaces+4+2*k)] for k in range(self.u(interfaces))]
            yield owner,{'access':acc,'super':None if sup==0xffffffff else self.types[sup],'interfaces':ints,'fields':fs,'methods':ms}

def normalized(c):
    return {'access':c['access'],'super':c['super'],'interfaces':sorted(c['interfaces']),
            'fields':sorted((m['name'],m['type'],m['access']) for m in c['fields']),
            'methods':sorted((m['name'],m['proto'],m['access']) for m in c['methods'])}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--apk',type=Path,default=Path('/sdcard/Download/QuarkDownloads/weixin8081android3240_0x28005130_arm64.apk'))
    p.add_argument('--report',type=Path)
    a=p.parse_args();r=Path(__file__).resolve().parents[1];expected={};files=[]
    for file in sorted((r/'tests/host81').glob('*metadata.json')):
        v=json.loads(file.read_text());classes=v.get('classes',v)
        assert isinstance(classes,dict) and all(k.startswith('L') and k.endswith(';') for k in classes),file
        for owner,c in classes.items():
            assert owner.startswith('L') and owner.endswith(';'),owner
            if owner in expected:assert normalized(c)==normalized(expected[owner]),('conflicting snapshots',owner)
            expected[owner]=c
        files.append(file.name)
    assert len(files)>=3 and len(expected)>100,('incomplete scoped manifests',files,len(expected))
    before=a.apk.stat();h=hashlib.sha256()
    with a.apk.open('rb') as f:
        for chunk in iter(lambda:f.read(1024*1024),b''):h.update(chunk)
    digest=h.hexdigest()
    assert digest=='60d653e1ab015a9f7a186771fcde6f9dfaccb20ef0de7f38bc7a917d157d83db','wrong host APK'
    actual={};dex_entries=[]
    with zipfile.ZipFile(a.apk) as z:
        for n in z.namelist():
            if not re.fullmatch(r'classes\d*\.dex',n):continue
            dex_entries.append(n)
            for owner,c in Dex(z.read(n)).selected(expected):
                assert owner not in actual,('duplicate definition',owner)
                actual[owner]=c
    assert len(dex_entries)==18
    assert set(actual)==set(expected),('missing classes',sorted(set(expected)-set(actual)))
    for owner,c in expected.items():assert normalized(c)==normalized(actual[owner]),('target snapshot mismatch',owner)
    after=a.apk.stat();assert (before.st_size,before.st_mtime_ns)==(after.st_size,after.st_mtime_ns)
    result={'passed':True,'hostApkSha256':digest,'dexEntries':len(dex_entries),'scopedClasses':len(actual),
            'methods':sum(len(c['methods']) for c in actual.values()),'fields':sum(len(c['fields']) for c in actual.values()),
            'snapshots':files,'apkModified':False,'apkInstalled':False,'deviceVerified':False,
            'scope':'DEX declarations only; method bodies, ART hooks and business behavior not executed'}
    if a.report:a.report.write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps(result,indent=2))
if __name__=='__main__':main()
