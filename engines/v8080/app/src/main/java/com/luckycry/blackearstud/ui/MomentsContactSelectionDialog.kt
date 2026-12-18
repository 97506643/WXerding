package com.luckycry.blackearstud.ui

import android.app.Activity
import android.app.Application
import android.app.Dialog
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.luckycry.blackearstud.core.MomentsFakeLikeRules
import java.util.WeakHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/** Pure, bounded selection state: filtering never discards hidden or unavailable initial IDs. */
internal class ContactSelectionState(candidates: List<MomentsFakeLikeRules.Like>, initial: Set<String>) {
    private val all = candidates.asSequence().filter { MomentsFakeLikeRules.id(it.id) }.distinctBy { it.id }.take(5000).toList()
    private val chosen = initial.filter(MomentsFakeLikeRules::id).toCollection(LinkedHashSet())
    val count get() = chosen.size
    val canConfirm get() = count <= LIMIT
    fun selected(): Set<String> = LinkedHashSet(chosen)
    fun contains(id: String) = id in chosen
    fun clear() { chosen.clear() }
    fun toggle(id: String): Boolean {
        if (!MomentsFakeLikeRules.id(id)) return false
        if (chosen.remove(id)) return true
        if (chosen.size >= LIMIT) return false
        chosen.add(id); return true
    }
    fun filtered(query: String): List<MomentsFakeLikeRules.Like> {
        val needle = query.trim()
        return if (needle.isEmpty()) all else all.filter { it.name.contains(needle, true) || it.id.contains(needle, true) }
    }
    companion object { const val LIMIT = 500 }
}

