# 黑耳钉 1.0.7 更新说明

版本：`versionName 1.0.7` / `versionCode 72`

## 修复：自定义转文字提示此前完全没有效果

### 原因

在微信 8.0.80 的 `com.tencent.mm.ui.widget.cedit.api.MMFlexEditText` 中：

- `k()` 直接返回 `p0`，即外层 `MMFlexEditText`（`FrameLayout` 容器，带输入区 ID `0x7f0a0f7d`），并不是显示提示文字的内层控件；
- `i()` 才返回内部真正的编辑控件；微信自己的 `com.tencent.mm.ui.chatting.component.ya` 也是通过 `Lnu5/i;->i()Landroid/view/View;` 取得该控件，并检查 `instance-of Landroid/widget/TextView;` 后处理 hint。

微信 8.0.81 的 `lz5.i` / `MMFlexEditText` 结构相同：`p()` 返回外层 `p0`，`i()` 返回内层编辑控件；`com.tencent.mm.ui.chatting.component.ChattingVoice2TxtComponent` 同样使用 `Llz5/i;->i()Landroid/view/View;`。

1.0.6 的运行时用 `k()` / `p()` 取目标并转换为 `TextView`，因此无法命中显示占位提示的控件，表现为开启开关或修改文案/颜色后完全没有效果。

### 1.0.7 修复内容

1. 新增独立反射方法 `sendInputTextView`，分别绑定：
   - 微信 8.0.80：`nu5.i.i()`
   - 微信 8.0.81：`lz5.i.i()`
2. 保留原有 `sendInputView`（`k()` / `p()`）仅用于聊天输入栏胶囊外圈，不改变胶囊描边逻辑。
3. 自定义提示目标改为 `i()` 返回的控件：
   - 必须是 `android.widget.TextView`；
   - 必须位于当前 `ChatFooter` 视图树内；
   - 不再要求内层控件 ID / 直接父容器 ID 与外层容器相同。
4. 增加独立的提示预绘制监听 `composerHintWatchers`：
   - 功能开启时注册，每帧仅在提示文字或文字颜色不一致时才重新写入；
   - 微信原生在运行期间更新占位提示后，下一帧会恢复自定义提示；
   - 关闭总开关、退出聊天页、Activity 销毁或安装失败回滚时移除监听并恢复原生提示。
5. 双宿主保持同一份设置键、校验规则和界面路径；仅 ABI 反射常量不同：
   - 8080：`nu5.i` / `k()` / `w41.z1` / 对应控件 ID
   - 8081：`lz5.i` / `p()` / `o61.z1` / 对应控件 ID

## 使用步骤

1. 安装 1.0.7 APK（`versionCode 72`，可覆盖同签名的 1.0.6）。
2. 重启微信，进入黑耳钉设置页。
3. 进入**聊天**分类，打开“自定义转文字提示”总开关（默认关闭）。
4. 进入“转文字提示样式”，修改提示文字和颜色并保存。
5. 进入一个聊天页；如需关闭自定义，关闭总开关即可恢复微信原生提示。

## 验证

- 双宿主 composer capsule / hint 测试：overlay 与 generated 各通过 266 项 JVM 断言，并通过 Android 37 / libxposed API 102 编译。
- 测试夹具已将外层 `k()` / `p()` 容器与内层 `i()` TextView 分开，确保不会再误写外层容器。
- clean `assembleDebug` 成功。
- `verify-unified-final`：15 项通过，2 项固定宿主 ABI 样本检查按参数跳过，414 项生产输入哈希一致。
- 本版本仍未在真机微信 / LSPosed 中实际安装运行验证。
