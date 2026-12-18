# RC14源码复现与安装

code43/0.6.12-rc14，包名com.luckycry.blackearstud，modern libxposed API102，固定官方微信8.0.80/3220/ARM64。新增的是全局回复来源显示、确认应用普通文字与执行状态；不是更换原发送路径或完整复制所有Hchat功能。范围见[功能说明](<FEATURES_0612_RC14.md>)。

## 离线回归

准备JDK21、Python3、Kotlin2.4.20编译依赖缓存和真实org.json:json:20250517运行时：

```sh
python3 tests/verify-payment-final-rc14.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的JSON路径>
```

共18套：反馈26个实际类合成场景、Policy160项、UI23源码契约和滚动19项，以及此前保留的其它回归；前后核[134份冻结输入](<RC14_PRODUCTION_INPUTS.json>)。Android/宿主/结果wrapper为替身，不执行真实消息、领取、网络或资金；桌面JSON不证明Android libcore完全等价，源码契约不执行布局/手势。旧runner只核对应旧版本，不能用RC13入口称当前生产输入未变。

## 构建

JDK21/Gradle9.7.1/AGP9.4.1/Kotlin2.4.20，compileSdk37/min26/target35；SDK/缓存/aapt2正确配置环境：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

本会话Android ARM64使用已有build-env包装脚本传入SDK、缓存和可执行aapt2，该本地环境不随源码提供。新环境不保证开箱离线构建，保留现有编译警告。源码不含APK/SO/keystore私钥/缓存/local.properties或真实用户数据，自行debug签名可能不同，不能保证覆盖已发布APK。

## 使用步骤

已交付APK与之前原证书相同，覆盖后完全结束微信并重开，不卸载清数据、不重导主题。进入“自动抢红包→回复设置”，检查当前全局私聊/群聊步数及文本来源；若希望使用上方固定“回复文字”，点击“将回复文字应用到群聊和私聊”，阅读替换说明并确认。它创建全局各一条步骤，不修改模板/默认模板选择/绑定，不能突破模板禁回。以后改固定文字需再次应用这两个步骤，不会自动同步或补发旧消息。

若后续日常使用仍不回，查看运行统计的最近回复规则/有效步数/执行状态，区分0步、等待、模板、桥不可用、队列拒绝等。状态仅本进程最近一条，同账号隔离，重开进程消失正常；无需专门发红包做资金测试，勿外发完整回包或账号/群名/交易信息。

没有真机复测，不声称用户真实失败病因已经确认或送达有保障；部分媒体取消/队列状态仍可能停留等待。完整Hchat复刻原目标和其余功能缺口保留。
