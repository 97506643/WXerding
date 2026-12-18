package routing.fakes

import android.app.Application
import android.content.SharedPreferences
import io.github.libxposed.api.XposedInterface

// Count-only side effects: no settings mutation, Android resources or feature hooks.
data class Construction(
    val version: String,
    val api: XposedInterface,
    val process: String,
    val legacy: SharedPreferences?,
)
data class Bootstrap(val version: String, val host: Application)

object EngineEffects {
    val constructions = mutableListOf<Construction>()
    val bootstraps = mutableListOf<Bootstrap>()
    val events = mutableListOf<String>()
    var constructorError: Throwable? = null
    var bootstrapError: Throwable? = null

    fun reset() {
        constructions.clear()
        bootstraps.clear()
        events.clear()
        constructorError = null
        bootstrapError = null
    }

    fun construct(version: String, api: XposedInterface, process: String, legacy: SharedPreferences?) {
        constructions += Construction(version, api, process, legacy)
        events += "construct:$version"
        constructorError?.let { throw it }
    }

    fun bootstrap(version: String, host: Application) {
        bootstraps += Bootstrap(version, host)
        events += "bootstrap:$version"
        bootstrapError?.let { throw it }
    }
}
