#!/usr/bin/env python3
"""Exercise the generated inline inviter row with the locked invitation JVM fixtures."""
import argparse
import os
from pathlib import Path
import runpy
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
REL = Path('app/src/main/java/com/luckycry/blackearstud')


def check_dex(folder, version):
    scope = runpy.run_path(str(ROOT / 'tests/verify-cf-lists.py'))['Scope']
    newer = version == 'v8081'
    pref = 'Lcom/tencent/mm/ui/base/preference/Preference;'
    adapter = 'Lcom/tencent/mm/ui/base/preference/g0;'
    profile = 'Lcom/tencent/mm/plugin/profile/ui/ContactInfoUI;'
    dex = scope(folder / ('classes10.dex' if newer else 'classes9.dex'))
    entries = {(n, t): o for n, t, o in dex.members(pref)}
    assert ('D', 'Z') in entries and ('B', '(Z)V') in entries
    assert ('E' if newer else 'H', '(Ljava/lang/String;)V') in entries
    for n in ('P', 'L') if newer else ('R', 'N'):
        assert (n, '(Ljava/lang/CharSequence;)V') in entries
    refs = set(dex.refs(entries['u' if newer else 'x', '(Landroid/view/View;)V']))
    assert {pref + '.D.Z', 'Landroid/widget/TextView;.setSingleLine.()V'} <= refs
    assert ('u', '(' + pref + ')Z') in {(n, t) for n, t, _ in dex.members(adapter)}
    if not newer:
        dex = scope(folder / 'classes11.dex')
    methods = {(n, t) for n, t, _ in dex.members(profile)}
    for name in ('initView', 'onResume', 'onPause', 'onDestroy'):
        assert (name, '()V') in methods
    assert ('onPreferenceTreeClick', '(Lcom/tencent/mm/ui/base/preference/q;' + pref + ')Z') in methods
    print(version, 'PASS native row fields, lifecycle and click targets', flush=True)


CASES = r'''
  val inviteRow=memberProfile.screen.rows.first()
  ck(memberProfile.screen.rows.size==2 && inviteRow.title=="进群邀请者" && inviteRow.D,"one compact native inviter row")
  ck(inviteRow.summary=="查询中…" && !inviteRow.enabled && AlertDialog.shown==0,"non-actionable loading row, no dialog")
  fun tap(p:com.tencent.mm.plugin.profile.ui.ContactInfoUI=memberProfile) {
    val row=p.screen.rows.first();val c=Call(listOf(p.screen,row),p){p.onPreferenceTreeClick(p.screen,row)}
    val before=AlertDialog.shown
    ck(e.hooks.getValue("blackearstud.invite_details.profile.open").intercept(c)==true && c.calls==0 && AlertDialog.shown==before,"tap is owned, no intermediate dialog")
  }
  fun resume(p:com.tencent.mm.plugin.profile.ui.ContactInfoUI){
    profileCall("blackearstud.invite_details.profile.onResume",p,action={p.onResume();null})
  }
  fun page(id:String,room:String="group@chatroom")=com.tencent.mm.plugin.profile.ui.ContactInfoUI().apply{
    intent.putExtra("Contact_User",id).putExtra("Contact_ChatRoomId",room);resume(this)
  }
  tap(); ck(memberProfile.opened.isEmpty(),"loading tap does not auto-open later")
  drain(runtime)
  ck(lookupArgs==listOf("group@chatroom" to "b"),"init and resume share a single background read")
  ck(inviteRow.summary.toString()=="Alice group" && inviteRow.enabled && memberProfile.opened.isEmpty(),"group nickname wins over contact name")
  val styled=inviteRow.summary as Spanned
  ck(styled.getSpans(0,styled.length,android.text.style.ForegroundColorSpan::class.java).size==1,"native summary highlights the actionable name")
  masked=true;runtime.refreshProfilePages();tap()
  ck(!inviteRow.enabled && inviteRow.summary=="未记录" && memberProfile.opened.isEmpty(),"hidden inviter cannot leak or open")
  masked=false;runtime.refreshProfilePages()
  ck(inviteRow.summary.toString()=="Alice group" && inviteRow.enabled && lookupArgs.size==1,"temporary reveal restores label without another read")
  memberProfile.failOpen=true;tap();memberProfile.failOpen=false
  ck(memberProfile.opened.isEmpty() && logs.none{"PRIVATE_OPEN" in it},"failed launch remains retryable")
  tap();tap()
  val opened=memberProfile.opened.single()
  ck(opened.target==com.tencent.mm.plugin.profile.ui.ContactInfoUI::class.java && opened.extras==mapOf("Contact_User" to "a","Contact_ChatRoomId" to "group@chatroom"),"open once using exact inviter ID and room")
  profileCall("blackearstud.invite_details.profile.onPause",memberProfile);resume(memberProfile);drain(runtime);tap()
  ck(memberProfile.opened.size==2 && memberProfile.screen.rows.first()===inviteRow,"return and reopen without duplicate preference")
  val delayed=page("b");delayed.intent.putExtra("Contact_User","c");drain(runtime);tap(delayed)
  ck(delayed.opened.isEmpty() && delayed.screen.rows.first().summary.toString()!="Alice group","late reply ignored after member switch")
  resume(delayed);drain(runtime);tap(delayed)
  ck(delayed.screen.rows.first().summary=="未记录" && !delayed.screen.rows.first().enabled && delayed.opened.isEmpty(),"member with no inviter has no link")
  val stale=page("b");drain(runtime);stale.intent.putExtra("Contact_ChatRoomId","else@chatroom");tap(stale)
  stale.intent.putExtra("Contact_ChatRoomId","group@chatroom");w41.z1.account="other";tap(stale);w41.z1.account="me"
  stale.destroyed=true;tap(stale);ck(stale.opened.isEmpty(),"stale group/account or destroyed page cannot jump")
  val paused=page("b");profileCall("blackearstud.invite_details.profile.onPause",paused);drain(runtime);tap(paused)
  ck(!paused.screen.rows.first().enabled && paused.opened.isEmpty(),"pending callback discarded on pause")
  val replacement=page("b");val removed=replacement.screen.rows.removeAt(0);drain(runtime)
  ck(removed.summary=="查询中…" && !removed.enabled,"old preference is not updated after rebinding")
  for(id in listOf("self","invalid","missing","mismatch","c")) {
    val p=page(id);drain(runtime);tap(p);val result=p.screen.rows.first()
    ck(result.summary==(if(id=="self") "自行进群" else "未记录") && !result.enabled && p.opened.isEmpty(),"$id short inert label")
  }
  for((id,label) in mapOf("alias" to "群里小王","same" to "小王","raw" to "查看资料","contact" to "昵称","enterprise@openim" to "群 昵称")) {
    val p=page(id,"company@im.chatroom");drain(runtime)
    ck(p.screen.rows.first().summary.toString()==label,"$id correct single line label")
    tap(p);ck(p.opened.single().extras==mapOf("Contact_User" to "wxid_user","Contact_ChatRoomId" to "company@im.chatroom"),"$id opens original inviter, not label")
  }
  val errorPage=page("error");drain(runtime);val attempts=lookupArgs.size
  ck(errorPage.screen.rows.first().summary.toString()=="点此重试","read failure offers inline retry")
  tap(errorPage);drain(runtime);ck(lookupArgs.size==attempts+1 && errorPage.opened.isEmpty(),"retry never guesses inviter")
  val obsolete=page("b");drain(runtime);prefs.toggle(false);prefs.toggle(true);tap(obsolete)
  ck(obsolete.opened.isEmpty(),"old result cannot open after feature toggle")
  drain(runtime);drain(runtime)
'''


