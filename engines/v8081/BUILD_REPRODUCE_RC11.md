# RC11源码与构建复现

版本`0.6.12-rc11`／versionCode40，modern libxposed API102，固定官方微信8.0.80/3220/ARM64。源码不含真实账号、媒体、签名私钥、构建缓存或原参考SO。

## 离线校验

需JDK21、Python3、缓存Kotlin2.4.20编译依赖与真实org.json:json:20250517 jar：

```sh
python3 tests/verify-payment-final-rc11.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的结果JSON路径>
```

此入口先核[134份生产输入](<RC11_PRODUCTION_INPUTS.json>)，运行15套检查，再复核摘要未变。原13套包含图片29场景；新增语音观察器34场景、语音桥联合14场景。它不执行Gradle、APK/JNI、真实数据库/微信/音频/网络或账号业务，不下载依赖。测试中的Android/Host/队列/SQL是生成替身；文件操作只作用于自己的临时合成fixture。

Media/Feedback/Module接线通过源码审阅与SDK编译核验；联合JVM套件实际执行VoiceReply/Observer/OwnedMediaFile/AmrNb，不是全UI或完整Android端到端测试。旧RC9/RC10统一runner仅为历史，不能用它们核当前RC11。

## 编译与环境

JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20；compileSdk37/target35/min26；API102为compileOnly。Android ARM64环境需要可执行aapt2和SDK。常规配置完善环境：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

离线必须已缓存依赖；本会话实际使用本地build-env包装脚本配置SDK、缓存与ARM64 aapt2，其环境不随源码提供。不能保证未知新环境开箱即编译。存在已记录的编译警告，不是零警告。构建不启动真实微信。

## 安装和签名

已交付RC11与旧候选原证书一致，可同签名覆盖后完全结束微信再打开，不卸载、不清数据、不重导主题。源码不含debug.keystore等私钥，自行编译签名可能不同，不能保证覆盖安装。保留的开关请升级后检查。

新观察只对独立语音回复mode4接线，图片保留RC10；其它未证结果仍UNKNOWN停序列。捕获失败时不重复start/finish/send；partial仅等同task终态，不重发。状态为本地流水成功，不是送达回执。完整范围见[RC11功能与限制](<FEATURES_0612_RC11.md>)。
