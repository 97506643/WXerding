# 0.6.11-rc7 构建与验证

JDK21、Gradle Wrapper9.7.1、AGP9.4.1、Kotlin2.4.20、SDK37／build-tools37.0.0。设置自己的ANDROID_HOME或local.properties，在根目录执行`./gradlew :app:assembleDebug`。本机ARM64的aapt2覆盖工具、SDK／Gradle缓存、本机local.properties不随源码提供。

131份生产／构建输入在全量离线`--rerun-tasks`前后hash一致，归档逐项核对成品对应输入。交付APK沿用原证书；其他机器自建使用自己签名，不保证覆盖交付件或位级重现APK。归档不含签名私钥、参考APK／SO、用户账户／聊天／媒体。

## 测试入口

- [模型和格式策略](<tests/verify-payment-settings.py>)：`--cache`提供Kotlin2.4.20依赖缓存，`--json-jar`提供真实org.json:json:20250517，不用SDK stub冒充JSON运行库。本轮XML策略126项使用实际策略与合成文本，不联网。
- [XML桥流程](<tests/verify-payment-xml-runtime.py>)：仅需`--cache`；实际编译XmlReply80和Policy，Android／微信model解析clone／native入口皆为临时JVM替身。151项核四URL、类型、账号、生命周期、参数与单次UNKNOWN，不执行真实音乐／网络／宿主业务。
- [收藏桥流程](<tests/verify-payment-favorite-runtime.py>)：`--cache`；真实收藏桥／文件逻辑againstAndroid／宿主／voicevideo替身，178项只核路由、鲜查和取消，不是真VFS或有效视频／音频测试。
- [AMR编码桥](<tests/verify-payment-amr-encoder.py>)及[设置仓库](<tests/verify-local-settings.py>)同样使用API替身；前者合成AMR输出核状态机，不是设备编码器／音质测试，后者不是Android磁盘崩溃或账号原子事务测试。

## XML类型范围

仅type5网页和type3标准外链音乐。音乐本项目要求页面url和dataurl非空、可选lowurl／lowdataurl，均HTTP(S)语法约束；不是所有音乐App或服务端必填规范。明确拒绝附件、本地路径与未知扩展，解析后clone核type／appId／四URL及空附件，null缩略图／空附件路径进入原生N一次。微信可转现代音乐任务，不能假称不联网、不写缓存或一定可播放；无类型49兜底或重试。

具体构建与摘要见[构建记录](<BUILD_REPORT.md>)；功能和剩余差异见[RC7说明](<FEATURES_0611_RC7.md>)。Hchat MIT声明随源码／APK保留，第三方codec二进制未引入。礼物最终领取、假红包兼容与全部格式仍未达成，完整构建／签名不等于设备或业务验收。
