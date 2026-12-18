# RC10源码与构建复现

版本：`0.6.12-rc10`／versionCode39，包名`com.luckycry.blackearstud`，只适配官方微信8.0.80/3220/ARM64，modern libxposed API102。

## 离线回归

在完整源码根目录，准备JDK21、Python3、缓存Kotlin2.4.20编译依赖，以及真实`org.json:json:20250517`运行时jar后：

```sh
python3 tests/verify-payment-final-rc10.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的结果JSON路径>
```

该入口先核[133份生产输入冻结清单](<RC10_PRODUCTION_INPUTS.json>)，运行13套离线检查，最后再核生产输入未变。它不会下载依赖、执行Gradle/APK/JNI/真实微信或账号业务。现图片观察器是29个合成Hook/Android/Host场景，不是真机。

包内还保留历史测试入口；RC9统一runner要求旧RC9输入，不能用它来验证当前RC10。当前统一入口是上面的RC10runner。可选音频链四阶段测试仍可独立运行，已包含源码，不用叠加先前补充包。

## 编译

工具链：JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20、compileSdk37/target35/min26；API102为compileOnly，宿主ABI替身只用于编译独立设置入口，不打入宿主API定义。Gradle wrapper和MIT版权说明已收录。

Android ARM64环境需要可运行的aapt2与SDK；本会话使用已配置的本地构建环境包装脚本，将SDK、Gradle缓存和ARM64aapt2路径正确传入。该环境不属于项目私有源码，不能保证任意新环境无依赖即可构建。不要在缺插件仓库/缓存的环境把直接Gradle离线失败误记为源码不能编译。

常规配置完善的SDK环境可使用：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

离线须已缓存依赖。构建有已记录的弃用/类型等警告，不称零警告。编译与离线测试通过不代替ART/LSPosed或微信业务验收。

## 签名与安装

源码不包含签名私钥/keystore、local.properties、构建缓存、APK/SO/真实用户数据。自行生成debug签名可能与已交付证书不同，不能保证覆盖安装。已交付RC10与RC9签名相同，可覆盖升级，完全结束微信后重新打开；不必卸载、清数据或重导主题。

原有设置会保留，升级后请检查开关。图片观察只对已有图片回复步骤生效，无额外“保证送达”开关。其它范围与未完成项目见[功能与限制](<FEATURES_0612_RC10.md>)。
