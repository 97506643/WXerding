# 0.6.11-rc6 源码构建与验证

## 环境

JDK21、Gradle Wrapper9.7.1、AGP9.4.1、Kotlin2.4.20、SDK37／build-tools37.0.0。设置自己的ANDROID_HOME或local.properties，在根目录执行`./gradlew :app:assembleDebug`。本机ARM64环境需要适配的aapt2，工具／SDK／Gradle缓存不随源码归档提供。

本次131份生产／构建输入在完整离线`--rerun-tasks`构建前后摘要相同，归档逐一核对与成品输入一致。交付APK沿用原证书，可同签名覆盖；其他机器自建使用自己的密钥，不保证可覆盖已交付件或位级重现已签名APK。归档不含私钥、本机local.properties、Hchat／微信参考APK、SO、用户账号／媒体或缓存。

## 新增缓存逻辑测试

[模型／格式测试入口](<tests/verify-payment-settings.py>)用`--cache`指向Kotlin2.4.20已缓存依赖，`--json-jar`提供真实org.json:json:20250517。它实际编译执行本工程纯逻辑，不用Android SDK stub冒充JSON运行库。

新增[收藏缓存文件fixture](<tests/payment-favorite-cache.test.kt>)通过生成临时目录／字节／链接／稀疏配额文件核126项真实路径、摘要、复制、取消和原材料不变。fixture不是微信文件，未执行Android VFS、根getter或真实收藏；视频阳性仅是弱头部预筛，不是实际有效容器／媒体解析。最终视频提交必须经已有Android发送器校验真实轨道／容器／时间；本轮未实际执行该平台API。

[AMR编码桥测试](<tests/verify-payment-amr-encoder.py>)是Android API替身状态机测试，不是真codec；[设置仓库回归](<tests/verify-local-settings.py>)同样用替身，不是实际Android磁盘崩溃或账户事务验收。所有数字、签名及构建边界见[构建记录](<BUILD_REPORT.md>)。

## 精确80契约与限制

收藏data字段：lm.o3.field_favProto:gd5.is0，is0.f:LinkedList，nr0.I:int/T,K,M:String/R:long；按实际declared字段和反序列化代码确认。仅支持type3/4且单项。be2.a3.D选择当前root，不替换为固定手机路径、不扫描两根；普通File不可访问时拒绝。D可涉及宿主映射初始化，不称纯getter。路径探测不调s/y建桶，名字严格封闭，primary或MD5(M+T)备选都需实长／全文MD5；缺失不下载。副本送入现AMR／H264桥，是受限普通媒体发送，不等于完整原生收藏转发。

Hchat MIT声明继续随源码与APK保留，未加入第三方codec二进制。礼物最终领取、fake兼容、通用格式与可靠媒体回调仍有实质缺口，见[RC6说明](<FEATURES_0611_RC6.md>)。完整构建／签名／合成测试不等于ART／LSPosed设备、后台秒抢或真实业务成功。
