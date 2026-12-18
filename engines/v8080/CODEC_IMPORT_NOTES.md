# 语音转换来源与本版本实现范围

## 当前实现

RC4语音导入只使用本工程的PCM-WAVE数据解析／重采样及Android公开MediaCodec AMR-NB编码接口。没有分发或加载Hchat的libsilk_codec.so，没有将YunJavaPro的JNI／Silk／LAME C源码复制进本工程，也没有把文件名改成.silk来冒充编码。

PCM16 WAV导入条件：标准RIFF/WAVE、8–48kHz、1／2声道、最长60秒；输出8kHz单声道，语音质量的区域平均降采样，补足20ms帧后交设备系统编码器。验证真实输出storage帧数／时长，不符就拒绝。系统编码器可能不存在或厂商输出不同，本版未在设备运行codec，不保证每台手机转换成功或音质。

## 对原参考库的准确核查

Hchat开发文档指向[Silk-Codec-Android](https://github.com/YunJavaPro/Silk-Codec-Android)的[固定v1.0.6提交](https://github.com/YunJavaPro/Silk-Codec-Android/tree/c09fc1f534c7435c7b4c11a84a4632c6d177e1b9)。该树确有JNI、Silk和LAME源文件、ndk-build配置，不能说它只有不可重建的SO。

其[根许可证](https://github.com/YunJavaPro/Silk-Codec-Android/blob/c09fc1f534c7435c7b4c11a84a4632c6d177e1b9/LICENSE)为Apache-2.0，但内含的[Silk SDK头](https://github.com/YunJavaPro/Silk-Codec-Android/blob/c09fc1f534c7435c7b4c11a84a4632c6d177e1b9/silk-codec/src/main/jni/silk/interface/SKP_Silk_SDK_API.h)保留Skype独立条款和不授予专利权声明，[LAME源头](https://github.com/YunJavaPro/Silk-Codec-Android/blob/c09fc1f534c7435c7b4c11a84a4632c6d177e1b9/silk-codec/src/main/jni/lame/lame.c)带GNU Library GPL v2-or-later条款。组合二进制涉及的来源／版权及分发义务需单独核验，不能只附Hchat MIT或根Apache就声称全部组件均已覆盖。这不是法律意见，也不代表未来不能采用合规的独立Silk集成。

固定JNI的SILK时长函数按长度包数×20ms计算；同一SDK接口又允许一个包多帧。因此这个算法不足以证明外部任意SILK文件精确时长。特定一包一帧的编码器自产文件另论。本工程不采用该粗估来绕过60秒限制。

## 本轮测试的含义

- 109项真实PCM-WAVE代码测试：生成字节，核RIFF边界、声道混音、时间比例、重采样、60秒与取消限制，不是实际音频播放或音质测试。
- 160项真实编码桥状态机测试：Android API均为JVM替身，输出为合成FT7 storage帧，只验证输入输出边界、EOS、取消与资源清理；不算实际编码器验证。
- Android SDK编译和APK签名／结构检查，不代替ART／LSPosed实机行为。

原五项功能的剩余差异仍见[RC4说明](<FEATURES_0611_RC4.md>)。没有实际操作微信、媒体、账号或资金。
