#!/usr/bin/env python3
"""Source-level navigation/save regression contracts for both reviewed overlays.

These checks inspect the actual Kotlin production sources without a translated UI
model. They do not execute Android callbacks, compile Kotlin, or prove rendering,
async request delivery, persistence, or device back-button dispatch. No SDK,
Gradle, network, device, or APK build is used. Run from any working directory.
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
HOSTS = ("v8080", "v8081")
CHECKS = 0
FAILURES = []


def check(label, condition):
    global CHECKS
    CHECKS += 1
    if not condition:
        FAILURES.append(label)
        print("FAIL:", label, flush=True)


def compact(source):
    return re.sub(r"\s+", "", source)


def block(source, marker):
    """Extract a real brace-delimited Kotlin block, ignoring comments/strings."""
    start = source.index(marker)
    start = source.index("{", start + len(marker))
    depth = 1
    i = start + 1
    body_start = i
    mode = "code"
    comment_depth = 0
    while i < len(source):
        if mode == "line":
            if source[i] == "\n":
                mode = "code"
            i += 1
        elif mode == "comment":
            if source.startswith("/*", i):
                comment_depth += 1
                i += 2
            elif source.startswith("*/", i):
                comment_depth -= 1
                i += 2
                if comment_depth == 0:
                    mode = "code"
            else:
                i += 1
        elif mode == "triple":
            if source.startswith('"""', i):
                mode = "code"
                i += 3
            else:
                i += 1
        elif mode in ('"', "'"):
            if source[i] == "\\":
                i += 2
            elif source[i] == mode:
                mode = "code"
                i += 1
            else:
                i += 1
        elif source.startswith("//", i):
            mode = "line"
            i += 2
        elif source.startswith("/*", i):
            mode = "comment"
            comment_depth = 1
            i += 2
        elif source.startswith('"""', i):
            mode = "triple"
            i += 3
        elif source[i] in ('"', "'"):
            mode = source[i]
            i += 1
        else:
            if source[i] == "{":
                depth += 1
            elif source[i] == "}":
                depth -= 1
                if depth == 0:
                    return source[body_start:i]
            i += 1
    raise AssertionError("Unterminated Kotlin block: " + marker)


