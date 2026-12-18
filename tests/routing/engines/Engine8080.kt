package com.luckycry.blackearstud.v8080.xposed

import android.app.Application
import android.content.SharedPreferences
import com.luckycry.blackearstud.xposed.HostEngineRuntime
import io.github.libxposed.api.XposedInterface
import routing.fakes.EngineEffects

class BlackEarStudEngine(api: XposedInterface, process: String, legacy: SharedPreferences?) : HostEngineRuntime {
    init { EngineEffects.construct("8080", api, process, legacy) }
    override fun bootstrap(host: Application) = EngineEffects.bootstrap("8080", host)
}
