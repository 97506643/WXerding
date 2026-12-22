# BlackEarStud 主题移植报告：ThemeClub 与 ThemeMuse 静态参照

## 结论与边界

本次在 **BlackEarStud 0.6.13-rc35 / versionCode 65 / v15** 工作副本上，依据用户提供的 ThemeClub ZIP 和 `themeMuse` APK 静态代码证据，补齐一组可验证、有限范围的主题能力。微信 8.0.80 与 8.0.81 分别使用隔离生成源；不改 `engines/` 或 `engines/BASELINES.json`。

这**不是 ThemeMuse 或 ShelbyTheme 的完整复刻**，也不代表真实微信/LSPosed 运行成功。ThemeMuse 是 `com.thememuse` 0.1.0、作用域为微信的 Xposed APK；参考包未包含内置主题素材。下述行为结论是对反汇编方法、资源名、目标 ID 的静态分析，不证明其在设备上的行为，也不保证 ThemeMuse 与当前微信 ABI 相同。

## 输入与参考资料

- BlackEarStud v15 输入 APK SHA-256：`bc934bf302f98d6702a9916e6eb1fd77c328c98a8ca2b5c8a4cf051fae5d6d96`
- BlackEarStud v15 基线源码 ZIP SHA-256：`5b0d7daa1f26c3800faf3273cad1c1503c6cf81b1d49bcd02a37d81fa1786262`
- ThemeMuse APK SHA-256：`865b6b03cc375f0f632738c7f115d9afed8b61a921f6cd27f0cf44babae75cb2`
- 主题样本：`/sdcard/Download/DSH-Go/ThemeClub-解密/` 内 23 个用户提供的 ZIP。未复制 ThemeMuse 授权容器、AES 密钥或登录/授权流程；未实现授权绕过。

## 录屏对照结论与证据边界

- ThemeMuse 录屏的首页/通讯录/发现/“我”页背景更完整地延伸至顶部；BlackEarStud 录屏顶部可见浅灰实底。现已加入 LauncherUI-only 的 `home_top_bg[_dark]`、状态栏采样色与受限双 action icon 路径，但这是基于 APK 静态 ABI 的源码修复，当前构建和静态检查并不证明录屏级视觉结果。
- 通讯录录屏中的类别入口图标样式不同，White rows 下半段也有白底残留。本次把 ThemeMuse 明确按 `default_*` 分类名称替换的八个 drawable 名称映射到四种类别图；没有按整页清背景或隐藏联系人行，因此原生行底色可能仍与 ThemeMuse 不同。联系人资料独立子页普通白底也不能据此推断全 app 主题失效。
- BlackEarStud 录屏里的大液态底栏来自 BlackEarStud 独立的“底栏液态玻璃”设置；该功能默认关闭，但录屏配置已开启。ThemeClub bottom artwork 现有消费者会在液态开关关闭时使用 `home_bottom_bg` 和四组 normal/select 图；液态开关开启时明确由液态 runtime 优先，不把两种风格叠加。
- 空聊天录屏里 ThemeMuse 有雪景内容背景，BlackEarStud 显示浅灰内容区和橙色输入栏描边。会话背景实现仍只在精确 `TestTimeForChatting` 及唯一、已验证结构内触发；没有放宽 hook 来追求命中截图。若该页没有经过目标路径或结构不符合门槛，静态修复不意味着背景已显示。ThemeMuse 录屏没有实际消息气泡可比，因此不据此判断双方气泡差异；现有消息类型限制见下表。
- 状态栏图标、窗口 inset、导航区差异受设备/系统和 app 布局影响，录屏静态对照不能全部归因于主题。壁纸 ZIP 样本与录屏雪景相符，但不代表完成真实微信运行时验收。

## 新增与加强的可移植能力

