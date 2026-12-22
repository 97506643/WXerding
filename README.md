# 黑耳钉 1.0.0 正式版 · themeMuse 主题移植

**首个正式版**：在 BlackEarStud 0.6.13-rc35 统一包基础上，完整移植 themeMuse（com.thememuse 0.1.0）的主题能力，并把入口放进 **美化 → 主题**。

- 内部版本：`versionName 0.6.13-rc35` / `versionCode 65`（为保证与已测试 APK 的哈希一致，本正式版未修改 APK 内部版本字段）
- 支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64；modern libxposed API 102
- 包名：`com.luckycry.blackearstud`；minSdk 26 / targetSdk 35；仅 arm64-v8a
- 正式版 APK SHA-256：`3d6c926d5cb3229aa339eb4742702d7314f0709b07eec7285d7aaa649cdb9250`（6210359 字节）
- 签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`（与 v19 基底一致的 Android Debug 证书；不能覆盖原签名版本，安装前请备份）

## 下载

请在本仓库 **Releases → v1.0.0** 下载：

- `BlackEarStud-1.0.0-themeMuse-debug.apk`
- `BlackEarStud-1.0.0-themeMuse-source.zip`（源码快照）及对应 `.sha256` 校验文件
- `verify-unified-final.json`、`verify-apk.json`、`verify-packaged-engines.json`、`verify-thememuse-port.json`

## 主题功能

入口：**黑耳钉 → 美化 → 主题**。

- **导入主题**：选择单个 ThemeClub / themeMuse 主题 zip，沿用原始 ThemeStore 的导入、解密与授权逻辑；支持长按清除当前主题。
- **选择过的主题（最多 10 个）**：自动保留导入过的主题；点按圆角选择卡片即可切换，当前主题用强调色描边与“当前正在使用”标识；同名实际主题按 `themeId` 区分。
- **实际主题名**：ThemeClub 包内 `info.json` 的 `name` 可能统一写成“森林集”，真正的主题名在 `themeId`（与文件名一致）。界面与历史记录优先显示 `themeId`，旧历史会自动迁移，不再全部同名。
- **导入后预览**：导入成功后延迟弹出主题预览（首页背景、聊天背景、气泡左/右、顶栏、底栏、启动图、主题图标、红包、底栏图标等缩略图），也可点“预览当前主题”重复查看。
- **启动图 / 自定义字体**：保留原 themeMuse 的开关与字体文件选择、清除行为。
- 原 themeMuse 的 3 个 Feature（BeautyBackground、BeautyFont、ThemeApply）按原逻辑安装；原授权密钥、LicenseKeys 和授权 JSON 处理未改动，也没有加入绕过逻辑。
- 原 UiEntry 不再向微信设置页注入入口；原 SettingsDialog 的主题选择、清除、字体、启动图和提示文案已复刻到黑耳钉主题页。
- 美化里原有的“微信主题”行已移除（主题入口只保留“主题”）；旧微信主题引擎代码仍保留在模块中，若之前开启过旧功能，其 hooks 仍可能按旧偏好运行。

## 验证

- clean `assembleDebug` 成功；`verify-thememuse-port`（5963 项）、`verify-packaged-engines`（6309 项）、`verify-unified-final`（15 项通过，2 项固定宿主样本检查按参数跳过）全部通过。
- themeMuse 的 7 个原始 DEX 与 libdexkit.so 按字节级打包；签名、Xposed 元数据、类隔离、生成引擎、既有胶囊/液态玻璃/朋友圈左滑等回归均通过。
- **未在真机安装或在微信/LSPosed 中运行**，本仓库不宣称已通过真机渲染验收；主题应用效果、文件选择器回调、预览弹窗、旧主题引擎共存等仍需自行实机确认。完整边界见 [BUILD_REPORT_1.0.0.md](BUILD_REPORT_1.0.0.md) 和 [FEATURES_1.0.0_THEMEMUSE.md](FEATURES_1.0.0_THEMEMUSE.md)。

## 构建

需要 JDK 21、Android SDK 37、Python 3、Kotlin/AGP 依赖与可用的 AAPT2；项目不包含 SDK、依赖缓存或签名私钥。

```bash
python3 tools/generate-engines.py
python3 tools/generate-engines.py --check
bash ./gradlew assembleDebug
```

如果使用 ARM64 环境且 Gradle 自带 AAPT2 不可运行，可通过 `-Pandroid.aapt2FromMavenOverride=<aapt2路径>` 指定本机 AAPT2。详细构建与测试记录见 [BUILD_REPORT_1.0.0.md](BUILD_REPORT_1.0.0.md) 和 [SOURCE_PACKAGE.md](SOURCE_PACKAGE.md)。

## 文档

- [1.0.0 themeMuse 功能与边界](FEATURES_1.0.0_THEMEMUSE.md)
- [1.0.0 构建与验证报告](BUILD_REPORT_1.0.0.md)
- [源码包说明](SOURCE_PACKAGE.md)
- [历史 RC35 功能说明](FEATURES_0613_RC35.md)
- [ThemeClub / ThemeMuse 静态参照报告](THEMECLUB_SHELBY_PORT_REPORT.md)

## 声明

本项目是个人 Android 模块，与腾讯/微信无关联，不包含微信 APK、账号数据或签名私钥。请自行承担安装、备份和账号风险；不要将本模块用于违反微信服务条款或当地法律的用途。
