package com.luckycry.blackearstud.xposed

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import io.github.libxposed.api.CapturedHook
import io.github.libxposed.api.Chain
import io.github.libxposed.api.InstallFailure
import io.github.libxposed.api.XposedModuleInterface
import routing.fakes.EngineEffects
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val MM = "com.tencent.mm"
private const val LEGACY_NAME = "blackearstud.settings.v1"
private var assertions = 0
private var cases = 0
private val groups = linkedMapOf<String, Int>()

private fun verify(condition: Boolean, message: String) {
    assertions++
    check(condition) { message }
}

private fun test(group: String, name: String, body: () -> Unit) {
    EngineEffects.reset()
    Build.VERSION.SDK_INT = 37
    Build.SUPPORTED_ABIS = arrayOf("arm64-v8a")
    Process.bit64 = true
    try {
        body()
    } catch (failure: Throwable) {
        throw AssertionError("FAIL $group / $name", failure)
    }
    cases++
    groups[group] = groups.getOrDefault(group, 0) + 1
}

private data class Loaded(override val processName: String?) : XposedModuleInterface.ModuleLoadedParam
private data class Ready(override val packageName: String?) : XposedModuleInterface.PackageReadyParam
private class Seed : SharedPreferences {
    // Any legacy content must survive untouched; the module passes this exact seed on.
    val values = linkedMapOf("enabled" to "true", "host_key" to "preserved-legacy-value")
}

private fun module(process: String? = MM, readyPackage: String? = MM, ready: Boolean = true): BlackEarStudModule =
    BlackEarStudModule().also {
        it.onModuleLoaded(Loaded(process))
        if (ready) it.onPackageReady(Ready(readyPackage))
    }

private fun host(name: String? = "8.0.80", code: Long = 3220L, packageName: String = MM,
                 oldCode: Int = code.toInt()): Application =
    Application(packageName, PackageManager(PackageInfo(name, oldCode, code)))

private fun hook(module: BlackEarStudModule): CapturedHook {
    verify(module.hooks.size == 1, "one Application.attach hook expected, got ${module.hooks.size}")
    return module.hooks.single().also {
        verify(it.method.declaringClass == Application::class.java, "must hook Application itself")
        verify(it.method.name == "attach", "must hook attach")
        verify(it.method.parameterTypes.contentEquals(arrayOf(Context::class.java)), "attach(Context) signature")
        verify(it.id == "blackearstud.bootstrap", "stable framework hook ID")
    }
}

private fun attach(captured: CapturedHook, target: Any?, result: Any? = Any()): Chain {
    val chain = Chain(target) {
        EngineEffects.events += "proceed"
        result
    }
    val actual = captured.callback(chain)
    verify(actual === result, "interceptor must preserve original attach result identity")
    verify(chain.proceeds == 1, "original attach must proceed exactly once")
    return chain
}

private fun noEngine(module: BlackEarStudModule, reason: String) {
    verify(EngineEffects.constructions.isEmpty(), "$reason: neither engine may be constructed")
    verify(EngineEffects.bootstraps.isEmpty(), "$reason: neither engine may bootstrap")
    verify(module.preferenceNames.isEmpty(), "$reason: must not request legacy preferences")
}

private fun expectOne(module: BlackEarStudModule, target: Application, process: String,
                      version: String, seed: SharedPreferences?) {
    verify(EngineEffects.constructions.size == 1, "exactly one engine construction")
    val construction = EngineEffects.constructions.single()
    verify(construction.version == version, "only selected engine must construct")
    verify(construction.api === module, "engine receives exact module XposedInterface")
    verify(construction.process == process, "engine receives actual process")
    verify(construction.legacy === seed, "engine receives exact optional legacy seed")
    verify(EngineEffects.bootstraps.size == 1, "exactly one bootstrap")
    verify(EngineEffects.bootstraps.single().version == version, "only selected engine bootstraps")
    verify(EngineEffects.bootstraps.single().host === target, "bootstrap receives attached Application")
    verify(EngineEffects.events.indexOf("proceed") in 0 until EngineEffects.events.indexOf("construct:$version"),
        "chain.proceed must precede construction")
}

