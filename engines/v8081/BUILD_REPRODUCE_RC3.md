# 0.6.11-rc3 源码构建与验证

JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20、Android SDK37／build-tools37.0.0。设置自己的ANDROID_HOME或local.properties，根目录`./gradlew :app:assembleDebug`。源码归档不包含SDK／缓存、微信／Hchat安装包、账号／用户媒体、私钥或本机local.properties。

本次完整离线`--rerun-tasks`构建127份生产输入hash前后相同；同一开发证书签名，可覆盖此前交付件。其它机器自行构建使用自己的密钥，不能保证覆盖交付件或位级复现已签名APK。签名私钥不提供。

纯逻辑测试使用真实`org.json:json:20250517`运行库、缓存Kotlin编译器以及Android API替身。执行[支付模型与策略套件](<tests/verify-payment-settings.py>)和[设置仓库套件](<tests/verify-local-settings.py>)时，以`--cache`指定已有依赖目录，以`--json-jar`指定实际org.json.jar。新增保存token测试核功能范围、键是否存在、数值类型、顺序独立和配置变更；仓库测试核CAS冲突、写失败与上下文变化不写盘。测试不连接微信、不创建真实交易、不模拟声称Android磁盘事务原子。

原版权许可随源码和APK保留，见[第三方说明](<NOTICE.md>)。本版本是设置语义和旧草稿保护修订，仍有实质功能缺口，见[RC3说明](<FEATURES_0611_RC3.md>)。完整构建与离线验证不能代替ART／LSPosed设备行为验收，不能承诺息屏速度或账号安全。
