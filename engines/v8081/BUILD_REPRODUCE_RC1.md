# 0.6.11-rc1 源码构建说明

这是黑耳钉候选测试版源码，不含微信／Hchat APK、SO、个人截图、账号资料、私钥、SDK或Gradle缓存。

## 标准Android构建环境

- JDK21；Gradle Wrapper9.7.1；AGP9.4.1；Kotlin2.4.20。
- Android SDK平台37及构建工具37.0.0，网络可获取项目声明的依赖。
- 通过环境变量ANDROID_HOME/ANDROID_SDK_ROOT或本机自己的local.properties指定SDK位置，归档不携带开发机路径。
- 在源码根目录执行`./gradlew :app:assembleDebug`。受限ARM64环境可像本次一样提供可运行aapt2覆盖项，但归档没有附SDK可执行文件。

产物是普通debug候选APK。libxposed API102是compileOnly，框架提供；没有传统XposedBridge依赖，也不把微信宿主stub作为运行时类打包。

## 签名与可复现边界

交付APK沿用此前黑耳钉同一开发签名，可覆盖旧版本；**签名私钥不会放进源码包**。另一台机器自行构建会使用自己的debug证书，因此不能直接覆盖交付件。本归档保证源代码和已核构建输入相符，不声称另一环境能位级复现同一个已签名APK。

完整构建使用离线缓存与`--rerun-tasks`，124份生产／构建输入hash已核前后一致；编译警告、离线测试范围和未完成项见[构建报告](<BUILD_REPORT.md>)及[候选版说明](<FEATURES_0611_RC1.md>)。

## 测试

纯模型测试需要真实org.json运行库（本次Maven坐标org.json:json:20250517），而不是Android SDK的stub实现；测试脚本用`--cache`定位已下载Kotlin编译器，用`--json-jar`传入真实依赖。Android替身、合成文件与帧不会验证微信交易、网络、媒体codec或屏幕渲染。

不要把任何自动测试工具连到真实账号来领取／转账／发媒体；本次开发没有这些操作。实际设备效果未验收，功能默认关闭且候选版不保证息屏速度或平台账号安全。

## 第三方

Hchat MIT源引用与适配保留版权及许可，见[声明](<NOTICE.md>)和[许可全文](<LICENSE-HCHAT-MIT>)；未将其它WeKit分支源码拷入项目。对微信的结构判断来自固定官方8.0.80样本的静态检查，不分发该样本。
