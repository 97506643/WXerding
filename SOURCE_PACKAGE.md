# 黑耳钉 RC35 适配源码包

版本：0.6.13-rc35 / versionCode 65。
支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64，自动按宿主版本路由。

此包为当前工程源码快照：保留 app 公共路由入口、engines 双版本基线、overlays 适配改动（含朋友圈左滑入口、脱敏模块日志、iOS 风格近似的微信四项底栏玻璃效果，以及小程序面板只在完全展开后显示深色背景的门控）、Gradle Wrapper、构建脚本、测试脚本及说明文档。verification 目录中的旧记录保留其生成时原值；本轮独立验收报告另附，不把历史 deviceVerified 字段当成本轮真机结果。

不含构建缓存、生成目录、APK、签名私钥、本地 SDK 配置、Android SDK、第三方依赖缓存或微信安装包。

解压后在项目根目录执行：

    python3 tools/generate-engines.py
    python3 tools/generate-engines.py --check

正常 Gradle 构建：

    bash ./gradlew assembleDebug

Gradle 构建需要自行配置 Android SDK、JDK 及依赖下载环境。现有 APK 补丁构建路线的输入摘要、参数与环境要求见 BUILD_REPORT.md 和 tools/patch-original-apk.py；原始 APK 需自行提供。

SOURCE_SHA256SUMS.txt 记录包内其他文件的 SHA-256，便于核对源码完整性。包外 .zip.sha256 文件用于校验整个 ZIP。