/** Resource-independent native dialog. Caller owns account validation and native avatar loading. */
internal object MomentsContactSelectionDialog {
    fun show(activity: Activity, candidates: List<MomentsFakeLikeRules.Like>, initial: Set<String>,
             bindAvatar: (ImageView, MomentsFakeLikeRules.Like) -> Unit, isCurrent: () -> Boolean,
             onSelected: (Set<String>) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || !isCurrent()) return
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val surface = Color.parseColor(if (night) "#242426" else "#FFFFFF")
        val ink = Color.parseColor(if (night) "#F1F1F3" else "#202024")
        val secondary = Color.parseColor(if (night) "#AAAAB2" else "#82828B")
        val accent = Color.parseColor("#3480FF")
        fun rounded(fill: Int, radius: Int) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(radius).toFloat() }
        fun text(value: String, size: Float, color: Int) = TextView(activity).apply {
            this.text = value; textSize = size; setTextColor(color)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL); includeFontPadding = false
        }
        val state = ContactSelectionState(candidates, initial)
        val dialog = Dialog(activity, if (night) android.R.style.Theme_DeviceDefault_Dialog_NoActionBar else android.R.style.Theme_DeviceDefault_Light_Dialog_NoActionBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(surface, 24)
            setPadding(0, dp(22), 0, dp(12))
        }
        val heading = text("选择联系人", 20f, ink).apply { setPadding(dp(20), 0, dp(20), dp(16)) }
        root.addView(heading, LinearLayout.LayoutParams(-1, -2))
        val search = EditText(activity).apply {
            hint = "搜索昵称或 ID"; textSize = 15f; setTextColor(ink); setHintTextColor(secondary)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL); includeFontPadding = false
            setSingleLine(true); setPadding(dp(14), 0, dp(14), 0)
            background = rounded(if (night) 0xff343438.toInt() else 0xfff2f3f5.toInt(), 16)
            minimumHeight = 0
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(44)).apply { setMargins(dp(16), 0, dp(16), dp(10)) })
        val summary = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), 0, dp(16), 0) }
        val count = text("", 13f, secondary)
        summary.addView(count, LinearLayout.LayoutParams(0, dp(36), 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        count.gravity = Gravity.CENTER_VERTICAL
        val clear = text("清空已选", 13f, accent).apply { setPadding(dp(12), dp(8), dp(4), dp(8)); isClickable = true }
        summary.addView(clear); root.addView(summary)
        val list = ListView(activity).apply {
            divider = null; dividerHeight = 0; isVerticalScrollBarEnabled = true
            cacheColorHint = Color.TRANSPARENT
        }
        val empty = text("没有匹配的联系人", 14f, secondary).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(empty, LinearLayout.LayoutParams(-1, 0, 1f))
        val footer = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), dp(10), dp(16), 0) }
        fun button(label: String) = Button(activity).apply {
            this.text = label; textSize = 16f; isAllCaps = false
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL); includeFontPadding = false
            stateListAnimator = null; elevation = 0f; minimumHeight = dp(44)
        }
        val cancel = button("取消").apply { setTextColor(accent); background = rounded(surface, 14) }
        val confirm = button("确定").apply { setTextColor(Color.WHITE); background = rounded(accent, 14) }
        footer.addView(cancel, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(10) })
        footer.addView(confirm, LinearLayout.LayoutParams(0, dp(44), 1f)); root.addView(footer)
        dialog.setContentView(root)
        var closed = false
        var accepted = false
        var adapter: ContactAdapter? = null
        var lifecycle: Application.ActivityLifecycleCallbacks? = null
        var watcher: TextWatcher? = null
        fun cleanup() {
            if (closed) return
            closed = true
            lifecycle?.let(activity.application::unregisterActivityLifecycleCallbacks); lifecycle = null
            watcher?.let(search::removeTextChangedListener); watcher = null
            list.setOnScrollListener(null); list.adapter = null
            adapter?.dispose(); adapter = null
            clear.setOnClickListener(null); cancel.setOnClickListener(null); confirm.setOnClickListener(null)
            root.removeAllViews()
        }
        fun valid(): Boolean {
            val valid = !closed && !activity.isFinishing && !activity.isDestroyed && runCatching(isCurrent).getOrDefault(false)
            if (!valid && !closed) { dialog.dismiss(); cleanup() }
            return valid
        }
        fun refreshCount() {
            count.text = "已选 ${state.count} / ${ContactSelectionState.LIMIT}"
            confirm.isEnabled = state.canConfirm; confirm.alpha = if (state.canConfirm) 1f else .45f
            clear.isEnabled = state.count > 0
        }
        adapter = ContactAdapter(activity, state.filtered(""), state, ink, secondary, accent,
            valid = ::valid, bindAvatar = bindAvatar,
            onToggle = { id ->
                if (valid()) {
                    if (!state.toggle(id)) Toast.makeText(activity, "最多选择500人", Toast.LENGTH_SHORT).show()
                    refreshCount(); adapter?.notifyDataSetChanged()
                }
            })
        list.adapter = adapter
        fun filter(query: String) {
            if (!valid()) return
            val values = state.filtered(query)
            adapter?.replace(values)
            list.visibility = if (values.isEmpty()) View.GONE else View.VISIBLE
            empty.visibility = if (values.isEmpty()) View.VISIBLE else View.GONE
        }
        watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { filter(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) = Unit
        }.also(search::addTextChangedListener)
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) { valid() }
            override fun onScroll(view: AbsListView?, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) { valid() }
        })
        clear.setOnClickListener { if (valid()) { state.clear(); refreshCount(); adapter?.notifyDataSetChanged() } }
        cancel.setOnClickListener { dialog.dismiss() }
        confirm.setOnClickListener {
            if (!accepted && dialog.isShowing && valid() && state.canConfirm) {
                accepted = true
                val selected = state.selected()
                dialog.dismiss()
                // Recheck after cleanup: account can change independently of the visible row.
                if (!activity.isFinishing && !activity.isDestroyed && isCurrent()) onSelected(selected)
            }
        }
        dialog.setOnDismissListener { cleanup() }
        try {
            if (!valid()) { cleanup(); return }
            refreshCount(); filter("")
            if (!valid()) { cleanup(); return }
            lifecycle = object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStopped(owner: Activity) { if (owner === activity) dialog.dismiss() }
                override fun onActivityDestroyed(owner: Activity) { if (owner === activity) dialog.dismiss() }
                override fun onActivityCreated(owner: Activity, state: Bundle?) = Unit
                override fun onActivityStarted(owner: Activity) = Unit
                override fun onActivityResumed(owner: Activity) = Unit
                override fun onActivityPaused(owner: Activity) = Unit
                override fun onActivitySaveInstanceState(owner: Activity, state: Bundle) = Unit
            }.also(activity.application::registerActivityLifecycleCallbacks)
            if (!valid()) { cleanup(); return }
            dialog.show()
            dialog.window?.apply {
                setBackgroundDrawable(rounded(surface, 24))
                val metrics = activity.resources.displayMetrics
                setLayout(min((metrics.widthPixels - dp(32)).coerceAtLeast(1), dp(560)), (metrics.heightPixels * .75f).roundToInt())
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            }
        } catch (_: RuntimeException) { dialog.dismiss(); cleanup() }
    }

    private class ContactAdapter(private val activity: Activity, private var rows: List<MomentsFakeLikeRules.Like>,
        private val state: ContactSelectionState, private val ink: Int, private val secondary: Int, private val accent: Int,
        private val valid: () -> Boolean, private val bindAvatar: (ImageView, MomentsFakeLikeRules.Like) -> Unit,
        private val onToggle: (String) -> Unit) : BaseAdapter() {
        private val avatars = WeakHashMap<ImageView, Boolean>()
        private var disposed = false
        private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
        private class Holder(val avatar: ImageView, val name: TextView, val id: TextView, val check: SelectionMark) { var boundId = "" }
        override fun getCount() = if (disposed) 0 else rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        fun replace(values: List<MomentsFakeLikeRules.Like>) { rows = values; notifyDataSetChanged() }
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row: LinearLayout
            val holder: Holder
            if (convertView is LinearLayout && convertView.tag is Holder) {
                row = convertView; holder = row.tag as Holder
            } else {
                row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(72); setPadding(dp(16), dp(10), dp(16), dp(10)) }
                val avatar = ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
                row.addView(avatar, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) })
                fun label(size: Float, color: Int) = TextView(activity).apply {
                    textSize = size; setTextColor(color); typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    includeFontPadding = false; setSingleLine(true); ellipsize = TextUtils.TruncateAt.END
                }
                val name = label(16f, ink); val id = label(12f, secondary)
                val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(id, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) }) }
                row.addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
                val mark = SelectionMark(activity, accent, secondary)
                row.addView(mark, LinearLayout.LayoutParams(dp(24), dp(24)))
                holder = Holder(avatar, name, id, mark); row.tag = holder
            }
            // Every recycled row first loses its previous native AvatarDrawable.
            holder.avatar.setImageDrawable(null); holder.boundId = ""
            if (disposed || !valid()) return row
            val value = rows.getOrNull(position) ?: return row
            holder.boundId = value.id
            holder.avatar.setImageDrawable(InitialAvatar(value.name, secondary))
            avatars[holder.avatar] = true
            holder.name.text = value.name; holder.id.text = value.id
            holder.check.checked = state.contains(value.id); holder.check.invalidate()
            row.contentDescription = "${value.name}，${value.id}，${if (state.contains(value.id)) "已选择" else "未选择"}"
            row.setOnClickListener { if (!disposed && valid() && holder.boundId == value.id) onToggle(value.id) }
            if (valid() && holder.boundId == value.id) runCatching { bindAvatar(holder.avatar, value) }.onFailure {
                if (!disposed && holder.boundId == value.id) holder.avatar.setImageDrawable(InitialAvatar(value.name, secondary))
            }
            return row
        }
        fun dispose() { disposed = true; rows = emptyList(); avatars.keys.toList().forEach { it.setImageDrawable(null) }; avatars.clear() }
    }

    private class SelectionMark(context: android.content.Context, private val accent: Int, private val gray: Int) : View(context) {
        var checked = false
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        override fun onDraw(canvas: Canvas) {
            val size = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f
            paint.color = if (checked) accent else gray; paint.strokeWidth = size / 16f
            paint.style = if (checked) Paint.Style.FILL else Paint.Style.STROKE
            canvas.drawCircle(cx, cy, size * .42f, paint)
            if (checked) {
                paint.color = Color.WHITE; paint.style = Paint.Style.STROKE; paint.strokeWidth = size * .09f; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
                path.reset(); path.moveTo(cx - size * .2f, cy); path.lineTo(cx - size * .04f, cy + size * .15f); path.lineTo(cx + size * .22f, cy - size * .15f)
                canvas.drawPath(path, paint)
            }
        }
    }
    private class InitialAvatar(name: String, private val gray: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val letter = name.trim().takeIf { it.isNotEmpty() }?.let { it.substring(0, it.offsetByCodePoints(0, 1)) } ?: "?"
        override fun draw(canvas: Canvas) {
            val side = min(bounds.width(), bounds.height()).toFloat(); val x = bounds.exactCenterX(); val y = bounds.exactCenterY()
            paint.color = gray; paint.alpha = 30; canvas.drawCircle(x, y, side / 2f, paint)
            paint.alpha = 255; paint.color = gray; paint.textSize = side * .38f; paint.textAlign = Paint.Align.CENTER
            canvas.drawText(letter, x, y - (paint.ascent() + paint.descent()) / 2f, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Suppress("DEPRECATION") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
