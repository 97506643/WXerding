# RC13构建与离线复现

版本0.6.12-rc13/code42，包名com.luckycry.blackearstud，modern libxposed API102；只适配官方微信8.0.80/3220/ARM64。修复内容见[功能说明](<FEATURES_0612_RC13.md>)。

## 离线回归

准备JDK21、Python3、缓存Kotlin2.4.20编译依赖及真实org.json:json:20250517运行时：

```sh
python3 tests/verify-payment-final-rc13.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的JSON路径>
```

入口核[134份输入冻结](<RC13_PRODUCTION_INPUTS.json>)，运行18套回归后再次核摘要。Policy160项、实际Feedback联合17场景、滚动源码契约19项；其余原测试保留。所有JSON/临时媒体数据为合成；Android/API102/微信/服务/SQL为替身，不执行真实领取/通知/消息/账号/网络/资金，不证明桌面JSON与Android完全等价。滚动检查是源码契约，不是View layout运行。

旧runner只核对应历史输入，不可拿RC12入口核当前RC13再称同版输入未变。

## 构建

JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20，compileSdk37/min26/target35。正确配置SDK/缓存/aapt2的常规环境可用：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

本会话Android ARM64环境使用已有build-env包装脚本传入SDK/缓存/ARM64 aapt2；该本地环境不随源码包提供，未知新环境不保证开箱构建。原有弃用/类型/Java8警告保留。

源码包含完整源、测试、Gradle wrapper、许可和摘要，不含APK/SO/keystore私钥/local.properties/缓存或真实用户数据。自行debug签名可能不同，不能保证覆盖已发布APK。

## 安装和检查

已交付RC13原证书相同，可覆盖后完全结束微信再打开；不要卸载、清数据、删除统计或重导主题。已有配置/历史计数保留。旧版误归未知的记录不能准确反推，不修改为成功、不扫描或补发旧回复。

先检查进入统计子页再返回是否停在原位置，统计里是否显示最近结果/最近判定/反馈状态。若日常使用仍出现问题，仅需这些固定状态，不发完整回包、账号/群名、交易ID、原金额或URL；不必专门做资金交易测试。

未做用户设备复测；准确处理的是已复现代码缺陷，不代表所有环境下反馈失效都已经解决。原领取请求/Hook时点/发送防重逻辑与设置保存仓库不变。完整Hchat五项移植仍未完成。
