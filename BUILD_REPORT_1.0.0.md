# 黑耳钉 1.0.0 正式版 构建与验证报告

日期：2026-12-22
内部版本：`0.6.13-rc35` / `versionCode 65`（未修改 APK 内部版本字段，保持与已测试 r4 APK 一致）
正式版 tag/release：`v1.0.0`（首个非预发布正式版）

## 交付 APK

- 文件名：`BlackEarStud-1.0.0-themeMuse-debug.apk`
- SHA-256：`3d6c926d5cb3229aa339eb4742702d7314f0709b07eec7285d7aaa649cdb9250`
- 大小：6,210,359 字节
- 包名：`com.luckycry.blackearstud`
- versionName / versionCode：`0.6.13-rc35` / `65`
- minSdk 26 / targetSdk 35；arm64-v8a（仅 arm64）
- 签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`（Android Debug 证书，V2 校验通过）
- 根 DEX 11 个；主 classes 5924；包含 `assets/thememuse/classes.dex…classes7.dex`、`lib/arm64-v8a/libdexkit.so` 及 v8080/v8081 入口资产。
- 不含签名私钥、Android SDK、依赖缓存、微信安装包或用户数据。

## 主要输入

- 基底：BlackEarStud v19 源码树（0.6.13-rc35 / code 65），未并入 r2 状态栏修复包。
- themeMuse 参考：`themeMuse-reference.apk`，SHA-256 `865b6b03cc375f0f632738c7f115d9afed8b61a921f6cd27f0cf44babae75cb2`，包名 `com.thememuse`，versionName `0.1.0`。
- 7 个 themeMuse DEX 与 `libdexkit.so` 按原始字节嵌入；新增/修改的 overlay 见 `overlays/MANIFEST.json` 与 `RC35_PRODUCTION_INPUTS.json`（389 项生产输入）。
- 主题名称显示、历史保留、切换、导入预览、气泡预览、选择对话框美化与预览防护均在宿主侧 `ThemeMuseRuntime.kt` / `HostSettingsScreen.kt` 实现，不修改原始 themeMuse DEX。

## 构建命令

环境：JDK 21、Kotlin 2.4.20、Android SDK 37、libxposed API 102、Python 3、ARM64 AAPT2 override。

```bash
python3 tools/generate-engines.py
python3 tools/generate-engines.py --check
bash ./gradlew --no-daemon clean assembleDebug \
  -Pandroid.aapt2FromMavenOverride="$ANDROID_BUILD_ENV/bin/aapt2-override/aapt2"
```

结果：**BUILD SUCCESSFUL**（clean 构建，无 ZIP 空洞；APK 中 libdexkit.so 以 legacy packaging 压缩打包，manifest `extractNativeLibs=true`）。

## 最终验证结果

| 检查 | 结果 |
| --- | --- |
| `tools/generate-engines.py --check` | PASS：304 份生成源匹配 |
| `tests/verify-generation.py` | PASS：1567 项 lock/overlay/identity 合同 |
| `tests/verify-capsule-settings.py` | PASS：98/98 源码合同 |
| `tests/verify-interface-style.py` | PASS：1941 项源码/工具检查；966 项 JVM 断言 |
| `tests/verify-browser-switch.py --target generated` | PASS：v8080/v8081 各 1095 项 JVM 断言 |
| `tests/verify-liquid-glass-look.py` | PASS：20 项 |
| `tests/verify-moments-swipe-menu.py` | PASS：56 项 |
| `tests/verify-apk.py` | PASS：ZIP/DEX/Xposed 元数据/V2 签名；SHA 与准备交付 APK 一致 |
| `tests/verify-packaged-engines.py` | PASS：6309 项；主 classes 5924 |
| `tests/verify-thememuse-port.py` | PASS：5963 项；themeMuse DEX/lib 字节一致；双引擎桥接、历史/切换、气泡预览、自定义选择器与 UI 检查通过 |
| `tests/verify-unified-final.py` | PASS：15 项检查 exitCode=0，2 项宿主 ABI 样本检查按参数跳过；`productionUnchanged=true`，`productionInputs=389`，`deviceVerified=false` |

本次统一验收参数：

```text
--skip-host-native-sample-checks
--expected-signer-sha256 c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06
--android-jar <android-37.0/android.jar>
```

被跳过的 2 项为历史宿主监控样本检查（`both-host-native-monitor-abi`、`both-host-existing-database-nickname-abi`），原因是当前工作区缺少测试锁定的微信 8.0.80 宿主 APK 样本；它们不是本主题移植功能验证，不能解读为通过。

完整报告位于 `verification/official-1.0.0/`：`verify-unified-final.json` 及各子报告、`verify-apk.json`、`verify-packaged-engines.json`、`verify-thememuse-port.json`。

## 签名与安装边界

- 本 APK 使用 Android Debug 测试证书（与 v19 基底相同，证书 SHA-256 `c6514e0e…`），不能直接覆盖用其它原签名证书签名的 RC35/RC36；安装前请备份并保留原数据。
- 未安装到手机，未在真实微信 8.0.80/3220 或 8.0.81/3240 的 LSPosed 环境中运行；上述验证都是离线/静态/JVM/APK 打包检查，`deviceVerified=false`。
- 已知限制与未验证项详见 `FEATURES_1.0.0_THEMEMUSE.md`；历史版本构建记录见 `BUILD_REPORT.md`。
