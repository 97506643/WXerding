#!/usr/bin/env python3
"""Static contract checks for the two account-isolated close-friend engines."""
from pathlib import Path
import json

repo = Path(__file__).resolve().parents[3]
overlays = repo / "overlays"
checks = 0

def check(value, label):
    global checks
    assert value, label
    checks += 1

for label in ("v8080", "v8081"):
    base = overlays / label / "app/src/main/java/com/luckycry/blackearstud"
    options = (base / "config/CloseFriendOptions.kt").read_text()
    runtime = (base / "xposed/CloseFriendRuntime.kt").read_text()
    store = (base / "config/HostSettingsStore.kt").read_text()
    ui = (base / "ui/HostSettingsScreen.kt").read_text()
    module = (base / "xposed/BlackEarStudModule.kt").read_text()
    picker = (repo / "engines/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/MomentsContactPicker.kt").read_text()

    check("KEY_HIDE_CONVERSATIONS" in options and "KEY_HIDE_CONTACTS" in options and "KEY_HIDE_HISTORY" in options and
          "KEY_HIDE_AT_SOMEONE" in options and "DEFAULT_HIDE_AT_SOMEONE = false" in options,
          label + " has independent hide settings")
    check("idsByAccount" in options and "accountPattern" in options and "SHA-256" in runtime,
          label + " scopes the list by a one-way account tag")
    check("MAX_IDS = 500" in options and "MAX_BYTES = 4194304" in options and "validId" in options,
          label + " bounds and validates persisted identifiers")
    check("types[index] == String::class.java" in runtime and "types.getOrNull(index + 1)?.isArray == true" in runtime and
          "selectionIndex = table + 2" in runtime,
          label + " recognizes ordinary and factory query signatures")
    check('"join", "union", "intersect", "except", "with"' in runtime,
          label + " fails open for complex SQL rather than rewriting unknown query shapes")
    check("hasTopLevelComma(sql, fromStart, fromEnd)" in runtime and "private fun hasTopLevelComma" in runtime,
          label + " fails open for comma joins without rejecting projection commas")
    check("hasSqlComment(sql)" in runtime and "private fun hasSqlComment" in runtime and
          "Reject actual SQL comments" in runtime,
          label + " rejects comments outside SQL literals without rejecting literal comment markers")
    check('" (" + existing + ") AND (" + predicate + ")"' in runtime,
          label + " groups the original WHERE expression before adding exclusion")
    check("topLevelSemicolon(sql)" in runtime and "private fun topLevelSemicolon" in runtime,
          label + " never splits a SQL string literal at an embedded semicolon")
    check("sql.substring(statementEnd + 1).isNotBlank()" in runtime,
          label + " fails open for multiple top-level SQL statements")
    check("tableAfter(sql," in runtime and "open == '['" in runtime,
          label + " handles quoted table names")
    check("cacheInitialized" in runtime and "cachedAccountTag == account && cachedData == raw" in runtime,
          label + " caches parsed masks by active account and source data")
    expected_account_class = "w41.z1" if label == "v8080" else "o61.z1"
    check(f'listOf("{expected_account_class}")' in runtime and "AccountHash" not in runtime,
          label + " uses version-specific account accessor without retaining raw account IDs")
    check("CloseFriendOptions.tempRevealKey(account)" in runtime and "isTemporarilyRevealed(preferences, account)" in runtime,
          label + " scopes temporary reveal to the current account")
    expected_contact_class = "com.tencent.mm.storage.z3" if label == "v8080" else "com.tencent.mm.storage.a4"
    expected_owner = "lm.f2" if label == "v8080" else "tm.f2"
    check(f'AT_SOMEONE_USERNAME_OWNER = "{expected_owner}"' in runtime and
          "usernameMethod.declaringClass.name == AT_SOMEONE_USERNAME_OWNER" in runtime and
          "Modifier.isPublic(method.modifiers)" in runtime and "!Modifier.isStatic(usernameMethod.modifiers)" in runtime,
          label + " binds only the inherited getter of the reviewed owner")
    expected_username_method = "a1" if label == "v8080" else "Y0"
    check('AT_SOMEONE_LIST_CLASS = "com.tencent.mm.ui.chatting.atsomeone.AtSomeoneLiveList"' in runtime and
          'AT_SOMEONE_LIST_METHOD = "h"' in runtime and "expected one AtSomeoneLiveList List -> List method" in runtime,
          label + " gates the dedicated @ hook on the inspected List -> List ABI")
    check(f'AT_SOMEONE_CONTACT_CLASS = "{expected_contact_class}"' in runtime and
          f'AT_SOMEONE_USERNAME_METHOD = "{expected_username_method}"' in runtime and
          'AT_SOMEONE_CONTACT_FIELD = "e"' in runtime,
          label + " reads the reviewed contact ID accessor without guessing unknown item shapes")
    check('username != "notify@all"' in runtime and "if (!removed ||" in runtime and "filterAtSomeone(chain.args.singleOrNull()" in runtime,
          label + " preserves @all and passes through unchanged lists")
    check("isContactPickerQuery(sql)" in runtime and "username,conremark,nickname,type,verifyflag,encryptusername" in runtime and
          "query.invoke(db, sql, null)" in picker and 'replace(Regex("\\\\s+"), " ")' in runtime,
          label + " exempts only normalized module contact-picker SQL shapes")
    check('"setCloseFriendList" ->' in store and 'CloseFriendRuntime.accountTag(appContext.classLoader) == account' in store and
          'saved.ids(account) == expected.toSet()' in store,
          label + " validates the active account before list updates")
    check('"setLong" ->' in store and "5 * 60 * 1000L" in options and "CloseFriendOptions.remainingMs(until, now)" in store and
          'CloseFriendOptions.tempRevealKey(account)' in store and "KEY_TEMP_REVEAL_PREFIX" in options,
          label + " limits and scopes temporary reveal to five minutes")
    check('it != CloseFriendOptions.KEY_TEMP_REVEAL_UNTIL' in store and
          'it == CloseFriendOptions.KEY_TEMP_REVEAL_UNTIL' in store,
          label + " never backs up an active temporary reveal")
    check("密友会话隐藏" in ui and "密友通讯录隐藏" in ui and "群聊 @ 选择器隐藏密友" in ui and "密友聊天记录隐藏" in ui and
          "editCloseFriendList()" in ui and "MomentsContactPicker.show(activity, activity.classLoader, expected)" in ui and
          "store.call(method, null, extras, stillCurrent = stillCurrent)" in ui,
          label + " exposes native contact selection and separate hide controls")
    check("val capturedAccount = state.closeFriendAccount" in ui and "val expectedIds = state.closeFriendIds.toSet()" in ui and
          "putString(\"account\", capturedAccount)" in ui and "JSONArray(expectedIds.sorted())" in ui,
          label + " freezes account and list revision when the manual editor opens")
    check("搜索结果请在“搜索隐藏”中单独设置" in ui and "未识别 SQL 会放行" in ui and "未知列表" in ui,
          label + " discloses query/search coverage limits in the settings UI")
    check('rewriteSearch(sql' in runtime and 'O.Surface.SINGLE_SEARCH' in (base / 'xposed/CloseFriendPolicy.kt').read_text() and
          'aux_index IS NULL' in runtime and 'SINGLE_SEARCH' in options, label + ' separate FTS scopes')
    check('if (!original.contains("FTS5Meta", ignoreCase = true)) return chain.proceed()' in runtime and
          'Table-shaped queries back cached conversation/contact/message adapters.' in runtime,
          label + ' cached list rows stay available for temporary reveal; FTS remains filtered')
    for part in ('Lists', 'Alerts', 'Gestures', 'Posts', 'Interactions'):
        check(f'CloseFriend{part}(this, host, policy)' in module and
              (base / f'xposed/CloseFriend{part}.kt').is_file(), label + ' ' + part + ' installed')
    for item in 'SELECTORS SHARE TAGS STATUS STORAGE PROFILE SNS SNS_ICON SNS_REACTIONS SNS_OWN SNS_SKIP_PROMPT CALLS MAIN_SEARCH SINGLE_SEARCH BADGES NOTIFICATIONS VIBRATE BOLD QUICK SEARCH_COMMANDS CHAT_COMMANDS'.split():
        check('FriendSwitch.' + item in ui and item + '("' in options, label + ' setting ' + item)
    check('CloseFriendGate.verify' in ui and 'CloseFriendGate.configure' in ui and 'setCloseFriendControls' in store,
          label + ' local PIN and gesture controls')
    check('navigate(Page.CLOSE_FRIENDS)' in ui and 'Page.CLOSE_FRIENDS -> closeFriendSettings()' in ui and
          '"密友" to Page.CLOSE_FRIENDS' in ui and 'Page.LOCAL_MESSAGE_TIME ->' in ui and
          'HostSettingsStore.KEY_LOCAL_MESSAGE_TIME' in ui and 'runtime.connectTimeRows' in module,
          label + " exposes the subpage and preserves v36 time editing")
    check('it != CloseFriendOptions.KEY_DATA' in store and 'it == CloseFriendOptions.KEY_DATA' in store,
          label + " keeps the list out of ordinary backups")
    shake = (base / "xposed/CloseFriendShake.kt").read_text()
    check("DEFAULT_SHAKE_TO_HIDE = false" in options and "CloseFriendOptions.booleanKeys" in store and
          "KEY_SHAKE_TO_HIDE" in ui and "立即恢复隐藏" in ui and "if (revealing) 0L" in ui,
          label + " opt-in shake and manual end share a bounded reveal")
    check("CloseFriendShake(host, store" in module and "resumed.isEmpty() || !enabled()" in shake and
          "sensors?.unregisterListener" in shake and "main.postDelayed(refreshTask, remaining)" in shake,
          label + " shake registration is restricted to foreground temporary display")
    check('putLong("value", 0L)' in shake and 'prefs.getLong(key, 0L) == until' in shake and
          "CloseFriendRuntime.accountTag(host.classLoader) == account" in shake and "withContext(Dispatchers.IO)" in shake,
          label + " shake cannot reveal, switch accounts or cancel a newer window")
    check("CloseFriendRuntime(this, host, preferences)" in module,
          label + " installs the runtime in the host main process")

