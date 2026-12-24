# 黑耳钉 1.0.8 构建与验证报告

版本：`versionName 1.0.8` / `versionCode 73`

APK：`BlackEarStud-1.0.8-composer-hint-space-debug.apk`

APK SHA-256：`9ea2f8347f250f5a0c3fb66410310fd664cd495e2f26b1a243bc6367ca07651a`（7,431,417 字节）

签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`（Android Debug 证书）

## 本次修复

1. **保留提示文字首尾空格**
   - `ComposerHintOptions.normalizeText()` 去除整体 `trim()`，仅校验去空格后非空、原始长度不超过 48、无 ISO 控制字符。
   - 用户在提示文字前加的空格会原样保存并显示。
   - 双宿主同步修改。
2. 保留 1.0.7 的内层编辑器绑定修复（8080 `nu5.i.i()` / 8081 `lz5.i.i()`）与持续维持机制。
3. 版本升级为 `1.0.8` / `versionCode 73`。

## 测试与验证

| 项目 | 结果 |
| --- | --- |
| `tools/generate-engines.py --check` | 通过，310 个生成源一致 |
| clean `assembleDebug` | 成功（47 tasks） |
| `verify-composer-capsule.py --target overlay` | 双宿主各 266 项 JVM 断言通过，并通过 Android 37 / API 102 编译 |
| `verify-composer-capsule.py --target generated` | 双宿主各 266 项 JVM 断言通过，并通过 Android 37 / API 102 编译 |
| `verify-capsule-settings.py` | 98/98 source checks 通过 |
| `verify-unified-final.py` | 15 项通过，2 项固定宿主 ABI 样本按参数跳过；414 项生产输入哈希一致 |
| `verify-apk.py` | ZIP、12 个 DEX 头、Xposed 元数据、签名、1.0.8 / 73 均通过 |
| `verify-packaged-engines.py` | 7095 项通过；主 classes 6710 |
| `verify-generation.py` | 1567 项通过 |
| `verify-plugin-module-ui.py` | 46 项通过 |
| `verify-interface-style.py` | 2186 + 1086 项通过 |

## 构建命令

```text
B=/root/workspace/blackearstud-build-env
source "$B/env.sh"
bash ./gradlew clean assembleDebug \
  -Pandroid.aapt2FromMavenOverride="$B/bin/aapt2-override/aapt2" \
  --console=plain
```

## 验证命令

```text
source /root/workspace/blackearstud-build-env/env.sh
python3 tests/verify-unified-final.py \
  --report build/verification-1.0.8/verify-unified-final.json \
  --android-jar /root/workspace/blackearstud-build-env/android-sdk/platforms/android-37.0/android.jar \
  --cache /root/workspace/blackearstud-build-env/gradle-user-home/caches/modules-2/files-2.1 \
  --skip-host-native-sample-checks \
  --expected-signer-sha256 c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06
```

## 边界

- 未在真机安装，也未在微信 8.0.80 / 8.0.81 或 LSPosed 中运行验证。
- 运行时测试基于 JVM 假实现（Android View/TextView、SharedPreferences、Handler、libxposed、宿主控件树等），不能证明真实字体渲染、真实布局或宿主动态更新提示的最终视觉效果。
- 两个固定宿主 ABI 样本检查因本地缺少固定样本而跳过（`--skip-host-native-sample-checks`）。

## 交付文件

- `BlackEarStud-1.0.8-composer-hint-space-debug.apk`
- `README.md`、`FEATURES_1.0.8.md`、`BUILD_REPORT_1.0.8.md`
- `SHA256SUMS.txt`
- `verification/`：统一验收与分项报告
