# 0.6.11-rc5 构建与源码对应

JDK21、Gradle Wrapper9.7.1、AGP9.4.1、Kotlin2.4.20、SDK37／build-tools37.0.0。设置自己的ANDROID_HOME／local.properties，在工程根执行`./gradlew :app:assembleDebug`。本机ARM64环境的aapt2覆盖工具、SDK、Gradle缓存与本机local.properties不随归档提供。

本次130份生产／构建输入在全量离线构建前后hash一致，归档逐一核对这些输入与签名APK相符。交付件沿用原证书；自建使用自己的debug签名，不保证可覆盖已交付件或位级复现APK。源码不含私钥、Hchat／微信参考APK、SO、个人账号／聊天／媒体资料。

[模型与策略测试](<tests/verify-payment-settings.py>)、[设置仓库测试](<tests/verify-local-settings.py>)使用`--cache`指向已有Kotlin2.4.20编译器缓存，`--json-jar`指向真实org.json:json:20250517运行库，不可用SDK stub假代。新增[账户选择合成测试](<tests/payment-account-choices.test.kt>)由前一套件编译执行，实际纯逻辑覆盖匹配预设／键、旧值保留、内存TTL、换号清除、数据复制及当次响应拒绝不可用账户，没有Android或真实账户API调用。

[编码桥测试](<tests/verify-payment-amr-encoder.py>)同样需要编译缓存；Android API为替身，只合成AMR帧核状态机和释放，不是真实编码器／音质或设备验收。相关构建数字与签名见[构建记录](<BUILD_REPORT.md>)。

范围仍为候选，完整复刻未完成，详见[RC5说明](<FEATURES_0611_RC5.md>)。Hchat MIT许可随源码和APK保留，第三方codec组合库未引入，见[第三方声明](<NOTICE.md>)、[Codec范围](<CODEC_IMPORT_NOTES.md>)。没有安装或运行参考APK、模块、JNI、真实微信／交易。
