# 脚本插件（Hchat 风格）说明

黑耳钉 1.0.6 的模块设置提供“插件”页，参考 [Hchat alt-entry](https://github.com/Hchat-dev/Hchat-alt-entry) 的脚本插件文件格式与调用方式，并复用其 MIT 许可的 BeanShell-Rust 解释器桥接与 `libbsh_rs.so`。当前是**真实执行脚本的精简运行时**，不是 Hchat 全部 API 的完整移植。

## 安装目录与开关

- 目录：`Android/media/com.tencent.mm/BlackEarStud/脚本插件/<插件目录>/`
- 旧版目录：`Android/media/com.tencent.mm/Hchat/脚本插件/<插件目录>/`；首次列出插件时自动尝试迁移到新目录，同名目录不覆盖，迁移失败时保留旧目录并继续兼容读取。
- 入口文件：`main.java`（必需）
- 元数据：`info.prop`（可选，支持 `name`、`author`、`version`、`updateTime`、`process`）
- 其他：`README.md`、`config.prop`、`log.txt`
- 在“插件”页打开总开关“启用脚本插件”；总开关和每个插件默认关闭，不会自动执行。修改后需重新打开微信模块设置/重启微信验证。
- 可通过“导入插件”选择单个 `.java`/`.bsh` 文件，或包含一个或多个插件目录的 `.zip`；同名插件会自动加数字后缀，不覆盖旧目录。
- 当前只加载 `process=main` 的插件；`tools` 等其他进程范围会被跳过并显示错误。

## 文本编码

- 1.0.4 起，`info.prop`、`config.prop`、`README.md`、`main.java` 以及 `eval` 代码按 **UTF-8 → GB18030 → ISO-8859-1** 顺序自动解码，并去除 UTF-8 BOM；UTF-8 与 GBK/GB18030 编码的中文名称、作者、版本、说明和脚本源码均可正常显示与执行。
- `config.prop` 写回仍使用 Java `Properties.store`，保持原有转义格式；读取时不再把 UTF-8 字节按 ISO-8859-1 误解为乱码。

## 支持的回调

在 `main.java` 中直接定义以下方法；运行时在加载完成后检测：

```java
void onLoad() {}
void onUnload() {}
void openSettings() {}
void onHandleMsg(Object msg) {}
boolean onClickSendBtn(String text) { return false; }
```

也可以调用别名：`useOnLoad("方法名")`、`useOnUnload`、`useOpenSettings`、`useOnHandleMsg`、`useOnClickSendBtn`。`onClickSendBtn` 返回 `true` 时拦截发送并清空输入框。长按发送按钮 `onLongClickSendBtn`、图片/视频下载、联系人变更等 Hchat 回调暂未实现。

## 支持的全局变量

`pluginName`、`pluginDir`、`cacheDir`、`hostVerName`、`hostVerCode`、`context`、`classLoader`（另有 `hostContext`）。

## 支持的 API

- 日志/提示：`log(Object)`、`toast(String)`
- 配置：`getString(key, defValue)`、`putString(key, value)`、`getStringSet(key, defValue)`、`putStringSet(key, value)`；保存在插件目录 `config.prop`
- 反射：`findClass(name)`、`firstMethod(instance, name[, count])`、`firstConstructor(instance, count)`、`firstField(instance, name)`、`invokeMethod(instance, name[, count][, Object[]])`、`createInstance(instance, count[, Object[]])`、`getField`、`setField`
- Hook：`hookBefore(Member, Consumer)`、`hookAfter(Member, Consumer)`、`hookReplace(Member, Function)`、`unhook(handle)`；回调参数为 `PluginHookParam`
  - 字段：`thisObject`、`args`、`result`、`throwable`
  - 方法：`setResult/getResult/isResultSet/setThrowable/getThrowable/getObjectExtra/setObjectExtra`
- 辅助：`reloadPlugin()`、`eval(code)`、`loadJava(path)`（仅允许插件目录内脚本）
- 消息对象 `PluginMessage` 提供常见只读 getter/is 判断：`getTalker()`、`getSender()`、`getContent()`、`getText()`、`getMsgId()`、`getCreateTime()`、`getType()`、`isSend()`、`isGroupChat()`、`isText()`、`isImage()` 等；完整方法以 `PluginMessage.kt` 为准。

## 示例

```java
void onLoad() {
    log("示例插件已加载");
}

void onHandleMsg(Object msg) {
    if (msg.isText() && !msg.isSend()) {
        log(msg.getTalker() + " => " + msg.getText());
    }
}

boolean onClickSendBtn(String text) {
    if ("/ping".equals(text)) {
        toast("pong");
        return true;
    }
    return false;
}
```

## 未兼容的 Hchat API

当前未实现、调用会报错的常见接口包括：`wa` 联系人/群/数据库对象、`sendText`、`getTargetTalker`、`getTopActivity`、`getFriendList`、`getGroupList`、`getDatabaseApi`、DexKit 的 `findClassList`/`findMemberList`、`loadDex`/`loadSo`、`onImageDownload`/`onVideoDownload`/`onMemberChange`/`onNewFriend`/`onProtobufPacket`、`appbrand` 进程插件，以及 Hchat 插件市场。请只在信任来源使用脚本：脚本拥有反射和 Hook 能力，运行在微信主进程内，没有沙箱隔离。

## 第三方许可

Hchat alt-entry（MIT）与 BeanShell-Rust（Apache-2.0）声明见仓库根目录 `NOTICE.md`、`LICENSE-HCHAT-MIT`、`LICENSE-BSHRUST-APACHE2.txt`，并随 APK 放在 `assets/notices/`。
