# 黑耳钉版本更新记录

本文件汇总所有已发布的版本号与更新说明；各版本 APK、源码和验证报告见对应的 GitHub Release。

## v2.0.12（邀请者资料直达与朋友圈视频优化）

- 群成员资料页直接显示邀请者在本群的昵称。点击即可查看资料，取消中间弹窗，保留独立的本机邀请通知历史。
- 修复朋友圈视频单击仍会退出的问题。开启后，轻点画面或黑边显示原生进度条，重复点按或下拉不退出，按返回退出。
- 正式版沿用 R2 的功能代码，版本更新为 `2.0.12` / `versionCode 85`，继续支持微信 8.0.80 和 8.0.81。

[下载与校验](https://github.com/97506643/WXerding/releases/tag/v2.0.12) · [更新说明](FEATURES_2.0.12.md)

## v2.0.11（密友正式版）

- 在 v2.0.10 基础上增加按账号管理的密友名单、5 分钟临时显示和手动恢复隐藏，保留原有本机消息时间和邀请者资料弹窗。
- 适配微信 8.0.80 / 8.0.81 的联系人、转发、发起群聊及群成员页面。保留通讯录字母分组，修正名单变化后的列表刷新。
- 正式版沿用密友 fix4 的功能代码，版本更新为 `2.0.11` / `versionCode 84`。与上一正式版签名一致，可覆盖安装。

[下载与校验](https://github.com/97506643/WXerding/releases/tag/v2.0.11) · [更新说明](FEATURES_2.0.11.md) · [功能与验证范围](CLOSE_FRIENDS_FULL_PORT.md)

## v2.0.10（v36）

- 群成员资料页以弹窗显示进群邀请者，点昵称或“查看资料”打开微信个人资料。
- 本机邀请通知保留独立入口；没有有效邀请者时只显示简短说明。
- 保留 v25 聊天时间行为。`versionCode 83`，支持微信 8.0.80 和 8.0.81。

[下载与校验](https://github.com/97506643/WXerding/releases/tag/v2.0.10) · [更新与验证说明](FEATURES_2.0.10.md)

## v2.0.5（2026-12-28）

- 修复群成员资料页的“邀请详情”入口安装依赖，并接入已验证可用的成员资料页生命周期与点击处理；“邀请详情”可独立开启，不依赖“历史发言记录”开关。
- “邀请详情”弹窗改为分层圆角卡片：标题和本机记录说明分开，记录放入可滚动浅色内容区，显示本机统计范围提示，并使用强调色主按钮。
- 仅显示开启功能后本机识别并保留的明确进群邀请，不回填历史或访问网络；入口/弹窗实机检查范围见验证说明。
- 版本号升级：`versionName 2.0.5` / `versionCode 78`。
- v8080、v8081 邀请详情 JVM 回归各 77 项、资料页和弹窗布局回归各 148 项、宿主设置源码边界各 149 项通过；双引擎生成、正式 APK 构建、APK 身份与签名检查通过。弹窗美化版尚未做新的微信真机视觉验收。

Release：https://github.com/97506643/WXerding/releases/tag/v2.0.5
APK：`BlackEarStud-2.0.5-invite-details.apk`
APK SHA-256：`aa5ef416a6f65e36c3ec26850ac44529bbfc7b8937a287ee5c8281c59697dfb4`
详细说明：[FEATURES_2.0.5.md](FEATURES_2.0.5.md)

## v2.0.4（2026-12-27）

- 优化设置主页与宿主设置页的液态玻璃底栏横向切换：v8080 / v8081 同步使用连续位置进度，浮标、图标、文字和页面内容保持同一过渡坐标。
- 支持连滑、反向拖动、中途接管和取消后的回接；取消横滑时保留原页滚动位置，从设置子页返回时恢复该页滚动位置，双版本实现保持一致。
- 首页转场取消全屏位图捕获，背景采样增加节流与双缓冲，减少重复整页截图和不必要的绘制工作。
- 新增“修改消息时间”：在聊天分类中独立开启，长按支持的文字或引用消息可设置或恢复本机显示时间，不改服务器记录或对方设备。
- 版本号升级：`versionName 2.0.4` / `versionCode 77`。
- 横滑专项通过 67 项 JVM 断言及 3,192 项提取与工具检查；APK ZIP/DEX、模块入口、版本、ABI 和 v2/v3 签名检查通过。部分历史测试未通过或缺少样本，未实测微信 / LSPosed 的帧率和触摸表现。详见[验证说明](verification/glass-swipe-2.0.4/README-VERIFICATION-2.0.4.txt)。

Release：https://github.com/97506643/WXerding/releases/tag/v2.0.4
APK：`BlackEarStud-2.0.4-local-message-time.apk`
APK SHA-256：`e9c5019462299f9db9978543c91fb421fa86de73553d2f1c72d530b0cf547752`
详细说明：[FEATURES_2.0.4.md](FEATURES_2.0.4.md)

## v1.0.8（2026-12-24）

- 修复“自定义转文字提示”文字首尾空格被截掉的问题：`normalizeText()` 不再整体 `trim()`，仅校验去空格后非空、原始长度不超过 48、无控制字符，用户输入的首尾空格按原样保存和显示。
- 保留 1.0.7 的内层编辑器绑定修复（8080 `nu5.i.i()` / 8081 `lz5.i.i()`）与提示持续维持机制。
- 版本号升级：`versionName 1.0.8` / `versionCode 73`。
- 双宿主 composer capsule/hint 测试各 266 项 JVM 断言（overlay 与 generated）、`verify-unified-final` 15 项及 414 项生产输入哈希一致；未在真实微信/LSPosed/真机中运行。

Release：https://github.com/97506643/WXerding/releases/tag/v1.0.8
APK：`BlackEarStud-1.0.8-composer-hint-space-debug.apk`
APK SHA-256：`9ea2f8347f250f5a0c3fb66410310fd664cd495e2f26b1a243bc6367ca07651a`（7,431,417 字节）
详细说明：[FEATURES_1.0.8.md](FEATURES_1.0.8.md)

## v1.0.7（2026-12-24）

- 修复“自定义转文字提示”完全没有效果：旧实现通过 `k()`/`p()` 取得外层 `MMFlexEditText` 容器，改由 `i()` 取得内层 `TextView`（8080 `nu5.i.i()` / 8081 `lz5.i.i()`），只写真正的 hint 文字和颜色。
- 增加独立预绘制监听，在微信原生刷新占位提示后重新应用自定义值；关闭开关、退出聊天或安装回滚时恢复原生值。
- 目标校验改为内层必须为 `TextView` 且位于当前 `ChatFooter` 内，不再依赖错误的 ID / 父容器关系。
- 版本号升级：`versionName 1.0.7` / `versionCode 72`。
- 双宿主 composer capsule/hint 测试各 266 项 JVM 断言（overlay 与 generated）及 `verify-unified-final` 通过；未在真实微信/LSPosed/真机中运行。

Release：https://github.com/97506643/WXerding/releases/tag/v1.0.7
APK：`BlackEarStud-1.0.7-composer-hint-fix-debug.apk`
APK SHA-256：`7a69d762bfeb5f67be7424290d2ec960fec72d16ae9ce8ff9f1f697e3ce3e184`（7,431,425 字节）
详细说明：[FEATURES_1.0.7.md](FEATURES_1.0.7.md)

## v1.0.6（2026-12-24）

- 聊天分类新增“自定义转文字提示”总开关（默认关闭），开启后可编辑原生输入框“可按住 转文字”提示文字与颜色。
- 新增“转文字提示样式”编辑页：提示文字最多 48 个字符、不透明 HEX 颜色、实时预览、手动选色与恢复默认；只修改原生编辑器的 hint，不拦截点击或改动聊天内容。
- 双宿主同步存储键、校验规则和设置路径，配置实时通知当前聊天页；关闭开关时恢复微信原生提示文字、颜色和编辑器行为。
- 版本号升级：`versionName 1.0.6` / `versionCode 71`。
- 该版本存在目标控件绑定错误，已在 1.0.7 修复。

详细说明：[FEATURES_1.0.6.md](FEATURES_1.0.6.md)

## v1.0.5（2026-12-23）

- 彻底移除“模块背景色”：删除设置开关、颜色选择页、存储键、`setModuleBackgroundColor` 操作及自定义背景派生配色，恢复首页、插件页、设置页、支付设置面板和卡片的原界面配色。
- 保留模块主题色、开关滑道颜色、聊天输入栏胶囊外圈颜色以及底部液态玻璃开关。
- 插件默认目录改为 `Android/media/com.tencent.mm/BlackEarStud/脚本插件/`；首次读取时尝试迁移旧 `Hchat/脚本插件` 目录，同名插件不覆盖，迁移失败时继续兼容读取旧目录。
- 参照 [WeChat_LiquidGlass v0.2.8](https://github.com/AieXile/WeChat_LiquidGlass/releases/tag/v0.2.8) 重做设置页底栏液态玻璃：增加半透明表面、染色层、顶部光泽、高光描边和柔和阴影；沿用原生 Canvas，不引入 Compose Backdrop 依赖，默认关闭。
- 保留 1.0.4 的插件中文元数据/脚本编码修复，以及既有 themeMuse、脚本插件、聊天和微信双版本支持。
- 版本号升级：`versionName 1.0.5` / `versionCode 70`。
- clean `assembleDebug`、生成引擎锁定检查、JVM/源码验证、APK 打包检查和 `verify-unified-final` 均通过；未在真实微信/LSPosed/真机中运行。

Release：https://github.com/97506643/WXerding/releases/tag/v1.0.5
APK：`BlackEarStud-1.0.5-plugin-path-glass-debug.apk`
APK SHA-256：`7a4a8487028fe14b48e196c14f5fb4af95dd2c588cb526e701b1e1f325969910`（7,409,141 字节）
详细说明：[FEATURES_1.0.5.md](FEATURES_1.0.5.md)

## v1.0.2（2026-12-23）

- 模块主题色默认值改为 `#1D1B20`。
- 全新安装、未单独保存过主题色、旧版“经典蓝”默认回退时均使用 `#1D1B20`。
- 模块主题色编辑页“恢复默认（#1D1B20）”按钮同步；点击填入默认值，仍需点“保存”写入。
- 保留浅色主题色的前景自动加深适配；深色主题色下序号圆牌、选中底色和文字按原混色方案保持可读。
- 版本号升级：`versionName 1.0.2` / `versionCode 67`；设置主页顶部小版本号与底部说明同步更新。
- 保留 `v1.0.1` 的全部改动（主题色恢复默认、设置主页跟随主题色、聊天只删会话保留记录等）。

Release：https://github.com/97506643/WXerding/releases/tag/v1.0.2
APK：`BlackEarStud-1.0.2-dark-default-debug.apk`
APK SHA-256：`c68bc56a9914547660d613f8e8090f91e04e17659b3f785a757ff8566274d71d`（6,217,379 字节）
详细说明：[FEATURES_1.0.2.md](FEATURES_1.0.2.md)

## v1.0.1（2026-12-23）

- 模块主题色编辑页新增“恢复默认”按钮（本版默认值为 `#E7EAFB`）；填入默认值后仍需点“保存”。
- 设置主页全面跟随模块主题色：标题、版本号、搜索框、分组标题、卡片/导航表面、行标题/副标题/箭头、数字圆牌、底部导航；浅色主题色自动加深前景色以保持可读。
- 设置主页顶部显示小号版本号。
- 聊天分类新增“只删会话不删记录”开关（默认关闭）：开启后长按聊天列表会话点“删除该聊天”会改走微信原生“不显示该聊天”流程，只移除会话、保留本机聊天记录；支持微信 8.0.80 / 3220 与 8.0.81 / 3240。
- 版本号升级：`versionName 1.0.1` / `versionCode 66`。
- 保留 `v1.0.0` 的 themeMuse 主题等功能。

Release：https://github.com/97506643/WXerding/releases/tag/v1.0.1
APK：`BlackEarStud-1.0.1-screenshot-color-debug.apk`
APK SHA-256：`d0dd4682701174316a3dac299526aa83e0bbf6cbb6511c04e0645ae03b97ae84`（6,217,363 字节）
详细说明：[FEATURES_1.0.1.md](FEATURES_1.0.1.md)

## v1.0.0（2026-12-22）

- 首个正式版：基于 BlackEarStud 0.6.13-rc35 统一包，支持微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64，libxposed API 102。
- 完整移植 themeMuse 主题（7 个 DEX 与 libdexkit.so 原字节打包），入口改为 **美化 → 主题**，保留导入、历史主题切换、主题名修复、预览、启动图、自定义字体等。
- 保留 RC35 的输入栏胶囊描边、自定义撤回提示、朋友圈左滑菜单、底栏液态玻璃、小程序面板展开阈值等改动。
- 内部版本字段沿用 `versionName 0.6.13-rc35` / `versionCode 65`（与已测试的 r4 APK 哈希一致）。

Release：https://github.com/97506643/WXerding/releases/tag/v1.0.0
APK：`BlackEarStud-1.0.0-themeMuse-debug.apk`
APK SHA-256：`3d6c926d5cb3229aa339eb4742702d7314f0709b07eec7285d7aaa649cdb9250`（6,210,359 字节）
详细说明：[FEATURES_1.0.0_THEMEMUSE.md](FEATURES_1.0.0_THEMEMUSE.md)

## 历史测试版

| 版本号 / 标签 | 发布日期 | 更新说明 |
|---|---|---|
| `v0.6.13-rc35-taskbar-shade-v4` | 2026-12-19 | 微信小程序面板只在完整展开后显示深色遮罩，半展开/轻拉不提前出现。 |
| `v0.6.13-rc35-liquid-glass-v3` | 2026-12-19 | 为微信四项底栏增加 iPhone 风格半透明浮动胶囊与局部折射，默认关闭。 |
| `v0.6.13-rc35-v2` | 2026-12-19 | 修复朋友圈长评论区左滑；加入脱敏模块运行日志查看、复制与分享页面。 |
| `v0.6.13-rc35` | 2026-12-18 | RC35 统一包（8.0.80/3220 与 8.0.81/3240）：输入栏胶囊描边、自定义撤回提示等。 |

更早的 `0.6.13-rc31` 至 `0.6.13-rc34` 更新说明保存在仓库根目录的 `FEATURES_0613_RC31.md` 至 `FEATURES_0613_RC34.md`；这些版本未单独建立 GitHub Release。

## 通用说明

- 所有 APK 使用 Android Debug 证书签名（SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`），不能覆盖使用其他原签名证书的版本；安装前请备份。
- 当前版本均未在真机微信/LSPosed 中逐项验收，具体边界见各版本的详细说明和 Release 附件中的验证报告。
- 本项目与腾讯/微信无关联；请自行承担安装与使用风险。
