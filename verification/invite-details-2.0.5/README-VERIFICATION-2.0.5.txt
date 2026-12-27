# 黑耳钉 2.0.5 邀请详情验证说明

- 版本：`2.0.5` / `versionCode 78`
- APK：`BlackEarStud-2.0.5-invite-details.apk`
- APK SHA-256：`aa5ef416a6f65e36c3ec26850ac44529bbfc7b8937a287ee5c8281c59697dfb4`
- APK 大小：`5,909,249` 字节
- 包名：`com.luckycry.blackearstud`
- 签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`

## 变更范围

- 群成员资料页的“邀请详情”入口使用已验证的资料页生命周期与偏好点击回调，不再依赖邀请观察器内部的微信 ABI 安装步骤。
- “邀请详情”开关独立控制入口；点击后按当前资料页传入的群和成员 ID 查询本机已保存记录。
- 详情弹窗改为圆角卡片布局：蓝色功能标识、标题/说明分层、浅色可滚动记录区、本机记录范围提示和强调色主按钮。
- 数据边界未改变：只显示功能开启后本机识别并保存的明确进群邀请，不扫描完整历史、不联网、不向群发送。

## 通过的检查

- v8080：InviteDetailsRuntime 77 项、GroupHistoryRuntime/弹窗布局 148 项、FeatureOptions 299 项、本地设置 1536 项、HostSettings 源码边界 149 项。
- v8081：InviteDetailsRuntime 77 项、GroupHistoryRuntime/弹窗布局 148 项、FeatureOptions 299 项、本地设置 1536 项、HostSettings 源码边界 149 项。
- 界面样式 JVM：20,059 项；源码/工具/输入检查：3,340 项；插件模块界面合同：54 项。
- 双引擎生成：338 个隔离引擎源文件；生成锁和 baseline/overlay/身份合同：1,573 项。
- 正式构建：JDK 21、Gradle 9.7.1、Android SDK/Build Tools 37，使用本机 ARM64 AAPT2；`:app:assembleRelease` 成功。
- APK 检查：单根 DEX、ZIP/CRC、包名、版本、minSdk/targetSdk、arm64-v8a、Xposed 入口、静态作用域、类隔离和双引擎打包通过；`verify-apk.py` 及统一打包检查通过。
- `zipalign -c -p 4` 通过；`apksigner` V2/V3 通过，签名证书与 v2.0.4 一致。

机器可读报告：

- `apk-verified.json`
- `packaged-engines.json`
- `jvm-v8080.txt`
- `jvm-v8081.txt`
- `interface-style.txt`
- `generation.txt`

## 验收边界

fix3 已由用户确认资料页入口出现；本次 2.0.5 对弹窗样式做了改动，但没有再次在真实微信/LSPosed/真机上做视觉截图验收。JVM Android 替身、静态合同、APK 构建和签名检查不能替代设备上的布局、字体、颜色、滚动和触摸体验确认。安装前请备份；本版沿用 Android Debug 证书，签名不同的同包名版本不能直接覆盖。

源码不包含签名私钥、微信 APK、SDK、构建缓存或用户数据。
