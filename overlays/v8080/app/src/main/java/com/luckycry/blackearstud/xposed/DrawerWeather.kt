package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import org.json.JSONObject
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt

/** Only a manually chosen city centre is used. No device location or profile access. */
internal class DrawerWeather(private val host: Application) {
    data class Result(
        val city: String,
        val temperature: String,
        val condition: String,
        val range: String,
        val extra: String,
        val feelsLike: String = "",
        val humidity: String = "",
        val windSpeed: String = "",
        val updatedAt: String = "",
        val stale: Boolean = false
    )

    private val prefs by lazy {
        host.getSharedPreferences("blackearstud.drawer.weather.v1", Context.MODE_PRIVATE)
    }

    fun city(): String? = prefs.getString("city", null)

    fun cached(): Result? = synchronized(stateLock) {
        val name = city() ?: return null
        val saved = prefs.getString("snapshot", null) ?: return null
        try {
            val record = JSONObject(saved)
            if (record.getString("city") != name) return null
            val fetched = record.getLong("fetched")
            val age = System.currentTimeMillis() - fetched
            if (age !in 0L..MAX_CACHE_MS) return null
            parse(name, record.getJSONObject("data"), fetched).copy(stale = age >= FRESH_MS)
        } catch (_: Exception) {
            null
        }
    }

    /** Call on a worker thread. A change of selection invalidates even A → B → A requests. */
    fun refresh(): Result? {
        if (Looper.myLooper() == Looper.getMainLooper()) return cached()
        val (place, ticket) = synchronized(stateLock) {
            val name = city() ?: return null
            val selected = places.firstOrNull { it.name == name } ?: return null
            val previous = cached()
            val now = SystemClock.elapsedRealtime()
            if (previous?.stale == false || now - lastAttempt < RETRY_MS) return previous
            lastAttempt = now
            revision++
            selected to revision
        }
        val response = try {
            val data = forecast(place)
            val fetched = System.currentTimeMillis()
            val result = parse(place.name, data, fetched)
            val saved = JSONObject().put("city", place.name).put("fetched", fetched).put("data", data)
            result to saved.toString()
        } catch (_: Exception) {
            null
        }
        return synchronized(stateLock) {
            if (revision != ticket || city() != place.name) return null
            if (response == null) return cached()
            prefs.edit().putString("snapshot", response.second).apply()
            response.first
        }
    }

    private fun select(name: String?) {
        synchronized(stateLock) {
            if (name == city()) return
            revision++
            lastAttempt = -RETRY_MS
            prefs.edit().putString("city", name).remove("snapshot").apply()
        }
    }

