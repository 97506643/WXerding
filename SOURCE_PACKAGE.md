# 黑耳钉 1.0.0 正式版源码包说明

版本：`0.6.13-rc35` / `versionCode 65`（内部版本字段沿用 RC35，保持与已测试正式版 APK 一致）
正式版 GitHub Release：`v1.0.0`
支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64，自动按宿主版本路由。

本包是首个正式版对应的完整工程源码快照：

- `app/`：公共路由入口、主题页 UI、资源与 assets；
- `assets/thememuse/`：themeMuse 0.1.0 原始 7 个 DEX（`classes.dex`…`classes7.dex`，原字节）；
- `jniLibs/arm64-v8a/libdexkit.so`：themeMuse 原始原生库（原字节）；
- `overlays/`：v8080/v8081 双版本适配，包括 `ThemeMuseRuntime.kt`（独立 Charset 加载、历史/切换/名称/预览）与主题页 UI；
- `engines/`：双版本锁定基线；
- `tools/`：生成与补丁工具；
- `tests/`：发布级静态/JVM/APK 合同验证；
- `verification/official-1.0.0/`：正式版最终验收报告；
- `RC35_PRODUCTION_INPUTS.json`：生产输入摘要（389 项）；
- `SOURCE_SHA256SUMS.txt`：源码文件完整性校验。

不包含：构建缓存、生成目录、APK、签名私钥、Android SDK、第三方依赖缓存、微信安装包或用户数据。

解压后在项目根目录执行：

```bash
python3 tools/generate-engines.py
python3 tools/generate-engines.py --check
bash ./gradlew assembleDebug
```

Gradle 构建需要自行配置 Android SDK、JDK、Python 与依赖下载环境；ARM64 环境下如 Gradle 自带 AAPT2 不可运行，可用 `-Pandroid.aapt2FromMavenOverride=<本机 aapt2>` 指定。详见 `BUILD_REPORT_1.0.0.md` 与 `BUILD_REPORT.md`（历史记录）。

当前源码是 `heijerding` 仓库 main 分支的正式版快照，已推送到 GitHub；Release 附件包含 APK、源码 ZIP、校验和与验收报告。