private fun routingMatrix() {
    test("routing", "independent exact allowlist matrix") {
        val packages = listOf<String?>(MM, "com.tencent.mm.fake", "com.tencent", "", null)
        val processes = listOf<String?>(MM, "$MM:tools", "$MM:push", "$MM:tools:extra", "$MM:tool",
            "$MM:Tools", "$MM:appbrand0", "other", "", null)
        val names = listOf<String?>("8.0.80", "8.0.81", "8.0.79", "8.0.82", "8.0.800", "8.0.80 ", "", null)
        val codes = listOf(-1L, 0L, 3219L, 3220L, 3221L, 3239L, 3240L, 3241L, 3242L,
            (1L shl 32) + 3220L, Long.MAX_VALUE)
        val architectures = listOf(true to arrayOf("arm64-v8a"), false to arrayOf("arm64-v8a"),
            true to arrayOf("armeabi-v7a"), true to arrayOf("x86_64"), true to emptyArray<String>(),
            true to arrayOf("armeabi-v7a", "arm64-v8a"), true to arrayOf("ARM64-V8A"))
        for (pkg in packages) for (process in processes) {
            val accepted = pkg == MM && process in listOf(MM, "$MM:tools")
            verify(HostVersionRouting.acceptsProcess(pkg, process) == accepted, "exact package/process allowlist")
            for (name in names) for (code in codes) for ((bit64, abis) in architectures) {
                val expected = if (!accepted || !bit64 || "arm64-v8a" !in abis) null
                    else when (name to code) {
                        "8.0.80" to 3220L -> "8080"
                        "8.0.81" to 3240L -> "8081"
                        else -> null
                    }
                val selected = HostVersionRouting.select(pkg, process, name, code, bit64, abis)
                verify(selected?.engineClass == expected?.let { "com.luckycry.blackearstud.v$it.xposed.BlackEarStudEngine" },
                    "exact routing pkg=$pkg process=$process version=$name/$code bit64=$bit64 abis=${abis.toList()}")
                if (selected != null) {
                    verify(selected.versionName == name && selected.versionCode == code, "engine retains exact pair")
                    verify(selected.entryAsset == "assets/wechat-entry/v$expected/classes.dex", "version-specific entry asset")
                }
            }
        }
        verify(HostEngine.entries.size == 2, "only two reviewed engine routes")
    }
}

private fun acceptedLifecycle() {
    for ((name, code, version) in listOf(Triple("8.0.80", 3220L, "8080"), Triple("8.0.81", 3240L, "8081"))) {
        for (process in listOf(MM, "$MM:tools")) for (sdk in listOf(27, 28, 37)) {
            test("accepted lifecycle", "$name $process SDK $sdk") {
                Build.VERSION.SDK_INT = sdk
                Build.SUPPORTED_ABIS = arrayOf("armeabi-v7a", "arm64-v8a")
                val module = module(process)
                val seed = Seed()
                val before = seed.values.toMap()
                module.preferenceSeed = seed
                val attached = if (sdk < 28) host(name, code + (1L shl 32), oldCode = code.toInt())
                    else host(name, code, oldCode = -1)
                val captured = hook(module)
                noEngine(module, "before attach")
                repeat(4) { module.onPackageReady(Ready(MM)) }
                verify(module.hookAttempts == 1, "duplicate package callback must not register again")
                attach(captured, attached)
                expectOne(module, attached, process, version, if (process == MM) seed else null)
                verify(module.preferenceNames == if (process == MM) listOf(LEGACY_NAME) else emptyList<String>(),
                    "legacy namespace is preserved and main-only")
                verify(seed.values == before, "legacy seed keys and values are preserved")
                verify(attached.packageManager.reads == listOf(MM to 0), "version read once from exact package")
                repeat(4) { attach(captured, host("8.0.81", 3240L)) }
                module.onPackageReady(Ready(MM))
                expectOne(module, attached, process, version, if (process == MM) seed else null)
                verify(module.preferenceNames.size == if (process == MM) 1 else 0, "duplicate attach never rereads seed")
            }
        }
        for (seedMode in listOf("absent", "error")) test("optional legacy", "$name $seedMode") {
            val module = module()
            if (seedMode == "error") module.preferenceFailure = SecurityException("legacy not available")
            val attached = host(name, code)
            attach(hook(module), attached)
            expectOne(module, attached, MM, version, null)
            verify(module.preferenceNames == listOf(LEGACY_NAME), "optional seed requested under original name")
            verify(module.logs.none { it.message == "bootstrap.failed" }, "optional seed failure must not abort engine")
        }
    }
}

