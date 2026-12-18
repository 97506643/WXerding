#!/usr/bin/env python3
"""Offline pinned 8.0.80/3220 record-date source/guard ABI and rejected fallback evidence.
Does not execute WeChat code, open user DBs, or use network/device tools.
"""
from pathlib import Path
import argparse,hashlib,subprocess
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--reverse',type=Path,required=True);p.add_argument('--evidence-dir',type=Path);a=p.parse_args();reverse=a.reverse.resolve();apk=reverse/'weixin8080android3220_arm64.apk';checks=0
folder=a.evidence_dir.resolve() if a.evidence_dir else None
if folder:
 assert folder.parent==Path('/tmp') and folder.name.startswith('blackearstud-058-');folder.mkdir(exist_ok=True)
def check(v,s):
 global checks
 assert v,s
 checks+=1
def save(name,t):
 if folder:
  f=folder/name
  if f.exists():assert f.read_text()==t,('immutable evidence differs',name)
  else:f.write_text(t)
hash=hashlib.sha256()
with apk.open('rb') as f:
 for b in iter(lambda:f.read(1024*1024),b''):hash.update(b)
check(hash.hexdigest()=='024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152','pinned official APK')
def run(*v):
 p=subprocess.run([str(reverse/'dexsql'),*v],cwd=reverse,text=True,capture_output=True)
 if p.returncode:raise RuntimeError(f'dexsql exit={p.returncode}: {p.stderr}')
 return p.stdout
def q(sql):return run('query-cache','--cache-file',str(reverse/'cache/cache.dxc2'),'--sql',sql)
def rows(t):return [[x.strip() for x in l.split('|')[1:-1]] for l in t.splitlines() if l.startswith('|')][1:]
def method(label,fid,desc):
 defs=q("SELECT file_id,descriptor,access_flags FROM methods WHERE access_flags IS NOT NULL AND descriptor='"+desc+"'");r=rows(defs)
 check(len(r)==1 and r[0][0]==str(fid),'unique real definition '+label);save(label+'.definition.txt',defs)
 text=run('decode','--input',str(apk),'--file-id',str(fid),'--method',desc);check('descriptor="'+desc+'"' in text,'exact decode '+label);save(label+'.smali',text);return text
service=method('account-service',4,'Lzp0/j1;->v(Ljava/lang/Class;)Leq0/a;')
store=method('contact-storage',2,'Lcom/tencent/mm/plugin/messenger/foundation/h2;->Fj()Lcom/tencent/mm/storage/k4;')
query=method('database-read-interface',4,'Lgg5/k0;->B(Ljava/lang/String;[Ljava/lang/String;)Landroid/database/Cursor;')
base=method('base-contact-table',2,'Llm/f2;-><clinit>()V')
sync=method('sync-createTime-writer',2,'Lcom/tencent/mm/plugin/messenger/foundation/v$$g;->a(Lcom/tencent/mm/storage/z3;)V')
proto=method('sync-proto-field-name',2,'Lgd5/rw4;->toJSON()Ljava/lang/Object;')
scalar=method('record-time-native-scalar',12,'Ldi5/d;->c(Ljava/lang/String;)J')
fallback=method('native-mixed-add-time',2,'Ljf0/o2;->b(Ljava/lang/String;)J')
sayhi=method('unreliable-sayHi-cache',2,'Ljf0/b0;->b(Ljava/lang/String;)Lgd5/rt5;')
sayhiwrite=method('sayHi-cache-writer',2,'Ljf0/b0;->e(Ljava/lang/String;JLjava/util/List;)V')
legacy=method('old-f0-omits-time',2,'Lcom/tencent/mm/storage/k4;->f0(Ljava/lang/String;)Lcom/tencent/mm/storage/z3;')
friend=method('friend-bit',2,'Lcom/tencent/mm/contact/s;->r2()Z')
get=method('base-date-getter',2,'Llm/f2;->getCreateTime()J')
fields=q("SELECT file_id,class_descriptor,field_name,field_descriptor,access_flags FROM class_fields WHERE (class_descriptor='Lcom/tencent/mm/storage/k4;' AND field_name='d') OR (class_descriptor='Llm/f2;' AND field_name IN ('field_createTime','field_username','field_type','field_verifyFlag','field_deleteFlag'))")
save('source-field-abi.txt',fields)
check('Lcom/tencent/mm/storage/k4;->d:Lgg5/k0;' in fields,'native database field ABI')
check('Llm/f2;->field_createTime:J' in fields and 'Llm/f2;->field_username:Ljava/lang/String;' in fields,'record timestamp and identity columns')
check('"createTime"' in base and 'Llm/f2;->k2:Lkg5/d;' in base and '"rcontact"' in base,'exact contact table/createTime mapping')
check('Lgd5/rw4;->k2:I' in sync and 'contact/s;->t1(J)V' in sync,'server sync proto supplies contact createTime')
check('"CreateTime"' in proto and '->k2:I' in proto,'server field is CreateTime, not proven AddContactTime')
check('Llm/f2;->field_createTime:J' in get,'getter does not reinterpret timestamp')
check('Llm/f2;->k2:Lkg5/d;' in scalar and 'Lkg5/l0;->n(Lgg5/k0;)J' in scalar,'native direct record column scalar read')
check('" contactCreateTime "' in fallback and '0x3e8' in fallback and 'mul-long' in fallback,'native mixed getter converts record seconds to milliseconds')
check('"getTalkerAddTime() sayHiTime: "' in fallback and 'Lcom/tencent/mm/protobuf/e;->getLong(I)J' in fallback,'mixed getter prefers sayHi cache, unsuitable for exact friendship date')
check('RepairerConfigRecommendRemarkShownEnable' in sayhi and 'RepairerConfigRecommendRemarkChattingTimeLimit' in sayhi,'sayHi read can synthesize a debug current time, reject as evidence')
check('Lcom/tencent/mm/protobuf/e;->set(ILjava/lang/Object;)V' in sayhiwrite and 'platformtools/o4;->H(' in sayhiwrite,'sayHi cache is independently rewritten, not immutable friend history')
selects=[l for l in legacy.splitlines() if 'select  username,' in l]
check(len(selects)==2 and all('createTime' not in l for l in selects),'legacy f0 projection omits createTime: do not silently use getter zero')
check('and-int/2addr' in friend and 'const/4 v1, 0x1' in friend,'native friend type bit1 guard')
check('insert(' not in query and 'UPDATE ' not in query and 'doScene' not in query,'selected B interface is native read-only query ABI')
# Exact UI hook ABI used by the independently tested runtime. No host code executes here.
page='Lcom/tencent/mm/plugin/profile/ui/ContactInfoUI;'
for name in ('initView','onResume','onPause','onDestroy'):
 text=method('profile-'+name,2,page+'->'+name+'()V')
 check('Void.TYPE' not in text and '.method public '+name+'()V' in text,'public own lifecycle hook '+name)