def project(version, cache):
    base = ROOT / 'engines' / version
    runner = (base / 'tests/verify-invite-details.py').read_text()

    def replace(old, new):
        nonlocal runner
        assert runner.count(old) == 1, old
        runner = runner.replace(old, new)

    replace('public CharSequence title,summary;', 'public CharSequence title,summary;public boolean D,enabled=true;public void B(boolean b){enabled=b;}')
    replace('public int refreshes;', 'public int refreshes;public boolean u(Preference p){return rows.remove(p);}')
    replace('public int initCalls,resumeCalls,clickCalls;', 'public int initCalls,resumeCalls,clickCalls;public void onPause(){}public void onDestroy(){}')
    replace('val lookupArgs=', 'var masked=false;val lookupArgs=')
    replace('"raw"->R.RoomMember(id,"","wxid_user");else->null}})',
            r'''"raw"->R.RoomMember(id,"","wxid_user");"contact"->R.RoomMember(id,"","wxid_user","昵称")
       "enterprise@openim"->R.RoomMember(id,"","wxid_user","备注"," 群\n昵称 ");else->null}},{masked})''')
    replace('e.hooks.size==5', 'e.hooks.size==7')
    # Keep all parser, persistence, observer, local notification and foreign-row assertions.
    start = runner.index('   ck(memberProfile.screen.rows.size==2&&memberProfile.screen.rows.first().title')
    end = runner.index('   val historyRow=memberProfile.screen.rows.last()', start)
    runner = runner[:start] + CASES + runner[end:]
    start = runner.index('  val noInviterProfile=')
    end = runner.index('  memberProfile.failScreen=true;', start)
    runner = runner[:start] + runner[end:]
    runner = runner.replace('查看进群邀请者', '进群邀请者').replace('查询当前群资料记录的邀请者', '查询中…')
    runner = runner.replace('com.luckycry.blackearstud.', 'com.luckycry.blackearstud.' + version + '.')
    with tempfile.TemporaryDirectory(prefix='bes-inviter-row-') as tmp:
        stage = Path(tmp) / version
        (stage / 'tests').mkdir(parents=True)
        shutil.copyfile(base / 'tests/verify-group-monitor.py', stage / 'tests/verify-group-monitor.py')
        generated = ROOT / 'app/build/generated/source/engines/com/luckycry/blackearstud' / version
        for name in ['core/InviteDetailsRules.kt', 'xposed/RuntimeDiagnostics.kt', 'xposed/InviteDetailsRuntime.kt']:
            target = stage / REL / name
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(generated / name, target)
        script = stage / 'tests/verify-invite-details.py'
        script.write_text(runner)
        subprocess.run([sys.executable, '-B', str(script), '--cache', str(cache)], check=True,
                       env={**os.environ, 'TMPDIR': tmp})


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cache', required=True, type=Path)
    parser.add_argument('--dex80', type=Path)
    parser.add_argument('--dex81', type=Path)
    args = parser.parse_args()
    for version, folder in [('v8080', args.dex80), ('v8081', args.dex81)]:
        if folder:
            check_dex(folder, version)
        project(version, args.cache.resolve())
