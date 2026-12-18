#!/usr/bin/env python3
"""Compile recall options on JVM fakes and verify both overlay integrations.

No Gradle, Android device, WeChat, network, message send, or production-source
write is used. The exact RecallStyleOptions.kt files are compiled and exercised
against tiny Bundle/SharedPreferences fakes; UI/store/runtime wiring is checked
as a read-only source contract.
"""
from pathlib import Path
import argparse
import base64
import hashlib
import json
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
HOSTS = ("v8080", "v8081")
BASE = Path("app/src/main/java/com/luckycry/blackearstud")
DEFAULT_CACHE = Path("/root/workspace/blackearstud-build-env/gradle-user/caches/modules-2/files-2.1")
FIXTURES = ROOT / "tests/recall-prompt/cases.json"


ANDROID_STUBS = r'''package android.content
interface SharedPreferences {
    fun getFloat(key: String, defValue: Float): Float
    fun getString(key: String, defValue: String?): String?
}
'''

BUNDLE_STUBS = r'''package android.os
class Bundle {
    private val values = mutableMapOf<String, Any?>()
    fun putFloat(key: String, value: Float) { values[key] = value }
    fun putString(key: String, value: String?) { values[key] = value }
    fun putInt(key: String, value: Int) { values[key] = value }
    fun get(key: String): Any? = values[key]
    fun containsKey(key: String): Boolean = values.containsKey(key)
    fun keySet(): Set<String> = values.keys
}
'''