profile_fields=q("SELECT file_id,field_descriptor,access_flags FROM class_fields WHERE class_descriptor='"+page+"' AND field_name='n'")
save('profile-contact-field.txt',profile_fields)
check(rows(profile_fields)==[['2',page+'->n:Lcom/tencent/mm/storage/z3;','1']],'profile owns public n:z3')
page_classes=q("SELECT file_id,superclass_descriptor FROM classes WHERE descriptor='"+page+"'")
check(rows(page_classes)==[['2','Lcom/tencent/mm/ui/base/preference/MMPreference;']],'profile preference screen inherits correct parent')
parent='Lcom/tencent/mm/ui/base/preference/MMPreference;'
text=method('inherited-preference-screen',17,parent+'->getPreferenceScreen()Lcom/tencent/mm/ui/base/preference/q;')
check('Lcom/tencent/mm/ui/base/preference/g0;' in text,'screen returns g0 native adapter instance')
for name in ('k2','l2'):
 text=method('predicate-'+name,2,'Lcom/tencent/mm/contact/s;->'+name+'()Z')
 check('.method public '+name+'()Z' in text,'biz predicates own declaration '+name)
preference='Lcom/tencent/mm/ui/base/preference/Preference;'
adapter='Lcom/tencent/mm/ui/base/preference/g0;'
for label,desc in (
 ('row-constructor',preference+'-><init>(Landroid/content/Context;)V'),
 ('row-key',preference+'->H(Ljava/lang/String;)V'),('row-title',preference+'->R(Ljava/lang/CharSequence;)V'),
 ('row-summary',preference+'->N(Ljava/lang/CharSequence;)V'),('row-enable',preference+'->B(Z)V'),
 ('adapter-find',adapter+'->h(Ljava/lang/String;)'+preference),
 ('adapter-insert',adapter+'->d('+preference+'I)V'),('adapter-remove',adapter+'->u('+preference+')Z'),
 ('adapter-count',adapter+'->getCount()I'),('adapter-notify',adapter+'->notifyDataSetChanged()V')):
 text=method(label,17,desc)
 check('.method public ' in text,'public preference/adapter ABI '+label)
profile_init=run('decode','--input',str(apk),'--file-id','2','--method',page+'->initView()V')
check('"Contact_User"' in profile_init and '->n:Lcom/tencent/mm/storage/z3;' in profile_init,'native profile consumes Contact_User and bound contact')
print(f'PASS {checks} fixed-official-APK friend-record-time source/ABI/evidence checks (not exact friendship date proof)')
if folder:print('Evidence: '+str(folder))
