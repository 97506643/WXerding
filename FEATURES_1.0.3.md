# 黑耳钉 1.0.3 更新说明

版本：`versionName 1.0.3` / `versionCode 68`
支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64；libxposed API 102。
APK：`BlackEarStud-1.0.3-plugin-glass-bg-debug.apk`
APK SHA-256：`2234f33f081960d7c829995b22a1e846df8650f20673ee31d1819b8c164efb2c`（7,405,561 字节）

## 本次改动

1. **移除模块设置底部“娱乐”标签**
   - 底部导航由四项改为“实用 / 插件 / 设置”三项；首页分类与搜索保持不变。
   - 原骰子猜拳功能仍保留在“实用 → 其他 → 自定义骰子猜拳”。
2. **新增脚本插件页（Hchat 风格）**
   - 参考 [Hchat alt-entry](https://github.com/Hchat-dev/Hchat-alt-entry)，采用其脚本目录格式与调用方式，复用 MIT 许可的 BeanShell-Rust 解释器桥接、预处理源码及 `libbsh_rs.so` 原生库。
   - 支持插件目录 `Android/media/com.tencent.mm/Hchat/脚本插件/<插件目录>/main.java`，可选 `info.prop`、`README.md`、`config.prop`、`log.txt`；支持系统文件选择器导入单个 `.java`/`.bsh` 或 ZIP 插件包。
   - 总开关与每个插件开关默认关闭；支持查看说明/错误、删除插件（二次确认）、刷新和打开插件 `openSettings()`。
   - 已接入真实执行生命周期 `onLoad` / `onUnload` / `openSettings`；API 子集包括 `log`、`toast`、配置读写、反射、`hookBefore/hookAfter/hookReplace/unhook`、`loadJava`、`eval`、`reloadPlugin`；`onHandleMsg` 消息存储监听和 `onClickSendBtn` 发送按钮拦截已接入。
   - **限制**：不是 Hchat 全部 API 的完整移植；`wa` 联系人/数据库、发送文本、媒体下载、长按发送、ProtoBuf、DexKit、插件市场等未实现；只加载 `process=main` 的插件；脚本运行在微信主进程内，无沙箱，请只使用可信脚本。完整 API 子集与示例见 [PLUGIN_API_SUBSET.md](PLUGIN_API_SUBSET.md)。
3. **底部液态玻璃效果与开关**
   - 模块设置底部导航新增液态玻璃绘制：半透明渐变胶囊、顶部高光、细描边与阴影；选中项使用玻璃透镜。
   - 开关位于“设置 → 底部液态玻璃”，默认关闭，保存在模块设置中。
4. **模块背景色与开关**
   - “设置”新增“模块背景色”开关和颜色选项行；颜色编辑页与模块主题色页样式一致，支持 HEX 输入、系统取色、恢复默认（`#F7F2FA`）与保存。
   - 背景色在开启时覆盖设置主页/内容根背景；关闭时跟随当前界面风格默认背景；需重启微信验证。
5. **版本号**
   - `versionName 1.0.3` / `versionCode 68`；设置顶部小版本号与底部说明同步为 1.0.3。
6. **继承 1.0.2**
   - 模块主题色默认 `#1D1B20`、恢复默认按钮、主题色跟随、聊天“只删会话不删记录”、themeMuse 主题及其他既有功能。

## 验证

- clean `assembleDebug` 成功；`verify-plugin-module-ui` 46 项、`verify-generation`、`verify-interface-style`、`verify-capsule-settings`、`verify-browser-switch`、`verify-apk`、`verify-packaged-engines`、`verify-thememuse-port`、`verify-unified-final` 等通过（详见交付目录验证报告）。
- **未真机验证**：未在真实微信/LSPosed 中安装运行；液态玻璃观感、自定义背景色、插件导入与各回调（尤其消息监听、发送按钮拦截及 Hook）均需实机确认；APK 为 Debug 证书签名，不能覆盖其他签名版本，安装前请备份。
