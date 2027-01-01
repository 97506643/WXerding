package com.luckycry.blackearstud.xposed

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.luckycry.blackearstud.config.CloseFriendOptions as Options
import com.luckycry.blackearstud.config.HostSettingsStore
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opt-in. Motion can only end the current reveal, never start or extend one. */
internal class CloseFriendShake(
    private val host: Application,
    private val store: HostSettingsStore,
    private val onEnded: (String, Long) -> Unit
) : Application.ActivityLifecycleCallbacks, SharedPreferences.OnSharedPreferenceChangeListener {
    private val main = Handler(Looper.getMainLooper())
    private val resumed = WeakHashMap<Activity, Boolean>()
    private val prefs = store.preferences
    private val refreshTask = Runnable { refresh() }
    private var listening: SensorEventListener? = null
    private var sensors: SensorManager? = null
    private var saving = false

    fun install() {
        host.registerActivityLifecycleCallbacks(this)
        prefs.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) {
        if (key == Options.KEY_SHAKE_TO_HIDE || key == Options.KEY_DATA ||
            (key != null && Options.isTempRevealKey(key))) main.post(refreshTask)
    }

    private fun stop() {
        main.removeCallbacks(refreshTask)
        val previous = listening ?: return
        listening = null
        runCatching { sensors?.unregisterListener(previous) }
    }

    private fun enabled() = prefs.getBoolean(Options.KEY_SHAKE_TO_HIDE, Options.DEFAULT_SHAKE_TO_HIDE)

    // All registration, lifecycle and sensor callbacks are on the main looper.
    private fun refresh() {
        stop()
        if (saving || resumed.isEmpty() || !enabled()) return
        val account = CloseFriendRuntime.accountTag(host.classLoader) ?: return
        val until = prefs.getLong(Options.tempRevealKey(account), 0L)
        val remaining = Options.remainingMs(until)
        if (remaining == 0L) return
        val manager = sensors ?: runCatching { host.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }.getOrNull() ?: return
        sensors = manager
        val sensor = runCatching { manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }.getOrNull() ?: return
        val observer = object : SensorEventListener {
            private val detector = ShakePeaks()
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                if (listening !== this || event.values.size < 3) return
                if (Options.remainingMs(until) == 0L) { stop(); return }
                if (detector.accept(event.timestamp / 1_000_000L, event.values[0], event.values[1], event.values[2])) {
                    stop()
                    endReveal(account, until)
                }
            }
        }
        if (runCatching { manager.registerListener(observer, sensor, SensorManager.SENSOR_DELAY_GAME, main) }.getOrDefault(false)) {
            listening = observer
            main.postDelayed(refreshTask, remaining)
        }
    }

    private fun endReveal(account: String, until: Long) {
        val key = Options.tempRevealKey(account)
        saving = true
        CoroutineScope(Dispatchers.Main.immediate).launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    store.call("setLong", extras = Bundle().apply {
                        putString("key", key); putString("account", account); putLong("value", 0L)
                    }, stillCurrent = {
                        enabled() && Options.remainingMs(until) > 0L && prefs.getLong(key, 0L) == until &&
                            CloseFriendRuntime.accountTag(host.classLoader) == account
                    }).getBoolean("ok")
                }.getOrDefault(false)
            }
            saving = false
            refresh()
            if (saved) onEnded(account, until)
            if (resumed.isNotEmpty() && CloseFriendRuntime.accountTag(host.classLoader) == account &&
                prefs.getLong(key, 0L) == (if (saved) 0L else until)) {
                Toast.makeText(host, if (saved) "临时显示已结束，重新进入列表后刷新" else "未能结束临时显示，请在设置中确认", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onActivityResumed(activity: Activity) { resumed[activity] = true; refresh() }
    override fun onActivityPaused(activity: Activity) { resumed.remove(activity); if (resumed.isEmpty()) stop() }
    override fun onActivityDestroyed(activity: Activity) = onActivityPaused(activity)
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = onActivityPaused(activity)
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
}

/** Three distinct acceleration peaks, separated by a return towards gravity. */
internal class ShakePeaks {
    private var first = 0L
    private var last = 0L
    private var peaks = 0
    private var high = false

    fun accept(ms: Long, x: Float, y: Float, z: Float): Boolean {
        val squared = x * x + y * y + z * z
        if (!squared.isFinite()) return false
        if (squared < 14f * 14f) high = false
        if (high || squared < 22f * 22f) return false
        high = true
        if (peaks == 0 || ms < last || ms - first > 900L) { first = ms; peaks = 0 }
        if (peaks != 0 && ms - last < 80L) return false
        last = ms
        peaks++
        return peaks == 3
    }
}
