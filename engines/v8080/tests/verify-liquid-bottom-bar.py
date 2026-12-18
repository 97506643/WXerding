#!/usr/bin/env python3
"""RC20 source contracts, not rendering/driver/WeChat/device execution."""
from pathlib import Path
r=Path(__file__).resolve().parents[1];b=r/'app/src/main/java/com/luckycry/blackearstud'
s=(b/'xposed/WechatLiquidBottomBarRuntime.kt').read_text();d=(b/'xposed/LiquidGlassBottomBarDrawable.kt').read_text();f=(b/'xposed/LiquidGlassMaterials.kt').read_text();gpu=(b/'xposed/LiquidGlassMaterial33.kt').read_text();store=(b/'config/HostSettingsStore.kt').read_text();ui=(b/'ui/HostSettingsScreen.kt').read_text();n=0
def ok(v,label):
 global n
 assert v,label;n+=1
ok('KEY_LIQUID_BOTTOM_BAR' in store and 'preferences.getBoolean(WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR, false)' in store,'confirmed store/default off')
ok('底栏液态玻璃' in ui and 'state.liquidBottomBar' in ui,'existing beauty switch')
ok('BOTTOM_TAB_ID = 0x7f0a3dd1' in s and 'root.findViewById<View>(BOTTOM_TAB_ID)' in s,'exact fixed-version view ID')
ok('tabClass.superclass == RelativeLayout::class.java' in s and 'getDeclaredField("E")' in s and 'panel.parent !== bar' in s,'exact carrier type/parent')
ok('panel.childCount != 4' in s and 'getDeclaredMethod("getCurIdx")' in s,'native items/index preserved')
ok('chain.proceed()' in s and 'getDeclaredMethod("setTo", Int::class.javaPrimitiveType)' in s,'native methods execute, no replay')
ok('handles.asReversed().forEach { runCatching { it.unhook() } }' in s,'partial install rollback')
ok('unregisterActivityLifecycleCallbacks' in s and 'unregisterComponentCallbacks' in s,'registration cleanup')
ok('dp(44)' in s and 'compact.leftMargin = inset; compact.rightMargin = inset' in s,'existing touch-width boundary')
ok('panel.layoutParams === binding.ownLayout' in s and 'binding.beforeLayout?.let' in s,'layout ownership restore')
ok('outerAlreadyOurs' in s and 'expectedColor = Color.TRANSPARENT' in s,'outer background ownership')
ok('stillExpected' in s and 'view.background === paint.drawable.get()' in s,'conditional color restoration')
ok('onActivityPaused' in s and 'onActivityStopped' in s and 'LiquidGlassBottomBarDrawable)?.stop()' in s,'pause/stop cancel motion')
ok('private fun glass(' not in s and 'Shape?' not in s,'no dead static renderer')
ok('existing!=null && panel.background===existing' in s,'stable same drawable is reused across tab changes')
ok('lens.configure(panel.width,panel.height,density,night,lensLefts,lensRights,index)' in s,'all four slot positions supplied')
ok('duration=390L' in d and 'LiquidLensMotion.sample' in d,'bounded real animator with pure motion core')
ok('old?.removeAllUpdateListeners();old?.removeAllListeners();old?.cancel()' in d,'old callbacks detached before cancellation')
ok('if(animator!==anim)return@addUpdateListener' in d,'stale update guard')
ok('if(first||dimensionsChanged||slotsChanged)' in d,'resize/slot geometry reset')
ok('if(paletteChanged||dimensionsChanged||first)updatePalette()' in d,'first palette initialized')
ok('override fun setVisible' in d and 'if(!visible)stop()' in d,'hidden drawable stops motion')
ok('canvas.translate(b.left.toFloat(),b.top.toFloat())' in d,'nonzero drawable bounds coordinate handling')
ok('canvas.clipRect(b)' in d and 'canvas.clipPath(lensPath)' in d,'clipped background painting')
ok('RuntimeShader' not in d and 'Build.VERSION.SDK_INT<33' in f and 'Class.forName' in f,'old Android API isolation')
ok('canvas.isHardwareAccelerated' in d and 'catch(_:Throwable){material=null}' in d,'shader runtime permanent fallback')
ok('uniform shader backdrop;' in gpu and 'setInputShader' in gpu,'local image input is connected to the optional material')
ok('PixelCopy' not in s+d+gpu and 'RenderNode' not in gpu,'no whole-window-copy shortcut')
ok('currentAlpha==255&&currentFilter==null' in d,'material respects native filter/alpha fallback')
sampler=(b/'xposed/LiquidBackdropSampler.kt').read_text()
ok('KEY_LIQUID_REFRACTION,false' in s and 'KEY_LIQUID_REFRACTION, false' in store,'independent off-by-default confirmed preference')
ok('pager===exactPager(activity)' in s and '.followPage(position,offset)' in s,'native pager progress is observed under field identity guard')
ok('pager.draw(canvas)' in sampler and 'FLAG_SECURE' in sampler and 'LiquidBackdropRegion.plan' in sampler,'local page source/crop/secure gate')
ok('postDelayed(it,400L)' in sampler and 'bitmap.eraseColor' in sampler,'transient sampling expiry erases buffers')
ok('LiquidLensContour.segments' in d and 'val inset=dp(4f)' in d,'rounded contour and room for shadow')
print(f'PASS {n} RC20 source scope contracts; not GPU, native UI or device validation')
