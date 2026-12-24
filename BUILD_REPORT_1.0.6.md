# 黑耳钉 1.0.6 构建与验证报告

版本：`versionName 1.0.6` / `versionCode 71`

APK：`BlackEarStud-1.0.6-composer-hint-debug.apk`

APK SHA-256：`cfc8fcb588e081f5f756270ca4a9e00d049b19283b8a4f3ea80eb2154c481bc9`（7,430,105 字节）

签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`（Android Debug 证书）

## 实现内容

### 1. 配置模型与校验

新增 `config/ComposerHintOptions.kt`（双版本一致）：

- `composer_hint_customization_enabled`：默认关闭的总开关。
- `composer_hint_text`：提示文案，默认 `"可按住 转文字"`；去除首尾空白，非空，最多 48 个字符，拒绝 ISO 控制字符（换行、制表等）。
- `composer_hint_text_color`：不透明 HEX 文字颜色，默认 `#BFC7D5`，复用 `ModuleColorOptions.normalizeColor` 校验并规范化为 `#RRGGBB`（拒绝透明值、非法字符、缺 `#` 等）。
- 提供 `normalized()/validated()/preferenceMap()/writeTo()/fromBundle()/fromPreferences()`；损坏或类型错误的偏好设置会回退默认值，不导致宿主或模块崩溃。
- 该颜色与“聊天输入栏胶囊外圈颜色”（`composer_capsule_color`）完全独立。

### 2. 设置存储

`config/HostSettingsStore.kt`（双版本同步）：

- 总开关加入受控布尔键集合。
- 新增 `setComposerHintOptions` 持久化操作：只接受正好包含文案与颜色两个字符串键的 `Bundle`，规范化后写入；非法类型 / 超长 / 控制字符 / 非法颜色统一拒绝。
- 快照中返回总开关、文案、颜色；启动时对已有设置做清洗，保留有效键，损坏或未知值不污染配置。
- 新键不参与旧版远程/旧设置迁移播种，避免旧数据意外开启功能。

### 3. 图片设置界面入口

`ui/HostSettingsScreen.kt`（双版本一致）：

- 在**聊天**分类新增总开关“自定义转文字提示”（默认关闭）。
- 新增“转文字提示样式”页面入口与 `COMPOSER_HINT` 页面，父级为 `CHAT`。
- 新增 `ui/ComposerHintForm.kt`：提示文案编辑、不透明 HEX 颜色输入、手动选色、实时预览、恢复默认、保存与取消；只在可编辑状态允许保存，成功响应后清除草稿，失败保留草稿。
- 聊天分类计数更新为 11 项，首页搜索增加“自定义转文字提示”。

### 4. 运行时绑定

`xposed/ChatQuickBarRuntime.kt`（双版本同步，仅保留各自宿主 ABI 常量差异）：

- 识别真实目标为原生输入编辑器：`getToSendEt()` 包装类型（8.0.80 `nu5.i.k()` / 8.0.81 `lz5.i.p()`）返回的 `TextView`，并要求控件 ID、父容器 ID 及位于 footer 内匹配。
- 监听与功能相关的 SharedPreferences 键；开启时设置编辑器的 `hint` 与 `hintTextColor`。
- 关闭开关、退出/解绑或安装失败时，如果当前值仍为本模块上次写入值，则恢复微信当时的原始 hint 文案及 `ColorStateList`；若运行期间微信修改了提示，则先记录微信的新原值再应用自定义值，关闭时恢复最新原值。
- 不替换控件、不修改草稿 / 点击 / 发送行为。
- 默认关闭，未开启时完全不修改原生提示。

### 5. 生成与打包

- `tools/generate-engines.py` 将两个新增文件加入 additive overlay。
- `overlays/MANIFEST.json` 登记四个新增 overlay 文件（两个文件 × 双宿主）及更新后的 overlay SHA-256。
- 生成 310 个隔离引擎源文件；`python3 tools/generate-engines.py --check` 通过。

