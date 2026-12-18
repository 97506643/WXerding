# RC12界面版构建与验证

版本`0.6.12-rc12`／code41。范围仅红包转账原生设置UI与版本显示，微信8.0.80/3220/ARM64、modern libxposed API102。支付运行时、保存仓库和配置模型对RC11相同摘要；旧APK/源码不覆盖。

## 运行离线检查

准备JDK21、Python3、缓存Kotlin2.4.20依赖和真实org.json:json:20250517运行时：

```sh
python3 tests/verify-payment-final-rc12.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的JSON路径>
```

入口核[134份生产输入](<RC12_PRODUCTION_INPUTS.json>)，运行原15套和新增UI结构检查，共16套，再核生产源码未变。Android/微信/Hook/SQL使用JVM替身；UI19项是源码结构与保存契约检查，不是视图测量、截图对比或真机操作。未执行真实账号、媒体、消息或资金业务。旧RC11/RC10入口只能核历史各自版本，不应在当前工作树运行后冒称同版复核。

## 编译

JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20，SDK37/min26/target35。ARM64环境需能运行的aapt2与SDK；本会话使用已有build-env包装脚本配置依赖缓存/SDK/aapt2。常规配置环境可执行：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

离线须已缓存依赖，不能保证未知环境开箱即编译。源码不含私钥、keystore、缓存、local.properties、第三方SO或用户文件；自行编译debug签名可能不同，不能保证覆盖已发布APK。编译警告保留。

## 安装与UI验收

已发布RC12与RC11原证书一致，可覆盖安装后完全结束微信再打开；无需卸载、清数据或重导主题。配置保留，建议先只检查界面：全屏边界、顶部返回/说明、每组设置和模板入口、统计/说明页、编辑取消/保存结果、大字体/系统字体、键盘与状态栏/导航栏。没有代用户操控微信或执行金融测试。

UI成功不能当资金功能已全部适配；不保证与参考截图逐像素一致。范围和未完成能力见[RC12说明](<FEATURES_0612_RC12.md>)。