def verify(host):
    folder = ROOT / "overlays" / host / "app/src/main/java/com/luckycry/blackearstud/ui"
    screen = (folder / "HostSettingsScreen.kt").read_text(encoding="utf-8")
    form = (folder / "ModuleColorForm.kt").read_text(encoding="utf-8")
    parts = {
        "parent": block(screen, "fun parent()"),
        "back": block(screen, "private fun back()"),
        "home": block(screen, "private fun renderHome("),
        "beauty": block(screen, "private fun beautySwitches()"),
        "navigate": block(screen, "private fun navigate("),
        "colors": block(screen, "private fun colorEditor("),
        "complete": block(screen, "private fun complete("),
        "request": block(screen, "private fun request("),
    }
    p = {key: compact(value) for key, value in parts.items()}
    c = lambda label, condition: check(host + ": " + label, condition)

    c('capsule returns to Beauty', 'COMPOSER_CAPSULE->BEAUTY' in p['parent'])
    c('accent and track return to the same home tab', 'MODULE_ACCENT,SWITCH_TRACK->HOME' in p['parent']
      and 'homeTab' not in parts['navigate'])
    c("back uses current page parent", "elsenavigate(page.parent())" in p["back"])
    search, tabs = parts['home'].split('when (homeTab)', 1)
    settings = compact(block(tabs, '2 ->'))
    c('only Settings opens style picker', 'row("界面风格"' in settings and
      screen.count('row("界面风格"') == 1 and 'INTERFACE_STYLE' not in screen)
    c('Beauty retains all previous non-color controls', all('"' + s + '"' in parts['beauty']
      for s in ('圆形头像', '底栏液态玻璃', '底栏局部折射')))
    c('Beauty no longer exposes legacy WeChat theme row', 'navigate(Page.WECHAT_THEME)' not in parts['beauty'])
    c('Beauty keeps the themeMuse theme row', 'navigate(Page.THEME)' in parts['beauty'])
    c('Beauty count matches controls', 'SettingsHome.Entry("美化","5项功能","BEAUTY")' in p['home'])
    for page, field, prop, title in (('MODULE_ACCENT', 'ACCENT', 'accent', '模块主题色'),
                                     ('SWITCH_TRACK', 'TRACK', 'track', '开关滑道颜色'),
                                     ('COMPOSER_CAPSULE', 'COMPOSER_CAPSULE', 'composerCapsule', '聊天输入栏胶囊外圈颜色')):
        container = p['beauty'] if page == 'COMPOSER_CAPSULE' else settings
        c(title + ' single route', compact(screen).count(f'navigate(Page.{page})') == 1 and
          f'Page.{page}.title,state.colors.{prop},editable){{navigate(Page.{page})}}' in container)
        c(title + ' correct editor', f'Page.{page}->colorEditor(ModuleColorForm.Field.{field},state.colors.{prop})' in compact(screen))
        c(title + ' correct key', f'{field}(ModuleColorOptions.KEY_{field},"{title}"' in compact(form))
        c(title + ' matches page title', f'{page}(ModuleColorForm.Field.{field}.title)' in compact(screen))
        c(title + ' excluded from search', page not in search and title not in search)
    leaving = block(parts['navigate'], 'if (page != target)')
    c('no stale drafts on back or cancel', 'moduleColorDraft=null' in compact(leaving)
      and p['navigate'].index('moduleColorDraft=null') < p['navigate'].index('page=target'))
    c('reuse draft only for selected field', 'moduleColorDraft?.takeIf{it.field==field}?:ModuleColorForm.Draft(field,initial)' in p['colors'])
    c("new draft is retained in session", ".also{moduleColorDraft=it}" in p["colors"])
    c("save callback only requests guarded persistence",
      'funcurrent()=!closed&&editable&&moduleColorDraft===draft' in p['colors'] and
      'onSave={if(current())request("setModuleColors",it)}' in p['colors'])
    c('cancel uses the same parent as back', 'onCancel={if(current())back()}' in p['colors'])
    c("request does not clear color draft", "moduleColorDraft" not in p["request"])

    success = 'if(method=="setModuleColors"&&reply.getBoolean("ok"))moduleColorDraft=null'
    complete = p["complete"]
    c("only successful color response clears draft", success in complete)
    c("complete has exactly one color draft mutation", complete.count("moduleColorDraft") == 1)
    c("successful draft reset precedes first redraw",
      success in complete and complete.index(success) < complete.index("render()"))
    c("snapshot state is consumed before resetting draft",
      success in complete and complete.index("state=State.read(reply)") < complete.index(success))
    c("color save stays on current form",
      not re.search(r"page=Page\.(?:HOME|BEAUTY|MODULE_ACCENT|SWITCH_TRACK|COMPOSER_CAPSULE)\b", complete))
    c("closed response ignored before draft reset", complete.startswith("if(closed)return"))
    failure = 'if(saving&&!reply.getBoolean("ok"))toast('
    c("save failure is handled before color success notice",
      failure in complete and complete.index(failure) < complete.index('elseif(method=="setModuleColors")'))

    draft = compact(block(form, "class Draft("))
    refresh = compact(block(form, "fun refresh()"))
    save = compact(block(form, "save.setOnClickListener"))
    cancel = compact(block(form, 'text = "取消未保存更改";'))
    c('one editor with matching draft', form.count('EditText(activity)') == 1 and 'require(draft.field == field)' in form)
    c('draft validates only one field', 'varvalue=initial' in draft and 'ModuleColorOptions.normalizeColor(value)' in draft)
    c('save disabled for invalid or readonly draft', 'save.isEnabled=editable&&color!=null' in refresh)
    c('save validates again before dispatch', 'valcolor=draft.normalized()' in save)
    c('submit only the edited key', 'if(editable&&color!=null)onSave(Bundle().apply{putString(field.key,color)})' in save
      and form.count('putString(') == 1)
    c("cancel invokes only its guarded callback", "if(editable)onCancel()" in cancel)
    c("preview does not invoke save", "onSave(" not in refresh)
    c("form has exactly one persistence dispatch", form.count("onSave(") == 1)
    c("form has no direct persistence or module publisher",
      not re.search(r"\b(?:commit|applyModuleColors|setModuleColors|navigate)\s*\(", form))
    return parts, form


def main():
    print("SOURCE-LEVEL ONLY: reviewed overlay navigation/save contracts (not Android execution)", flush=True)
    results = {}
    for host in HOSTS:
        try:
            results[host] = verify(host)
        except (ValueError, AssertionError, OSError) as error:
            check(host + ": source extraction: " + str(error), False)
    if len(results) == len(HOSTS):
        first, second = (results[host] for host in HOSTS)
        for name in ("parent", "back", "navigate", "beauty", "colors", "complete", "request"):
            check("cross-host parity: " + name, compact(first[0][name]) == compact(second[0][name]))
        check("cross-host parity: complete color form", first[1] == second[1])
    print(f"{CHECKS - len(FAILURES)}/{CHECKS} source checks passed; failures={len(FAILURES)}", flush=True)
    return bool(FAILURES)


if __name__ == "__main__":
    sys.exit(main())
