#!/usr/bin/env python3
"""Focused smali/JVM ABI and shared D8 Backport closure regressions."""

import importlib.util
from pathlib import Path
import struct
import tempfile
import unittest
import zipfile


ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location("apk_patch", ROOT / "tools/patch-original-apk.py")
PATCH = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PATCH)


def fixture_classfile(owner, parent=None, methods=(), fields=(), interfaces=(), access=0x0001):
    pool = []

    def utf8(value):
        payload = value.encode("utf-8")
        pool.append(b"\x01" + struct.pack(">H", len(payload)) + payload)
        return len(pool)

    def cls(value):
        index = utf8(value[1:-1])
        pool.append(b"\x07" + struct.pack(">H", index))
        return len(pool)

    this, super_index = cls(owner), cls(parent) if parent else 0
    interface_indexes = [cls(value) for value in interfaces]
    sections = []
    for kind, members in (("fields", fields), ("methods", methods)):
        section = bytearray(struct.pack(">H", len(members)))
        for signature, flags in members:
            if kind == "fields":
                name, desc = signature.split(":", 1)
            else:
                name, desc = signature.split("(", 1)
                desc = "(" + desc
            section.extend(struct.pack(">4H", flags, utf8(name), utf8(desc), 0))
        sections.append(section)
    return (struct.pack(">I3H", 0xCAFEBABE, 0, 65, len(pool) + 1) + b"".join(pool)
            + struct.pack(">4H", access, this, super_index, len(interface_indexes))
            + b"".join(struct.pack(">H", i) for i in interface_indexes)
            + b"".join(sections) + b"\0\0")


def smali_fixture(owner, body="", parent="Ljava/lang/Object;", flags="public"):
    with tempfile.TemporaryDirectory(prefix="smali-abi-") as directory:
        path = Path(directory) / "Fixture.smali"
        path.write_text(f".class {flags} {owner}\n.super {parent}\n{body}", encoding="utf-8")
        return PATCH.smali_record(path, "classes7.dex")


class SmaliDeclarationTests(unittest.TestCase):
    def parse(self, declaration):
        with tempfile.TemporaryDirectory(prefix="smali-parser-") as directory:
            path = Path(directory) / "Fixture.smali"
            path.write_text(declaration + "\n.super Ljava/lang/Object;\n"
                            ".field value:I\n.method public run()V\n"
                            "    return-void\n.end method\n", encoding="utf-8")
            return PATCH.smali_record(path, "classes.dex")

    def test_package_private_without_flags(self):
        record = self.parse(".class Lkotlin/ContextParametersKt__ContextKt;")
        self.assertEqual(record["owner"], "Lkotlin/ContextParametersKt__ContextKt;")
        self.assertEqual(record["parents"], ["Ljava/lang/Object;"])
        self.assertEqual(record["methods"], {"run()V"})
        self.assertEqual(record["fields"], {"value:I"})

    def test_access_flags(self):
        for flags in ("public", "public final", "public abstract interface"):
            with self.subTest(flags=flags):
                self.assertEqual(self.parse(f".class {flags} Lfixture/Example;")["owner"],
                                 "Lfixture/Example;")

    def test_horizontal_whitespace(self):
        self.assertEqual(self.parse(".class\tLfixture/Example;\t")["owner"],
                         "Lfixture/Example;")

    def test_invalid_or_multiline_descriptor_fails_closed(self):
        for declaration in (".class public fixture/Example;", ".class Lfixture/Example",
                            ".class\nLfixture/Example;", ".class Lfixture/Bad Name;"):
            with self.subTest(declaration=declaration):
                with self.assertRaisesRegex(RuntimeError, "missing class declaration"):
                    self.parse(declaration)