KOTLIN_TEST = r'''package com.luckycry.blackearstud.config

import android.content.SharedPreferences
import android.os.Bundle
import java.util.Base64

private var checks = 0
private fun ok(value: Boolean, label: String) {
    check(value) { "check ${checks + 1}: $label" }
    checks++
}
private fun eq(expected: Any?, actual: Any?, label: String) = ok(expected == actual, "$label (expected=$expected actual=$actual)")
private fun decode(value: String) = String(Base64.getDecoder().decode(value), Charsets.UTF_8)
private data class NoticeCase(val id: String, val text: String)
private data class FormatCase(val id: String, val text: String, val actor: String, val expected: String)

private val validCases = listOf(
__VALID_CASES__
)
private val invalidCases = listOf(
__INVALID_CASES__
)
private val formatCases = listOf(
__FORMAT_CASES__
)

private class Prefs(private val values: Map<String, Any?>) : SharedPreferences {
    override fun getFloat(key: String, defValue: Float): Float {
        if (!values.containsKey(key)) return defValue
        val value = values[key] ?: return defValue
        return value as? Float ?: throw ClassCastException("not float")
    }
    override fun getString(key: String, defValue: String?): String? {
        if (!values.containsKey(key)) return defValue
        val value = values[key] ?: return null
        return value as? String ?: throw ClassCastException("not string")
    }
}

fun main() {
    val defaults = RecallStyleOptions()
    eq(10f, defaults.textSize, "legacy default size")
    eq("#FF999999", defaults.lightColor, "legacy light-color default")
    eq("#FFAAAAAA", defaults.darkColor, "legacy dark-color default")
    eq("{昵称}撤回了这条消息", RecallStyleOptions.DEFAULT_NOTICE, "specified default prompt")
    eq("recall_notice_custom_text", RecallStyleOptions.KEY_NOTICE, "stable notice preference key")
    eq(setOf(RecallStyleOptions.KEY_SIZE, RecallStyleOptions.KEY_LIGHT, RecallStyleOptions.KEY_DARK, RecallStyleOptions.KEY_NOTICE),
        RecallStyleOptions.allowedKeys, "all four allowlisted fields")
    ok(defaults.validated(), "defaults remain valid")
    eq("小明撤回了这条消息", defaults.formatNotice("小明"), "default prompt interpolates actor")

    for (case in validCases) ok(RecallStyleOptions.validNotice(case.text), "valid fixture ${case.id}")
    for (case in invalidCases) ok(!RecallStyleOptions.validNotice(case.text), "invalid fixture ${case.id}")
    for (case in formatCases) {
        eq(case.expected, RecallStyleOptions(noticeText = case.text).formatNotice(case.actor),
            "format fixture ${case.id}")
    }

    ok(RecallStyleOptions(textSize = 8f).validated(), "minimum legacy size is valid")
    ok(RecallStyleOptions(textSize = 20f).validated(), "maximum legacy size is valid")
    for (size in listOf(7.99f, 20.01f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
        ok(!RecallStyleOptions(textSize = size).validated(), "invalid legacy size $size")
    }
    for (color in listOf("#FFFFFF", "#FF123456", "#abcdef", "#00123456")) {
        ok(RecallStyleOptions(lightColor = color).validated(), "legacy color accepted $color")
    }
    for (color in listOf("#FFF", "123456", "#GGGGGG", "#0012345", "")) {
        ok(!RecallStyleOptions(lightColor = color).validated(), "legacy color rejected $color")
    }

    val custom = RecallStyleOptions(14f, "#112233", "#AABBCC", "提示：{昵称} 已撤回")
    ok(custom.validated(), "custom prompt with existing style fields validates")
    val map = custom.preferenceMap()
    eq(14f, map[RecallStyleOptions.KEY_SIZE], "preference map retains size")
    eq("#112233", map[RecallStyleOptions.KEY_LIGHT], "preference map retains light color")
    eq("#AABBCC", map[RecallStyleOptions.KEY_DARK], "preference map retains dark color")
    eq(custom.noticeText, map[RecallStyleOptions.KEY_NOTICE], "preference map includes custom prompt")

    val bundle = Bundle()
    custom.writeTo(bundle)
    eq(setOf(RecallStyleOptions.KEY_SIZE, RecallStyleOptions.KEY_LIGHT, RecallStyleOptions.KEY_DARK,
        RecallStyleOptions.KEY_NOTICE), bundle.keySet(), "bundle writer includes all fields")
    eq(custom, RecallStyleOptions.fromBundle(bundle), "bundle round-trip retains custom prompt")
    val legacyBundle = Bundle().apply {
        putFloat(RecallStyleOptions.KEY_SIZE, 12f)
        putString(RecallStyleOptions.KEY_LIGHT, "#010203")
        putString(RecallStyleOptions.KEY_DARK, "#A0B0C0")
    }
    val legacyImported = RecallStyleOptions.fromBundle(legacyBundle)
    eq(12f, legacyImported.textSize, "legacy bundle retains size")
    eq("#010203", legacyImported.lightColor, "legacy bundle retains light color")
    eq(RecallStyleOptions.DEFAULT_NOTICE, legacyImported.noticeText, "legacy bundle receives default prompt")
    val badBundle = Bundle().apply { putInt(RecallStyleOptions.KEY_NOTICE, 9) }
    ok(runCatching { RecallStyleOptions.fromBundle(badBundle) }.exceptionOrNull() is IllegalArgumentException,
        "bundle rejects wrong prompt primitive")

    val preferences = Prefs(mapOf(
        RecallStyleOptions.KEY_SIZE to 13f,
        RecallStyleOptions.KEY_LIGHT to "#102030",
        RecallStyleOptions.KEY_DARK to "#405060",
        RecallStyleOptions.KEY_NOTICE to "自定义 {昵称}"
    ))
    val read = RecallStyleOptions.fromPreferences(preferences)
    eq(13f, read.textSize, "preferences retain legacy size")
    eq("#102030", read.lightColor, "preferences retain legacy light color")
    eq("自定义 {昵称}", read.noticeText, "preferences read custom prompt")
    eq("自定义 Alice", read.formatNotice("Alice"), "preference prompt formats actor")
    eq(RecallStyleOptions(), RecallStyleOptions.fromPreferences(null), "null preferences use defaults")
    eq(RecallStyleOptions(), RecallStyleOptions.fromPreferences(Prefs(mapOf(
        RecallStyleOptions.KEY_NOTICE to "bad\nnotice"))), "invalid persisted prompt fails closed to defaults")
    eq(RecallStyleOptions(), RecallStyleOptions.fromPreferences(Prefs(mapOf(
        RecallStyleOptions.KEY_NOTICE to 9))), "wrong persisted prompt primitive fails closed to defaults")
    eq(RecallStyleOptions.DEFAULT_NOTICE,
        RecallStyleOptions.fromPreferences(Prefs(emptyMap())).noticeText,
        "pre-existing preferences get default prompt")

    for (badStyle in listOf(RecallStyleOptions.KEY_SIZE to "13", RecallStyleOptions.KEY_SIZE to Float.NaN,
        RecallStyleOptions.KEY_LIGHT to "#123", RecallStyleOptions.KEY_DARK to 9)) {
        eq(defaults.copy(noticeText = custom.noticeText), RecallStyleOptions.fromPreferences(Prefs(map + badStyle)),
            "bad ${badStyle.first} resets the entire legacy style and preserves prompt")
    }
    for (badNotice in listOf("bad\nnotice", 9)) {
        eq(custom.copy(noticeText = RecallStyleOptions.DEFAULT_NOTICE),
            RecallStyleOptions.fromPreferences(Prefs(map + (RecallStyleOptions.KEY_NOTICE to badNotice))),
            "bad prompt preserves legacy style")
    }
    println("PASS $checks recall prompt JVM assertions")
}

'''


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def jar(cache: Path, group: str, name: str, version: str) -> Path:
    matches = list((cache / group / name / version).glob(f"*/{name}-{version}.jar"))
    if len(matches) != 1:
        raise AssertionError(f"Expected one cached artifact {name}-{version}: {matches}")
    return matches[0]


