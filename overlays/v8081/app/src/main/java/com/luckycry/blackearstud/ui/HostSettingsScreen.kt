package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import com.luckycry.blackearstud.config.HostSettingsStore
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.view.Gravity
import com.luckycry.blackearstud.xposed.MomentsSwipeDiagnostics
import com.luckycry.blackearstud.xposed.ModuleRuntimeLogs
import com.luckycry.blackearstud.xposed.RuntimeDiagnostics
import com.luckycry.blackearstud.xposed.ThemeMuseRuntime
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.config.FeatureOptions
import com.luckycry.blackearstud.config.MemberTitleOptions
import com.luckycry.blackearstud.config.RecallStyleOptions
import com.luckycry.blackearstud.config.MomentsOptions
import com.luckycry.blackearstud.config.ModuleTheme
import com.luckycry.blackearstud.config.ModuleColorOptions
import com.luckycry.blackearstud.config.ComposerHintOptions
import com.luckycry.blackearstud.config.WechatThemeOptions
import com.luckycry.blackearstud.config.ChatQuickActionOptions
import com.luckycry.blackearstud.config.WebMenuOptions
import com.luckycry.blackearstud.xposed.WechatThemeManager
import com.luckycry.blackearstud.payment.PaymentPreferenceSchema
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Native settings backed by the same process-local repository used by every runtime. */
object HostSettingsScreen {
    private var current = WeakReference<Session>(null)
    @Volatile private var settings: HostSettingsStore? = null
    internal fun configure(store: HostSettingsStore) { settings = store }
    private var paymentStatus: ((String) -> String?)? = null
    private var paymentTargets: ((Activity, List<String>, (List<Pair<String,String>>) -> Unit) -> Unit)? = null
    private var paymentStatistics: ((String) -> Map<String,String>)? = null
    private var paymentSound: ((Activity, (String)->Unit)->Unit)? = null
    private var paymentMedia: ((Activity,Int,(String)->Unit)->Unit)? = null
    private var paymentFavorite: ((Activity,(String)->Unit)->Unit)? = null
    private var paymentAccount: (()->String)? = null
    private var paymentReceiveAccounts: (()->List<Pair<String,String>>)? = null
    internal fun configurePayments(status: (String) -> String?,
        pick: (Activity, List<String>, (List<Pair<String,String>>) -> Unit) -> Unit,
        statistics: (String) -> Map<String,String>,
        pickSound: ((Activity,(String)->Unit)->Unit)? = null,
        pickMedia: ((Activity,Int,(String)->Unit)->Unit)? = null,
        pickFavorite: ((Activity,(String)->Unit)->Unit)? = null,
        account: (()->String)? = null,
        receiveAccounts: (()->List<Pair<String,String>>)? = null) {
        paymentStatus = status; paymentTargets = pick; paymentStatistics = statistics; paymentSound = pickSound; paymentMedia = pickMedia; paymentFavorite = pickFavorite; paymentAccount=account; paymentReceiveAccounts=receiveAccounts
    }
    private var wechatThemes: WechatThemeManager? = null
    private var themeDiagnostics: (() -> String)? = null
    internal fun configureWechatThemes(manager: WechatThemeManager, diagnostics: () -> String = { "主题诊断尚未就绪" }) {
        wechatThemes = manager; themeDiagnostics = diagnostics
    }
    private var pickMomentsUsers: ((Activity, Set<String>, Boolean, (Set<String>) -> Unit) -> Unit)? = null
    private var clearMomentsFake: (() -> Boolean)? = null
    internal fun configureMoments(pick: (Activity, Set<String>, Boolean, (Set<String>) -> Unit) -> Unit, clear: () -> Boolean) {
        pickMomentsUsers = pick; clearMomentsFake = clear
    }
    data class PluginEntry(val id: String, val name: String, val author: String, val version: String,
        val process: String, val enabled: Boolean, val hasSettings: Boolean, val readme: String,
        val error: String?, val directory: String)
    private var pluginMaster: (() -> Boolean)? = null
    private var pluginEntries: (() -> List<PluginEntry>)? = null
    private var pluginSetMaster: ((Boolean) -> Boolean)? = null
    private var pluginSetEnabled: ((String, Boolean) -> Boolean)? = null
    private var pluginPick: ((Activity, (String?) -> Unit) -> Unit)? = null
    private var pluginDelete: ((String) -> Boolean)? = null
    private var pluginOpenSettings: ((String) -> Boolean)? = null
    private var pluginReload: (() -> Unit)? = null
    private var pluginStatus: (() -> String)? = null
    private var pluginRoot: (() -> String)? = null
    internal fun configurePlugins(master: () -> Boolean, entries: () -> List<PluginEntry>,
        setMaster: (Boolean) -> Boolean, setEnabled: (String, Boolean) -> Boolean,
        pick: (Activity, (String?) -> Unit) -> Unit, delete: (String) -> Boolean,
        openSettings: (String) -> Boolean, reload: () -> Unit, status: () -> String, root: () -> String) {
        pluginMaster = master; pluginEntries = entries; pluginSetMaster = setMaster
        pluginSetEnabled = setEnabled; pluginPick = pick; pluginDelete = delete
        pluginOpenSettings = openSettings; pluginReload = reload; pluginStatus = status; pluginRoot = root
    }

