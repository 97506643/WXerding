package com.luckycry.blackearstud.core

/** Display-only promotion for the pinned WebView lower row; menu lists remain native-order. */
internal object WebMenuLowerOrder {
    const val MAX_ITEMS = 128

    fun nativePosition(display: Int, total: Int, promoted: Int): Int {
        if (total !in 1..MAX_ITEMS || display !in 0 until total || promoted !in 0 until total) return display
        return when {
            display == 0 -> promoted
            display <= promoted -> display - 1
            else -> display
        }
    }
}