    /** Search always runs locally. Tapping a row opts in; clearing it also removes saved weather. */
    fun choose(activity: Activity, onChanged: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val builder = AlertDialog.Builder(activity)
        val context = builder.context
        val metrics = context.resources.displayMetrics
        fun dp(value: Int) = (value * metrics.density).roundToInt()
        val current = city()
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
        }
        body.addView(TextView(context).apply {
            text = "当前：${current ?: "未选择"}\n选择后将通过 Open-Meteo 查询所选城市中心的天气，不读取手机定位。"
            textSize = 13f
        })
        val search = EditText(context).apply {
            hint = "搜索省、市或区县"
            setSingleLine(true)
            textSize = 16f
        }
        body.addView(search, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val labels = ArrayList<String>()
        val rowAdapter = ArrayAdapter<String>(context, android.R.layout.simple_list_item_single_choice, labels)
        val list = ListView(context).apply {
            choiceMode = ListView.CHOICE_MODE_SINGLE
            adapter = rowAdapter
        }
        body.addView(list, ViewGroup.LayoutParams.MATCH_PARENT, minOf(dp(290), metrics.heightPixels / 3))
        val empty = TextView(context).apply {
            text = "未收录该地区，请试试所在城市或附近城市。"
            setPadding(0, dp(16), 0, dp(16))
        }
        body.addView(empty)
        list.emptyView = empty
        var visible = emptyList<Place>()
        fun filter(value: String) {
            val key = value.trim().replace(" ", "").replace("·", "").replace("省", "")
                .replace("市", "").removeSuffix("区").removeSuffix("县")
            visible = places.filter { key in it.searchKey }
            labels.clear()
            labels.addAll(visible.map { it.label })
            list.clearChoices()
            rowAdapter.notifyDataSetChanged()
            val checked = visible.indexOfFirst { it.name == current }
            if (checked >= 0) list.setItemChecked(checked, true)
            list.setSelection(if (key.isEmpty()) checked.coerceAtLeast(0) else 0)
        }
        filter("")
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = filter(s?.toString().orEmpty())
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        })
        builder.setTitle("天气城市").setView(body).setNegativeButton("取消", null)
        if (current != null) builder.setNeutralButton("清除城市") { _, _ ->
            select(null)
            onChanged()
        }
        val dialog = builder.create()
        list.setOnItemClickListener { _, _, position, _ ->
            val picked = visible.getOrNull(position) ?: return@setOnItemClickListener
            select(picked.name)
            dialog.dismiss()
            onChanged()
        }
        dialog.show()
    }

    private fun forecast(place: Place): JSONObject {
        val url = URL("https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=Asia%2FShanghai" +
            "&temperature_unit=celsius&wind_speed_unit=kmh")
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 5000
            connection.readTimeout = 6000
            connection.setRequestProperty("Accept", "application/json")
            require(connection.responseCode == 200)
            // Bound the response even when the server uses chunked transfer or compression.
            val chars = CharArray(16384)
            var size = 0
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { input ->
                while (size < chars.size) {
                    val n = input.read(chars, size, chars.size - size)
                    if (n < 0) break
                    size += n
                }
            }
            require(size in 1 until chars.size)
            return JSONObject(String(chars, 0, size))
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(name: String, data: JSONObject, fetched: Long): Result {
        val current = data.getJSONObject("current")
        val daily = data.getJSONObject("daily")
        val time = LocalDateTime.parse(current.getString("time"))
        val age = fetched - time.toInstant(ZoneOffset.ofHours(8)).toEpochMilli()
        require(age in -900000L..7200000L && daily.getJSONArray("time").getString(0) == time.toLocalDate().toString())
        fun degrees(value: Double): String {
            require(value in -120.0..100.0)
            return "${value.roundToInt()}°"
        }
        val temperature = degrees(current.getDouble("temperature_2m"))
        val high = daily.getJSONArray("temperature_2m_max").getDouble(0)
        val low = daily.getJSONArray("temperature_2m_min").getDouble(0)
        require(high >= low)
        val feels = degrees(current.getDouble("apparent_temperature"))
        val rh = current.getDouble("relative_humidity_2m")
        val speed = current.getDouble("wind_speed_10m")
        require(rh in 0.0..100.0 && speed in 0.0..500.0)
        val humidity = "${rh.roundToInt()}%"
        val wind = "${speed.roundToInt()} km/h"
        val condition = when (current.getInt("weather_code")) {
            0 -> "晴"
            1 -> "晴间多云"
            2 -> "多云"
            3 -> "阴"
            45, 48 -> "雾"
            51, 53, 55 -> "毛毛雨"
            56, 57, 66, 67 -> "冻雨"
            61 -> "小雨"
            63 -> "中雨"
            65 -> "大雨"
            71, 77 -> "小雪"
            73 -> "中雪"
            75 -> "大雪"
            80, 81 -> "阵雨"
            82 -> "强阵雨"
            85, 86 -> "阵雪"
            95 -> "雷阵雨"
            96, 99 -> "雷雨伴冰雹"
            else -> "未知天气"
        }
        return Result(name, temperature, condition, "${degrees(high)} / ${degrees(low)}",
            "体感 $feels · 湿度 $humidity · 风速 $wind", feels, humidity, wind, time.format(clockFormat))
    }

    private data class Place(val province: String, val name: String, val lat: Double, val lon: Double) {
        val searchKey = province + name.replace("·", "")
        val label = when {
            name == "北京" -> "北京（默认）"
            name.startsWith(province) -> name
            else -> "$province · $name"
        }
    }

    private companion object {
        const val FRESH_MS = 15 * 60_000L
        const val MAX_CACHE_MS = 6 * 60 * 60_000L
        const val RETRY_MS = 60_000L
        val stateLock = Any()
        var revision = 0L
        var lastAttempt = -RETRY_MS
        val clockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ROOT)

        // Rounded city centres, never a user's device coordinates. Each row: region and name,lat,lon triples.
        val places by lazy {
            CENTRES.trim().lineSequence().flatMap { row ->
                val parts = row.trim().split(' ')
                parts.asSequence().drop(1).map { triple ->
                    val (name, lat, lon) = triple.split(',')
                    Place(parts.first(), name, lat.toDouble(), lon.toDouble())
                }
            }.toList()
        }
        const val CENTRES = """
北京 北京,39.90,116.40 北京·海淀,39.96,116.30 北京·朝阳,39.92,116.44 北京·昌平,40.22,116.23 北京·通州,39.91,116.66 北京·大兴,39.73,116.34 北京·顺义,40.13,116.65 北京·丰台,39.86,116.29 北京·房山,39.75,116.14 北京·怀柔,40.32,116.63 北京·密云,40.38,116.84 北京·平谷,40.14,117.12 北京·延庆,40.46,115.97
上海 上海,31.23,121.47 上海·浦东,31.22,121.54 上海·松江,31.03,121.23 上海·嘉定,31.38,121.27 上海·闵行,31.11,121.38 上海·崇明,31.62,121.40
天津 天津,39.12,117.20 天津·滨海,39.00,117.71 天津·蓟州,40.04,117.41
重庆 重庆,29.56,106.55 重庆·万州,30.81,108.41 重庆·涪陵,29.70,107.39 重庆·黔江,29.53,108.77 重庆·永川,29.36,105.93
广东 广州,23.13,113.26 深圳,22.54,114.06 珠海,22.27,113.58 汕头,23.35,116.68 佛山,23.02,113.12 韶关,24.81,113.60 湛江,21.27,110.36 肇庆,23.05,112.47 江门,22.58,113.08 茂名,21.66,110.93 惠州,23.11,114.42 梅州,24.29,116.12 汕尾,22.79,115.38 河源,23.74,114.70 阳江,21.86,111.98 清远,23.68,113.06 东莞,23.02,113.75 中山,22.52,113.39 潮州,23.66,116.62 揭阳,23.55,116.37 云浮,22.92,112.04
浙江 杭州,30.27,120.16 宁波,29.87,121.55 温州,28.00,120.70 嘉兴,30.75,120.76 湖州,30.89,120.09 绍兴,30.00,120.58 金华,29.08,119.65 衢州,28.94,118.87 舟山,29.99,122.21 台州,28.66,121.42 丽水,28.47,119.92 义乌,29.31,120.08
江苏 南京,32.06,118.80 无锡,31.49,120.31 徐州,34.21,117.28 常州,31.81,119.97 苏州,31.30,120.59 南通,31.98,120.89 连云港,34.60,119.22 淮安,33.61,119.02 盐城,33.35,120.16 扬州,32.39,119.42 镇江,32.19,119.43 泰州,32.46,119.92 宿迁,33.96,118.28 昆山,31.39,120.98
四川 成都,30.66,104.07 自贡,29.34,104.78 攀枝花,26.58,101.72 泸州,28.87,105.44 德阳,31.13,104.40 绵阳,31.47,104.68 广元,32.44,105.84 遂宁,30.53,105.59 内江,29.58,105.06 乐山,29.55,103.77 南充,30.84,106.11 眉山,30.08,103.85 宜宾,28.76,104.64 广安,30.46,106.63 达州,31.21,107.47 雅安,29.98,103.01 巴中,31.87,106.75 资阳,30.13,104.63 阿坝·马尔康,31.90,102.22 甘孜·康定,30.05,101.96 凉山·西昌,27.89,102.27
湖北 武汉,30.59,114.31 黄石,30.20,115.04 十堰,32.63,110.80 宜昌,30.69,111.29 襄阳,32.01,112.12 鄂州,30.39,114.89 荆门,31.04,112.20 孝感,30.92,113.92 荆州,30.34,112.24 黄冈,30.45,114.87 咸宁,29.84,114.32 随州,31.69,113.38 恩施,30.27,109.49 仙桃,30.36,113.45 潜江,30.40,112.90 天门,30.66,113.17 神农架,31.74,110.68
湖南 长沙,28.23,112.94 株洲,27.83,113.13 湘潭,27.83,112.94 衡阳,26.89,112.57 邵阳,27.24,111.47 岳阳,29.36,113.13 常德,29.03,111.70 张家界,29.12,110.48 益阳,28.55,112.36 郴州,25.77,113.01 永州,26.42,111.61 怀化,27.55,109.98 娄底,27.70,111.99 湘西·吉首,28.26,109.70
福建 福州,26.07,119.30 厦门,24.48,118.09 莆田,25.45,119.01 三明,26.26,117.64 泉州,24.87,118.68 漳州,24.51,117.65 南平,27.33,118.12 龙岩,25.08,117.02 宁德,26.67,119.55
山东 济南,36.65,117.12 青岛,36.07,120.38 淄博,36.81,118.05 枣庄,34.81,117.32 东营,37.43,118.67 烟台,37.46,121.45 潍坊,36.71,119.16 济宁,35.42,116.59 泰安,36.20,117.09 威海,37.51,122.12 日照,35.42,119.53 临沂,35.10,118.36 德州,37.44,116.36 聊城,36.46,115.99 滨州,37.38,117.97 菏泽,35.23,115.48
河北 石家庄,38.04,114.51 唐山,39.63,118.18 秦皇岛,39.94,119.60 邯郸,36.63,114.54 邢台,37.07,114.50 保定,38.87,115.46 张家口,40.77,114.89 承德,40.95,117.96 沧州,38.30,116.84 廊坊,39.54,116.68 衡水,37.74,115.67 雄安,39.05,115.93
山西 太原,37.87,112.55 大同,40.08,113.30 阳泉,37.86,113.58 长治,36.20,113.12 晋城,35.49,112.85 朔州,39.33,112.43 晋中,37.69,112.75 运城,35.03,111.01 忻州,38.42,112.73 临汾,36.09,111.52 吕梁,37.52,111.14
陕西 西安,34.26,108.94 铜川,34.90,108.95 宝鸡,34.36,107.24 咸阳,34.33,108.71 渭南,34.50,109.51 延安,36.59,109.49 汉中,33.07,107.02 榆林,38.29,109.73 安康,32.68,109.03 商洛,33.87,109.94
河南 郑州,34.75,113.63 开封,34.80,114.31 洛阳,34.62,112.45 平顶山,33.77,113.19 安阳,36.10,114.39 鹤壁,35.75,114.30 新乡,35.30,113.93 焦作,35.22,113.24 濮阳,35.76,115.03 许昌,34.04,113.85 漯河,33.58,114.02 三门峡,34.77,111.20 南阳,33.00,112.53 商丘,34.41,115.65 信阳,32.15,114.09 周口,33.63,114.70 驻马店,33.01,114.02 济源,35.07,112.60
安徽 合肥,31.82,117.23 芜湖,31.35,118.43 蚌埠,32.92,117.39 淮南,32.63,117.00 马鞍山,31.67,118.51 淮北,33.96,116.80 铜陵,30.95,117.81 安庆,30.54,117.06 黄山,29.72,118.34 滁州,32.30,118.32 阜阳,32.89,115.81 宿州,33.65,116.96 六安,31.75,116.52 亳州,33.84,115.78 池州,30.66,117.49 宣城,30.94,118.76
江西 南昌,28.68,115.86 景德镇,29.27,117.18 萍乡,27.62,113.85 九江,29.71,116.00 新余,27.82,114.92 鹰潭,28.26,117.07 赣州,25.83,114.93 吉安,27.11,114.99 宜春,27.82,114.42 抚州,27.95,116.36 上饶,28.45,117.94
辽宁 沈阳,41.80,123.43 大连,38.91,121.61 鞍山,41.11,122.99 抚顺,41.88,123.96 本溪,41.30,123.77 丹东,40.00,124.35 锦州,41.10,121.13 营口,40.67,122.24 阜新,42.02,121.67 辽阳,41.27,123.24 盘锦,41.12,122.07 铁岭,42.22,123.73 朝阳,41.57,120.45 葫芦岛,40.71,120.84
吉林 长春,43.82,125.32 吉林,43.84,126.55 四平,43.17,124.35 辽源,42.89,125.14 通化,41.73,125.94 白山,41.94,126.42 松原,45.14,124.83 白城,45.62,122.84 延边·延吉,42.91,129.51
黑龙江 哈尔滨,45.80,126.53 齐齐哈尔,47.35,123.92 鸡西,45.30,130.97 鹤岗,47.35,130.30 双鸭山,46.65,131.16 大庆,46.59,125.10 伊春,47.73,128.90 佳木斯,46.80,130.32 七台河,45.77,131.00 牡丹江,44.55,129.63 黑河,50.25,127.53 绥化,46.64,126.97 大兴安岭·加格达奇,50.42,124.12 漠河,52.97,122.54
内蒙古 呼和浩特,40.84,111.75 包头,40.66,109.84 乌海,39.66,106.79 赤峰,42.26,118.89 通辽,43.62,122.26 鄂尔多斯,39.61,109.78 呼伦贝尔·海拉尔,49.21,119.76 巴彦淖尔,40.74,107.39 乌兰察布,40.99,113.13 兴安盟·乌兰浩特,46.08,122.07 锡林郭勒·锡林浩特,43.94,116.09 阿拉善·巴彦浩特,38.83,105.67
广西 南宁,22.82,108.37 柳州,24.33,109.42 桂林,25.27,110.29 梧州,23.48,111.28 北海,21.48,109.12 防城港,21.69,108.35 钦州,21.98,108.65 贵港,23.11,109.60 玉林,22.64,110.16 百色,23.90,106.62 贺州,24.40,111.57 河池,24.69,108.09 来宾,23.75,109.22 崇左,22.40,107.36
海南 海口,20.04,110.20 三亚,18.25,109.51 三沙,16.83,112.34 儋州,19.52,109.58 琼海,19.26,110.47 文昌,19.54,110.80 万宁,18.80,110.39 陵水,18.51,110.04 五指山,18.78,109.52 东方,19.10,108.65
贵州 贵阳,26.65,106.63 六盘水,26.59,104.83 遵义,27.73,106.93 安顺,26.25,105.95 毕节,27.30,105.29 铜仁,27.72,109.19 黔西南·兴义,25.09,104.90 黔东南·凯里,26.58,107.98 黔南·都匀,26.26,107.52
云南 昆明,25.04,102.71 曲靖,25.49,103.80 玉溪,24.35,102.54 保山,25.11,99.16 昭通,27.34,103.72 丽江,26.86,100.23 普洱,22.79,100.97 临沧,23.89,100.09 楚雄,25.03,101.55 红河·蒙自,23.36,103.38 文山,23.37,104.25 西双版纳·景洪,22.01,100.80 大理,25.61,100.27 德宏·芒市,24.43,98.59 怒江·泸水,25.85,98.85 迪庆·香格里拉,27.83,99.70
西藏 拉萨,29.65,91.13 日喀则,29.27,88.88 昌都,31.14,97.17 林芝,29.65,94.36 山南,29.24,91.77 那曲,31.48,92.05 阿里·噶尔,32.50,80.10
甘肃 兰州,36.06,103.83 嘉峪关,39.77,98.29 金昌,38.52,102.19 白银,36.54,104.14 天水,34.58,105.72 武威,37.93,102.64 张掖,38.93,100.45 平凉,35.54,106.66 酒泉,39.73,98.49 庆阳,35.71,107.64 定西,35.58,104.63 陇南,33.40,104.92 临夏,35.60,103.21 甘南·合作,34.98,102.91 敦煌,40.14,94.66
青海 西宁,36.62,101.78 海东,36.48,102.41 海北·海晏,36.90,100.90 黄南·同仁,35.52,102.02 海南州·共和,36.28,100.62 果洛·玛沁,34.47,100.24 玉树,33.00,97.01 海西·德令哈,37.37,97.37 格尔木,36.41,94.90
宁夏 银川,38.49,106.23 石嘴山,38.99,106.38 吴忠,37.99,106.20 固原,36.01,106.24 中卫,37.51,105.19
新疆 乌鲁木齐,43.83,87.62 克拉玛依,45.58,84.89 吐鲁番,42.95,89.19 哈密,42.82,93.52 昌吉,44.01,87.30 博尔塔拉·博乐,44.90,82.05 巴音郭楞·库尔勒,41.73,86.17 阿克苏,41.17,80.26 克孜勒苏·阿图什,39.72,76.17 喀什,39.47,75.99 和田,37.11,79.92 伊犁·伊宁,43.91,81.32 塔城,46.75,82.98 阿勒泰,47.85,88.14 石河子,44.31,86.08
香港 香港,22.32,114.17
澳门 澳门,22.20,113.55
台湾 台北,25.04,121.56 新北,25.01,121.47 桃园,24.99,121.30 台中,24.15,120.67 台南,23.00,120.20 高雄,22.63,120.30 基隆,25.13,121.74 新竹,24.81,120.97 嘉义,23.48,120.45 宜兰,24.75,121.75 花莲,23.98,121.60 台东,22.76,121.15 苗栗,24.56,120.82 彰化,24.08,120.54 南投,23.91,120.69 云林,23.71,120.54 屏东,22.67,120.49 澎湖,23.57,119.57
"""
    }
}
