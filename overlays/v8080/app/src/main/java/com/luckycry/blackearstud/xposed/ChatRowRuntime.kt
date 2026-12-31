package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.util.TypedValue
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.luckycry.blackearstud.config.FeatureOptions
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** One native message-row bind shared by time and recall decorations. */
class ChatRowRuntime(
    private val api: XposedInterface,
    private val host: Application,
    private val prefs: SharedPreferences?,
    private val access: ChatMessageAccess,
    private val actorFor: (Any) -> String?,
    private val report: (String, Throwable?) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val installed = AtomicBoolean(false)
    private val warned = HashSet<String>() // All mutations are main-thread only.
    private val boundRows = WeakHashMap<ViewGroup, Binding>() // Binding stores no strong View, root, or message references.
    private val holderFields = HashMap<String, Field>()
    private lateinit var nativeHolderClass: Class<*>
    private lateinit var wrapperData: Class<*>
    private lateinit var dataField: Field
    private lateinit var nativeField: Field
    private lateinit var itemView: Field
    private lateinit var convertView: Field
    private lateinit var nativeTimeLabel: Field
    @Volatile internal var localTimeFor: ((Any) -> Long?)? = null

    /** Binding has no strong View/message/drawable reference, so the weak row key can die. */
    private class Binding(root: ViewGroup, message: Any, holder: Any, outer: View) {
        val message = WeakReference(message)
        val outer = WeakReference(outer)
        var originalTop = root.paddingTop
        var topAdded = 0
        var topStrip = WeakReference<LinearLayout>(null)
        var bottomStrip = WeakReference<LinearLayout>(null)
        var recallStrip = WeakReference<LinearLayout>(null)
        var decoratedBody = WeakReference<View>(null)
        var originalForeground = WeakReference<Drawable>(null)
        var appliedForeground = WeakReference<Drawable>(null)
        var nativeTime = WeakReference<View>(null)
        var nativeTimeVisibility = View.GONE
        var originalTimeText: String? = null
        var nativeStyle: NativeTimeStyle? = null
        val holder = WeakReference(holder)
    }

    /** Values contain no View/context references; drawables remain weak. */
    private class NativeTimeStyle(view: TextView) {
        val text = view.text?.toString().orEmpty()
        val colors: ColorStateList = view.textColors
        val sizePx = view.textSize
        val gravity = view.gravity
        val background = WeakReference(view.background)
        val left = view.paddingLeft; val top = view.paddingTop
        val right = view.paddingRight; val bottom = view.paddingBottom
        val params = (view.layoutParams as? RelativeLayout.LayoutParams)?.let { RelativeLayout.LayoutParams(it) }
        fun restore(view: TextView) {
            view.text = text; view.setTextColor(colors); view.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx)
            view.gravity = gravity; view.background = background.get()
            view.setPadding(left, top, right, bottom)
            params?.let { view.layoutParams = it }
        }
    }

    fun install(loader: ClassLoader) {
        if (!installed.compareAndSet(false, true)) return
        try {
            nativeHolderClass = loader.loadClass("com.tencent.mm.ui.chatting.viewitems.h0")
            wrapperData = loader.loadClass("qm5.d")
            dataField = wrapperData.getDeclaredField("d").apply { isAccessible = true }
            nativeField = loader.loadClass("xn5.a").getDeclaredField("b").apply { isAccessible = true }
            itemView = loader.loadClass("androidx.recyclerview.widget.k3")
                .getDeclaredField("itemView").apply { isAccessible = true }
            // ce.H constructs kh(inflater, vg); h0.create receives kh, not vg.
            // kh is a RelativeLayout containing native timeTV and the vg content child.
            convertView = nativeHolderClass.getDeclaredField("convertView").apply { isAccessible = true }
            nativeTimeLabel = nativeHolderClass.getDeclaredField("timeTV").apply { isAccessible = true }
            val converter = loader.loadClass("nm5.g")
            val bindMethod = converter.getDeclaredMethod("h", loader.loadClass("qw5.s0"), loader.loadClass("qw5.c"),
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType, List::class.java)
            check(bindMethod.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(bindMethod.modifiers))
            check(dataField.type.name == "xn5.a" && nativeField.type.name == "com.tencent.mm.storage.f9")
            check(nativeTimeLabel.type == TextView::class.java && convertView.type == View::class.java)
            api.hook(bindMethod).setId("blackearstud.chat.shared_row_bind").intercept { chain ->
                RuntimeDiagnostics.hit("row.hook_entered")
                if (Looper.myLooper() != Looper.getMainLooper()) {
                    RuntimeDiagnostics.hit("row.off_main")
                    return@intercept chain.proceed()
                }
                val outerBefore = runCatching { itemView.get(chain.args.getOrNull(0)) as? View }.getOrNull()
                val beforeHolder = outerBefore?.let(::findNativeHolder)
                val rowBefore = beforeHolder?.let { runCatching { convertView.get(it) as? ViewGroup }.getOrNull() }
                if (rowBefore != null) runCatching { removeDecoration(rowBefore) }
                    .onFailure { warn("chat_row.cleanup_before_bind_failed", it) }
                // The native method must run once even when optional cleanup fails; propagate its exception unchanged.
                val result = try { chain.proceed() } catch (error: Throwable) {
                    RuntimeDiagnostics.hit("row.error")
                    throw error
                }
                // The first bind can create/tag h0 only inside proceed; reread both the
                // recycler itemView and the descendant native holder after it completes.
                val outerAfter = runCatching { itemView.get(chain.args.getOrNull(0)) as? View }.getOrNull()
                val afterHolder = outerAfter?.let(::findNativeHolder)
                val rowAfter = afterHolder?.let { runCatching { convertView.get(it) as? ViewGroup }.getOrNull() }
                if (rowBefore != null && (rowBefore !== rowAfter || beforeHolder !== afterHolder)) runCatching { removeDecoration(rowBefore) }
                    .onFailure { warn("chat_row.cleanup_replaced_row_failed", it) }
                if (afterHolder == null || rowAfter == null) miss("row.holder_missing")
                if (rowAfter != null) runCatching {
                    val wrapper = chain.args.getOrNull(1)
                    if (wrapper == null || !wrapperData.isInstance(wrapper)) { miss("row.data_nomatch"); return@runCatching }
                    val data = dataField.get(wrapper)
                    val message = if (data == null) null else nativeField.get(data)
                    if (message != null) bind(rowAfter, message, afterHolder, outerAfter) else miss("row.data_nomatch")
                }.onFailure {
                    runCatching { removeDecoration(rowAfter) }
                    warn("chat_row.bind_failed", it)
                }
                result
            }
            report("chat_row.installed.shared_full_payload_bind", null)
        } catch (error: Throwable) {
            installed.set(false)
            throw error
        }
    }

    /** Only offer a time editor for a long press inside a real bound message row. */
    internal fun messageAt(pressed: View): Any? {
        var node: View? = pressed
        repeat(24) {
            val current = node ?: return null
            if (current is ViewGroup) {
                val binding = synchronized(boundRows) { boundRows[current] }
                if (binding != null) {
                    val holder = binding.holder.get() ?: return null
                    val time = nativeTimeLabel.get(holder) as? TextView ?: return null
                    if (convertView.get(holder) !== current || !within(current, time)) return null
                    return binding.message.get()
                }
            }
            node = current.parent as? View
        }
        return null
    }

    /** Called after recall or local time changes; never enumerates messages/DB. */
    fun refreshVisible() {
        main.post {
            // Snapshot only currently attached weak row keys. Off-screen rows are rebound natively.
            val visible = synchronized(boundRows) { boundRows.keys.toList() }
            visible.forEach { row ->
                if (!row.isAttachedToWindow) return@forEach
                val old = synchronized(boundRows) { boundRows[row] } ?: return@forEach
                val message = old.message.get() ?: return@forEach
                val holder = old.holder.get()
                val outer = old.outer.get()
                if (holder == null || outer == null || findNativeHolder(outer) !== holder ||
                    runCatching { convertView.get(holder) !== row }.getOrDefault(true)) {
                    removeDecoration(row)
                    return@forEach
                }
                removeDecoration(row)
                runCatching { bind(row, message, holder, outer) }
                    .onFailure {
                        runCatching { removeDecoration(row) }
                        warn("chat_row.refresh_failed", it)
                    }
            }
        }
    }

    private fun bind(row: ViewGroup, message: Any, holder: Any, outer: View) {
        val snapshot = access.snapshot(message) ?: run { miss("row.data_nomatch"); return }
        if (snapshot.localId <= 0L || snapshot.talker.isBlank() ||
            snapshot.type in setOf(10000, 10002, 0x10002710, 0x11002712)) return
        RuntimeDiagnostics.hit("row.bound")
        // Weak row keys plus value fields containing no strong Views/messages
        // avoid retaining a View -> parent -> row cycle. Never replace row.tag.
        // Track undecorated rows too, so a later recall refreshes visible messages.
        val binding = Binding(row, message, holder, outer)
        synchronized(boundRows) { boundRows[row] = binding }
        val options = FeatureOptions.fromPreferences(prefs)
        val actor = if (options.antiRecall) actorFor(message)?.takeIf(String::isNotBlank) else null
        val nativeTime = nativeTimeLabel.get(holder) as? View
        val edited = runCatching { localTimeFor?.invoke(message) }.getOrNull()
        // In stock mode change only this row's text/visibility, not its style or grouping neighbours.
        if (edited != null && !options.messageTime && nativeTime is TextView && within(row, nativeTime)) {
            binding.nativeTime = WeakReference(nativeTime)
            binding.nativeTimeVisibility = nativeTime.visibility
            binding.originalTimeText = nativeTime.text?.toString().orEmpty()
            nativeTime.text = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date(edited))
            nativeTime.visibility = View.VISIBLE
        }
        val showTime = options.messageTime && (edited != null || options.timeEveryMessage || nativeTime?.visibility == View.VISIBLE)
        if (!showTime && actor == null) return

        val night = row.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val stamp = if (showTime && snapshot.createTime > 0L) {
            runCatching { SimpleDateFormat(options.timePattern, Locale.getDefault()) }
                .getOrElse { SimpleDateFormat("yyyy年MM月dd日HH:mm:ss", Locale.getDefault()) }
                .format(Date(edited ?: snapshot.createTime))
        } else null
        // Native kh adds content BELOW timeTV. Reuse that real measured timestamp for
        // above-avatar mode, exactly after nm5.g.h has selected visibility/text. No body
        // field, added top padding, overlay or speculative child geometry is required.
        val nativeAbove = stamp != null && options.timePosition == "above_avatar" &&
            nativeTime is TextView && within(row, nativeTime)
        if (nativeAbove) {
            val view = nativeTime
            binding.nativeTime = WeakReference(view)
            binding.nativeTimeVisibility = view.visibility
            binding.nativeStyle = NativeTimeStyle(view)
            view.text = stamp; view.textSize = options.timeSize
            view.setTextColor(Color.parseColor(if (night) options.timeDarkColor else options.timeLightColor))
            view.setBackgroundColor(Color.parseColor(if (night) options.timeDarkBackground else options.timeLightBackground))
            view.gravity = if (snapshot.direction == 1) Gravity.RIGHT else Gravity.LEFT
            // kh's native timeTV is CENTER_HORIZONTAL with substantial vertical
            // padding. Keeping those rules while stretching its width can neutralize
            // horizontal margins; padding also obscures the configured vertical gap.
            // Preserve only the vertical history-tip relationship, then let both
            // physical parent edges and the configured margins define the box.
            view.setPadding(0, 0, 0, 0)
            val params = view.layoutParams as? RelativeLayout.LayoutParams
            if (params != null) view.layoutParams = RelativeLayout.LayoutParams(params).apply {
                clearHorizontalRules(this)
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                addRule(RelativeLayout.ALIGN_PARENT_LEFT)
                addRule(RelativeLayout.ALIGN_PARENT_RIGHT)
                val nativeDensity = row.resources.displayMetrics.density
                physicalMargins(this, row,
                    FeatureOptions.marginDpToLayoutPx(options.marginLeft, nativeDensity),
                    FeatureOptions.marginDpToLayoutPx(options.marginTop, nativeDensity),
                    FeatureOptions.marginDpToLayoutPx(options.marginRight, nativeDensity),
                    FeatureOptions.marginDpToLayoutPx(options.marginBottom, nativeDensity))
            }
            view.visibility = View.VISIBLE
            RuntimeDiagnostics.hit("time.native_applied")
            RuntimeDiagnostics.hit("time.applied")
        } else if (stamp != null && options.timePosition == "above_avatar") miss("row.native_time_missing")
        if (nativeAbove && actor == null) return

        // h0.clickArea searches id/bkg (0x7f0a0f74). Plain text vg has no such id.
        // kh assigns its inflated content id 0x7f0a0f7b when absent; use that proven
        // anchor, never return solely because clickArea is null/the root/outside.
        val click = holderView(holder, "clickArea")?.takeIf { it !== row && within(row, it) }
        val content = row.findViewById<View>(0x7f0a0f7b)?.takeIf { it !== row && within(row, it) }
        val bodyAnchor = click ?: content
        if (bodyAnchor == null) { miss("row.body_missing"); return }
        if (row !is RelativeLayout) { miss("row.unsupported_layout"); RuntimeDiagnostics.hit("row.skipped"); return }
        val bodyChild = directChild(row, bodyAnchor) ?: run { miss("row.body_missing"); return }
        // Text bubble can be tinted independently of the full-width content container.
        val body = click ?: row.findViewById<View>(0x7f0a0f7e)?.takeIf { within(row, it) } ?: bodyAnchor
        if (bodyChild.id == View.NO_ID) bodyChild.id = View.generateViewId()
        val dateLabel = if (stamp != null && !nativeAbove) label(row, stamp, options.timeSize,
            if (night) options.timeDarkColor else options.timeLightColor,
            if (night) options.timeDarkBackground else options.timeLightBackground) else null
        val recallStyle = com.luckycry.blackearstud.config.RecallStyleOptions.fromPreferences(prefs)
        val recallLabel = actor?.let {
            label(row, recallStyle.formatNotice(it), recallStyle.textSize,
                if (night) recallStyle.darkColor else recallStyle.lightColor, "#00000000")
                .apply { maxLines = Int.MAX_VALUE; gravity = Gravity.CENTER_HORIZONTAL }
        }
        val above = dateLabel != null && options.timePosition == "above_avatar"
        val top = if (above) verticalStrip(row).apply { addView(dateLabel) } else null
        val belowTime = dateLabel?.takeUnless { above }
        // Timestamp and recall notice have different alignment/spacing contracts.
        // Never put them into the same bubble-aligned, margin-controlled strip.
        val bottom = belowTime?.let { time -> verticalStrip(row).apply {
            time.gravity = if (snapshot.direction == 1) Gravity.RIGHT else Gravity.LEFT
            addView(time, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } }
        val density = row.resources.displayMetrics.density
        val left = FeatureOptions.marginDpToLayoutPx(options.marginLeft, density)
        val right = FeatureOptions.marginDpToLayoutPx(options.marginRight, density)
        val topGap = FeatureOptions.marginDpToLayoutPx(options.marginTop, density)
        val bottomGap = FeatureOptions.marginDpToLayoutPx(options.marginBottom, density)
        var topAdded = 0

        top?.let { strip ->
            val params = RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { addRule(RelativeLayout.ALIGN_PARENT_TOP); leftMargin = left; rightMargin = right; topMargin = topGap; bottomMargin = bottomGap }
            // Above-avatar time is a full-width, start-aligned row above the native
            // message content. Reserve at least its measured height so it never covers
            // the avatar, including when the configured vertical margins are negative.
            val rowWidth = row.width.takeIf { it > 0 } ?: host.resources.displayMetrics.widthPixels
            // User-entered full-Int margins can be enormous; use Long-backed bounded layout
            // arithmetic so View.MeasureSpec/parent padding never see wrapped dimensions.
            val available = FeatureOptions.safeLayoutSum(rowWidth, -row.paddingLeft, -row.paddingRight, -left, -right)
                .coerceAtLeast(dp(48))
            strip.measure(View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val reserve = FeatureOptions.safeLayoutSum(strip.measuredHeight, topGap.coerceAtLeast(0), bottomGap.coerceAtLeast(0))
                .coerceAtLeast(0)
            params.topMargin = FeatureOptions.safeLayoutSum(-reserve, topGap)
            topAdded = reserve
            binding.topAdded = reserve
            binding.topStrip = WeakReference(strip)
            row.setPadding(row.paddingLeft, FeatureOptions.safeLayoutSum(row.paddingTop, reserve), row.paddingRight, row.paddingBottom)
            row.addView(strip, params)
            RuntimeDiagnostics.hit("time.applied")
        }

        bottom?.let { strip ->
            strip.id = View.generateViewId()
            val bodyBounds = boundsInRoot(row, body)?.takeIf { it.width() > 0 }
            val rowWidth = row.width.takeIf { it > 0 } ?: host.resources.displayMetrics.widthPixels
            // Full-width box between the native bubble edge and the opposite row
            // edge. Unlike the old fixed measured width, the active trailing margin
            // really changes the sent timestamp's right edge. The opposite inset
            // remains available-width/wrapping space, as normal margins should.
            val baseLeft = if (snapshot.direction == 1 || bodyBounds == null) 0
                else FeatureOptions.safeLayoutDifference(bodyBounds.left, row.paddingLeft).coerceAtLeast(0)
            val baseRight = if (snapshot.direction != 1 || bodyBounds == null) 0
                else FeatureOptions.safeLayoutSum(rowWidth, -row.paddingRight, -bodyBounds.right).coerceAtLeast(0)
            val params = RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                addRule(RelativeLayout.BELOW, bodyChild.id)
                addRule(RelativeLayout.ALIGN_PARENT_LEFT)
                addRule(RelativeLayout.ALIGN_PARENT_RIGHT)
                physicalMargins(this, row,
                    FeatureOptions.safeLayoutSum(baseLeft, left), topGap,
                    FeatureOptions.safeLayoutSum(baseRight, right), bottomGap)
            }
            binding.bottomStrip = WeakReference(strip)
            row.addView(strip, params)
            RuntimeDiagnostics.hit("time.applied")
        }
        recallLabel?.let { notice ->
            val strip = verticalStrip(row).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(notice, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            val params = RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                addRule(RelativeLayout.BELOW, bottom?.id ?: bodyChild.id)
                addRule(RelativeLayout.ALIGN_PARENT_LEFT)
                addRule(RelativeLayout.ALIGN_PARENT_RIGHT)
                // Symmetric, fixed notice spacing. No timestamp insets/direction.
                physicalMargins(this, row, dp(8), dp(4), dp(8), dp(4))
            }
            binding.recallStrip = WeakReference(strip)
            row.addView(strip, params)
            RuntimeDiagnostics.hit("recall.rendered")
        }
        binding.originalTop = FeatureOptions.safeLayoutDifference(row.paddingTop, topAdded)
        binding.topAdded = topAdded
        if (dateLabel != null && nativeTime != null && !nativeAbove) {
            // Replace rather than duplicate WeChat's original timestamp. Restore it
            // before each native bind/refresh so default-mode visibility remains authoritative.
            binding.nativeTime = WeakReference(nativeTime)
            binding.nativeTimeVisibility = nativeTime.visibility
            nativeTime.visibility = View.GONE
        }
        if (actor != null) {
            val original = body.foreground
            val tint = GradientDrawable().apply {
                setColor(if (night) 0x22FF5252 else 0x18EF5350)
                setStroke(dp(1).coerceAtLeast(1), if (night) 0xFFFF8A80.toInt() else 0xFFD32F2F.toInt())
                cornerRadius = dp(5).toFloat()
            }
            // Preserve the native foreground (pressed-state ripple etc.) under
            // a transparent recall outline; restore only if our own layer remains.
            val decorated: Drawable = if (original == null) tint else LayerDrawable(arrayOf(original, tint))
            binding.originalForeground = WeakReference(original)
            binding.decoratedBody = WeakReference(body)
            binding.appliedForeground = WeakReference(decorated)
            body.foreground = decorated
        }
    }

    /** Remove conflicting native horizontal positioning; preserve all vertical rules. */
    private fun clearHorizontalRules(params: RelativeLayout.LayoutParams) {
        for (rule in intArrayOf(RelativeLayout.LEFT_OF, RelativeLayout.RIGHT_OF,
            RelativeLayout.ALIGN_LEFT, RelativeLayout.ALIGN_RIGHT, RelativeLayout.ALIGN_PARENT_LEFT,
            RelativeLayout.ALIGN_PARENT_RIGHT, RelativeLayout.CENTER_IN_PARENT, RelativeLayout.CENTER_HORIZONTAL,
            RelativeLayout.START_OF, RelativeLayout.END_OF, RelativeLayout.ALIGN_START, RelativeLayout.ALIGN_END,
            RelativeLayout.ALIGN_PARENT_START, RelativeLayout.ALIGN_PARENT_END)) params.removeRule(rule)
    }

    /** Keep resolved L/R and explicit start/end in agreement, including RTL reuse. */
    private fun physicalMargins(params: RelativeLayout.LayoutParams, row: View, left: Int, top: Int, right: Int, bottom: Int) {
        params.setMargins(left, top, right, bottom)
        val rtl = row.layoutDirection == View.LAYOUT_DIRECTION_RTL
        params.marginStart = if (rtl) right else left
        params.marginEnd = if (rtl) left else right
    }

    private fun verticalStrip(row: ViewGroup) = LinearLayout(row.context).apply {
        orientation = LinearLayout.VERTICAL; isClickable = false; isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun label(row: View, text: String, size: Float, foreground: String, background: String): TextView =
        TextView(row.context).apply {
            this.text = text; textSize = size
            setTextColor(Color.parseColor(foreground)); setBackgroundColor(Color.parseColor(background))
            isClickable = false; isFocusable = false; maxLines = 2; includeFontPadding = true
        }

    private fun removeDecoration(row: ViewGroup) {
        val binding = synchronized(boundRows) { boundRows.remove(row) } ?: return
        binding.nativeTime.get()?.let { view ->
            if (view is TextView) {
                binding.originalTimeText?.let { view.text = it }
                binding.nativeStyle?.restore(view)
            }
            view.visibility = binding.nativeTimeVisibility
        }
        binding.topStrip.get()?.takeIf { it.parent === row }?.let(row::removeView)
        binding.recallStrip.get()?.takeIf { it.parent === row }?.let(row::removeView)
        binding.bottomStrip.get()?.takeIf { it.parent === row }?.let(row::removeView)
        if (binding.topAdded > 0 && row.paddingTop == FeatureOptions.safeLayoutSum(binding.originalTop, binding.topAdded)) {
            row.setPadding(row.paddingLeft, binding.originalTop, row.paddingRight, row.paddingBottom)
        }
        val body = binding.decoratedBody.get()
        val applied = binding.appliedForeground.get()
        if (body != null && applied != null && body.foreground === applied) {
            body.foreground = binding.originalForeground.get()
        }
    }

    private fun findNativeHolder(view: View): Any? {
        val tag = view.tag
        if (tag != null && nativeHolderClass.isInstance(tag)) return tag
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findNativeHolder(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun holderView(holder: Any, name: String): View? {
        if (!nativeHolderClass.isInstance(holder)) return null
        // avatarIV/avatarMask/clickArea are declared on h0, inherited by be and
        // other concrete holders. getDeclaredField on those subclasses misses them.
        val field = holderFields[name] ?: nativeHolderClass.getDeclaredField(name)
            .apply { isAccessible = true }.also { holderFields[name] = it }
        return field.get(holder) as? View
    }
    private fun directChild(root: ViewGroup, view: View): View? {
        if (!within(root, view) || view === root) return null
        var current = view
        while (current.parent !== root) current = current.parent as? View ?: return null
        return current
    }
    private fun boundsInRoot(root: ViewGroup, view: View): Rect? = runCatching {
        val bounds = Rect(0, 0, view.width, view.height)
        root.offsetDescendantRectToMyCoords(view, bounds); bounds
    }.getOrNull()
    private fun within(root: View, child: View): Boolean {
        var view: View? = child
        repeat(24) { if (view === root) return true; view = view?.parent as? View }
        return false
    }
    private fun miss(code: String) {
        RuntimeDiagnostics.hit(code)
        if (warned.add(code)) runCatching { report(code, null) }
    }
    private fun warn(code: String, error: Throwable?) {
        if (error != null) RuntimeDiagnostics.hit("row.error")
        if (warned.add(code)) runCatching { report(code, error) }
    }
    private fun dp(value: Int) = (host.resources.displayMetrics.density * value).toInt()
}
