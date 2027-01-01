# 黑耳钉 2.0.11 · 邀请者群昵称直达测试版 R2 源码说明

基于 v2.0.11，保留包名、签名和版本号。本次测试包不适用下文 GitHub 正式版的下载校验值。

- `InviteDetailsRuntime.kt` 在资料页初始化或恢复时后台读取当前群的 `roomdata`，按真实邀请者 ID 匹配群昵称，结果绑定到「进群邀请者」右侧。相同页面的初始化与恢复共用请求。点击时复核账号、群、成员、原生行及隐藏状态，直接进入资料页。原「本机邀请通知」仍是独立入口。
- 生成引擎后，执行 `python3 -B tests/verify-inviter-row.py --cache <Gradle依赖缓存目录> --dex80 <8.0.80的DEX目录> --dex81 <8.0.81的DEX目录>`。脚本在临时目录复用原有邀请测试夹具，测试实际生成代码，不修改锁定基线。真机需复测群昵称、企业微信成员、跳转后返回、换群及无邀请记录的情况。
- `MomentsVideoTap.kt` 仅处理 `SnsOnlineVideoActivity` 播放态的单击确认、黑边触摸与画面下拉。视频区域的移动仍交给原手势识别器，跳过下拉退出处理；不拦截返回、通用 `finish()` 或原生控制条按钮。
- 时间条先通过播放器的控制器显示。可折叠样式仅在收起时展开，并沿用微信的自动收起机制。控制条尚未就绪时，单击不会回退到关闭动作。
- 生成引擎后，用 `python3 -B tests/verify-moments-video.py --dex80 <8.0.80的DEX目录> --dex81 <8.0.81的DEX目录> --lib <Kotlin编译器及依赖目录> --apk <APK路径>` 核对方法和打包内容、运行 JVM 触摸替身。各参数可独立选择。真机仍需测试点按、下拉、进度条拖动、倍速、长按、返回，以及关闭开关后恢复原行为。

## 正式版基线

版本：`2.0.11` / `versionCode 84`。正式包沿用密友 fix4 的功能代码，保留邀请者弹窗、点击昵称查看资料与独立本机历史。

支持：微信 8.0.80 / 3220 / ARM64 与 8.0.81 / 3240 / ARM64，自动按宿主版本路由。