def b64(text: str) -> str:
    return base64.b64encode(text.encode("utf-8")).decode("ascii")


def fixture_code(cases: list[dict], kind: str) -> str:
    if kind == "format":
        return ",\n".join(
            f'    FormatCase({json.dumps(item["id"])}, decode("{b64(item["text"])}"), '
            f'decode("{b64(item["actor"])}"), decode("{b64(item["expected"])}"))'
            for item in cases
        )
    return ",\n".join(
        f'    NoticeCase({json.dumps(item["id"])}, decode("{b64(item["text"])}"))'
        for item in cases
    )


def source_contract(host: str) -> tuple[dict[str, Path], int]:
    root = ROOT / "overlays" / host / BASE
    sources = {
        "options": root / "config/RecallStyleOptions.kt",
        "form": root / "ui/RecallStyleForm.kt",
        "runtime": root / "xposed/ChatRowRuntime.kt",
        "store": root / "config/HostSettingsStore.kt",
    }
    missing = [str(path) for path in sources.values() if not path.is_file()]
    if missing:
        raise AssertionError(f"{host}: missing overlay source(s): {', '.join(missing)}")
    text = {key: path.read_text(encoding="utf-8") for key, path in sources.items()}
    checks = 0

    def require(condition: bool, label: str) -> None:
        nonlocal checks
        assert condition, f"{host}: {label}"
        checks += 1

    opt = text["options"]
    require(bool(re.search(
        r'data class RecallStyleOptions\s*\(\s*val textSize: Float = 10f,\s*'
        r'val lightColor: String = "#FF999999",\s*val darkColor: String = "#FFAAAAAA",\s*'
        r'val noticeText: String = DEFAULT_NOTICE', opt, re.S)),
        "old three option fields remain and noticeText is appended")
    require('const val DEFAULT_NOTICE = "{昵称}撤回了这条消息"' in opt, "exact default notice")
    require('const val KEY_NOTICE = "recall_notice_custom_text"' in opt, "stable custom notice key")
    require("textSize.isFinite()" in opt and "textSize in 8f..20f" in opt and
            "HEX.matches(it)" in opt and "validNotice(noticeText)" in opt,
            "notice validation preserves existing size and color validation")
    require(bool(re.search(
        r'fun validNotice\(value: String\)\s*=\s*value\.isNotBlank\(\)\s*&&\s*'
        r'value\.length <= 160\s*&&\s*value\.none\s*\{\s*it\.isISOControl\(\)\s*\}', opt)),
        "notice validation rejects blank, over-160, and ISO control text")
    require('fun formatNotice(actor: String): String = noticeText.replace("{昵称}", actor.take(80))' in opt,
            "formatter performs literal nickname-placeholder substitution")
    require("KEY_NOTICE to noticeText" in opt, "preference map includes notice")
    require("bundle.putString(KEY_NOTICE, noticeText)" in opt, "bundle writer includes notice")
    require("color(KEY_NOTICE, defaults.noticeText)" in opt, "bundle reader defaults and reads notice")
    require("prefs.getString(KEY_NOTICE, DEFAULT_NOTICE)" in opt and "?.takeIf(::validNotice)" in opt,
            "preference reader sanitizes the notice independently without discarding the existing style")

    form = text["form"]
    require("var notice = initial.noticeText" in form, "form draft carries notice text")
    require("RecallStyleOptions(it, light, dark, notice)" in form and "?.takeIf { it.validated() }" in form,
            "draft validation carries notice alongside legacy fields")
    require("InputFilter.LengthFilter(160)" in form, "notice edit field limits input to 160")
    require("draft.notice = s?.toString().orEmpty()" in form, "notice input updates draft")
    require('options.formatNotice("某人")' in form, "preview formats the draft prompt")
    require("draft.options()?.let { onSave(Bundle().also(it::writeTo)) }" in form,
            "save serializes validated prompt and legacy style")

    runtime = text["runtime"]
    require("val recallStyle = com.luckycry.blackearstud.config.RecallStyleOptions.fromPreferences(prefs)" in runtime,
            "row runtime reads custom recall style preferences")
    require("label(row, recallStyle.formatNotice(it), recallStyle.textSize," in runtime,
            "row runtime renders formatted custom prompt")
    require("val actor = if (options.antiRecall) actorFor(message)?.takeIf(String::isNotBlank) else null" in runtime,
            "custom notice remains gated by existing anti-recall switch")

    store = text["store"]
    operation = store[store.index('"setRecallStyle"'):store.index('"setMemberTitleOptions"')]
    require("RecallStyleOptions.allowedKeys" in operation and "extras.keySet() == legacyKeys" in operation,
            "settings store accepts complete and legacy recall-style bundles")
    require("RecallStyleOptions.fromBundle" in operation and "options.validated()" in operation,
            "settings store validates recall updates before saving")
    require("RecallStyleOptions.KEY_NOTICE in extras.keySet()" in operation and
            "options.copy(noticeText = RecallStyleOptions.fromPreferences(preferences).noticeText)" in operation,
            "legacy recall-style save preserves a previously configured notice")
    require("complete.preferenceMap()" in operation, "settings store persists all recall style fields")
    require("RecallStyleOptions.fromPreferences(preferences).writeTo(this)" in store,
            "settings snapshot exports custom recall notice")
    migrate = store[store.index("private fun migrate()"):store.index("/** Also repairs optimistic")]
    require("RecallStyleOptions.KEY_NOTICE" in migrate,
            "legacy migration excludes the custom notice key")

    return sources, checks


