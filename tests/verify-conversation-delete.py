#!/usr/bin/env python3
"""Static checks for the chat-list delete-session-keep-history switch and the accent reset button."""
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
checks = 0

def ok(cond, label):
    global checks
    checks += 1
    if not cond:
        raise SystemExit('FAIL: ' + label)

KEY = 'delete_conversation_keep_history_enabled'
for label in ('v8080', 'v8081'):
    base = ROOT / 'overlays' / label / 'app/src/main/java/com/luckycry/blackearstud'
    store = (base / 'config/HostSettingsStore.kt').read_text()
    options = (base / 'config/ModuleColorOptions.kt').read_text()
    ui = (base / 'ui/HostSettingsScreen.kt').read_text()
    module = (base / 'xposed/BlackEarStudModule.kt').read_text()
    runtime = (base / 'xposed/ConversationDeleteRuntime.kt').read_text()
    form = (base / 'ui/ModuleColorForm.kt').read_text()
    ok(KEY in store and 'KEY_DELETE_CONVERSATION_KEEP_HISTORY' in store, label + ' store key declared')
    ok('KEY_DELETE_CONVERSATION_KEEP_HISTORY' in store.split('private val booleanKeys', 1)[1].split('}', 1)[0]
       and 'putBoolean(KEY_DELETE_CONVERSATION_KEEP_HISTORY' in store,
       label + ' store boolean key and snapshot registered')
    ok('deleteConversationKeepHistory' in ui and 'HostSettingsStore.KEY_DELETE_CONVERSATION_KEEP_HISTORY' in ui,
       label + ' UI State reads the new switch')
    ok('featureSwitch(card, "只删会话不删记录"' in ui, label + ' chat category switch present')
    ok('SettingsHome.Entry("聊天", "12 项功能", "CHAT")' in ui, label + ' v36 chat category count preserved')
    ok('SettingsHome.Entry("联系人", "4 项功能", "CONTACTS")' in ui and 'navigate(Page.CLOSE_FRIENDS)' in ui,
       label + ' close friends is an independent contacts subpage')
    ok('"只删会话不删记录" to Page.CHAT' in ui, label + ' search entry present')
    ok('ConversationDeleteRuntime(this, preferences)' in module and '.install(host.classLoader)' in module,
       label + ' module installs the runtime')
    ok('class ConversationDeleteRuntime' in runtime and 'onMMMenuItemSelected' in runtime, label + ' runtime target')
    ok('DELETE_ITEM_ID = 4' in runtime and 'HIDE_ITEM_ID = 11' in runtime, label + ' host menu item ids')
    ok('delete_conversation_keep_history_enabled' in runtime and 'getItemId' in runtime, label + ' pref key and proxy id')
    ok('恢复默认' in form and 'input.setText(field.pickerDefault)' in form and 'field == Field.ACCENT' in form,
       label + ' module accent reset-to-default button')
    ok('DEFAULT_ACCENT = "#1D1B20"' in options and 'accent: String = DEFAULT_ACCENT' in options
       and 'ModuleColorOptions.DEFAULT_ACCENT' in form,
       label + ' accent default is #1D1B20')
    ok('baseAccent' in ui and 'selectedSurface' in ui and 'Color.HSVToColor' in ui,
       label + ' pale default accent keeps readable foreground and lavender selected surface')
    gen = ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / label / 'xposed/ConversationDeleteRuntime.kt'
    ok(gen.is_file() and 'class ConversationDeleteRuntime' in gen.read_text(), label + ' generated runtime packaged')
print('PASS', checks, 'static checks: conversation delete-only + accent reset default')
