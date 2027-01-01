package com.luckycry.blackearstud.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import com.luckycry.blackearstud.config.HostSettingsStore
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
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
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.config.FeatureOptions
import com.luckycry.blackearstud.config.MemberTitleOptions
import com.luckycry.blackearstud.config.RecallStyleOptions
import com.luckycry.blackearstud.config.MomentsOptions
import com.luckycry.blackearstud.config.ModuleTheme
import com.luckycry.blackearstud.config.ModuleColorOptions
import com.luckycry.blackearstud.config.ComposerHintOptions
import com.luckycry.blackearstud.config.LiquidGlassOptions
import com.luckycry.blackearstud.config.WechatThemeOptions
import com.luckycry.blackearstud.config.ChatQuickActionOptions
import com.luckycry.blackearstud.config.WebMenuOptions
import com.luckycry.blackearstud.config.WeKitPortKeys
import com.luckycry.blackearstud.config.CloseFriendOptions
import com.luckycry.blackearstud.config.CloseFriendOptions.Switch as FriendSwitch
import org.json.JSONArray
import com.luckycry.blackearstud.xposed.WechatThemeManager
import com.luckycry.blackearstud.xposed.MomentsContactPicker
import com.luckycry.blackearstud.xposed.CloseFriendRuntime
import com.luckycry.blackearstud.xposed.CloseFriendPosts
import com.luckycry.blackearstud.xposed.CloseFriendPolicy
import com.luckycry.blackearstud.payment.PaymentPreferenceSchema
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp

/** Horizontal page-swipe container for the five home tabs. Vertical scroll and controls win. */
private class HomeSwipeFrame(context: Context) : FrameLayout(context) {
    var swipeEnabled = false
    var transitionActive = false
    var blockedView: View? = null
    var onStart: () -> Unit = {}
    var onDrag: (Float) -> Unit = {}
    var onCommit: (Float, Boolean) -> Unit = { _, _ -> }
    var onCancel: () -> Unit = {}
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var active = false
    private var blocked = false
    private var firstDragPending = false
    private var ownsSequence = false
    private val location = IntArray(2)

    private fun inside(view: View?, rawX: Float, rawY: Float): Boolean {
        if (view == null) return false
        view.getLocationInWindow(location)
        return rawX >= location[0] && rawX <= location[0] + view.width &&
            rawY >= location[1] && rawY <= location[1] + view.height
    }

    private fun controlUnder(view: View, rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE) return false
        view.getLocationInWindow(location)
        if (rawX < location[0] || rawX > location[0] + view.width ||
            rawY < location[1] || rawY > location[1] + view.height) return false
        if (view is EditText || view is SeekBar || view is Spinner) return true
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                if (controlUnder(view.getChildAt(index), rawX, rawY)) return true
            }
        }
        return false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(ev)
        // The intercepting MOVE is sent to the former child as CANCEL, not to
        // onTouchEvent. Apply that first sample only after child cancellation.
        if (firstDragPending) {
            firstDragPending = false
            if (active) onDrag((ev.rawX - downX) / width.coerceAtLeast(1))
        }
        return handled
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!swipeEnabled) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                downTime = SystemClock.uptimeMillis()
                active = false
                firstDragPending = false
                blocked = inside(blockedView, ev.rawX, ev.rawY) ||
                    (!transitionActive && controlUnder(this, ev.rawX, ev.rawY))
                // Translating/faded pages must not receive clicks until settled.
                // Keep ownership through UP even if the animation ends meanwhile.
                ownsSequence = transitionActive && !blocked
            }
            MotionEvent.ACTION_MOVE -> {
                if (blocked) return false
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!active && abs(dx) > slop && abs(dx) > abs(dy) * 1.25f) {
                    active = true
                    firstDragPending = !ownsSequence
                    onStart()
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
        }
        return active || ownsSequence
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!swipeEnabled) return false
        if (ev.actionMasked == MotionEvent.ACTION_MOVE && ownsSequence && !active) {
            val dx = ev.rawX - downX
            val dy = ev.rawY - downY
            if (abs(dx) > slop && abs(dx) > abs(dy) * 1.25f) {
                active = true
                onStart()
                parent?.requestDisallowInterceptTouchEvent(true)
            }
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (active) {
                firstDragPending = false
                onDrag((ev.rawX - downX) / width.coerceAtLeast(1))
                return true
            }
            MotionEvent.ACTION_UP -> if (active) {
                active = false
                val fraction = (ev.rawX - downX) / width.coerceAtLeast(1)
                val quick = SystemClock.uptimeMillis() - downTime < 260L &&
                    abs(ev.rawX - downX) > slop * 2
                onCommit(fraction, quick)
                return true
            }
            MotionEvent.ACTION_CANCEL -> if (active) {
                active = false
                onCancel()
                return true
            }
        }
        return active || ownsSequence
    }
}

