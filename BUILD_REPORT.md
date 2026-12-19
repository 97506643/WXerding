# 黑耳钉 RC35 构建说明

版本 0.6.13-rc35，versionCode 65，包名 `com.luckycry.blackearstud`。一个模块包支持微信 8.0.80/3220/ARM64 与 8.0.81/3240/ARM64，使用 modern libxposed API 102。

## 变更范围

聊天输入区和按住说话控件分别绘制 2dp 胶囊描边，默认色 `#BFC7D5`，可在“实用 → 美化”调整。本次 round-color-v2 将圆角限制在原生背景代理中：代理只按 22dp 上限裁切背景绘制，恢复 Canvas 后由微信绘制文字与光标，不修改 View 的 outline 或 clipToOutline；描边改在 footer 的 ViewOverlay 中于子控件之后绘制，因此不会被文字、光标或子控件覆盖。零留白外层仍可显示选色。主题更新后重新包装最新背景，退出聊天时恢复原生背景及其回调并移除描边。底部“设置”标签提供界面风格、模块主题色和开关滑道颜色，三种颜色独立保存。

消息防撤回的现有样式页支持自定义完整提示语，允许重复使用 `{昵称}`，也可省略占位符。保留字号、浅色与深色预览。保存样式不改变防撤回总开关。RC34 群员提示、浏览器设置等沿用原实现。

## 构建与回归

本次使用 JDK 21、Kotlin 2.4.20、Android SDK 37、libxposed API 102、D8 和本机 smali 工具构建。先执行 `python3 tools/generate-engines.py` 和 `python3 tools/generate-engines.py --check`。两版共生成 290 份源码，另有 2 份公共入口源码。`tools/patch-original-apk.py` 校验 RC35 输入摘要，编译、核查类引用并更新 classes3、6、7、8、10 五个 DEX，保留其他条目内容。示例与依赖路径参数见该脚本。工程不包含签名私钥、SDK、依赖缓存或微信安装包。

新版已完成双版本 Kotlin 编译、D8、类引用及 ABI 检查；本轮签名测试包和未签名候选包各通过 6041 项 APK 类、隔离与内嵌条目检查。签名测试包使用与上一版胶囊测试包相同的 Android Debug 证书，已通过 apksigner V2/V3 校验，但与原 RC35 签名证书不同，不能直接覆盖原签名版本。此前测试版和待签名版各通过 6039 项 APK 类与资源检查，独立颜色保存和入口检查通过。详细背景与运行时结果以本次交付压缩包内的 verification 记录为准。旧版的 245 项描边测试没有覆盖外层零留白容器，不能当作本次显示效果的证据。原版发布流程的 16 组完整验收还需要原始环境、宿主静态样本和原签名，本次未执行整套发布验收。

## 朋友圈左滑菜单（整条动态内容区更新，2026-12-19）

本次依据录屏将识别区域扩展到整条普通动态内容区。8.0.80 使用 holder `h` 根视图、`L` 更多按钮和 `bu/ou` 绑定 ABI；8.0.81 使用 `h`、`M` 和 `iu/uu`。两版按根视图实际解析出的 `dispatchTouchEvent` 声明类安装钩子，不假定根视图一定是 `ViewGroup`。行复用时先清旧映射并排除广告；左滑确认后只取消当前子控件触摸，抬手时调用该动态更多按钮的 `performClick()`，保留微信原生点击回调。设置仍在朋友圈分类的独立子页即时保存。

`python3 tools/generate-engines.py --check` 确认 290 份生成源码与锁定输入一致；`tests/verify-moments-swipe-menu.py` 通过 54 项双版本静态合同；`assembleDebug` 在 JDK 21、Kotlin 2.4.20 和 Android SDK 37 下成功（使用环境提供的 ARM64 AAPT2）；`tests/verify-packaged-engines.py` 通过 6059 项 APK 类/隔离/入口检查，主 DEX 共 5674 个类定义。`tests/verify-apk.py` 确认 APK 结构、11 个 DEX、版本 0.6.13-rc35/code 65、微信作用域及 V2/V3 签名有效。最终测试 APK 为 4,766,424 字节，SHA-256：`6c29cb44bd22bb964be8bd1ae6ad98ac5e1b1443e3a5513c3bfa2e2834e95ed0`，测试证书 SHA-256：`6fd3b800702081efc3b8aa45dd138e7f56ba02803e02d64682dcc1f5562e2604`。报告位于 `verification/outputs/moments-content-swipe-apk.json` 与 `verification/outputs/moments-content-swipe-packaged.json`。

未在真实微信/LSPosed 中安装或触摸验收；这些构建、静态合同与 APK 检查不能证明真机手势、原生菜单布局或菜单文案。

## 签名

本轮签名测试包已通过 V2 和 V3 验证，与上一版胶囊测试包使用同一证书。原签名检查对 RC35 原包通过，对本次测试包因证书不同而拒绝。原证书 SHA-256 为 `5609181c775a2189890a695a713c6cc39537a19ed97ab3a403b04a26eb022a32`。测试证书 SHA-256 为 `6fd3b800702081efc3b8aa45dd138e7f56ba02803e02d64682dcc1f5562e2604`。未找到匹配原证书的签名私钥或有效轮换材料。未签名候选 APK 不能直接安装。

## 验证边界

验证使用离线编译、静态样本和隔离 JVM 替身。未安装或修改微信，未读取真实聊天、联系人或私人数据库。真机仍需确认多行输入、语音长按及转文字、取消手势、表情和加号按钮、浅深色对比度、不同字体和真实撤回提示的显示效果。
