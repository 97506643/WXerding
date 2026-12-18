# 黑耳钉0.2.2 · 配置桥连接恢复测试

## 本次依据

用户在0.2.1提供的截图显示`BRIDGE_AUTHORITY_OR_ARGUMENT`。该代码对应IllegalArgumentException，单靠它不能区分Provider解析失败与参数异常。源码核对表明，当前getSnapshot使用的method/arg/extras与Provider契约匹配，authority也一致；未取得手机异常全文，不能声称已确定是系统可见性过滤。

0.2.2将平台准确的`Unknown authority com.luckycry.blackearstud.SettingsBridge`单独归为`BRIDGE_PROVIDER_NOT_FOUND`，不再把Provider参数校验异常当作找不到模块。

## 怎样试

1. 覆盖安装0.2.2，保留原模块与配置，**不要卸载或清数据**。
2. 手动彻底关闭微信再打开。
3. 微信 → 我 → 设置 → 黑耳钉。
4. 如果仍未连接，点击新出现的 **连接配置服务**。该操作是一次无设置页面的连接握手，不是跳到独立模块首页。
5. 握手后会重新读取配置；看到配置已连接后，再检查之前的开关和值是否保留、能否保存。
6. 如果系统提示关联启动或阻止启动，请自行决定；拒绝后程序不会换通道或循环启动。
7. 仍失败时发页面上新的完整错误码截图。不要反复重装，更不要清微信数据。

## 修复方式和安全边界

- 设置仍在微信内显示，桌面不增加图标。
- 新增一个Theme.NoDisplay辅助Activity，仅同步授予固定微信包`com.tencent.mm`读取本模块Provider的固定`/connect` URI的权限，随即finish。
- 该Activity不读取或写入配置，不等待框架Binder，不打开设置View，也不接受任意目标包、URI或授权标记。
- 授权只有READ，无WRITE、PREFIX或PERSISTABLE；Manifest只允许精确`/connect`路径授权。
- Provider基础读写权限改为模块自有signature权限；定向URI授权用于微信连接。原有Binder UID白名单、六种操作白名单、严格参数校验和CRUD禁用全部保留，URI授权不是配置身份验证的替代。
- ResultReceiver回调先转成Android框架类型，避免模块与宿主ClassLoader不能互认；面板回调为弱引用、单次执行，有超时和关闭后的迟到结果保护。
- 不自动重放保存操作。连接按钮成功后只重读getSnapshot；授权成功不等于框架远程配置已就绪。
- 不迁移或新增微信私有配置。唯一权威仍是模块进程的BlackEarStudSettings和原API102远程偏好组，两个功能仍读取同一配置。
- 预设、骰子猜拳、长文本展开及微信设置行逻辑不变。

## 一手平台依据

Android官方自动可见性文档说明：被授予URI访问权限的Provider所属应用会对获得授权的应用自动可见；显式启动Activity本身不要求包可见。关键是由模块真正授予微信URI访问权，不是仅启动另一个Activity。

https://developer.android.com/training/package-visibility/automatic

辅助Activity必须在onCreate内同步finish，不以NoDisplay承载异步等待。代码不依赖`forceQueryable`，不修改微信Manifest，不访问微信其他Provider，不跨用户空间，也不绕过LSPosed隐藏或系统关联启动拒绝。

## 验证边界

完整构建、签名和本地替身测试不能证明目标手机上的授权、可见性或框架服务绑定已经恢复。分身/工作资料中模块未安装、模块被系统停用、LSPosed额外隐藏策略等不一定能通过此握手解决。以安装后实际连接与保存结果为准。
