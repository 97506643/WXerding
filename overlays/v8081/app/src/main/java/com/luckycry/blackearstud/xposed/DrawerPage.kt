package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.icu.util.ChineseCalendar
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.widget.*
import com.luckycry.blackearstud.ui.HostSettingsScreen
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** The renderer belongs to one opening, not the Application. No user data in layout preferences. */
internal class DrawerPage(
    private val a: Activity,
    private val identity: DrawerIdentity,
    private val weather: DrawerWeather,
    private val scroll: ScrollView,
    private val close: (() -> Unit) -> Unit
) {
    companion object {
        const val IMAGE_REQUEST = 0x6E42
        private val worker = Executors.newFixedThreadPool(3) { r -> Thread(r,"blackear-drawer").apply { isDaemon = true } }
        private val cardNames = linkedMapOf("clock" to "日期与时间", "weather" to "天气", "wallet" to "钱包", "actions" to "快捷操作", "quote" to "一言", "image" to "图片")
        private val actionNames = linkedMapOf("friend" to "添加朋友", "moments" to "朋友圈", "channels" to "视频号", "read" to "清空未读", "module" to "黑耳钉设置", "scan" to "扫一扫", "wallet" to "收付款", "favorites" to "收藏", "wechat" to "微信设置", "pay" to "付款码")
        private const val DEFAULT_CARDS = "clock,weather,wallet,actions,quote"
        private const val DEFAULT_ACTIONS = "friend,moments,channels,read,module"
        private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
        private val dateFmt = DateTimeFormatter.ofPattern("M月d日 E", Locale.CHINA)
    }
    private val prefs = a.getSharedPreferences("blackearstud.drawer.layout.v1", Context.MODE_PRIVATE)
    private val ui = Handler(Looper.getMainLooper())
    private val density = a.resources.displayMetrics.density
    private val night = (a.resources.configuration.uiMode and 48) == 32
    private fun tone(day: Int, dark: Int) = (if (night) dark else day) or Color.BLACK
    val surface = tone(0xf8fbf4, 0x101510)
    private val subtle = tone(0xf2f5ee, 0x1a211c)
    private val ink = tone(0x1a211b, 0xe1e7df)
    private val muted = tone(0x424941, 0xc1c9be)
    private val green = tone(0xbdedc3, 0x20512d)
    private val onGreen = tone(0x22522e, 0xbdedc3)
    private val accent = tone(0x3c6845, 0xa1d3a9)
    private val contrast = tone(0xffffff, 0x073916)
    private val content = col().apply { pad(18,14,18,22) }
    private var live = true
    private var profile: DrawerIdentity.Profile? = null
    private var masked = prefs.getBoolean("hide",false)
    private var place = weather.cached()
    private var weatherTicket = 0
    private var fetching = false
    private var photo: Bitmap? = null
    private var photoRead = false
    private var quote = DrawerExtras.quote(prefs)
    private var quoteBusy = false
    private var settings = false
    private var draft: MutableList<String>? = null
    private var shortcuts: MutableList<String>? = null
    private var grid = false
    val editing get() = draft != null
    var picking = false
        private set
    var dragging = false
        private set
    private var headerUpdate: (() -> Unit)? = null
    private var walletUpdate: (() -> Unit)? = null
    private var clockUpdate: (() -> Unit)? = null
    private var weatherBox: LinearLayout? = null
    private val tick = object : Runnable {
        override fun run() {
            if (!live) return
            clockUpdate?.invoke()
            ui.postDelayed(this, 60030L - System.currentTimeMillis()%60000L)
        }
    }

    private fun dp(i: Int) = (density*i).roundToInt()
    private fun View.pad(l:Int, t:Int, r:Int, b:Int) = setPadding(dp(l),dp(t),dp(r),dp(b))
    private fun col() = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isBaselineAligned = false }
    private fun dim(n:Int) = if (n > 0) dp(n) else n
    private fun <T: View> LinearLayout.put(v:T, w:Int = -2, h:Int = -2, weight:Float = 0f, left:Int = 0, top:Int = 0, align:Int = -1): T {
        addView(v, LinearLayout.LayoutParams(dim(w),dim(h),weight).apply { leftMargin = dp(left); topMargin = dp(top); gravity = align })
        return v
    }
    private fun rounded(fill:Int, r:Int, stroke:Int? = null) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r).toFloat(); if (stroke!=null) setStroke(dp(1),stroke)
    }
    private fun View.press(r:Int=16, action:()->Unit) {
        foreground = RippleDrawable(ColorStateList.valueOf(0x22618b65),null,rounded(Color.WHITE,r))
        setOnClickListener { if (live) action() }
    }
    private fun text(value:String, size:Int, color:Int = ink, weight:Int = 400, lines:Int = 1) = TextView(a).apply {
        text = value; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_SP,size.toFloat())
        includeFontPadding = false; gravity = Gravity.CENTER_VERTICAL; maxLines = lines; ellipsize = TextUtils.TruncateAt.END
        if (weight > 400) typeface = if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, weight, false) else Typeface.DEFAULT_BOLD
        if (lines>1) setLineSpacing(0f,1.16f)
    }
    private fun TextView.fit(min:Int,max:Int) = setAutoSizeTextTypeUniformWithConfiguration(min,max,1,TypedValue.COMPLEX_UNIT_SP)
    private fun icon(kind:String, tint:Int = accent) = DrawerSymbol(a,kind,tint)
    private fun button(kind:String, label:String, size:Int = 44, tint:Int = ink, action:()->Unit) = FrameLayout(a).apply {
        contentDescription = label; isFocusable = true; minimumWidth = dp(size); minimumHeight = dp(size)
        addView(icon(kind,tint),FrameLayout.LayoutParams(dp(if(size<36) 18 else 24),dp(if(size<36) 18 else 24),Gravity.CENTER)); press(30,action)
    }
    private fun toast(msg:String) = Toast.makeText(a.applicationContext,msg,Toast.LENGTH_SHORT).show()
    private fun card(fill:Int = subtle, radius:Int = 24) = col().apply { background = rounded(fill,radius); clipToOutline = true }
    private fun list(key:String, fallback:String, allowed:Map<String,String>) = prefs.getString(key,fallback).orEmpty().split(',').filter { it in allowed }.distinct()
    private fun cards() = list("cards",DEFAULT_CARDS,cardNames)
    private fun actions() = list("actions",DEFAULT_ACTIONS,actionNames)
    private fun <T> async(block:()->T, done:(T?)->Unit) {
        worker.execute {
            val result = runCatching(block).getOrNull()
            ui.post { if (live && !a.isFinishing && !a.isDestroyed) done(result) }
        }
    }
    fun start() {
        scroll.addView(content, FrameLayout.LayoutParams(-1,-2)); render(); tick.run()
    }
    fun opened() {
        if (!live || profile != null) return
        async({ identity.read() }) { profile = it; headerUpdate?.invoke(); walletUpdate?.invoke() }
        if ("weather" in cards() && weather.city()!=null && place?.stale!=false) refreshWeather()
        if ("quote" in cards() && prefs.getBoolean("onlineQuote",false) && prefs.getLong("quoteAt",0) < System.currentTimeMillis()-3600000L) updateQuote()
    }
    fun release() {
        live = false; ui.removeCallbacksAndMessages(null); profile = null; photo = null
        walletUpdate = null; headerUpdate = null; clockUpdate = null; weatherBox = null
    }
    fun back(): Boolean {
        if (!settings) return false
        settings = false; render(true); return true
    }
    private fun render(reset:Boolean = false) {
        val y = if (reset) 0 else scroll.scrollY
        content.removeAllViews(); clockUpdate = null; headerUpdate = null; walletUpdate = null; weatherBox = null
        if (editing) editor() else if (settings) preferences() else {
            content.put(header(),-1)
            for (key in cards()) {
                val view = when (key) {
                    "clock" -> clock()
                    "weather" -> card(green).also { box -> weatherBox = box; drawWeather() }
                    "wallet" -> wallet()
                    "actions" -> if (actions().isNotEmpty()) shortcutsCard() else continue
                    "quote" -> quoteCard()
                    "image" -> imageCard()
                    else -> continue
                }
                content.put(view,-1,top=14)
            }
        }
        scroll.post { if (live) scroll.scrollTo(0,y) }
    }

    private fun header() = row().apply {
        minimumHeight = dp(62)
        val holder = FrameLayout(a).apply { background = rounded(green,29); clipToOutline = true; contentDescription = "个人信息" }
        val letter = text("我",22,onGreen,600).apply { gravity = Gravity.CENTER }
        val avatar = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        holder.addView(letter,-1,-1); holder.addView(avatar,-1,-1); holder.press(29) { go("profile") }
        put(holder,58,58)
        val details = put(col(),0,-2,1f,6); details.pad(6,5,6,5)
        val name = details.put(text("微信用户",22,ink,600),-1,32)
        val state = details.put(row(),-1,18)
        state.put(View(a).apply { background = rounded(0xff31b36b.toInt(),4) },8,8)
        val status = state.put(text("在线",12,muted,500),left=5)
        status.maxWidth = dp(99); state.put(icon("next",muted),18,18)
        details.press(12) { go("status") }
        put(button("gear","侧栏设置",48) { settings = true; render(true) },48,48,left=6)
        headerUpdate = {
            val p = profile
            name.text = p?.name?.takeIf(String::isNotBlank) ?: "微信用户"
            status.text = p?.status?.takeIf(String::isNotBlank) ?: "在线"
            val nick = p?.name.orEmpty()
            letter.text = if(nick.isBlank()) "我" else nick.substring(0,nick.offsetByCodePoints(0,1))
            avatar.setImageBitmap(p?.avatar); letter.visibility = if(p?.avatar==null) View.VISIBLE else View.GONE
        }; headerUpdate?.invoke()
    }
    private fun lunar():String {
        val cal = ChineseCalendar().apply { timeInMillis = System.currentTimeMillis() }
        val month = "正二三四五六七八九十冬腊"[cal.get(ChineseCalendar.MONTH)]
        val n = cal.get(ChineseCalendar.DAY_OF_MONTH)
        val day = when(n) { 10 -> "初十"; 20 -> "二十"; 30 -> "三十"; else -> "初十廿"[n/10].toString() + "〇一二三四五六七八九"[n%10] }
        return "农历" + (if(cal.get(ChineseCalendar.IS_LEAP_MONTH)==1) "闰" else "") + month + "月" + day
    }
    private fun clock() = card().apply {
        pad(18,18,18,18)
        val line = put(row(),-1,48); line.gravity = Gravity.BOTTOM
        val time = line.put(text("00:00",36,ink,700),-2,48)
        time.maxWidth = (DrawerSwipe.width(a.window.decorView.width)*.37f).roundToInt().coerceAtLeast(dp(88))
        time.fit(25,36)
        val showLunar = prefs.getBoolean("lunar",false)
        val date = line.put(text("",12,muted,500,if(showLunar) 2 else 1),0,-2,1f,10)
        date.pad(0,0,0,5); date.minimumHeight = dp(21)
        val greeting = put(text("",18,ink,500,3),-1,top=6)
        greeting.minimumHeight = dp(56)
        greeting.gravity = Gravity.TOP
        greeting.setLineSpacing(dp(4).toFloat(),1f)
        clockUpdate = {
            val now = LocalDateTime.now(); time.text = now.format(timeFmt)
            date.text = now.format(dateFmt) + if (showLunar) runCatching { "\n"+lunar() }.getOrDefault("") else ""
            greeting.text = when(now.hour) {
                in 5..11 -> "早上好，今天也要保持好心情。"
                in 12..17 -> "下午好，愿今天一切顺利。"
                else -> "晚上好，愿你今晚安心入睡。"
            }
        }; clockUpdate?.invoke()
        setOnLongClickListener { toggle("lunar"); true }
    }
    private fun chooseCity() {
        weather.choose(a) {
            if (live) {
                place = weather.cached(); weatherTicket++; fetching = false
                if (settings) render() else drawWeather()
                if (weather.city()!=null) refreshWeather()
            }
        }
    }
    private fun refreshWeather() {
        if (fetching) return
        fetching = true; val ticket = ++weatherTicket; drawWeather()
        async({ weather.refresh() }) { result ->
            if (ticket == weatherTicket) {
                fetching = false; place = result?.takeIf { it.city == weather.city() }; drawWeather()
            }
        }
    }
    private fun drawWeather() {
        val box = weatherBox ?: return
        box.removeAllViews(); val data = place; val city = weather.city()
        box.press(24) { if(city==null) chooseCity() else refreshWeather() }
        box.setOnLongClickListener { chooseCity(); true }
        val title = box.put(row(),-1,top=17); title.pad(18,0,18,0)
        title.put(icon("pin",onGreen),18,18)
        title.put(text(city ?: "选择天气城市",14,onGreen,600),0,24,1f,5)
        val stamp = when {
            fetching -> "更新中…"
            data==null && city!=null -> "点按重试"
            data==null -> "Open-Meteo"
            data.stale -> "缓存于 ${data.updatedAt}"
            else -> "更新于 ${data.updatedAt}"
        }
        title.put(text(stamp,11,onGreen,500).apply { alpha=.68f },left=4)
        val body = box.put(row(),-1,114); body.pad(18,0,18,0)
        val degrees = body.put(col(),0,-2,1f)
        val temp = degrees.put(text(data?.temperature ?: "--°",57,onGreen,600),-1,64); temp.fit(26,57)
        val feels = when { data!=null -> "体感 ${data.feelsLike}"; city==null -> "点按选择城市"; fetching -> "正在获取天气"; else -> "暂无天气数据" }
        degrees.put(text(feels,12,onGreen).apply { alpha=.75f },-1,18)
        val desc = body.put(col(),96); desc.gravity = Gravity.CENTER_HORIZONTAL
        val condition = data?.condition.orEmpty()
        val glyph = when { condition=="晴" -> "sun"; "雷" in condition -> "storm"; "雪" in condition -> "snow"; "雨" in condition -> "rain"; "云" in condition -> "partly"; else -> "cloud" }
        desc.put(icon(glyph,onGreen),52,52)
        desc.put(text(if(data==null) "天气" else condition,14,onGreen,500),-2,22)
        val rule = (onGreen and 0xffffff) or 0x22000000
        box.put(View(a).apply { setBackgroundColor(rule) },-1,1)
        val metrics = box.put(row(),-1,68)
        fun metric(kind:String, value:String, label:String) {
            if(metrics.childCount>0) metrics.put(View(a).apply { setBackgroundColor(rule) },1,48)
            val segment = metrics.put(row(),0,-1,1f); segment.pad(6,0,4,0); segment.gravity = Gravity.CENTER
            segment.put(icon(kind,onGreen),18,18)
            val info = segment.put(col(),0,-2,1f,6)
            info.put(text(value,14,onGreen,600),-1,20).fit(9,14)
            info.put(text(label,11,onGreen,500).apply { alpha = .68f },-1,16).fit(9,11)
        }
        metric("temp",data?.range ?: "-- / --","最高 / 最低"); metric("drop",data?.humidity ?: "--","湿度"); metric("wind",data?.windSpeed ?: "--","风速")
    }
    private fun wallet() = card(green).apply {
        pad(18,18,18,18)
        val label = put(row(),-1,24); label.put(icon("wallet",onGreen),20,20)
        label.put(text("当前余额",14,onGreen,600),left=8)
        val balance = put(text("",36,onGreen,700),-1,47,top=14); balance.fit(16,36)
        walletUpdate = {
            balance.letterSpacing = if(masked) .11f else 0f
            balance.text = if(masked) "******" else profile?.balance ?: "¥ --"
        }; walletUpdate?.invoke()
        press(24) { masked = !masked; walletUpdate?.invoke() }
        setOnLongClickListener { go("wallet"); true }
        val actions = put(row(),-1,50,top=14)
        fun pill(key:String, title:String, filled:Boolean) {
            val color = if(filled) contrast else accent
            val tile = actions.put(row(),0,-1,1f,if(filled) 10 else 0)
            tile.gravity = Gravity.CENTER; tile.pad(5,0,5,0)
            tile.background = rounded(if(filled) accent else Color.TRANSPARENT,28,accent)
            tile.put(icon(key,color),18,18); tile.put(text(title,14,color,500),left=7)
            tile.press(28) { go(key) }
        }
        pill("scan","扫一扫",false); pill("pay","付款码",true)
    }
    private fun entry(label:String, kind:String, detail:String?=null, action:()->Unit) = row().apply {
        minimumHeight = dp(56); pad(16,9,16,9)
        put(icon(kind),24,24)
        val body = put(col(),0,-2,1f,16)
        body.put(text(label,16,ink,400),-1)
        if(detail!=null) body.put(text(detail,12,muted,400,2),-1,top=3)
        put(icon("next",muted),24,24,left=6); press(14,action)
    }
    private fun shortcutsCard() = card(surface,22).apply {
        val entries = actions()
        if (prefs.getBoolean("grid",false)) {
            pad(6,6,6,6)
            entries.chunked(3).forEach { group ->
                val strip = put(row(),-1)
                for (key in group) {
                    val tile = strip.put(col(),0,76,1f); tile.gravity = Gravity.CENTER
                    tile.put(icon(key),24,24); tile.put(text(actionNames.getValue(key),12,ink,500),top=5)
                    tile.press(18) { go(key) }
                }
            }
        } else for(key in entries) put(entry(actionNames.getValue(key),key) { go(key) },-1)
    }
    private fun go(key:String) {
        if (key=="read") {
            AlertDialog.Builder(a).setTitle("清空未读？").setMessage("将当前会话列表中的未读会话标为已读，不删除消息。")
                .setNegativeButton("取消",null).setPositiveButton("标为已读") { _,_ ->
                    close { DrawerActions.markRead(a.application) }
                }.show(); return
        }
        close {
            val ok = runCatching {
                if(key=="module") { HostSettingsScreen.show(a); true } else DrawerActions.start(a,key)
            }.getOrDefault(false)
            if(!ok) toast("微信暂时无法打开此页面")
        }
    }

    private fun quoteCard() = card(subtle,22).apply {
        pad(18,16,18,16)
        val line = put(row(),-1)
        line.put(icon("quote"),22,22); line.put(text("一言",14,accent,600),0,-2,1f,8)
        if (quoteBusy) line.put(text("更新中…",11,muted))
        put(text(quote.first,16,ink,500,7),-1,top=10)
        if (prefs.getBoolean("source",true) && quote.second.isNotBlank()) {
            put(text("—— ${quote.second}",12,muted,400,2).apply { gravity = Gravity.END },-1,top=10)
        }
        press(22) { updateQuote() }
    }
    private fun updateQuote() {
        if (quoteBusy) return
        if (!prefs.getBoolean("onlineQuote",false)) {
            quote = DrawerExtras.localQuote(quote.first); render(); return
        }
        quoteBusy = true; render()
        async({ DrawerExtras.onlineQuote(prefs) }) {
            quoteBusy = false
            if (prefs.getBoolean("onlineQuote",false)) {
                if (it == null) toast("一言刷新失败，已保留原文") else quote = it
                render()
            }
        }
    }
    private fun imageCard() = card().apply {
        val bitmap = photo
        if (!photoRead) {
            photoRead = true
            async({ DrawerExtras.readImage(a) }) { if (photo==null && it!=null) { photo=it; render() } }
        }
        val mode = prefs.getInt("mode",0).coerceIn(0,3)
        val height = prefs.getInt("height",240).coerceIn(80,800)
        if (bitmap != null) {
            val image = ImageView(a).apply {
                setImageBitmap(bitmap); adjustViewBounds = mode==3; maxHeight = dp(800)
                scaleType = when (mode) { 0 -> ImageView.ScaleType.CENTER_CROP; 2 -> ImageView.ScaleType.FIT_XY; else -> ImageView.ScaleType.FIT_CENTER }
            }
            put(image,-1,if(mode==3) -2 else height)
        } else {
            put(text("选择图片",16,accent,500).apply { gravity = Gravity.CENTER },-1,120)
        }
        press(24) { if(bitmap==null) chooseImage() else imageSettings() }
    }
    private fun imageSettings() {
        val labels = arrayOf("替换图片","裁剪填充","完整显示","拉伸填充","适应比例","调整高度","移除本地图片")
        AlertDialog.Builder(a).setTitle("图片卡片").setItems(labels) { _,i -> when(i) {
            0 -> chooseImage()
            in 1..4 -> { prefs.edit().putInt("mode",i-1).apply(); render() }
            5 -> {
                val seek = SeekBar(a).apply { max=90; progress=(prefs.getInt("height",240)-80)/8 }
                val dlg = AlertDialog.Builder(a).setTitle("高度 ${80+seek.progress*8} dp").setView(seek)
                    .setNegativeButton("取消",null).setPositiveButton("确定") { _,_ ->
                        prefs.edit().putInt("height",80+seek.progress*8).apply(); render()
                    }.show()
                seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onStartTrackingTouch(s:SeekBar) = Unit
                    override fun onStopTrackingTouch(s:SeekBar) = Unit
                    override fun onProgressChanged(s:SeekBar,p:Int,user:Boolean) { dlg.setTitle("高度 ${80+p*8} dp") }
                })
            }
            6 -> { DrawerExtras.clearImage(a); photo=null; photoRead=true; render() }
        }}.show()
    }
    private fun chooseImage() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        picking = true
        runCatching { a.startActivityForResult(i,IMAGE_REQUEST) }.onFailure { picking=false; toast("无法打开系统图片选择器") }
    }
    fun receiveImage(code:Int, data:Intent?) {
        picking=false
        val uri=data?.data ?: return
        if (code!=Activity.RESULT_OK || uri.scheme!="content") return
        async({ DrawerExtras.importImage(a,uri) }) { bitmap ->
            if (bitmap==null) toast("图片无法读取或尺寸过大") else { photo=bitmap; photoRead=true; render() }
        }
    }

    private fun toggle(key:String) {
        val newValue = !prefs.getBoolean(key,key=="source")
        prefs.edit().putBoolean(key,newValue).apply()
        if(key=="hide") masked=newValue
        if(key=="onlineQuote") {
            if(newValue) updateQuote() else quote=DrawerExtras.localQuote(quote.first)
        }
        render()
    }
    private fun preferences() {
        val nav = content.put(row(),-1,56)
        nav.put(button("back","返回") { back() },44,44); nav.put(text("侧栏设置",22,ink,600),left=6)
        val tools = content.put(card(),-1,top=14)
        tools.put(entry("编辑模式","drag","添加、删除或拖动卡片和快捷操作") {
            draft=cards().toMutableList(); shortcuts=actions().toMutableList(); grid=prefs.getBoolean("grid",false); render(true)
        },-1)
        tools.put(entry("天气城市","pin",weather.city() ?: "未选择 · 选择后联网获取天气") { chooseCity() },-1)
        fun flag(label:String, key:String, description:String?=null) {
            val line = tools.put(row(),-1); line.minimumHeight=dp(56); line.pad(16,10,16,10)
            val caption = line.put(col(),0,-2,1f)
            caption.put(text(label,15,ink,500,2),-1)
            if(description!=null) caption.put(text(description,12,muted,400,3),-1,top=4)
            line.put(Switch(a).apply {
                isChecked=prefs.getBoolean(key,key=="source"); isClickable=false; isFocusable=false
                thumbTintList=ColorStateList.valueOf(if(isChecked) accent else muted)
            },left=6)
            line.press { toggle(key) }
        }
        flag("显示农历","lunar")
        flag("默认隐藏余额","hide","点按余额临时显示，关闭后重新隐藏。")
        flag("联网获取一言","onlineQuote","开启后请求 hitokoto.cn；关闭时使用本地诗句。")
        flag("显示一言来源","source")
        if ("image" in cards()) tools.put(entry("图片卡片","image","更换图片、缩放方式与高度") { imageSettings() },-1)
        content.put(entry("黑耳钉设置","module") { go("module") },-1,top=14)
        content.put(text("天气数据：Open-Meteo · 选择城市后按需更新。长按天气卡可切换城市。",12,muted,400,3),-1,top=12)
    }

    fun discardPrompt() {
        if (!live) return
        AlertDialog.Builder(a).setTitle("放弃本次布局更改？").setNegativeButton("继续编辑",null)
            .setPositiveButton("放弃") { _,_ -> draft=null; shortcuts=null; settings=false; render(true) }.show()
    }
    private fun save() {
        val names = draft?.toList() ?: return
        val keys = shortcuts?.toList() ?: return
        if ("actions" in names && keys.isEmpty()) { toast("请添加快捷操作，或移除该卡片"); return }
        val edit = prefs.edit().putString("cards",names.joinToString(",")).putString("actions",keys.joinToString(",")).putBoolean("grid",grid)
        if(!edit.commit()) { toast("布局未能保存，请重试"); return }
        draft=null; shortcuts=null; settings=false; render(true)
        if ("weather" in names && weather.city()!=null && place?.stale!=false) refreshWeather()
        toast("已保存侧栏布局")
    }
    private fun addItem(list:MutableList<String>, all:Map<String,String>, title:String) {
        val keys = all.keys.filterNot(list::contains)
        if(keys.isEmpty()) { toast("已全部添加"); return }
        AlertDialog.Builder(a).setTitle(title).setItems(keys.map { all.getValue(it) }.toTypedArray()) { _,i ->
            list.add(keys[i]); render()
        }.show()
    }
    private fun editor() {
        val cards = draft ?: return; val acts = shortcuts ?: return
        val bar=content.put(row(),-1,54)
        bar.put(text("编辑模式",20,ink,600),0,-2,1f)
        bar.put(button("close","放弃编辑",40) { discardPrompt() },40,40)
        bar.put(button("save","保存侧栏布局",40,accent) { save() },40,40)
        bar.put(button("plus","添加卡片",40,accent) { addItem(cards,cardNames,"添加卡片") },40,40)
        content.put(text("长按左侧把手拖动排序，或点按箭头调整。",12,muted,400,2),-1,top=6)
        fun section(items:MutableList<String>,labels:Map<String,String>) {
            val group=content.put(card(),-1,top=14)
            fun move(from:Int,to:Int) {
                if(from in items.indices && to in items.indices && from!=to) { items.add(to,items.removeAt(from)); render() }
            }
            items.forEachIndexed { i, key ->
                val cell=group.put(row(),-1,54)
                val grab=cell.put(button("drag","长按排序",36,muted) { toast("长按并拖动可排序") },36,36)
                cell.put(text(labels.getValue(key),15,ink,500,2),0,-2,1f)
                cell.put(button("up","上移",32) { move(i,i-1) },32,32).alpha = if(i==0) .2f else 1f
                cell.put(button("down","下移",32) { move(i,i+1) },32,32).alpha = if(i==items.lastIndex) .2f else 1f
                cell.put(button("close","移除",34,0xffbd5149.toInt()) { items.remove(key); render() },34,34)
                grab.setOnLongClickListener {
                    dragging = cell.startDragAndDrop(null,View.DragShadowBuilder(cell),cell,0)
                    dragging
                }
                cell.setOnDragListener { target,event ->
                    val source=event.localState as? View
                    if(source==null || source.parent!==group) return@setOnDragListener false
                    when(event.action) {
                        DragEvent.ACTION_DRAG_ENTERED -> target.setBackgroundColor(green)
                        DragEvent.ACTION_DRAG_EXITED -> target.setBackgroundColor(Color.TRANSPARENT)
                        DragEvent.ACTION_DROP -> { dragging=false; target.setBackgroundColor(Color.TRANSPARENT); move(group.indexOfChild(source),i) }
                        DragEvent.ACTION_DRAG_ENDED -> { dragging=false; target.setBackgroundColor(Color.TRANSPARENT) }
                    }; true
                }
            }
        }
        section(cards,cardNames)
        content.put(entry("添加卡片","plus") { addItem(cards,cardNames,"添加卡片") },-1)
        if("actions" in cards) {
            content.put(entry("快捷操作","gear",if(grid) "横向磁贴 · 点击切换" else "纵向列表 · 点击切换") { grid=!grid; render() },-1,top=10)
            section(acts,actionNames)
            content.put(entry("添加操作","plus") { addItem(acts,actionNames,"添加操作") },-1)
        }
        content.put(text("保存侧栏布局",15,contrast,600).apply {
            gravity=Gravity.CENTER; background=rounded(accent,24); press(24) { save() }
        },-1,48,top=14)
        content.put(text("恢复默认布局",14,accent,500).apply {
            gravity=Gravity.CENTER; press { draft=DEFAULT_CARDS.split(',').toMutableList(); shortcuts=DEFAULT_ACTIONS.split(',').toMutableList(); grid=false; render(true) }
        },-1,48,top=6)
    }
}
