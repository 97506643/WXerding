#!/usr/bin/env python3
"""Run existing high-value runtime tests on the exact generated namespace sources.
Projection adapts old fixtures to current color, background and recall contracts.
Generated production text is copied byte-for-byte. Android/host/API are JVM substitutes.
"""
from pathlib import Path
import argparse, hashlib, json, os, shutil, subprocess, sys, tempfile

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--android-jar',type=Path)
p.add_argument('--settings-only', action='store_true', help='Run both generated settings stores and motion fixtures only')
p.add_argument('--json-jar',type=Path)
p.add_argument('--api-jar',type=Path)
p.add_argument('--report',type=Path)
a=p.parse_args();root=Path(__file__).resolve().parents[1]
# Every suite runs in a separate temporary checkout, not the caller's cwd.
a.cache=a.cache.resolve(strict=True)
if not a.settings_only:
 if not a.android_jar:p.error('--android-jar is required for the full runtime suite')
 a.android_jar=a.android_jar.resolve(strict=True)
suites=['verify-chat-direct-actions.py','verify-chat-quick-chip-ui.py','verify-local-settings.py','verify-chat-row.py','verify-chat-quick-runtime.py']
if a.settings_only:suites=['verify-local-settings.py']
lib=Path(os.environ.get('BLACK_EAR_STUD_BUILD_ENV', root.parent/'blackearstud-build-env'))/'lib'
jsonjar=(a.json_jar or lib/'json-20250517.jar').resolve(strict=True)
api102=None if a.settings_only else (a.api_jar or lib/'libxposed-api-102.0.0.jar').resolve(strict=True)
background_fixture=root/'tests/composer_background_fakes.py'

def replace_once(text, old, new):
 assert text.count(old)==1, f'pinned fixture changed: {old!r} ({text.count(old)} matches)'
 return text.replace(old,new)

