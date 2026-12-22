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

## 微信底栏 Liquid Glass 视觉更新 v3（2026-12-19）

参照用户的 iPhone 底栏截图调整两版共用的玻璃绘制外观：浅/深色轨道透明度下调，补充两层轻量圆角阴影，选中托底由纯白改为逐级半透明，并保留高光边、折射材质开关、原生四项导航子 View、原图标/标签/角标及触摸监听。手势区域与 44dp 最小触控约束没有改动。功能开关依旧默认关闭，局部页面折射继续独立 opt-in。

`python3 tests/verify-liquid-glass-look.py` 通过 20 项双版本视觉/隔离静态契约；每版原有 liquid bottom-bar 34 项、镜片动画 10,103 项、Drawable 生命周期 31 项、轮廓/采样区域 17,939 项、材质绑定 14 项、局部采样器 144 项均通过。另 `tests/verify-moments-swipe-menu.py` 通过 56 项，避免本次美化覆盖此前左滑修复。

`bash gradlew --no-daemon assembleDebug -Pandroid.aapt2FromMavenOverride=<本机构建环境的 ARM64 AAPT2>` 成功，生成 v8080/v8081 隔离源码并完成双版本 Kotlin 编译、DEX 打包。生成源码 290 项匹配，1,543 项基线/覆盖与身份锁定通过；最终 APK 通过 6,087 项包类、隔离与入口检查。统一最终验收通过，355 项冻结构建输入匹配；因当前没有精确固定的微信宿主 APK 样本，2 项宿主原生 ABI 检查按参数跳过。

最终测试 APK 大小 4,782,808 字节，SHA-256：`6968e0c03cd9f4f212577899991b169dfbfd7b70ecbefc5148602684e7921f08`。使用与 RC35 v2 相同的 Android Debug 测试证书，V2/V3 签名验证通过（证书 SHA-256：`6fd3b800702081efc3b8aa45dd138e7f56ba02803e02d64682dcc1f5562e2604`）；不能覆盖原版正式签名安装。详细 JSON 记录随 v3 交付。

以上视觉契约、替身与打包检查不执行 Android GPU、微信真实布局或设备截图验证。没有真机确认浅/深主题、四个选中态、底部 inset、系统导航手势或性能；“Liquid Glass”是基于截图的近似效果，不是 Apple 私有渲染实现。

## 小程序面板深色背景完整展开门控 v4（2026-12-19）

基于本机提供的录屏，抽帧看到微信主页列表在“小程序最近”页面完全展开前已被深色层覆盖。只在已登记 Launcher 主页面且微信主背景主题可用时，将任务栏的 `DynamicBgContainer`、`GradientColorBackgroundView` 与 `TaskBarBottomView` 三个精确角色在拖动过程中临时设为 alpha=0；原生 `TaskBarContainer` 进度的 `currentOffset >= fullOffset` 时恢复原 alpha。松手/反向关闭、主题停用和页面销毁均有回收路径，不调用或重放原生滚动，不改列表、触摸及动画时长。通讯录、发现和“我”页不受影响。

读取本机 8.0.80/3220 与 8.0.81/3240 APK 的静态 DEX 后，确认色彩回调分别为 `b0.v(FII)V` / `b0.u(FII)V`，任务栏进度为 `TaskBarContainer.n(FII)V` / `o(FII)V`，两版都以 `p2 >= p3` 表示完成展开；TaskBarBottomView 画刷颜色资源 `0x7f060305` 默认是 `#ff7a7396`。新门控采用两版 TaskBarContainer 原生进度回调并严格匹配 Launcher、主页面、taskbar/controller 与三背景 View 身份。

`tests/verify-taskbar-shade.py` 的 9 项端点几何/JVM 测试每版通过，14 项源码/身份契约通过；另外 8.0.80 的色彩/进度回调及 TaskBarBottomView 静态检查、8.0.81 相同检查均通过。APK 样本哈希与方法依据记在 `verification/outputs/taskbar-shade-abi.json`。这只是 APK 静态 ABI 证据，不执行主机代码。