class TargetFamilyPolicyTests(unittest.TestCase):
    def test_new_and_existing_family_dex_mapping(self):
        self.assertEqual(set(PATCH.EXPECTED_DEX), set(PATCH.TARGETS))
        for host, dex in (("v8080", "classes10.dex"), ("v8081", "classes3.dex")):
            for name in ("HostSettingsScreen", "ModuleColorForm", "SettingsHome", "CapsuleSwitch",
                         "CapsuleGeometry", "ModuleUiStyle"):
                with self.subTest(host=host, name=name):
                    self.assertEqual(PATCH.EXPECTED_DEX[PATCH.PREFIX + host + "/ui/" + name], dex)
        for host, dex in (("v8080", "classes8.dex"), ("v8081", "classes6.dex")):
            self.assertEqual(PATCH.EXPECTED_DEX[PATCH.PREFIX + host + "/config/HostSettingsStore"], dex)
            self.assertEqual(PATCH.EXPECTED_DEX[
                PATCH.PREFIX + host + "/xposed/ChatQuickBarRuntime"], "classes7.dex")
        self.assertEqual(set(PATCH.EXPECTED_DEX.values()), {f'classes{i}.dex' for i in (3, 6, 7, 8, 10)})
        self.assertCountEqual([family for _, families in PATCH.SOURCE_GROUPS for family in families], PATCH.TARGETS)
        self.assertIsNone(PATCH.family(PATCH.PREFIX + "v8080/ui/ModuleUiStyleKt"))

    def test_unknown_class_is_rejected_and_nested_targets_are_allowed(self):
        settings = PATCH.PREFIX + "v8080/ui/SettingsHome"
        capsule = PATCH.PREFIX + "v8080/ui/CapsuleSwitch"
        PATCH.validate_emitted_classes([settings, settings + "$Entry"], {settings}, "fixture")
        PATCH.validate_emitted_classes(
            [capsule, PATCH.PREFIX + "v8080/ui/CapsuleGeometry$Shape"],
            {capsule, PATCH.PREFIX + "v8080/ui/CapsuleGeometry"}, "shared fixture")
        for emitted in (PATCH.PREFIX + "v8080/ui/UnapprovedHelper",
                        PATCH.PREFIX + "v8081/ui/SettingsHome$Unexpected"):
            with self.subTest(emitted=emitted):
                with self.assertRaisesRegex(RuntimeError, "non-family class"):
                    PATCH.validate_emitted_classes([emitted], {settings}, "fixture")

    def test_capsule_switch_source_is_one_group_for_two_families(self):
        for host in ("v8080", "v8081"):
            path = PATCH.PREFIX + host + "/ui/CapsuleSwitch.kt"
            matches = [allowed for source, allowed in PATCH.SOURCE_GROUPS if source == path]
            self.assertEqual(len(matches), 1)
            self.assertEqual(set(matches[0]), {
                PATCH.PREFIX + host + "/ui/CapsuleSwitch",
                PATCH.PREFIX + host + "/ui/CapsuleGeometry",
            })

    def test_settings_and_module_style_sources_exist_for_both_engines(self):
        source_map = {source: set(allowed) for source, allowed in PATCH.SOURCE_GROUPS}
        for host in ("v8080", "v8081"):
            for name in ("SettingsHome", "ModuleUiStyle"):
                path = PATCH.PREFIX + host + "/ui/" + name + ".kt"
                self.assertEqual(source_map[path], {PATCH.PREFIX + host + "/ui/" + name})

    def test_original_new_family_absence_and_dex_lock(self):
        host = PATCH.PREFIX + "v8080/ui/HostSettingsScreen"
        settings = PATCH.PREFIX + "v8080/ui/SettingsHome"
        valid = {
            "L" + host + ";": {"dex": "classes10.dex"},
            "L" + settings + "$Entry;": {"dex": "classes10.dex"},
        }
        PATCH.validate_original_family_dex(valid)
        with self.assertRaisesRegex(RuntimeError, "unexpected original family DEX"):
            PATCH.validate_original_family_dex({"L" + settings + ";": {"dex": "classes3.dex"}})
        module_style = PATCH.PREFIX + "v8080/ui/ModuleUiStyle"
        with self.assertRaisesRegex(RuntimeError, "unexpectedly exists in original APK"):
            PATCH.validate_original_family_dex({"L" + module_style + ";": {"dex": "classes10.dex"}})


