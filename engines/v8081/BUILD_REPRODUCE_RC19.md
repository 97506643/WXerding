# RC19构建/离线回归

0.6.12-rc19/code49，微信8.0.80/3220/ARM64，modern libxposed API102。JDK21、Gradle9.7.1、AGP9.4.1、Kotlin2.4.20、SDK37/min26/target35。

```sh
python3 tests/verify-payment-final-rc19.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <新JSON路径>
./gradlew --offline --rerun-tasks :app:assembleDebug
```

runner冻结139个生产输入，22套离线回归。几何/实际Drawable编译测试用Animator/Canvas/材质替身，不启动Android驱动/微信，不证明真实AGSL输出。API33 RuntimeShader隔离在独立类，旧系统不加载；硬件Canvas或shader不可用则保留普通移动高光。SDK和依赖缓存/私钥不含在源包，未知环境未必能离线构建或使用同一签名。

美化→底栏液态玻璃，已有开关状态沿用，新安装默认关。覆盖安装后结束微信再打开，无需清数据。分别点击四个tab看移动、拉伸、连点转向和关闭恢复。与第一段的真实背景折射仍不等价，未真机渲染验收。无需测试消息/交易。