### 6. 测试覆盖调整

- `tests/verify-composer-capsule.py`：编译真实 `ComposerHintOptions` 与运行时，覆盖默认关闭、开启、改文案/颜色、关闭恢复、规范化、Bundle 往返、类型拒绝、偏好回退；双宿主 overlay 与 generated 两种目标各 265 项 JVM 断言，并实际通过 Android 37 / libxposed API 102 编译。
- `tests/verify-generated-runtime.py`：对生成树的真实源文件运行 10 个投影测试套件（5 套 × 2 宿主），通过 258 项（每宿主 quick runtime）等断言。
- `tests/verify-browser-switch.py`：编译列表补入 `ComposerHintOptions.kt`。
- `tests/verify-capsule-settings.py`、`tests/verify-interface-style.py`：适配双宿主显示文案与状态字段。
- `tests/verify-apk.py`、`tests/verify-plugin-module-ui.py`、`tests/verify-unified-final.py`：版本常量升级为 1.0.6 / 71；APK 校验默认签名改为当前调试证书。

## 验证结果

| 验证项 | 结果 |
| --- | --- |
| clean `assembleDebug` | 成功（47 tasks，参数指定本机 AAPT2） |
| `tools/generate-engines.py --check` | 通过，310 个生成源一致 |
| `verify-generation.py` | 1567 项通过 |
| `verify-plugin-module-ui.py` | 46 项通过 |
| `verify-capsule-settings.py` | 98/98 通过 |
| `verify-interface-style.py` | 2186 项 source/tool/input 通过 + 1086 项 JVM 断言通过 |
| `verify-composer-capsule.py`（generated，双宿主） | 各 265 项 JVM 断言 + Android 37/API 102 编译通过 |
| `verify-generated-runtime.py` | 10/10 投影套件通过 |
| `verify-apk.py` | ZIP、12 个 DEX 头、元数据、签名、版本 1.0.6/71 通过 |
| `verify-packaged-engines.py` | 7091 项 APK 类/隔离/入口载荷检查通过；主 classes 6706 |
| `verify-unified-final.py` | 15 项通过；2 项固定宿主 ABI 样本检查按参数跳过；414 项生产输入哈希一致 |
| `RC35_PRODUCTION_INPUTS.json` | 414 项哈希已刷新，生产输入未变更 |

`verify-unified-final.py` 运行参数：

```text
python3 tests/verify-unified-final.py \
  --report build/verification-1.0.6/verify-unified-final.json \
  --android-jar /root/workspace/blackearstud-build-env/android-sdk/platforms/android-37.0/android.jar \
  --cache /root/workspace/blackearstud-build-env/gradle-user-home/caches/modules-2/files-2.1 \
  --skip-host-native-sample-checks \
  --expected-signer-sha256 c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06
```

## 边界说明

- **未在真机安装，也未在微信 8.0.80 / 8.0.81 或 LSPosed 中实际运行验证**。
- 上述运行时测试使用 JVM 假实现（Android View/TextView、SharedPreferences、Handler、libxposed、宿主控件树等），只证明编译、逻辑与断言行为，不证明真实字体渲染、真实控件布局、宿主版本内部差异或微信动态更新提示的实际效果。
- 两个固定宿主 APK 的监控/昵称 ABI 样本检查因本地缺少固定样本而跳过（`--skip-host-native-sample-checks`），与本次新增功能无关。
- 旧版基线引擎测试文件保持未改动；仅在生成树投影时补充新增配置文件的编译输入，以保持历史基线锁定哈希不变。

## 交付文件

- `BlackEarStud-1.0.6-composer-hint-debug.apk`
- `README.md`、`FEATURES_1.0.6.md`、`BUILD_REPORT_1.0.6.md`
- `SHA256SUMS.txt`
- `verification/`：统一验收 JSON、生成/组件/样式/APK 等报告
