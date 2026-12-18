#!/usr/bin/env python3
"""Execute exact GroupMonitor Kotlin against queued traversal/layout regression fakes.

Default: current generated RC34 bytes, both hosts. --target overlay runs overlays.
--negative-rc32 /root/workspace/black-ear-stud-unified-rc32 uses that root's
unaltered overlays and succeeds ONLY upon the specific blank-first-draw detection.
--source ROOT selects another project root explicitly; it does not rewrite sources.
This models the cached native neat-layout branch, not ART or real Android rendering.
"""
from pathlib import Path
import argparse
import hashlib
import json
import re
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ENV = Path('/root/workspace/blackearstud-build-env')
SHARED = runpy.run_path(str(ROOT / 'tests/verify-group-monitor-links.py'))
HOSTS = SHARED['HOSTS']


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def timing_stubs(label):
    stubs = SHARED['fixture_stubs'](label)
    stubs['android/os/Handler.java'] = '''package android.os;import java.util.*;
      public class Handler{
      private static final LinkedList<Runnable> queue=new LinkedList<>();public static int posts,removals;
      public Handler(Looper looper){}
      public boolean post(Runnable r){synchronized(queue){queue.add(r);posts++;}return true;}
      public void removeCallbacks(Runnable r){synchronized(queue){queue.removeIf(v->v==r);removals++;}}
      public static int queued(){synchronized(queue){return queue.size();}}
      public static List<Runnable> snapshot(){synchronized(queue){return new ArrayList<>(queue);}}
      public static void flush(){if(android.view.ViewTreeObserver.traversing)throw new AssertionError("pump during traversal");
      for(int n=0;n<100;n++){Runnable next;synchronized(queue){if(queue.isEmpty())return;next=queue.removeFirst();}next.run();}
      throw new AssertionError("unbounded main queue");}}'''
    stubs['android/view/ViewTreeObserver.java'] = '''package android.view;import java.util.*;
      public class ViewTreeObserver{public static boolean traversing;public boolean isAlive(){return true;}
      public final List<OnPreDrawListener> listeners=new ArrayList<>();
      public interface OnPreDrawListener{boolean onPreDraw();}
      public void addOnPreDrawListener(OnPreDrawListener l){listeners.add(l);}
      public void removeOnPreDrawListener(OnPreDrawListener l){listeners.remove(l);}
      public void dispatch(){if(traversing)throw new AssertionError("nested traversal");traversing=true;
      try{for(OnPreDrawListener l:new ArrayList<>(listeners))if(!l.onPreDraw())throw new AssertionError("cancelled draw");}
      finally{traversing=false;}}public void draw(){dispatch();}}'''
    # Retain the exact native content hierarchy, and model c()->e(): d=null;
    # requestLayout, even if the input characters and span identities are identical.
    neat = stubs['com/tencent/neattextview/textview/view/NeatTextView.java']
    neat = neat.replace('protected CharSequence value="";', '''
      public boolean measured,layoutDirty=true;public int measures,draws,blankDraws,bodyDraws,layoutRequests;
      public void invalidateLayout(){measured=false;layoutDirty=true;layoutRequests++;}
      public void measure(){measures++;measured=true;layoutDirty=false;}
      public boolean drawBody(){draws++;if(!measured){blankDraws++;return false;}bodyDraws++;return true;}
      protected CharSequence value="";''')
    stubs['com/tencent/neattextview/textview/view/NeatTextView.java'] = neat
    mm = stubs['com/tencent/mm/ui/widget/MMNeat7extView.java']
    mm = mm.replace('public int setterCalls;', 'public int setterCalls,settersInTraversal;')
    mm = mm.replace('setterCalls++;', '''setterCalls++;invalidateLayout();
      if(android.view.ViewTreeObserver.traversing)settersInTraversal++;''')
    mm = mm.replace('CharSequence retained=text;', '''CharSequence retained=
      type==android.widget.TextView.BufferType.SPANNABLE?new android.text.SpannableString(text):text;''')
    stubs['com/tencent/mm/ui/widget/MMNeat7extView.java'] = mm
    return stubs