v0 = overlays / "v8080/app/src/main/java/com/luckycry/blackearstud"
v1 = overlays / "v8081/app/src/main/java/com/luckycry/blackearstud"
for relative in ("config/CloseFriendOptions.kt", "xposed/CloseFriendRuntime.kt", "xposed/CloseFriendShake.kt"):
    source0 = (v0 / relative).read_text().replace("lm.f2", "BASE").replace("w41.z1", "ACCOUNT_CLASS") \
        .replace("com.tencent.mm.storage.z3", "CONTACT_CLASS").replace('AT_SOMEONE_USERNAME_METHOD = "a1"', 'AT_SOMEONE_USERNAME_METHOD = "USERNAME_METHOD"')
    source1 = (v1 / relative).read_text().replace("tm.f2", "BASE").replace("o61.z1", "ACCOUNT_CLASS") \
        .replace("com.tencent.mm.storage.a4", "CONTACT_CLASS").replace('AT_SOMEONE_USERNAME_METHOD = "Y0"', 'AT_SOMEONE_USERNAME_METHOD = "USERNAME_METHOD"')
    check(source0 == source1, "dual-engine source parity: " + relative)

manifest = json.loads((overlays / "MANIFEST.json").read_text())
files = manifest["files"]
for label in ("v8080", "v8081"):
    for relative in ("config/CloseFriendOptions.kt", "xposed/CloseFriendRuntime.kt", "xposed/CloseFriendShake.kt"):
        record = files[f"{label}/app/src/main/java/com/luckycry/blackearstud/{relative}"]
        check(record["baselineSha256"] is None, "new source has no baseline hash: " + relative)

print(f"PASS close-friend contracts: {checks} checks")