| 能力 | 当前移植 | 证据与安全边界 |
| --- | --- | --- |
| drawable 名称映射 | 白名单扩为 **115 个资源名 / 82 种不同图标素材名**，两个版本共用精确 ThemeMuse `ICON_MAP`，并纳入 ThemeMuse 对联系人类别图标的八个精确宿主 entry-name 分支；23 个已解密主题 ZIP 都包含这 82 种日间素材。 | hook 仅处理 `com.tencent.mm` 的 `drawable`，不匹配时保留微信原生。微信 8.0.81 APK 的资源表中 112/115 个名称存在；新增八个联系人名称都存在，原有三个缺失项仍是 `icons_outlined_emoji`、`icons_outlined_live_nearby`、`music_regular`。未取得 8.0.80 的同级资源表，运行时仍按包名、资源名和 drawable 类型精确过滤。 |
| 首页上方 chrome | 使用 ThemeClub `home_top_bg[_dark]` 给 LauncherUI 唯一可见 ActionBarContainer 设背景，按 ThemeMuse 逻辑从顶图采样状态栏颜色；唯一且恰好两个可见 action ImageView 时按屏幕 x 顺序应用 `home_top_search/add`。 | 仅 LauncherUI 主 Activity 内扫描；数量歧义、素材缺失、原 Drawable 不可恢复时跳过；关闭主题或 Activity teardown 时条件恢复原背景、图标及状态栏颜色。不是系统状态栏图标颜色/窗口 inset 复刻。 |
| 四项底栏主题图 | 将 `home_bottom_bg` 与 first/second/third/four normal/select 图接到精确 `LauncherUIBottomTabView` 四项面板；从 `getCurIdx()` 更新选中 PNG，暗色时背景用 dark 资产（图标没有 dark 变体则回退日图）。 | 两版 DEX 静态核对 `E: LinearLayout`、4 个原生 tab 子项和 `TabIconView`（其直接父类为 ImageView），精确查找 TabIconView 而排除 badge ImageView。自定义 `onDraw` 会在 ImageView superclass 之后绘制原生 Bitmap 字段，因此运行时按精确 ABI 暂存、清空并在退出时有条件恢复 `d/e/f`，以 `setImageBitmap` 应用主题素材；保留 native label/badge/listener/selected 状态。BlackEarStud“底栏液态玻璃”显式开关优先，开启时使用液态样式而不叠 ThemeClub 图。素材未齐或结构不唯一则不应用。 |
| 联系人类别图标 | 对 `default_chatroom`、`default_chatroom_box`、`default_contactlabel`、`default_ipcall`、`default_fmessage`、`default_brand_contact`、`default_brand_contact_new`、`default_servicebrand_contact` 映射四个 ThemeClub contact PNG。 | 名称集合来自 ThemeMuse `onAvatarResourceSet` 的 substring 分支，并在微信 8.0.81 drawable 资源表确认；替换仍是全局 exact drawable-entry hook，不假设只有联系人页会使用这些名称。微信 8.0.80 资源表未取得。 |
| 四个主标签背景 | 继续应用 `full_common_bg` 日/夜背景。 | 不把聊天背景素材误作四页主背景；保留缺失深色素材时的日间回退。 |
| 聊天会话背景 | 新增 `full_chat_bg.png`（可选 `_dark`），只尝试应用于精确类 `com.tencent.mm.ui.tools.TestTimeForChatting`，且必须在经验证的聊天根内唯一命中。 | 名称与容器类来自 ThemeMuse `BeautyBackground.chatBitmap` / `isChatContainer` 的静态字串和调用点；不是设备截图或真机 ABI 证明。 |
| 输入栏与底部装饰 | 接入静态图标 `bpe/bqr/bjz` 对应素材，以及 `qhl/d9e/p6x` 背景；面板素材用于经 `bl8` 定位的父容器和底部面板。 | 只在主线程和精确宿主作用域操作；使用无固有尺寸背景，保存/恢复背景、图片和 padding；不改布局、测量尺寸、文本或点击行为。未移植 `bql` send button，因为参考同时清空其文字并改变宽高。三种输入栏图标的深色文件纳入可选白名单，但当前 23 个主题 ZIP 都没有对应 `_dark.png`，故夜间仍回退日图。 |
| 普通消息气泡 | 保持普通左右文字气泡 NinePatch / 文字色能力。语音 type `34` 只在精确方向行的 `brp/brl` 复用相应方向气泡底图，不强行改行高度。 | `Bubble_*` 仍按受限整数 dp 解析；NinePatch chunk 不可用则跳过该路径。 |
| 红包/转账行 | 仅对精确消息类型 `419430449`（`0x19000031`）与 `436207665`（`0x1a000031`）应用 `bkg` 红包/转账气泡、`a3o/a45` 图标；`RED_TITLE_COLOR[_DARK]` 对应 `a3y/a3m`，`RED_DETAIL_COLOR[_DARK]` 对应 `a46/a44`。 | 反汇编目标与当前 8.0.81 资源 ID 清单可作静态对照；颜色日/夜回退按已解析主题字段执行。Recycler 行重绑前先恢复原生状态。type `49` 因无法确认 subtype `6` 的宿主 ABI，明确跳过，避免把所有文件/卡片都套成同类气泡。 |
| 主题素材预览与容量 | 预览列出当前版本识别出的可用效果/未完整适配项；NinePatch 气泡用拉伸示例；有独立深色主背景/气泡时可切换日/夜预览。保存上限和提示统一读取 `WechatThemeManager.MAX_SAVED`，实际上限 **10**。 | 文案明确预览不是微信宿主截图；预览不等于应用或真机显示。 |

## 明确未实现

- ThemeMuse / ShelbyTheme 的加密 `Assets.themeClub` 容器、密钥、服务端授权、登录或安装协议；本次只接受已有 ThemeClub ZIP。
- `chat_time_bg.9.png` 与微信时间控件样式；避免与现有 `ChatRowRuntime` 的 `timeTV` restore 所有权互相覆盖。
- 文件消息专用行；type-49 其他 subtype / 卡片 / 文件仍保留微信原生。
- GIF / `TC_` / `TP_` 播放、动态素材播放器，以及所有未列入白名单的控件或素材类别。
- 发送按钮标签/尺寸、Panel 子项底色清除、真实设备的系统字体/窗口 inset/页面遮挡与 GPU 绘制验证。