private fun rejectedLifecycle() {
    val versions = listOf(
        null to 3220L, "" to 3220L, "8.0.79" to 3219L, "8.0.82" to 3242L,
        "8.0.80" to 3240L, "8.0.81" to 3220L, "8.0.80" to 3219L, "8.0.80" to 3221L,
        "8.0.81" to 3239L, "8.0.81" to 3241L, "8.0.80" to 0L, "8.0.80" to -1L,
        "8.0.81" to Long.MAX_VALUE, "8.0.80" to ((1L shl 32) + 3220L),
        "8.0.81" to ((1L shl 32) + 3240L), "8.0.80 " to 3220L,
    )
    for (process in listOf(MM, "$MM:tools")) for ((name, code) in versions) {
        test("rejected lifecycle", "$name/$code $process") {
            val module = module(process)
            val captured = hook(module)
            attach(captured, host(name, code))
            noEngine(module, "unreviewed version pair")
            verify(module.logs.any { it.message.startsWith("host.unsupported") }, "unsupported route is observable")
            attach(captured, host())
            noEngine(module, "rejected selection remains terminal")
        }
    }
    for ((name, code) in listOf("8.0.80" to 3220L, "8.0.81" to 3240L)) {
        val architectures = listOf(false to arrayOf("arm64-v8a"), false to arrayOf("armeabi-v7a"),
            true to emptyArray<String>(), true to arrayOf("armeabi-v7a"), true to arrayOf("x86_64"),
            true to arrayOf("ARM64-V8A"))
        for (process in listOf(MM, "$MM:tools")) for ((bit64, abis) in architectures) {
            test("rejected architecture", "$name $process bit64=$bit64 abis=${abis.toList()}") {
                Build.SUPPORTED_ABIS = abis
                Process.bit64 = bit64
                val module = module(process)
                attach(hook(module), host(name, code))
                noEngine(module, "unsupported ABI/process bitness")
            }
        }
    }
    for (pkg in listOf<String?>(MM, "other", "com.tencent.mm.fake", "", null)) {
        for (process in listOf<String?>(MM, "$MM:tools", "$MM:push", "$MM:appbrand0", "$MM:tools:extra", "", null)) {
            if (pkg == MM && process in listOf(MM, "$MM:tools")) continue
            test("rejected package/process", "$pkg $process") {
                val module = module(process, pkg)
                verify(module.hooks.isEmpty() && module.hookAttempts == 0, "wrong package/process must not install hook")
                noEngine(module, "wrong package/process callback")
            }
        }
    }
    test("rejected package/process", "package ready before module loaded") {
        val module = BlackEarStudModule()
        module.onPackageReady(Ready(MM))
        verify(module.hooks.isEmpty(), "unknown process cannot hook")
        noEngine(module, "missing module-loaded process")
        module.onModuleLoaded(Loaded(MM))
        module.onPackageReady(Ready(MM))
        attach(hook(module), host())
        verify(EngineEffects.constructions.size == 1, "later correct callback can bootstrap")
    }
    for (target in listOf<Any?>(null, Context(), host(packageName = "other"), host(packageName = "com.tencent.mm.fake"))) {
        test("attach validation", "non-WeChat Application/receiver ${target?.javaClass?.name}") {
            val module = module()
            val captured = hook(module)
            attach(captured, target)
            noEngine(module, "wrong attached receiver")
            if (target is Application) verify(target.packageManager.reads.isEmpty(), "wrong host must not query package manager")
            val valid = host()
            attach(captured, valid)
            expectOne(module, valid, MM, "8080", null)
        }
    }
    test("SDK version code", "pre-28 rejects wrong int despite correct long") {
        Build.VERSION.SDK_INT = 27
        val module = module()
        attach(hook(module), host(oldCode = 3240))
        noEngine(module, "pre-28 must use versionCode")
    }
}

