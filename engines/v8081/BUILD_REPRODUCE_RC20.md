# RC20复现

0.6.12-rc20/code50；JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20、SDK37/min26/target35。依赖缓存、SDK与签名私钥不在源码包中。

```sh
python3 tests/verify-payment-final-rc20.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新的报告路径>
./gradlew --offline --rerun-tasks :app:assembleDebug
```

142项生产输入SHA256冻结，25套离线回归。材质测试用RuntimeShader替身检查输入绑定与释放，不执行AGSL；SDK构建也不证明手机GPU输出。源码包含历史版本报告/说明，当前行为以[RC20说明](<FEATURES_0612_RC20.md>)为准。自行换环境构建的debug证书不保证和已发布APK相同。
