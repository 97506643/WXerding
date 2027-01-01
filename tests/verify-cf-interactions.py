#!/usr/bin/env python3
"""Read-only Moments ABI/evidence checks; not a substitute for a host UI test."""
from pathlib import Path
import runpy
import struct
import argparse

HERE = Path(__file__).resolve().parent
Scope = runpy.run_path(str(HERE / 'verify-cf-lists.py'))['Scope']
UI = 'Lcom/tencent/mm/plugin/sns/ui/'
DETAIL = UI + 'SnsCommentDetailUI;'
ADAPTER = UI + 'SnsCommentDetailUI$CommentListAdapter;'
HOLDER = ADAPTER[:-1] + '$ViewHolder;'
LAYOUT = UI + 'improve/view/ImproveInteractionLayout;'
COMMENT = UI + 'improve/view/ImproveCommentView;'
LIKES = UI + 'SnsLikesTextView;'
SPAN = 'Lcom/tencent/mm/pluginsdk/ui/span/d1;'
IMAGE = 'Lcom/tencent/mm/ui/widget/imageview/WeImageView;'
VIEW = 'Landroid/view/View;'
STRING = 'Ljava/lang/String;'
OBJ = 'Ljava/lang/Object;'
BUILDER = 'Landroid/text/SpannableStringBuilder;'