private fun originalAndPartialFailures() {
    for (originalError in listOf<Throwable>(IllegalStateException("native attach"), LinkageError("original linkage"))) {
        test("original attach errors", originalError.javaClass.name) {
            val module = module()
            val captured = hook(module)
            val attached = host()
            val chain = Chain(attached) { throw originalError }
            val thrown = runCatching { captured.callback(chain) }.exceptionOrNull()
            verify(thrown === originalError, "original attach Throwable must propagate unchanged")
            verify(chain.proceeds == 1, "failed original proceeds once")
            verify(attached.packageManager.reads.isEmpty(), "failed attach must not begin selection")
            noEngine(module, "failed original attach")
            attach(captured, attached)
            expectOne(module, attached, MM, "8080", null)
        }
    }
    for ((name, code, version) in listOf(Triple("8.0.80", 3220L, "8080"), Triple("8.0.81", 3240L, "8081"))) {
        for (failurePoint in listOf("constructor", "bootstrap")) {
            test("partial engine failure", "$name $failurePoint") {
                val failure = LinkageError("unknown partial $failurePoint")
                if (failurePoint == "constructor") EngineEffects.constructorError = failure
                else EngineEffects.bootstrapError = failure
                val module = module()
                val captured = hook(module)
                val attached = host(name, code)
                attach(captured, attached)
                verify(EngineEffects.constructions.map { it.version } == listOf(version), "failed selected engine constructs once")
                verify(EngineEffects.bootstraps.size == if (failurePoint == "bootstrap") 1 else 0,
                    "bootstrap starts only after successful constructor")
                verify(module.logs.count { it.message == "bootstrap.failed" } == 1, "partial failure is logged once")
                EngineEffects.constructorError = null
                EngineEffects.bootstrapError = null
                repeat(3) {
                    module.onPackageReady(Ready(MM))
                    attach(captured, host("8.0.80", 3220L))
                    attach(captured, host("8.0.81", 3240L))
                }
                verify(EngineEffects.constructions.map { it.version } == listOf(version), "no fallback or recreate after partial failure")
                verify(module.preferenceNames == listOf(LEGACY_NAME), "partial failure must not reacquire legacy prefs")
                verify(attached.packageManager.reads.size == 1, "partial failure must not retry metadata")
            }
        }
    }
    test("package metadata failure", "unknown metadata failure terminal") {
        val module = module()
        val captured = hook(module)
        val attached = host()
        attached.packageManager.failure = IllegalStateException("metadata lookup failed")
        attach(captured, attached)
        noEngine(module, "unknown metadata failure")
        attached.packageManager.failure = null
        attach(captured, attached)
        noEngine(module, "metadata failure cannot recreate startup")
        verify(attached.packageManager.reads.size == 1, "failed metadata read occurs once")
        verify(module.logs.count { it.message == "bootstrap.failed" } == 1, "metadata failure logged")
    }
}

