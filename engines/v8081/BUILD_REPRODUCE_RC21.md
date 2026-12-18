# RC21构建与回归

版本0.6.12-rc21/code51；固定微信8.0.80/3220/ARM64、modern libxposed API102。环境JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20、compileSDK37/min26/target35。

```sh
python3 tests/verify-payment-final-rc21.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的JSON路径>
./gradlew --offline --rerun-tasks :app:assembleDebug
```

144项生产输入冻结；28套离线回归保留RC20原25套并新增快捷栏源码边界、实际Runtime生命周期及实际原生菜单分发器测试。Android/微信/API102对象为替身，不证明真实窗口、ART hook、IME动画、权限或业务成功。自动测试没有进入真实微信发送或通话。

SDK、缓存、签名私钥不包含在源码包。自行构建debug证书可能不同，不能保证覆盖已发布APK。[RC21功能与限制](<FEATURES_0612_RC21.md>)说明两阶段点击和群聊通话限制。历史文档仅代表对应版本。