/** Native settings backed by the same process-local repository used by every runtime. */
object HostSettingsScreen {
    internal const val BACKUP_REQUEST = 0x5351
    internal data class ProfileData(val name: String?, val id: String?, val avatar: Bitmap?)
    private var current = WeakReference<Session>(null)
    @Volatile private var settings: HostSettingsStore? = null
    @Volatile private var backupResultOwners: List<Class<*>> = emptyList()
    @Volatile private var profileReader: (() -> ProfileData?)? = null
    internal fun configure(store: HostSettingsStore) { settings = store }
    internal fun onCloseFriendRevealEnded(account: String, until: Long) {
        current.get()?.revealEnded(account, until)
    }
    internal fun configureProfile(reader: () -> ProfileData?) { profileReader = reader }
    internal fun configureBackupResults(owners: List<Class<*>>) { backupResultOwners = owners.toList() }
    internal fun onBackupActivityResult(activity: Activity?, requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != BACKUP_REQUEST) return false
        val session = current.get() ?: return true
        if (activity != null && session.owner.get() !== activity) return true
        session.onBackupActivityResult(resultCode, data)
        return true
    }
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

    internal fun showCloseFriends(activity: Activity, list: Boolean) {
        if (activity.isFinishing || activity.isDestroyed || current.get()?.isShowing() == true) return
        current = WeakReference(Session(activity).also { it.openFriends(list) })
    }

    private enum class Page(val title: String) {
        HOME("黑耳钉"), PAYMENT("红包转账"), MODULE_LOGS("模块日志"),
        COMPOSER_CAPSULE(ModuleColorForm.Field.COMPOSER_CAPSULE.title),
        COMPOSER_HINT("转文字提示样式"),
        MOMENTS_TIME_COLOR("发布时间颜色"), MOMENTS("朋友圈"), MOMENTS_NOTIFY("朋友圈发布通知"), MOMENTS_RETENTION("朋友圈防撤回"), MOMENTS_FAKE("朋友圈伪集赞"), MOMENTS_SWIPE_MENU("朋友圈左滑菜单"), MOMENTS_ADS("去除朋友圈广告"), LOCAL_MESSAGE_EDIT("修改聊天记录"), CHAT("聊天"), OTHER("其他"), BEAUTY("美化"), GROUP("群聊"), CONTACTS("联系人"), PROFILE_ID("显示好友/群聊 ID"), OPEN_DETAILS("打开详情"), FRIEND_ADDED_TIME("展示添加好友时间"),
        ROUND_AVATAR("圆形头像"), WECHAT_THEME("微信主题"), THEME("主题"), GROUP_HISTORY("历史发言记录"), GROUP_MONITOR("群员监控"), INVITE_DETAILS("邀请详情"), MEMBER_TITLE("群员头衔"),
        CHAT_QUICK_ACTIONS("聊天快捷项"), CHAT_QUICK_ACTIONS_PERSONAL("个人聊天快捷项"), CHAT_QUICK_ACTIONS_GROUP("群聊快捷项"),
        ANTI_RECALL("消息防撤回"), MESSAGE_TIME("消息显示时间"), TIME_OPTIONS("时间显示样式"),
        LOCAL_MESSAGE_TIME("修改消息时间"), CLOSE_FRIENDS("密友"),
        FRIEND_SURFACES("更多隐藏场景"), FRIEND_MOMENTS("朋友圈隐藏"), FRIEND_SEARCH("搜索隐藏"), FRIEND_ALERTS("密友消息提醒"), FRIEND_QUICK("密友快捷功能"),
        DISABLE_PAT("禁止拍一拍"), AUTO_VOICE_TEXT("语音自动转文本"), AUTO_ORIGINAL_IMAGE("自动查看原图"), NO_TYPING_STATUS("不发送输入状态"), UNFOLD("阻止消息折叠"), FAKE_CAMERA("模拟相机扫码"), ARTICLE_ADS("屏蔽文章广告"), WEB_MENU("网页菜单排序"), GAMES("自定义骰子猜拳"), LIQUID_GLASS("液态玻璃效果"), MINIAPP("小程序");
        fun parent() = when (this) {
            ANTI_RECALL, MESSAGE_TIME, UNFOLD, DISABLE_PAT, LOCAL_MESSAGE_EDIT, LOCAL_MESSAGE_TIME, AUTO_VOICE_TEXT, AUTO_ORIGINAL_IMAGE, NO_TYPING_STATUS, CHAT_QUICK_ACTIONS, COMPOSER_HINT -> CHAT
            CHAT_QUICK_ACTIONS_PERSONAL, CHAT_QUICK_ACTIONS_GROUP -> CHAT_QUICK_ACTIONS
            MODULE_LOGS -> HOME
            COMPOSER_CAPSULE -> BEAUTY
            MOMENTS_TIME_COLOR -> MOMENTS
            TIME_OPTIONS -> MESSAGE_TIME
            FAKE_CAMERA, GAMES, ARTICLE_ADS, WEB_MENU -> OTHER
            ROUND_AVATAR, WECHAT_THEME -> BEAUTY
            THEME -> BEAUTY
            LIQUID_GLASS -> BEAUTY
            GROUP_HISTORY, GROUP_MONITOR, INVITE_DETAILS, MEMBER_TITLE -> GROUP
            PROFILE_ID, OPEN_DETAILS, FRIEND_ADDED_TIME, CLOSE_FRIENDS -> CONTACTS
            FRIEND_SURFACES, FRIEND_MOMENTS, FRIEND_SEARCH, FRIEND_ALERTS, FRIEND_QUICK -> CLOSE_FRIENDS
            MOMENTS_NOTIFY, MOMENTS_RETENTION, MOMENTS_FAKE, MOMENTS_SWIPE_MENU, MOMENTS_ADS -> MOMENTS
            CHAT, OTHER, BEAUTY, GROUP, CONTACTS, MOMENTS, PAYMENT, MINIAPP -> HOME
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
        val localMessageTime: Boolean = false,
        val moduleNavGlass: Boolean = true,
        val composerHintEnabled: Boolean = false,
        val composerHint: ComposerHintOptions = ComposerHintOptions(),
        val liquidGlass: LiquidGlassOptions = LiquidGlassOptions(),
        val closeFriendAccount: String = "",
        val closeFriendIds: List<String> = emptyList(),
        val closeFriendHideConversations: Boolean = CloseFriendOptions.DEFAULT_HIDE_CONVERSATIONS,
        val closeFriendHideContacts: Boolean = CloseFriendOptions.DEFAULT_HIDE_CONTACTS,
        val closeFriendHideAtSomeone: Boolean = CloseFriendOptions.DEFAULT_HIDE_AT_SOMEONE,
        val closeFriendHideHistory: Boolean = CloseFriendOptions.DEFAULT_HIDE_HISTORY,
        val closeFriendShakeToHide: Boolean = CloseFriendOptions.DEFAULT_SHAKE_TO_HIDE,
        val closeFriendRevealUntil: Long = 0L,
        val closeFriendSwitches: Set<FriendSwitch> = emptySet(),
        val closeFriendControls: CloseFriendOptions.Controls = CloseFriendOptions.Controls()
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
                bundle.getBoolean(HostSettingsStore.KEY_LOCAL_MESSAGE_TIME, false),
                bundle.getBoolean(ModuleColorOptions.KEY_NAV_GLASS, true),
                bundle.getBoolean(ComposerHintOptions.KEY_ENABLED, false),
                runCatching { ComposerHintOptions.fromBundle(bundle).normalized() }.getOrNull() ?: ComposerHintOptions(),
                runCatching { LiquidGlassOptions.fromBundle(bundle) }.getOrDefault(LiquidGlassOptions()),
                bundle.getString("closeFriendAccount", "") ?: "",
                runCatching {
                    val list = JSONArray(bundle.getString("closeFriendIds", "[]") ?: "[]")
                    (0 until list.length()).map { list.getString(it) }.filter(CloseFriendOptions::validId).distinct().take(500)
                }.getOrDefault(emptyList()),
                bundle.getBoolean(CloseFriendOptions.KEY_HIDE_CONVERSATIONS, CloseFriendOptions.DEFAULT_HIDE_CONVERSATIONS),
                bundle.getBoolean(CloseFriendOptions.KEY_HIDE_CONTACTS, CloseFriendOptions.DEFAULT_HIDE_CONTACTS),
                bundle.getBoolean(CloseFriendOptions.KEY_HIDE_AT_SOMEONE, CloseFriendOptions.DEFAULT_HIDE_AT_SOMEONE),
                bundle.getBoolean(CloseFriendOptions.KEY_HIDE_HISTORY, CloseFriendOptions.DEFAULT_HIDE_HISTORY),
                bundle.getBoolean(CloseFriendOptions.KEY_SHAKE_TO_HIDE, CloseFriendOptions.DEFAULT_SHAKE_TO_HIDE),
                bundle.getLong(CloseFriendOptions.KEY_TEMP_REVEAL_UNTIL, 0L),
                FriendSwitch.entries.filter { bundle.getBoolean(it.key, it.default) }.toSet(),
                CloseFriendOptions.Controls.parse(bundle.getString(CloseFriendOptions.KEY_CONTROLS)) ?: CloseFriendOptions.Controls())
        }
    }

    private class Session(activity: Activity) {
        val owner = WeakReference(activity)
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
        private var swipeFrame: HomeSwipeFrame? = null
        private var homeTab = 0
        private data class TabTransition(
            val startTab: Int,
            val targetTab: Int,
            val direction: Int,
            val outgoing: ScrollView,
            val outgoingContent: LinearLayout,
            val width: Float,
            val accessibility: Int,
            val pendingScroll: Int?,
            var anchorPosition: Float = startTab.toFloat(),
            var anchorProgress: Float = 0f,
            var progress: Float = 0f
        )
        private data class PageNavigationTransition(val bitmap: Bitmap, val overlay: ImageView)
        private var activeTabTransition: TabTransition? = null
        private var tabAnimator: ValueAnimator? = null
        private var renderingTabPreview = false
        private var tabRenderDeferred = false
        private var activePageNavigationTransition: PageNavigationTransition? = null
        private var swipeStartTab: Int? = null
        private var swipeOffset = 0f
        private var swipeWasTakeover = false
        private var homeQuery = ""
        private var page = Page.HOME
        private var timeDraft: TimeOptionsForm.Draft? = null
        private var titleDraft: MemberTitleForm.Draft? = null
        private var recallDraft: RecallStyleForm.Draft? = null
        private val momentsDrafts = mutableMapOf<MomentsForm.Section, MomentsForm.Draft>()
        private var state = State()
        private var revealTimer: kotlinx.coroutines.Job? = null
        private var profile: ProfileData? = null
        private var profileLoading = false
        private var profileLoaded = false
        private var profileGeneration = 0L
        private var busy = false
        private var styleSaving = false
        private var uiStyle = ModuleUiStyle.read(app)
        private var pageTransition = ModuleUiStyle.readPageTransition(app)
        private var failureCode: String? = null
        private var migrationNotice: String? = null
        private var moduleColorDraft: ModuleColorForm.Draft? = null
        private var composerHintDraft: ComposerHintForm.Draft? = null
        private var momentsTimeLightDraft: String? = null
        private var momentsTimeDarkDraft: String? = null
        private var chatQuickActionsDraft: ChatQuickActionOptions.Draft? = null
        private var closed = false
        private var pendingBackupExport: Boolean? = null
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
        private val editable get() = state.ready && !state.saving && !busy && !styleSaving && pendingBackupExport == null
        private val styleEditable get() = !closed && !state.saving && !busy && !styleSaving && pendingBackupExport == null
        fun isShowing() = dialog?.isShowing == true

        private var pendingList = false
        fun openFriends(list: Boolean) {
            pendingList = list
            page = Page.CLOSE_FRIENDS
            open()
        }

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
                val frame = HomeSwipeFrame(activity).apply { setBackgroundColor(this@Session.background) }
                swipeFrame = frame
                backgroundRoot = frame
                frame.addView(scroll, FrameLayout.LayoutParams(-1, -1))
                homeNavigation = SettingsHome.createNavigation(activity, scroll).also { bar ->
                    frame.addView(bar, FrameLayout.LayoutParams(-1, dp(64), Gravity.BOTTOM).apply {
                        setMargins(dp(24), 0, dp(24), dp(12))
                    })
                }
                frame.blockedView = homeNavigation
                frame.onStart = ::beginHomeSwipe
                frame.onDrag = ::updateHomeSwipe
                frame.onCommit = ::settleHomeSwipe
                frame.onCancel = ::cancelHomeSwipe
                SettingsHome.setNavigationDragStartListener(homeNavigation) { position ->
                    stopTabAnimator()
                    swipeStartTab = null
                    swipeOffset = 0f
                    SettingsHome.setNavigationDrag(homeNavigation, position)
                }
                SettingsHome.setNavigationDragListener(homeNavigation, ::updateNavigationSwipe)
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
            profileGeneration++
            profile = null
            profileLoaded = false
            profileLoading = false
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
            scrollView?.animate()?.cancel()
            clearTabTransition(restoreStart = false)
            clearPageNavigationTransition()
            swipeStartTab = null
            scrollView = null; renderedPage = null; pageScroll.clear()
            swipeFrame?.swipeEnabled = false
            swipeFrame?.blockedView = null
            swipeFrame = null
            backgroundRoot = null
            content?.removeAllViews()
            content = null
            homeNavigation?.removeAllViews(); homeNavigation = null
            runCatching { dialog?.dismiss() }
            dialog = null
            owner.clear()
            if (current.get() === this) current.clear()
            SettingsHome.resetNavigation()
        }

        private fun back() { if (page == Page.HOME) close() else navigate(page.parent()) }
        private fun navigate(target: Page) {
            if (page != target) {
                chatQuickActionsDraft = null
                moduleColorDraft = null
            }
            val previous = page
            clearTabTransition(restoreStart = false)
            swipeStartTab = null
            SettingsHome.setNavigationDrag(homeNavigation, null)
            clearPageNavigationTransition()
            val snapshot = if (previous != target && pageTransition != ModuleUiStyle.PageTransition.NONE)
                capturePageNavigation() else null
            page = target
            render()
            if (snapshot != null) animatePageNavigation(snapshot, previous, target)
        }

        private fun capturePageNavigation(): PageNavigationTransition? {
            val scroll = scrollView ?: return null
            val activity = owner.get() ?: return null
            val width = scroll.width
            val height = scroll.height
            if (width <= 0 || height <= 0) return null
            val bitmap = runCatching { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
            if (runCatching { scroll.draw(Canvas(bitmap)) }.isFailure) {
                bitmap.recycle()
                return null
            }
            return PageNavigationTransition(bitmap, ImageView(activity).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_XY
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        }

        private fun animatePageNavigation(transition: PageNavigationTransition, previous: Page, target: Page) {
            val frame = swipeFrame ?: return clearPageNavigationTransition(transition)
            val scroll = scrollView ?: return clearPageNavigationTransition(transition)
            val width = scroll.width.toFloat().coerceAtLeast(1f)
            val direction = if (target == previous.parent()) -1f else 1f
            frame.addView(transition.overlay, 1, FrameLayout.LayoutParams(-1, -1))
            activePageNavigationTransition = transition
            homeNavigation?.bringToFront()
            scroll.animate().cancel()
            transition.overlay.animate().cancel()
            when (pageTransition) {
                ModuleUiStyle.PageTransition.AOSP -> {
                    transition.overlay.translationX = 0f
                    transition.overlay.alpha = 1f
                    scroll.translationX = direction * width * .10f
                    scroll.alpha = .92f
                    transition.overlay.animate().translationX(-direction * width * .12f).alpha(0f)
                        .setDuration(230L).start()
                    scroll.animate().translationX(0f).alpha(1f).setDuration(260L)
                        .withEndAction { clearPageNavigationTransition(transition) }.start()
                }
                ModuleUiStyle.PageTransition.FADE -> {
                    scroll.translationX = 0f
                    scroll.alpha = 0f
                    transition.overlay.alpha = 1f
                    transition.overlay.animate().alpha(0f).setDuration(210L).start()
                    scroll.animate().alpha(1f).setDuration(230L)
                        .withEndAction { clearPageNavigationTransition(transition) }.start()
                }
                ModuleUiStyle.PageTransition.NONE -> clearPageNavigationTransition(transition)
            }
        }

        private fun clearPageNavigationTransition(expected: PageNavigationTransition? = null) {
            val active = activePageNavigationTransition
            if (expected != null && active != null && active !== expected) return
            val transition = active ?: expected ?: return
            if (active === transition) activePageNavigationTransition = null
            transition.overlay.animate().cancel()
            (transition.overlay.parent as? ViewGroup)?.removeView(transition.overlay)
            transition.overlay.setImageDrawable(null)
            if (!transition.bitmap.isRecycled) transition.bitmap.recycle()
            scrollView?.apply { animate().cancel(); translationX = 0f; alpha = 1f }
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
            // Async profile/store completions must not rebuild a page mid-gesture.
            // Coalesce them and redraw the final page after commit or cancellation.
            if (activeTabTransition != null && !renderingTabPreview) {
                tabRenderDeferred = true
                return
            }
            revealTimer?.cancel(); revealTimer = null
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
            swipeFrame?.blockedView = homeNavigation
            swipeFrame?.swipeEnabled = page == Page.HOME && !closed
            if (page != Page.HOME) scrollView?.translationX = 0f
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
                Page.LOCAL_MESSAGE_TIME -> {
                    toggle("修改消息时间", state.localMessageTime, HostSettingsStore.KEY_LOCAL_MESSAGE_TIME)
                    note("长按文字或引用消息，选择“修改消息时间”。保存后仅在本机显示，不改变消息顺序。再次长按可恢复原时间。")
                    note("无需开启“消息显示时间”。开启后沿用其格式和位置。关闭修改开关只隐藏修改，最多保留 256 条、90 天。")
                }
                Page.CONTACTS -> contactsSwitches()
                Page.CLOSE_FRIENDS -> closeFriendSettings()
                Page.FRIEND_SURFACES, Page.FRIEND_MOMENTS, Page.FRIEND_SEARCH, Page.FRIEND_ALERTS, Page.FRIEND_QUICK -> closeFriendSection(page)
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
                Page.LIQUID_GLASS -> liquidGlassPage()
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
                    note("群成员资料页的「进群邀请者」直接显示邀请人在本群的昵称，点击即可查看对方资料。未设置群昵称时显示微信昵称或备注。")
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
                Page.MINIAPP -> miniappSwitches()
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

        private fun switchHomeTab(target: Int) {
            clearPageNavigationTransition()
            val active = activeTabTransition
            if (active != null && (target == active.startTab || target == active.targetTab)) {
                settleTabTransition(active, commit = target == active.targetTab, progress = active.progress)
                return
            }
            if (active != null) clearTabTransition(restoreStart = active.progress < .5f, preserveNavigation = true)
            if (target !in 0 until 5 || target == homeTab) {
                SettingsHome.setNavigationDrag(homeNavigation, null)
                return
            }
            if (pageTransition == ModuleUiStyle.PageTransition.NONE) {
                homeTab = target
                render()
                SettingsHome.setNavigationDrag(homeNavigation, null)
                return
            }
            val transition = beginTabTransition(homeTab, target) ?: run {
                homeTab = target
                render()
                SettingsHome.setNavigationDrag(homeNavigation, null)
                return
            }
            settleTabTransition(transition, commit = true, progress = 0f)
        }

        private fun beginTabTransition(startTab: Int, targetTab: Int): TabTransition? {
            clearPageNavigationTransition()
            val frame = swipeFrame ?: return null
            val outgoing = scrollView ?: return null
            val outgoingContent = content ?: return null
            val activity = owner.get() ?: return null
            val width = outgoing.width.takeIf { it > 0 } ?: frame.width
            val height = outgoing.height.takeIf { it > 0 } ?: frame.height
            if (width <= 0 || height <= 0 || targetTab !in 0 until 5 || targetTab == startTab) return null
            val navigationStart = SettingsHome.navigationPosition(homeNavigation) ?: startTab.toFloat()
            val transition = TabTransition(startTab, targetTab,
                if (targetTab > startTab) 1 else -1, outgoing, outgoingContent,
                width.toFloat(), outgoing.importantForAccessibility,
                if (scrollRestore != null) pageScroll[Page.HOME] else null)
            // Retain the laid-out outgoing hierarchy and its hardware display lists.
            // Never allocate or software-rasterize a full-screen bitmap during a swipe.
            val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val scroll = ScrollView(activity).apply {
                isFillViewport = true
                setBackgroundColor(this@Session.background)
                fitsSystemWindows = false
                addView(root, LinearLayout.LayoutParams(-1, -2))
            }
            outgoing.fling(0)
            if (scrollRestore == null) pageScroll[Page.HOME] = outgoing.scrollY.coerceAtLeast(0)
            cancelScrollRestore()
            outgoing.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            frame.addView(scroll, frame.indexOfChild(outgoing) + 1, FrameLayout.LayoutParams(-1, -1))
            homeNavigation?.bringToFront()
            activeTabTransition = transition
            frame.transitionActive = true
            scrollView = scroll
            content = root
            renderedPage = null
            SettingsHome.setNavigationTransition(homeNavigation, true)
            SettingsHome.setNavigationDrag(homeNavigation, navigationStart)
            SettingsHome.setNavigationBackdrop(homeNavigation, scroll)
            homeTab = targetTab
            scroll.translationX = if (pageTransition == ModuleUiStyle.PageTransition.AOSP)
                transition.direction * width.toFloat() else 0f
            scroll.alpha = if (pageTransition == ModuleUiStyle.PageTransition.FADE) 0f else 1f
            renderingTabPreview = true
            try { render() } finally { renderingTabPreview = false }
            return transition
        }

        private fun stopTabAnimator() {
            val previous = tabAnimator
            tabAnimator = null
            previous?.cancel()
        }

        // The bar reports only real touch samples, never our own animation writes.
        // Reuse a pair while the finger stays between its endpoints. On a fast
        // crossing skip intermediate tab builds instead of rendering them in a loop.
        private fun updateNavigationSwipe(position: Float) {
            if (closed || page != Page.HOME || pageTransition == ModuleUiStyle.PageTransition.NONE) return
            val active = activeTabTransition
            if (active != null) {
                val progress = (position - active.startTab) / (active.targetTab - active.startTab)
                if (progress in 0f..1f) {
                    moveTabTransition(active, progress, position)
                    return
                }
                clearTabTransition(restoreStart = progress < 0f, preserveNavigation = true)
            }
            val start = homeTab
            val target = if (position > start) kotlin.math.ceil(position).toInt() else position.toInt()
            if (target == start) return
            val pair = beginTabTransition(start, target) ?: return
            moveTabTransition(pair, (position - start) / (target - start), position)
        }

        private fun beginHomeSwipe() {
            val transition = activeTabTransition
            stopTabAnimator()
            swipeStartTab = transition?.startTab ?: homeTab
            swipeWasTakeover = transition != null
            // Take over an interrupted settle at its actual, already-drawn position.
            swipeOffset = transition?.let { -it.direction * it.progress } ?: 0f
            if (transition != null) {
                transition.anchorProgress = transition.progress
                transition.anchorPosition = SettingsHome.navigationPosition(homeNavigation)
                    ?: (transition.startTab + (transition.targetTab - transition.startTab) * transition.progress)
            }
        }

        private fun updateHomeSwipe(fraction: Float) {
            if (swipeStartTab == null) beginHomeSwipe()
            val startTab = swipeStartTab ?: homeTab.also { swipeStartTab = it }
            val displacement = swipeOffset + fraction
            val active = activeTabTransition
            if (active != null && active.startTab == startTab &&
                displacement * active.direction < -1f) {
                // Cross the completed page boundary without dropping the remaining
                // finger displacement; a fast repeated swipe can reach the next tab.
                clearTabTransition(restoreStart = false)
                swipeStartTab = active.targetTab
                swipeOffset = displacement + active.direction - fraction
                updateHomeSwipe(fraction)
                return
            }
            val target = when {
                displacement < 0f -> if (active?.startTab == startTab && active.direction > 0)
                    active.targetTab else startTab + 1
                displacement > 0f -> if (active?.startTab == startTab && active.direction < 0)
                    active.targetTab else startTab - 1
                else -> null
            }
            val progress = abs(displacement).coerceIn(0f, 1f)
            if (pageTransition != ModuleUiStyle.PageTransition.NONE && target != null && target in 0 until 5) {
                var transition = activeTabTransition
                if (transition != null && transition.targetTab != target) {
                    clearTabTransition(restoreStart = true)
                    transition = null
                }
                if (transition == null) transition = beginTabTransition(startTab, target)
                if (transition != null) {
                    // A third-tab tap can retarget the pill from between two slots.
                    // Anchor the new drag there and still hit both endpoints exactly.
                    val anchor = transition.anchorProgress
                    val origin = transition.anchorPosition
                    val position = when {
                        progress > anchor -> origin + (target - origin) * ((progress - anchor) / (1f - anchor))
                        progress < anchor -> startTab + (origin - startTab) * (progress / anchor)
                        else -> origin
                    }
                    moveTabTransition(transition, progress, position)
                    return
                }
            } else if (activeTabTransition != null) {
                clearTabTransition(restoreStart = true)
            }
            SettingsHome.setNavigationDrag(homeNavigation, startTab - displacement.coerceIn(-1f, 1f))
        }

        private fun moveTabTransition(transition: TabTransition, progress: Float, navigationPosition: Float) {
            if (activeTabTransition !== transition) return
            val width = transition.width
            val scroll = scrollView ?: return
            val position = progress.coerceIn(0f, 1f)
            transition.progress = position
            when (pageTransition) {
                ModuleUiStyle.PageTransition.AOSP -> {
                    scroll.translationX = transition.direction * (1f - position) * width
                    scroll.alpha = 1f
                    transition.outgoing.translationX = -transition.direction * position * width
                    transition.outgoing.alpha = 1f
                }
                ModuleUiStyle.PageTransition.FADE -> {
                    scroll.translationX = 0f
                    scroll.alpha = position
                    transition.outgoing.translationX = 0f
                    transition.outgoing.alpha = 1f
                }
                ModuleUiStyle.PageTransition.NONE -> Unit
            }
            if (SettingsHome.navigationPosition(homeNavigation) != navigationPosition) {
                SettingsHome.setNavigationDrag(homeNavigation, navigationPosition)
            }
        }

        private fun settleHomeSwipe(fraction: Float, quick: Boolean) {
            if (swipeStartTab == null) beginHomeSwipe()
            updateHomeSwipe(fraction)
            val startTab = swipeStartTab ?: homeTab
            val displacement = (swipeOffset + fraction).coerceIn(-1f, 1f)
            swipeStartTab = null
            swipeOffset = 0f
            val threshold = if (quick) 0.08f else 0.18f
            val expectedTarget = when {
                displacement < 0f -> startTab + 1
                displacement > 0f -> startTab - 1
                else -> startTab
            }
            if (pageTransition == ModuleUiStyle.PageTransition.NONE) {
                if (expectedTarget in 0 until 5 && abs(displacement) >= threshold) switchHomeTab(expectedTarget)
                SettingsHome.setNavigationDrag(homeNavigation, null)
                return
            }
            val transition = activeTabTransition
            if (transition == null || transition.startTab != startTab) {
                SettingsHome.setNavigationDrag(homeNavigation, null)
                return
            }
            val commit = if (swipeWasTakeover) {
                if (quick && abs(fraction) >= .08f) fraction * transition.direction < 0f
                else transition.progress >= .5f
            } else expectedTarget == transition.targetTab && abs(displacement) >= threshold
            swipeWasTakeover = false
            settleTabTransition(transition, commit, transition.progress)
        }

        private fun cancelHomeSwipe() {
            swipeStartTab = null
            swipeOffset = 0f
            val transition = activeTabTransition
            if (transition == null) {
                SettingsHome.setNavigationDrag(homeNavigation, null)
                return
            }
            val commit = swipeWasTakeover && transition.progress >= .5f
            swipeWasTakeover = false
            settleTabTransition(transition, commit = commit, progress = transition.progress)
        }

        private fun settleTabTransition(transition: TabTransition, commit: Boolean, progress: Float) {
            if (activeTabTransition !== transition) return
            stopTabAnimator()
            val startProgress = progress.coerceIn(0f, 1f)
            val endProgress = if (commit) 1f else 0f
            val startPosition = SettingsHome.navigationPosition(homeNavigation)
                ?: (transition.startTab + (transition.targetTab - transition.startTab) * startProgress)
            val endPosition = (if (commit) transition.targetTab else transition.startTab).toFloat()
            if (startProgress == endProgress && startPosition == endPosition) {
                clearTabTransition(restoreStart = !commit)
                return
            }
            val animation = ValueAnimator.ofFloat(0f, 1f)
            animation.duration = (280f * abs(endProgress - startProgress)).toLong().coerceAtLeast(110L)
            animation.interpolator = android.view.animation.Interpolator { input ->
                val x = 9.486833f * input.coerceIn(0f, 1f)
                val end = 1f - (1f + 9.486833f) * exp(-9.486833)
                ((1f - (1f + x) * exp(-x.toDouble())) / end).toFloat().coerceIn(0f, 1f)
            }
            animation.addUpdateListener { value ->
                if (tabAnimator === animation && activeTabTransition === transition) {
                    val t = (value.animatedValue as Float).coerceIn(0f, 1f)
                    moveTabTransition(transition, startProgress + (endProgress - startProgress) * t,
                        startPosition + (endPosition - startPosition) * t)
                }
            }
            animation.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animator: Animator) {
                    if (tabAnimator !== animation || activeTabTransition !== transition) return
                    tabAnimator = null
                    clearTabTransition(restoreStart = !commit)
                    SettingsHome.setNavigationDrag(homeNavigation, null)
                }
            })
            tabAnimator = animation
            animation.start()
        }

        private fun clearTabTransition(restoreStart: Boolean, preserveNavigation: Boolean = false) {
            val transition = activeTabTransition ?: return
            val position = if (preserveNavigation) SettingsHome.navigationPosition(homeNavigation) else null
            activeTabTransition = null
            swipeFrame?.transitionActive = false
            stopTabAnimator()
            if (restoreStart && !closed) {
                cancelScrollRestore()
                scrollView?.let { (it.parent as? ViewGroup)?.removeView(it) }
                scrollView = transition.outgoing
                content = transition.outgoingContent
                homeTab = transition.startTab
                renderedPage = Page.HOME
                pageScroll[Page.HOME] = transition.pendingScroll ?: transition.outgoing.scrollY.coerceAtLeast(0)
                if (transition.pendingScroll != null) restorePageScroll()
                SettingsHome.selectNavigation(homeNavigation, homeTab)
            } else {
                (transition.outgoing.parent as? ViewGroup)?.removeView(transition.outgoing)
            }
            transition.outgoing.importantForAccessibility = transition.accessibility
            scrollView?.apply { translationX = 0f; alpha = 1f }
            SettingsHome.setNavigationBackdrop(homeNavigation, scrollView)
            SettingsHome.setNavigationTransition(homeNavigation, false)
            if (position != null) SettingsHome.setNavigationDrag(homeNavigation, position)
            if (tabRenderDeferred) {
                tabRenderDeferred = false
                if (!closed) render()
            }
        }

        private fun moduleVersionLabel(): String =
            "${com.luckycry.blackearstud.BuildConfig.VERSION_NAME} (${com.luckycry.blackearstud.BuildConfig.VERSION_CODE})"

        private fun moduleBuildTimeLabel(): String = runCatching {
            java.time.Instant.parse(com.luckycry.blackearstud.BuildConfig.BUILD_TIME_UTC)
                .atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"))
        }.getOrDefault("未知")

        private fun showHomeLearnMore(activity: Activity) {
            val summary = runCatching { RuntimeDiagnostics.summary() }.getOrDefault("运行状态尚未就绪")
            val message = android.widget.TextView(activity).apply {
                text = "当前模块运行状态：\n\n$summary"
                textSize = 12f
                setTextColor(ink)
                setTextIsSelectable(true)
                setPadding((16 * activity.resources.displayMetrics.density).toInt(),
                    (12 * activity.resources.displayMetrics.density).toInt(),
                    (16 * activity.resources.displayMetrics.density).toInt(),
                    (12 * activity.resources.displayMetrics.density).toInt())
            }
            val scroll = android.widget.ScrollView(activity).apply { addView(message) }
            AlertDialog.Builder(activity, if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("黑耳钉说明")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .show()
        }

        private fun renderHome(activity: Activity, root: LinearLayout) {
            val navigation = homeNavigation ?: return
            val categories = listOf(SettingsHome.Entry("联系人", "4 项功能", "CONTACTS"), SettingsHome.Entry("聊天", "12 项功能", "CHAT"), SettingsHome.Entry("群聊", "4 项功能", "GROUP"),
                SettingsHome.Entry("朋友圈", "6 项功能", "MOMENTS"), SettingsHome.Entry("红包转账", "5 项功能", "PAYMENT"), SettingsHome.Entry("美化", "6 项功能", "BEAUTY"), SettingsHome.Entry("其他", "10 项功能", "OTHER"), SettingsHome.Entry("小程序", "5 项功能", "MINIAPP"))
            val features = listOf("朋友圈单击不关闭视频" to Page.MOMENTS, "禁用朋友圈折叠" to Page.MOMENTS, "强开实况照片" to Page.MOMENTS, "二维码扫描记录" to Page.OTHER, "移除通话时聊天限制" to Page.CHAT, "主页侧滑面板" to Page.BEAUTY, "小程序移除开屏广告" to Page.MINIAPP, "小程序跳过激励广告" to Page.MINIAPP, "小程序跳过启动页面" to Page.MINIAPP, "小程序移除视频广告" to Page.MINIAPP, "小程序移除嵌入广告" to Page.MINIAPP, "视频号移除评论区广告" to Page.OTHER, "公众号去广告" to Page.OTHER, "视频号下载媒体" to Page.OTHER, "阻止消息折叠" to Page.UNFOLD, "只删会话不删记录" to Page.CHAT, "自定义转文字提示" to Page.COMPOSER_HINT, "消息防撤回" to Page.ANTI_RECALL,
                "消息显示时间" to Page.MESSAGE_TIME, "禁止拍一拍" to Page.DISABLE_PAT, "修改聊天记录" to Page.LOCAL_MESSAGE_EDIT, "修改消息时间" to Page.LOCAL_MESSAGE_TIME, "语音自动转文本" to Page.AUTO_VOICE_TEXT, "自动查看原图" to Page.AUTO_ORIGINAL_IMAGE, "不发送输入状态" to Page.NO_TYPING_STATUS, "聊天快捷项" to Page.CHAT_QUICK_ACTIONS,
                "朋友圈发布通知" to Page.MOMENTS_NOTIFY, "朋友圈防撤回" to Page.MOMENTS_RETENTION, "朋友圈伪集赞" to Page.MOMENTS_FAKE, "朋友圈左滑菜单" to Page.MOMENTS_SWIPE_MENU, "去除朋友圈广告" to Page.MOMENTS_ADS, "自定义骰子猜拳" to Page.GAMES,
                "模拟相机扫码" to Page.FAKE_CAMERA, "屏蔽文章广告" to Page.ARTICLE_ADS, "强制平板模式" to Page.OTHER, "禁用微信热更新" to Page.OTHER, "网页菜单排序" to Page.WEB_MENU, "复制链接置于最前" to Page.WEB_MENU, "网页外部应用栏京东置首" to Page.WEB_MENU, "用京东打开置于最前" to Page.WEB_MENU, "浏览器选择网格京东置首" to Page.WEB_MENU, "圆形头像" to Page.ROUND_AVATAR, "液态玻璃效果" to Page.LIQUID_GLASS, "themeMuse 主题" to Page.THEME, "历史发言记录" to Page.GROUP_HISTORY, "群员监控" to Page.GROUP_MONITOR, "邀请详情" to Page.INVITE_DETAILS, "群员头衔" to Page.MEMBER_TITLE, "密友" to Page.CLOSE_FRIENDS,
                "密友更多隐藏场景" to Page.FRIEND_SURFACES, "密友朋友圈隐藏" to Page.FRIEND_MOMENTS, "密友搜索隐藏" to Page.FRIEND_SEARCH,
                "密友消息提醒" to Page.FRIEND_ALERTS, "密友快捷功能" to Page.FRIEND_QUICK, "显示好友/群聊 ID" to Page.PROFILE_ID, "打开详情" to Page.OPEN_DETAILS, "展示添加好友时间" to Page.FRIEND_ADDED_TIME)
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
                onTab = { index -> switchHomeTab(index) },
                accentOverride = accent, selectedOverride = selectedSurface,
                bottomGlass = state.moduleNavGlass,
                versionLabel = moduleVersionLabel(),
                buildTimeLabel = moduleBuildTimeLabel(),
                onLearnMore = { showHomeLearnMore(activity) })
            when (homeTab) {
                SettingsHome.TAB_PLUGINS -> pluginPage()
                SettingsHome.TAB_LOGS -> moduleLogsPage()
                SettingsHome.TAB_SETTINGS -> {
                    settingsProfileCard()
                    settingsSection("界面")
                    settingsInfoRow("UI 组件库", if (styleSaving) "正在保存…" else uiStyle.label,
                        SettingsIcon.Kind.GRID, styleEditable) { chooseUiStyle() }
                    settingsInfoRow("页面过渡动画", pageTransition.label,
                        SettingsIcon.Kind.PLAY, styleEditable) { choosePageTransition() }
                    settingsToggleRow("底栏样式", "液态玻璃", state.moduleNavGlass,
                        ModuleColorOptions.KEY_NAV_GLASS)
                    if (failureCode != null) note("本机设置状态：$failureCode")
                    if (migrationNotice != null) note("旧版设置未能导入，可直接在本页重新设置。旧数据未删除。")
                    settingsSection("配置")
                    note("备份包含模块设置、二维码记录、抽屉布局和封面，不包含微信主题、聊天数据、日志、缓存和插件脚本。")
                    if (backupResultOwners.none { it.isInstance(activity) }) note("系统文件选择回调未就绪，本页暂时无法备份或恢复；请重启微信后重试，仍不可用请查看模块日志。")
                    settingsInfoRow("导出完整备份", "保存为 ZIP，不含微信主题",
                        SettingsIcon.Kind.GRID, styleEditable) { launchBackupPicker(export = true) }
                    settingsInfoRow("导入完整备份", "保留本机微信主题，完成后重启微信",
                        SettingsIcon.Kind.GRID, styleEditable) { confirmBackupImportPicker() }
                    settingsSection("关于")
                    settingsInfoRow("版本", moduleVersionLabel(), SettingsIcon.Kind.PLAY, false) { }
                    settingsInfoRow("构建时间", java.time.Instant.parse(com.luckycry.blackearstud.BuildConfig.BUILD_TIME_UTC)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss")), SettingsIcon.Kind.PLAY, false) { }
                    settingsInfoRow("GitHub", "97506643/WXerding", SettingsIcon.Kind.PUZZLE, true) {
                        runCatching { activity.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/97506643/WXerding"))) }
                    }
                }
            }
        }

        private fun launchBackupPicker(export: Boolean) {
            val activity = owner.get() ?: return
            if (!styleEditable || !backupPickerReady(activity)) return
            val intent = if (export) Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
                putExtra(Intent.EXTRA_TITLE, "BlackEarStud-module-backup.zip")
            } else Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/octet-stream"))
            }
            pendingBackupExport = export
            render()
            try { activity.startActivityForResult(intent, BACKUP_REQUEST) }
            catch (error: Exception) {
                pendingBackupExport = null
                render()
                showBackupMessage("无法打开系统文件选择器", error.message ?: "请检查系统文件管理器是否可用后重试。")
            }
        }

        private fun backupPickerReady(activity: Activity): Boolean {
            if (activity.isFinishing || activity.isDestroyed) return false
            if (backupResultOwners.any { it.isInstance(activity) }) return true
            showBackupMessage("备份暂不可用", "系统文件选择回调未就绪，当前页面无法接收选择结果。请重启微信后重试，仍不可用请查看模块日志。")
            return false
        }

        private fun confirmBackupImportPicker() {
            val activity = owner.get() ?: return
            if (!styleEditable || !backupPickerReady(activity)) return
            picker?.dismiss()
            picker = AlertDialog.Builder(activity, if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("导入完整备份")
                .setMessage("导入会替换模块设置、二维码记录、抽屉布局和封面。即使选择旧版备份，也会保留本机微信主题和启用状态。插件不会自动恢复或启用。建议先导出当前配置。是否继续？")
                .setNegativeButton("取消", null)
                .setPositiveButton("选择文件") { _, _ -> launchBackupPicker(export = false) }
                .show()
        }

        internal fun onBackupActivityResult(resultCode: Int, data: Intent?) {
            if (closed || pendingBackupExport == null) return
            val export = pendingBackupExport ?: return
            pendingBackupExport = null
            if (resultCode != Activity.RESULT_OK) { render(); return }
            val activity = owner.get() ?: return
            val uri = data?.data
            if (uri == null || uri.scheme != "content") {
                render()
                showBackupMessage("无法读取选择结果", "请选择系统文件选择器中的 ZIP 文件后重试。")
                return
            }
            val store = settings
            if (store == null || !styleEditable) {
                render()
                showBackupMessage("备份暂不可用", "模块设置服务未就绪或正在处理其他操作，请稍后重试。")
                return
            }
            busy = true
            render()
            picker?.dismiss()
            picker = AlertDialog.Builder(activity, if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(if (export) "正在导出备份" else "正在恢复备份")
                .setMessage("请等待处理完成，不要退出微信。")
                .setCancelable(false)
                .show()
            scope.launch {
                val result = try { withContext(Dispatchers.IO) {
                    runCatching {
                        if (export) {
                            val temp = File.createTempFile("blackearstud-backup-", ".zip", app.cacheDir)
                            var exportError: Throwable? = null
                            var cleanupWarning: String? = null
                            try {
                                FileOutputStream(temp).use { ModuleBackupArchive.export(app, store, it) }
                                val output = try {
                                    app.contentResolver.openOutputStream(uri, "wt")
                                } catch (error: Exception) {
                                    val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                                    throw IllegalStateException("无法打开系统选择的备份目标进行写入：$detail", error)
                                } ?: error("系统文件选择器未提供目标文件写入流；可改选 Download 或 Documents 下的普通文件夹后重试。")
                                try {
                                    output.use { FileInputStream(temp).use { input -> input.copyTo(it) } }
                                } catch (error: Exception) {
                                    val detail = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                                    throw IllegalStateException("备份 ZIP 已生成，但写入系统选择的目标文件失败：$detail", error)
                                }
                            } catch (error: Throwable) {
                                exportError = error
                                throw error
                            } finally {
                                val cleanup = runCatching {
                                    check(temp.delete() || !temp.exists()) { "备份临时文件清理失败：${temp.absolutePath}" }
                                }.exceptionOrNull()
                                if (cleanup != null) {
                                    if (exportError == null) cleanupWarning = "备份文件已写入，但模块缓存中的临时文件未能清理：${temp.absolutePath}"
                                    else exportError?.addSuppressed(cleanup)
                                }
                            }
                            "完整备份已导出，不含微信主题。" + (cleanupWarning?.let { "\n\n警告：$it" } ?: "")
                        } else {
                            val stream = app.contentResolver.openInputStream(uri) ?: error("无法读取所选文件")
                            val restored = stream.use { ModuleBackupArchive.restore(app, store, it) }
                            "备份已恢复，本机微信主题未变。请退出并重新启动微信全部进程。" +
                                (restored.warning?.let { "\n\n警告：$it" } ?: "") +
                                "\n\n关闭提示后将退出设置页面，下次打开时重新读取。"
                        }
                    }
                } } finally {
                    busy = false
                }
                if (closed || owner.get() !== activity || activity.isFinishing || activity.isDestroyed) return@launch
                val restored = !export && result.isSuccess
                if (!restored) render()
                val message = result.fold({ it }, { error -> buildString {
                    append(error.message ?: "备份文件无效或无法访问所选文件。")
                    error.suppressed.forEach { append("\n\n").append(it.message ?: it.javaClass.simpleName) }
                    if (!export) append("\n\n若提示回滚失败，请保留所示恢复目录，不要继续修改模块设置；请退出微信全部进程后检查。")
                } })
                showBackupMessage(if (result.isSuccess) { if (export) "备份已导出" else "备份已恢复" } else {
                    if (export) "导出失败" else "导入失败"
                }, message, closeAfter = restored)
            }
        }

        private fun showBackupMessage(title: String, message: String, closeAfter: Boolean = false) {
            val activity = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
            if (closed) return
            picker?.dismiss()
            val details = TextView(activity).apply {
                text = message; textSize = 15f; setTextColor(ink); setTextIsSelectable(true)
                setPadding(dp(20), dp(12), dp(20), dp(12))
            }
            val modal = AlertDialog.Builder(activity, if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle(title)
                .setView(ScrollView(activity).apply { addView(details) })
                .setPositiveButton("知道了", null)
                .create()
            modal.setOnDismissListener {
                if (picker === modal) picker = null
                if (closeAfter) close()
            }
            picker = modal
            modal.show()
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

        private fun choosePageTransition() {
            val activity = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
            if (!styleEditable) return
            val choices = ModuleUiStyle.PageTransition.values()
            val expectedPage = page
            val expectedTab = homeTab
            val weak = WeakReference(this)
            val weakActivity = WeakReference(activity)
            picker?.dismiss()
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            picker = AlertDialog.Builder(activity, theme).setTitle("页面过渡动画")
                .setSingleChoiceItems(choices.map { it.label }.toTypedArray(), choices.indexOf(pageTransition)) { modal, index ->
                    val session = weak.get()?.takeUnless { it.closed } ?: return@setSingleChoiceItems
                    val live = session.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@setSingleChoiceItems
                    if (live !== weakActivity.get() || session.page != expectedPage || session.homeTab != expectedTab || !session.styleEditable) return@setSingleChoiceItems
                    val selected = choices.getOrNull(index) ?: return@setSingleChoiceItems
                    modal.dismiss()
                    session.savePageTransition(selected)
                }
                .setNegativeButton("取消", null).create().also { it.show() }
        }

        private fun savePageTransition(value: ModuleUiStyle.PageTransition) {
            if (!styleEditable || value == pageTransition) return
            val activity = owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
            val weak = WeakReference(this)
            val weakActivity = WeakReference(activity)
            styleSaving = true
            render()
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ModuleUiStyle.savePageTransition(app, value) }
                val session = weak.get()?.takeUnless { it.closed } ?: return@launch
                session.styleSaving = false
                val live = session.owner.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@launch
                if (live !== weakActivity.get()) return@launch
                if (ok) session.pageTransition = value
                session.render()
                session.toast(if (ok) "页面过渡动画已更新" else "页面过渡动画保存失败，仍使用原设置")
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


        private fun wekitSwitch(card: LinearLayout, title: String, key: String, description: String) {
            val checked = settings?.preferences?.getBoolean(key, false) ?: false
            featureSwitch(card, title, checked, key, description)
        }

        private fun miniappSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            wekitSwitch(card, "移除开屏广告", WeKitPortKeys.MINIAPP_REMOVE_SPLASH_ADS,
                "拦截小程序开屏广告的数据请求与广告页展示，不清理正常启动配置。")
            wekitSwitch(card, "跳过启动页面", WeKitPortKeys.MINIAPP_SKIP_SPLASH,
                "跳过小程序加载后的启动画面，直接进入首页。")
            wekitSwitch(card, "移除视频广告", WeKitPortKeys.MINIAPP_REMOVE_VIDEO_ADS,
                "在视频广告时间事件中把进度推到结尾，使视频广告不可见地结束。")
            wekitSwitch(card, "跳过激励广告", WeKitPortKeys.MINIAPP_SKIP_REWARDED_ADS,
                "对激励视频广告 SDK 打补丁，首帧后触发关闭流程并领取奖励；不同基础库版本失效时自动回退原逻辑。")
            wekitSwitch(card, "移除嵌入广告", WeKitPortKeys.MINIAPP_REMOVE_EMBEDDED_ADS,
                "清空嵌入广告请求的广告位 ID，以及品牌服务响应中的广告槽位。")
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun showQrRecords(activity: Activity) {
            val prefs = activity.getSharedPreferences(WeKitPortKeys.QR_PREFS, Context.MODE_PRIVATE)
            val arr = runCatching { JSONArray(prefs.getString(WeKitPortKeys.QR_RECORDS, "[]")) }.getOrElse { JSONArray() }
            val text = buildString {
                if (arr.length() == 0) append("暂无扫描记录")
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val time = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.CHINA)
                        .format(java.util.Date(o.optLong("time")))
                    append(time).append('\n').append(o.optString("url")).append("\n\n")
                }
            }
            val label = TextView(activity).apply {
                this.text = text; textSize = 12f; setTextColor(ink)
                setTextIsSelectable(true)
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert
                else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            picker?.dismiss()
            picker = AlertDialog.Builder(activity, theme)
                .setTitle("二维码扫描记录")
                .setView(ScrollView(activity).apply { addView(label) })
                .setNegativeButton("关闭", null)
                .setNeutralButton("清空") { _, _ ->
                    prefs.edit().remove(WeKitPortKeys.QR_RECORDS).apply()
                }
                .create()
                .also { it.show() }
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
            featureSwitch(card, "修改消息时间", state.localMessageTime, HostSettingsStore.KEY_LOCAL_MESSAGE_TIME,
                "长按文字或引用消息修改日期和时间，再次长按可恢复。仅本机显示，不改变消息顺序。")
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
            wekitSwitch(card, "移除通话时聊天限制", WeKitPortKeys.CALL_REMOVE_LIMITS,
                "在语音/视频通话期间放开微信的聊天与设备占用限制；部分通话回调路径可能仍保留原生行为。")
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

        fun revealEnded(account: String, until: Long) {
            if (closed || state.closeFriendAccount != account || state.closeFriendRevealUntil != until) return
            state = state.copy(closeFriendRevealUntil = 0L)
            if (page == Page.CLOSE_FRIENDS) render()
        }

        private fun contactsSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            card.addView(navigationRow("密友", "管理名单、隐藏范围和临时显示", true) {
                navigate(Page.CLOSE_FRIENDS)
            }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "显示好友/群聊 ID", state.features.profileId, FeatureOptions.KEY_PROFILE_ID,
                "在好友与普通群聊资料页显示微信内部 ID，可点对应条目复制；只在本机显示，不修改微信号、昵称或资料。")
            featureSwitch(card, "打开详情", state.features.openDetails, FeatureOptions.KEY_OPEN_DETAILS,
                "首页＋菜单新增打开详情：输入好友 ID 打开资料，@chatroom 群 ID 打开群聊信息；不绕过权限。开启后重启微信生效。")
            featureSwitch(card, "展示添加好友时间", state.features.friendAddedTime, FeatureOptions.KEY_FRIEND_ADDED_TIME,
                "显示微信本机记录的时间，精确到秒；没有有效记录时显示未知。")
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun closeFriendSettings() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            card.addView(navigationRow("密友名单管理", if (state.closeFriendAccount.isBlank()) "请登录微信后重开设置" else "当前账号 ${state.closeFriendIds.size} 人 · 手动编辑微信 ID", editable && state.closeFriendAccount.isNotBlank()) {
                editCloseFriendList()
            }, LinearLayout.LayoutParams(-1, -2))
            card.addView(navigationRow("从通讯录选择密友", "多选微信好友、搜索昵称或 ID", editable && state.closeFriendAccount.isNotBlank()) {
                val capturedAccount = state.closeFriendAccount
                val expected = state.closeFriendIds.toSet()
                MomentsContactPicker.show(activity, activity.classLoader, expected) { selected ->
                    if (!closed && editable && page == Page.CLOSE_FRIENDS && owner.get() === activity && state.closeFriendAccount == capturedAccount) {
                        request("setCloseFriendList", Bundle().apply {
                            putString("account", capturedAccount)
                            putString("ids", JSONArray(selected.sorted()).toString())
                            putString("expected", JSONArray(expected.sorted()).toString())
                        })
                    }
                }
            }, LinearLayout.LayoutParams(-1, -2))
            featureSwitch(card, "密友会话隐藏", state.closeFriendHideConversations, CloseFriendOptions.KEY_HIDE_CONVERSATIONS,
                "在微信会话列表中隐藏密友，不删除消息。")
            featureSwitch(card, "密友通讯录隐藏", state.closeFriendHideContacts, CloseFriendOptions.KEY_HIDE_CONTACTS,
                "隐藏通讯录中的密友。搜索结果请在“搜索隐藏”中单独设置。")
            featureSwitch(card, "群聊 @ 选择器隐藏密友", state.closeFriendHideAtSomeone, CloseFriendOptions.KEY_HIDE_AT_SOMEONE,
                "保留 @所有人 和未识别的成员。已打开的列表需重新进入。")
            featureSwitch(card, "密友聊天记录隐藏", state.closeFriendHideHistory, CloseFriendOptions.KEY_HIDE_HISTORY,
                "从本机消息查询中隐藏密友会话的历史记录；关闭后原记录仍在本机。")
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
            val more = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            fun row(target: Page, summary: String) {
                more.addView(navigationRow(target.title, summary, true) { navigate(target) }, LinearLayout.LayoutParams(-1, -2))
            }
            row(Page.FRIEND_SURFACES, "转发、分享、标签、状态、存储、资料与来电")
            row(Page.FRIEND_MOMENTS, "密友动态、分组图标、点赞评论与自选动态")
            row(Page.FRIEND_SEARCH, "微信主页搜索、单聊搜索")
            row(Page.FRIEND_ALERTS, "角标、通知、震动强度和标题提示")
            row(Page.FRIEND_QUICK, "快捷显示、摇一摇、聊天与搜索指令、PIN")
            content?.addView(more, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            val account = state.closeFriendAccount
            val remaining = CloseFriendOptions.remainingMs(state.closeFriendRevealUntil)
            val revealing = remaining > 0L
            button(if (revealing) "立即恢复隐藏" else "临时显示密友 5 分钟",
                editable && account.isNotBlank() && (revealing || state.closeFriendIds.isNotEmpty())) {
                fun applyReveal() {
                    if (closed || !editable || page != Page.CLOSE_FRIENDS || state.closeFriendAccount != account) return
                    request("setLong", Bundle().apply {
                        putString("account", account)
                        putString("key", CloseFriendOptions.tempRevealKey(account))
                        putLong("value", if (revealing) 0L else System.currentTimeMillis() + CloseFriendOptions.REVEAL_MS)
                    })
                }
                if (revealing) applyReveal() else CloseFriendGate.verify(activity, account, ::applyReveal)
            }
            if (revealing) {
                note("临时显示中，约 ${(remaining + 59_999L) / 60_000L} 分钟后恢复。已打开的列表需重新进入刷新。")
                revealTimer = scope.launch {
                    kotlinx.coroutines.delay((remaining - 1L) % 60_000L + 1L)
                    if (!closed && page == Page.CLOSE_FRIENDS && state.closeFriendAccount == account) render()
                }
            }
            note("名单按账号保存在本机，不随模块备份导出。改动后请重新进入列表。未识别 SQL 会放行；缓存、未知列表或其他进程的通知仍可能显示密友。本功能不是加密或访问控制。")
        }

        private fun closeFriendSection(target: Page) {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            val controls = state.closeFriendControls
            val account = state.closeFriendAccount
            val vibration = arrayOf("轻微", "默认", "强烈", "连续")
            fun row(label: String, summary: String, allowed: Boolean = true, action: () -> Unit) {
                card.addView(navigationRow(label, summary, editable && allowed, action), LinearLayout.LayoutParams(-1, -2))
            }
            fun switches(vararg options: FriendSwitch) {
                for (item in options) featureSwitch(card, item.title, item in state.closeFriendSwitches, item.key, item.description)
            }
            when (target) {
                Page.FRIEND_SURFACES -> switches(FriendSwitch.SELECTORS, FriendSwitch.SHARE, FriendSwitch.TAGS,
                    FriendSwitch.STATUS, FriendSwitch.STORAGE, FriendSwitch.PROFILE, FriendSwitch.CALLS)
                Page.FRIEND_MOMENTS -> {
                    switches(FriendSwitch.SNS, FriendSwitch.SNS_ICON, FriendSwitch.SNS_REACTIONS,
                        FriendSwitch.SNS_OWN, FriendSwitch.SNS_SKIP_PROMPT)
                    row("恢复全部自选动态", "清除当前账号本机隐藏的动态编号，不影响已发布内容", account.isNotBlank()) {
                        CloseFriendPosts.clearHidden(activity, account)
                    }
                }
                Page.FRIEND_SEARCH -> switches(FriendSwitch.MAIN_SEARCH, FriendSwitch.SINGLE_SEARCH)
                Page.FRIEND_ALERTS -> {
                    switches(FriendSwitch.BADGES, FriendSwitch.NOTIFICATIONS, FriendSwitch.VIBRATE, FriendSwitch.BOLD)
                    row("震动强度", vibration[controls.vibrationMode]) {
                        picker = AlertDialog.Builder(activity).setTitle("密友消息震动").setSingleChoiceItems(vibration, controls.vibrationMode) { modal, index ->
                            modal.dismiss(); saveFriendControls(controls, controls.copy(vibrationMode = index))
                        }.setNegativeButton("取消", null).show()
                    }
                }
                Page.FRIEND_QUICK -> {
                    switches(FriendSwitch.QUICK)
                    row("主页快捷手势", "连点 ${controls.quickTaps} 次或长按 ${controls.longPressMs} 毫秒") { editFriendControls(0) }
                    row("聊天记录快速显示", "${controls.historyWindowMs} 毫秒内连点 ${controls.historyTaps} 次") { editFriendControls(1) }
                    row("快捷显示 PIN", if (account.isBlank()) "当前账号尚未识别" else if (CloseFriendGate.enabled(activity, account))
                        "已开启 · 修改或关闭" else "未开启 · 为本账号设置独立 PIN", account.isNotBlank()) {
                        CloseFriendGate.configure(activity, account) { if (!closed && page == target) render() }
                    }
                    featureSwitch(card, "摇一摇恢复隐藏", state.closeFriendShakeToHide, CloseFriendOptions.KEY_SHAKE_TO_HIDE,
                        "仅在微信前台临时显示时生效，连续摇动可提前结束全局显示。")
                    switches(FriendSwitch.SEARCH_COMMANDS)
                    row("自定义搜索命令", "设置 ${controls.settingsCommand}  ·  名单 ${controls.listCommand}") { editFriendControls(2) }
                    switches(FriendSwitch.CHAT_COMMANDS)
                }
                else -> return
            }
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
            when (target) {
                Page.FRIEND_QUICK -> note("PIN 仅保护临时显示，不锁定设置或加密数据。不要在微信搜索框输入密码。命令只支持已适配的原生页面，不支持的输入栏可能按普通文本发送；请先用文件传输助手测试。")
                Page.FRIEND_MOMENTS -> note("只改变本机显示。点赞评论和图标适配新版时间线与原生详情页，其他人的回复中提及仍可能显示。关闭自选隐藏会暂时显示，不会清空编号。")
                Page.FRIEND_SURFACES -> note("仅过滤能核实身份的条目。来电隐藏不代接、不挂断，铃声、系统提示和小窗可能保留。")
                Page.FRIEND_ALERTS -> note("不改变服务器的未读状态。多会话合并通知、其他进程和系统生成的提示可能保留。")
                else -> note("仅匹配本机可确认的微信 ID，不按昵称猜测。变更后请重新进入页面。")
            }
        }

        private fun saveFriendControls(old: CloseFriendOptions.Controls, next: CloseFriendOptions.Controls) {
            if (!editable || closed || !next.valid() || old != state.closeFriendControls) return
            request("setCloseFriendControls", Bundle().apply { putString("expected", old.encode()); putString("value", next.encode()) })
        }

        private fun editFriendControls(kind: Int) {
            val activity = owner.get() ?: return
            val current = state.closeFriendControls
            val wrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(4), dp(22), 0) }
            fun field(label: String, value: String): EditText {
                wrap.addView(text(label, 13, secondary))
                return EditText(activity).apply {
                    setSingleLine(true)
                    inputType = if (kind == 2) android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        else android.text.InputType.TYPE_CLASS_NUMBER
                    setText(value); setTextColor(ink); wrap.addView(this, LinearLayout.LayoutParams(-1, -2))
                }
            }
            val first = if (kind == 2) field("打开密友设置", current.settingsCommand)
                else field("连点次数（2–8）", (if (kind == 0) current.quickTaps else current.historyTaps).toString())
            val second = when (kind) {
                0 -> field("长按时长（200–3000 毫秒）", current.longPressMs.toString())
                1 -> field("连点时限（300–5000 毫秒）", current.historyWindowMs.toString())
                else -> field("打开密友名单", current.listCommand)
            }
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            val modal = AlertDialog.Builder(activity, theme).setTitle(listOf("主页快捷手势", "聊天记录快速显示", "自定义搜索命令")[kind])
                .setView(wrap).setNegativeButton("取消", null).setPositiveButton("保存", null).create()
            modal.setOnShowListener {
                modal.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val a = first.text.toString().trim(); val b = second.text.toString().trim()
                    val next = when (kind) {
                        0 -> current.copy(quickTaps = a.toIntOrNull() ?: 0, longPressMs = b.toIntOrNull() ?: 0)
                        1 -> current.copy(historyTaps = a.toIntOrNull() ?: 0, historyWindowMs = b.toIntOrNull() ?: 0)
                        else -> current.copy(settingsCommand = a, listCommand = b)
                    }
                    if (next.valid()) { modal.dismiss(); saveFriendControls(current, next) }
                    else toast(if (kind == 2) "用 # 开头，限 2–32 个字符；不能互为前缀或与 #reveal 冲突" else "请按标注的范围输入整数")
                }
            }
            picker = modal; modal.show()
        }

        private fun editCloseFriendList() {
            val activity = owner.get() ?: return
            if (!editable || state.closeFriendAccount.isBlank()) {
                toast("尚未识别当前微信账号；请登录后重开设置")
                return
            }
            val capturedAccount = state.closeFriendAccount
            val expectedIds = state.closeFriendIds.toSet()
            val editor = EditText(activity).apply {
                hint = "wxid，一行一个；最多 500 人"
                setText(expectedIds.sorted().joinToString("\n"))
                setSingleLine(false)
                minLines = 5
                maxLines = 12
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
            val wrap = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(editor, LinearLayout.LayoutParams(-1, -2))
                addView(text("只保存 wxid，不上传；昵称和头像不会写入名单。", 12, secondary).apply {
                    setPadding(dp(16), dp(8), dp(16), dp(4))
                })
            }
            val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert
                else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
            picker = AlertDialog.Builder(activity, theme)
                .setTitle("密友名单 · 当前账号")
                .setView(wrap)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .setNeutralButton("清空输入", null)
                .create().also { dialog ->
                    dialog.setOnShowListener {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                            val ids = editor.text.toString().split(Regex("[\\s,，;；]+"))
                                .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                            if (ids.size > 500) { toast("最多保存 500 个微信 ID"); return@setOnClickListener }
                            if (ids.any { !CloseFriendOptions.validId(it) }) {
                                toast("ID 仅支持字母、数字、下划线、点、@ 和短横线")
                                return@setOnClickListener
                            }
                            dialog.dismiss()
                            request("setCloseFriendList", Bundle().apply {
                                putString("account", capturedAccount)
                                putString("ids", JSONArray(ids).toString())
                                putString("expected", JSONArray(expectedIds.sorted()).toString())
                            })
                        }
                        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                            editor.text.clear()
                        }
                    }
                    dialog.show()
                }
        }

        private fun groupSwitches() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            featureSwitch(card, "历史发言记录", state.features.groupHistory, FeatureOptions.KEY_GROUP_HISTORY,
                "从群成员资料页查看本机已有聊天记录；不联网恢复已删除或未同步内容。保存后重启微信生效。")
            featureSwitch(card, "群员监控", state.features.groupMonitor, FeatureOptions.KEY_GROUP_MONITOR,
                "完整成员更新中的退群或群昵称变化会在本机聊天页提醒，不向群发送。首次仅建基线，关闭期间不追溯，不完整数据不作判断。")
            featureSwitch(card, "邀请详情", state.features.inviteDetails, FeatureOptions.KEY_INVITE_DETAILS,
                "群成员资料页直接显示进群邀请者的群昵称，点击查看资料。本机邀请通知和累计次数仍单独保留。")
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
            wekitSwitch(card, "朋友圈单击不关闭视频", WeKitPortKeys.MOMENTS_NO_CLOSE_VIDEO,
                "轻点画面或黑边显示时间和进度条，不暂停、不退出。下拉画面也不退出，使用返回键或系统返回手势退出。")
            wekitSwitch(card, "禁用朋友圈折叠", WeKitPortKeys.MOMENTS_DISABLE_FOLD,
                "强制关闭朋友圈内容折叠开关，让长文案直接完整展示。")
            wekitSwitch(card, "强开实况照片", WeKitPortKeys.LIVE_PHOTO_FORCE,
                "强制打开实况照片相关实验开关；发布与保存仍需微信原生完整能力，属于部分实现。")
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
            wekitSwitch(card, "主页侧滑面板", WeKitPortKeys.HOME_SIDE_PANEL,
                "在微信首页的会话列表向右滑，查看时间、天气、余额和快捷操作。点击右上角齿轮编辑侧栏，左滑或点遮罩关闭。")
            featureSwitch(card, "底栏液态玻璃", state.liquidBottomBar, WechatThemeOptions.KEY_LIQUID_BOTTOM_BAR,
                "微信、通讯录、发现、我四项原生导航包成半透明浮动玻璃胶囊，保留原图标、角标和点击。默认关闭；局部折射需另行开启。")
            featureSwitch(card, "底栏局部折射", state.liquidRefraction, WechatThemeOptions.KEY_LIQUID_REFRACTION,
                "默认关闭。需先开底栏液态玻璃和 Android 13+ 硬件绘制；切页时在本机内存重绘底栏后方小块页面，可能包含可见内容，不保存或上传。页面未覆盖底栏、受保护或绘制失败时仅保留高光；会增加耗电。")
            featureSwitch(card, "液态玻璃效果", state.liquidGlass.master, LiquidGlassOptions.KEY_MASTER,
                "为聊天标题栏、输入框、主页标题栏及底栏启用 iOS 样式液态玻璃效果")
            card.addView(navigationRow(Page.LIQUID_GLASS.title, "标题栏 / 输入框 / 主页 / 底栏 / 标准对话框 / 标准页面 / 标准开关", true) {
                navigate(Page.LIQUID_GLASS)
            }, LinearLayout.LayoutParams(-1, -2))
            card.addView(navigationRow(Page.THEME.title, "themeMuse 主题包、启动图与自定义字体", true) { navigate(Page.THEME) }, LinearLayout.LayoutParams(-1, -2))
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
        }

        private fun liquidGlassPage() {
            val activity = owner.get() ?: return
            val card = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; background = rounded() }
            featureSwitch(card, "标题栏", state.liquidGlass.titleBar, LiquidGlassOptions.KEY_TITLE_BAR,
                "为聊天悬浮标题栏启用顶部渐进模糊与液态玻璃按钮（自动启用悬浮标题栏）")
            featureSwitch(card, "输入框", state.liquidGlass.inputBox, LiquidGlassOptions.KEY_INPUT_BOX,
                "将聊天语音按钮、输入框、加号按钮、表情/工具面板及朋友圈信息流评论输入框渲染为液态玻璃（自动启用悬浮输入框并隐藏语音转文字按钮）")
            featureSwitch(card, "主页", state.liquidGlass.home, LiquidGlassOptions.KEY_HOME,
                "主页标题栏启用顶部渐进模糊，右侧搜索与菜单键替换为液态玻璃弹出菜单")
            featureSwitch(card, "底栏使用 iOS 而非 Miuix 样式液态玻璃", state.liquidGlass.bottomBarIos, LiquidGlassOptions.KEY_BOTTOM_BAR_IOS,
                "底栏液态玻璃使用 iOS 样式；关闭则使用 Miuix 样式。需先开启底栏液态玻璃。")
            featureSwitch(card, "标准对话框", state.liquidGlass.standardDialog, LiquidGlassOptions.KEY_STANDARD_DIALOG,
                "为微信标准弹窗启用 iOS 样式液态玻璃外观与动画")
            featureSwitch(card, "标准页面", state.liquidGlass.standardPage, LiquidGlassOptions.KEY_STANDARD_PAGE,
                "为新旧设置、Preference 及标准列表页面启用状态栏沉浸、顶部渐进模糊与液态玻璃返回键及工具栏按键")
            featureSwitch(card, "标准组件 - 开关", state.liquidGlass.standardSwitch, LiquidGlassOptions.KEY_STANDARD_SWITCH,
                "将微信的标准开关键替换为 Glasmio 液态玻璃开关")
            content?.addView(card, LinearLayout.LayoutParams(-1, -2))
            note("以上效果在已支持的微信界面生效；部分页面需重启微信或重新进入后显示。")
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
            wekitSwitch(card, "二维码扫描记录", WeKitPortKeys.QR_CODE_RECORD,
                "记录本机扫描到的二维码内容，仅保存在本机，可在下方记录入口查看和清空。")
            card.addView(navigationRow("查看扫描记录", "查看本机已保存的扫描内容并可清空", true) { showQrRecords(activity) }, LinearLayout.LayoutParams(-1, -2))
            wekitSwitch(card, "视频号移除评论区广告", WeKitPortKeys.FINDER_REMOVE_COMMENT_ADS,
                "隐藏视频号评论区中带“广告”角标的评论，并在复用时恢复普通评论的展示。")
            wekitSwitch(card, "公众号去广告", WeKitPortKeys.OFFICIAL_ACCOUNT_ADS,
                "为保证视频号首屏稳定性，本测试版暂时停用公众号网络过滤；此开关待单独验证后恢复。")
            wekitSwitch(card, "视频号下载媒体", WeKitPortKeys.FINDER_DOWNLOAD_MEDIA,
                "在视频号长按分享菜单加入“下载媒体 / 复制链接”，下载至系统 Downloads/黑耳钉；加密视频会使用 decodeKey 解密。")
            wekitSwitch(card, "强制平板模式", WeKitPortKeys.FORCE_TABLET_MODE,
                "让微信按平板显示，聊天输入仍按手机模式处理。可能影响布局和登录界面，不保证可同时登录多台设备。修改后请彻底重启微信。")
            wekitSwitch(card, "禁用微信热更新", WeKitPortKeys.DISABLE_HOST_HOT_UPDATES,
                "仅拦截模块初始化后主进程的部分 Tinker 检查。启动时仍可能加载补丁，不会删除已有补丁。可能错过安全修复，修改后请彻底重启微信。")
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
                onToggle = toggle@{ value ->
                    if (closed || !editable) return@toggle
                    val args = Bundle().apply { putString("key", key); putBoolean("value", value) }
                    if (value && (key == WeKitPortKeys.FORCE_TABLET_MODE || key == WeKitPortKeys.DISABLE_HOST_HOT_UPDATES)) {
                        picker?.dismiss()
                        val theme = if (night) android.R.style.Theme_DeviceDefault_Dialog_Alert
                            else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
                        picker = AlertDialog.Builder(activity, theme).setTitle("开启“$title”？")
                            .setMessage(description).setNegativeButton("取消", null)
                            .setPositiveButton("确认开启") { _, _ -> if (!closed && editable) request("setBoolean", args) }
                            .show()
                    } else request("setBoolean", args)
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
                HostSettingsStore.KEY_LOCAL_MESSAGE_TIME to "单独修改本机显示的消息时间，可恢复原时间",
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

        private val settingsAccent: Int
            get() = if (uiStyle == ModuleUiStyle.Kind.MATERIAL3)
                Color.parseColor(if (night) "#99D4A2" else "#336940") else accent

        private fun settingsProfileCard() {
            val activity = owner.get() ?: return
            val currentProfile = profile
            if (!profileLoaded && !profileLoading && profileReader != null) loadProfile()
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                background = rounded()
                minimumHeight = dp(96)
            }
            val avatar = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "微信头像"
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(settingsAccent)
                }
            }
            val name = currentProfile?.name?.takeIf { it.isNotBlank() } ?: "微信用户"
            val mark = TextView(activity).apply {
                text = name.substring(0, name.offsetByCodePoints(0, 1))
                textSize = 24f
                setTextColor(if (night) Color.BLACK else Color.WHITE)
                gravity = Gravity.CENTER
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val holder = FrameLayout(activity).apply {
                addView(mark, FrameLayout.LayoutParams(-1, -1))
                addView(avatar, FrameLayout.LayoutParams(-1, -1))
            }
            val avatarBitmap = currentProfile?.avatar?.takeUnless { it.isRecycled }
            avatar.setImageBitmap(avatarBitmap)
            mark.visibility = if (avatarBitmap == null) View.VISIBLE else View.GONE
            card.addView(holder, LinearLayout.LayoutParams(dp(60), dp(60)).apply { marginEnd = dp(16) })
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(name, styleTokens.rowTitleSp + 2, ink).apply {
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    setPadding(0, 0, 0, 0)
                })
                addView(text(currentProfile?.id?.takeIf { it.isNotBlank() } ?: "微信 ID 暂不可用", 14, secondary).apply {
                    setPadding(0, dp(5), 0, 0)
                })
            }
            card.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            content?.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }

        private fun loadProfile() {
            val reader = profileReader ?: return
            if (closed || profileLoading) return
            val generation = ++profileGeneration
            profileLoading = true
            profileLoaded = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { reader() }.getOrNull() }
                if (closed || generation != profileGeneration) return@launch
                profileLoading = false
                profile = result
                if (page == Page.HOME && (homeTab == SettingsHome.TAB_SETTINGS ||
                    activeTabTransition?.startTab == SettingsHome.TAB_SETTINGS)) render()
            }
        }

        private fun settingsSection(title: String) {
            val heading = text(title, 16, settingsAccent).apply {
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                setPadding(dp(4), dp(22), 0, dp(6))
                if (Build.VERSION.SDK_INT >= 28) setAccessibilityHeading(true)
            }
            content?.addView(heading, LinearLayout.LayoutParams(-1, -2))
        }

        private fun settingsInfoRow(
            title: String,
            summary: String,
            icon: SettingsIcon.Kind,
            enabled: Boolean,
            action: () -> Unit
        ) {
            val activity = owner.get() ?: return
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(10), dp(14), dp(10))
                minimumHeight = dp(styleTokens.rowHeightDp + 8)
                background = rounded()
                isEnabled = enabled
                alpha = if (enabled) 1f else .92f
                contentDescription = "$title，$summary"
                if (enabled) {
                    isFocusable = true
                    setOnClickListener { if (!closed) action() }
                }
            }
            row.addView(SettingsIcon(activity, icon, secondary), LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                marginEnd = dp(16)
            })
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, styleTokens.rowTitleSp, ink).apply {
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    setPadding(0, 0, 0, 0)
                })
                if (summary.isNotBlank()) addView(text(summary, 14, secondary).apply {
                    setPadding(0, dp(4), 0, 0)
                })
            }
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            if (enabled) row.addView(SettingsIcon(activity, SettingsIcon.Kind.CHEVRON, secondary),
                LinearLayout.LayoutParams(dp(18), dp(20)))
            content?.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }

        private fun settingsToggleRow(title: String, summary: String, checked: Boolean, key: String) {
            val activity = owner.get() ?: return
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(10), dp(12), dp(10))
                minimumHeight = dp(styleTokens.rowHeightDp + 8)
                background = rounded()
            }
            val labels = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, styleTokens.rowTitleSp, ink).apply {
                    typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                    setPadding(0, 0, 0, 0)
                })
                addView(text(summary, 14, secondary).apply { setPadding(0, dp(4), 0, 0) })
            }
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            val control = CapsuleSwitch(activity).apply {
                onColor = settingsAccent
                useModuleTrackColor = false
                setConfirmedChecked(checked)
                isEnabled = editable
                contentDescription = "$title：$summary"
                onToggle = { value ->
                    if (!closed && editable) request("setBoolean", Bundle().apply {
                        putString("key", key)
                        putBoolean("value", value)
                    })
                }
            }
            row.addView(control, LinearLayout.LayoutParams(dp(56), dp(48)))
            row.setOnClickListener { if (editable) control.performClick() }
            content?.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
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
            if (closed || busy || styleSaving || pendingBackupExport != null) return
            val store = settings
            if (store == null) {
                failureCode = "LOCAL_STORE_UNAVAILABLE"
                state = state.copy(ready = false, saving = false)
                render(); return
            }
            val weak = WeakReference(this)
            val expectedAccount = if (method == "setCloseFriendList" || method == "setLong") extras?.getString("account") else null
            val hostLoader = owner.get()?.classLoader
            val stillCurrent: (() -> Boolean)? = expectedAccount?.let { captured ->
                { !closed && hostLoader != null && runCatching { CloseFriendRuntime.accountTag(hostLoader) == captured }.getOrDefault(false) }
            }
            busy = true
            render()
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    try { store.call(method, null, extras, stillCurrent = stillCurrent) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { Bundle().apply { putBoolean("ok", false); putString("errorCode", "LOCAL_CALL_FAILED") } }
                }
                weak.get()?.complete(result, method)
            }
        }

        private fun complete(reply: Bundle, method: String) {
            if (closed) return
            val saving = method != "getSnapshot"
            if (saving && reply.getBoolean("ok")) CloseFriendPolicy.notifySettingsChanged()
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
            if (pendingList && !saving) {
                pendingList = false
                if (editable && page == Page.CLOSE_FRIENDS) editCloseFriendList()
            }
            if (saving && !reply.getBoolean("ok")) toast("保存失败：${failureCode ?: "LOCAL_WRITE_FAILED"}，原设置保持不变")
            else if (method == "setChatQuickActionOptions") toast("该类聊天快捷项已保存，另一类配置未更改")
            else if (method == "setModuleColors") toast("模块颜色已更新")
            else if (method == "setComposerHintOptions") toast("转文字提示样式已保存")
            else if (method == "setCloseFriendList") toast("密友名单已保存到当前微信账号")
            else if (method == "setLong") toast(if (CloseFriendOptions.remainingMs(state.closeFriendRevealUntil) > 0L)
                "临时显示已开启，5 分钟后恢复隐藏" else "临时显示已结束，重新进入列表后刷新")
            else if (method == "setMomentsTimeColors") { momentsTimeLightDraft = null; momentsTimeDarkDraft = null; toast("发布时间颜色已保存，请重启微信验证") }
            else if (method == "setModuleTheme") toast("主题色已更新")
            else if (saving && (page == Page.CLOSE_FRIENDS || page.parent() == Page.CLOSE_FRIENDS)) toast("已保存，重新进入对应列表后刷新")
            else if (saving) toast("已保存到当前微信，请重启微信验证")
        }
    }
}
