package com.luckycry.plugin.engine

import me.yun.bsh.rust.BshEngine
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Thin Kotlin facade over Hchat's MIT-licensed BeanShell-Rust interpreter. */
class PluginScriptEngine(
    private val sourceRoot: () -> File? = { null },
    private val onCallbackError: (String, Throwable) -> Unit = { _, _ -> }
) {
    private val engine = BshEngine()

    init {
        engine.setCallbackErrorHandler { message, error -> onCallbackError(message ?: "callback", error) }
        engine.setVariable("__blackear_engine", this)
        eval(DEFAULT_IMPORTS)
        eval("Object source(String path) { return __blackear_engine.source(path); }")
    }

    fun setVariable(name: String, value: Any?) = engine.setVariable(name, value)
    fun eval(source: String): Any? = engine.evalValue(prepare(source))
    fun invoke(name: String, vararg args: Any?): Any? = engine.invokeMethod(name, *args)

    fun evalFile(path: String): Any? {
        val file = File(path)
        val source = decodeScript(file.readBytes())
        return engine.evalSource(prepare(source), file.absolutePath)
    }

    fun addClassLoader(loader: ClassLoader) = engine.addClassLoader(loader)

    fun methods(): Set<String> {
        val declarations = engine.scriptMethods().orEmpty()
        if (declarations.isEmpty()) return emptySet()
        val result = LinkedHashSet<String>()
        for (line in declarations.split('\n')) {
            val name = line.substringBeforeLast('|').trim()
            if (name.matches(Regex("[A-Za-z_$][A-Za-z0-9_$]*"))) result += name
        }
        return result
    }

    fun source(path: String): Any? {
        val file = File(path).let { if (it.isAbsolute) it else File(sourceRoot() ?: File("."), path) }
        val source = decodeScript(file.readBytes())
        return engine.evalSource(prepare(source), file.absolutePath)
    }

    fun close() {
        engine.close()
    }

    companion object {
        private const val DEFAULT_IMPORTS =
            "import org.json.*;" +
            "import android.widget.*;import android.view.*;import android.text.*;" +
            "import android.os.*;import android.graphics.*;import android.content.*;import android.app.*;" +
            "import java.util.stream.*;import java.util.regex.*;import java.util.function.*;import java.util.*;" +
            "import java.net.*;import java.math.*;import java.io.*;import java.lang.*;import java.lang.reflect.*;"

        private fun prepare(source: String): String =
            ScriptSyntaxValidator.terminated(ScriptSyntaxValidator.preprocess(source))

        /** Scripts copied from Windows editors may be UTF-8, GBK/GB18030 or BOM-prefixed. */
        private fun decodeScript(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            val text = try {
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: Throwable) {
                runCatching { String(bytes, Charset.forName("GB18030")) }
                    .getOrElse { String(bytes, StandardCharsets.ISO_8859_1) }
            }
            return text.removePrefix("\uFEFF")
        }
    }
}
