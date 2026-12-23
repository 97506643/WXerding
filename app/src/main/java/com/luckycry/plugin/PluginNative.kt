package com.luckycry.plugin

import android.content.Context
import me.yun.bsh.rust.BshEngine
import java.io.File
import java.util.zip.ZipFile

/** Loads the BeanShell-Rust native library from the module APK or the installed lib directory. */
object PluginNative {
    @Volatile private var configured = false
    @Volatile private var loaded = false
    @Volatile private var loadError: String? = null

    @Synchronized
    fun prepare(context: Context, modulePath: String?): Boolean {
        if (configured) return loadError == null
        try {
            val apk = modulePath?.takeIf { it.isNotBlank() } ?: error("module APK path unavailable")
            val apkDir = File(apk).parentFile
            val candidates = listOf(
                File(apkDir, "lib/arm64/libbsh_rs.so"),
                File(apkDir, "lib/arm64-v8a/libbsh_rs.so"),
                File(apkDir, "lib/arm/libbsh_rs.so")
            )
            var target = candidates.firstOrNull { it.isFile }
            if (target == null) {
                val dir = File(context.filesDir, "blackearstud-plugin-native").apply { mkdirs() }
                val out = File(dir, "libbsh_rs.so")
                if (!out.isFile || out.length() == 0L) {
                    val tmp = File(dir, "libbsh_rs.so.tmp")
                    ZipFile(apk).use { zip ->
                        val entry = requireNotNull(zip.getEntry("lib/arm64-v8a/libbsh_rs.so")) { "缺少 libbsh_rs.so" }
                        zip.getInputStream(entry).use { input -> tmp.outputStream().use { output -> input.copyTo(output) } }
                    }
                    if (!tmp.renameTo(out)) {
                        tmp.copyTo(out, overwrite = true)
                        tmp.delete()
                    }
                }
                out.setReadable(true, true)
                target = out
            }
            val path = target.absolutePath
            BshEngine.setLibraryLoader {
                synchronized(this) {
                    if (!loaded) {
                        System.load(path)
                        loaded = true
                    }
                }
            }
            loadError = null
            configured = true
            return true
        } catch (error: Throwable) {
            loadError = "${error.javaClass.simpleName}: ${error.message.orEmpty()}"
            configured = true
            return false
        }
    }

    fun error(): String? = loadError
}
