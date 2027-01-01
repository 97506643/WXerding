"""Project the generated close-friend settings and motion sources onto JVM doubles.

Only the host account accessor, device callbacks and scheduling are simulated here.
The real per-engine runtime/accessor is tested separately by verify-close-friends-jvm.
"""

STUBS = {
    'Account.kt': '''package com.luckycry.blackearstud.xposed
object CloseFriendRuntime {
    var active: String? = null
    fun accountTag(loader: ClassLoader): String? = active
}''',
    'App.kt': '''package android.app
import android.os.Bundle
class Activity
class Application : android.content.Context() {
    val sensors = android.hardware.SensorManager()
    lateinit var lifecycle: ActivityLifecycleCallbacks
    fun getSystemService(name: String) = sensors
    fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) { lifecycle = callback }
    interface ActivityLifecycleCallbacks {
        fun onActivityResumed(activity: Activity)
        fun onActivityPaused(activity: Activity)
        fun onActivityDestroyed(activity: Activity)
        fun onActivityCreated(activity: Activity, state: Bundle?)
        fun onActivityStarted(activity: Activity)
        fun onActivityStopped(activity: Activity)
        fun onActivitySaveInstanceState(activity: Activity, state: Bundle)
    }
}''',
    'Sensors.kt': '''package android.hardware
class Sensor { companion object { const val TYPE_ACCELEROMETER = 1 } }
class SensorEvent(val timestamp: Long, val values: FloatArray)
interface SensorEventListener {
    fun onSensorChanged(event: SensorEvent)
    fun onAccuracyChanged(sensor: Sensor?, accuracy: Int)
}
class SensorManager {
    companion object { const val SENSOR_DELAY_GAME = 1 }
    var listener: SensorEventListener? = null
    var available = true
    var registrations = 0
    fun getDefaultSensor(type: Int): Sensor? = if (available) Sensor() else null
    fun registerListener(l: SensorEventListener, s: Sensor, delay: Int, h: android.os.Handler): Boolean {
        check(listener == null); listener = l; registrations++; return true
    }
    fun unregisterListener(l: SensorEventListener) { check(l === listener); listener = null }
}''',
    'Main.kt': '''package android.os
class Looper { companion object { fun getMainLooper() = Looper() } }
class Handler(looper: Looper) {
    companion object { var timeout: Runnable? = null }
    fun post(r: Runnable) = r.run()
    fun removeCallbacks(r: Runnable) { if (timeout === r) timeout = null }
    fun postDelayed(r: Runnable, ms: Long) { check(ms in 1L..300000L); timeout = r }
}''',
    'Toast.kt': '''package android.widget
class Toast {
    companion object { const val LENGTH_SHORT=0; fun makeText(c: Any, text: String, n: Int) = Toast() }
    fun show() = Unit
}''',
    'Schedule.kt': '''package kotlinx.coroutines
object Dispatchers { val Main = this; val immediate = this; val IO = this }
class CoroutineScope(dispatcher: Any)
fun CoroutineScope.launch(body: () -> Unit) = body()
fun <T> withContext(dispatcher: Any, body: () -> T): T = body()''',
}