private fun registrationFailures() {
    for (failure in InstallFailure.entries) for (runBeforeRetry in listOf(false, true)) {
        test("hook registration retry", "$failure attachBeforeRetry=$runBeforeRetry") {
            val module = module(ready = false)
            module.installFailure = failure
            module.onPackageReady(Ready(MM))
            verify(module.hookAttempts == 1, "first registration attempted")
            verify(module.logs.count { it.message == "bootstrap.hook_failed" } == 1, "framework failure logged")
            noEngine(module, "framework registration cannot construct engine")
            val attached = host("8.0.81", 3240L)
            if (runBeforeRetry) module.hooks.toList().forEach { attach(it, attached) }
            module.onPackageReady(Ready(MM))
            verify(module.hookAttempts == 2, "failed hook installation may register later")
            verify(module.hooks.size == if (failure == InstallFailure.AFTER_CAPTURE) 2 else 1,
                "fake captures both callbacks after partial framework registration")
            repeat(3) { module.hooks.toList().forEach { attach(it, attached) } }
            expectOne(module, attached, MM, "8081", null)
            verify(module.preferenceNames == listOf(LEGACY_NAME), "even duplicate captured hooks only request seed once")
            module.onPackageReady(Ready(MM))
            verify(module.hookAttempts == 2, "successful later registration is retained")
        }
    }
}

private fun processIsolationAndRaces() {
    for ((name, code, version) in listOf(Triple("8.0.80", 3220L, "8080"), Triple("8.0.81", 3240L, "8081"))) {
        test("process isolation", "$name independent module instances") {
            val main = module(MM)
            val tools = module("$MM:tools")
            val mainHost = host(name, code)
            val toolsHost = host(name, code)
            val seed = Seed()
            main.preferenceSeed = seed
            tools.preferenceFailure = AssertionError("tools must never request seed")
            val mainHook = hook(main)
            val toolsHook = hook(tools)
            repeat(3) { attach(mainHook, mainHost); attach(toolsHook, toolsHost) }
            verify(EngineEffects.constructions.map { it.version } == listOf(version, version), "one selected engine per process instance")
            verify(EngineEffects.constructions.map { it.api } == listOf(main, tools), "engine receives its process module API")
            verify(EngineEffects.constructions.map { it.process } == listOf(MM, "$MM:tools"), "process names isolated")
            verify(EngineEffects.constructions.map { it.legacy } == listOf(seed, null), "legacy main-only across processes")
            verify(EngineEffects.bootstraps.map { it.host } == listOf(mainHost, toolsHost), "Application contexts isolated")
            verify(main.preferenceNames == listOf(LEGACY_NAME) && tools.preferenceNames.isEmpty(), "independent preference access")
        }
    }
    test("concurrent callbacks", "atomic registration and selection") {
        val module = module(ready = false)
        val executor = Executors.newFixedThreadPool(8)
        try {
            val start = CountDownLatch(1)
            val callbacks = (1..16).map {
                executor.submit(Callable { start.await(); module.onPackageReady(Ready(MM)) })
            }
            start.countDown()
            callbacks.forEach { it.get(10, TimeUnit.SECONDS) }
            verify(module.hookAttempts == 1, "concurrent package callbacks register once")
            val captured = hook(module)
            val attached = host()
            val attachStart = CountDownLatch(1)
            val originalCalls = AtomicInteger()
            val chains = (1..16).map { Chain(attached) { originalCalls.incrementAndGet(); null } }
            val attaches = chains.map { chain -> executor.submit(Callable { attachStart.await(); captured.callback(chain) }) }
            attachStart.countDown()
            attaches.forEach { it.get(10, TimeUnit.SECONDS) }
            verify(originalCalls.get() == 16 && chains.all { it.proceeds == 1 }, "all concurrent attaches proceed once")
            verify(EngineEffects.constructions.size == 1 && EngineEffects.bootstraps.size == 1, "concurrent attaches create/bootstrap once")
            verify(module.preferenceNames == listOf(LEGACY_NAME), "concurrent attaches request seed once")
        } finally {
            executor.shutdownNow()
        }
    }
}

fun main() {
    routingMatrix()
    acceptedLifecycle()
    rejectedLifecycle()
    originalAndPartialFailures()
    registrationFailures()
    processIsolationAndRaces()
    groups.forEach { (group, count) -> println("PASS $group: $count cases") }
    println("PASS unified routing/bootstrap: $cases cases, $assertions assertions")
}