## 安全与生命周期

导入仍沿用有界 ZIP/JSON/PNG 解码约束与像素预算；PNG 文件名不代表格式。Surface runtime 的 hook 只在主线程、精确类/ID/包名/聊天根/账户与 talker 范围内工作；素材缺失、目标歧义或原 Drawable 无法安全恢复时跳过。detach 清理通过结构化定位聊天根完成，不依赖账户/talker 在 teardown 瞬间仍可读取。WeakHashMap 值不强持有其 View key。

## 验证结果（非真机）

- `python3 tools/generate-engines.py`、`--check` 与 `python3 tests/verify-generation.py`：通过；302 份隔离源码生成一致，1,567 项 baseline/overlay 锁、生成身份与源码边界断言通过；379 项 RC35 生产输入摘要一致。未改 `engines/` 或 `engines/BASELINES.json`。
- `python3 tests/verify-wechat-theme-club.py`：通过 **720 项/版本**（v8080、v8081）的 JVM ZIP/package/resource/surface 断言（包括 23 个主题 ZIP）；回归检查顶部/底栏消费、TabIconView 精确字段类型和 `d/e/f` 清理/回滚恢复、缓存选择态及联系人映射。Android Bitmap/NinePatch 是 JVM 替身，不代表 Android 图形运行。
- `python3 tests/verify-themeclub-row.py`：通过 **35** 项生产行 runtime + JVM 替身断言；不代表微信 hook、Android 绘制或设备结果。
- `python3 tests/verify-generated-runtime.py`：通过 **10** 个生成运行时套件（统一验收运行）。
- `python3 tests/verify-packaged-engines.py`：通过 **6,195** 项 APK 双引擎/DEX/声明隔离检查（主 DEX class definition 计数 5,810）。
- `python3 tests/verify-apk.py ...`：11 个 DEX、模块元数据、作用域和 APK 结构通过；Android Debug 测试证书 V2 签名有效，不是正式发布签名。统一最终验收 **15 项实际检查通过 + 2 项宿主 ABI 检查按显式参数跳过**；跳过原因是本工作区缺少精确固定的微信 8.0.80 APK 样本。其余历史基线/运行时/模块检查通过，完整记录见 `verification/outputs/theme-review-final.json`。
- 双版本 `bash ./gradlew --no-daemon clean assembleDebug -Pandroid.aapt2FromMavenOverride=/root/workspace/blackearstud-build-env/bin/aapt2-override/aapt2`：JDK 21、Android SDK 37 构建成功。SDK 平台目录有一个不一致位置提示，不影响本次成功构建。
- 微信 8.0.81 APK 资源表交叉检查：115 个映射名中 112 个存在，三个既有缺失名是 `icons_outlined_emoji`、`icons_outlined_live_nearby`、`music_regular`；8 个新增联系人名称均存在。8.0.80 宿主 APK 样本未取得，不声称已检查其资源表。
- 未列为通过项的旧回归：baseline payment runner 的 pinned-composer-layout 因工作区缺少 `/root/workspace/reverse8080/weixin8080android3220_arm64.apk` 而停止；先前已知 `verify-composer-background.py` 也依赖本树不存在的 `outputs/round-color-v2/previous-runtime-v8080.kt`。未补造这些历史证据，不把它们算作本次主题回归通过。

## 最终 APK

本轮最终双版本构建与统一验证结果：

- 包名：`com.luckycry.blackearstud`；版本：`0.6.13-rc35` / versionCode `65`；APK 内含 11 个 DEX，主 DEX class definitions 为 5,810。
- 构建大小：4,034,871 字节。
- APK SHA-256：`2bb0e87a40d20ff9eb4791c0c243682128b8a31afc381dc109e319c55ec41b7b`。
- Android Debug 测试签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`（V2 验证有效）；不是原正式发布证书，不能覆盖正式签名安装。
- 统一报告 `verification/outputs/theme-review-final.json` 标记 passed；包含双版本 ThemeClub 各 720 项、打包检查 6,195 项。两项需精确微信 8.0.80 样本的历史宿主 ABI 检查因样本缺失而显式跳过，非通过项。
- 构建、DEX、JVM、静态 ABI 和 APK 检查均非真机绘制验证；`runtimeVerified=false`，没有安装或操作真实微信/LSPosed。

**验证边界：**做了静态 APK 分析、JVM 替身断言、Android API 编译与 APK 结构/签名检查；没有安装或运行微信/LSPosed，没有设备/Android UI 实际渲染验证。APK verifier 的 `runtimeVerified` 为 false，不能由上述检查推导成真机兼容。