    /** Call from the injected WeChat main-thread settings-row click handler. */
    @JvmStatic fun show(activity: Activity) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Host settings must open on main thread" }
        if (activity.isFinishing || activity.isDestroyed) return
        val existing = current.get()
        if (existing?.isShowing() == true) return
        current = WeakReference(Session(activity).also { it.open() })
    }

    private enum class Page(val title: String) {
        HOME("黑耳钉"), PAYMENT("红包转账"), MODULE_LOGS("模块日志"),
        MODULE_ACCENT(ModuleColorForm.Field.ACCENT.title), SWITCH_TRACK(ModuleColorForm.Field.TRACK.title),
        COMPOSER_CAPSULE(ModuleColorForm.Field.COMPOSER_CAPSULE.title),
        COMPOSER_HINT("转文字提示样式"),
        MOMENTS_TIME_COLOR("发布时间颜色"), MOMENTS("朋友圈"), MOMENTS_NOTIFY("朋友圈发布通知"), MOMENTS_RETENTION("朋友圈防撤回"), MOMENTS_FAKE("朋友圈伪集赞"), MOMENTS_SWIPE_MENU("朋友圈左滑菜单"), MOMENTS_ADS("去除朋友圈广告"), LOCAL_MESSAGE_EDIT("修改聊天记录"), CHAT("聊天"), OTHER("其他"), BEAUTY("美化"), GROUP("群聊"), CONTACTS("联系人"), PROFILE_ID("显示好友/群聊 ID"), OPEN_DETAILS("打开详情"), FRIEND_ADDED_TIME("展示添加好友时间"),
        ROUND_AVATAR("圆形头像"), WECHAT_THEME("微信主题"), THEME("主题"), GROUP_HISTORY("历史发言记录"), GROUP_MONITOR("群员监控"), INVITE_DETAILS("邀请详情"), MEMBER_TITLE("群员头衔"),
        CHAT_QUICK_ACTIONS("聊天快捷项"), CHAT_QUICK_ACTIONS_PERSONAL("个人聊天快捷项"), CHAT_QUICK_ACTIONS_GROUP("群聊快捷项"),
        ANTI_RECALL("消息防撤回"), MESSAGE_TIME("消息显示时间"), TIME_OPTIONS("时间显示样式"),
        DISABLE_PAT("禁止拍一拍"), AUTO_VOICE_TEXT("语音自动转文本"), AUTO_ORIGINAL_IMAGE("自动查看原图"), NO_TYPING_STATUS("不发送输入状态"), UNFOLD("阻止消息折叠"), FAKE_CAMERA("模拟相机扫码"), ARTICLE_ADS("屏蔽文章广告"), WEB_MENU("网页菜单排序"), GAMES("自定义骰子猜拳");
        fun parent() = when (this) {
            ANTI_RECALL, MESSAGE_TIME, UNFOLD, DISABLE_PAT, LOCAL_MESSAGE_EDIT, AUTO_VOICE_TEXT, AUTO_ORIGINAL_IMAGE, NO_TYPING_STATUS, CHAT_QUICK_ACTIONS, COMPOSER_HINT -> CHAT
            CHAT_QUICK_ACTIONS_PERSONAL, CHAT_QUICK_ACTIONS_GROUP -> CHAT_QUICK_ACTIONS
            MODULE_ACCENT, SWITCH_TRACK -> HOME
            MODULE_LOGS -> HOME
            COMPOSER_CAPSULE -> BEAUTY
            MOMENTS_TIME_COLOR -> MOMENTS
            TIME_OPTIONS -> MESSAGE_TIME
            FAKE_CAMERA, GAMES, ARTICLE_ADS, WEB_MENU -> OTHER
            ROUND_AVATAR, WECHAT_THEME -> BEAUTY
            THEME -> BEAUTY
            GROUP_HISTORY, GROUP_MONITOR, INVITE_DETAILS, MEMBER_TITLE -> GROUP
            PROFILE_ID, OPEN_DETAILS, FRIEND_ADDED_TIME -> CONTACTS
            MOMENTS_NOTIFY, MOMENTS_RETENTION, MOMENTS_FAKE, MOMENTS_SWIPE_MENU, MOMENTS_ADS -> MOMENTS
            CHAT, OTHER, BEAUTY, GROUP, CONTACTS, MOMENTS, PAYMENT -> HOME
            HOME -> HOME
        }
    }

    /** A response contains only framework Bundle primitives, never host/module objects. */
    private data class State(
        val ready: Boolean = false, val saving: Boolean = false,
        val unfold: Boolean = false, val games: Boolean = false,
        val dice: Int = 1, val rps: Int = 1, val mode: String = "fixed",
        val diceSequence: String = "123456", val rpsSequence: String = "123",
        val features: FeatureOptions = FeatureOptions(),
        val titles: MemberTitleOptions = MemberTitleOptions(),
        val moments: MomentsOptions = MomentsOptions(),
        val recallStyle: RecallStyleOptions = RecallStyleOptions(),
        val moduleTheme: String = ModuleTheme.DEFAULT,
        val wechatThemeEnabled: Boolean = false,
        val liquidBottomBar: Boolean = false,
        val liquidRefraction: Boolean = false,
        val chatQuickBar: Boolean = false,
        val webMenuJdFirst: Boolean = false,
        val webMenuCopyFirst: Boolean = false,
        val browserJdFirst: Boolean = false,
        val colors: ModuleColorOptions = ModuleColorOptions(),
        val momentsDetailedTime: Boolean = false,
        val momentsTimeLight: String = "#737373",
        val momentsTimeDark: String = "#AAAAAA",
        val personalQuickActions: String = ChatQuickActionOptions.encode(ChatQuickActionOptions.default(ChatQuickActionOptions.Kind.PERSONAL)),
        val groupQuickActions: String = ChatQuickActionOptions.encode(ChatQuickActionOptions.default(ChatQuickActionOptions.Kind.GROUP)),
        val momentsSwipeMenu: Boolean = false,
        val deleteConversationKeepHistory: Boolean = false,
        val moduleNavGlass: Boolean = false,
        val composerHintEnabled: Boolean = false,
        val composerHint: ComposerHintOptions = ComposerHintOptions()
    ) {
        companion object {
            fun read(bundle: Bundle) = State(
                bundle.getBoolean("serviceReady"), bundle.getBoolean("saving"),
                bundle.getBoolean("unfoldLongText"), bundle.getBoolean("gameEmojiEnabled"),
                bundle.getInt("diceResult", 1).coerceIn(1, 6), bundle.getInt("rpsResult", 1).coerceIn(1, 3),
                bundle.getString("gameMode", "fixed") ?: "fixed",
                bundle.getString("diceSequence", "123456") ?: "123456",
                bundle.getString("rpsSequence", "123") ?: "123",
                runCatching { FeatureOptions.fromBundle(bundle) }.getOrDefault(FeatureOptions()),
                runCatching { MemberTitleOptions.fromBundle(bundle) }.getOrDefault(MemberTitleOptions()),
                runCatching { MomentsOptions.fromBundle(bundle) }.getOrDefault(MomentsOptions()),
                runCatching { RecallStyleOptions.fromBundle(bundle) }.getOrDefault(RecallStyleOptions()),
                (bundle.getString(ModuleTheme.KEY) ?: ModuleTheme.DEFAULT).takeIf(ModuleTheme::isValid) ?: ModuleTheme.DEFAULT,
                bundle.getBoolean(WechatThemeOptions.KEY_ENABLED, false),
                bundle.getBoolean(WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR, false),
                bundle.getBoolean(WechatThemeOptions.KEY_LIQUID_REFRACTION, false),
                 bundle.getBoolean(WechatThemeOptions.KEY_CHAT_QUICK_BAR, false),
                bundle.getBoolean(WebMenuOptions.KEY_JD_FIRST, false),
                bundle.getBoolean(WebMenuOptions.KEY_COPY_FIRST, false),
                bundle.getBoolean(WebMenuOptions.KEY_BROWSER_JD_FIRST, false),
                runCatching { ModuleColorOptions.fromBundle(bundle).normalized() }.getOrNull()
                    ?: ModuleColorOptions(ModuleTheme.option(bundle.getString(ModuleTheme.KEY) ?: ModuleTheme.DEFAULT).lightAccent,
                        ModuleTheme.option(bundle.getString(ModuleTheme.KEY) ?: ModuleTheme.DEFAULT).lightAccent),
                bundle.getBoolean("moments_detailed_time_enabled", false),
                bundle.getString("moments_time_light_color")?.let(ModuleColorOptions::normalizeColor) ?: "#737373",
                bundle.getString("moments_time_dark_color")?.let(ModuleColorOptions::normalizeColor) ?: "#AAAAAA",
                ChatQuickActionOptions.encode(ChatQuickActionOptions.read(ChatQuickActionOptions.Kind.PERSONAL,
                    bundle.getString(ChatQuickActionOptions.KEY_PERSONAL))),
                ChatQuickActionOptions.encode(ChatQuickActionOptions.read(ChatQuickActionOptions.Kind.GROUP,
                    bundle.getString(ChatQuickActionOptions.KEY_GROUP))),
                bundle.getBoolean(MomentsOptions.KEY_FAKE_SWIPE_MENU, false),
                bundle.getBoolean(HostSettingsStore.KEY_DELETE_CONVERSATION_KEEP_HISTORY, false),
                bundle.getBoolean(ModuleColorOptions.KEY_NAV_GLASS, false),
                bundle.getBoolean(ComposerHintOptions.KEY_ENABLED, false),
                runCatching { ComposerHintOptions.fromBundle(bundle).normalized() }.getOrNull() ?: ComposerHintOptions())
        }
    }

    private class Session(activity: Activity) {
        private val owner = WeakReference(activity)
        private val app = activity.application
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var dialog: Dialog? = null
        private var picker: AlertDialog? = null
        private var content: LinearLayout? = null
        private var scrollView: ScrollView? = null
        private var backgroundRoot: FrameLayout? = null
        private val pageScroll = mutableMapOf<Page, Int>()
        private var renderedPage: Page? = null
        private var scrollRestore: ViewTreeObserver.OnPreDrawListener? = null
        private var renderGeneration = 0L
        private var homeNavigation: LinearLayout? = null
        private var homeTab = 0
        private var homeQuery = ""
        private var page = Page.HOME
        private var timeDraft: TimeOptionsForm.Draft? = null
        private var titleDraft: MemberTitleForm.Draft? = null
        private var recallDraft: RecallStyleForm.Draft? = null
        private val momentsDrafts = mutableMapOf<MomentsForm.Section, MomentsForm.Draft>()
        private var state = State()
        private var busy = false
        private var styleSaving = false
        private var uiStyle = ModuleUiStyle.read(app)
        private var failureCode: String? = null
        private var migrationNotice: String? = null
        private var moduleColorDraft: ModuleColorForm.Draft? = null
        private var composerHintDraft: ComposerHintForm.Draft? = null
        private var momentsTimeLightDraft: String? = null
        private var momentsTimeDarkDraft: String? = null
        private var chatQuickActionsDraft: ChatQuickActionOptions.Draft? = null
        private var closed = false
        private var themePickerGeneration = 0L
        private var themeMuseListener: Any? = null
        private var themeMusePicker: AlertDialog? = null
        private var themeMusePreviewPending = false
        private var themeMuseImportBaseline = ""
        private var lifecycle: Application.ActivityLifecycleCallbacks? = null
        private val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        private val styleTokens get() = ModuleUiStyle.tokens(uiStyle, night)
        private val background get(): Int = styleTokens.background
        private val surface get(): Int = styleTokens.surface
        private val ink get(): Int = styleTokens.ink
        private val secondary get(): Int = styleTokens.secondary
        private val border get(): Int = styleTokens.border
        private val baseAccent get() = Color.parseColor(state.colors.accent)
        private val accent get(): Int {
            val raw = baseAccent
            val luminance = (Color.red(raw) * 0.299f + Color.green(raw) * 0.587f + Color.blue(raw) * 0.114f) / 255f
            if (night || luminance <= .72f) return raw
            val hsv = FloatArray(3)
            Color.colorToHSV(raw, hsv)
            hsv[1] = maxOf(hsv[1], .72f)
            hsv[2] = minOf(hsv[2], .78f)
            return Color.HSVToColor(hsv)
        }
        private val switchTrack get() = Color.parseColor(state.colors.track)
        private val selectedSurface get(): Int {
            val raw = baseAccent
            val luminance = (Color.red(raw) * 0.299f + Color.green(raw) * 0.587f + Color.blue(raw) * 0.114f) / 255f
            if (!night && luminance >= .75f) return raw
            val amount = when {
                night -> .24f
                else -> .11f
            }
            fun blend(base: Int, value: Int) = (base * (1f - amount) + value * amount + .5f).toInt()
            return Color.rgb(blend(Color.red(surface), Color.red(raw)),
                blend(Color.green(surface), Color.green(raw)), blend(Color.blue(surface), Color.blue(raw)))
        }
        private val editable get() = state.ready && !state.saving && !busy && !styleSaving
        private val styleEditable get() = !closed && !state.saving && !busy && !styleSaving
        fun isShowing() = dialog?.isShowing == true

        fun open() {
            val activity = owner.get() ?: return close()
            try {
                val theme = if (night) android.R.style.Theme_DeviceDefault_NoActionBar else android.R.style.Theme_DeviceDefault_Light_NoActionBar
                val windowDialog = Dialog(activity, theme)
                val scroll = ScrollView(activity).apply { isFillViewport = true; setBackgroundColor(this@Session.background); fitsSystemWindows = false }
                content = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), dp(20), dp(20), dp(24))
                }
                scrollView = scroll
                scroll.addView(content, LinearLayout.LayoutParams(-1, -2))
                val frame = FrameLayout(activity).apply { setBackgroundColor(this@Session.background) }
                backgroundRoot = frame
                frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
                homeNavigation = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL; elevation = 0f
                    background = rounded()
                }.also { bar ->
                    frame.addView(bar, FrameLayout.LayoutParams(-1, dp(64), Gravity.BOTTOM).apply {
                        setMargins(dp(24), 0, dp(24), dp(12))
                    })
                }
                windowDialog.setContentView(frame)
                windowDialog.setOnKeyListener { _, code, event ->
                    if (code == KeyEvent.KEYCODE_BACK) {
                        if (event.action == KeyEvent.ACTION_UP) back()
                        true
                    } else false
                }
                windowDialog.setOnDismissListener { close() }
                dialog = windowDialog
                val weak = WeakReference(this)
                lifecycle = object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityDestroyed(activity: Activity) {
                        val session = weak.get() ?: return
                        if (session.owner.get() === activity) session.close()
                    }
                    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
                    override fun onActivityStarted(activity: Activity) = Unit
                    override fun onActivityResumed(activity: Activity) = Unit
                    override fun onActivityPaused(activity: Activity) = Unit
                    override fun onActivityStopped(activity: Activity) = Unit
                    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
                }.also { app.registerActivityLifecycleCallbacks(it) }
                windowDialog.show()
                windowDialog.window?.apply {
                    setLayout(-1, -1)
                    if (Build.VERSION.SDK_INT >= 30) setDecorFitsSystemWindows(true)
                    @Suppress("DEPRECATION")
                    statusBarColor = background
                    @Suppress("DEPRECATION")
                    navigationBarColor = background
                    setBackgroundDrawableResource(android.R.color.transparent)
                    setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                    @Suppress("DEPRECATION")
                    decorView.systemUiVisibility = if (night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
                request("getSnapshot")
            } catch (_: Exception) {
                Toast.makeText(app, "黑耳钉设置页面打开失败，请查看模块入口日志", Toast.LENGTH_SHORT).show()
                close()
            }
        }

        private fun close() {
            if (closed) return
            closed = true
            detachThemeMuse()
            scope.cancel()
            themeMusePicker?.setOnDismissListener(null)
            runCatching { themeMusePicker?.dismiss() }
            themeMusePicker = null
            picker?.setOnDismissListener(null)
            runCatching { picker?.dismiss() }
            picker = null
            lifecycle?.let { runCatching { app.unregisterActivityLifecycleCallbacks(it) } }
            lifecycle = null
            dialog?.setOnKeyListener(null)
            dialog?.setOnDismissListener(null)
            cancelScrollRestore()
            scrollView = null; renderedPage = null; pageScroll.clear()
            backgroundRoot = null
            content?.removeAllViews()
            content = null
            homeNavigation?.removeAllViews(); homeNavigation = null
            runCatching { dialog?.dismiss() }
            dialog = null
            owner.clear()
            if (current.get() === this) current.clear()
        }

        private fun back() { if (page == Page.HOME) close() else navigate(page.parent()) }
        private fun navigate(target: Page) {
            if (page != target) {
                chatQuickActionsDraft = null
                moduleColorDraft = null
            }
            page = target
            render()
        }

        private fun cancelScrollRestore() {
            val observer = scrollView?.viewTreeObserver
            scrollRestore?.let { if (observer?.isAlive == true) observer.removeOnPreDrawListener(it) }
            scrollRestore = null
        }
        private fun restorePageScroll() {
            val scroll = scrollView ?: return
            val expectedPage = page; val generation = ++renderGeneration
            val target = pageScroll[expectedPage] ?: 0
            val observer = scroll.viewTreeObserver
            if (!observer.isAlive) return
            val listener = object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (observer.isAlive) observer.removeOnPreDrawListener(this)
                    if (scrollRestore !== this) return true
                    scrollRestore = null
                    if (!closed && page == expectedPage && generation == renderGeneration && scrollView === scroll) {
                        scroll.scrollTo(0, target)
                    }
                    return true
                }
            }
            scrollRestore = listener
            observer.addOnPreDrawListener(listener)
        }
        private fun render() {
            val root = content ?: return
            val activity = owner.get() ?: return close()
            if (closed || activity.isFinishing || activity.isDestroyed) return close()
            if (page != Page.THEME) detachThemeMuse()
            // Save the page actually on screen, not the destination; don't overwrite a pending restore
            // with the transient 0 produced by removeAllViews or a background settings completion.
            if (scrollRestore == null) renderedPage?.let { previous ->
                scrollView?.let { pageScroll[previous] = it.scrollY.coerceAtLeast(0) }
            }
            val navigating = renderedPage != page
            cancelScrollRestore(); renderedPage = page
            if (navigating) { root.isFocusableInTouchMode = true; root.requestFocus() }
            CapsuleSwitch.moduleTrackColor = switchTrack
            CapsuleSwitch.moduleStyle = uiStyle
            CapsuleSwitch.moduleNight = night
            SettingsHome.moduleStyle = uiStyle
            backgroundRoot?.setBackgroundColor(background)
            scrollView?.setBackgroundColor(background)
            @Suppress("DEPRECATION")
            dialog?.window?.apply { statusBarColor = this@Session.background; navigationBarColor = this@Session.background }
            root.removeAllViews()
            homeNavigation?.visibility = if (page == Page.HOME) View.VISIBLE else View.GONE
            root.setPadding(dp(12), if (page == Page.HOME) 0 else dp(12), dp(12), dp(if (page == Page.HOME) 88 else 28))
            if (page == Page.HOME) { renderHome(activity, root); restorePageScroll(); return }
            val header = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            header.addView(SettingsIcon(activity, SettingsIcon.Kind.BACK, accent), LinearLayout.LayoutParams(dp(20), dp(24)))
            header.addView(text("返回", 16, accent))
            header.setPadding(dp(12), dp(8), dp(12), dp(8)); header.setOnClickListener { back() }
            root.addView(header)
            root.addView(text(page.title, styleTokens.titleSp, ink).apply { setPadding(dp(16), dp(12), dp(16), dp(18)) })
            if (failureCode != null) {
                note("本机设置读写失败：$failureCode。未保存的更改不会当作成功。")
                button("重新读取", !busy) { request("getSnapshot") }
            }
            when (page) {
                Page.HOME -> Unit
                Page.PAYMENT -> paymentCategory()
                Page.MODULE_LOGS -> moduleLogsPage()
                Page.MODULE_ACCENT -> colorEditor(ModuleColorForm.Field.ACCENT, state.colors.accent)
                Page.SWITCH_TRACK -> colorEditor(ModuleColorForm.Field.TRACK, state.colors.track)
                Page.COMPOSER_CAPSULE -> colorEditor(ModuleColorForm.Field.COMPOSER_CAPSULE, state.colors.composerCapsule)
                Page.COMPOSER_HINT -> composerHintEditor()
                Page.MOMENTS_TIME_COLOR -> momentsTimeColors()
                Page.MOMENTS -> momentsSwitches()
                Page.MOMENTS_NOTIFY -> momentsPage(MomentsForm.Section.NOTIFY, state.features.momentsNotify, FeatureOptions.KEY_MOMENTS_NOTIFY)
                Page.MOMENTS_RETENTION -> momentsPage(MomentsForm.Section.RETENTION, state.features.momentsRetention, FeatureOptions.KEY_MOMENTS_RETENTION)
                Page.MOMENTS_FAKE -> momentsPage(MomentsForm.Section.FAKE_LIKE, state.features.momentsFakeLike, FeatureOptions.KEY_MOMENTS_FAKE_LIKE)
                Page.MOMENTS_SWIPE_MENU -> {
                    toggle("左滑打开赞/评论菜单", state.momentsSwipeMenu, MomentsOptions.KEY_FAKE_SWIPE_MENU)
                    note("在普通动态内容区内向左滑，转发到该动态“…”按钮原有的点击回调以打开微信原生赞/评论菜单；竖向拖动继续滚动，不会直接点赞。开关即时保存，与伪集赞开关和选项分开。")
                    note("本机诊断（自安装起累计，含微信重启前本次进程）：" + MomentsSwipeDiagnostics.summary())
                    button("刷新诊断", !busy) { render() }
                }
                Page.MOMENTS_ADS -> momentsPage(MomentsForm.Section.ADS, state.features.momentsAds, FeatureOptions.KEY_MOMENTS_ADS)
                Page.LOCAL_MESSAGE_EDIT -> {
                    toggle("修改聊天记录", state.features.localMessageEdit, FeatureOptions.KEY_LOCAL_MESSAGE_EDIT)
                    note("长按已支持的文字或引用消息后修改本机文字展示，可恢复原文；不会同步对方、改变真实支付金额或收款状态。保存前需要确认。")
                }
                Page.CONTACTS -> contactsSwitches()
                Page.OPEN_DETAILS -> {
                    toggle("打开详情", state.features.openDetails, FeatureOptions.KEY_OPEN_DETAILS)
                    note("在微信首页＋菜单加入“打开详情”。输入好友 ID 打开原生资料页，以 @chatroom 结尾的群 ID 打开群聊信息页。不绕过好友或群权限。开启后重启微信生效。")
                }
                Page.FRIEND_ADDED_TIME -> {
                    toggle("展示添加好友时间", state.features.friendAddedTime, FeatureOptions.KEY_FRIEND_ADDED_TIME)
                    note("显示微信本机记录的时间，精确到秒；没有有效记录时显示未知。")
                }
                Page.PROFILE_ID -> {
                    toggle("显示好友/群聊 ID", state.features.profileId, FeatureOptions.KEY_PROFILE_ID)
                    note("在好友与普通群聊资料页显示真实微信内部 ID，点击对应条目复制。只在本机显示，不更改微信号、昵称或资料。")
                }
                Page.BEAUTY -> beautySwitches()
                Page.WECHAT_THEME -> wechatThemePage()
                Page.THEME -> themeMusePage()
                Page.GROUP -> groupSwitches()
                Page.MEMBER_TITLE -> {
                    toggle("群员头衔", state.features.memberTitle, FeatureOptions.KEY_MEMBER_TITLE)
                    val draft = titleDraft ?: MemberTitleForm.Draft(state.titles).also { titleDraft = it }
                    MemberTitleForm.build(activity, root, draft, editable, ink, secondary, accent, surface,
                        onSave = { options -> request("setMemberTitleOptions", options) },
                        onBack = { navigate(Page.GROUP) })
                }
                Page.INVITE_DETAILS -> {
                    toggle("邀请详情", state.features.inviteDetails, FeatureOptions.KEY_INVITE_DETAILS)
                    note("识别本机收到且含明确邀请关系的进群通知，显示邀请者与被邀请者 wxid，可点击查看资料。仅添加本地提醒，不向群发送。")
                    note("累计为当前微信账号在本群开启后实际识别并保留的邀请次数，不代表完整历史。无法确认邀请关系时不猜。")
                }
                Page.GROUP_MONITOR -> {
                    toggle("群员监控", state.features.groupMonitor, FeatureOptions.KEY_GROUP_MONITOR)
                    note("观察本机收到的完整群成员更新，成员离开或群昵称变化时在本机聊天页添加提醒，点击成员 ID 查看资料。不会向群里发送消息。")
                    note("首次只建立基线，关闭期间和重启前的变化不追溯；不完整成员数据不作退群判断。微信未同步到本机的变化无法提醒。")
                }
                Page.ROUND_AVATAR -> {
                    toggle("圆形头像", state.features.roundAvatar, FeatureOptions.KEY_ROUND_AVATAR)
                    note("对已确认的头像专用绘制路径强制圆形显示，包括联系人、公众号和使用这些路径的页面；不修改原图或把聊天媒体统一裁圆。不同页面仍需逐项验收。")
                }
                Page.GROUP_HISTORY -> {
                    toggle("历史发言记录", state.features.groupHistory, FeatureOptions.KEY_GROUP_HISTORY)
                    note("从群聊进入成员资料页后显示历史发言入口，使用微信本机已有聊天记录。不会联网获取已删除或未同步的消息。保存后重启微信生效。")
                }
                Page.CHAT -> chatSwitches()
                Page.CHAT_QUICK_ACTIONS -> {
                    toggle("聊天快捷栏", state.chatQuickBar, WechatThemeOptions.KEY_CHAT_QUICK_BAR)
                    row("个人聊天", "独立勾选项目、调整顺序", editable) { navigate(Page.CHAT_QUICK_ACTIONS_PERSONAL) }
                    row("群聊", "独立勾选项目、调整顺序；MultiTalk 群聊语音可选", editable) { navigate(Page.CHAT_QUICK_ACTIONS_GROUP) }
                    note("仅影响黑耳钉自有快捷栏，不重排微信原生＋菜单。修改后即时更新；关闭快捷栏不会删除已保存顺序。")
                }
                Page.CHAT_QUICK_ACTIONS_PERSONAL -> chatQuickActionEditor(ChatQuickActionOptions.Kind.PERSONAL)
                Page.CHAT_QUICK_ACTIONS_GROUP -> chatQuickActionEditor(ChatQuickActionOptions.Kind.GROUP)
                Page.AUTO_VOICE_TEXT -> {
                    toggle("语音自动转文本", state.features.autoVoiceText, FeatureOptions.KEY_AUTO_VOICE_TEXT)
                    note("在已支持的聊天语音入口请求微信原生转文字；识别成功后使用原生气泡下方的展开区域，不自动播放或转发。转换可能需要网络，结果由微信返回，不会立即编造文字；未就绪或已转换的语音不重复请求。")
                }
                Page.AUTO_ORIGINAL_IMAGE -> {
                    toggle("自动查看原图", state.features.autoOriginalImage, FeatureOptions.KEY_AUTO_ORIGINAL_IMAGE)
                    note("打开聊天图片查看器时自动请求可用原图，可能增加移动网络流量。不会在后台批量下载，不绕过原生不可用、权限或流量确认。")
                }
                Page.NO_TYPING_STATUS -> {
                    toggle("不发送输入状态", state.features.noTypingStatus, FeatureOptions.KEY_NO_TYPING_STATUS)
                    note("只阻止本机正在输入状态上报，不影响输入框、语音或正常消息发送。")
                }
                Page.DISABLE_PAT -> {
                    toggle("禁止拍一拍", state.features.disablePat, FeatureOptions.KEY_DISABLE_PAT)
                    note("双击聊天头像时不触发发送拍一拍；不更改正常单击查看资料或原有长按行为。开启后请重启微信验证。")
                }
                Page.OTHER -> otherSwitches()
                Page.WEB_MENU -> {
                    toggle("网页外部应用栏京东置首", state.webMenuJdFirst, WebMenuOptions.KEY_JD_FIRST)
                    note("只提升微信内置网页横向外部应用栏中的京东；浏览器选择网格由下方独立开关控制。仅移动已存在的京东项，不新增应用，不改联系人、网页购物栏或系统默认浏览器。")
                    toggle("复制链接置于最前", state.webMenuCopyFirst, WebMenuOptions.KEY_COPY_FIRST)
                    note("只调整网页底部 H5 操作栏：提升微信固定内建的复制链接项，保留页面提供的动态功能和微信原生点击回调。")
                    toggle("浏览器选择网格京东置首", state.browserJdFirst, WebMenuOptions.KEY_BROWSER_JD_FIRST)
                    note("只提升“选择浏览器打开”四列应用网格中的京东，与网页外部应用栏开关独立。升级后默认沿用原京东置首设置；保存本开关后独立生效。")
                    note("本版提供京东置首，不提供应用网格的全部自定义排序。点击仍交给微信原生处理，系统“启动应用”确认保持不变。修改后需完全结束微信全部进程再重开；关闭后同样重启恢复微信默认顺序。")
                }
                Page.ARTICLE_ADS -> {
                    toggle("屏蔽文章广告", state.features.articleAds, FeatureOptions.KEY_ARTICLE_ADS)
                    note("在已核实的公众号文章广告响应进入页面前过滤广告槽位；不全局清空文章内容或其他请求。开启后重启微信验证。")
                }
                Page.UNFOLD -> {
                    toggle("阻止消息折叠", state.unfold, "unfold_long_text_enabled")
                    note("在本机聊天气泡直接显示完整长文本；不改写消息正文，也不影响对方显示。")
                }
                Page.ANTI_RECALL -> antiRecall()
                Page.MESSAGE_TIME -> messageTime()
                Page.TIME_OPTIONS -> {
                    val draft = timeDraft ?: TimeOptionsForm.Draft(state.features).also { timeDraft = it }
                    TimeOptionsForm.build(activity, root, draft, editable, ink, secondary, accent, surface,
                        onSave = { options -> request("setTimeOptions", options) },
                        onBack = { navigate(Page.MESSAGE_TIME) })
                }
                Page.FAKE_CAMERA -> fakeCamera()
                Page.GAMES -> games()
            }
            restorePageScroll()
        }

        private fun colorEditor(field: ModuleColorForm.Field, initial: String) {
            val activity = owner.get() ?: return
            val root = content ?: return
            val draft = moduleColorDraft?.takeIf { it.field == field }
                ?: ModuleColorForm.Draft(field, initial).also { moduleColorDraft = it }
            fun current() = !closed && editable && moduleColorDraft === draft
            ModuleColorForm.build(activity, root, field, draft, editable, ink, secondary, accent, surface,
                onSave = {
                    if (current()) request("setModuleColors", it)
                },
                onCancel = { if (current()) back() })
        }

        private fun renderHome(activity: Activity, root: LinearLayout) {
            val navigation = homeNavigation ?: return
            val categories = listOf(SettingsHome.Entry("联系人", "3 项功能", "CONTACTS"), SettingsHome.Entry("聊天", "11 项功能", "CHAT"), SettingsHome.Entry("群聊", "4 项功能", "GROUP"),
                SettingsHome.Entry("朋友圈", "6 项功能", "MOMENTS"), SettingsHome.Entry("红包转账", "5 项功能", "PAYMENT"), SettingsHome.Entry("美化", "5 项功能", "BEAUTY"), SettingsHome.Entry("其他", "4 项功能", "OTHER"))
            val features = listOf("阻止消息折叠" to Page.UNFOLD, "只删会话不删记录" to Page.CHAT, "自定义转文字提示" to Page.COMPOSER_HINT, "消息防撤回" to Page.ANTI_RECALL,
                "消息显示时间" to Page.MESSAGE_TIME, "禁止拍一拍" to Page.DISABLE_PAT, "修改聊天记录" to Page.LOCAL_MESSAGE_EDIT, "语音自动转文本" to Page.AUTO_VOICE_TEXT, "自动查看原图" to Page.AUTO_ORIGINAL_IMAGE, "不发送输入状态" to Page.NO_TYPING_STATUS, "聊天快捷项" to Page.CHAT_QUICK_ACTIONS,
                "朋友圈发布通知" to Page.MOMENTS_NOTIFY, "朋友圈防撤回" to Page.MOMENTS_RETENTION, "朋友圈伪集赞" to Page.MOMENTS_FAKE, "朋友圈左滑菜单" to Page.MOMENTS_SWIPE_MENU, "去除朋友圈广告" to Page.MOMENTS_ADS, "自定义骰子猜拳" to Page.GAMES,
                "模拟相机扫码" to Page.FAKE_CAMERA, "屏蔽文章广告" to Page.ARTICLE_ADS, "网页菜单排序" to Page.WEB_MENU, "复制链接置于最前" to Page.WEB_MENU, "网页外部应用栏京东置首" to Page.WEB_MENU, "用京东打开置于最前" to Page.WEB_MENU, "浏览器选择网格京东置首" to Page.WEB_MENU, "圆形头像" to Page.ROUND_AVATAR, "themeMuse 主题" to Page.THEME, "历史发言记录" to Page.GROUP_HISTORY, "群员监控" to Page.GROUP_MONITOR, "邀请详情" to Page.INVITE_DETAILS, "群员头衔" to Page.MEMBER_TITLE, "显示好友/群聊 ID" to Page.PROFILE_ID, "打开详情" to Page.OPEN_DETAILS, "展示添加好友时间" to Page.FRIEND_ADDED_TIME)
                .map { SettingsHome.Entry(it.first, "点击进入设置", it.second.name) } +
                paymentEntries().map {
                    SettingsHome.Entry(it.first, "红包转账 · 点击进入设置", "PAYMENT:${it.second}")
                }
            SettingsHome.build(activity, root, navigation, homeQuery, homeTab, night, categories, features,
                onQuery = { homeQuery = it },
                onEntry = { id ->
                    if (id.startsWith("PAYMENT:")) showPayment(id.removePrefix("PAYMENT:"))
                    else Page.entries.firstOrNull { it.name == id }?.let(::navigate)
                },
                onTab = { index -> homeTab = index; render() },
                accentOverride = accent, selectedOverride = selectedSurface, versionLabel = "1.0.8",
                bottomGlass = state.moduleNavGlass)
            when (homeTab) {
                1 -> pluginPage()
                2 -> {
                    note("黑耳钉 1.0.8 · libxposed API 102\n微信 8.0.80 / 8.0.81 · 3220 / ARM64")
                    note("设置直接保存在当前微信的数据目录，各分身独立，不需要连接模块 App。")
                    row("界面风格", if (styleSaving) "正在保存…" else uiStyle.label, styleEditable) { chooseUiStyle() }
                    row(Page.MODULE_ACCENT.title, state.colors.accent, editable) { navigate(Page.MODULE_ACCENT) }
                    row(Page.SWITCH_TRACK.title, state.colors.track, editable) { navigate(Page.SWITCH_TRACK) }
                    toggle("底部液态玻璃", state.moduleNavGlass, ModuleColorOptions.KEY_NAV_GLASS)
                    if (failureCode != null) note("本机设置状态：$failureCode")
                    if (migrationNotice != null) note("旧版设置未能导入，可直接在本页重新设置。旧数据未删除。")
                    row("运行状态", RuntimeDiagnostics.summary()) { render() }
                    row("模块日志", ModuleRuntimeLogs.summary()) { navigate(Page.MODULE_LOGS) }
                    button("返回微信设置", true) { close() }
                }
            }
        }

        private fun pluginPage() {
            val activity = owner.get() ?: return
            val master = runCatching { pluginMaster?.invoke() ?: false }.getOrDefault(false)
            pluginSwitch("启用脚本插件", master,
                "插件总开关，默认关闭。开启后加载已启用插件；只运行在微信主进程。") { checked ->
                if (!closed) {
                    if (pluginSetMaster?.invoke(checked) != true) toast("插件开关保存失败")
                    render()
                }
            }
            note("支持 Hchat / WA 风格脚本：插件目录下每个文件夹包含 main.java，可选 info.prop、README.md、config.prop。本版提供生命周期、配置、日志、toast、反射与 Hook API、onHandleMsg 消息监听及 onClickSendBtn 发送按钮拦截；Hchat 的全部联系人/发送等 API 尚未完整兼容，导入的脚本需自行确认所用接口。")
            val status = runCatching { pluginStatus?.invoke() }.getOrNull()
            if (!status.isNullOrBlank()) note(status)
            val entries = runCatching { pluginEntries?.invoke() }.getOrNull().orEmpty()
            if (entries.isEmpty()) {
                note("还没有脚本插件。")
            } else {
                for (item in entries) pluginEntryRow(item)
            }
            val directory = runCatching { pluginRoot?.invoke() }.getOrNull()
            if (!directory.isNullOrBlank()) note("插件目录：$directory\n旧版 Hchat/脚本插件 会在首次读取时尝试迁移到本目录；迁移失败时保留并继续支持旧路径。")
            button("导入插件（main.java / ZIP）", !closed) {
                val pick = pluginPick ?: return@button
                if (closed) return@button
                pick(activity) { message ->
                    if (!closed) {
                        toast(message ?: "插件导入成功")
                        render()
                    }
                }
            }
            button("刷新插件", !closed) {
                if (closed) return@button
                runCatching { pluginReload?.invoke() }
                toast("正在重新加载插件")
                render()
            }
            if (!master) note("插件总开关未开启，已启用插件不会加载或执行。")
        }

        private fun pluginSwitch(title: String, checked: Boolean, description: String, onChange: (Boolean) -> Unit) {
            val activity = owner.get() ?: return
            val entry = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(styleTokens.rowVerticalDp), dp(12), dp(styleTokens.rowVerticalDp))
                minimumHeight = dp(styleTokens.rowHeightDp); background = rounded()
            }
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, styleTokens.rowTitleSp, ink).apply { setPadding(0, 0, 0, 0) })
                addView(text(description, 14, secondary).apply { setPadding(0, dp(4), 0, 0) })
            }
            entry.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
            entry.addView(CapsuleSwitch(activity).apply {
                onColor = switchTrack; setConfirmedChecked(checked); isEnabled = !closed
                contentDescription = title
                onToggle = { value -> if (!closed) onChange(value) }
            }, LinearLayout.LayoutParams(dp(56), dp(48)))
            content?.addView(entry, params())
        }

        private fun pluginEntryRow(item: PluginEntry) {
            val activity = owner.get() ?: return
            val entry = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(styleTokens.rowVerticalDp), dp(12), dp(styleTokens.rowVerticalDp))
                minimumHeight = dp(styleTokens.rowHeightDp); background = rounded()
            }
            val title = item.name + if (item.version.isNotBlank()) "  v${item.version}" else ""
            val summaryParts = ArrayList<String>()
            if (item.author.isNotBlank()) summaryParts += item.author
            if (item.process.isNotBlank() && item.process != "main") summaryParts += "process=${item.process}"
            summaryParts += if (item.enabled) "已启用" else "已关闭"
            if (!item.error.isNullOrBlank()) summaryParts += "错误：${item.error.take(120)}"
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, styleTokens.rowTitleSp, ink).apply { setPadding(0, 0, 0, 0) })
                addView(text(summaryParts.joinToString(" · "), 14, secondary).apply { setPadding(0, dp(4), 0, 0) })
                contentDescription = "$title，点击查看插件说明"
                setOnClickListener { showPluginDetail(activity, item) }
                isFocusable = true
            }
            entry.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
            entry.addView(CapsuleSwitch(activity).apply {
                onColor = switchTrack; setConfirmedChecked(item.enabled); isEnabled = !closed
                contentDescription = "启用或关闭插件 ${item.name}"
                onToggle = { value ->
                    if (!closed) {
                        if (pluginSetEnabled?.invoke(item.id, value) != true) toast("插件开关保存失败")
                        render()
                    }
                }
            }, LinearLayout.LayoutParams(dp(56), dp(48)))
            content?.addView(entry, params())
        }

        private fun showPluginDetail(activity: Activity, item: PluginEntry) {
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            val message = buildString {
                val meta = ArrayList<String>()
                if (item.author.isNotBlank()) meta += "作者：${item.author}"
                if (item.version.isNotBlank()) meta += "版本：${item.version}"
                meta += "进程：${item.process.ifBlank { "main" }}"
                append(meta.joinToString("\n"))
                if (!item.error.isNullOrBlank()) append("\n\n最近错误：${item.error}")
                append("\n\n")
                append(item.readme.ifBlank { "（没有 README.md）" }.take(4000))
            }
            val dialog = AlertDialog.Builder(activity, theme)
                .setTitle(item.name)
                .setMessage(message)
                .setNeutralButton("删除") { _, _ -> confirmDeletePlugin(activity, item) }
            if (item.hasSettings) {
                dialog.setPositiveButton("打开设置") { _, _ ->
                    if (pluginOpenSettings?.invoke(item.id) != true) toast("插件未加载或没有 openSettings()")
                }
                dialog.setNegativeButton("关闭", null)
            } else {
                dialog.setPositiveButton("关闭", null)
            }
            dialog.create().also { it.show() }
        }

        private fun confirmDeletePlugin(activity: Activity, item: PluginEntry) {
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            AlertDialog.Builder(activity, theme)
                .setTitle("删除插件")
                .setMessage("将删除插件“${item.name}”整个目录（main.java、config.prop、README.md、log.txt 等），无法恢复。")
                .setPositiveButton("删除") { _, _ ->
                    val ok = pluginDelete?.invoke(item.id) == true
                    toast(if (ok) "插件已删除" else "删除插件失败")
                    render()
                }
                .setNegativeButton("取消", null)
                .create().also { it.show() }
        }

        private fun paymentEntries() = listOf(
            "自动抢红包" to PaymentPreferenceSchema.RED_PACKET,
            "自动抢礼物" to PaymentPreferenceSchema.GIFT,
            "自动收款" to PaymentPreferenceSchema.TRANSFER,
            "伪造零钱" to PaymentPreferenceSchema.FAKE_BALANCE,
            "红包显示详情" to PaymentPreferenceSchema.DETAILS)

        private fun moduleLogsPage() {
            note("本机环形日志只保留功能阶段代码、异常类型和时间；不记录动态内容、评论、账号或消息正文。最多 240 条，微信进程结束后清空。分享由你主动选择目标，不会自动上传。")
            button("刷新日志", !busy) { render() }
            button("复制日志", !busy) {
                val activity = owner.get() ?: return@button
                val value = ModuleRuntimeLogs.exportText().ifBlank { "（暂无模块日志）" }
                val clipboard = activity.getSystemService(Activity.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard == null) toast("无法访问系统剪贴板") else {
                    clipboard.setPrimaryClip(ClipData.newPlainText("黑耳钉模块日志", value))
                    toast("日志已复制")
                }
            }
            button("导出 / 分享日志", !busy) {
                val activity = owner.get() ?: return@button
                val value = ModuleRuntimeLogs.exportText().ifBlank { "（暂无模块日志）" }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "黑耳钉模块日志")
                    putExtra(Intent.EXTRA_TEXT, value)
                }
                runCatching { activity.startActivity(Intent.createChooser(send, "选择日志导出目标")) }
                    .onFailure { toast("无法打开系统分享面板") }
            }
            note("最近日志：")
            note(ModuleRuntimeLogs.snapshot().ifBlank { "（暂无日志；触发模块功能或重启微信后再刷新）" })
        }

        private fun paymentCategory() {
            for ((label, feature) in paymentEntries()) row(label, when (feature) {
                PaymentPreferenceSchema.RED_PACKET -> "红包规则、模板与适用聊天"
                PaymentPreferenceSchema.GIFT -> "礼物消息处理、延迟与运行状态"
                PaymentPreferenceSchema.TRANSFER -> "收款规则、金额筛选与收款账户"
                PaymentPreferenceSchema.FAKE_BALANCE -> "仅修改零钱、零钱通和经营账户的本地显示"
                else -> "红包详情页金额、数量和精确领取时间"
            }, editable) { showPayment(feature) }
        }

        private fun showPayment(feature: String) {
            val activity = owner.get() ?: return
            val store = settings ?: return
            if (!editable || closed || feature !in PaymentPreferenceSchema.featureIds) return
            val capturedAccount=runCatching { paymentAccount?.invoke().orEmpty() }.getOrDefault("")
            if(capturedAccount.isBlank()) { Toast.makeText(activity,"当前账号尚未就绪，未打开支付设置",Toast.LENGTH_SHORT).show();return }
            fun currentAccount() = !closed && !activity.isFinishing && !activity.isDestroyed &&
                runCatching { paymentAccount?.invoke()==capturedAccount }.getOrDefault(false)
            PaymentSettingsPanel.show(activity, feature, store.preferences, accent, switchTrack,
                save = { target, patch, expected, completion ->
                    if (!currentAccount()) completion(false) else scope.launch {
                        val extras = Bundle().apply { for ((key, value) in patch) when (value) {
                            is Boolean -> putBoolean(key, value)
                            is Int -> putInt(key, value)
                            is Long -> putLong(key, value)
                            is String -> putString(key, value)
                            else -> throw IllegalArgumentException("Invalid payment primitive")
                        } }
                        val ok = try { withContext(Dispatchers.IO) {
                            extras.putString(com.luckycry.blackearstud.payment.PaymentSettingsSnapshot.EXPECTED_KEY,expected)
                            store.call("setPaymentOptionsIfUnchanged", target, extras,stillCurrent=::currentAccount).getBoolean("ok")
                        } } catch (_: Exception) { false }
                        completion(ok)
                    }
                }, status = paymentStatus,
                pickTargets = paymentTargets?.let { pick -> { selected, done -> pick(activity,selected,done) } },
                statistics = paymentStatistics, pickSound = paymentSound, pickMedia = paymentMedia, pickFavorite = paymentFavorite,
                isCurrent=::currentAccount,
                receiveAccounts={if(currentAccount())paymentReceiveAccounts?.invoke().orEmpty() else emptyList()},
                )
        }

        private fun chooseUiStyle() {
            val activity = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
            if (!styleEditable) return
            val choices = ModuleUiStyle.Kind.values()
            val expectedPage = page
            val expectedTab = homeTab
            val weak = WeakReference(this)
            val weakActivity = WeakReference(activity)
            picker?.dismiss()
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            picker = AlertDialog.Builder(activity, theme).setTitle("界面风格")
                .setSingleChoiceItems(choices.map { it.label }.toTypedArray(), choices.indexOf(uiStyle)) { modal, index ->
                    val session = weak.get()?.takeUnless { it.closed } ?: return@setSingleChoiceItems
                    val live = session.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@setSingleChoiceItems
                    if (live !== weakActivity.get() || session.page != expectedPage || session.homeTab != expectedTab || !session.styleEditable) return@setSingleChoiceItems
                    val selected = choices.getOrNull(index) ?: return@setSingleChoiceItems
                    modal.dismiss()
                    session.saveUiStyle(selected)
                }
                .setNegativeButton("取消", null).create().also { it.show() }
        }

        private fun saveUiStyle(kind: ModuleUiStyle.Kind) {
            if (!styleEditable || kind == uiStyle) return
            val activity = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
            val weak = WeakReference(this)
            val weakActivity = WeakReference(activity)
            val context = app
            styleSaving = true
            render()
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ModuleUiStyle.save(context, kind) }
                val session = weak.get()?.takeUnless { it.closed } ?: return@launch
                session.styleSaving = false
                val live = session.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@launch
                if (live !== weakActivity.get()) return@launch
                if (ok) session.uiStyle = kind
                session.render()
                session.toast(if (ok) "界面风格已更新" else "界面风格保存失败，仍使用原风格")
            }
        }

        private fun wechatThemePage() {
            val activity = owner.get() ?: return
            val generation = ++themePickerGeneration
            toggle("启用微信主题", state.wechatThemeEnabled, WechatThemeOptions.KEY_ENABLED)
            val manager = wechatThemes
            note("当前主题：${manager?.name() ?: "服务未就绪"}")
            note("支持旧微X ZIP 与 ThemeClub 主题 ZIP（可多选）。预览会列出本版本识别到的“可用效果”和“未完整适配”项目；具体范围以两份列表为准。预览仅展示解析出的素材，不代表微信宿主实际效果。")
            if (manager != null) {
                val saved = manager.savedThemes()
                val active = manager.activeId()
                note("已保存主题（${saved.size}/${WechatThemeManager.MAX_SAVED}）")
                val current = saved.firstOrNull { it.id == active }
                val placeholder = current?.let { "当前：${it.name}（选择其他主题…）" } ?: "请选择已保存主题…"
                val labels = listOf(placeholder) + saved.map { if (it.id == active) "${it.name}（当前）" else it.name }
                val weak = WeakReference(this)
                val spinner = Spinner(activity, Spinner.MODE_DROPDOWN).apply {
                    adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item, labels).apply {
                        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    }
                    isEnabled = editable && saved.isNotEmpty()
                    contentDescription = "选择已保存主题，仅预览"
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    setSelection(0, false) // Index zero is always inert, including initial binding.
                    onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                            if (position <= 0) return
                            val session = weak.get()?.takeUnless { it.closed } ?: return
                            if (session.themePickerGeneration != generation || session.page != Page.WECHAT_THEME || !session.editable || session.owner.get() !== activity ||
                                activity.isFinishing || activity.isDestroyed) return
                            val selected = saved.getOrNull(position - 1) ?: return
                            session.busy = true
                            session.render()
                            manager.select(selected.id) { preview, error ->
                                weak.get()?.themeSelectionFinished(manager, preview, error) ?: preview?.let(manager::discard)
                            }
                        }
                    }
                }
                content?.addView(spinner, LinearLayout.LayoutParams(-1, dp(56)))
            }
            button("导入主题 ZIP 并预览", editable && manager != null) {
                if (manager == null || !editable || closed) return@button
                val weak = WeakReference(this)
                busy = true
                render()
                manager.pick(activity) { preview, error ->
                    weak.get()?.themeSelectionFinished(manager, preview, error) ?: preview?.let(manager::discard)
                }
            }
            button("移除已保存主题", editable && manager != null && manager.savedThemes().any { it.id != manager.activeId() }) {
                if (manager == null || !editable || closed) return@button
                val removable = manager.savedThemes().filter { it.id != manager.activeId() }
                if (removable.isEmpty()) { toast("当前没有可移除的非当前主题"); return@button }
                choose("选择要移除的已保存主题", removable.map { it.name }.toTypedArray()) { index ->
                    val selected = removable.getOrNull(index) ?: return@choose
                    val live = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@choose
                    if (closed || !editable || page != Page.WECHAT_THEME) return@choose
                    picker?.dismiss()
                    val weak = WeakReference(this)
                    val weakActivity = WeakReference(live)
                    picker = AlertDialog.Builder(live).setTitle("移除已保存主题？")
                        .setMessage("移除“${selected.name}”的模块私有副本，不会删除你原来的 ZIP 文件。当前使用中的主题不能移除。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("移除") { _, _ ->
                            val session = weak.get()?.takeUnless { it.closed } ?: return@setPositiveButton
                            val confirmedOwner = weakActivity.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@setPositiveButton
                            if (!session.editable || session.page != Page.WECHAT_THEME || session.owner.get() !== confirmedOwner) return@setPositiveButton
                            if (manager.activeId() == selected.id) { session.toast("当前主题不能移除，请先换用其他主题"); return@setPositiveButton }
                            session.busy = true
                            session.render()
                            manager.remove(selected.id) { ok, error ->
                                val current = weak.get()?.takeUnless { it.closed } ?: return@remove
                                current.busy = false
                                val liveOwner = current.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@remove
                                if (liveOwner !== weakActivity.get()) return@remove
                                current.render()
                                current.toast(if (ok) "已移除模块保存的主题副本" else error ?: "移除失败，主题库保持不变")
                            }
                        }.create().also { it.show() }
                }
            }
            button("恢复微信原样", editable) {
                choose("停用主题并恢复微信原样？", arrayOf("恢复原样")) {
                    request("setBoolean", Bundle().apply { putString("key", WechatThemeOptions.KEY_ENABLED); putBoolean("value", false) })
                }
            }
            note("导入成功即保存到主题库，取消预览也会保留；相同 ZIP 不重复占位。最多保存${WechatThemeManager.MAX_SAVED}个，满额导入新主题时自动移除最早导入的未使用主题，保留当前主题；仅移除模块私有副本，不删除原 ZIP。选择已保存主题只打开素材预览，仍需点击“应用主题”才切换。")
            note("移除只删除本模块私有副本，不删除用户原 ZIP；当前使用主题不能移除，请先换用其他主题。恢复微信原样仅停用覆盖，不清空主题库。更换或停用后，微信中已打开页面可能需要切换页面或重开微信再核对；素材预览不代表实际宿主显示。")
            button("主题适配诊断", true) {
                val details = runCatching { themeDiagnostics?.invoke() ?: "主题诊断尚未就绪" }.getOrDefault("读取诊断失败")
                val label = TextView(activity).apply {
                    text = details; textSize = 12f; setTextColor(ink); setTextIsSelectable(true)
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                picker?.dismiss()
                picker = AlertDialog.Builder(activity).setTitle("主题结构诊断（无聊天文字）")
                    .setView(ScrollView(activity).apply { addView(label) }).setNegativeButton("关闭", null).create().also { it.show() }
            }
        }

        private fun themeSelectionFinished(manager: WechatThemeManager, preview: WechatThemeManager.Preview?, error: String?) {
            if (closed) { preview?.let(manager::discard); return }
            busy = false
            // Import already saved its private copy; refresh the library before showing
            // the preview so even cancelling that modal leaves the dropdown up to date.
            render()
            val activity = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed }
            if (activity == null || page != Page.WECHAT_THEME || !editable) { preview?.let(manager::discard); return }
            if (preview == null) { if (error != null) toast(error); return }
            showThemePreview(activity, manager, preview)
        }

        private fun showThemePreview(activity: Activity, manager: WechatThemeManager, preview: WechatThemeManager.Preview) {
            if (closed || page != Page.WECHAT_THEME || !editable || owner.get() !== activity || activity.isFinishing || activity.isDestroyed) {
                manager.discard(preview); return
            }
            val weak = WeakReference(this)
            val weakActivity = WeakReference(activity)
            WechatThemePanel.preview(activity, manager, preview, ink, secondary, accent, surface) { ok ->
                val session = weak.get()?.takeUnless { it.closed } ?: return@preview
                val live = session.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@preview
                if (live !== weakActivity.get()) return@preview
                if (ok) session.request("setBoolean", Bundle().apply { putString("key", WechatThemeOptions.KEY_ENABLED); putBoolean("value", true) })
                else session.toast("应用失败，原主题保持不变")
            }
        }

        private fun momentsPage(section: MomentsForm.Section, enabled: Boolean, key: String) {
            val activity = owner.get() ?: return
            val root = content ?: return
            toggle(page.title, enabled, key)
            val draft = momentsDrafts.getOrPut(section) { MomentsForm.Draft(state.moments) }
            MomentsForm.build(activity, root, draft, section, editable, ink, secondary, accent, surface,
                onSave = { payload ->
                    val (operation, keys) = when (section) {
                        MomentsForm.Section.NOTIFY -> "setMomentsNotifyOptions" to MomentsOptions.notifyKeys
                        MomentsForm.Section.RETENTION -> "setMomentsRetentionOptions" to MomentsOptions.retentionKeys
                        else -> "setMomentsFakeOptions" to MomentsOptions.fakeKeys
                    }
                    val scoped = Bundle(payload).apply { keySet().toList().filterNot { it in keys }.forEach(::remove) }
                    request(operation, scoped)
                },
                onPickUsers = { initial, include, selected ->
                    val pick = pickMomentsUsers
                    if (pick == null) toast("本机联系人选择入口未就绪")
                    else pick(activity, initial, include) { values -> if (!closed && owner.get() === activity) selected(values) }
                },
                onClearFake = {
                    val clear = clearMomentsFake
                    if (clear == null) toast("本地伪集赞尚未就绪") else {
                        val weak = WeakReference(this)
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { runCatching { clear() }.getOrDefault(false) }
                            weak.get()?.takeUnless { it.closed }?.toast(if (ok) "已清除本模块本地伪点赞，真实点赞未改动" else "本地伪点赞清除未完成")
                        }
                    }
                },
                onResetFake = { momentsDrafts.remove(MomentsForm.Section.FAKE_LIKE); request("resetMomentsFakeOptions") },
                onBack = { navigate(Page.MOMENTS) })
        }

        private fun antiRecall() {
            toggle("消息防撤回", state.features.antiRecall, FeatureOptions.KEY_ANTI_RECALL)
            val activity = owner.get() ?: return
            val root = content ?: return
            val draft = recallDraft ?: RecallStyleForm.Draft(state.recallStyle).also { recallDraft = it }
            RecallStyleForm.build(activity, root, draft, editable, ink, secondary, accent, surface,
                onSave = { payload -> request("setRecallStyle", payload) })
            note("保留已在本机接收到的他人消息。启用后尝试阻止后续撤回，不会恢复启用前已经删除的历史内容。")
            note("保留消息的气泡区别标记不变；撤回提示单独一行居中，默认灰色，字号与颜色可在上方设置，不跟随时间边距或收发方向偏移。")
            note(RuntimeDiagnostics.summary())
            button("刷新运行状态", !busy) { render() }
            button("返回", true) { navigate(Page.CHAT) }
        }

        private fun messageTime() {
            toggle("消息显示时间", state.features.messageTime, FeatureOptions.KEY_MESSAGE_TIME)
            toggle("每条消息都显示时间", state.features.timeEveryMessage, FeatureOptions.KEY_TIME_EVERY_MESSAGE)
            note("开启逐消息模式后，每条普通消息单独显示时间；关闭时保留微信原有时间显示间隔。头像上方采用整行文字，效果参照截图。")
            note(RuntimeDiagnostics.summary())
            if (state.features.messageTime) {
                row("时间显示样式", "格式、位置、字号、浅色/深色颜色与边距", editable) { navigate(Page.TIME_OPTIONS) }
            }
            button("返回", true) { navigate(Page.CHAT) }
        }

        private fun fakeCamera() {
            toggle("模拟相机扫码", state.features.fakeCameraScan, FeatureOptions.KEY_FAKE_CAMERA_SCAN)
            note("把从相册选择或识别图片二维码的来源标记为相机扫码，不改二维码内容，也不进行真实拍摄。")
            note("保留微信原有确认与安全流程。遇到支付、登录或其它确认时仍由你自行决定。")
            button("返回", true) { navigate(Page.OTHER) }
        }

        private fun games() {
            toggle("自定义骰子猜拳", state.games, "game_emoji_enabled")
            if (state.games) {
                val modes = arrayOf("固定结果", "自动预设顺序", "发送时选择")
                row("发送方式", modes[when (state.mode) { "sequence" -> 1; "manual" -> 2; else -> 0 }], editable) {
                    choose("发送方式", modes) { index ->
                        request("setGameMode", Bundle().apply { putString("value", arrayOf("fixed", "sequence", "manual")[index]) })
                    }
                }
                when (state.mode) {
                    "fixed" -> {
                        row("骰子点数", "${state.dice} 点", editable) {
                            choose("骰子点数", (1..6).map { "$it 点" }.toTypedArray()) { index ->
                                request("setDiceResult", Bundle().apply { putInt("value", index + 1) })
                            }
                        }
                        val names = arrayOf("剪刀", "石头", "布")
                        row("猜拳结果", names[state.rps - 1], editable) {
                            choose("猜拳结果", names) { index ->
                                request("setRpsResult", Bundle().apply { putInt("value", index + 1) })
                            }
                        }
                    }
                    "sequence" -> sequences()
                    "manual" -> note("每次发送选择本次结果或微信随机，取消不发送。手动选择不消耗自动预设顺序。")
                }
            }
            note("关闭后恢复微信随机。先关闭其他模块/脚本的同类功能，避免冲突。仅供娱乐，不用于赌注或冒充公平随机。")
        }

        private fun sequences() {
            val activity = owner.get() ?: return
            val dice = EditText(activity).apply {
                setSingleLine(true); setText(state.diceSequence); setTextColor(ink)
                hint = "骰子顺序（1～6）"; setHintTextColor(secondary)
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(android.text.InputFilter.LengthFilter(2048))
            }
            val rps = EditText(activity).apply {
                setSingleLine(true); setText(state.rpsSequence); setTextColor(ink)
                hint = "猜拳顺序（1剪刀 2石头 3布）"; setHintTextColor(secondary)
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(android.text.InputFilter.LengthFilter(2048))
            }
            note("骰子顺序（1～6）：")
            content?.addView(dice)
            note("猜拳顺序（1剪刀 2石头 3布）：")
            content?.addView(rps)
            dice.isEnabled = editable; rps.isEnabled = editable
            button("保存顺序并重置", editable) {
                val d = dice.text.toString(); val r = rps.text.toString()
                if (!d.matches(Regex("[1-6]+")) || !r.matches(Regex("[1-3]+"))) {
                    toast("顺序不能为空，骰子只允许1～6，猜拳只允许1～3")
                } else request("setSequences", Bundle().apply { putString("dice", d); putString("rps", r) })
            }
            note("两种序列各执行一遍，用完恢复随机。当前版本重启微信从头执行，进度不跨重启保存。输入上限2048项。")
        }

        private fun chatSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            featureSwitch(card, "阻止消息折叠", state.unfold, "unfold_long_text_enabled",
                "在本机聊天气泡直接显示完整长文本，不改写消息正文，也不影响对方显示。")
            card.addView(navigationRow("消息防撤回", "保留已接收的他人消息；撤回提示样式在设置中调整。", true) { navigate(Page.ANTI_RECALL) }, LinearLayout.LayoutParams(-1, -2))
            card.addView(navigationRow("消息显示时间", "设置消息时间、逐消息显示与格式、位置、颜色和边距。", true) { navigate(Page.MESSAGE_TIME) }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "禁止拍一拍", state.features.disablePat, FeatureOptions.KEY_DISABLE_PAT,
                "双击聊天头像不发送拍一拍；保留单击资料和长按。开启后请重启微信验证。")
            featureSwitch(card, "修改聊天记录", state.features.localMessageEdit, FeatureOptions.KEY_LOCAL_MESSAGE_EDIT,
                "长按文字或引用消息修改本机展示，可恢复原文；不改对方消息或真实支付状态，保存前需确认。")
            featureSwitch(card, "语音自动转文本", state.features.autoVoiceText, FeatureOptions.KEY_AUTO_VOICE_TEXT,
                "请求微信原生转文字，识别成功后在原生气泡下方展开；可能需要网络，不自动播放或转发，不会立即编造识别结果。")
            featureSwitch(card, "自定义转文字提示", state.composerHintEnabled, ComposerHintOptions.KEY_ENABLED,
                "开启后自定义底部输入框占位提示的文案和颜色；关闭时恢复微信原生提示。")
            card.addView(navigationRow(Page.COMPOSER_HINT.title, "编辑“可按住 转文字”提示文案与文字颜色。", editable) {
                navigate(Page.COMPOSER_HINT)
            }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "自动查看原图", state.features.autoOriginalImage, FeatureOptions.KEY_AUTO_ORIGINAL_IMAGE,
                "打开聊天图片时请求可用原图，可能增加流量；不后台批量下载，不绕过微信权限或流量确认。")
             featureSwitch(card, "不发送输入状态", state.features.noTypingStatus, FeatureOptions.KEY_NO_TYPING_STATUS,
                 "只阻止向对方上报正在输入状态，不影响输入框、语音或正常消息发送。")
             featureSwitch(card, "聊天快捷栏", state.chatQuickBar, WechatThemeOptions.KEY_CHAT_QUICK_BAR,
                 "输入框上方显示自选微信原生入口，点击后直接打开；个人/群聊分别设置顺序。不自动选素材或代为发送；关闭可移除。语音视频可能立即呼叫，群聊语音可能直接入会。")
            card.addView(navigationRow("快捷项选择与排序", "个人聊天 / 群聊分别配置", editable) { navigate(Page.CHAT_QUICK_ACTIONS) }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "只删会话不删记录", state.deleteConversationKeepHistory,
                HostSettingsStore.KEY_DELETE_CONVERSATION_KEEP_HISTORY,
                "长按会话点“删除该聊天”时只从聊天列表移除会话，保留本机聊天记录；可通过搜索找回，不会清空消息。")
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun composerHintEditor() {
            val activity = owner.get() ?: return
            val root = content ?: return
            val draft = composerHintDraft ?: ComposerHintForm.Draft(state.composerHint).also { composerHintDraft = it }
            val currentPage = page
            fun current() = !closed && editable && page == currentPage && composerHintDraft === draft
            ComposerHintForm.build(activity, root, draft, editable, ink, secondary, accent, surface,
                onSave = { if (current()) request("setComposerHintOptions", it) },
                onCancel = { if (current()) { composerHintDraft = null; back() } })
        }

        private fun chatQuickActionEditor(kind: ChatQuickActionOptions.Kind) {
            val activity = owner.get() ?: return
            if (!state.ready) { note("等待本机设置读取完成"); return }
            val root = content ?: return
            val saved = if (kind == ChatQuickActionOptions.Kind.GROUP) state.groupQuickActions else state.personalQuickActions
            val draft = chatQuickActionsDraft?.takeIf { it.kind == kind }
                ?: ChatQuickActionOptions.Draft(kind, saved).also { chatQuickActionsDraft = it }
            val currentPage = page
            fun current() = !closed && editable && page == currentPage && chatQuickActionsDraft === draft
            ChatQuickActionEditor.build(activity, root, draft, editable, night, ink, secondary, accent, surface,
                isCurrent = ::current,
                onChange = { if (current()) render() },
                onSave = {
                    if (current()) request("setChatQuickActionOptions", Bundle().apply {
                        putString("kind", if (kind == ChatQuickActionOptions.Kind.GROUP) "group" else "personal")
                        putString("order", draft.value()); putString("expected", draft.expected)
                    })
                },
                onCancel = { if (current()) navigate(Page.CHAT_QUICK_ACTIONS) })
        }

        private fun contactsSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            featureSwitch(card, "显示好友/群聊 ID", state.features.profileId, FeatureOptions.KEY_PROFILE_ID,
                "在好友与普通群聊资料页显示微信内部 ID，可点对应条目复制；只在本机显示，不修改微信号、昵称或资料。")
            featureSwitch(card, "打开详情", state.features.openDetails, FeatureOptions.KEY_OPEN_DETAILS,
                "首页＋菜单新增打开详情：输入好友 ID 打开资料，@chatroom 群 ID 打开群聊信息；不绕过权限。开启后重启微信生效。")
            featureSwitch(card, "展示添加好友时间", state.features.friendAddedTime, FeatureOptions.KEY_FRIEND_ADDED_TIME,
                "显示微信本机记录的时间，精确到秒；没有有效记录时显示未知。")
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun groupSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            featureSwitch(card, "历史发言记录", state.features.groupHistory, FeatureOptions.KEY_GROUP_HISTORY,
                "从群成员资料页查看本机已有聊天记录；不联网恢复已删除或未同步内容。保存后重启微信生效。")
            featureSwitch(card, "群员监控", state.features.groupMonitor, FeatureOptions.KEY_GROUP_MONITOR,
                "完整成员更新中的退群或群昵称变化会在本机聊天页提醒，不向群发送。首次仅建基线，关闭期间不追溯，不完整数据不作判断。")
            featureSwitch(card, "邀请详情", state.features.inviteDetails, FeatureOptions.KEY_INVITE_DETAILS,
                "识别本机收到的明确进群邀请，显示双方 wxid 和开启后识别的邀请次数；不代表完整历史，不向群发送，关系不明不猜。")
            card.addView(navigationRow("群员头衔", "设置群聊昵称旁的角色、自定义头衔及显示样式。", true) { navigate(Page.MEMBER_TITLE) }, LinearLayout.LayoutParams(-1, -2))
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun momentsSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            for ((title, enabled, destination) in listOf(
                Triple("朋友圈发布通知", state.features.momentsNotify, Page.MOMENTS_NOTIFY),
                Triple("朋友圈防撤回", state.features.momentsRetention, Page.MOMENTS_RETENTION),
                Triple("朋友圈伪集赞", state.features.momentsFakeLike, Page.MOMENTS_FAKE))) {
                card.addView(navigationRow(title, if (enabled) "已开启" else "已关闭", true) { navigate(destination) }, LinearLayout.LayoutParams(-1, -2))
            }
            card.addView(navigationRow("朋友圈左滑菜单", if (state.momentsSwipeMenu) "已开启" else "已关闭", true) {
                navigate(Page.MOMENTS_SWIPE_MENU)
            }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "去除朋友圈广告", state.features.momentsAds, FeatureOptions.KEY_MOMENTS_ADS,
                "过滤已核实的原生朋友圈广告路径，不改好友动态、评论或点赞；未知广告形式可能仍会显示。")
            featureSwitch(card, "朋友圈详细发布时间", state.momentsDetailedTime, "moments_detailed_time_enabled",
                "将已支持的原生朋友圈时间显示为 yyyy-MM-dd HH:mm:ss（上海时区）；仅修改本机展示，不改实际发布时间。")
            card.addView(navigationRow("发布时间颜色", "浅色 / 深色独立选色或输入 HEX", true) { navigate(Page.MOMENTS_TIME_COLOR) }, LinearLayout.LayoutParams(-1, -2))
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun beautySwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            card.addView(navigationRow(Page.COMPOSER_CAPSULE.title, state.colors.composerCapsule, editable) {
                navigate(Page.COMPOSER_CAPSULE)
            }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "圆形头像", state.features.roundAvatar, FeatureOptions.KEY_ROUND_AVATAR,
                "让联系人、公众号及已支持页面的头像圆形显示，不修改原图，也不把聊天图片统一裁圆；不同页面效果仍需验证。")
            featureSwitch(card, "底栏液态玻璃", state.liquidBottomBar, WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR,
                "微信、通讯录、发现、我四项原生导航包成半透明浮动玻璃胶囊，保留原图标、角标和点击。默认关闭；局部折射需另行开启。")
            featureSwitch(card, "底栏局部折射", state.liquidRefraction, WechatThemeOptions.KEY_LIQUID_REFRACTION,
                "默认关闭。需先开底栏液态玻璃和 Android 13+ 硬件绘制；切页时在本机内存重绘底栏后方小块页面，可能包含可见内容，不保存或上传。页面未覆盖底栏、受保护或绘制失败时仅保留高光；会增加耗电。")
            card.addView(navigationRow(Page.THEME.title, "themeMuse 主题包、启动图与自定义字体", true) { navigate(Page.THEME) }, LinearLayout.LayoutParams(-1, -2))
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun otherSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            card.addView(navigationRow("自定义骰子猜拳", "设置固定结果、预设顺序或发送时选择。", true) { navigate(Page.GAMES) }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "模拟相机扫码", state.features.fakeCameraScan, FeatureOptions.KEY_FAKE_CAMERA_SCAN,
                "把已支持的相册识码来源标记为相机，不改二维码内容或真实拍摄；保留支付、登录等原生确认，由你自行决定。")
            featureSwitch(card, "屏蔽文章广告", state.features.articleAds, FeatureOptions.KEY_ARTICLE_ADS,
                "过滤已支持的公众号文章广告槽位，不清空文章或其它请求；开启后重启微信验证。")
            card.addView(navigationRow("网页菜单排序", "网页外部应用栏京东置首 / 复制链接置首 / 浏览器选择网格京东置首", true) { navigate(Page.WEB_MENU) }, LinearLayout.LayoutParams(-1, -2))
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun momentsTimeColors() {
            val activity = owner.get() ?: return
            val root = content ?: return
            if (momentsTimeLightDraft == null) momentsTimeLightDraft = state.momentsTimeLight
            if (momentsTimeDarkDraft == null) momentsTimeDarkDraft = state.momentsTimeDark
            note("只设置朋友圈详细发布时间的文字颜色，不影响模块主题色、动态正文或时间开关。")
            fun field(title: String, initial: String, update: (String) -> Unit) {
                note(title)
                val input = EditText(activity).apply {
                    setSingleLine(true); setText(initial); setTextColor(ink); setHintTextColor(secondary)
                    filters = arrayOf(android.text.InputFilter.LengthFilter(9)); isEnabled = editable
                }
                input.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun afterTextChanged(s: android.text.Editable?) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { update(s?.toString().orEmpty()) }
                })
                root.addView(input, LinearLayout.LayoutParams(-1, -2))
                button("手动选择$title", editable) {
                    TimeOptionsForm.showColorPicker(activity, input, title, input.text.toString(), if (title.startsWith("浅")) "#737373" else "#AAAAAA", ink, secondary, accent) { value ->
                        if (!closed && input.isAttachedToWindow && !activity.isDestroyed && !activity.isFinishing) {
                            val color = runCatching { Color.parseColor(value) }.getOrNull() ?: return@showColorPicker
                            input.setText(String.format(java.util.Locale.ROOT, "#%06X", color and 0xffffff))
                        }
                    }
                }
            }
            field("浅色模式颜色", momentsTimeLightDraft!!) { momentsTimeLightDraft = it }
            field("深色模式颜色", momentsTimeDarkDraft!!) { momentsTimeDarkDraft = it }
            note("支持不透明 #RRGGBB / #FFRRGGBB，未保存的草稿不会影响当前显示。")
            button("保存发布时间颜色", editable) {
                if (closed || !editable) return@button
                val light = ModuleColorOptions.normalizeColor(momentsTimeLightDraft.orEmpty())
                val dark = ModuleColorOptions.normalizeColor(momentsTimeDarkDraft.orEmpty())
                if (light == null || dark == null) toast("请填写有效的不透明 HEX 颜色")
                else request("setMomentsTimeColors", Bundle().apply {
                    putString("moments_time_light_color", light); putString("moments_time_dark_color", dark)
                })
            }
            button("取消未保存更改", editable) {
                momentsTimeLightDraft = null; momentsTimeDarkDraft = null; navigate(Page.MOMENTS)
            }
        }

        private fun featureSwitch(card: LinearLayout, title: String, checked: Boolean, key: String, description: String) {
            val activity = owner.get() ?: return
            val entry = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(styleTokens.rowVerticalDp), dp(12), dp(styleTokens.rowVerticalDp))
                minimumHeight = dp(styleTokens.rowHeightDp)
            }
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, styleTokens.rowTitleSp, ink).apply { setPadding(0, 0, 0, 0) })
                addView(text(description, 14, secondary).apply { setPadding(0, dp(4), 0, 0) })
            }
            entry.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
            entry.addView(CapsuleSwitch(activity).apply {
                onColor = switchTrack
                setConfirmedChecked(checked); isEnabled = editable; contentDescription = title
                onToggle = { value ->
                    if (!closed && editable) request("setBoolean", Bundle().apply { putString("key", key); putBoolean("value", value) })
                }
            }, LinearLayout.LayoutParams(dp(56), dp(48)))
            // The title/description have no click action: only the right control toggles.
            if (styleTokens.divider && card.childCount > 0) card.addView(View(activity).apply {
                setBackgroundColor(border)
            }, LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(16) })
            card.addView(entry, LinearLayout.LayoutParams(-1, -2))
        }

        private fun toggle(title: String, checked: Boolean, key: String) {
            val activity = owner.get() ?: return
            val summaries = mapOf(
                FeatureOptions.KEY_AUTO_VOICE_TEXT to "使用微信原生能力自动转换已支持的语音",
                FeatureOptions.KEY_AUTO_ORIGINAL_IMAGE to "打开聊天图片时请求原图，会增加流量",
                FeatureOptions.KEY_NO_TYPING_STATUS to "不向对方上报正在输入",
                FeatureOptions.KEY_ARTICLE_ADS to "过滤已支持的公众号文章广告响应",
                FeatureOptions.KEY_OPEN_DETAILS to "从＋菜单输入 ID 打开原生好友或群资料",
                FeatureOptions.KEY_PROFILE_ID to "在好友和群聊资料页显示可点击复制的 ID",
                FeatureOptions.KEY_FRIEND_ADDED_TIME to "在好友资料页展示添加时间",
                FeatureOptions.KEY_MESSAGE_TIME to "使用自定义格式显示消息时间",
                FeatureOptions.KEY_TIME_EVERY_MESSAGE to "每条普通消息都显示，不按五分钟间隔隐藏",
                FeatureOptions.KEY_ROUND_AVATAR to "联系人、公众号与已支持页面头像统一圆形",
                FeatureOptions.KEY_MOMENTS_NOTIFY to "所选好友发布新动态时进行本机提醒",
                FeatureOptions.KEY_MOMENTS_RETENTION to "尝试保留本机已缓存的动态与评论",
                FeatureOptions.KEY_MOMENTS_FAKE_LIKE to "仅本机模拟显示点赞，不提交真实点赞",
                FeatureOptions.KEY_MOMENTS_ADS to "过滤已核实的原生朋友圈广告路径",
                FeatureOptions.KEY_LOCAL_MESSAGE_EDIT to "长按文字或引用消息后编辑本机文字，可恢复原文",
                FeatureOptions.KEY_MEMBER_TITLE to "在群聊昵称左侧显示角色或自定义头衔",
                FeatureOptions.KEY_INVITE_DETAILS to "显示邀请双方 wxid 与本机记录的累计邀请次数",
                FeatureOptions.KEY_DISABLE_PAT to "双击聊天头像不再触发发送拍一拍",
                FeatureOptions.KEY_GROUP_MONITOR to "成员离开和群昵称变化在本机聊天页提醒",
                FeatureOptions.KEY_GROUP_HISTORY to "在群成员资料页增加历史发言入口",
                FeatureOptions.KEY_ANTI_RECALL to "保留符合条件的已接收消息并显示撤回提示",
                FeatureOptions.KEY_FAKE_CAMERA_SCAN to "将已支持的相册识码来源标记为相机",
                "unfold_long_text_enabled" to "在本机直接显示完整的长消息",
                "game_emoji_enabled" to "固定结果、预设顺序或发送前选择",
                ModuleColorOptions.KEY_NAV_GLASS to "让设置页底部导航显示半透明浮动玻璃胶囊效果")
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(styleTokens.rowVerticalDp), dp(12), dp(styleTokens.rowVerticalDp)); background = rounded()
                minimumHeight = dp(styleTokens.rowHeightDp)
            }
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, styleTokens.rowTitleSp, ink).apply { setPadding(0, 0, 0, 0) })
                summaries[key]?.let { addView(text(it, 14, secondary).apply { setPadding(0, dp(3), 0, 0) }) }
            }
            card.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            val control = CapsuleSwitch(activity).apply {
                onColor = switchTrack
                setConfirmedChecked(checked); isEnabled = editable; contentDescription = title
                onToggle = { value ->
                    if (!closed && editable) request("setBoolean", Bundle().apply { putString("key", key); putBoolean("value", value) })
                }
            }
            card.addView(control, LinearLayout.LayoutParams(dp(56), dp(48)))
            card.setOnClickListener { if (editable) control.performClick() }
            content?.addView(card, params())
        }

        private fun choose(title: String, choices: Array<String>, selected: (Int) -> Unit) {
            val activity = owner.get() ?: return
            if (!editable) return
            picker?.dismiss()
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            picker = AlertDialog.Builder(activity, theme).setTitle(title)
                .setItems(choices) { _, index -> if (!closed && editable) selected(index) }
                .setNegativeButton("取消", null).create().also { it.show() }
        }

        private fun categoryRows(entries: List<Triple<String, String, Page>>) {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            entries.forEach { (title, subtitle, destination) ->
                card.addView(navigationRow(title, subtitle, true) { navigate(destination) }, LinearLayout.LayoutParams(-1, -2))
            }
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }
        private fun navigationRow(title: String, summary: String, enabled: Boolean, action: () -> Unit): LinearLayout {
            val activity = requireNotNull(owner.get())
            return LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(8)); isEnabled = enabled; alpha = if (enabled) 1f else .55f
                minimumHeight = dp(styleTokens.rowHeightDp)
                val labels = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(title, styleTokens.rowTitleSp, ink).apply { setPadding(0, 0, 0, 0) })
                    addView(text(summary, 14, secondary).apply { setPadding(0, dp(2), 0, 0) })
                }
                addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
                addView(SettingsIcon(activity, SettingsIcon.Kind.CHEVRON, secondary), LinearLayout.LayoutParams(dp(18), dp(20)))
                setOnClickListener { if (enabled) action() }
            }
        }
        private fun row(title: String, summary: String, enabled: Boolean = true, action: () -> Unit) {
            content?.addView(navigationRow(title, summary, enabled, action).apply { background = rounded() }, params())
        }
        private fun text(value: String, size: Int, color: Int) = TextView(requireNotNull(owner.get())).apply {
            text = value; textSize = size.toFloat(); setIncludeFontPadding(false); setTextColor(color); setPadding(0, dp(9), 0, dp(9))
        }
        private fun note(value: String) { content?.addView(text(value, 14, secondary)) }
        private fun button(label: String, enabled: Boolean, action: () -> Unit) {
            val activity = owner.get() ?: return
            content?.addView(Button(activity).apply {
                text = label; textSize = 16f; isAllCaps = false; isEnabled = enabled; setTextColor(accent)
                background = rounded(); stateListAnimator = null; elevation = 0f
                setPadding(dp(16), dp(12), dp(16), dp(12)); minimumHeight = dp(48)
                setOnClickListener { action() }
            }, params())
        }
        private fun rounded() = GradientDrawable().apply {
            setColor(surface)
            val radius = dp(styleTokens.cardRadiusDp).toFloat()
            if (uiStyle == ModuleUiStyle.Kind.MATERIAL3) cornerRadii = floatArrayOf(radius, radius, radius, radius, radius * .55f, radius * .55f, radius, radius)
            else cornerRadius = radius
            if (uiStyle == ModuleUiStyle.Kind.SHADCN) setStroke(dp(1), border)
        }
        private fun params() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12 + styleTokens.cardGapDp) }
        private fun dp(value: Int) = (value * app.resources.displayMetrics.density + .5f).toInt()
        private fun toast(value: String) { Toast.makeText(app, value, Toast.LENGTH_SHORT).show() }

        private fun detachThemeMuse() {
            val listener = themeMuseListener ?: return
            themeMuseListener = null
            ThemeMuseRuntime.removeListener(listener)
        }

        private fun themeMuseRow(title: String, summary: String, click: () -> Unit, longClick: (() -> Unit)? = null): LinearLayout {
            val activity = requireNotNull(owner.get())
            return LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(8)); minimumHeight = dp(styleTokens.rowHeightDp)
                val labels = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text(title, styleTokens.rowTitleSp, ink).apply { setPadding(0, 0, 0, 0) })
                    addView(text(summary, 14, secondary).apply { setPadding(0, dp(2), 0, 0) })
                }
                addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
                setOnClickListener { if (!closed) click() }
                if (longClick != null) setOnLongClickListener { if (closed) false else { longClick(); true } }
            }
        }

        private fun themeMuseSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(styleTokens.rowVerticalDp), dp(12), dp(styleTokens.rowVerticalDp)); background = rounded()
                minimumHeight = dp(styleTokens.rowHeightDp)
            }
            card.addView(text(title, styleTokens.rowTitleSp, ink).apply { setPadding(0, 0, 0, 0) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            val control = CapsuleSwitch(activity).apply {
                onColor = switchTrack
                setConfirmedChecked(checked); isEnabled = !closed; contentDescription = title
                onToggle = { value ->
                    if (!closed) {
                        onChange(value)
                        if (!closed) render()
                    }
                }
            }
            card.addView(control, LinearLayout.LayoutParams(dp(56), dp(48)))
            card.setOnClickListener { if (!closed) control.performClick() }
            content?.addView(card, params())
        }

        private fun themeMusePage() {
            val activity = owner.get() ?: return
            if (themeMuseListener == null) {
                themeMuseListener = ThemeMuseRuntime.addListener {
                    val act = owner.get()
                    if (act != null) act.runOnUiThread {
                        if (!closed && page == Page.THEME) {
                            render()
                            maybePreviewImportedTheme(act)
                        }
                    }
                }
            }
            val saved = ThemeMuseRuntime.savedThemes()
            if (saved.isNotEmpty()) {
                note("选择过的主题（${saved.size}/${ThemeMuseRuntime.MAX_SAVED}）")
                val active = saved.firstOrNull { it.active }
                content?.addView(navigationRow(active?.name ?: "选择已保存主题",
                    if (active != null) "当前主题 · 点按切换" else "点按选择一个已保存主题", true) {
                    if (ThemeMuseRuntime.isImporting()) toast("正在导入，请稍候")
                    else showThemeMusePicker(activity, saved)
                }.apply { background = rounded() }, params())
            }
            content?.addView(themeMuseRow("导入主题", ThemeMuseRuntime.themeStatus(), {
                startThemeImport(activity)
            }, {
                AlertDialog.Builder(activity)
                    .setTitle("清除主题")
                    .setMessage("清除后微信将恢复默认主题外观。")
                    .setPositiveButton("清除") { _, _ ->
                        ThemeMuseRuntime.clearTheme(activity)
                        toast("已清除主题")
                        if (!closed) render()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }).apply { background = rounded() }, params())
            if (ThemeMuseRuntime.currentThemeName().isNotEmpty()) {
                content?.addView(themeMuseRow("预览当前主题", "查看已导入主题的素材缩略图", {
                    if (ThemeMuseRuntime.isImporting()) toast("正在导入，请稍候")
                    else safeShowThemePreview(activity)
                }).apply { background = rounded() }, params())
            }
            themeMuseSwitch("启动图", ThemeMuseRuntime.splashEnabled()) { ThemeMuseRuntime.setSplash(it) }
            themeMuseSwitch("自定义字体", ThemeMuseRuntime.fontEnabled()) { ThemeMuseRuntime.setFontEnabled(it) }
            content?.addView(themeMuseRow("字体文件", ThemeMuseRuntime.fontStatus(), {
                if (!ThemeMuseRuntime.pickFont(activity)) toast("没有可用的文件选择器")
            }, {
                ThemeMuseRuntime.clearFont()
                toast("已清除字体")
                if (!closed) render()
            }).apply { background = rounded() }, params())
            note("直接选择单个主题 zip 导入即可；ThemeClub 主题已内置密钥，无需填写授权 JSON。\n外层「全部主题.zip」请先解压，再选择里面的单个主题包。")
        }

        private fun startThemeImport(activity: Activity) {
            if (ThemeMuseRuntime.isImporting()) {
                toast("正在导入，请稍候")
                return
            }
            val baseline = ThemeMuseRuntime.currentThemeKey()
            if (!ThemeMuseRuntime.pickTheme(activity)) {
                toast("没有可用的文件选择器")
                return
            }
            themeMuseImportBaseline = baseline
            themeMusePreviewPending = true
        }

        private fun showThemeMusePicker(activity: Activity, saved: List<ThemeMuseRuntime.SavedTheme>) {
            if (saved.isEmpty() || closed) return
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            val scroll = ScrollView(activity)
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(12))
            }
            box.addView(text("选择已保存主题", 19, ink).apply { setPadding(0, 0, 0, dp(2)) })
            box.addView(text("共 ${saved.size}/${ThemeMuseRuntime.MAX_SAVED} 个主题，点按切换当前主题。", 13, secondary).apply {
                setPadding(0, 0, 0, dp(4))
            })
            var pickerDialog: AlertDialog? = null
            val weak = WeakReference(this)
            for (entry in saved) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = rounded().apply {
                        setColor(if (entry.active) selectedSurface else surface)
                        setStroke(dp(1), if (entry.active) accent else border)
                    }
                    setPadding(dp(14), dp(12), dp(12), dp(12))
                }
                val labels = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                labels.addView(text(entry.name, 16, if (entry.active) accent else ink).apply { setPadding(0, 0, 0, 0) })
                labels.addView(text(if (entry.active) "当前正在使用" else "点按切换为当前主题", 13, secondary).apply {
                    setPadding(0, dp(2), 0, 0)
                })
                row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
                row.addView(SettingsIcon(activity, SettingsIcon.Kind.CHEVRON, if (entry.active) accent else secondary),
                    LinearLayout.LayoutParams(dp(18), dp(20)))
                row.setOnClickListener {
                    pickerDialog?.dismiss()
                    val session = weak.get()?.takeUnless { it.closed } ?: return@setOnClickListener
                    if (session.page != Page.THEME) return@setOnClickListener
                    if (ThemeMuseRuntime.isImporting()) {
                        session.toast("正在导入，请稍候")
                        return@setOnClickListener
                    }
                    if (entry.active) {
                        session.render()
                        return@setOnClickListener
                    }
                    val ok = ThemeMuseRuntime.selectSavedTheme(entry.id)
                    session.toast(if (ok) "已切换主题：${entry.name}" else "切换主题失败")
                    session.render()
                }
                box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            }
            scroll.addView(box)
            val dlg = AlertDialog.Builder(activity, theme)
                .setView(scroll)
                .setNegativeButton("取消", null)
                .create()
            pickerDialog = dlg
            dlg.setOnDismissListener { if (themeMusePicker === dlg) themeMusePicker = null }
            themeMusePicker = dlg
            runCatching { dlg.show() }.onFailure {
                if (themeMusePicker === dlg) themeMusePicker = null
                toast("主题列表打开失败")
            }
        }

        private fun maybePreviewImportedTheme(activity: Activity) {
            if (!themeMusePreviewPending || ThemeMuseRuntime.isImporting()) return
            val key = ThemeMuseRuntime.currentThemeKey()
            if (key.isEmpty()) {
                themeMusePreviewPending = false
                return
            }
            themeMusePreviewPending = false
            if (key == themeMuseImportBaseline) return
            val weak = WeakReference(this)
            activity.window?.decorView?.postDelayed({
                val session = weak.get() ?: return@postDelayed
                if (session.closed || session.page != Page.THEME || !session.isShowing()) return@postDelayed
                session.safeShowThemePreview(activity)
            }, 400L)
        }

        private fun safeShowThemePreview(activity: Activity) {
            if (closed || page != Page.THEME || !isShowing()) return
            if (activity.isFinishing || (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed)) return
            val act = owner.get()
            if (act !== activity) return
            runCatching { showThemePreview(activity) }.onFailure {
                android.util.Log.w("BlackEarStud", "thememuse.preview_failed", it)
                toast("主题预览打开失败")
            }
        }

        private fun loadPreviewBitmap(path: String): Bitmap? = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else {
                var sample = 1
                while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        } catch (_: Throwable) {
            null
        }

        private fun showThemePreview(activity: Activity) {
            if (activity.isFinishing || (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed)) return
            val preview = ThemeMuseRuntime.previewCurrentTheme()
            if (preview == null) {
                toast("当前主题没有可预览的素材")
                return
            }
            val scroll = ScrollView(activity)
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(4), dp(16), dp(16))
            }
            box.addView(text("主题：${preview.name}", 17, ink))
            box.addView(text("共 ${preview.resourceCount} 个资源；以下为已解密素材缩略图，不代表微信实际效果。", 13, secondary))
            if (preview.assets.isEmpty()) {
                box.addView(text("没有找到常见预览素材。", 14, secondary))
            }
            for (rowAssets in preview.assets.chunked(2)) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(8), 0, 0)
                }
                rowAssets.forEachIndexed { index, asset ->
                    val cell = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = rounded()
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        addView(ImageView(activity).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            setImageBitmap(loadPreviewBitmap(asset.path))
                            contentDescription = asset.label
                        }, LinearLayout.LayoutParams(-1, dp(132)))
                        addView(text(asset.label, 13, secondary).apply {
                            gravity = Gravity.CENTER_HORIZONTAL
                            setPadding(0, dp(4), 0, 0)
                        })
                    }
                    row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply {
                        if (index == 0 && rowAssets.size > 1) marginEnd = dp(8)
                    })
                }
                if (rowAssets.size == 1) row.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
                box.addView(row)
            }
            box.addView(text("完整主题资源共 ${preview.resourceCount} 个；这里只预览常用素材。", 12, secondary))
            scroll.addView(box)
            val dialogTheme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert
                else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            AlertDialog.Builder(activity, dialogTheme)
                .setTitle("主题预览")
                .setView(scroll)
                .setPositiveButton("完成", null)
                .show()
        }

        private fun request(method: String, extras: Bundle? = null) {
            if (closed || busy || styleSaving) return
            val store = settings
            if (store == null) {
                failureCode = "LOCAL_STORE_UNAVAILABLE"
                state = state.copy(ready = false, saving = false)
                render(); return
            }
            val weak = WeakReference(this)
            busy = true
            render()
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    try { store.call(method, null, extras) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { Bundle().apply { putBoolean("ok", false); putString("errorCode", "LOCAL_CALL_FAILED") } }
                }
                weak.get()?.complete(result, method)
            }
        }

        private fun complete(reply: Bundle, method: String) {
            if (closed) return
            val saving = method != "getSnapshot"
            busy = false
            val code = reply.getString("errorCode")?.takeIf { it.isNotEmpty() }
            migrationNotice = code?.takeIf { it.startsWith("LOCAL_SEED_") }
            failureCode = code?.takeUnless { it.startsWith("LOCAL_SEED_") }
            if (reply.containsKey("serviceReady")) state = State.read(reply)
            else if (!saving) state = state.copy(ready = false, saving = false)
            if (method == "setChatQuickActionOptions" && reply.getBoolean("ok")) {
                chatQuickActionsDraft = null; page = Page.CHAT_QUICK_ACTIONS
            }
            if (method == "setModuleColors" && reply.getBoolean("ok")) moduleColorDraft = null
            if (method == "setComposerHintOptions" && reply.getBoolean("ok")) composerHintDraft = null
            render()
            if (saving && !reply.getBoolean("ok")) toast("保存失败：${failureCode ?: "LOCAL_WRITE_FAILED"}，原设置保持不变")
            else if (method == "setChatQuickActionOptions") toast("该类聊天快捷项已保存，另一类配置未更改")
            else if (method == "setModuleColors") toast("模块颜色已更新")
            else if (method == "setComposerHintOptions") toast("转文字提示样式已保存")
            else if (method == "setMomentsTimeColors") { momentsTimeLightDraft = null; momentsTimeDarkDraft = null; toast("发布时间颜色已保存，请重启微信验证") }
            else if (method == "setModuleTheme") toast("主题色已更新")
            else if (saving) toast("已保存到当前微信，请重启微信验证")
        }
    }
}
