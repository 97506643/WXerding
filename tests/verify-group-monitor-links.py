#!/usr/bin/env python3
"""Focused RC34 GroupMonitor links: exact generated Kotlin, two JVM hosts + SDK37/API102.

No generator, baseline, Android device, database, or network writes. Java host/widget
substitutes record Intents only. --target baseline --expect-native-view-failure
proves the old TextView-only renderer ignores the real native content View.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_ENV = Path('/root/workspace/blackearstud-build-env')
HOSTS = {
    'v8080': dict(MSG='f9', HOLDER='qw5.s0', WRAPPER='qm5.d', NATIVEROW='xn5.a', NATIVEHOLDER='com.tencent.mm.ui.chatting.viewitems.tn',
                  BINDOWNER='com.tencent.mm.ui.chatting.viewitems.rn', LEAFMETHOD='n', CONTENTID='0x7f0a0f7e', GENERICOWNER='nm5.g', ACCOUNT='w41.z1', LOCATOR='zp0.j1', ROOMROW='a3', ROOMOWNER='b3'),
    'v8081': dict(MSG='i9', HOLDER='p16.s0', WRAPPER='nr5.d', NATIVEROW='us5.a', NATIVEHOLDER='com.tencent.mm.ui.chatting.viewitems.ao',
                  BINDOWNER='com.tencent.mm.ui.chatting.viewitems.yn', LEAFMETHOD='p', CONTENTID='0x7f0a0f9c', GENERICOWNER='kr5.g', ACCOUNT='o61.z1', LOCATOR='jr0.i1', ROOMROW='b3', ROOMOWNER='c3'),
}


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fixture_stubs(label):
    """Read only a literal AST assignment; never import/execute an old test suite."""
    fixture = ROOT / 'engines' / label / 'tests/verify-group-monitor.py'
    tree = ast.parse(fixture.read_text(), filename=str(fixture))
    node = next(n for n in tree.body if isinstance(n, ast.Assign)
                and any(isinstance(t, ast.Name) and t.id == 'stubs' for t in n.targets))
    stubs = ast.literal_eval(node.value)
    # Click/ownership tests retain an immediate main-loop fake. The separate render-timing
    # suite supplies a queued Handler and real traversal-order model for the blank-frame bug.
    stubs['android/os/Handler.java'] = stubs['android/os/Handler.java'].replace(
        'public boolean post(Runnable r){r.run();return true;}',
        'public boolean post(Runnable r){r.run();return true;}public void removeCallbacks(Runnable r){}')
    stubs['android/os/Looper.java'] = '''package android.os;public class Looper{
      private static final Looper MAIN=new Looper();public static Looper getMainLooper(){return MAIN;}
      public static Looper myLooper(){return MAIN;}}'''
    # Cursor surface is an inert compile-time API only here: no k0/manager DB fixture is
    # installed, so optional NativeNames fails closed. The nickname runner adds the real
    # audited descriptor and deterministic cursor rows without replacing existing APIs.
    stubs['android/database/Cursor.java'] = '''package android.database;public interface Cursor extends java.io.Closeable{
      int FIELD_TYPE_NULL=0,FIELD_TYPE_INTEGER=1,FIELD_TYPE_FLOAT=2,FIELD_TYPE_STRING=3,FIELD_TYPE_BLOB=4;
      int getCount();int getColumnIndex(String name);int getColumnIndexOrThrow(String name);
      boolean moveToFirst();boolean moveToNext();String getString(int index);boolean isNull(int index);int getType(int index);void close();}'''
    # Model Android containment, including moving/removing children during row recycling.
    stubs['android/view/ViewParent.java'] = 'package android.view;public interface ViewParent{}'
    view = stubs['android/view/View.java']
    view = view.replace('public class View{', 'public class View implements ViewParent{public int id;public int getId(){return id;}public void setId(int id){this.id=id;}public ViewParent parent;public ViewParent getParent(){return parent;}')
    stubs['android/view/View.java'] = view
    stubs['android/view/ViewGroup.java'] = '''package android.view;public class ViewGroup extends View{
      public final java.util.List<View> children=new java.util.ArrayList<>();
      public ViewGroup(android.content.Context c){super(c);}public int getChildCount(){return children.size();}
      public View getChildAt(int i){return children.get(i);}
      public void addView(View v){if(v.parent!=null)throw new AssertionError("already parented");children.add(v);v.parent=this;}
      public void removeView(View v){if(children.remove(v))v.parent=null;}}'''
    stubs['android/content/Intent.java'] = '''package android.content;public class Intent{
      public final Class<?> target;public final java.util.Map<String,Object> extras=new java.util.HashMap<>();
      public Intent(Context c,Class<?> t){target=t;}
      public Intent putExtra(String k,String v){extras.put(k,v);return this;}
      public Intent putExtra(String k,int v){extras.put(k,v);return this;}
      public Intent putExtra(String k,boolean v){extras.put(k,v);return this;}}'''
    # Real system-tip content hierarchy/API from exact host DEX: neither class is a TextView.
    stubs['com/tencent/neattextview/textview/view/NeatTextView.java'] = '''package com.tencent.neattextview.textview.view;
      public class NeatTextView extends android.view.View{
      protected CharSequence value=""; public int nativeTouches;protected final android.widget.TextView wrapped;
      public NeatTextView(android.content.Context c){super(c);wrapped=new android.widget.TextView(c);wrapped.attached=false;wrapped.token=null;}
      public CharSequence a(){return value;}public android.widget.TextView getWrappedTextView(){return wrapped;}
      public void dispatchAt(int offset,java.util.function.BiConsumer<com.tencent.mm.pluginsdk.ui.span.z0,android.view.View> dispatch){
      dispatchAt(offset,false,dispatch);}
      public void dispatchAt(int offset,boolean fallback,java.util.function.BiConsumer<com.tencent.mm.pluginsdk.ui.span.z0,android.view.View> dispatch){
      nativeTouches++;CharSequence current=fallback?wrapped.getText():value;
      if(!(current instanceof android.text.Spanned))return;android.text.Spanned s=(android.text.Spanned)current;
      for(com.tencent.mm.pluginsdk.ui.span.z0 span:s.getSpans(0,s.length(),com.tencent.mm.pluginsdk.ui.span.z0.class))
      if(s.getSpanStart(span)<=offset&&offset<s.getSpanEnd(span)){dispatch.accept(span,fallback?wrapped:this);return;}}}'''
    stubs['com/tencent/mm/pluginsdk/ui/span/z0.java'] = '''package com.tencent.mm.pluginsdk.ui.span;
      public class z0 extends android.text.style.ClickableSpan{public int originalCalls,color,background;
      public boolean throwOriginal;public z0(){}public void setColor(int color,int background){this.color=color;this.background=background;}
      public void updateDrawState(android.text.TextPaint p){p.color=color;p.isUnderlineText=false;}
      public void onClick(android.view.View v){originalCalls++;if(throwOriginal)throw new IllegalStateException("native-span-original");}}'''
    stubs['android/text/style/UnderlineSpan.java'] = '''package android.text.style;public class UnderlineSpan{
      public void updateDrawState(android.text.TextPaint p){p.isUnderlineText=true;}}'''
    stubs['com/tencent/mm/ui/widget/MMNeat7extView.java'] = '''package com.tencent.mm.ui.widget;
      public class MMNeat7extView extends com.tencent.neattextview.textview.view.NeatTextView{
      public int setterCalls;public boolean dropSpans,relocateSpans;
      public com.tencent.mm.pluginsdk.ui.span.z0 offeredSpan;
      public MMNeat7extView(android.content.Context c){super(c);}
      public void c(CharSequence text,android.widget.TextView.BufferType type,java.lang.Boolean notify){setterCalls++;
      CharSequence retained=text;
      if(text instanceof android.text.Spanned){android.text.Spanned source=(android.text.Spanned)text;
      com.tencent.mm.pluginsdk.ui.span.z0[] spans=source.getSpans(0,source.length(),com.tencent.mm.pluginsdk.ui.span.z0.class);
      if(spans.length>0){offeredSpan=spans[0];if(dropSpans||relocateSpans){android.text.SpannableString changed=new android.text.SpannableString(text);
      if(dropSpans)changed.removeSpan(offeredSpan);else changed.setSpan(offeredSpan,0,1,33);retained=changed;}}}
      value=retained;wrapped.setText(retained,type);}}'''
    native_holder = HOSTS[label]['NATIVEHOLDER'].rsplit('.', 1)[1]
    leaf = HOSTS[label]['BINDOWNER'].rsplit('.', 1)[1]
    chatting = 'wk5.d' if label == 'v8080' else 'sp5.d'
    method = 'n' if label == 'v8080' else 'p'
    stubs[f'com/tencent/mm/ui/chatting/viewitems/{native_holder}.java'] = (
        'package com.tencent.mm.ui.chatting.viewitems;public class ' + native_holder +
        ' extends h0{public com.tencent.neattextview.textview.view.NeatTextView b;public android.view.View c;}')
    stubs[f'com/tencent/mm/ui/chatting/viewitems/{leaf}.java'] = (
        'package com.tencent.mm.ui.chatting.viewitems;public class ' + leaf + '{public void ' + method +
        '(h0 h,' + chatting + ' c,' + HOSTS[label]['WRAPPER'] + ' w,String s){}}')
    return stubs


def run(command, capture=False):
    result = subprocess.run(list(map(str, command)), check=True, text=True,
                            stdout=subprocess.PIPE if capture else None)
    if capture:
        print(result.stdout, end='', flush=True)
    return result.stdout


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--cache', type=Path, default=DEFAULT_ENV / 'gradle-user/caches/modules-2/files-2.1')
    p.add_argument('--android-jar', type=Path, default=DEFAULT_ENV / 'sdk/platforms/android-37.0/android.jar')
    p.add_argument('--api-jar', type=Path, default=DEFAULT_ENV / 'gradle-user/caches/9.7.1/transforms/82e39afe0212a1c9893adec4aab4ff89/transformed/api-102.0.0-api.jar')
    p.add_argument('--target', choices=['generated', 'overlay', 'baseline'], default='generated')
    p.add_argument('--expect-native-view-failure', action='store_true')
    p.add_argument('--host', choices=['both', *HOSTS], default='both')
    p.add_argument('--report', type=Path)
    a = p.parse_args()
    if a.expect_native_view_failure and a.target != 'baseline':
        p.error('--expect-native-view-failure requires --target baseline')
    if a.target == 'baseline' and not a.expect_native_view_failure:
        p.error('baseline only supports the explicit native nonTextView regression negative control')

    def jar(group, name, version):
        found = list((a.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
        assert len(found) == 1, (name, found)
        return found[0]

    compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    annotations = jar('org.jetbrains', 'annotations', '13.0')
    reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
    for path in [a.android_jar, a.api_jar]:
        assert path.is_file(), 'Missing actual SDK/API: ' + str(path)
    compiler_cmd = ['java', '-cp', ':'.join(map(str, [compiler, stdlib, coroutines, annotations, reflect])),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
    template = (ROOT / 'tests/group-monitor/LinksTest.kt').read_text()
    results = []
    with tempfile.TemporaryDirectory(prefix='blackear-rc34-monitor-links-') as tmp:
        for label in HOSTS if a.host == 'both' else [a.host]:
            package = 'com.luckycry.blackearstud' + ('.' + label if a.target == 'generated' else '')
            if a.target == 'generated':
                source_root = ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label
            elif a.target == 'baseline':
                source_root = ROOT / 'engines' / label / 'app/src/main/java/com/luckycry/blackearstud'
            else:
                source_root = ROOT / 'overlays' / label / 'app/src/main/java/com/luckycry/blackearstud'
            actual = [source_root / 'core/GroupMonitorRules.kt', source_root / 'xposed/GroupMonitorRuntime.kt']
            for source in actual:
                assert source.is_file(), 'Generate current sources before running: ' + str(source)
            stage = Path(tmp) / label
            src = stage / 'src'; classes = stage / 'classes'; classes.mkdir(parents=True)
            projected = []
            hashes = {}
            for source in actual:
                dest = src / source.name
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(source.read_bytes())
                assert digest(source) == digest(dest), 'Projection changed actual source bytes'
                projected.append(dest); hashes[str(source.relative_to(ROOT))] = digest(source)
            stubs = fixture_stubs(label)
            stub_files = []
            for name, text in stubs.items():
                dest = src / name; dest.parent.mkdir(parents=True, exist_ok=True); dest.write_text(text)
                stub_files.append(dest)
            run(['javac', '-d', classes, *stub_files])
            text = template.replace('PACKAGE', package)
            if a.expect_native_view_failure:
                # Keep one fixture/hierarchy: omit only the new Rules API and positive-only body.
                text = re.sub(r'// PRESENTATION_BEGIN.*?// PRESENTATION_END', '', text, flags=re.S)
                text = text[:text.index('    ck(anchors(first.label)')] + '}\n'
            for token, replacement in HOSTS[label].items():
                text = re.sub(r'\b' + token + r'\b', replacement, text)
            test = src / 'LinksTest.kt'; test.write_text(text)
            runtime = ':'.join(map(str, [classes, stdlib, annotations]))
            print('VERIFY', label, a.target, 'exact-source JVM links', flush=True)
            run([*compiler_cmd, '-classpath', runtime, '-d', classes, *projected, test])
            output = run(['java', '-cp', runtime, package + '.xposed.LinksTestKt',
                          *(['baseline-negative'] if a.expect_native_view_failure else [])], capture=True)
            count = re.search(r'PASS (\d+) focused|baseline \((\d+) checks\)', output)
            assert count, 'Missing JVM assertion count'
            assertions = int(next(value for value in count.groups() if value is not None))
            real = stage / 'actual-sdk'; real.mkdir()
            run([*compiler_cmd, '-classpath', ':'.join(map(str, [a.android_jar, a.api_jar, stdlib, annotations])),
                 '-d', real, *projected])
            for source, dest in zip(actual, projected):
                assert digest(source) == digest(dest), 'Test changed actual input'
            results.append(dict(host=label, target=a.target, sourceHashes=hashes, assertions=assertions,
                                actualSDK='Android37/API102', nativeViewRegressionDetected=a.expect_native_view_failure))
            print('PASS', label, 'actual Android37/API102 compilation', flush=True)
    report = dict(passed=True, scope='Exact production Kotlin; JVM substitutes record inert Intents. No ART/real layout validation.', results=results)
    if a.report:
        a.report.write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
