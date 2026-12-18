# RC9构建与离线复现

RC9沿用JDK21／Gradle9.7.1／AGP9.4.1／Kotlin2.4.20／SDK37构建环境。设置自己的ANDROID_HOME或local.properties，在根目录执行`./gradlew :app:assembleDebug`。交付件沿用原证书；自建使用自己密钥，不保证可覆盖交付件或位级复现。私钥、SDK／工具／缓存不随源码提供。

统一[离线入口](<tests/verify-payment-final.py>)读取[132份生产摘要](<RC9_PRODUCTION_INPUTS.json>)，前后检查输入，依次运行12套生成数据／Android替身／源码校验，不调用Gradle或真实微信：

```sh
python3 tests/verify-payment-final.py \
  --cache <modules-2/files-2.1缓存> \
  --json-jar <真实json-20250517.jar> \
  --report <不存在的结果.json>
```

新增回归是[解码状态机测试](<tests/verify-payment-audio-decode.py>)内的输入时间跨度／PCM长度一致性测试。最先在RC8代码上得到预期red失败，再增加finalguard后83场景／824断言通过。测试数据由替身生成，未加载Android codec或运行真实音频，不保证音质或解码完整性；只检查明显时间轴缩短时拒绝，不补静音／不裁剪。

源码包整合礼物、收藏、XML、AMR桥和固定MIT参考工具等全部测试，无需叠加旧补充包。原参考工具只在tests/reference供数据测试，不编入Android模块。源包不含APK、SO、local.properties、私钥、用户资料和SDK缓存。

礼物最终领取、假红包兼容及全部格式／可靠回调／设备验收仍未完成，候选版不是全部原样复刻。当前范围以[RC9说明](<FEATURES_0611_RC9.md>)为准，历史RC8文档仅作变更记录。
