# 黑耳钉 1.0.2 构建与验证报告

日期：2026-12-23
内部版本：`1.0.2` / `versionCode 67`
Release：`v1.0.2`（最新正式版）

## 交付 APK

- 文件名：`BlackEarStud-1.0.2-dark-default-debug.apk`
- SHA-256：`c68bc56a9914547660d613f8e8090f91e04e17659b3f785a757ff8566274d71d`
- 大小：6,217,379 字节
- 包名：`com.luckycry.blackearstud`
- versionName / versionCode：`1.0.2` / `67`
- minSdk 26 / targetSdk 35；arm64-v8a（仅 arm64）
- 签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`（Android Debug 证书，V2 校验通过）
- 主 classes 5936；不含签名私钥、Android SDK、依赖缓存、微信安装包或用户数据。

## 本次变更输入

- 模块主题色默认值：`ModuleColorOptions.DEFAULT_ACCENT = "#1D1B20"`，并同步编辑页“恢复默认（#1D1B20）”按钮与 `pickModuleColors` 默认回退。
- 版本号：`app/build.gradle.kts` 与设置页顶部/底部版本文案同步到 `1.0.2 / 67`。
- 继承 `1.0.1`：主题色恢复默认按钮、设置主页跟随模块主题色、聊天“只删会话不删记录”开关及 `ConversationDeleteRuntime.kt`。
- `overlays/MANIFEST.json` 与 `RC35_PRODUCTION_INPUTS.json` 已重新锁定（391 项生产输入）。

## 构建与验证结果

| 检查 | 结果 |
| --- | --- |
| clean `assembleDebug` | PASS：BUILD SUCCESSFUL，无 ZIP 空洞 |
| `tools/generate-engines.py --check` | PASS：306 份生成源匹配 |
| `tests/verify-generation.py` | PASS：1567 项 |
| `tests/verify-capsule-settings.py` | PASS：98/98 |
| `tests/verify-interface-style.py` | PASS：1086 项 JVM 断言 + 1942 项源码/工具检查 |
| `tests/verify-browser-switch.py --target generated` | PASS：v8080/v8081 各 1095 项 JVM 断言 |
| `tests/verify-apk.py` | PASS：versionName `1.0.2` / versionCode `67`；V2 签名与 Xposed 元数据 |
| `tests/verify-packaged-engines.py` | PASS：6321 项；主 classes 5936 |
| `tests/verify-thememuse-port.py` | PASS：5975 项 |
| `tests/verify-conversation-delete.py` | PASS：28 项静态检查 |
| `tests/verify-unified-final.py` | PASS：15 项检查 exitCode=0，2 项历史宿主 ABI 样本检查按参数跳过；`productionUnchanged=true`，`productionInputs=391`，`deviceVerified=false` |

统一验收参数：

```text
--skip-host-native-sample-checks
--expected-signer-sha256 c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06
--android-jar <android-37.0/android.jar>
```

被跳过的 2 项为历史宿主样本检查（`both-host-native-monitor-abi`、`both-host-existing-database-nickname-abi`），因为当前工作区缺少测试锁定的微信 8.0.80 宿主 APK 样本；这些检查不能解读为通过。

完整报告位于 `verification/official-1.0.2/`：`verify-unified-final.json` 及各子报告、`verify-apk.json`、`verify-packaged-engines.json`、`verify-thememuse-port.json`、`verify-conversation-delete.txt`。

## 未验证与边界

- 未安装到手机，未在真实微信 8.0.80/3220 或 8.0.81/3240 的 LSPosed 环境中运行；以上都是离线/静态/JVM/APK 打包检查，`deviceVerified=false`。
- `#1D1B20` 作为模块主题色的实际观感、深色主题色下选中/文字对比度、聊天长按“只删会话不删记录”的行为与搜索找回、关闭开关后的原生删除恢复，均需实机确认。
- 签名使用 Android Debug 证书，不能覆盖其他签名版本；安装前请备份。