CASES = r'''run {
    val start = checks
    val opts = com.luckycry.blackearstud.config.CloseFriendOptions
    val account = com.luckycry.blackearstud.xposed.CloseFriendRuntime
    val a = "a".repeat(64); val b = "b".repeat(64)
    account.active = a
    val app = android.app.Application(); val store = HostSettingsStore(app)
    val sensors = app.sensors
    val activity = android.app.Activity()
    val key = opts.tempRevealKey(a)
    val ended = mutableListOf<Pair<String, Long>>()
    com.luckycry.blackearstud.xposed.CloseFriendShake(app, store) { id, until -> ended += id to until }.install()
    val life = app.lifecycle
    val longKey = opts.KEY_TEMP_REVEAL_UNTIL
    val shakeKey = opts.KEY_SHAKE_TO_HIDE
    fun reveal(until: Long, tag: String = a, target: String = key) = store.call("setLong",
        extras = data("account" to tag, "key" to target, "value" to until))
    fun edit(ids: String, expected: String = "[]", tag: String = a) = store.call("setCloseFriendList",
        extras = data("account" to tag, "ids" to ids, "expected" to expected))
    fun shake(listener: android.hardware.SensorEventListener, step: Long = 150L) {
        for (i in 1..3) {
            val ns = i * step * 1_000_000L
            listener.onSensorChanged(android.hardware.SensorEvent(ns, floatArrayOf(25f, 0f, 0f)))
            listener.onSensorChanged(android.hardware.SensorEvent(ns + 1L, floatArrayOf(0f, 0f, 9.8f)))
        }
    }
    val ids = "[\"wxid_alpha\"]"
    val deadline = System.currentTimeMillis() + 210_000L
    val defaults = snap(store)
    case(defaults.getString("closeFriendAccount") == a && defaults.getString("closeFriendIds") == "[]")
    case(!defaults.getBoolean(opts.KEY_HIDE_AT_SOMEONE) && !defaults.getBoolean(shakeKey))
    val rules = com.luckycry.blackearstud.config.CloseFriendOptions.Controls()
    for (item in com.luckycry.blackearstud.config.CloseFriendOptions.Switch.entries) {
        case(defaults.getBoolean(item.key) == item.default && item.key in opts.booleanKeys)
        case(bit(store, item.key, true).getBoolean(item.key))
        case(HostSettingsStore(Context(app.prefs.restart())).preferences.getBoolean(item.key, false))
        case(!bit(store, item.key, false).getBoolean(item.key))
    }
    fun configure(raw: String, before: String) = store.call("setCloseFriendControls", extras = data("value" to raw, "expected" to before))
    val adjusted = rules.copy(quickTaps=8, historyWindowMs=300, vibrationMode=3, listCommand="#friends").encode()
    case(configure(adjusted, rules.encode()).getString(opts.KEY_CONTROLS) == adjusted)
    denied { configure(adjusted, rules.encode()) }
    denied { configure("[]", adjusted) }
    case(!rules.copy(quickTaps=1).valid() && !rules.copy(longPressMs=3001).valid())
    case(!rules.copy(historyWindowMs=299).valid() && !rules.copy(vibrationMode=4).valid())
    case(!rules.copy(listCommand="#reveal").valid() && !rules.copy(listCommand="#hide2").valid())
    case(!rules.copy(settingsCommand="text").valid() && !rules.copy(listCommand="#h").valid())
    case(HostSettingsStore(Context(app.prefs.restart())).preferences.getString(opts.KEY_CONTROLS,null) == adjusted)
    case(opts.remainingMs(300001L, 1L) == 300000L && opts.remainingMs(300002L, 1L) == 0L)
    case(opts.remainingMs(5L, 5L) == 0L && opts.remainingMs(Long.MAX_VALUE) == 0L)
    denied { reveal(deadline) }
    denied { edit("[123]") }; denied { edit("[\"wxid_alpha\",\"wxid_alpha\"]") }
    case(edit(ids).getString("closeFriendIds") == ids)
    denied { edit("[]") }; denied { edit("[]", ids, b) }
    denied { reveal(deadline, a, opts.tempRevealKey(b)) }; denied { reveal(Long.MAX_VALUE) }
    case(bit(store, opts.KEY_HIDE_AT_SOMEONE, true).getBoolean(opts.KEY_HIDE_AT_SOMEONE))
    case(HostSettingsStore(Context(app.prefs.restart())).preferences.getBoolean(opts.KEY_HIDE_AT_SOMEONE, false))
    life.onActivityResumed(activity)
    case(reveal(deadline).getLong(longKey) == deadline && sensors.registrations == 0)
    val privateData = checkNotNull(store.preferences.getString(opts.KEY_DATA, null))
    val archive = store.backupSnapshot()
    case(opts.KEY_CONTROLS !in archive && !store.restoreBackup(archive + (opts.KEY_CONTROLS to rules.encode())))
    case(opts.KEY_DATA !in archive && archive[opts.KEY_HIDE_AT_SOMEONE] == true && key !in archive)
    case(!store.restoreBackup(archive + (key to deadline)) && !store.restoreBackup(archive + (longKey to deadline)))
    case(bit(store, shakeKey, true).getBoolean(shakeKey) && sensors.listener != null)
    val stale = checkNotNull(sensors.listener)
    life.onActivityPaused(activity)
    case(sensors.listener == null && android.os.Handler.timeout == null)
    shake(stale); case(snap(store).getLong(longKey) == deadline && ended.isEmpty())
    life.onActivityResumed(activity)
    val current = checkNotNull(sensors.listener)
    shake(current, 20L); case(ended.isEmpty())
    shake(current, 1200L); case(ended.isEmpty())
    life.onActivityPaused(activity); life.onActivityResumed(activity)
    account.active = b
    shake(checkNotNull(sensors.listener))
    case(ended.isEmpty() && snap(store).getLong(longKey) == 0L && snap(store).getString("closeFriendIds") == "[]")
    case(store.preferences.getLong(key, 0L) == deadline)
    account.active = a; life.onActivityResumed(activity)
    app.prefs.fail = true
    shake(checkNotNull(sensors.listener))
    case(snap(store).getLong(longKey) == deadline && ended.isEmpty() && sensors.listener != null)
    app.prefs.fail = false
    shake(checkNotNull(sensors.listener))
    case(snap(store).getLong(longKey) == 0L && ended == listOf(a to deadline))
    case(sensors.listener == null && android.os.Handler.timeout == null)
    sensors.available = false
    case(reveal(deadline).getLong(longKey) == deadline && sensors.listener == null)
    case(reveal(0L).getLong(longKey) == 0L)
    sensors.available = true; reveal(deadline)
    val obsolete = checkNotNull(sensors.listener)
    reveal(deadline + 1L); shake(obsolete)
    case(snap(store).getLong(longKey) == deadline + 1L && ended.size == 1)
    bit(store, shakeKey, false); case(sensors.listener == null)
    val changedIds = "[\"wxid_gamma\"]"
    case(edit(changedIds, ids).getLong(longKey) == 0L)
    case(!store.restoreBackup(archive + (opts.KEY_DATA to privateData)))
    case(store.restoreBackup(archive) && snap(store).getString("closeFriendIds") == changedIds)
    case(snap(store).getString(opts.KEY_CONTROLS) == adjusted)
    case(edit("[]", changedIds).getLong(longKey) == 0L)
    case(store.preferences.getString(opts.KEY_DATA, null) == "")
    case(edit(ids).getLong(longKey) == 0L)
    case(store.restoreBackup(archive) && snap(store).getString("closeFriendIds") == ids && snap(store).getLong(longKey) == 0L)
    val foreign = FakePreferences().apply { seed(opts.KEY_HIDE_AT_SOMEONE, true); seed(shakeKey, true); seed(opts.KEY_DATA, privateData) }
    val migrated = HostSettingsStore(Context(), foreign)
    case(!snap(migrated).getBoolean(opts.KEY_HIDE_AT_SOMEONE) && !snap(migrated).getBoolean(shakeKey) && snap(migrated).getString("closeFriendIds") == "[]")
    account.active = null; life.onActivityDestroyed(activity)
    case(snap(store).getString("closeFriendIds") == "[]" && sensors.listener == null)
    println("PASS ${checks-start} generated close-friend store/motion assertions (simulated account, Android sensors and synchronous scheduling)")
}
'''


def project(text, replace_once):
    text = replace_once(text, 'public static final int MODE_PRIVATE=0;',
        'public static final int MODE_PRIVATE=0; public static final String SENSOR_SERVICE="sensor"; '
        'public Context getApplicationContext(){return this;} public ClassLoader getClassLoader(){return getClass().getClassLoader();}')
    marker = 'test = put(\'LocalSettingsTest.kt\','
    text = replace_once(text, marker, 'motion_fakes = [put(name, body) for name, body in ' + repr(STUBS) + '.items()]\n' + marker)
    marker = 'str(mock), str(test),'
    text = replace_once(text, marker, marker + ' *map(str, motion_fakes),\n'
        "                str(root / 'app/src/main/java/com/luckycry/blackearstud/config/CloseFriendOptions.kt'),\n"
        "                str(root / 'app/src/main/java/com/luckycry/blackearstud/xposed/CloseFriendShake.kt'),")
    marker = 'println("PASS $checks real HostSettingsStore'
    return replace_once(text, marker, CASES + marker)