class ClassfileAbiTests(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory(prefix="classfile-abi-")
        jar = Path(self.directory.name) / "android-fixture.jar"
        self.object = "Ljava/lang/Object;"
        self.view = "Landroid/view/ViewGroup;"
        self.scroll = "Landroid/widget/HorizontalScrollView;"
        self.own = "L" + PATCH.TARGETS[0] + "$Fixture;"
        with zipfile.ZipFile(jar, "w") as archive:
            for owner, payload in {
                self.object: fixture_classfile(self.object, methods=(("<init>()V", 1),)),
                self.view: fixture_classfile(self.view, self.object,
                                            methods=(("addView(Landroid/view/View;)V", 1),
                                                     ("protectedMethod()V", 4), ("privateMethod()V", 2)),
                                            fields=(("PUBLIC:I", 9), ("PRIVATE:I", 2))),
                self.scroll: fixture_classfile(self.scroll, self.view,
                                              methods=(("setFillViewport(Z)V", 1),)),
                "Lfixture/Interface;": fixture_classfile("Lfixture/Interface;", self.object,
                                                         methods=(("staticOnly()V", 9),), access=0x0601),
            }.items():
                archive.writestr(owner[1:-1] + ".class", payload)
        self.external = PATCH.ExternalClasses([jar])
        self.records = {self.own: smali_fixture(self.own, parent=self.scroll)}

    def tearDown(self):
        self.external.close()
        self.directory.cleanup()

    def resolve(self, kind, signature):
        return PATCH.resolves(self.records, kind, self.own, signature, external=self.external)

    def test_exact_platform_methods_and_multilevel_inheritance(self):
        self.assertTrue(self.resolve("methods", "setFillViewport(Z)V"))
        self.assertTrue(self.resolve("methods", "addView(Landroid/view/View;)V"))
        self.assertTrue(self.resolve("methods", "protectedMethod()V"))

    def test_overload_return_type_and_unknown_method_fail(self):
        for signature in ("setFillViewport(I)V", "setFillViewport(Z)I", "invented()V"):
            with self.subTest(signature=signature):
                self.assertFalse(self.resolve("methods", signature))

    def test_private_members_and_inherited_constructor_fail(self):
        self.assertFalse(self.resolve("methods", "privateMethod()V"))
        self.assertFalse(self.resolve("methods", "<init>()V"))
        self.assertTrue(self.resolve("fields", "PUBLIC:I"))
        self.assertFalse(self.resolve("fields", "PRIVATE:I"))

    def test_missing_external_class_is_not_assumed_present(self):
        self.assertFalse(PATCH.resolves({}, "class", "Lmissing/Platform;", "", external=self.external))
        self.assertFalse(PATCH.resolves({}, "methods", self.scroll, "setFillViewport(Z)V"))

    def test_static_interface_method_is_not_inherited(self):
        self.records[self.own]["parents"] = ["Lfixture/Interface;"]
        self.assertFalse(self.resolve("methods", "staticOnly()V"))
        self.assertTrue(PATCH.resolves({}, "methods", "Lfixture/Interface;", "staticOnly()V",
                                       external=self.external))

    def test_invalid_classfiles_fail_closed(self):
        payload = fixture_classfile(self.object)
        for value in (b"", payload[:-1], payload + b"x", b"xxxx" + payload[4:]):
            with self.subTest(length=len(value)):
                with self.assertRaises(RuntimeError):
                    PATCH.classfile_record(value, "invalid fixture")

    def test_audit_resolves_new_inherited_ref_but_not_invented_ref(self):
        caller = smali_fixture(self.own, f".method public run()V\n"
                               f"invoke-virtual {{p0, p1}}, {self.own}->setFillViewport(Z)V\n"
                               "return-void\n.end method\n", parent=self.scroll)
        PATCH.audit_abi({self.own: caller}, {self.own: caller}, self.external)
        caller["text"] = caller["text"].replace("setFillViewport(Z)V", "invented(Z)V")
        with self.assertRaisesRegex(RuntimeError, "ABI audit failed"):
            PATCH.audit_abi({self.own: caller}, {self.own: caller}, self.external)


class BackportClosureTests(unittest.TestCase):
    def setUp(self):
        self.primary = "L" + PATCH.TARGETS[1] + ";"
        self.helper = self.primary[:-1] + "$$ExternalSyntheticBackport0;"
        self.helper2 = self.primary[:-1] + "$$ExternalSyntheticBackport1;"
        self.caller = "L" + PATCH.PREFIX + "v8081/xposed/WechatLiquidBottomBarRuntime$$ExternalSyntheticTypeSwitchClass0;"
        self.original = {
            self.primary: smali_fixture(self.primary),
            self.helper: self.helper_record(self.helper),
            self.caller: smali_fixture(self.caller, self.call(self.helper)),
        }
        self.replacement = {self.primary: smali_fixture(self.primary)}
        self.external = {"Ljava/lang/Object;": dict(owner="Ljava/lang/Object;", parents=[], methods=set(), fields=set())}

    @staticmethod
    def call(owner):
        return (".method public static synthetic m(II)I\n"
                f"invoke-static {{p0, p1}}, {owner}->m(II)I\nreturn p0\n.end method\n")

    def helper_record(self, owner, body=None):
        return smali_fixture(owner, body or ".method public static synthetic m(II)I\nreturn p0\n.end method\n",
                             flags="public final synthetic")

    def test_only_nonfamily_incoming_helper_is_retained_and_audited(self):
        retained, seeds = PATCH.retain_backport_helpers(self.original, self.replacement, self.external)
        self.assertEqual(set(retained), {self.helper})
        self.assertEqual({seed["caller"] for seed in seeds}, {self.caller})
        PATCH.audit_abi(self.original, self.replacement, self.external, retained)

    def test_no_unchanged_incoming_means_no_old_helper(self):
        del self.original[self.caller]
        retained, seeds = PATCH.retain_backport_helpers(self.original, self.replacement, self.external)
        self.assertEqual(retained, {})
        self.assertEqual(seeds, [])

    def test_backport_dependency_closure_is_retained(self):
        self.original[self.helper] = self.helper_record(self.helper, self.call(self.helper2))
        self.original[self.helper2] = self.helper_record(self.helper2)
        retained, _ = PATCH.retain_backport_helpers(self.original, self.replacement, self.external)
        self.assertEqual(set(retained), {self.helper, self.helper2})
        PATCH.audit_abi(self.original, self.replacement, self.external, retained)

    def test_backlink_to_main_family_logic_fails(self):
        self.original[self.helper] = self.helper_record(self.helper, self.call(self.primary))
        with self.assertRaisesRegex(RuntimeError, "non-Backport logic"):
            PATCH.retain_backport_helpers(self.original, self.replacement, self.external)

    def test_missing_nonbackport_family_class_fails(self):
        missing = self.primary[:-1] + "$RemovedNested;"
        self.original[self.caller] = smali_fixture(self.caller, self.call(missing))
        with self.assertRaisesRegex(RuntimeError, "missing non-Backport"):
            PATCH.retain_backport_helpers(self.original, self.replacement, self.external)

    def test_backport_method_mismatch_still_fails_audit(self):
        self.original[self.helper]["methods"] = {"m(I)I"}
        retained, _ = PATCH.retain_backport_helpers(self.original, self.replacement, self.external)
        with self.assertRaisesRegex(RuntimeError, "ABI audit failed"):
            PATCH.audit_abi(self.original, self.replacement, self.external, retained)

    def test_stateful_or_nonstatic_helper_fails(self):
        self.original[self.helper] = smali_fixture(
            self.helper, ".field public value:I\n.method public m(II)I\nreturn p0\n.end method\n",
            flags="public final synthetic")
        with self.assertRaisesRegex(RuntimeError, "non-stateless"):
            PATCH.retain_backport_helpers(self.original, self.replacement, self.external)

    def test_missing_external_dependency_is_not_allowed(self):
        self.original[self.helper] = self.helper_record(self.helper, self.call("Lmissing/Platform;"))
        with self.assertRaisesRegex(RuntimeError, "unresolved external Backport dependency"):
            PATCH.retain_backport_helpers(self.original, self.replacement, self.external)


if __name__ == "__main__":
    unittest.main()
