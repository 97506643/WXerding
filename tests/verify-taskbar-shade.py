#!/usr/bin/env python3
"""Verify the taskbar shade is gated by the exact full-open progress endpoint."""
from pathlib import Path
import argparse
import json
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
OVERLAYS = ROOT / "overlays"
HOSTS = {"v8080": "n", "v8081": "o"}
checks = 0

def ok(condition, label):
    global checks
    assert condition, label
    checks += 1

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--cache", type=Path, default=Path("/root/workspace/blackearstud-build-env/gradle-user-home/caches/modules-2/files-2.1"))
parser.add_argument("--report", type=Path)
args = parser.parse_args()

for host, progress_callback in HOSTS.items():
    runtime = (OVERLAYS / host / "app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeBackgroundRuntime.kt").read_text()
    helper = (OVERLAYS / host / "app/src/main/java/com/luckycry/blackearstud/core/TaskbarShadeGate.kt").read_text()
    ok(f'getDeclaredMethod("{progress_callback}"' in runtime,
       host + " uses the APK-verified taskbar progress callback")
    ok("TaskbarShadeGate.isFullyExpanded(current, total)" in runtime,
       host + " gates on native current/full offsets")
    ok(all(token in runtime for token in ("snapshot(\"main\")", "within(taskbar, decor)", "getContext.invoke(owner) === activity",
                                           "dynamic.alpha = 0f", "gradient.alpha = 0f", "bottom.alpha = 0f")),
       host + " gates only the active Main taskbar and its three exact background layers")
    ok("chain.proceed() // Preserve the original layout/scale callback exactly once." in runtime,
       host + " preserves the native progress callback exactly once")
    ok("private val taskbarShadeStates = WeakHashMap<View, TaskbarShadeState>()" in runtime,
       host + " keeps per-container alpha state weakly owned")
    ok("fullOffset > 0 && currentOffset >= fullOffset" in helper,
       host + " defines full-open as the actual endpoint, not a partial threshold")
    ok("dynamic.alpha = state.dynamicAlpha" in runtime and "bottom.alpha = state.bottomAlpha" in runtime,
       host + " restores the captured native alpha after full-open or disable")

def jar(group, name, version):
    matches = list((args.cache / group / name / version).glob(f"*/{name}-{version}.jar"))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one cached {name}-{version} jar, found {matches}")
    return str(matches[0])

stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", "2.4.20")
ann = jar("org.jetbrains", "annotations", "13.0")
compiler = ":".join([
    jar("org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.4.20"), stdlib,
    jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"), ann,
    jar("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
])
host_results = {}
for host in HOSTS:
    work = Path(tempfile.mkdtemp(prefix=f"blackearstud-taskbar-shade-{host}-"))
    out = work / "classes"
    out.mkdir()
    harness = work / "TaskbarShadeGateTest.kt"
    harness.write_text(r'''package com.luckycry.blackearstud.core
private var checks = 0
private fun ck(value: Boolean, message: String) { checks++; check(value) { message } }
fun main() {
    val partial = listOf(0 to 1200, 1 to 1200, 300 to 1200, 1199 to 1200, -1 to 1200)
    for ((current, total) in partial) ck(!TaskbarShadeGate.isFullyExpanded(current, total), "partial $current/$total stays clear")
    ck(TaskbarShadeGate.isFullyExpanded(1200, 1200), "exact endpoint is fully expanded")
    ck(TaskbarShadeGate.isFullyExpanded(1300, 1200), "overscroll after endpoint remains fully expanded")
    ck(!TaskbarShadeGate.isFullyExpanded(0, 0), "unknown zero total fails clear")
    ck(!TaskbarShadeGate.isFullyExpanded(1500, -1), "invalid negative total fails clear")
    println("PASS $checks actual TaskbarShadeGate endpoint assertions")
}''')
    source = OVERLAYS / host / "app/src/main/java/com/luckycry/blackearstud/core/TaskbarShadeGate.kt"
    subprocess.run([
        "java", "-cp", compiler, "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
        "-no-stdlib", "-no-reflect", "-jvm-target", "21", "-classpath", f"{stdlib}:{ann}",
        "-d", str(out), str(source), str(harness)
    ], check=True)
    result = subprocess.run(["java", "-cp", f"{out}:{stdlib}:{ann}", "com.luckycry.blackearstud.core.TaskbarShadeGateTestKt"],
                            check=True, capture_output=True, text=True)
    print(result.stdout.strip())
    host_results[host] = {"endpointAssertions": 9, "passed": True}

print(f"PASS {checks} dual-version taskbar shade source contracts; JVM covers endpoint only, no device rendering")
if args.report:
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps({
        "passed": True,
        "sourceContracts": checks,
        "hosts": host_results,
        "deviceRenderingVerified": False,
        "scope": "source identity/guard checks plus actual TaskbarShadeGate JVM boundary tests; no Android rendering or device validation",
    }, ensure_ascii=False, indent=2) + "\n")