def run(command):
    result = subprocess.run(list(map(str, command)), text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(result.stdout, end='', flush=True)
    result.check_returncode()
    return result.stdout


def native_metadata(directory, label):
    path = directory / (label[1:] + '-neat.smali')
    if not path.is_file():
        return dict(available=False, path=str(path))
    text = path.read_text()
    def body(name):
        found = re.search(r'^\.method[^\n]*\b' + re.escape(name) + r'\([^\n]*\n(.*?)^\.end method', text, re.M | re.S)
        assert found, 'Missing cached native method ' + name
        return found.group(1)
    setter, invalidator, draw, measure = [body(name) for name in ['c', 'e', 'onDraw', 'onMeasure']]
    assert 'newSpannable' in setter and '->e()V' in setter
    assert re.search(r'iput-object v0,.*->d:', invalidator) and 'requestLayout()V' in invalidator
    assert re.search(r'iget-object v1,.*->d:.*\n\s*if-eqz v1,', draw)
    assert re.search(r'iput-object .*->d:', measure)
    return dict(available=True, path=str(path), sha256=digest(path),
                evidence='SPANNABLE copies; e clears d and requests layout; draw skips null d; measure rebuilds d',
                limitation='Native metadata only; layout behavior exercised by JVM model, not a real device')


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--source', type=Path, default=ROOT, help='project root containing generated sources or overlays')
    p.add_argument('--target', choices=['generated', 'overlay'])
    p.add_argument('--negative-rc32', type=Path, metavar='ROOT', help='explicit RC32 root; expect only blank-first-draw regression')
    p.add_argument('--host', choices=['both', *HOSTS], default='both')
    p.add_argument('--cache', type=Path, default=ENV / 'gradle-user/caches/modules-2/files-2.1')
    p.add_argument('--android-jar', type=Path, default=ENV / 'sdk/platforms/android-37.0/android.jar')
    p.add_argument('--api-jar', type=Path, default=ENV / 'gradle-user/caches/9.7.1/transforms/82e39afe0212a1c9893adec4aab4ff89/transformed/api-102.0.0-api.jar')
    p.add_argument('--native-cache', type=Path, default=ROOT / 'tests/group-monitor/native')
    p.add_argument('--report', type=Path)
    args = p.parse_args()
    if args.negative_rc32 and args.source != ROOT:
        p.error('use --source or --negative-rc32, not both')
    source_root = (args.negative_rc32 or args.source).resolve()
    target = args.target or ('overlay' if args.negative_rc32 else 'generated')
    def jar(group, name, version):
        found = list((args.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
        assert len(found) == 1, (name, found)
        return found[0]
    compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    annotations = jar('org.jetbrains', 'annotations', '13.0')
    reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
    for path in [args.android_jar, args.api_jar]:
        assert path.is_file(), 'Missing actual SDK/API: ' + str(path)
    compiler_cmd = ['java', '-cp', ':'.join(map(str, [compiler, stdlib, coroutines, annotations, reflect])),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '21']
    template = (ROOT / 'tests/group-monitor/RenderTimingTest.kt').read_text()
    results = []
    with tempfile.TemporaryDirectory(prefix='blackear-rc34-render-timing-') as temporary:
        for label in HOSTS if args.host == 'both' else [args.host]:
            package = 'com.luckycry.blackearstud' + ('.' + label if target == 'generated' else '')
            base = (source_root / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label
                    if target == 'generated' else source_root / 'overlays' / label / 'app/src/main/java/com/luckycry/blackearstud')
            actual = [base / 'core/GroupMonitorRules.kt', base / 'xposed/GroupMonitorRuntime.kt']
            for path in actual:
                assert path.is_file(), 'Missing input (generate first or use --target overlay): ' + str(path)
            stage = Path(temporary) / label
            src = stage / 'src'; classes = stage / 'classes'; classes.mkdir(parents=True)
            projected, hashes = [], {}
            for path in actual:
                dest = src / path.name; dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(path.read_bytes())
                assert digest(path) == digest(dest), 'Projection changed production bytes'
                projected.append(dest); hashes[str(path)] = digest(path)
            stub_files = []
            for name, text in timing_stubs(label).items():
                dest = src / name; dest.parent.mkdir(parents=True, exist_ok=True); dest.write_text(text)
                stub_files.append(dest)
            run(['javac', '-d', classes, *stub_files])
            text = template.replace('PACKAGE', package)
            for token, replacement in HOSTS[label].items():
                text = re.sub(r'\b' + token + r'\b', replacement, text)
            test = src / 'RenderTimingTest.kt'; test.write_text(text)
            classpath = ':'.join(map(str, [classes, stdlib, annotations]))
            print('VERIFY', label, target, 'RC32 negative' if args.negative_rc32 else 'render timing', flush=True)
            run([*compiler_cmd, '-classpath', classpath, '-d', classes, *projected, test])
            output = run(['java', '-cp', classpath, package + '.xposed.RenderTimingTestKt',
                          *(['negative-rc32'] if args.negative_rc32 else [])])
            marker = ('DETECTED RC32 blank-first-draw (\\d+) assertions' if args.negative_rc32
                      else 'PASS (\\d+) render timing assertions')
            match = re.search(marker, output)
            assert match, 'No explicit expected regression/pass marker; arbitrary failure is not a negative-control success'
            sdk = stage / 'actual-sdk'; sdk.mkdir()
            run([*compiler_cmd, '-classpath', ':'.join(map(str, [args.android_jar, args.api_jar, stdlib, annotations])),
                 '-d', sdk, *projected])
            for path, dest in zip(actual, projected):
                assert digest(path) == digest(dest), 'Production input changed during verification'
            results.append(dict(host=label, target=target, sourceHashes=hashes, assertions=int(match.group(1)),
                                expectedRC32RegressionDetected=bool(args.negative_rc32), actualSDK='Android37/API102',
                                nativeMetadata=native_metadata(args.native_cache, label)))
            print('PASS', label, 'actual Android37/API102 compilation', flush=True)
    report = dict(passed=True, scope='Exact production Rules/Runtime; queued JVM traversal/layout model. No ART/device rendering validation.',
                  testHashes={str(path.relative_to(ROOT)): digest(path) for path in [Path(__file__), ROOT / 'tests/group-monitor/RenderTimingTest.kt']},
                  results=results)
    if args.report:
        args.report.write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps(report, indent=2))


if __name__ == '__main__':
    main()