def verify(version, dex_path):
    newer = version == '8081'
    d = Scope(dex_path / ('classes5.dex' if newer else 'classes6.dex'))
    pkg, item, holder, model, node, tag, bind, icon, avatars, rid = (
        ('Lfp4/', 'Llp4/b;', 'Lp16/s0;', 'Ljp4/p;', 'Lci5/dk6;', UI + 'x1;', 'd', 'i9', 'k9', 0x7f0a030b)
        if newer else
        ('Lyk4/', 'Lel4/b;', 'Lqw5/s0;', 'Lcl4/p;', 'Lgd5/mg6;', UI + 'v1;', 'h', 'M8', 'O8', 0x7f0a0300))

    def member(cls, name, sig):
        matches = [off for n, t, off in d.members(cls) if (n, t) == (name, sig)]
        assert len(matches) == 1, (version, cls, name, sig)
        return matches[0]

    def evidence(cls, name, sig, *refs, anchor=None):
        off = member(cls, name, sig)
        assert off
        found = set(d.refs(off))
        for ref in refs:
            assert ref in found, (version, cls, name, ref)
        start = off + 16
        end = start + 2 * d.u(off + 12)
        if anchor:
            # Includes const-string/jumbo, not handled by Scope.refs.
            assert any(d.string(i) == anchor for p in range(start, end - 4, 2)
                       if d.d[p] in (0x1a, 0x1b)
                       for i in [d.h(p + 2) if d.d[p] == 0x1a else d.u(p + 2)] if i < d.u(56)), (cls, name, anchor)
        return d.d[start:end]

    owner, base = pkg + 'o2;', pkg + 'd2;'
    assert d.classes[owner][0] == base
    member(base, 'getGroupImageStub', '()' + VIEW)
    member(owner, 'getImproveListItem', '()' + item)
    evidence(owner, bind, '(' + holder + item + 'I)Z', base + '.getGroupImageStub.()' + VIEW,
             base + '.setGroupImageStub.(' + VIEW + ')V', IMAGE, anchor='loadGroupPermissionView')
    group = evidence(DETAIL, icon, '(Lcom/tencent/mm/protocal/protobuf/SnsObject;Lcom/tencent/mm/plugin/sns/storage/SnsInfo;)V',
                     DETAIL + '.f.' + VIEW, VIEW + '.findViewById.(I)' + VIEW, IMAGE, anchor='setGroupIcon')
    assert struct.pack('<I', rid) in group[:40]
    member(LAYOUT, 'm', model)
    member(COMMENT, 's', node)
    member(node, 'd', STRING)
    evidence(LAYOUT, 'k', '(' + model + COMMENT + 'I)V', COMMENT + '.s.' + node,
             model + '.getCommentList.()Ljava/util/LinkedList;', anchor='updateContent')
    # The host's CommentClickInfo.getUserName itself reads e.d, not nickname e.e.
    evidence(tag, 'getUserName', '()' + STRING, tag + '.e.' + node, node + '.d.' + STRING)
    evidence(ADAPTER, 'getView', '(I' + VIEW + 'Landroid/view/ViewGroup;)' + VIEW,
             tag + '.f.' + OBJ, HOLDER + '.a.Landroid/widget/ImageView;', node + '.d.' + STRING,
             VIEW + '.setTag.(' + OBJ + ')V')
    evidence(DETAIL, avatars, '(Ljava/util/List;Z)Z', DETAIL + '.o.Landroid/widget/LinearLayout;',
             UI + 'StoryTouchImageView;', node + '.d.' + STRING, VIEW + '.setTag.(' + OBJ + ')V',
             UI + 'y0;.addView.(' + VIEW + ')V', anchor='setLikedHeader')
    evidence(UI + 'y0;', 'addView', '(' + VIEW + ')V', 'Landroid/widget/LinearLayout;',
             'Landroid/view/ViewGroup;.addView.(' + VIEW + ')V')
    member(LAYOUT, 'getLikeLayout', '()' + LIKES)
    evidence(LAYOUT, 'setupLayout', '(' + model + ')V', LAYOUT + '.setupLikeLayout.(' + model + ')V')
    code = evidence(LAYOUT, 'setupLikeLayout', '(' + model + ')V', LIKES + '.i.' + UI + 'MaskTextView;',
                    LIKES + '.m.' + BUILDER, SPAN, BUILDER + '.setSpan.(' + OBJ + 'III)V',
                    'Landroid/widget/TextView;.setText.(Ljava/lang/CharSequence;Landroid/widget/TextView$BufferType;)V')
    # Both scoped DEX builds load tuple[0] into v6, then pass v6 as the span target.
    item_type = 'Lu06/j;' if newer else 'Lvv5/j;'
    calls = [(p, d.method(idx)[:2]) for p in range(2, len(code) - 8, 2)
             if code[p] in (0x6e, 0x70) for idx in [struct.unpack_from('<H', code, p + 2)[0]] if idx < d.nm]
    load = next(p for p, target in calls if target == (item_type, 'a') and code[p - 2:p] == b'\x12\x09'
                and code[p + 4:p + 8] == b'\x96\x00\x0c\x06')
    assert any(p > load and target == (SPAN, '<init>') and code[p + 4:p + 6] == b'\xa9\xb6' for p, target in calls)
    evidence(SPAN, '<init>', '(Landroid/content/Context;Ljava/lang/Object;Lcom/tencent/mm/pluginsdk/ui/span/c1;I)V', SPAN + '.d.' + OBJ)
    evidence(LIKES, 'a', '()V', LIKES + '.m.' + BUILDER, anchor='checkShrinkMode')
    print(version, 'native timeline and detail: group icon, click spans, comments, avatars OK')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dex80', type=Path)
    parser.add_argument('--dex81', type=Path)
    args = parser.parse_args()
    versions = []
    for v, folder in (('8080', args.dex80), ('8081', args.dex81)):
        source = (HERE.parent / f'overlays/v{v}/app/src/main/java/com/luckycry/blackearstud/xposed/CloseFriendInteractions.kt').read_text()
        versions.append(source)
        for token in ('timelineIcon()', 'detailIcon()', 'timelineComments()', 'detailComments()',
                      'timelineLikes()', 'detailLikes()', 'clickId.get(span)', 'policy.hiding()', 'restore(view, row)'):
            assert token in source, token
        if folder:
            verify(v, folder)
    assert versions[0] == versions[1]
    print('PASS Moments interaction overlays and local visibility guards')
