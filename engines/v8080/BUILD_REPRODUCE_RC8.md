# 0.6.11-rc8 构建与验证

在RC7同一JDK21／Gradle9.7.1／AGP9.4.1／Kotlin2.4.20／SDK37环境构建。RC8压缩音频解码桥只在Android API28+启用，模块minSdk保持26。

纯逻辑入口仍使用真实org.json:json:20250517和缓存Kotlin依赖，不联网下载；新增`tests/verify-payment-audio-decode.py --cache <cache>`，80项是生成Java Android MediaExtractor/MediaCodec替身，不是真实编码器或播放。[完整入口](<tests/verify-payment-final.py>)已加入该套件，执行前后核对[RC8生产输入](<RC8_PRODUCTION_INPUTS.json>)中的132份摘要，12套依次运行，失败立即停止。归档包含固定MIT测试参考，不需要手工叠加旧补充包；RC7历史摘要不能代替本版输入。

在干净解压后的工程根执行：

```sh
python3 tests/verify-payment-final.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <尚不存在的结果.json>
```

结果目标已存在会拒绝覆盖。实际APK构建为`./gradlew :app:assembleDebug`，需要自己的SDK／构建依赖。交付件沿用原证书，自建使用自己的密钥，不保证直接覆盖或位级复现。源码不含SDK缓存、参考APK、SO、local.properties、私钥或微信账号资料。

解码桥实际风险已在代码中收窄：API28 sampleSize门禁、单轨/DRM拒绝、完整sample读、Extractor flags隔离、实际PCM16格式/采样率/声道检查、PTS与帧时长上限、每个buffer释放和资源清理。软件30秒循环检查不保证强制打断厂商同步native调用。设备系统解码器和音质仍需真机验证。

本候选仍不是完整Hchat复刻：礼物最终领取、假红包兼容、SILK和任意媒体格式、可靠结果回调及设备验收均未完成。