# 0.6.11-rc2 源码与构建对应

## 环境

JDK21、Gradle Wrapper9.7.1、AGP9.4.1、Kotlin2.4.20、Android SDK37／构建工具37.0.0。设置自己的ANDROID_HOME／ANDROID_SDK_ROOT或local.properties，在工程根执行`./gradlew :app:assembleDebug`。归档不含本机SDK、Gradle缓存、参考APK、用户截图／账号资料或签名私钥。

libxposed API102由框架提供且compileOnly，微信scope／严格80/3220/ARM64门禁保持。没有额外传统Xposed运行时、原参考SO或模块App连接组件。

## 源码与签名

交付APK沿用旧版黑耳钉签名，可同签名覆盖升级；源码里的构建配置是普通debug构建，其他机器使用自己的debug密钥，不能因此直接覆盖交付件。私钥不提供，也不声称不同编译环境能位级重现已签名文件。

本次126份生产／构建输入在全量离线构建前后hash一致，归档按这些输入逐一校验。源树与安装包对应，但离线测试不等于手机效果。编译警告、签名、版本／大小／hash及测试范围见[构建记录](<BUILD_REPORT.md>)。

## 测试

[纯逻辑测试脚本](<tests/verify-payment-settings.py>)用`--cache`指向已有Kotlin编译器缓存，并用`--json-jar`提供真实`org.json:json:20250517`运行库；不能用Android SDK stub冒充JSON测试。它实际编译生产模型、Journal、媒体路径、AMR帧解析、XML策略、回包分类、账户查询和JSON快照，使用合成JSON／临时文件和Android API替身，没有请求微信网络或运行宿主代码。

[设置仓库回归](<tests/verify-local-settings.py>)同样需要真实org.json依赖及Kotlin缓存。源码／元数据检查脚本只核代码约束与结构，不会验证ART Hook、系统文件选择器投递或实际资金。

仍未完整复刻的功能和格式范围见[RC2功能说明](<FEATURES_0611_RC2.md>)。Hchat MIT版权许可见[声明](<NOTICE.md>)和[全文](<LICENSE-HCHAT-MIT>)，源码及APK内均保留。
