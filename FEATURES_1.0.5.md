# 黑耳钉 1.0.5 更新说明

版本：`versionName 1.0.5` / `versionCode 70`
支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64；libxposed API 102。
APK：`BlackEarStud-1.0.5-plugin-path-glass-debug.apk`
APK SHA-256：`7a4a8487028fe14b48e196c14f5fb4af95dd2c588cb526e701b1e1f325969910`（7,409,141 字节）

## 本次改动

1. **彻底移除模块背景色**
   - 删除设置页“模块背景色”开关、“模块背景色选择”行及颜色编辑页。
   - 删除 `ModuleColorOptions.KEY_BACKGROUND`、`KEY_BACKGROUND_ENABLED`、`setModuleBackgroundColor` 与 `ModuleUiStyle` 自定义背景派生方法。
   - 首页、插件页、设置页、支付设置面板和卡片恢复各界面风格默认配色；模块主题色、开关滑道颜色、聊天输入栏胶囊外圈颜色和底部液态玻璃开关保留。
2. **插件默认目录改为 BlackEarStud 专属目录**
   - 新目录：`Android/media/com.tencent.mm/BlackEarStud/脚本插件/<插件目录>/`。
   - 首次列出插件时尝试把旧 `Hchat/脚本插件` 目录中的插件移动到新目录；同名目录不覆盖，移动失败或旧目录仍存在时继续读取旧目录，保证已有插件可用。
   - 导入的新插件写入新目录；删除操作同时兼容新、旧目录。
3. **底栏液态玻璃参照 WeChat_LiquidGlass v0.2.8 重做**
   - 参考 [WeChat_LiquidGlass v0.2.8](https://github.com/AieXile/WeChat_LiquidGlass/releases/tag/v0.2.8) 的玻璃层叠材质：低透明度表面、染色层、顶部 45% 光泽渐变、高光描边和柔和环境阴影。
   - 设置页底部导航使用统一玻璃胶囊，选中标签使用更明亮的玻璃胶囊；浅色/深色模式使用对应透明色。
   - 未引入该仓库的 Compose Backdrop 依赖；沿用当前模块原生绘制实现，默认关闭，关闭时保持原 `GradientDrawable` 路径。
4. **版本号**
   - `versionName 1.0.5` / `versionCode 70`；设置页顶部版本号和底部说明同步为 1.0.5。
5. **保留 1.0.4 与 1.0.3**
   - 保留插件中文元数据/脚本 UTF-8、GB18030 解码修复；Hchat 风格脚本插件、移除“娱乐”标签、底部液态玻璃开关、themeMuse 主题等全部既有功能。

## 验证

- 使用现有构建环境执行 clean `assembleDebug`，并通过 `verify-generation`、`verify-plugin-module-ui`、`verify-interface-style`、`verify-liquid-glass-look`、`verify-capsule-settings`、`verify-conversation-delete`、`verify-browser-switch`、`verify-generated-runtime`、`verify-thememuse-port`、`verify-packaged-engines`、`verify-apk`、`verify-unified-final` 等测试。
- **未真机验证**：未在真实微信/LSPosed 中安装运行；插件目录迁移、液态玻璃实际观感、背景色移除后的各页面视觉均需实机确认。APK 为 Debug 证书签名，安装前请备份。
