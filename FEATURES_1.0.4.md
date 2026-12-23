# 黑耳钉 1.0.4 更新说明

版本：`versionName 1.0.4` / `versionCode 69`
支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64；libxposed API 102。
APK：`BlackEarStud-1.0.4-plugin-encoding-bg-glass-debug.apk`
APK SHA-256：`d3a01f4e2184f1f9a2a67f0ef16d6ebb4d8f13a53590046a444651e855dcca28`（7,417,973 字节）

## 本次改动

1. **修复脚本插件页中文乱码**
   - `PluginStore` 读取 `info.prop`、`config.prop` 时先按字节读取，再用 UTF-8（严格）→ GB18030 → ISO-8859-1 顺序解码、去除 BOM，最后交给 `Properties.load(Reader)`；UTF-8 与 GBK/GB18030 编码的中文插件名称、作者、版本、进程等元数据不再显示为乱码。
   - `README.md` 使用同一解码逻辑读取；`PluginScriptEngine` 加载 `main.java` 与 `eval` 代码时同样支持 UTF-8/GB18030/ISO-8859-1 自动回退。
   - 写回 `config.prop` 仍使用 `Properties.store`，不改变原有配置格式。
2. **模块背景色覆盖所有页面与卡片**
   - 在 `ModuleUiStyle` 增加亮度、混色、自定义表面/文字/次级文字与对比强调色等纯 Kotlin 辅助方法。
   - `SettingsHome`：根背景、搜索框、分类卡片与分隔线、行卡片、选中项及玻璃色调均按自定义背景派生；未开启自定义背景时保持原界面风格 token 行为。
   - `HostSettingsScreen`：背景、表面、主/次文字、描边、强调色、开关滑道、选中表面和支付设置入口均跟随自定义背景；自定义深色背景时强调色自动提高对比度。
   - `PaymentSettingsPanel`：支持传入背景/表面/文字/次级文字覆盖色，按背景亮度自动选择深浅色，面板与卡片、按钮、分割线、弹窗内容统一跟随；未传入覆盖色时保持原行为。
   - 覆盖范围包含“实用功能”大卡片、插件页、设置页、支付设置及颜色编辑等模块内页面与卡片。
3. **底部液态玻璃底栏美化**
   - `LiquidGlassNavDrawable` 重写为多层渐变、顶部高光、底部反射、双描边和双层阴影，提升玻璃通透感与边缘层次。
   - 新增 `LiquidGlassPillDrawable` 作为选中标签的玻璃胶囊，导航项与选中态视觉更统一。
   - 仅使用现有 Canvas API；默认关闭底部液态玻璃，关闭时仍使用原 `GradientDrawable` 路径。
4. **版本号**
   - `versionName 1.0.4` / `versionCode 69`；设置页顶部小版本号与底部说明同步为 1.0.4。
5. **继承 1.0.3**
   - Hchat 风格脚本插件页、移除“娱乐”标签、底部液态玻璃开关、模块背景色开关与颜色编辑、themeMuse 主题等全部保留。

## 验证

- clean `assembleDebug` 成功（JDK 21、Android SDK 37、ARM64 AAPT2 override）。
- `verify-generation` 1571 项、`verify-plugin-module-ui` 46 项、`verify-interface-style` 1086 项 JVM + 2168 项源码检查、`verify-liquid-glass-look` 20 项、`verify-capsule-settings` 98/98、`verify-conversation-delete` 28 项、`verify-browser-switch` 每宿主 1095 项、`verify-generated-runtime` 10 个生成套件、`verify-thememuse-port` 6713 项、`verify-packaged-engines` 7059 项（主 classes 6674）、`verify-apk` 均通过。
- `verify-unified-final`：passed=true，15 项检查全部 exitCode=0，2 项固定宿主样本检查按参数跳过；productionInputs=412，productionUnchanged=true。
- 额外可运行检查：`verify-apk-patch-parser`、`verify-moments-swipe-menu` 56 项、`verify-theme-screenshot-regressions`、`verify-themeclub-row` 35 项均通过。
- **未真机验证**：未在真实微信/LSPosed 中安装运行；插件元数据/脚本显示、模块背景色在微信内的实际渲染、液态玻璃观感、支付设置面板配色及各页面视觉均需实机确认。APK 为 Debug 证书签名，不能覆盖其他签名版本，安装前请备份。
- 环境缺口：`verify-composer-background.py` 缺 `outputs/round-color-v2/previous-runtime-v8080.kt`；`verify-group-monitor-native.py`、`verify-monitor-nickname-native.py` 缺逆向 APK；`verify-baseline-regressions.py` 需要额外的 payment 测试环境参数。以上均为工作区缺少历史产物，不是本次代码引入的失败。
