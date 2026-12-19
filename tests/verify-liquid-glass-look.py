#!/usr/bin/env python3
"""Source-level look contracts for the iOS-inspired WeChat four-tab glass bar."""
from pathlib import Path
import argparse
import json
import re

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "overlays"
REL = Path("app/src/main/java/com/luckycry/blackearstud/xposed/LiquidGlassBottomBarDrawable.kt")
UI_REL = Path("app/src/main/java/com/luckycry/blackearstud/ui/HostSettingsScreen.kt")
versions = {}
checks = 0

def ok(value, label):
    global checks
    assert value, label
    checks += 1

for host in ("v8080", "v8081"):
    source = (BASE / host / REL).read_text()
    ui = (BASE / host / UI_REL).read_text()
    versions[host] = source
    ok("0xBFFFFFFF.toInt(),0xA9EEF2F7.toInt(),0xC5FAFBFF.toInt()" in source,
       host + " light capsule uses translucent pearl track")
    ok("0xBD393C43.toInt(),0xA922242A.toInt(),0xC7353840.toInt()" in source,
       host + " dark capsule track remains translucent")
    ok("trackShadowFar.color=if(night)0x36000000 else 0x14788A9E" in source and
       "trackShadowNear.color=if(night)0x26000000 else 0x1C788A9E" in source,
       host + " both palettes define a soft ambient shadow")
    ok("canvas.drawRoundRect(trackShadowRect,trackRadius+dp(1f),trackRadius+dp(1f),trackShadowFar)" in source and
       "canvas.drawRoundRect(trackShadowRect,trackRadius+dp(.75f),trackRadius+dp(.75f),trackShadowNear)" in source,
       host + " shadow is drawn as bounded rounded layers")
    ok(source.index("trackShadowFar)") < source.index("trackPaint)") and
       source.index("trackShadowNear)") < source.index("trackPaint)"),
       host + " ambient layers sit behind the glass track")
    ok("0xF2FFFFFF.toInt(),0xE7FFFFFF.toInt(),0xDCE4ECF8.toInt()" in source,
       host + " selected lens is softened from solid white")
    ok("private val trackShadowRect=RectF()" in source and "Build.VERSION.SDK_INT" not in source,
       host + " reuses local draw geometry without adding capture APIs")
    ok(all(token in ui for token in ("微信、通讯录、发现、我", "半透明浮动玻璃胶囊", "默认关闭")),
       host + " settings explain all four native tabs and opt-in behavior")

ok(versions["v8080"] == versions["v8081"], "drawable visual source stays byte-identical across host versions")
runtime = [
    (ROOT / "engines/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatLiquidBottomBarRuntime.kt").read_text(),
    (ROOT / "engines/v8081/app/src/main/java/com/luckycry/blackearstud/xposed/WechatLiquidBottomBarRuntime.kt").read_text(),
]
ok("panel.childCount != 4" in runtime[0] and "panel.childCount != 4" in runtime[1],
   "native four-tab view hierarchy is still required")
ok("KEY_LIQUID_REFRACTION,false" in runtime[0] and "KEY_LIQUID_REFRACTION,false" in runtime[1],
   "local page refraction remains a separate opt-in")
ok("dp(44)" in runtime[0] and "dp(44)" in runtime[1],
   "existing per-tab minimum touch target is untouched")

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--report", type=Path)
args = parser.parse_args()
report = {
    "passed": True,
    "checks": checks,
    "versions": ["v8080", "v8081"],
    "deviceRenderingVerified": False,
    "scope": "source-only palette, drawing-order, native-tab and opt-in contracts; no GPU/device pixel validation",
}
if args.report:
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
print(f"PASS {checks} Liquid Glass look contracts; source-only, not device rendering validation")
