#!/usr/bin/env python3
"""Verify the exact readable Hchat compatibility utility against generated JVM data.
Not a deployed implementation: no Hook, Android, host, request or financial API is executed.
The MIT reference checkout is an explicit external input and is not modified or run as an app.
"""
from pathlib import Path
import argparse, hashlib, subprocess, tempfile
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--reference',type=Path,required=True,help='Path to Hchat RedPacketFakePacketCompat.java')
a=p.parse_args();root=Path(__file__).resolve().parents[1]
assert a.reference.is_file() and a.reference.name=='RedPacketFakePacketCompat.java'
source=a.reference.read_text()
assert 'public final class RedPacketFakePacketCompat' in source
assert 'normalizeNativeUrl' in source and 'fixContentValues' in source
work=Path(tempfile.mkdtemp(prefix='blackearstud-compat-reference-'));classes=work/'classes';classes.mkdir()
def put(name,text):
 q=work/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_text(text);return q
stubs=[put('android/text/TextUtils.java','''package android.text;public final class TextUtils {public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}}'''),
 put('android/content/ContentValues.java','''package android.content;public final class ContentValues {private final java.util.Map<String,Object> values=new java.util.LinkedHashMap<>();public java.util.Set<String> keySet(){return values.keySet();}public Object get(String key){return values.get(key);}public void put(String key,String value){values.put(key,value);}public void put(String key,Integer value){values.put(key,value);}}''')]
before=hashlib.sha256(a.reference.read_bytes()).hexdigest()
assert before=='b68be65f3bdbd1e49eaa6a6ccd39b8d38b0d87e54e8764c9c9fc7a778ff3df20','Reference utility must match reviewed b9863a7 bytes before compilation'
subprocess.run(['javac','-d',str(classes),*[str(s) for s in stubs],str(a.reference),str(root/'tests/hchat-fake-compat-reference.test.java')],check=True)
subprocess.run(['java','-cp',str(classes),'HchatFakeCompatReferenceTest'],check=True)
assert hashlib.sha256(a.reference.read_bytes()).hexdigest()==before
print('Reference source SHA256:',before)
print('Reference source unchanged. Data-only boundary characterization, not compatibility enabled or device behavior. Fixtures:',work)