本次双版本 Kotlin/DEX 构建成功；生成源码 292 份匹配，1,547 项覆盖/身份锁定通过，359 项冻结生产输入完全匹配。最终 APK 通过 6,101 项包类、隔离与入口检查，统一验收通过；其中两项既有原生 ABI 检查需固定 8.0.80 样本，因样本不可用而跳过。APK 为 4,791,000 字节，SHA-256：`3aad40fba1ba850360e82a9d4349f0a53a2ab5825beeede51069b1668e903471`；同 RC35 v2/v3 测试证书的 V2/V3 签名验证通过，证书 SHA-256：`6fd3b800702081efc3b8aa45dd138e7f56ba02803e02d64682dcc1f5562e2604`。没有在真实微信重新录制；用户仍需确认轻微下拉不变暗、全展开后才出现深色背景，并检查松手、收起和快速反向手势。完整任务栏端点报告为 `verification/outputs/taskbar-shade-gate.json`。

## v5 实际颜色回调门控

第二段录屏仍显示半展开变暗，静态反汇编确认上一版漏掉了真正来源：8.0.80 的 `com.tencent.mm.plugin.taskbar.ui.b0->v(FII)V` 与 8.0.81 的 `b0->u(FII)V` 在拖动中直接向背景接口发送 alpha+颜色，并调用 `TaskBarBottomView.setDrawColor(I)`。v5 在这两个回调上使用 `proceedWith` 只把半展开的第一个 alpha 入参改为 `0f`；原生逻辑、颜色值、第三进度参数和调用次数不改。主页面身份由 taskbar/controller、主题可用性和同一个 Launcher decor 根链共同守卫，完整端点或回到 0 时放行原始参数。

v5 门控回归通过 16 项双版本源码/身份合同，每版 9 项端点边界 JVM 测试；两份宿主 APK 的 `b0.v/u(FII)`、`TaskBarContainer.n/o`、`TaskBarBottomView.setDrawColor` 静态证据已保存。当前仍未在用户手机实际安装 v5，因此不宣称录屏问题已最终解决。

## v5 本地构建（不上传 GitHub）

用户要求后续完成前不要上传 GitHub；本次没有执行任何 GitHub push/release。v5 local final3 只生成到本地交付目录，APK 大小 4,791,000 字节，SHA-256：`364c24e000ee3fd71e9a68adc8abab466512779918dac16599bfb3d5f3241e11`；源码 ZIP 大小 4,473,652 字节，SHA-256：`54345403558f5a95f42f7017c8b6878dc80520adf4ac1bc7199163dc165dfa8f`。`verify-apk.py`、6,103 项双引擎包检查和 unified final 均通过；359 项冻结输入匹配。v5 相比 v4 新增的是实际 `b0.v/u(FII)` alpha 回调门控，并复用同一原生 n/o(FII) 回调提供的 total 偏移。交付清单、APK/源码校验文件和报告均对应 final3 本地产物；没有 ART、真实微信或真机渲染验证，安装后仍需用户自行重放录屏场景，再决定是否上传。

## ThemeMuse / ThemeClub 录屏差异审查最终构建（2026-12-21）

依据两段录屏、ThemeMuse smali 与微信宿主 DEX/资源表静态证据，加入 LauncherUI 顶部 chrome、ThemeClub 四项底栏图 consumer、精确联系人类别 drawable 映射等有限修复。特别处理了两个宿主版本 `TabIconView` 自定义 `onDraw` 绘制原生 `d/e/f` Bitmap 的交互：清空前暂存、异常时回滚、退出时按字段是否仍由本模块清空而有条件恢复。两个版本在 v15 隔离源内构建；baseline 和 `engines/BASELINES.json` 未修改。

JDK 21 / Android SDK 37 / 本地 ARM64 AAPT2 override 下 `clean assembleDebug` 成功。生成源 302 份匹配；1,567 项覆盖/身份锁定通过，379 项 RC35 生产输入 hash 匹配；ThemeClub JVM suite 每版本 720 项、行 runtime 35 项、打包 APK 6,195 项通过。统一最终验收通过，报告 `verification/outputs/theme-review-final.json`；因本工作区没有精确 pinned 微信 8.0.80 APK，两个历史 host ABI 检查按明确命令行参数跳过。最终 APK 4,034,871 字节，SHA-256 `2bb0e87a40d20ff9eb4791c0c243682128b8a31afc381dc109e319c55ec41b7b`，使用 Android Debug 测试证书且 V2 签名有效。真实微信/LSPosed 未安装、未操作；ThemeClub/JVM、静态 DEX、APK 和构建结果都不代表设备绘制成功。