def quick_bar_fixture(text, label):
 # Reuse the typed Android drawing doubles from the dedicated background suite.
 marker='stdlib = jar('
 # Load at child execution time; the exported fixture owns its generated namespace.
 text=replace_once(text,marker,
   'import runpy\nstubs = runpy.run_path('+repr(str(background_fixture))+')'
   "['fixture_stubs']("+repr(label)+',True)\n'
   "stubs['Native.kt'] = stubs['Native.kt'].replace('.apply{hint=\\\"可按住 转文字\\\"}', '')\n"
   "if 'fun parseColor(' not in stubs['Graphics.kt']: stubs['Graphics.kt'] = stubs['Graphics.kt'].replace('const val WHITE=-1', 'const val WHITE=-1;fun parseColor(value:String)=0')\n"+marker)
 text=replace_once(text,
  "action_options = root / 'app/src/main/java/com/luckycry/blackearstud/config/ChatQuickActionOptions.kt'",
   "action_options = root / 'app/src/main/java/com/luckycry/blackearstud/config/ChatQuickActionOptions.kt'\n"
   "module_options = root / 'app/src/main/java/com/luckycry/blackearstud/config/ModuleColorOptions.kt'\n"
   "module_theme = root / 'app/src/main/java/com/luckycry/blackearstud/config/ModuleTheme.kt'\n"
   "composer_hint_options = root / 'app/src/main/java/com/luckycry/blackearstud/config/ComposerHintOptions.kt'")
 text=replace_once(text,
  'str(actual), str(options), str(action_options), *sources], check=True)',
  'str(actual), str(options), str(action_options), str(module_options), str(module_theme), str(composer_hint_options), *sources], check=True)')
 # The legacy runner compiled only the API in Java. Drawable overrides need
 # actual Java getters/setters, so compile all Java doubles before Kotlin.
 text=replace_once(text,
  "    subprocess.run(['javac', '-d', str(classes), str(api_file)], check=True)\n    sources = []",
  "    java_sources = [str(api_file)]\n    sources = []")
 text=replace_once(text,
  '        target.write_text(text)\n        sources.append(str(target))',
  "        target.parent.mkdir(parents=True,exist_ok=True)\n"
  "        target.write_text(text)\n"
  "        if target.suffix=='.java': java_sources.append(str(target))\n"
  "        else: sources.append(str(target))\n"
  "    subprocess.run(['javac', '-d', str(classes), *java_sources], check=True)")
 # Composer color reads are independent of the existing action-order reads.
 text=replace_once(text,
  'override fun getString(key:String,defaultValue:String?):String? {check(key==ChatQuickActionOptions.KEY_PERSONAL',
  'override fun getString(key:String,defaultValue:String?):String? {'
  'if(key=="composer_capsule_color"){check(defaultValue=="#BFC7D5");if(fail)error("PRIVATE_PREFS");return strings[key]?:defaultValue};'
  'check(key==ChatQuickActionOptions.KEY_PERSONAL')
 for name, native in [('inputSurface','nativeOutline'),('voiceInput','nativeVoiceOutline')]:
  old=f't.footer.{name}.outlineProvider!==t.footer.{native}&&t.footer.{name}.clipToOutline'
  text=replace_once(text,old,old.replace('!==','===').replace('&&','&&!'))
 text=text.replace('background-bearing text input parent clipped without drawable replacement',
                   'background wrapper keeps text input parent outline and clip state native')
 text=text.replace('central hold-record button clipped', 'hold-record button keeps native outline')
 # Backgrounds each own one predraw callback even while the quickbar is off.
 # Counting wrappers also preserves the old zero-listener checks on detach,
 # invalid native trees, failed installation and off-main execution.
 text=replace_once(text,
  ' fun clean()=bars().isEmpty()&&footer.viewTreeObserver.listeners.isEmpty()',
  ' fun capsuleCount()=listOf(footer.inputSurface,footer.voiceInput).count{it.background is android.graphics.drawable.DrawableWrapper}\n'
  ' fun clean()=bars().isEmpty()&&footer.viewTreeObserver.listeners.size==capsuleCount()')
 assert text.count('t.footer.viewTreeObserver.listeners.single()')==2
 text=text.replace('t.footer.viewTreeObserver.listeners.single()',
                   't.footer.viewTreeObserver.listeners.drop(t.capsuleCount()).single()')
 text=replace_once(text,
  ' f.attach(t);ok(t.footer.attaches==1&&t.clean(),"disabled native attach does not insert row")',
  ' t.footer.inputSurface.resize(300,44);t.footer.voiceInput.resize(72,44)\n'
  ' f.attach(t);ok(t.footer.attaches==1&&t.clean(),"disabled native attach does not insert row")\n'
  ' ok(t.capsuleCount()==2&&t.footer.viewTreeObserver.listeners.size==2&&'
  't.footer.overlay.drawables.filterIsInstance<android.graphics.drawable.GradientDrawable>().size==2,'
  '"two background wrappers own predraw callbacks and two footer overlay strokes")')
 text=replace_once(text,
  ' val visual=Tree();val originalBackground=Any();val voiceBackground=Any()',
  ' val visual=Tree();val originalBackground=android.graphics.drawable.GradientDrawable();'
  'val voiceBackground=android.graphics.drawable.GradientDrawable()')
 text=replace_once(text,
  'visual.footer.inputSurface.setPadding(7,8,9,10)\n f.attach(visual)',
  'visual.footer.inputSurface.setPadding(7,8,9,10)\n'
  ' visual.footer.inputSurface.resize(300,44);visual.footer.voiceInput.resize(72,44)\n f.attach(visual)')
 start=text.index(' val outline=android.graphics.Outline();visual.footer.inputSurface.resize')
 end=text.index(' ok(visual.footer.inputSurface.background===originalBackground',start)
 text=text[:start]+''' val inputCapsule=visual.footer.inputSurface.background as android.graphics.drawable.DrawableWrapper
 val voiceCapsule=visual.footer.voiceInput.background as android.graphics.drawable.DrawableWrapper
 for((w,h) in listOf(300 to 44,300 to 144,100 to 6,0 to 0)){
  visual.footer.inputSurface.resize(w,h);visual.footer.viewTreeObserver.draw()
  inputCapsule.setBounds(0,0,w,h);inputCapsule.draw(android.graphics.Canvas())
  ok(inputCapsule.bounds.width()==w&&inputCapsule.bounds.height()==h&&
     originalBackground.bounds.width()==w&&originalBackground.bounds.height()==h,"wrapper tracks native background bounds $w x $h")
  if(w>0&&h>0){
   val qBorder=visual.footer.overlay.drawables.filterIsInstance<android.graphics.drawable.GradientDrawable>()
     .single{it.bounds.width()==w&&it.bounds.height()==h}
   ok(qBorder.cornerRadius==minOf(minOf(w,h)/2f,22f),"footer stroke radius is bounded at 22dp for bounds $w x $h")
   ok(qBorder.bounds.left==0&&qBorder.bounds.top==0,"footer stroke aligns with composer surface bounds $w x $h")
  }else{
   val remaining=visual.footer.overlay.drawables.filterIsInstance<android.graphics.drawable.GradientDrawable>()
   ok(remaining.size==1&&remaining.single().bounds.width()==72&&remaining.single().bounds.height()==44,
      "unmeasured target unmounts only its own footer stroke")
  }
  ok(visual.footer.inputSurface.outlineProvider===outlineProvider&&outlineProvider===visual.footer.nativeOutline&&
     !visual.footer.inputSurface.clipToOutline,"native outline survives resize $w x $h")
 }
'''+text[end:]
 text=replace_once(text,
  'ok(visual.footer.inputSurface.background===originalBackground&&visual.footer.voiceInput.background===voiceBackground,"native stateful drawable identities remain intact")',
  'ok(visual.footer.inputSurface.background===inputCapsule&&inputCapsule.drawable===originalBackground&&'
  'visual.footer.voiceInput.background===voiceCapsule&&voiceCapsule.drawable===voiceBackground,'
  '"background wrappers preserve native delegate identities")')
 text=replace_once(text,
  'f.attach(visual);ok(visual.footer.inputSurface.outlineProvider===outlineProvider,"duplicate bind does not stack outline providers")',
  'f.attach(visual);ok(visual.footer.inputSurface.outlineProvider===outlineProvider&&'
  'visual.footer.inputSurface.background===inputCapsule&&visual.footer.voiceInput.background===voiceCapsule&&'
  'visual.footer.viewTreeObserver.listeners.size==3,"duplicate bind does not stack wrappers or listeners")')
 text=replace_once(text,
  ' val replacement=android.view.ViewOutlineProvider();visual.footer.inputSurface.outlineProvider=replacement;visual.footer.inputSurface.clipToOutline=false',
  ' val replacementBackground=android.graphics.drawable.GradientDrawable()\n'
  ' visual.footer.inputSurface.background=replacementBackground;visual.footer.viewTreeObserver.draw()\n'
  ' ok(visual.footer.inputSurface.background===inputCapsule&&inputCapsule.drawable===replacementBackground,'
  '"native theme replacement is adopted by the existing wrapper")\n'
  ' val replacement=android.view.ViewOutlineProvider();visual.footer.inputSurface.outlineProvider=replacement;visual.footer.inputSurface.clipToOutline=false')
 text=replace_once(text,
  'ok(visual.footer.inputSurface.outlineProvider===replacement&&!visual.footer.inputSurface.clipToOutline,"detach respects a later native outline replacement")',
  'ok(visual.footer.inputSurface.outlineProvider===replacement&&!visual.footer.inputSurface.clipToOutline&&'
  'visual.footer.inputSurface.background===replacementBackground&&visual.footer.voiceInput.background===voiceBackground&&'
  'visual.footer.viewTreeObserver.listeners.isEmpty(),"detach restores current native backgrounds, removes all listeners and respects later native outline")')
 return text

