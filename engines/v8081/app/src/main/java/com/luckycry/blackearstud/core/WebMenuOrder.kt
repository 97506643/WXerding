package com.luckycry.blackearstud.core

/** Display-only stable promotion; native lists, menu IDs and callback positions stay original. */
internal object WebMenuOrder {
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
