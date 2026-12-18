#!/usr/bin/env python3
"""Compile the real data-only WechatThemeArchive with cached Kotlin, then test it on JVM.

No Android, Gradle resolution, APK, WeChat installation or phone database is used.
The supplied theme ZIP is opened read-only, never extracted or sent anywhere.
Synthetic expanded-size attacks are streamed into tiny DEFLATED ZIPs; even the
six-by-eight-MiB total-size case occupies less than one MiB on disk.
"""
from pathlib import Path
import argparse
import base64
import hashlib
import json
import shlex
import struct
import subprocess
import tempfile
import warnings
import zipfile

VERSION = "2.4.20"
DEFAULT_CACHE = Path("/root/workspace/blackearstud-build-env/gradle-user/caches/modules-2/files-2.1")
DEFAULT_REAL_ZIP = Path("/root/.dsh/attachments/v1/files/13/133a5369b5c93948eb4029f567ff13827365ba47dd4aac77447399596fb4de76/柔风12.19_102810.zip")
MIB = 1024 * 1024
CONFIG = b'{"name":"synthetic","enabled":true}'
JPEG = b"\xff\xd8\xff\xe0synthetic-jpeg-data\xff\xd9"

KOTLIN = r'''
import com.luckycry.blackearstud.core.WechatThemeArchive
import java.io.File
import java.nio.charset.CharacterCodingException
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipException

private var assertions = 0
private val failures = mutableListOf<String>()
private fun verify(label: String, test: () -> Unit) {
    assertions++
    try { test() } catch (e: Exception) {
        failures += "$label: ${e.javaClass.simpleName}: ${e.message}"
    }
}
private fun rejected(label: String, message: String? = null, action: () -> Unit) = verify(label) {
    var rejection: Exception? = null
    try { action() } catch (e: Exception) { rejection = e }
    val error = rejection ?: error("accepted rejected input")
    check(error is IllegalArgumentException || error is CharacterCodingException || error is ZipException) {
        "unexpected exception ${error.javaClass.name}"
    }
    check(message == null || error.message.orEmpty().contains(message)) { "wrong rejection: ${error.message}" }
}
private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
private fun tree(root: File) = root.walkTopDown().map { it.relativeTo(root).path }.toSet()

fun main(args: Array<String>) {
    val base = File(args[0])
    val fixtures = File(base, "fixtures")
    val originalTree = tree(base)
    fun read(name: String) = WechatThemeArchive.read(File(fixtures, "$name.zip"))
    fun reject(name: String, message: String? = null) = rejected(name, message) { read(name) }
    val expectedConfig = File(base, "expected-settings.bin").readText(Charsets.UTF_8).removePrefix("\uFEFF")
    val real = WechatThemeArchive.read(File(args[1]))
    verify("real uploaded ZIP accepted") { check(real.assets.isNotEmpty()) }
    verify("real root preserved") { check(real.name == File(base, "expected-root.txt").readText().take(64)) }
    verify("real settings is exact UTF-8 String") { check(real.settings == expectedConfig) }
    val manifest = File(base, "expected-assets.tsv").readLines().filter(String::isNotEmpty)
    var jpegCount = 0
    var aliasCount = 0
    for ((index, line) in manifest.withIndex()) {
        val parts = line.split('\t')
        val relative = String(Base64.getDecoder().decode(parts[0]), Charsets.UTF_8)
        val folder = relative.substringBefore('/')
        val physicalName = relative.substringAfter('/')
        val extension = physicalName.substringAfterLast('.', "")
        val stem = physicalName.substringBeforeLast('.', physicalName)
        val alias = extension.isNotEmpty() && stem.endsWith(".$extension")
        val requested = if (alias) stem else physicalName
        if (alias) aliasCount++
        if (parts[2] == "jpeg") jpegCount++
        verify("real asset $index: exact/alias bytes and magic") {
            val raw = requireNotNull(real.assets[relative])
            check(digest(raw) == parts[1])
            val bytes = real.image(folder, requested)
            if (raw.isEmpty()) {
                // The real upload contains empty exporter placeholders, not images.
                check(bytes == null)
            } else {
                check(digest(requireNotNull(bytes)) == parts[1])
                if (parts[2] == "jpeg") check(bytes.take(3) == listOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()))
            }
        }
    }
    verify("real alias coverage exists") { check(aliasCount > 0) }
    verify("real JPEG magic despite legacy suffix exists") { check(jpegCount > 0) }
    verify("real asset count") { check(real.assets.size == manifest.size) }

    verify("rooted archive") {
        val data = read("valid-root")
        check(data.name == "theme")
        check(data.settings == "{\"name\":\"synthetic\",\"enabled\":true}")
        check(data.assets.keys == setOf("images/card.png", "icons/home.png.png"))
    }
    verify("rootless archive") { check(read("valid-noroot").name == "导入主题") }
    verify("UTF-8 BOM accepted and removed once") { check(read("bom").settings == "{}") }
    verify("UTF-8 Unicode preserved") { check(read("unicode").settings == "{\"label\":\"柔风🌿\"}") }
    verify("90-key settings is an opaque exact String") {
        check(read("ninety-keys").settings == File(base, "ninety-settings.bin").readText())
    }
    verify("exact image JPEG magic not filename extension") {
        val bytes = requireNotNull(read("valid-root").image("images", "card.png"))
        check(bytes.take(3) == listOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()))
    }
    verify("images repeated-extension alias") {
        check(read("alias-only").image("images", "card.png")!!.contentEquals(read("valid-root").image("images", "card.png")!!))
    }
    verify("icons repeated-extension alias") { check(read("valid-root").image("icons", "home.png") != null) }
    verify("same-content exact and alias accepted") { check(read("alias-same").image("images", "card.png") != null) }
    verify("same-content settings duplicate-extension accepted") { check(read("settings-same").settings == "{}") }
    verify("missing image returns null") { check(read("valid-root").image("images", "missing.png") == null) }
    verify("empty exact image uses nonempty alias") { check(read("alias-empty-exact").image("images", "card.png") != null) }
    verify("empty images return null") { check(read("empty-image").image("images", "card.png") == null) }
    verify("case-sensitive asset identity") { check(read("valid-root").image("images", "CARD.PNG") == null) }
    verify("extensionless exact asset") { check(read("extensionless").image("icons", "home")!!.contentEquals(byteArrayOf(7))) }
    rejected("conflicting exact/alias images rejected on lookup", "Ambiguous asset alias") {
        read("alias-conflict").image("images", "card.png")
    }
    rejected("conflicting exact/alias icons rejected on lookup", "Ambiguous asset alias") {
        read("icon-alias-conflict").image("icons", "home.png")
    }
    val valid = read("valid-root")
    rejected("invalid asset folder") { valid.image("scripts", "run.sh") }
    for ((index, name) in listOf("", ".", "..", "../x", "/x", "a/b", "a\\b", "C:x", "a\u0001b", "a\nb", "x".repeat(161)).withIndex()) {
        rejected("unsafe lookup name $index") { valid.image("images", name) }
    }
    verify("160-character asset name allowed") { check(valid.image("images", "x".repeat(160)) == null) }

    val pathCases = listOf("path-parent", "path-parent-inner", "path-absolute", "path-backslash",
        "path-colon", "path-control", "path-newline", "path-empty-segment", "path-dot-segment",
        "path-depth", "path-too-long", "path-empty-directory", "path-double-trailing-separator")
    for (name in pathCases) reject(name, "Archive path rejected")
    reject("nested-assets", "Nested assets rejected")
    reject("nested-settings", "Unsupported theme root")
    reject("mixed-roots", "Mixed archive roots")
    reject("mixed-root-and-rootless", "Mixed archive roots")
    reject("multiple-settings", "Expected one settings.json")
    reject("no-config", "Expected one settings.json")
    reject("alias-config-only", "Expected one settings.json")
    reject("empty-archive", "Archive entry count rejected")
    reject("duplicate-entry", "Archive path rejected")
    reject("duplicate-settings-entry", "Archive path rejected")
    reject("settings-conflict", "Conflicting configuration copies")
    reject("invalid-utf8")
    reject("truncated-utf8")
    verify("128-KiB settings boundary accepted") { check(read("config-at-limit").settings.length == 128 * 1024) }
    reject("config-over-limit", "Expanded archive rejected")
    reject("config-alias-over-limit", "Expanded archive rejected")
    verify("256-entry boundary accepted") { check(read("entry-count-at-limit").settings == "{}") }
    reject("entry-count-over-limit", "Archive entry count rejected")
    verify("8-MiB asset boundary accepted") { check(read("entry-at-limit").assets["images/large.bin"]!!.size == 8 * 1024 * 1024) }
    reject("entry-over-limit", "Archive entry size rejected")
    reject("stream-entry-over-limit", "Expanded archive rejected")
    reject("total-expanded-over-limit", "Expanded archive rejected")
    reject("bad-crc", "Archive integrity rejected")
    reject("wrong-size", "Archive integrity rejected")
    rejected("missing archive", "Archive size rejected") { WechatThemeArchive.read(File(fixtures, "absent.zip")) }
    rejected("empty file", "Archive size rejected") { WechatThemeArchive.read(File(fixtures, "empty-file.zip")) }
    rejected("directory as archive", "Archive size rejected") { WechatThemeArchive.read(fixtures) }
    verify("public limits retain expected bounded contract") {
        check(WechatThemeArchive.MAX_ARCHIVE_BYTES == 20L * 1024 * 1024)
        check(WechatThemeArchive.MAX_TOTAL_BYTES == 40L * 1024 * 1024)
        check(WechatThemeArchive.MAX_ENTRY_BYTES == 8 * 1024 * 1024)
    }
    verify("data-only archive accepted; script and link-like data ignored") {
        val data = read("data-only")
        check(data.settings == "{}")
        check(data.assets.isEmpty())
    }
    verify("scripts did not execute") { check(!File(base, "SCRIPT_MUST_NOT_RUN").exists()) }
    verify("ZIP paths were never extracted or materialized") { check(tree(base) == originalTree) }
    println("JVM assertions: $assertions; passed: ${assertions - failures.size}; failed: ${failures.size}")
    failures.forEach { System.err.println("FAIL: $it") }
    check(failures.isEmpty()) { "${failures.size} JVM assertion(s) failed" }
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path, default=DEFAULT_CACHE)
    parser.add_argument("--real-zip", type=Path, default=DEFAULT_REAL_ZIP,
                        help="required read-only uploaded fixture; never silently skipped")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    production = root / "app/src/main/java/com/luckycry/blackearstud/core/WechatThemeArchive.kt"

    def jar(group, artifact, version):
        matches = list((args.cache / group / artifact / version).glob(f"*/{artifact}-{version}.jar"))
        if len(matches) != 1:
            raise RuntimeError(f"Expected one cached {artifact} {version}; found {len(matches)}")
        return str(matches[0])

    compiler = jar("org.jetbrains.kotlin", "kotlin-compiler-embeddable", VERSION)
    stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", VERSION)
    reflect = jar("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10")
    annotations = jar("org.jetbrains", "annotations", "13.0")
    coroutines = jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.10.2")
    python_assertions = 0

    def ensure(condition, description):
        nonlocal python_assertions
        python_assertions += 1
        if not condition:
            raise AssertionError(description)

    def identity(path):
        stat = path.stat()
        return (stat.st_size, stat.st_mtime_ns, hashlib.sha256(path.read_bytes()).hexdigest())

    uploaded = args.real_zip.resolve(strict=True)
    before = identity(uploaded)
    source_before = identity(production)
    with tempfile.TemporaryDirectory(prefix="blackearstud-wechat-archive-") as temporary:
        base = Path(temporary)
        fixtures = base / "fixtures"
        fixtures.mkdir()
        execution = base / "execution"
        execution.mkdir()
        classes = base / "classes"
        classes.mkdir()
        harness = base / "WechatThemeArchiveRegression.kt"
        harness.write_text(KOTLIN, encoding="utf-8")
        with zipfile.ZipFile(uploaded, "r") as real:
            configs = [i for i in real.infolist() if not i.is_dir() and
                       (i.filename == "settings.json" or i.filename.endswith("/settings.json"))]
            ensure(len(configs) == 1, "uploaded fixture must have exactly one settings.json")
            config = configs[0]
            prefix = config.filename.removesuffix("settings.json")
            settings = real.read(config)
            parsed = json.loads(settings.decode("utf-8-sig"))
            ensure(isinstance(parsed, dict) and len(parsed) == 90, "uploaded settings must contain 90 keys")
            (base / "expected-settings.bin").write_bytes(settings)
            (base / "expected-root.txt").write_text(prefix.rstrip("/") or "导入主题", encoding="utf-8")
            manifest = []
            for entry in real.infolist():
                relative = entry.filename.removeprefix(prefix)
                if entry.is_dir() or not relative.startswith(("images/", "icons/")):
                    continue
                data = real.read(entry)
                manifest.append("\t".join((base64.b64encode(relative.encode()).decode(),
                                           hashlib.sha256(data).hexdigest(),
                                           "jpeg" if data.startswith(b"\xff\xd8\xff") else "other")))
            ensure(bool(manifest), "uploaded fixture must have image assets")
            (base / "expected-assets.tsv").write_text("\n".join(manifest) + "\n", encoding="utf-8")

        # Integer payloads are expanded byte counts, streamed directly through DEFLATE.
        # No expanded attack file is ever written to disk.
        def make(name, entries):
            path = fixtures / (name + ".zip")
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)  # intentional duplicate names
                with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
                    for member, payload in entries:
                        if isinstance(payload, int):
                            with archive.open(member, "w") as output:
                                chunk = b"0" * 65536
                                remaining = payload
                                while remaining:
                                    n = min(remaining, len(chunk))
                                    output.write(chunk[:n])
                                    remaining -= n
                        else:
                            archive.writestr(member, payload)
            ensure(path.stat().st_size < MIB, f"synthetic fixture {name} must stay below one MiB")
            return path

        def basic(name, extra=(), prefix="theme/", config=b"{}"):
            return make(name, [(prefix + "settings.json", config),
                               *((prefix + key, value) for key, value in extra)])

        basic("valid-root", [("images/card.png", JPEG), ("icons/home.png.png", JPEG)], config=CONFIG)
        basic("valid-noroot", prefix="", config=CONFIG)
        basic("bom", config=b"\xef\xbb\xbf{}")
        basic("unicode", config='{"label":"柔风🌿"}'.encode())
        ninety = json.dumps({f"key{i:02}": i for i in range(90)}, separators=(",", ":")).encode()
        (base / "ninety-settings.bin").write_bytes(ninety)
        basic("ninety-keys", config=ninety)
        basic("alias-only", [("images/card.png.png", JPEG)])
        basic("alias-same", [("images/card.png", JPEG), ("images/card.png.png", JPEG)])
        basic("alias-conflict", [("images/card.png", JPEG), ("images/card.png.png", b"different")])
        basic("icon-alias-conflict", [("icons/home.png", JPEG), ("icons/home.png.png", b"different")])
        basic("alias-empty-exact", [("images/card.png", b""), ("images/card.png.png", JPEG)])
        basic("empty-image", [("images/card.png", b"")])
        basic("extensionless", [("icons/home", b"\x07")])
        basic("settings-same", [("settings.json.json", b"{}")])
        basic("settings-conflict", [("settings.json.json", b'{"different":true}')])
        bad_paths = {
            "path-parent": "../escape", "path-parent-inner": "theme/../escape",
            "path-absolute": "/escape", "path-backslash": "theme\\escape",
            "path-colon": "C:/escape", "path-control": "theme/a\x01b",
            "path-newline": "theme/a\nb", "path-empty-segment": "theme//escape",
            "path-dot-segment": "theme/./escape", "path-depth": "a/b/c/d/e/f",
            "path-too-long": "theme/" + "x" * 507, "path-empty-directory": "/",
            "path-double-trailing-separator": "theme//",
        }
        for name, member in bad_paths.items():
            make(name, [("theme/settings.json", b"{}"), (member, b"")])
        basic("nested-assets", [("images/nested/card.png", JPEG)])
        make("nested-settings", [("outer/theme/settings.json", b"{}")])
        make("mixed-roots", [("theme/settings.json", b"{}"), ("other/data", b"x")])
        make("mixed-root-and-rootless", [("theme/settings.json", b"{}"), ("data", b"x")])
        make("multiple-settings", [("theme/settings.json", b"{}"), ("other/settings.json", b"{}")])
        make("no-config", [("theme/images/card.png", JPEG)])
        make("alias-config-only", [("settings.json.json", b"{}")])
        make("empty-archive", [])
        basic("duplicate-entry", [("images/x", b"same"), ("images/x", b"same")])
        make("duplicate-settings-entry", [("settings.json", b"{}"), ("settings.json", b"{}")])
        basic("invalid-utf8", config=b'{"text":"\xc3("}')
        basic("truncated-utf8", config=b"\xe4\xb8")
        basic("config-at-limit", config=b"{}" + b" " * (128 * 1024 - 2))
        basic("config-over-limit", config=128 * 1024 + 1)
        basic("config-alias-over-limit", [("settings.json.json", 128 * 1024 + 1)])
        basic("entry-count-at-limit", [(f"ignored-{i}", b"") for i in range(255)])
        basic("entry-count-over-limit", [(f"ignored-{i}", b"") for i in range(256)])
        basic("entry-at-limit", [("images/large.bin", 8 * MIB)])
        basic("entry-over-limit", [("images/large.bin", 8 * MIB + 1)])
        basic("total-expanded-over-limit", [(f"ignored-{i}", 8 * MIB) for i in range(6)])

        # Patch only a tiny central directory, not the inflater payload. This checks
        # production's streaming bound instead of trusting declared uncompressed size.
        def patch_central(source, destination, member, field, value):
            data = bytearray(source.read_bytes())
            with zipfile.ZipFile(source) as archive:
                pos = archive.start_dir
            while data[pos:pos + 4] == b"PK\x01\x02":
                name_len, extra_len, comment_len = struct.unpack_from("<HHH", data, pos + 28)
                name = data[pos + 46:pos + 46 + name_len].decode("utf-8")
                if name == member:
                    struct.pack_into("<I", data, pos + field, value)
                    destination.write_bytes(data)
                    return
                pos += 46 + name_len + extra_len + comment_len
            raise RuntimeError("central directory member not found")

        patch_central(fixtures / "entry-over-limit.zip", fixtures / "stream-entry-over-limit.zip",
                      "theme/images/large.bin", 24, 1)
        corrupt = basic("integrity-template", [("images/card.png", JPEG)])
        patch_central(corrupt, fixtures / "bad-crc.zip", "theme/images/card.png", 16, 0)
        patch_central(corrupt, fixtures / "wrong-size.zip", "theme/images/card.png", 24, len(JPEG) - 1)
        (fixtures / "empty-file.zip").write_bytes(b"")
        sentinel = base / "SCRIPT_MUST_NOT_RUN"
        make("data-only", [
            ("theme/settings.json", b"{}"),
            ("theme/scripts/run.sh", f"#!/bin/sh\ntouch '{sentinel}'\n".encode()),
            ("theme/scripts/run.py", f"from pathlib import Path\nPath({str(sentinel)!r}).touch()\n".encode()),
            ("theme/classes.dex", b"not executable; inert archive bytes"),
            ("theme/links/data", b"../../must-not-be-created"),
            ("theme/README.txt", b"untrusted data only"),
        ])
        synthetic = list(fixtures.iterdir())
        synthetic_bytes = sum(path.stat().st_size for path in synthetic)
        ensure(synthetic_bytes < MIB, "all synthetic ZIPs together must stay below one MiB")
        print(f"Synthetic ZIP fixtures: {len(synthetic)}; total on-disk bytes: {synthetic_bytes}", flush=True)
        compile_command = ["java", "-cp", ":".join([compiler, stdlib, reflect, annotations, coroutines]),
                           "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler", "-no-stdlib", "-no-reflect",
                           "-jvm-target", "21", "-classpath", ":".join([stdlib, annotations]),
                           "-d", str(classes), str(production), str(harness)]
        print("Compiling real production source:", production, flush=True)
        print("Compiler command:", shlex.join(compile_command), flush=True)
        subprocess.run(compile_command, check=True, cwd=root)
        print("Compiler exit: 0", flush=True)
        runtime_command = ["java", "-Xmx256m", "-cp", ":".join([str(classes), stdlib]),
                           "WechatThemeArchiveRegressionKt", str(base), str(uploaded)]
        print("JVM command:", shlex.join(runtime_command), flush=True)
        result = subprocess.run(runtime_command, check=False, cwd=execution)
        print("JVM exit:", result.returncode, flush=True)
        ensure(identity(uploaded) == before, "uploaded ZIP content and mtime must remain unchanged")
        ensure(identity(production) == source_before, "production source must remain unchanged by this test")
        print(f"Python fixture/safety assertions: {python_assertions}; passed: {python_assertions}", flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
    print("PASS: real source compiled and JVM regression passed; temporary files removed", flush=True)


if __name__ == "__main__":
    main()