results=[];stages=[]
with tempfile.TemporaryDirectory(prefix='blackear-unified-projected-') as tmp:
 for label in ['v8080','v8081']:
  base=root/'engines'/label;stage=Path(tmp)/label;tests=stage/'tests';tests.mkdir(parents=True)
  generated=root/'app/build/generated/source/engines/com/luckycry/blackearstud'/label
  assert generated.is_dir(), 'Build/generate engines before projected tests'
  hashes={}
  for source in generated.rglob('*'):
   if source.suffix not in {'.kt','.java'}:continue
   relative=source.relative_to(generated);dest=stage/'app/src/main/java/com/luckycry/blackearstud'/relative
   dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(source,dest)
   h=hashlib.sha256(source.read_bytes()).hexdigest();assert h==hashlib.sha256(dest.read_bytes()).hexdigest()
   hashes[str(relative)]=h
  # All test code remains a fixture. The tested production files stay exact generated bytes.
  for source in (base/'tests').rglob('*'):
   if not source.is_file():continue
   relative=source.relative_to(base/'tests');dest=tests/relative;dest.parent.mkdir(parents=True,exist_ok=True)
   if source.suffix in {'.py','.kt','.java'}:
    text=source.read_text()
    if source.name=='verify-local-settings.py':
     text=replace_once(text,
      "str(root / 'app/src/main/java/com/luckycry/blackearstud/config/ModuleColorOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/MomentsTimeOptions.kt')]",
      "str(root / 'app/src/main/java/com/luckycry/blackearstud/config/ModuleColorOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/ComposerHintOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/LiquidGlassOptions.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/WeKitPortKeys.kt'), str(root / 'app/src/main/java/com/luckycry/blackearstud/config/MomentsTimeOptions.kt')]")
     # LiquidGlassOptions reads Android's default-valued Bundle overload.
     # Add it only to the fixture; keep generated production bytes untouched.
     text=replace_once(text,
      'public boolean getBoolean(String k){return Boolean.TRUE.equals(m.get(k));}',
      'public boolean getBoolean(String k){return getBoolean(k,false);}'
      ' public boolean getBoolean(String k,boolean d){return m.containsKey(k)?(Boolean)m.get(k):d;}')
     old='denied{colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to "#123456"))}'
     assert text.count(old)==1,'pinned old color fixture changed'
     text=text.replace(old,'''case(colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to "#123456")).getBoolean("ok"))
  case(snap(colorStore).getString(ck.KEY_TRACK)=="#123456"&&snap(colorStore).getString(ck.KEY_ACCENT)=="#123456")
  case(colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to "#ABCDEF")).getBoolean("ok"))
  denied{colorStore.call("setModuleColors",extras=data(ck.KEY_ACCENT to "#00123456"))}''')
     old='case(snap(timeStore).getString(ck.KEY_ACCENT)=="#3480FF"&&snap(timeStore).getBoolean(tk))'
     assert text.count(old)==1,'pinned fresh accent fixture changed'
     text=text.replace(old,'case(snap(timeStore).getString(ck.KEY_ACCENT)=="#1D1B20"&&snap(timeStore).getBoolean(tk))')
     old='for(k in R.allowedKeys)denied{rs.call("setRecallStyle",extras=recallPayload().apply{remove(k)})}'
     assert text.count(old)==1,'pinned legacy recall fixture changed'
     # Only the original size and two colors are mandatory in a legacy transaction.
     text=text.replace(old,old.replace('R.allowedKeys','R.allowedKeys - R.KEY_NOTICE'))
     marker='val beforeBadRecall=rr.writes'
     assert text.count(marker)==1
     text=text.replace(marker,'''check(rs.call("setRecallStyle",extras=recallPayload(recall.copy(noticeText="{昵称}已撤回"))).getBoolean("ok"))
  val legacyResponse=rs.call("setRecallStyle",extras=recallPayload(R(15f)).apply{remove(R.KEY_NOTICE)})
  check(legacyResponse.getBoolean("ok") && R.fromBundle(legacyResponse)==R(15f,noticeText="{昵称}已撤回"))
  check(R.fromPreferences(HostSettingsStore(Context(rr.restart())).preferences)==R.fromBundle(legacyResponse))
  check(rs.call("setRecallStyle",extras=recallPayload()).getBoolean("ok"))
  val beforeBadRecall=rr.writes''')
     # Keep both fixed legacy check counts intact; run backup cases just before PASS.
     marker='println("PASS $checks real HostSettingsStore'
     text=replace_once(text,marker,'''run {
   val start=checks
   val migrated="host_settings_legacy_seeded_v1"
   val foreign="foreign_backup_key"
   val raw=FakePreferences().apply{seed(migrated,true);seed(foreign,"SENSITIVE");seed(T.KEY,"purple")}
   val store=HostSettingsStore(Context(raw))
   val original=store.backupSnapshot()
   case(original==mapOf(T.KEY to "purple")&&raw.writes==0)
   case(migrated !in original&&foreign !in original&&raw.disk[migrated]==true)
   val beforeDisk=raw.disk.toMap();val beforeFacade=store.preferences.all.toMap()
   val quick=com.luckycry.blackearstud.config.WechatThemeOptions.KEY_CHAT_QUICK_BAR
   val valid=mapOf(quick to true)
   for(invalid in listOf(valid+(foreign to true),valid+(migrated to true),valid+(quick to "true"))){
    case(!store.restoreBackup(invalid))
    case(raw.writes==0&&raw.disk==beforeDisk&&raw.memory==beforeDisk)
    case(store.backupSnapshot()==original&&store.preferences.all==beforeFacade)
   }
   raw.fail=true
   case(!store.restoreBackup(valid)&&raw.writes==1)
   case(raw.memory[quick]==true&&T.KEY !in raw.memory&&raw.disk==beforeDisk)
   case(store.backupSnapshot()==original&&store.preferences.all==beforeFacade)
   case(HostSettingsStore(Context(raw.restart())).backupSnapshot()==original)
   raw.fail=false
   case(store.restoreBackup(original)&&quick !in raw.disk&&quick !in raw.memory)
   val liquid=com.luckycry.blackearstud.config.LiquidGlassOptions.allowedKeys
   val wekit=com.luckycry.blackearstud.config.WeKitPortKeys.booleanKeys
   val keys=liquid+wekit+quick
   case(liquid.isNotEmpty()&&wekit.isNotEmpty()&&keys.size==liquid.size+wekit.size+1)
   val target=FakePreferences().apply{seed(T.KEY,"green");seed(S.KEY_DICE_RESULT,6)}
   val dest=HostSettingsStore(Context(target))
   val exported=dest.backupSnapshot()
   for(enabled in listOf(true,false)){
    val flags=keys.associateWith{enabled}
    val writes=target.writes
    case(dest.restoreBackup(flags)&&target.writes==writes+1)
    case(dest.backupSnapshot()==flags&&migrated !in dest.backupSnapshot())
    case(!dest.preferences.contains(T.KEY)&&!dest.preferences.contains(S.KEY_DICE_RESULT))
    case(target.disk==flags+(migrated to true))
    val legacy=FakePreferences().apply{seed(F.KEY_ANTI_RECALL,true)}
    val restarted=HostSettingsStore(Context(target.restart()),legacy)
    case(restarted.backupSnapshot()==flags)
    for(key in keys){
     case(dest.preferences.getBoolean(key,!enabled)==enabled)
     case(restarted.preferences.getBoolean(key,!enabled)==enabled)
    }
    case(exported==mapOf(T.KEY to "green",S.KEY_DICE_RESULT to 6))
   }
   case(dest.restoreBackup(emptyMap())&&dest.backupSnapshot().isEmpty())
   case(target.disk==mapOf(migrated to true))
   case(HostSettingsStore(Context(target.restart())).backupSnapshot().isEmpty())
   check(checks-start==32+4*keys.size){"Backup API assertion count changed: ${checks-start}"}
   println("PASS ${checks-start} real backupSnapshot/restoreBackup assertions (${keys.size} Boolean keys)")
  }
  '''+marker)
     from close_friend_projection import project
     text=project(text, replace_once)
    if source.name=='verify-chat-quick-runtime.py':
     text=quick_bar_fixture(text,label)
    dest.write_text(text.replace('com.luckycry.blackearstud','com.luckycry.blackearstud.'+label))
   else:shutil.copy2(source,dest)
  stages.append((label,stage,tests,hashes))
 for suite in suites:
  for label,stage,tests,hashes in stages:
   args=[sys.executable,str(tests/suite),'--cache',str(a.cache)]
   if suite=='verify-chat-quick-chip-ui.py':args+=['--android-jar',str(a.android_jar)]
   if suite=='verify-local-settings.py':args+=['--json-jar',str(jsonjar)]
   if suite=='verify-chat-row.py':args+=['--android-jar',str(a.android_jar),'--api-jar',str(api102)]
   print('PROJECTED',label,suite,flush=True)
   run=subprocess.run(args,cwd=stage)
   results.append({'engine':label,'suite':suite,'exitCode':run.returncode})
   if run.returncode:raise SystemExit(run.returncode)
   for relative,h in hashes.items():assert hashlib.sha256((stage/'app/src/main/java/com/luckycry/blackearstud'/relative).read_bytes()).hexdigest()==h
report={'passed':len(results)==len(suites)*2 and all(x['exitCode']==0 for x in results),'scope':'Exact generated production bytes; namespace-adjusted existing JVM test fixtures, no ART/device/business execution','suites':results}
if a.report:a.report.write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps(report,indent=2))
