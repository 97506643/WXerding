# 黑耳钉 2.0.4 验证说明

- 版本：`2.0.4` / `versionCode 77`
- APK：`BlackEarStud-2.0.4-glass-swipe.apk`
- APK SHA-256：`a3c66054ef2e9ad606b3ed4b9282e84ea9d839e0d96627c267e1abe418cd719e`
- 签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`

## 更新内容与入口

- 两个宿主的模块设置主页、宿主设置页和液态玻璃底栏使用共享的连续横向进度，页面、浮标、图标与文字同步过渡。
- 支持连续横滑、反向拖动、中途接管和取消后的回接；取消横滑时保留原页滚动位置，从设置子页返回时恢复该页滚动位置。
- 取消首页转场的整页位图捕获，复用已排版页面；背景采样合并请求、节流并使用双缓冲，减少重复绘制。此处是实现变更，不是实测帧率提升承诺。
- 使用入口：「设置 → 界面 → 底栏样式 → 液态玻璃」；「功能 → 美化」下的微信原生底栏是另一项设置。

## 版本与安装边界

包名 `com.luckycry.blackearstud`，应用名称「黑耳钉」，无独立桌面启动器，从微信设置中进入。仅 arm64-v8a，minSdk 26 / targetSdk 35，modern libxposed API 102，静态作用域仅 `com.tencent.mm`。适配目标为微信 8.0.80 / 3220 与 8.0.81 / 3240；不是所有微信版本通用包。

本版为不可调试的 Release 构建，沿用 2.0.3 的 Android Debug 证书。不同签名的同包名版本不能直接覆盖，请在升级前备份配置。源码不提供签名私钥。

## 本次发布通过的检查

- `python3 tools/generate-engines.py` 及 `--check`：生成并核对 336 个隔离引擎源文件。
- `verify-generation.py`：1,567 个 baseline、overlay、有效源码和身份合同检查。
- `verify-interface-style.py`：20,059 个 JVM 断言，另有 3,337 个源码、工具和输入检查。
- `verify-home-swipe.py`：67 个实际宿主主页横滑 JVM 断言，以及 3,192 个横滑代码提取与工具检查。
- `verify-module-backup.py`：v8080 / v8081 双宿主实际归档、回滚、损坏归档拒绝和路径边界 JVM 检查通过。
- 液态玻璃源码合同：20 项通过；插件界面、模块备份、主题行和双版本路由检查通过。
- `verify-generated-runtime.py`：两个宿主的 direct-actions、quick-chip-ui、local-settings、chat-row、quick-runtime 五组生成源码测试均为 exit 0；报告见 `generated-runtime.json`。
- ThemeClub：每个宿主 724 项归档、包与资源运行时 JVM 断言通过；composer capsule 每个宿主 266 项 JVM 断言，并通过 Android 37 / libxposed API 102 的编译合同。
- Release APK：ZIP、单根 DEX checksum/SHA-1、版本、包名、arm64-v8a、Xposed 入口、静态作用域和类隔离检查通过；主 DEX 6,402 个类。
- `verify-packaged-engines.py`：6,801 项统一 APK 类、隔离、入口和嵌入引擎检查通过。
- themeMuse 打包检查：6,441 项通过；7 个原始 DEX 和 `libdexkit.so` 与参考文件逐字节一致。
- `apksigner` 的 v2/v3 验证均通过，签名证书 SHA-256 与 2.0.3 一致。
- `zipalign -c -P 16 4` 对发布 APK 的校验通过。
- 在隔离源码克隆中重新执行 `:app:assembleRelease` 成功（JDK 21.0.13.1、Gradle 9.7.1、compileSdk / Build Tools 37；58 个任务执行，不是 `clean` 构建）。包中 35 个成员无重复且 CRC 正常；除 `META-INF/version-control-info.textproto` 外，34 个成员与发布 APK 内容逐字节一致。唯一差异是 Git 克隆记录其当时提交，而非 Git 构建记录 `NO_SUPPORTED_VCS_FOUND`。这验证了代码和资源内容一致，不表示整个 APK 或 ZIP 全字节可复现。

## 补充检查结果

以下历史或专项脚本逐项运行，结果不等同于真机验证：

- 通过：unified-routing（130 cases / 32,855 assertions）、custom-recall-prompt（双宿主各 25 source checks / 64 JVM assertions）、group-monitor-links（双宿主各通过 Android 37 / API 102 编译及 271 focused link assertions）、moments-swipe-menu（56 static contracts）、monitor-nicknames（双宿主各 428 assertions）、monitor-render-timing（双宿主各通过编译及 108 assertions）、theme-screenshot-regressions（source contracts）、themeclub-row（35 assertions）、taskbar-shade（双宿主合计 80 contracts）。
- `verify-conversation-delete.py` 退出码 1：脚本仍硬编码旧的聊天分类文案 `10 项功能`，当前设置页实际为 `11 项功能`。这是历史文本合同失配；不证明删除功能实际有问题，也不等于删除功能完成验证，不把该脚本结果写成通过。

## 未通过或无法复核的历史项目

这些项目没有被改写来“变绿”，也没有纳入通过承诺：

- 旧 `verify-browser-switch.py` 的 RC33 raw wrapper 文本合同因新增 `weKitPortRuntime` 包裹层而失败；这不是直接的浏览器运行故障证明。打包引擎中的浏览器 API / flag 检查仍通过。
- `verify-capsule-settings.py` 仅 4/8 通过，失败项依赖旧 home-tab 映射和已经重做的 UI 文本/结构。
- `verify-composer-background.py` 缺少冻结的历史 runtime 输入。
- `verify-monitor-nickname-native.py` 与 `verify-group-monitor-native.py` 需要未随源码提供的历史微信 APK 样本，未伪造样本继续验证。
- `verify-unified-final.py` 固定检查 1.0.8 / 73 及 RC35 生产输入，未把它当作 2.0.4 的门禁；没有修改冻结输入或重写历史清单。

## 边界

本次没有安装 APK，没有在真实微信或 LSPosed 中加载，也没有做 Android 真机渲染、触摸分发、帧率、动画时序、文件选择器回调、主题实际效果、支付自动化或各页面业务验收。JVM 测试中的 Android、微信宿主和 API 对象是替身或合同模型；APK 包体检查不能替代设备测试。天气和在线语句功能若启用，会访问源码中声明的公开服务；默认在线语句关闭，天气只使用用户手动选择的城市中心坐标，不读取设备定位。

公开的机器可读结果：

- `apk-verified.json`
- `generated-runtime.json`
- `packaged-engines.json`
- `thememuse.json`

## 下载与校验

[GitHub Release v2.0.4](https://github.com/97506643/WXerding/releases/tag/v2.0.4) 提供五个附件：

1. [APK](https://github.com/97506643/WXerding/releases/download/v2.0.4/BlackEarStud-2.0.4-glass-swipe.apk)：签名安装包。
2. [源码 ZIP](https://github.com/97506643/WXerding/releases/download/v2.0.4/BlackEarStud-2.0.4-source.zip)：从对应 Git 提交归档，内含逐文件 `SOURCE_SHA256SUMS.txt`。
3. [SHA256SUMS.txt](https://github.com/97506643/WXerding/releases/download/v2.0.4/SHA256SUMS.txt)：其他四个附件的 SHA-256，不包含自身。
4. [本验证说明](https://github.com/97506643/WXerding/releases/download/v2.0.4/README-VERIFICATION-2.0.4.txt)。
5. [verification-2.0.4.zip](https://github.com/97506643/WXerding/releases/download/v2.0.4/verification-2.0.4.zip)：仅含本说明与上列四个脱敏 JSON。

将五个附件下载到同一目录，在有 sha256sum 的终端执行：

```bash
sha256sum --check SHA256SUMS.txt
```

源码解压后在工程根目录执行 `sha256sum --check --quiet SOURCE_SHA256SUMS.txt`，构建步骤见 `SOURCE_PACKAGE.md`。GitHub 自动生成的 Source code ZIP / tar.gz 不是上述自建源码 ZIP，不能套用附件的 ZIP 校验值。SHA-256 用于核对文件一致性，不代替签名验证或对发布者的信任判断。

不公开私人中间目录、签名私钥、原始日志或用户数据。报告包仅包含上述公开文件；不把构建缓存、SDK、微信 APK、样本主题包或额外安装包打进源码及报告附件。
