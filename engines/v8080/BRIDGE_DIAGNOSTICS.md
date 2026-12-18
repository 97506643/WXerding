# 黑耳钉 0.2.3 配置桥恢复版

## 为什么需要这个版本

0.2.0 已由用户确认微信设置入口可以打开，但出现「无法连接配置桥，请确认模块已安装」提示。旧客户端把所有调用异常丢弃为 null，不能区分找不到Provider、权限拒绝、目标进程退出或框架服务尚未连接。

**当前截图错误码为BRIDGE_AUTHORITY_OR_ARGUMENT，单凭该码不能确定底层原因。0.2.3进一步把标准Unknown authority异常单独分类，并增加用户手动触发的限定URI授权握手以尝试恢复Provider可见性；仍不保证修复其它权限、用户空间、LSPosed隐藏或ROM启动拒绝问题。**

## 使用方式

1. 直接覆盖安装0.2.3，保留模块和原API102远程配置，不要卸载或清数据。
2. 手动彻底关闭微信，再打开。
3. 进入微信 → 我 → 设置 → 黑耳钉；记录首次错误码。
4. 若出现“连接配置服务”按钮，在当前微信前台面板中只点一次。请求只授予微信读取固定`/connect` URI的权限，紧接着重新执行getSnapshot。
5. 若系统拒绝弹出/关联启动helper，使用页面`BOOTSTRAP_LAUNCH_FAILED`或`BOOTSTRAP_GRANT_FAILED`码，不要通过其它通道重放。
6. 若仍未连接，把刷新后的完整页面错误码截图发回。不需要先导出聊天或系统日志。

## 诊断码

- `BRIDGE_EMPTY_REPLY`：调用未取得有效返回；还需模块日志确认具体失败层。
- `BRIDGE_ACCESS_DENIED`：客户端收到SecurityException；可能发生在系统或Provider准入层，不能仅据此判定是LSPosed隐藏模块。
- `BRIDGE_AUTHORITY_OR_ARGUMENT`：调用收到IllegalArgumentException；可能涉及目标authority或参数，需异常堆栈区分。
- `BRIDGE_PROCESS_DIED`：调用目标Binder进程已死亡。
- `BRIDGE_CALL_FAILED`：其它调用异常，堆栈写入模块日志。
- `FW_WAITING_BIND`：配置桥已返回，但模块进程尚未收到框架配置服务。
- `FW_REGISTER_FAILED`、`FW_REMOTE_OPEN_FAILED`、`FW_SNAPSHOT_READ_FAILED`：分别为框架监听注册、远程配置打开、快照读取失败。
- `FW_SERVICE_DIED`：当前配置服务断连。
- `FW_COMMIT_FAILED`：远程写入没有确认成功，界面不假装已保存。

客户端异常通过`BlackEarStud`模块日志中的`settings.bridge.*`记录；Provider准入拒绝记录`BRIDGE_CALLER_REJECTED`；框架连接失败使用`settings.framework.*`。不记录聊天内容、联系人或配置值，分享日志前仍请检查隐私。

## 这版没有改什么

- 不修改骰子猜拳、预设顺序或长文本恢复的算法。
- 不修改微信设置行的ClassLoader、排序链或点击路径。
- 配置仍由模块进程BlackEarStudSettings管理，保存到同一API102远程偏好组；微信Hook继续读取同一配置。
- 不新建微信私有配置，不迁移、不删除旧远程配置，不放宽Provider UID白名单，不添加强制可见性设置，不清数据。
- 排查中尝试过的本地存储方案已经撤回，未编译交付该方案，也没有运行或写入手机配置。

完整编译、APK签名及离线测试只证明构建与模拟边界通过，不能代替故障设备上的配置桥调用。下一步以你安装后页面的错误码为依据。