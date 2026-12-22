# 黑耳钉 1.0.0 正式版：themeMuse 主题移植说明

版本：`0.6.13-rc35 / versionCode 65`（内部版本字段沿用已测试 RC35，不改变 APK 哈希）
主题来源：themeMuse `com.thememuse 0.1.0`（参考 APK SHA-256 `865b6b03cc375f0f632738c7f115d9afed8b61a921f6cd27f0cf44babae75cb2`）

## 入口与结构

- 入口：**黑耳钉 → 美化 → 主题**。
- 美化中原来的“微信主题”行和全局搜索别名已删除；美化首页计数为 5 项，主题只保留最下方的“主题”入口。
- themeMuse 原 UiEntry 不调用（不再向微信“设置”页注入入口），原 SettingsDialog 的全部设置项在黑耳钉主题页复刻。
- 原 themeMuse 7 个 DEX 以字节级一致放在 `assets/thememuse/classes*.dex`，用独立 ClassLoader 加载；`libdexkit.so` 放在 `lib/arm64-v8a/`（legacy packaging，使安装后仍可按原 DexHelper 路径找到）。原 Entry/Boot 初始化、FeatureManager、DexKit 探针/缓存逻辑保持原语义。
- 原 FeatureManager 恰好安装 3 个 Feature（均 installAlways=true）：
  1. BeautyBackground（默认关闭）：首页/聊天页背景图、动态背景监听、选择结果回调；
  2. BeautyFont（默认关闭）：字体替换与字族捕获；
  3. ThemeApply（默认开启）：主题、首页/聊天背景、顶栏、底栏图标/背景、启动图、红包、聊天底栏面板等原版 hook。
- BeautyAccent / BeautyTabIcon 在原 APK 中未列入 FeatureManager，本移植保持原样存在但不安装。
- 原 ThemeStore / BeautyStore 的 ZIP 导入、AES 固定密钥、内嵌 LicenseKeys、授权 JSON 与主题/字体缓存均未改动；没有新增授权绕过或密钥注入。

## 主题页功能

### 导入主题

- 行名“导入主题”，状态显示：导入中… / 当前：<实际名称>（N 个资源）· 长按清除 / 点击选择单个主题 zip。
- 点击：导入中提示“正在导入，请稍候”；否则调用原 ThemeStore.launch；失败提示“没有可用的文件选择器”。
- 长按：弹窗“清除主题”+“清除后微信将恢复默认主题外观。”+“清除/取消”；清除只清当前主题，不清历史。

### 选择过的主题（最多 10 个）

- 主题页显示“选择过的主题（N/10）”和当前主题选择卡片；点按打开圆角选择对话框，当前主题用强调色描边/高亮并显示“当前正在使用”，其他主题显示“点按切换为当前主题”。
- 最多保存 10 条历史；相同主题（原 `theme_name` + `theme_info`）再次导入会覆盖同一快照；超出时移除最旧副本。
- 主题快照保存在微信数据目录 `files/thememuse_saved/<id>/`，索引为 `files/thememuse_saved/index.json`。
- 切换时恢复快照文件、原 `theme_name`/`theme_info`，清理原 ThemeStore 的 `infoCache` 和位图 LruCache，并调用原 `notifyChanged`。
- 升级时自动迁移旧 history：旧条目只保存了“森林集”名称的，会从 `theme_info` 的 `themeId` 重算显示名；历史内部同时保存 `prefName`（原 theme_name）以保持恢复后与 active 条目一致。

### 主题名修复

ThemeClub 包的 `info.json` 中：

- `"name": "森林集"` 是该批主题统一的系列/展示名（作者李淮书），所以原版 ThemeStore 会把它写入 Prefs，导致不同主题都显示“森林集”；
- `"themeId": "摆烂人生-特别"` / `"大橘大利-插画"` / `"风在说话-Mini"` 才是每个主题不同的名称，与文件夹实际文件名一致。

修复后主题状态行、选择对话框、预览标题都优先使用 `themeId`，为空才回退 `name` / 原 `theme_name`。旧历史无需重新导入即可显示正确名称。

### 启动图 / 自定义字体 / 字体文件

- “启动图”开关：读写原 `theme_splash`（默认 true），无确认、无重启提示（与原对话框一致）。
- “自定义字体”开关：读写原 BeautyFont 的 `prefKey`（`feat_beauty_font`）。
- “字体文件”行：已设置 · 长按清除 / 点击选择 TTF / OTF；点击调用原 BeautyStore.launchFont，失败提示“没有可用的文件选择器”；长按无确认，直接清除字体并提示“已清除字体”。
- 原提示文案保留：
  “直接选择单个主题 zip 导入即可；ThemeClub 主题已内置密钥，无需填写授权 JSON。
  外层「全部主题.zip」请先解压，再选择里面的单个主题包。”

### 导入后预览

- 导入成功后（内部主题键变化）延迟约 400ms 打开“主题预览”，并先确认设置页 Session 仍打开、page 仍为 THEME、黑耳钉设置对话框仍在显示、触发时 Activity 未 finishing/destroyed；预览窗口显示失败会被捕获并提示，不再直接抛到微信主线程。
- 预览显示实际主题名、资源总数和常用素材缩略图：首页背景、聊天背景、气泡（左）、气泡（右）、顶栏背景、底栏背景、启动图、主题图标、红包背景、红包按钮、底栏图标、底栏选中图标；缺失文件自动跳过。
- 缩略图从已解密的 `files/imm_theme` 读取，最大边约 512px 采样。
- 主题页另有“预览当前主题”行可随时重开。预览只是素材缩略图，不是微信实际界面或渲染截图。
- 导入失败或重新导入同一主题（主题键未变）不会自动弹出；可手动点“预览当前主题”。

## 明确未验证与已知边界

- 未在真机安装或微信/LSPosed 中运行；主题应用效果、文件选择器回调、下拉选择/切换、预览弹窗、暗色配色、预览采样内存、旧主题引擎共存等需要实机验收。
- themeMuse DEX 的 magic 为 `dex\n039`（原 APK minSdk 29），本模块 minSdk 26；Android 8.x（API 26/27）上加载可能失败，此时只记录日志，不影响黑耳钉原有功能。
- 仅 arm64-v8a；不包含微信安装包、SDK、签名私钥或用户账号数据。
- 原 themeMuse 中 WeChat 类名/方法名按作者目标版本硬编码；若某个锚点不命中，原 Feature 会按其逻辑抛 IllegalStateException 并在 SelfCheck/日志记录 FAIL，不会伪造成功。
- 旧“微信主题”的模块代码和 State 字段仍保留，仅移除其美化行与搜索入口；若此前启用过旧“微信主题”，其 hooks 仍可能按旧偏好运行。
- 已保存主题历史只会记录升级后导入/当前已有的 themeMuse 主题；之前被覆盖的 themeMuse 主题无法恢复；旧“微信主题”的已保存主题库未迁移。
- r3 曾收到一次“导入后微信闪退”反馈，但用户提供的日志只有模块 hook 安装记录，没有 `FATAL EXCEPTION`/AndroidRuntime 堆栈，无法定位根因。r4 已延迟自动预览并增加窗口状态检查、异常捕获；若仍复现需完整 logcat。
