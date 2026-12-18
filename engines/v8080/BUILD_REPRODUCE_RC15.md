# RC15复现与安装

版本0.6.12-rc15/code44，固定官方微信8.0.80/3220/ARM64，modern libxposed API102。变更见[单一回复设置说明](<FEATURES_0612_RC15.md>)。

## 离线验证

准备JDK21、Python3、缓存Kotlin2.4.20编译依赖及org.json:json:20250517运行时：

```sh
python3 tests/verify-payment-final-rc15.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的JSON路径>
```

入口前后核[134份生产输入](<RC15_PRODUCTION_INPUTS.json>)，运行18套测试；反馈测试编译实际规则、设置、Policy与Feedback，Android/host结果用替身；UI/滚动是源码契约，非布局/手势执行。桌面org.json不证明Android libcore完全一致，没有微信账号/真实消息/网络/资金操作。历史runner只验证各自历史版本，不可用于当前输入冒称未变。

## 构建

JDK21/Gradle9.7.1/AGP9.4.1/Kotlin2.4.20，SDK37/min26/target35。正确配置SDK、依赖缓存和可运行aapt2环境可执行：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

本会话Android ARM64使用既有build-env脚本配置SDK/缓存/aapt2，环境不随源码提供，不能保证未知新环境开箱离线编译。编译警告保留。源码不含APK/SO/keystore私钥/local.properties/构建缓存或真实用户数据；自行生成debug签名可能不同，不能保证覆盖发布版。

## 安装后

同签覆盖，完全结束微信后重开，不卸载/清数据/重导主题。打开自动抢红包→回复设置，回复启用时重新保存回复文字并确认，统一全局群私聊步骤；或关闭再开启并确认。仅升级不会迁移旧空列表。独立模板/绑定不变仍有优先级，取消保存不改原配置，不补发旧消息。若后续仍无回复，运行统计的固定状态可用来定位；不要专门进行资金测试或提交账号/群名/原始回包。未真机验收，不保证消息送达或完整Hchat复制。
