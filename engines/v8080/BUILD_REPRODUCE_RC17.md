# RC17复现与构建

版本0.6.12-rc17/code46，包`com.luckycry.blackearstud`，modern libxposed API102，固定目标微信8.0.80/3220/ARM64。

## 离线回归

JDK21/Python3、Kotlin2.4.20 Gradle缓存和org.json 20250517：

```sh
python3 tests/verify-local-settings.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar>
python3 tests/verify-liquid-bottom-bar.py
python3 tests/verify-project.py
```

全套RC17 runner `tests/verify-payment-final-rc17.py`对135项生产输入冻结之后运行继承的19套回归，加1套底栏玻璃源码契约检查，共20套。HostSettingsStore替身持久化检查也包含于runner内。源码/合成Android测试不是微信配置、渲染模糊或设备行为证明。

## Android构建

已有SDK/依赖缓存和ARM64 aapt2配置的环境：

```sh
./gradlew --offline --rerun-tasks :app:assembleDebug
```

JDK21/Gradle9.7.1/AGP9.4.1/Kotlin2.4.20、compileSDK37/min26/target35。依赖缓存、当地SDK与签名配置不会因源码包自动移植。保持原签名文件配置可以覆盖安装；自行生成debug签名不保证一致。

## 安装使用

原签名覆盖安装，完全结束微信再重开。进微信内黑耳钉→美化→开启“底栏液态玻璃”。关闭后可退回原底色。主题包无需导入。应用名指视觉近似，不是真动态背景模糊。未在用户手机渲染验收，不保证全部字体/ROM/手势下外观完全相同；无需执行红包或资金业务验证。
