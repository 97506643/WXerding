# 黑耳钉 1.0.7 构建与验证报告

版本：`versionName 1.0.7` / `versionCode 72`

APK：`BlackEarStud-1.0.7-composer-hint-fix-debug.apk`

APK SHA-256：`7a69d762bfeb5f67be7424290d2ec960fec72d16ae9ce8ff9f1f697e3ce3e184`（7,431,425 字节）

签名证书 SHA-256：`c6514e0edeec2f5ff91cafa87d86d9b4a7d87ab0ee3cacf91d032bf589ad7e06`（Android Debug 证书）

## 本次修复

1. **纠正目标控件**
   - 旧实现使用 `nu5.i.k()` / `lz5.i.p()`，这两者在微信的 `MMFlexEditText` 中返回外层容器 `p0`。
   - 1.0.7 新增反射方法 `sendInputTextView`，分别调用 `nu5.i.i()`（8.0.80）和 `lz5.i.i()`（8.0.81），取得真正的内层编辑控件。
   - 保留 `k()` / `p()` 仅用于输入栏胶囊外圈。
2. **放宽并修正目标校验**
   - 要求 `i()` 返回对象为 `TextView` 且位于当前 `ChatFooter` 内。
   - 不再要求内层控件 ID / 直接父容器 ID 与外层容器匹配。
3. **独立维持自定义提示**
   - 开启功能时注册 `composerHintWatchers` 预绘制监听；仅当文字或颜色不一致时写入。
   - 关闭开关、聊天页退出、Activity 销毁或安装失败时移除监听并恢复原生提示。
4. **双宿主同步**
   - v8080：`nu5.i` / `k()` / `w41.z1` / 对应 ID。
   - v8081：`lz5.i` / `p()` / `o61.z1` / 对应 ID。
   - 两版设置键、校验、界面和运行逻辑一致。

## 测试与验证

| 项目 | 结果 |
| --- | --- |
| `tools/generate-engines.py --check` | 通过，310 个生成源一致 |
| clean `assembleDebug` | 成功（47 tasks） |
| `verify-composer-capsule.py --target overlay` | 双宿主各 266 项 JVM 断言通过，并通过 Android 37 / API 102 编译 |
| `verify-composer-capsule.py --target generated` | 双宿主各 266 项 JVM 断言通过，并通过 Android 37 / API 102 编译 |
| `verify-capsule-settings.py` | 98/98 source checks 通过 |
| `verify-unified-final.py` | 15 项通过，2 项固定宿主 ABI 样本按参数跳过；414 项生产输入哈希一致 |
| `verify-apk.py` | ZIP、12 个 DEX 头、Xposed 元数据、签名、1.0.7 / 72 均通过 |
| `verify-packaged-engines.py` | 7091 项通过；主 classes 6706 |

测试夹具已将 `k()` / `p()` 外层容器与 `i()` 内层 TextView 分离，并断言：
- 默认关闭时保留原生 hint 与 ColorStateList；
- 开启后只修改内层 TextView，不写外层容器；
- 修改文字/颜色实时生效；
- 关闭后恢复原生 hint 与 ColorStateList。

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
  --report build/verification-1.0.7/verify-unified-final.json \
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

- `BlackEarStud-1.0.7-composer-hint-fix-debug.apk`
- `README.md`、`FEATURES_1.0.7.md`、`BUILD_REPORT_1.0.7.md`
- `SHA256SUMS.txt`
- `verification/`：统一验收与分项报告
