# 0.6.11-rc4 源码构建与测试

## 环境与源码对应

JDK21、Gradle Wrapper9.7.1、AGP9.4.1、Kotlin2.4.20、Android SDK37／build-tools37.0.0。用自己的ANDROID_HOME／ANDROID_SDK_ROOT或local.properties指定SDK，根目录执行`./gradlew :app:assembleDebug`。本机ARM64环境额外使用已准备的aapt2覆盖项，但不把该工具或SDK缓存打包进源码。

源码归档不含参考微信／Hchat APK、SO、用户截图／账号／媒体、本机local.properties或签名私钥。交付件沿用原黑耳钉开发证书可覆盖旧包；其他机器自行构建使用自己的debug证书，不能直接保证覆盖已交付件或位级重现已签名APK。

## 本轮新增测试

- [支付模型、格式与策略测试](<tests/verify-payment-settings.py>)：`--cache`指向Kotlin编译器的已缓存依赖，`--json-jar`提供真实`org.json:json:20250517`运行库，不能用Android SDK stub代替JSON运行时。
- [AMR编码桥状态机](<tests/verify-payment-amr-encoder.py>)：同样用`--cache`，编译真实PaymentAmrEncoder与PaymentAmrNb，但Android MediaCodec／时钟／Looper等为最小JVM替身；合成AMR输出只核控制流／释放／异常，不是真codec、音质或设备运行。
- [设置仓库回归](<tests/verify-local-settings.py>)：真实模型／仓库逻辑，Android存储替身，不是磁盘崩溃事务／真实账号测试。

完整版本／签名／生产输入hash与构建结果见[构建报告](<BUILD_REPORT.md>)。本轮语音扩展、厂商编码器依赖及仍未完成项见[RC4说明](<FEATURES_0611_RC4.md>)。编译和合成测试不代表ART／LSPosed或息屏秒抢验收。

## 第三方范围

Hchat代码适配的MIT版权全文随源码与APK保留；原生Silk组合库未引入，详见[Codec核查说明](<CODEC_IMPORT_NOTES.md>)与[第三方声明](<NOTICE.md>)。