def compile_and_run(host: str, source: Path, fixtures: dict, compiler: list[Path], stdlib: Path,
                    annotations: Path, temp_root: Path) -> int:
    test_text = (KOTLIN_TEST
        .replace("__VALID_CASES__", fixture_code(fixtures["valid"], "notice"))
        .replace("__INVALID_CASES__", fixture_code(fixtures["invalid"], "notice"))
        .replace("__FORMAT_CASES__", fixture_code(fixtures["format"], "format")))
    host_dir = temp_root / host
    classes = host_dir / "classes"
    classes.mkdir(parents=True)
    stubs = host_dir / "AndroidStubs.kt"
    bundle = host_dir / "BundleStubs.kt"
    test = host_dir / "RecallPromptContractTest.kt"
    stubs.write_text(ANDROID_STUBS, encoding="utf-8")
    bundle.write_text(BUNDLE_STUBS, encoding="utf-8")
    test.write_text(test_text, encoding="utf-8")

    compiler_cmd = ["java", "-cp", ":".join(map(str, compiler)),
                    "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-nowarn", "-no-stdlib", "-no-reflect",
                    "-jvm-target", "21", "-classpath", ":".join(map(str, [stdlib, annotations])),
                    "-d", str(classes), str(source), str(stubs), str(bundle), str(test)]
    for command in (compiler_cmd,
                    ["java", "-cp", ":".join(map(str, [classes, stdlib, annotations])),
                     "com.luckycry.blackearstud.config.RecallPromptContractTestKt"]):
        proc = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        print(proc.stdout, end="", flush=True)
        proc.check_returncode()
        if command is not compiler_cmd:
            match = re.search(r"PASS (\d+) recall prompt JVM assertions", proc.stdout)
            if not match:
                raise AssertionError(f"{host}: missing explicit JVM assertion pass marker")
            return int(match.group(1))
    raise AssertionError("unreachable compiler flow")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", choices=["both", *HOSTS], default="both")
    parser.add_argument("--cache", type=Path, default=DEFAULT_CACHE)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    fixtures = json.loads(FIXTURES.read_text(encoding="utf-8"))
    for group in ("valid", "invalid", "format"):
        if not fixtures.get(group):
            raise AssertionError(f"fixture file must contain non-empty {group} cases")

    stdlib = jar(args.cache, "org.jetbrains.kotlin", "kotlin-stdlib", "2.4.20")
    annotations = jar(args.cache, "org.jetbrains", "annotations", "13.0")
    compiler = [jar(args.cache, "org.jetbrains.kotlin", "kotlin-compiler-embeddable", "2.4.20"),
                stdlib, annotations,
                jar(args.cache, "org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2"),
                jar(args.cache, "org.jetbrains.kotlin", "kotlin-reflect", "1.6.10")]

    hosts = HOSTS if args.host == "both" else (args.host,)
    results = []
    with tempfile.TemporaryDirectory(prefix="black-ear-recall-prompt-") as temp:
        for host in hosts:
            sources, static_checks = source_contract(host)
            before = {key: sha256(path) for key, path in sources.items()}
            print(f"VERIFY {host} recall-prompt overlay source and JVM fixtures", flush=True)
            assertions = compile_and_run(host, sources["options"], fixtures, compiler, stdlib,
                                         annotations, Path(temp))
            after = {key: sha256(path) for key, path in sources.items()}
            if before != after:
                raise AssertionError(f"{host}: production overlay source changed while verifier ran")
            results.append({"host": host, "sourceHashes": before, "staticChecks": static_checks,
                            "jvmAssertions": assertions, "productionBytesUnchanged": True})
            print(f"PASS {host} custom recall prompt ({static_checks} source checks, {assertions} JVM assertions)", flush=True)

    report = {
        "passed": len(results) == len(hosts),
        "scope": "Exact RecallStyleOptions source compiled and exercised on JVM Bundle/SharedPreferences fakes; both UI, HostSettingsStore and ChatRowRuntime overlays read-only contract checked. No device, WeChat, rendering, Gradle or real settings write.",
        "fixtureFile": str(FIXTURES.relative_to(ROOT)),
        "results": results,
    }
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
