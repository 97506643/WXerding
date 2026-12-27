# 黑耳钉 2.0.5：邀请详情入口与弹窗美化

## 版本身份

- `versionName 2.0.5` / `versionCode 78`
- 包名：`com.luckycry.blackearstud`
- 支持微信 8.0.80 / 3220 与 8.0.81 / 3240，ARM64，modern libxposed API 102
- 签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`

## 本次改动

1. 群成员资料页的“邀请详情”入口接入资料页现用的 `initView` / `onResume` 生命周期和原生偏好点击回调；不再依赖邀请消息观察器的内部微信 ABI 安装步骤。
2. “邀请详情”开关可独立控制资料页入口，不要求同时开启“历史发言记录”。点击后按当前资料页传入的群和成员 ID 查询本机已保存数据。
3. 详情弹窗改为分层圆角卡片：蓝色功能标识、标题和副说明、浅色可滚动记录区域、记录范围提示，以及强调色“知道了”按钮。
4. 邀请记录仅包含功能开启后本机识别并保存的明确进群邀请；不扫描或补齐历史、不联网、不向群发送。入口可见不代表历史记录完整，也不保证所有微信版本的消息观察 ABI 均可用。

## 验证范围与边界

- v8080 / v8081 各通过 77 项 InviteDetailsRuntime JVM 断言、148 项 GroupHistoryRuntime / 弹窗布局 JVM 断言，以及 149 项宿主设置源码边界检查。
- 双引擎生成锁与源码摘要校验、正式 APK ZIP/DEX/manifest/作用域检查、对齐和 V2/V3 签名验证通过。
- fix3 的“邀请详情”入口已由用户确认在微信资料页出现；本版弹窗样式更改尚未再次在微信真机上验收，因此不把 JVM 布局检查当作实际显示效果证据。
- 这版使用与 v2.0.4 相同的 Android Debug 证书；源码包不包含密钥。覆盖安装前请核对来源并备份。

## 下载与校验

GitHub Release：<https://github.com/97506643/WXerding/releases/tag/v2.0.5>

APK：`BlackEarStud-2.0.5-invite-details.apk`  
APK SHA-256：`aa5ef416a6f65e36c3ec26850ac44529bbfc7b8937a287ee5c8281c59697dfb4`。

离线验收细节见 `verification/invite-details-2.0.5/README-VERIFICATION-2.0.5.txt`。
