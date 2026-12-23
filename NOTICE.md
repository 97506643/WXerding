# 第三方材料

- 标准Gradle Wrapper启动脚本和JAR用于启动构建，来源于工作区参考工程的通用Wrapper文件，未复制其应用功能源码。Gradle项目采用Apache License 2.0，许可证全文见[LICENSE-GRADLE.txt](LICENSE-GRADLE.txt)，上游：[Gradle](https://github.com/gradle/gradle)。
- libxposed API/Service由Gradle按坐标获取，不作为源码复制；上游：[API](https://github.com/libxposed/api)、[Service](https://github.com/libxposed/service)，Apache License 2.0。
- AndroidX、Compose及Kotlin协程依赖由Gradle获取，各自许可证以构建依赖中的元数据为准。
- 自0.6.11-rc1起，支付配置、解析、规则与部分运行时参考并适配自[Hchat alt-entry](https://github.com/Hchat-dev/Hchat-alt-entry)固定提交`b9863a7be030823f1d53ec0f1db69b07c4d74fec`，Copyright (c) 2026 Hchat contributors，MIT许可。完整版权与许可声明见[LICENSE-HCHAT-MIT](<LICENSE-HCHAT-MIT>)，并内嵌到APK声明资产。参考不代表与原APK逐字一致或所有功能已验证。
- UI参考用户截图的分类与开关结构，未打包截图、第三方字体或Hchat图标。游戏表情资源文件未放入工程；微信宿主只提供编译外反射访问，不包含微信APK、SO或账号资料。

- themeMuse（`com.thememuse` 0.1.0）的 7 个原始 DEX 与 `libdexkit.so` 来自用户提供的参考 APK，按字节原样打包用于兼容移植；相关权利归原作者。本仓库只说明技术来源，不代表原作者对本正式版背书或授予额外许可。
- 脚本插件运行时复用 [Hchat alt-entry](https://github.com/Hchat-dev/Hchat-alt-entry) 的 BeanShell-Rust 解释器桥接与预处理源码（`bshrs/*`、`me/yun/bsh/rust/*`、`plugin/engine/*`）及 `libbsh_rs.so` 原生库；Hchat 部分 Copyright (c) 2026 Hchat contributors，MIT 许可（见 LICENSE-HCHAT-MIT）；BeanShell-Rust 源自 LSPilot/BeanShell-Rust，Apache License 2.0（见 LICENSE-BSHRUST-APACHE2 与 APK 内 assets/notices/BeanShell-Rust-Apache2.txt）。
- 脚本类生成使用 `com.jakewharton.android.repackaged:dalvik-dx:16.0.1`（Gradle 依赖，Apache License 2.0；上游 dalvik/dx）。脚本插件当前提供 Hchat/WA 风格文件格式与 API 子集，不代表与原 Hchat 完全兼容。
