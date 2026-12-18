# 黑耳钉0.6.6 · 列表回弹白／灰底修正

新录屏显示微信主页、通讯录和“我”页都可能在快速滚动、下拉/回弹时白或灰，随后又恢复。此次不是对单个tab加全局透明，而是定位到它们共用的微信回弹控件。

## 已核实的原生行为

固定目标微信8.0.80/3220 ARM64代码显示：WeUIBounceViewV2.c按弹动方向切换一个铺满屏幕的NestedScrollView背景，回弹归零时将背景设为null；它与包含实际页面列表的FrameLayout是bounce容器的**兄弟**。所以只清list本身、祖先和row永远碰不到该底板。

这个机制同时适用于微信主页、通讯录和Me，可解释录屏里页面滚动时方向不同而白/灰、松手后恢复的现象。本版有据可把它视为共同的滚动候选；仍未采到用户那一次手势的method trace，所以手机最终效果需要复测。

## 本次修复

- 新增一个限定到官方MMWeUIBounceView.c的原生后置hook，原方法只执行一次，保持offset/手势与Native回弹逻辑不变。
- 只有owner是当前Launcher四个已登记页面，owner.getBounceView()与调用receiver为同一个对象，G/I/H字段及exact类型/父子关系成立，actual list落在对应内容holder里，弹动方向正负，且G当前背景是纯ColorDrawable时，才使G背景透明。
- 原生offset=0时把G设为null，模块保持该null，不拿旧背景盖回。方向资源/非Color背景、错误层级/其它窗口/无主题状态不改。
- 不写弹动方向N、不改资源J/K/L/M、内容holder I、translation/scroll、selector、Touch/ripple，不禁回弹。下拉小程序的暗紫业务遮罩不清。
- 真实页面root优先级也加了保护：实际Fragment outer root登记后，同一owner再返回inner getLayoutView不会降级登记并误restore外层背景。
- 因Discover的inner root不含外层Bounce兄弟，新增owner/弱View引用跟踪并在关闭、销毁、角色更换时有条件恢复；不强持owner/View，也不把offset0的null恢复为历史背景。

## 更新与重点复测

同签名覆盖安装0.6.6后完全结束微信再打开。**不卸载、不清数据、不必重导原主题。**

1. 微信主页/通讯录快速上滑、下拉和松手，观察方向翻转时是否不再整屏白/灰。
2. “我”页也重复下拉/回弹，之后切换四页；已适配背景应保留。
3. 触发小程序下拉，暗紫色/模糊和交互仍应正常。
4. 停用主题/结束页面后检查原生状态还原；发现页inner-root也要能恢复。
5. 若仍白或灰，请尽量在手势过程中立即查看诊断。本版会有`bounce_offset`、`bounce_surface_<page>`与既有`native_inplace_recolor`等有界计数；仅计数无法替代同一时刻的图/结构，不需提交聊天文字或联系人数据库。

离线固定APK ABI、JVM替身和完整构建不等于ART/LSPosed手机效果；我没有代用户执行微信手势。原生滚动遮罩、设备结果仍待复测。
