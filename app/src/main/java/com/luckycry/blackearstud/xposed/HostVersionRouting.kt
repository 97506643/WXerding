package com.luckycry.blackearstud.xposed

/** Exact reviewed host pairs. Older unreviewed releases do not share these ABIs. */
internal enum class HostEngine(
    val versionName: String,
    val versionCode: Long,
    val engineClass: String,
    val entryAsset: String
) {
    WECHAT_8080("8.0.80", 3220L,
        "com.luckycry.blackearstud.v8080.xposed.BlackEarStudEngine",
        "assets/wechat-entry/v8080/classes.dex"),
    WECHAT_8081("8.0.81", 3240L,
        "com.luckycry.blackearstud.v8081.xposed.BlackEarStudEngine",
        "assets/wechat-entry/v8081/classes.dex")
}

internal object HostVersionRouting {
    const val WECHAT_PACKAGE = "com.tencent.mm"

    fun acceptsProcess(packageName: String?, processName: String?): Boolean =
        packageName == WECHAT_PACKAGE &&
            (processName == WECHAT_PACKAGE || processName == "$WECHAT_PACKAGE:tools")

    fun select(packageName: String?, processName: String?, versionName: String?,
               versionCode: Long, is64Bit: Boolean, supportedAbis: Array<String>): HostEngine? {
        if (!acceptsProcess(packageName, processName) || !is64Bit ||
            supportedAbis.none { it == "arm64-v8a" }) return null
        return HostEngine.entries.singleOrNull {
            it.versionName == versionName && it.versionCode == versionCode
        }
    }
}
