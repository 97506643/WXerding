# RC9整合源码交付说明

本包为0.6.11-rc9／versionCode38完整工程、全部后补测试、统一离线入口及原版权许可；不需手工叠加RC7/RC8补充包。

## 本次生产差异

相比RC8只有解码桥增加跨输入／输出时间跨度下界，另更新构建与界面版本号。原压缩格式范围、AMR/WAV准备、消息发送、主题／聊天／网页菜单代码保持。此前发布文件不覆盖；输入摘要见[RC9生产清单](<RC9_PRODUCTION_INPUTS.json>)。

合成测试先在RC8代码上发现red失败：输入sample跨度60秒而只生成20ms PCM仍会接受。补finalguard后83场景／824断言通过；不再允许输入跨度超过PCM时长加100ms。它是严格的保守拒绝，不补静音／不裁剪，也不能证明最后sample或100ms以内完整性，非通用codec标准。

## 离线复现

[统一入口](<tests/verify-payment-final.py>)前后核132生产输入并依次运行12套检查，需要Python3、JDK21、已缓存Kotlin2.4.20及真实org.json:json:20250517：

```sh
python3 tests/verify-payment-final.py \
  --cache <modules-2/files-2.1目录> \
  --json-jar <json-20250517.jar> \
  --report <尚不存在的结果.json>
```

结果文件已存在会拒绝覆盖。此入口不调用Gradle、不安装APK、不执行真实Android／微信／JNI、账号／消息／资金；音频由JVM替身生成PCM，不是真实codec／音质或设备运行。APK构建使用自己的SDK／工具，见[复现说明](<BUILD_REPRODUCE_RC9.md>)；用自己的密钥编译不保证覆盖交付件或位级复现签名APK。

## 源包与运行时边界

源码只包含工程、测试、许可和文本摘要，不含签名私钥、参考APK／SO、SDK缓存、local.properties、账号／聊天／原媒体。固定MIT参考工具只放在[测试参考目录](<tests/reference/RedPacketFakePacketCompat.java>)，不编入模块或启用假红包。

礼物最终领取、假红包兼容两项、SILK／任意卡片／云端VFS收藏／可靠媒体回调以及ART／LSPosed／息屏验收仍未完成。五入口不等于五项都已验证业务成功；详见[RC9功能与限制](<FEATURES_0611_RC9.md>)。本包仍是候选修正版，不是用户要求的完整原样复刻完成版。
