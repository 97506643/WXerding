package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import android.util.Log
import com.luckycry.blackearstud.config.BlackEarStudSettings
import com.luckycry.blackearstud.config.HostSettingsStore
import com.luckycry.blackearstud.config.WebMenuOptions
import com.luckycry.blackearstud.core.TextFoldRules
import com.luckycry.blackearstud.ui.HostSettingsScreen
import com.luckycry.blackearstud.payment.PaymentPacketRuntime
import com.luckycry.blackearstud.payment.PaymentTransferRuntime
import com.luckycry.blackearstud.payment.PaymentGiftRuntime
import com.luckycry.blackearstud.payment.PaymentBalanceRuntime
import com.luckycry.blackearstud.payment.PaymentDetailsRuntime
import com.luckycry.blackearstud.payment.PaymentFeedbackRuntime
import com.luckycry.blackearstud.payment.PaymentTextReply80
import com.luckycry.blackearstud.payment.PaymentChatDirectory80
import com.luckycry.blackearstud.payment.PaymentPreferenceSchema
import com.luckycry.blackearstud.payment.RedPacketSettings
import java.util.concurrent.ConcurrentHashMap
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/** Modern libxposed API 102 only. No legacy XposedBridge dependency. */
class BlackEarStudModule : XposedModule() {
    @Volatile private var processName: String? = null
    @Volatile private var preferences: SharedPreferences? = null
    private var legacyPreferences: SharedPreferences? = null
    private val bootstrapRegistered = AtomicBoolean(false)
    private val bootstrapped = AtomicBoolean(false)
    private var closeFriendPolicy: CloseFriendPolicy? = null
    private var closeFriendRuntime: CloseFriendRuntime? = null
    private val closeFriendRuntimes = ArrayList<Any>()
    private val textErrorReported = AtomicBoolean(false)
    private var gameRuntime: GameEmojiRuntime? = null
    private var settingsEntry: WechatSettingsEntry? = null
    private var cameraRuntime: CameraScanRuntime? = null
    private var rowRuntime: ChatRowRuntime? = null
    private var recallRuntime: AntiRecallRuntime? = null
    private var recallLedger: RecallLedger? = null
    private var avatarRuntime: RoundAvatarRuntime? = null
    private var historyRuntime: GroupHistoryRuntime? = null
    private var profileIdRuntime: ProfileIdRuntime? = null
    private var friendAddedTimeRuntime: FriendAddedTimeRuntime? = null
    private var monitorRuntime: GroupMonitorRuntime? = null
    private var plusEntry: PlusMenuEntry? = null
    private var disablePatRuntime: DisablePatRuntime? = null
    private var inviteDetailsRuntime: InviteDetailsRuntime? = null
    private var memberTitleRuntime: MemberTitleRuntime? = null
    private var momentsNotifyRuntime: MomentsPostNotifyRuntime? = null
    private var momentsRetentionRuntime: MomentsRetentionRuntime? = null
    private var momentsAdsRuntime: MomentsAdsRuntime? = null
    private var momentsTimeRuntime: MomentsDetailedTimeRuntime? = null
    private var momentsFakeRuntime: MomentsFakeLikeRuntime? = null
    private var localMessageEditRuntime: LocalMessageEditRuntime? = null
    private var articleAdsRuntime: ArticleAdsRuntime? = null
    private var weKitPortRuntime: WeKitPortRuntime? = null
    private var autoVoiceTextRuntime: AutoVoiceTextRuntime? = null
    private var autoOriginalImageRuntime: AutoOriginalImageRuntime? = null
    private var noTypingStatusRuntime: NoTypingStatusRuntime? = null
    private var wechatThemeManager: WechatThemeManager? = null
    private var wechatThemeBackground: WechatThemeBackgroundRuntime? = null
    private var wechatThemeChat: WechatThemeChatRuntime? = null
    private var liquidBottomBarRuntime: WechatLiquidBottomBarRuntime? = null
    private var liquidGlassRuntime: WechatLiquidGlassRuntime? = null
    private var chatQuickBarRuntime: ChatQuickBarRuntime? = null
    private var webMenuRuntime: WebMenuRuntime? = null
    private var webMenuLowerRuntime: WebMenuLowerRuntime? = null
    private var browserChooserRuntime: BrowserChooserRuntime? = null
    private var paymentPacket: PaymentPacketRuntime? = null
    private var paymentTransfer: PaymentTransferRuntime? = null
    private var paymentGift: PaymentGiftRuntime? = null
    private var paymentBalance: PaymentBalanceRuntime? = null
    private var paymentDetails: PaymentDetailsRuntime? = null
    private var paymentFeedback: PaymentFeedbackRuntime? = null
    private var paymentDirectory: PaymentChatDirectory80? = null
    private var paymentDocuments: com.luckycry.blackearstud.payment.PaymentDocumentPicker80? = null
    private var paymentFavorites: com.luckycry.blackearstud.payment.PaymentFavoriteReply80? = null
    private var paymentDirectoryListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private val paymentStates = ConcurrentHashMap<String, String>()

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        super.onModuleLoaded(param)
        processName = param.processName
        // Optional read-only seed for upgrades, never a settings availability dependency.
        if (processName == WECHAT_PACKAGE) legacyPreferences = runCatching {
            getRemotePreferences(BlackEarStudSettings.PREFS_GROUP)
        }.getOrNull()
        log(Log.INFO, TAG, "module.loaded process=$processName api=$apiVersion")
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        super.onPackageReady(param)
        if (param.packageName != WECHAT_PACKAGE ||
            (processName != WECHAT_PACKAGE && processName != "$WECHAT_PACKAGE:tools")) return
        if (!bootstrapRegistered.compareAndSet(false, true)) return
        // API102 PackageReady precedes Application construction. After attach,
        // Tinker has had an opportunity to install the effective host ClassLoader.
        runCatching {
            val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
            hook(attach).setId("blackearstud.bootstrap").intercept { chain ->
                val result = chain.proceed()
                val host = chain.thisObject as? Application
                if (host?.packageName == WECHAT_PACKAGE) {
                    runCatching { bootstrap(host) }.onFailure {
                        bootstrapped.set(false)
                        log(Log.ERROR, TAG, "bootstrap.failed", it)
                    }
                }
                result
            }
        }.onFailure {
            bootstrapRegistered.set(false)
            log(Log.ERROR, TAG, "bootstrap.hook_failed", it)
        }
    }

    @Suppress("DEPRECATION")
    private fun bootstrap(host: Application) {
        if (!bootstrapped.compareAndSet(false, true)) return
        val info = host.packageManager.getPackageInfo(WECHAT_PACKAGE, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        if (info.versionName != "8.0.81" || code != 3240L || !Process.is64Bit() ||
            Build.SUPPORTED_ABIS.none { it == "arm64-v8a" }) {
            log(Log.ERROR, TAG, "host.unsupported version=${info.versionName}/$code；本构建仅适配8.0.81/3240 arm64")
            return
        }
        // Manifest-pinned WebViewUI runs in :tools; MMWebViewUI runs in main.
        // tools is read-only and installs ONLY this new web-menu feature. No
        // HostSettingsStore construction/migration or existing feature hooks there.
        if (processName == "$WECHAT_PACKAGE:tools") {
            Thread({
                runCatching { ThemeMuseRuntime.install(this, host, moduleApplicationInfo.sourceDir) }
                    .onFailure { log(Log.ERROR, TAG, "thememuse.install_failed", it) }
                val snapshot = runCatching {
                    host.getSharedPreferences(HostSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
                }.getOrNull()
                val jdFirst = snapshot?.let(WebMenuOptions::jdFirst) ?: false
                val copyFirst = snapshot?.let(WebMenuOptions::copyFirst) ?: false
                val browserJdFirst = snapshot?.let(WebMenuOptions::browserJdFirst) ?: false
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    installWebMenu(host, jdFirst, copyFirst, browserJdFirst)
                }
            }, "BlackEarStud-webmenu-init").apply { isDaemon = true }.start()
            return
        }
        // The only disk read/optional import happens off the host main thread.
        Thread({
            try {
                runCatching { ThemeMuseRuntime.install(this, host, moduleApplicationInfo.sourceDir) }
                    .onFailure { log(Log.ERROR, TAG, "thememuse.install_failed", it) }
                val store = HostSettingsStore(host, legacyPreferences)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching { installFeatures(host, store) }.onFailure {
                        bootstrapped.set(false)
                        log(Log.ERROR, TAG, "local_settings.install_failed", it)
                    }
                }
            } catch (error: Exception) {
                bootstrapped.set(false)
                log(Log.ERROR, TAG, "local_settings.init_failed", error)
            }
        }, "BlackEarStud-settings-init").apply { isDaemon = true }.start()
    }

    private fun installWebMenu(host: Application, jdFirst: Boolean, copyFirst: Boolean, browserJdFirst: Boolean) {
        if (jdFirst) runCatching {
            WebMenuRuntime(this) { stage, error ->
                log(Log.ERROR, TAG, stage, error)
            }.also { runtime -> runtime.install(host.classLoader); webMenuRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "web_menu.install_failed", IllegalStateException(it.javaClass.name)) }
        if (browserJdFirst) runCatching {
            BrowserChooserRuntime(this) { stage, error ->
                log(Log.ERROR, TAG, stage, error)
            }.also { runtime -> runtime.install(host.classLoader); browserChooserRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "browser_chooser.install_failed", IllegalStateException(it.javaClass.name)) }
        if (copyFirst) runCatching {
            WebMenuLowerRuntime(this) { stage, error ->
                log(Log.ERROR, TAG, stage, error)
            }.also { runtime -> runtime.install(host.classLoader); webMenuLowerRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "web_menu_lower.install_failed", IllegalStateException(it.javaClass.name)) }
    }

    private fun installFeatures(host: Application, store: HostSettingsStore) {
        preferences = store.preferences
        legacyPreferences = null
        HostSettingsScreen.configure(store)
        val identity = DrawerIdentity(host, host.classLoader)
        HostSettingsScreen.configureProfile {
            val profile = identity.read()
            HostSettingsScreen.ProfileData(profile.name, profile.id, profile.avatar)
        }
        // Deliberately a startup snapshot in both processes; changes require full restart.
        installWebMenu(host, WebMenuOptions.jdFirst(store.preferences), WebMenuOptions.copyFirst(store.preferences),
            WebMenuOptions.browserJdFirst(store.preferences))
        runCatching {
            val manager = WechatThemeManager(this, host, store.preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }
            val backgrounds = WechatThemeBackgroundRuntime(this, manager::snapshot) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }
            val chat = WechatThemeChatRuntime(this, manager::snapshot) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }
            val resources = WechatThemeResourceRuntime(this, manager::snapshot) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }
            val surfaces = WechatThemeClubSurfaceRuntime(this, manager::snapshot) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }
            val clubRows = WechatThemeClubRowRuntime(this, manager::snapshot, { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }, "nr5.d", "us5.a", "kr5.g", "p16.s0", "p16.c")
            backgrounds.install(host.classLoader)
            chat.install(host.classLoader)
            resources.install(host.classLoader)
            surfaces.install(host.classLoader)
            clubRows.install(host.classLoader)
            manager.onVisualsChanged = {
                backgrounds.refreshVisible(); chat.refreshVisible(); resources.refreshVisible()
                surfaces.refreshVisible(); clubRows.refreshVisible()
                liquidBottomBarRuntime?.refreshVisible()
            }
            manager.install(host.classLoader)
            wechatThemeManager = manager; wechatThemeBackground = backgrounds; wechatThemeChat = chat
            HostSettingsScreen.configureWechatThemes(manager, backgrounds::diagnostics)
        }.onFailure { log(Log.ERROR, TAG, "wechat_theme.install_failed", it) }
        runCatching {
            WechatLiquidBottomBarRuntime(this, host, store.preferences,
                { wechatThemeManager?.snapshot() }) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); liquidBottomBarRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "liquid_bottom_bar.install_failed", IllegalStateException(it.javaClass.name)) }
        runCatching {
            WechatLiquidGlassRuntime(this, host, store.preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); liquidGlassRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "liquid_glass.install_failed", IllegalStateException(it.javaClass.name)) }
        runCatching {
            ChatQuickBarRuntime(this, host, store.preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); chatQuickBarRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "chat_quick_bar.install_failed", IllegalStateException(it.javaClass.name)) }
        runCatching {
            ConversationDeleteRuntime(this, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.install(host.classLoader)
        }.onFailure { log(Log.ERROR, TAG, "conversation_delete.install_failed", IllegalStateException(it.javaClass.name)) }
        runCatching {
            CloseFriendRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { closeFriendRuntime = it }.install(host.classLoader)
        }.onFailure { log(Log.ERROR, TAG, "close_friends.install_failed", IllegalStateException(it.javaClass.name)) }
        runCatching {
            val policy = CloseFriendPolicy(host, store)
            closeFriendPolicy = policy
            policy.install()
            fun register(name: String, action: () -> Unit) {
                runCatching(action).onFailure {
                    log(Log.ERROR, TAG, "close_friends.${name}_unavailable", IllegalStateException(it.javaClass.name))
                }
            }
            register("lists") { CloseFriendLists(this, host, policy).also { closeFriendRuntimes.add(it) }.install() }
            register("alerts") { CloseFriendAlerts(this, host, policy).also { closeFriendRuntimes.add(it) }.install() }
            register("gestures") { CloseFriendGestures(this, host, policy).also { closeFriendRuntimes.add(it) }.install() }
            register("interactions") { CloseFriendInteractions(this, host, policy).also { closeFriendRuntimes.add(it) }.install() }
            register("posts") { CloseFriendPosts(this, host, policy).also { closeFriendRuntimes.add(it) }.install() }
        }.onFailure { log(Log.ERROR, TAG, "close_friends.policy_unavailable", IllegalStateException(it.javaClass.name)) }
        runCatching {
            CloseFriendShake(host, store, HostSettingsScreen::onCloseFriendRevealEnded).install()
        }.onFailure { log(Log.ERROR, TAG, "close_friends.shake_unavailable", IllegalStateException(it.javaClass.name)) }
        runCatching {
            // API102 already provides our APK path. Read the single entry asset
            // without depending on WeChat's package-visibility query permissions.
            val bytes = java.util.zip.ZipFile(moduleApplicationInfo.sourceDir).use { apk ->
                val asset = requireNotNull(apk.getEntry("assets/wechat-entry/classes.dex"))
                apk.getInputStream(asset).use { it.readBytes() }
            }
            WechatSettingsEntry(this, bytes, host.classLoader) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { entry -> entry.install(); settingsEntry = entry }
        }.onFailure { log(Log.ERROR, TAG, "settings.install_failed", it) }
        runCatching { installLongTextHook(host.classLoader) }
            .onFailure { log(Log.ERROR, TAG, "unfold.install_failed", it) }
        runCatching {
            GameEmojiRuntime(this, host, preferences) { message, error ->
                log(Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); gameRuntime = runtime }
            log(Log.INFO, TAG, "games.installed")
        }.onFailure { log(Log.ERROR, TAG, "games.install_failed", it) }
        runCatching {
            CameraScanRuntime(this, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); cameraRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "camera.install_failed", it) }
        runCatching {
            val access = ChatMessageAccess(host.classLoader)
            val ledger = RecallLedger(host, access::keyOf) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }
            val rows = ChatRowRuntime(this, host, preferences, access, ledger::actorFor) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }
            rows.install(host.classLoader)
            ledger.onChanged(rows::refreshVisible)
            recallLedger = ledger
            rowRuntime = rows
            // Never preserve a recall if the shared message-row renderer failed
            // installation: the retained message must have a visible marker.
            runCatching {
                AntiRecallRuntime(this, host, preferences, ledger::record) { message, error ->
                    ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
                }.also { runtime -> runtime.install(host.classLoader); recallRuntime = runtime }
            }.onFailure { log(Log.ERROR, TAG, "antirecall.install_failed", it) }
        }.onFailure { log(Log.ERROR, TAG, "chat_row.install_failed", it) }
        runCatching {
            RoundAvatarRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); avatarRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "avatar.install_failed", it) }
        runCatching {
            GroupHistoryRuntime(this, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); historyRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "history.install_failed", it) }
        runCatching {
            ProfileIdRuntime(this, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); profileIdRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "profile_id.install_failed", it) }
        runCatching {
            FriendAddedTimeRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); friendAddedTimeRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "friend_added_time.install_failed", it) }
        runCatching {
            GroupMonitorRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); monitorRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "monitor.install_failed", it) }
        runCatching {
            PlusMenuEntry(this, { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }, HostSettingsScreen::show, preferences).also { entry -> entry.install(host.classLoader); plusEntry = entry }
        }.onFailure { log(Log.ERROR, TAG, "plus_entry.install_failed", it) }
        runCatching {
            DisablePatRuntime(this, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); disablePatRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "disable_pat.install_failed", it) }
        runCatching {
            InviteDetailsRuntime(this, host, preferences, hiddenInviter = { it in closeFriendPolicy?.ids().orEmpty() }) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime ->
                runtime.install(host.classLoader)
                inviteDetailsRuntime = runtime
                closeFriendPolicy?.onRefresh(runtime::refreshProfilePages)
            }
        }.onFailure { log(Log.ERROR, TAG, "invite_details.install_failed", it) }
        runCatching {
            MemberTitleRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); memberTitleRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "member_title.install_failed", it) }
        runCatching {
            MomentsPostNotifyRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); momentsNotifyRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "momentsNotifyRuntime.install_failed", it) }
        runCatching {
            MomentsRetentionRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); momentsRetentionRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "momentsRetentionRuntime.install_failed", it) }
        runCatching {
            MomentsDetailedTimeRuntime(this, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); momentsTimeRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "moments_time.install_failed", IllegalStateException(it.javaClass.name)) }
        runCatching {
            MomentsAdsRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); momentsAdsRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "momentsAdsRuntime.install_failed", it) }
        runCatching {
            MomentsFakeLikeRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); momentsFakeRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "momentsFakeRuntime.install_failed", it) }
        runCatching {
            LocalMessageEditRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime ->
                rowRuntime?.let { rows -> runtime.connectTimeRows(rows::messageAt, rows::refreshVisible) }
                runtime.install(host.classLoader)
                rowRuntime?.localTimeFor = runtime::timeFor
                localMessageEditRuntime = runtime
            }
        }.onFailure { log(Log.ERROR, TAG, "localMessageEditRuntime.install_failed", it) }
        runCatching {
            ArticleAdsRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); articleAdsRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "article_ads.install_failed", it) }
        runCatching {
            WeKitPortRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); weKitPortRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "wekit_port.install_failed", it) }
        runCatching {
            AutoVoiceTextRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); autoVoiceTextRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "autoVoiceTextRuntime.install_failed", it) }
        runCatching {
            AutoOriginalImageRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); autoOriginalImageRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "autoOriginalImageRuntime.install_failed", it) }
        runCatching {
            NoTypingStatusRuntime(this, host, preferences) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { runtime -> runtime.install(host.classLoader); noTypingStatusRuntime = runtime }
        }.onFailure { log(Log.ERROR, TAG, "noTypingStatusRuntime.install_failed", it) }
        installPayments(host, store)
        runCatching {
            val pluginRuntime = com.luckycry.plugin.PluginRuntime(this, host, moduleApplicationInfo.sourceDir) { message, error ->
                ModuleRuntimeLogs.recordModuleEvent(message, error); log(if (error == null) Log.INFO else Log.ERROR, TAG, message, error)
            }.also { it.install() }
            HostSettingsScreen.configurePlugins(
                master = { pluginRuntime.masterEnabled() },
                entries = { pluginRuntime.entries().map { entry ->
                    HostSettingsScreen.PluginEntry(entry.id, entry.name, entry.author, entry.version,
                        entry.process, entry.enabled, entry.hasSettings, entry.readme, entry.error, entry.directory)
                } },
                setMaster = { pluginRuntime.setMaster(it) },
                setEnabled = { id, enabled -> pluginRuntime.setEnabled(id, enabled) },
                pick = { activity, callback -> pluginRuntime.pickImport(activity, callback) },
                delete = { pluginRuntime.delete(it) },
                openSettings = { pluginRuntime.openSettings(it) },
                reload = { pluginRuntime.reload() },
                status = { pluginRuntime.status() },
                root = { pluginRuntime.rootPath() })
        }.onFailure { log(Log.ERROR, TAG, "plugin_runtime.install_failed", IllegalStateException(it.javaClass.name)) }
        HostSettingsScreen.configureMoments(
            pick = { activity, initial, include, selected ->
                MomentsContactPicker.show(activity, host.classLoader, initial, include, selected)
            },
            clear = { momentsFakeRuntime?.clearLocalLikes() == true })
    }

    private fun installPayments(host: Application, store: HostSettingsStore) {
        val prefs = store.preferences
        val loader = host.classLoader
        val reporter: (String, Throwable?) -> Unit = { stage, error ->
            // Never forward raw request values or reflection exception messages into host logs.
            log(if (error == null) Log.INFO else Log.ERROR, TAG, stage,
                error?.let { IllegalStateException(it.javaClass.simpleName) })
        }
        paymentDocuments = runCatching {
            com.luckycry.blackearstud.payment.PaymentDocumentPicker80(this,host,loader,reporter).also { it.install() }
        }.onFailure { reporter("payment.documents.unavailable",it) }.getOrNull()
        paymentFavorites=runCatching { com.luckycry.blackearstud.payment.PaymentFavoriteReply80(host,loader,reporter) }
            .onFailure { reporter("payment.favorite.unavailable",it) }.getOrNull()
        val textSender = runCatching { PaymentTextReply80(loader) }.onFailure {
            reporter("payment.reply.unavailable", it)
        }.getOrNull()
        val wishSender = runCatching { com.luckycry.blackearstud.payment.PaymentWishSender80(host,loader) }
            .onFailure { reporter("payment.wish.unavailable",it) }.getOrNull()
        val imageObserver=runCatching {
            val services=com.luckycry.blackearstud.payment.PaymentServices80(loader)
            com.luckycry.blackearstud.payment.PaymentImageResultObserver80(this,loader,
                android.os.Handler(android.os.Looper.getMainLooper()),{ services.account() },reporter)
        }.onFailure { reporter("payment.image_observer.unavailable",it) }.getOrNull()
        val voiceObserver=runCatching {
            val services=com.luckycry.blackearstud.payment.PaymentServices80(loader)
            com.luckycry.blackearstud.payment.PaymentVoiceResultObserver80(this,loader,
                android.os.Handler(android.os.Looper.getMainLooper()),{ services.account() },reporter)
        }.onFailure { reporter("payment.voice_observer.unavailable",it) }.getOrNull()
        val mediaSender = runCatching { com.luckycry.blackearstud.payment.PaymentMediaReply80(host,loader,reporter,imageObserver,voiceObserver) }
            .onFailure { reporter("payment.media.unavailable",it) }.getOrNull()
        paymentFeedback = runCatching {
            PaymentFeedbackRuntime(host, prefs, loader, reporter,
                sendText = textSender?.let { sender -> { talker, text -> sender.send(talker, text) } },
                sendAt = textSender?.let { sender -> { talker, member, text -> sender.sendAt(talker,member,text) } },
                sendWish = wishSender?.let { sender -> { account, id, receive, version, text -> sender.send(account,id,receive,version,text) } },
                sendMedia = mediaSender?.let { sender -> { talker, member, mode, content, account, current ->
                    sender.submit(talker,member,mode,content,account,current)
                } },
                sendImageObserved = mediaSender?.let { sender -> { talker, member, content, account, current, complete ->
                    sender.submitImageObserved(talker,member,content,account,current,complete)
                } },
                sendVoiceObserved = mediaSender?.let { sender -> { talker, member, content, account, current, complete ->
                    sender.submitVoiceObserved(talker,member,content,account,current,complete)
                } })
        }.onFailure { reporter("payment.feedback.unavailable", it) }.getOrNull()
        fun install(feature: String, action: () -> Boolean) {
            val ok = runCatching(action).onFailure { reporter("payment.$feature.install", it) }.getOrDefault(false)
            paymentStates[feature] = if (!ok) "安装未就绪，未启用业务处理" else when(feature) {
                PaymentPreferenceSchema.GIFT -> "实验性：已接入原参考的礼物状态任务；没有最终领取确认，不计为领取成功"
                PaymentPreferenceSchema.FAKE_BALANCE -> "仅本地金额视图；不改账本，不覆盖跨服务零钱通余额参数；未经设备验证"
                else -> "Hook 已安装 · 未经设备行为验证"
            }
        }
        install(PaymentPreferenceSchema.RED_PACKET) {
            PaymentPacketRuntime(this, host, prefs, reporter,
                onResult = { paymentFeedback?.onPacket(it) },
                saveBlockedBindings = { account, previous, next ->
                    val extras = android.os.Bundle().apply { putString("expected",previous); putString("bindings",next) }
                    store.call("blockPaymentGroup", extras = extras,
                        stillCurrent={ account.isNotBlank() && paymentDirectory?.currentAccount()==account }).getBoolean("ok")
                }).also { paymentPacket = it; it.install(loader) }.isReady()
        }
        install(PaymentPreferenceSchema.TRANSFER) {
            PaymentTransferRuntime(this, host, prefs, reporter) { paymentFeedback?.onTransfer(it) }
                .also { paymentTransfer = it; it.install(loader) }.isReady()
        }
        install(PaymentPreferenceSchema.GIFT) {
            PaymentGiftRuntime(this, host, prefs, reporter) { paymentFeedback?.onGift(it) }
                .also { paymentGift = it; it.install(loader) }.isReady()
        }
        install(PaymentPreferenceSchema.FAKE_BALANCE) {
            PaymentBalanceRuntime(this, host, prefs, reporter)
                .also { paymentBalance = it; it.install(loader) }.isReady()
        }
        install(PaymentPreferenceSchema.DETAILS) {
            PaymentDetailsRuntime(this, host, prefs, reporter)
                .also { paymentDetails = it; it.install(loader) }.isReady()
        }
        paymentDirectory = PaymentChatDirectory80(this,host,loader,reporter,
            onGroups = { account, groups -> paymentPacket?.syncGroupBaseline(groups,account) },
            onAdded = { account, group -> paymentPacket?.onChatroomAdded(group,account) }).also { it.install() }
        fun refreshDirectory() {
            paymentDirectory?.setEnabled(prefs.getBoolean(RedPacketSettings.KEY_ENABLE,false) &&
                prefs.getBoolean(RedPacketSettings.KEY_BLOCK_NEW_GROUP_ENABLE,false))
        }
        paymentDirectoryListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == RedPacketSettings.KEY_ENABLE || key == RedPacketSettings.KEY_BLOCK_NEW_GROUP_ENABLE) refreshDirectory()
        }.also { prefs.registerOnSharedPreferenceChangeListener(it) }
        refreshDirectory()
        HostSettingsScreen.configurePayments(
            status = { feature -> paymentStates[feature] },
            pick = { activity, initial, done -> paymentDirectory?.let {
                com.luckycry.blackearstud.ui.PaymentTargetPicker.show(activity,it,initial,done)
            } }, statistics = { feature -> paymentFeedback?.statistics(feature) ?: mapOf(
                "反馈状态" to "反馈模块未初始化；回复、通知及统计不可用，请查看模块日志") },
            pickSound = { activity, done -> paymentDocuments?.pickSound(activity,done) },
            pickMedia = { activity, mode, done -> paymentDocuments?.pickMedia(activity,mode,done) },
            pickFavorite = { activity, done -> paymentFavorites?.let { com.luckycry.blackearstud.ui.PaymentFavoritePicker80.show(activity,it,done) } },
            account = { paymentDirectory?.currentAccount().orEmpty() },
            receiveAccounts = { paymentTransfer?.observedAccountChoices().orEmpty() })
    }

    private fun installLongTextHook(loader: ClassLoader) {
        val owner = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.b0")
        val target = owner.declaredMethods.singleOrNull { method ->
            val types = method.parameterTypes
            method.name == "t" && method.returnType == Void.TYPE && Modifier.isStatic(method.modifiers) &&
                types.size == 6 && types[0] == Integer.TYPE && types[1] == CharSequence::class.java &&
                types[2].name == MM_NEAT_TEXT_VIEW && types[3] == Boolean::class.javaPrimitiveType &&
                types[4].name == "com.tencent.mm.storage.i9" &&
                types[5].name == "com.tencent.mm.ui.chatting.viewitems.j0"
        }?.apply { isAccessible = true } ?: error("8.0.81 b0.t 六参全文折叠入口未匹配")
        val access = textAccess(loader)
        hook(target).setId("blackearstud.chat.unfold").intercept { chain ->
            val result = chain.proceed()
            if (runCatching { preferences?.getBoolean(BlackEarStudSettings.KEY_UNFOLD_LONG_TEXT, false) == true }.getOrDefault(false)) {
                try {
                    val original = chain.args.getOrNull(1) as? CharSequence
                    val view = chain.args.getOrNull(2)
                    if (original != null && view != null) {
                        val visible = access.getText.invoke(view) as? CharSequence
                        val context = access.getContext.invoke(view) as? Context
                        val label = context?.getString(FULL_TEXT_LABEL_ID)
                        if (TextFoldRules.shouldRestore(original, visible, label)) {
                            access.setText.invoke(view, original, access.spannable, null)
                        }
                    }
                } catch (error: Exception) {
                    if (textErrorReported.compareAndSet(false, true)) log(Log.ERROR, TAG, "unfold.restore_failed", error)
                }
            }
            result
        }
        log(Log.INFO, TAG, "unfold.installed")
    }

    private fun textAccess(loader: ClassLoader): TextAccess {
        val base = loader.loadClass("com.tencent.neattextview.textview.view.NeatTextView")
        val view = loader.loadClass(MM_NEAT_TEXT_VIEW)
        val buffer = loader.loadClass("android.widget.TextView" + '$' + "BufferType")
        val getter = base.getDeclaredMethod("a").apply { isAccessible = true }
        check(getter.returnType == CharSequence::class.java)
        val setter = view.methods.singleOrNull { method ->
            val types = method.parameterTypes
            method.name == "c" && method.returnType == Void.TYPE && types.size == 3 &&
                types[0] == CharSequence::class.java && types[1] == buffer && types[2] == java.lang.Boolean::class.java
        }?.apply { isAccessible = true } ?: error("MMNeat7extView.c 三参setter未匹配")
        return TextAccess(getter, setter, view.getMethod("getContext"), buffer.getField("SPANNABLE").get(null))
    }

    private data class TextAccess(val getText: Method, val setText: Method, val getContext: Method, val spannable: Any)

    companion object {
        private const val TAG = "BlackEarStud"
        private const val WECHAT_PACKAGE = "com.tencent.mm"
        private const val MM_NEAT_TEXT_VIEW = "com.tencent.mm.ui.widget.MMNeat7extView"
        private const val FULL_TEXT_LABEL_ID = 0x7f100496
    }
}
