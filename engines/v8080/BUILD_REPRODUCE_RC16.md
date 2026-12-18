# RC16完整源码构建与验证

版本0.6.12-rc16/code45，包名com.luckycry.blackearstud，modern libxposed API102，适配官方微信8.0.80/3220/ARM64。

## 离线检查

JDK21、Python3、Kotlin2.4.20缓存依赖及org.json:json:20250517：

```sh
python3 tests/verify-payment-final-rc16.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的JSON路径>
```

前后验证RC16 134份冻结生产输入；运行RC15 18套检查+选择器结构检查。选人数据/服务、Android和微信回调使用替身或不触发。selector UI检查并不运行Android View，桌面org.json不证明与Android libcore完全一致。旧RC15/14 runner不用于核验现行RC16生产冻结。

## SDK构建

JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20，compileSDK37/min26/target35。已正确配置SDK/缓存/aapt2的环境：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

本会话用已有build-env包装脚本准备Android ARM64 aapt2；依赖缓存和本地环境不在源码包中。保留原编译警告，不称零warning。源码无keystore私钥/APK/SO/local.properties/构建cache/真实用户数据，自行debug签名可能不同，无法保证同证书覆盖。

安装/验收：同签名覆盖RC16后完全结束微信再打开，不卸载/清数据。检查说明入口已去除、留言命名、好友群聊选择全屏效果和标签/筛选/确认保存。未真机渲染，需自行查看大字、横屏、键盘及系统导航栏布局；无需发测试红包/执行金融操作。
