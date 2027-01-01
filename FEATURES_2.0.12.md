**[下载安装包 APK](https://github.com/97506643/WXerding/releases/download/v2.0.12/BlackEarStud-2.0.12.apk)** · [完整源码 ZIP](https://github.com/97506643/WXerding/releases/download/v2.0.12/BlackEarStud-2.0.12-source.zip) · [SHA-256 校验文件](https://github.com/97506643/WXerding/releases/download/v2.0.12/SHA256SUMS.txt)

### 进群邀请者：点群昵称直接查看资料

在 **黑耳钉 → 功能 → 群聊 → 邀请详情** 开启后，从群聊进入成员资料页，右侧直接显示邀请者在本群的昵称。点击昵称即可查看对方资料，不再先弹窗。

- 如果对方没设群昵称，依次显示微信昵称、备注；只有有效 ID 时显示「查看资料」。
- 未记录邀请关系或自行进群时不跳转。正在隐藏的密友不展示昵称。本机邀请通知历史仍单独保留。

### 朋友圈视频：轻点显示进度条，返回才退出

在 **黑耳钉 → 功能 → 朋友圈 → 朋友圈单击不关闭视频** 开启后，轻点全屏视频画面或黑边会显示原生时间和进度条，再次点按不会暂停或关闭。下拉画面也不退出，请使用系统返回键或返回手势。聊天视频和视频号不受这个开关影响。

### 安装与升级

- 支持微信 8.0.80（3220）、8.0.81（3240）ARM64，modern libxposed API 102。模块版本 `2.0.12`，版本码 `85`，包名 `com.luckycry.blackearstud`。
- 沿用上一正式版的 Android Debug 签名证书。同签名的 v2.0.11、R1 和 R2 测试版可直接覆盖安装。确认模块已启用并作用于微信，再强制停止一次微信并重新打开。两个功能均沿用原有开关。
- 升级前请备份重要数据，密友名单不随普通设置备份导出。校验文件对应上方的 APK 和完整源码 ZIP，非 GitHub 自动生成的 Source code 压缩包。

[构建和验证说明](https://github.com/97506643/WXerding/blob/v2.0.12/SOURCE_PACKAGE.md) · [历史版本下载](https://github.com/97506643/WXerding/releases)