[GitHub 正式版](https://github.com/97506643/WXerding/releases/tag/v2.0.11) 的 `SHA256SUMS.txt` 用于校验签名 APK 和 `BlackEarStud-2.0.11-source.zip` 两个附件，不适用于 GitHub 自动生成的 Source code 压缩包。解压后使用 `SOURCE_SHA256SUMS.txt` 核对工程文件。

本包基于 `BlackEarStud-2.0.10-v36-source.zip`（SHA-256 `0c84457070948d4dcb835baebc334de525b98cde80e8a14ea248816399ee6df8`），保留 v32 XML 兼容处理与 v25 时间行为改动：

- 仅移植旧工程的密友部分，不复用其版本配置、聊天时间逻辑、生成目录或构建产物。入口和范围详见 `README.md`。
- `overlays/v8080` 和 `overlays/v8081` 各有名单/SQL、行过滤、提醒、手势、朋友圈互动、本人朋友圈详情、临时显示等 `CloseFriend*.kt`；设置、备份边界与启动注册在同引擎接入。基准引擎生产文件及 `engines/BASELINES.json` 不变。
- 覆盖范围与明确未覆盖项见 `README.md`。本人朋友圈 ID、名单 wxid 在本机明文存储，账号分区键是 SHA-256 摘要（不是加密）；名单、临时期限和搜索框命令不随普通模块设置备份导出。
- 修正版同时处理 8.0.81 的 `MvvmContactListUI` 发起群聊页、`WxRecyclerAdapter` 头部计数导致的行索引错误、最近转发 `y8/z8` 条目，以及设置保存后的即时重绑/策略刷新。后续修正把会话/联系人/消息列表改为界面层隐藏（仅 FTS 搜索保留 SQL 过滤），因此临时显示后无需重新查询或重启；通讯录行（包括新版 Mvvm `AddressLiveList` 的 `st5.g`/`vo5.g` 行）按子 View 结构保留字母分组头、隐藏联系人内容并屏蔽隐藏行点击。群聊成员部分额外过滤聊天信息页顶部头像行（`ContactListExpandPreference` 的 `ch5.w1`/`gc5.w1` 适配器）、完整成员列表（`yd`/`bd`）和删除群成员列表（`w3`/`u3`），并在设置或临时显示变化时重绑刷新。

- `app/`：公共路由入口、主题页 UI、资源与 assets；
- `app/src/main/assets/thememuse/`：themeMuse 0.1.0 原始 7 个 DEX（`classes.dex`…`classes7.dex`，原字节）；
- `app/src/main/jniLibs/arm64-v8a/libdexkit.so`：themeMuse 原始原生库（原字节）；
- `overlays/`：v8080/v8081 双版本适配，包括主题页 UI、聊天输入栏胶囊与转文字提示自定义等；
- `engines/`：双版本锁定基线；
- `tools/`：生成与补丁工具；
- `tests/`：发布级静态/JVM/APK 合同验证；
- 双引擎邀请资料页与 XML/roomdata protobuf 测试：邀请者弹窗、点击昵称时的目标 ID 与群上下文、关闭及切换保护、独立本机历史入口、持久化与 SDK/API102 编译；
- WeKit GPLv3 项目仅作为功能行为参考，未直接移植其代码；本工程代码许可未因该参考改变；
- `RC35_PRODUCTION_INPUTS.json`：历史 RC35 冻结生产输入摘要（414 项），不是当前版本的验收门禁；
- `SOURCE_SHA256SUMS.txt`：源码文件完整性校验。

不包含：构建缓存、生成目录、APK、签名私钥、Android SDK、第三方依赖缓存、微信安装包或用户数据。

解压后在项目根目录执行（默认生成未签名 Release；发布包使用项目原有证书签名，不在源码中提供私钥）：

```bash
sha256sum --check --quiet SOURCE_SHA256SUMS.txt
python3 tools/generate-engines.py
python3 tools/generate-engines.py --check
bash ./gradlew :app:assembleRelease
python3 -B tests/verify-moments-video.py --apk app/build/outputs/apk/release/app-release-unsigned.apk
python3 -B tests/verify-generation.py
python3 -B tests/verify-cf-lists.py
python3 -B tests/verify-cf-alerts.py
python3 -B tests/verify-cf-posts.py
python3 -B tests/verify-cf-interactions.py
python3 -B engines/v8080/tests/verify-close-friends.py
python3 -B engines/v8080/tests/verify-close-friends-apk.py app/build/outputs/apk/release/app-release-unsigned.apk
```

Gradle 构建需要自行配置 Android SDK、JDK、Python 与依赖下载环境；ARM64 环境下如 Gradle 自带 AAPT2 不可运行，可用 `-Pandroid.aapt2FromMavenOverride=<本机 aapt2>` 指定。详见 `BUILD_REPORT_1.0.0.md` 与 `BUILD_REPORT.md`（历史记录）。

构建后可用 `bash tools/verify-close-friends.sh` 运行密友静态检查、双版本 JVM、SQLite FTS5、设置与传感器替身、APK 声明和双引擎打包隔离检查。先设置 `GRADLE_CACHE_DIR`、`JSON_JAR`；`APK` 可指定未签名 Release 文件。若已有微信官方对应 DEX 解包目录，可另设置 `WX_DEX80`、`WX_DEX81`，加入宿主声明核验。

核对已下载的正式版签名和版本时，安装 JDK 与 Android SDK Build Tools 并设置 `ANDROID_HOME`，运行 `python3 tests/verify-apk.py /path/to/BlackEarStud-2.0.11-close-friends.apk`。可用 `--aapt` 和 `--apksigner-jar` 指定本机工具。此检查不用于未签名构建。

若使用 `SOURCE_DATE_EPOCH`，它只固定显示的构建时间，不保证整个 APK 逐字节可复现。自行构建的包需自行对齐和签名；未持有同一私钥时，不能直接覆盖发布版安装。旧版本的报告与 APK 摘要不代表本次构建。

本次离线 Release 构建通过。v8080/v8081 密友 JVM 运行与真实 SQLite FTS5 查询结果回归、生成设置存储与传感器替身、密友 APK 声明与双引擎隔离检查通过；通知/来电、最近转发、手势和朋友圈方法在各版本的对应微信 DEX 上静态核对，邀请者弹窗双引擎 JVM 回归通过。使用替身或静态 DEX 不等同于 LSPosed 回调、Android 布局/传感器/通知服务或微信真机验收。请先在备份环境用测试账号检查切号、复用行、搜索/会话消息、独立 PIN 和好友普通行为，再决定是否部署。

源码不包含构建缓存、安装包、签名私钥或用户数据。真机数据库字段映射、资料页布局与点击体验仍需在微信 8.0.80 / 8.0.81 上确认；自动测试不代表真机验收。资料页只读取当前群资料，不扫描历史；历史明细只来自模块运行期间本机观察并保存的邀请通知。
