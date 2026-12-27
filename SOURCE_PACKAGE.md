# 黑耳钉 2.0.5 正式版源码包说明

版本：`2.0.5` / `versionCode 78`
正式版 GitHub Release：`v2.0.5`
支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64，自动按宿主版本路由。

本包是液态玻璃底栏横向切换优化版对应的完整工程源码快照：

- `app/`：公共路由入口、主题页 UI、资源与 assets；
- `app/src/main/assets/thememuse/`：themeMuse 0.1.0 原始 7 个 DEX（`classes.dex`…`classes7.dex`，原字节）；
- `app/src/main/jniLibs/arm64-v8a/libdexkit.so`：themeMuse 原始原生库（原字节）；
- `overlays/`：v8080/v8081 双版本适配，包括主题页 UI、聊天输入栏胶囊与转文字提示自定义等；
- `engines/`：双版本锁定基线；
- `tools/`：生成与补丁工具；
- `tests/`：发布级静态/JVM/APK 合同验证；
- `verification/invite-details-2.0.5/`：本次群成员资料页邀请详情入口、弹窗布局回归与 APK 验收说明；
- `RC35_PRODUCTION_INPUTS.json`：历史 RC35 冻结生产输入摘要（414 项），不是当前 2.0.4 的验收门禁；
- `SOURCE_SHA256SUMS.txt`：源码文件完整性校验。

不包含：构建缓存、生成目录、APK、签名私钥、Android SDK、第三方依赖缓存、微信安装包或用户数据。

解压后在项目根目录执行（默认生成未签名 Release；发布包使用项目原有证书签名，不在源码中提供私钥）：

```bash
sha256sum --check --quiet SOURCE_SHA256SUMS.txt
python3 tools/generate-engines.py
python3 tools/generate-engines.py --check
SOURCE_DATE_EPOCH=1798412306 bash ./gradlew :app:assembleRelease
```

Gradle 构建需要自行配置 Android SDK、JDK、Python 与依赖下载环境；ARM64 环境下如 Gradle 自带 AAPT2 不可运行，可用 `-Pandroid.aapt2FromMavenOverride=<本机 aapt2>` 指定。详见 `BUILD_REPORT_1.0.0.md` 与 `BUILD_REPORT.md`（历史记录）。

若要离线核验下载的签名 APK，安装 JDK 与 SDK Build Tools 37.0.0，设置 `ANDROID_HOME` 后执行 `python3 tests/verify-apk.py /path/to/BlackEarStud-2.0.5-invite-details.apk`。Linux ARM64 下优先使用 PATH 中的 `aapt2`，也可用 `--aapt` 指定兼容的工具。该命令默认核对本版本签名证书，不用于未签名构建。

`SOURCE_DATE_EPOCH` 只固定本版显示的构建时间，不保证整个 APK 逐字节可复现；Gradle 的版本控制元数据等也受构建环境影响。自行构建的包需自行对齐和签名；未持有同一私钥时，不能直接覆盖发布版安装。历史测试、额外样本需求与本次未通过项见 `verification/glass-swipe-2.0.4/README-VERIFICATION-2.0.4.txt`，不应把历史报告当作当前全部功能已经验收。

当前源码是 `WXerding` 仓库 main 分支的正式版快照；Release 附件包含 APK、源码 ZIP、校验和与验收报告。源码不包含构建缓存、安装包、签名私钥或用户数据。
