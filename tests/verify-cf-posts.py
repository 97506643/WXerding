#!/usr/bin/env python3
"""Check own-post source parity and optional extracted WeChat DEX files; no ART execution."""
import argparse
from pathlib import Path
import runpy

ROOT = Path(__file__).resolve().parents[1]
Scope = runpy.run_path(str(ROOT / 'tests/verify-cf-lists.py'))['Scope']
DETAIL = 'Lcom/tencent/mm/plugin/sns/ui/SnsCommentDetailUI;'
INFO = 'Lcom/tencent/mm/plugin/sns/storage/SnsInfo;'
STRING = 'Ljava/lang/String;'
VIEW = 'Landroid/view/View;'


def verify_dex(folder, version, lookup):
    old = version == 8080
    dex = Scope(folder / ('classes6.dex' if old else 'classes5.dex'))
    base = 'Llm/' if old else 'Ltm/'
    model = 'Lcl4/p;' if old else 'Ljp4/p;'
    assert dex.classes[model][0] == base + 't6;'
    assert dex.classes[INFO][0] == base + 'ua;'
    members = {c: {(n, t): off for n, t, off in dex.members(c)}
               for c in (DETAIL, INFO, base + 'ua;', base + 't6;')}

    def references(cls, name, signature, *required):
        code = members[cls][name, signature]
        assert code, (cls, name)
        missing = set(required) - set(dex.refs(code))
        assert not missing, (version, cls, name, missing)

    for table in (base + 'ua;', base + 't6;'):
        assert {('field_snsId', 'J'), ('field_userName', STRING)} <= members[table].keys()
    assert {('f', VIEW), ('G', STRING)} <= members[DETAIL].keys()
    references(INFO, 'isAd', '()Z')
    references(INFO, 'getSnsId', '()' + STRING, base + 'ua;.field_snsId.J')
    references(INFO, 'getUserName', '()' + STRING, base + 'ua;.field_userName.' + STRING)
    references(base + 't6;', 'x0' if old else 'y0', '()J', base + 't6;.field_snsId.J')
    references(DETAIL, lookup, '(Z)' + INFO, 'str=fixId', DETAIL + '.G.' + STRING, INFO + '.getSnsId.()' + STRING)
    header = 'N8' if old else 'j9'
    references(DETAIL, 'initView', '()V', 'str=getCommentDetailHeaderRes', DETAIL + '.f.' + VIEW,
               DETAIL + '.' + header + '.()Z')
    for name, signature in ((header, '()Z'), ('onResume', '()V')):
        references(DETAIL, name, signature, DETAIL + '.f.' + VIEW, DETAIL + '.' + lookup + '.(Z)' + INFO)
    print(f'{version}: detail header, post lookup and timeline ID declarations/references matched')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dex80', type=Path)
    parser.add_argument('--dex81', type=Path)
    args = parser.parse_args()
    versions = []
    for version, lookup, folder in ((8080, 'm8', args.dex80), (8081, 'H8', args.dex81)):
        source = (ROOT / f'overlays/v{version}/app/src/main/java/com/luckycry/blackearstud/xposed/CloseFriendPosts.kt').read_text()
        method = f'getDeclaredMethod("{lookup}", java.lang.Boolean.TYPE)'
        assert source.count(method) == source.count('chain.proceed()') == 1
        assert source.count('CloseFriendGate.verify(') == 2
        for required in ('ownerTag(author) != tag', 'postId == 0L', 'pageId.get(a) == post.pageId',
                         'policy.account() == post.tag', 'policy.hiding()', '!restore && policy.options().snsSkipPrompt',
                         'view.isLongClickable', 'Context.MODE_PRIVATE', 'edit.remove(tag)', 'policy.changed()'):
            assert required in source, (version, required)
        for forbidden in ('lookup.invoke(', 'setOnTouchListener', 'setOnClickListener', '.finish()', '.clear()'):
            assert forbidden not in source, (version, forbidden)
        versions.append(source.replace(method, 'lookup'))
        if folder:
            verify_dex(folder, version, lookup)
    assert versions[0] == versions[1], 'Unexpected differences between own-post overlays'
    print('Own-post overlay parity and source guards matched')


if __name__ == '__main__':
    main()
