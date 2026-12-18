#!/usr/bin/env python3
"""Exercise runtime SQL templates against in-memory SQLite, never a user/WeChat DB.

WCDB/native callbacks and schema lifetime still require device verification. This
checks the SQL exclusion responsible for the screenshot's plausible zero-candidate
case independently of the Kotlin host substitutes.
"""
from pathlib import Path
import re
import sqlite3

root=Path(__file__).resolve().parents[1]
source=(root/'app/src/main/java/com/luckycry/blackearstud/xposed/MomentsRetentionRuntime.kt').read_text()
match=re.search(r'val query = "([^"\n]+)"\s*\+\s*nativeWhere \+ "([^"\n]+)"',source)
assert match, 'Read the actual bounded query template, do not duplicate it'
query=match.group(1)+' where (sourceType & 2 != 0) AND snsId != 0'+match.group(2).replace('$flag','2')
cas=re.search(r'"(snsId=\? AND userName=\? AND sourceType=\? AND localFlag=\? AND type=\?)"',source)
assert cas, 'Read actual exact-state compare-and-set predicate'
assert 'flag == 0 || flag == 2' in source, 'The verified allowlist remains small and explicit'
checks=0
def check(ok,why):
 global checks
 assert ok,why
 checks+=1
with sqlite3.connect(':memory:') as db:
 db.execute('CREATE TABLE SnsInfo (snsId INTEGER PRIMARY KEY,userName TEXT,sourceType INTEGER,type INTEGER,localFlag INTEGER,content BLOB)')
 db.execute('INSERT INTO SnsInfo VALUES (77,?,?,?,?,?)',('friend',2,1,2,b'cached timeline'))
 legacy=query.replace(' LIMIT 513',' AND localFlag=0 LIMIT 513')
 check(db.execute(legacy,('self',)).fetchall()==[], 'Old SQL yields no candidate for normal native BIDIRFRIEND state2')
 rows=db.execute(query,('self',)).fetchall()
 check(len(rows)==1 and rows[0][4]==2, 'Actual fixed SQL includes the same cached friend row')
 check(rows[0][5]==len(b'cached timeline'), 'length(content) measures the real cached BLOB')
 db.execute('UPDATE SnsInfo SET sourceType=sourceType & -3')
 changed=db.execute('UPDATE SnsInfo SET sourceType=? WHERE '+cas.group(1),(2,77,'friend',0,2,1)).rowcount
 check(changed==1, 'Exact fresh localFlag2 CAS restores the cleared source bit')
 check(db.execute('SELECT localFlag,content FROM SnsInfo WHERE snsId=77').fetchone()==(2,b'cached timeline'), 'Only sourceType changes, not friend state or content')
 db.execute('UPDATE SnsInfo SET sourceType=0,localFlag=256 WHERE snsId=77')
 changed=db.execute('UPDATE SnsInfo SET sourceType=? WHERE '+cas.group(1),(2,77,'friend',0,2,1)).rowcount
 check(changed==0, 'Concurrent transition from2 to hidden256 fails exact-state CAS')
 check(db.execute('SELECT sourceType,localFlag FROM SnsInfo WHERE snsId=77').fetchone()==(0,256), 'Hidden row is not made visible by a stale state2 write')
 db.execute('DELETE FROM SnsInfo')
 for flag in (0,2,16,32,256,258,512,1024,4096):
  db.execute('INSERT INTO SnsInfo VALUES (?,?,?,?,?,?)',(100+flag,'friend',2,1,flag,b'cached'))
 rows=db.execute(query,('self',)).fetchall()
 check(len(rows)==9, 'Bounded metadata can count unknown-state rejections instead of silently excluding them in SQL')
 accepted=[row for row in rows if row[4] in (0,2)]
 check({row[4] for row in accepted}=={0,2} and len(accepted)==2, 'In-memory policy accepts only native empty/normal friend flags')
 db.execute('INSERT INTO SnsInfo VALUES (9999,?,?,?,?,?)',('self',2,1,2,b'own'))
 check(all(row[1]!='self' for row in db.execute(query,('self',))), 'Account parameter excludes own posts even with bit2')
 for ident in range(10000,10600):
  db.execute('INSERT INTO SnsInfo VALUES (?,?,?,?,?,?)',(ident,'friend',2,1,2,b'cached'))
 check(len(db.execute(query,('self',)).fetchall())==513, 'Actual LIMIT detects513 so runtime can reject oversized batches')
print(f'PASS {checks} real in-memory SQLite checks using runtime SQL templates (not WCDB/device tests)')
