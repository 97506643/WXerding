# RC8整合源码说明

本归档是0.6.11-rc8／versionCode37完整工程、全部后补测试及统一离线入口，不需要手工叠加旧版本补充包。

## 生产对应

[132份输入摘要](<RC8_PRODUCTION_INPUTS.json>)对应全量构建后的签名RC8。安装包SHA256为`3ddbdaeea5c84c16eff6cb05111bff45b73dce501604af65789b4c5a759bbdc3`，2,510,234字节；原开发证书未变。源码不含签名私钥，其他机器用自己密钥构建不能保证覆盖已交付件或位级复现。SDK／aapt2／Gradle依赖缓存需自行准备。

## 验证

[统一测试入口](<tests/verify-payment-final.py>)顺序运行12套离线校验，前后核生产摘要，失败立即停止；需Python3、JDK21、已缓存Kotlin2.4.20依赖、真实org.json:json:20250517。它不调用Gradle、不安装／运行APK或JNI，不访问真实微信／账号／业务。

```sh
python3 tests/verify-payment-final.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <尚不存在的结果.json>
```

新增解码桥80个场景／797断言，PCM准备147项；Android MediaCodec／Extractor等是JVM替身，生成PCM而非真实解码。不能描述为MP3／AAC音质、系统codec、真实发送、息屏或资金验收。完整构建记录见[构建报告](<BUILD_REPORT.md>)，构建环境见[复现说明](<BUILD_REPRODUCE_RC8.md>)。

## 功能范围

RC8实质新增API28+受限常见音频导入：单一无保护音轨、实际PCM16、8–48kHz单／双声道、最长60秒，最终转为AMR-NB私有副本。系统不可解码／无AMR编码器／格式与时间不符时停止；API26/27保原AMR/WAV，仍不支持SILK。

五项入口都保留，但**礼物最终领取、假红包两项兼容、全部媒体／卡片／VFS收藏与可靠回调仍未完成**。当前仅候选版，未实机／未进行真实业务操作，不承诺秒抢或无风险，详见[功能与限制](<FEATURES_0611_RC8.md>)。

## 隐私与参考

归档不含参考APK、SO、local.properties、SDK／构建缓存、私钥、账号／聊天／原媒体资料。固定MIT参考工具只位于[测试参考目录](<tests/reference/RedPacketFakePacketCompat.java>)供合成字符串测试，不编入模块或启用假红包功能，许可见[全文](<tests/reference/LICENSE-HCHAT-MIT>)。原Hchat版权声明随源码和APK保留。旧RC1–RC7产物不覆盖，原主题／聊天／网页菜单运行时代码不因本次导入扩展改写。
