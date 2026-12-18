# RC18复现与构建

版本`0.6.12-rc18`/code48，包`com.luckycry.blackearstud`，modern libxposed API102，固定目标微信8.0.80/3220/ARM64。

## 离线回归

环境需JDK21/Python3、缓存中的Kotlin2.4.20依赖和org.json 20250517：

```sh
python3 tests/verify-payment-final-rc18.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新JSON路径>
```

`RC18_PRODUCTION_INPUTS.json`含135个app/src/build生产输入的SHA256，测试前后必须完全一致；runner执行20套离线替身/源码测试，包括`verify-liquid-bottom-bar.py`。这些测试不运行微信，不证明真实View绘制、账号状态或模糊效果。

## Android构建

在已配置Android SDK37、aapt2、Kotlin/Gradle离线缓存的环境：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

需JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20、minSdk26/target35。缓存、本地SDK和签名不包含在源码包。沿用提供构建环境里签名可覆盖旧debug版；在其他环境自行debug签名不保证同证书。

安装同签名覆盖后完全退出微信再打开；到“美化→底栏液态玻璃”开启。分别停留在四个主tab看选中亮面是否太强/太弱；关闭恢复常规玻璃轨道。两段录屏中的液滴/模糊是动态视频画面，Drawable凸面近似不能保证复现每帧。未真机渲染验收，无需进行真实消息或金融操作。
