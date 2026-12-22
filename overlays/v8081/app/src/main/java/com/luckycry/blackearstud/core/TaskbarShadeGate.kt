package com.luckycry.blackearstud.core

/** Native taskbar progress is (currentOffset, fullOffset); the shade is allowed only at the endpoint. */
internal object TaskbarShadeGate {
    fun isFullyExpanded(currentOffset: Int, fullOffset: Int): Boolean =
        fullOffset > 0 && currentOffset >= fullOffset

    fun shouldSuppressUntilFullyExpanded(currentOffset: Int, fullOffset: Int): Boolean =
        !isFullyExpanded(currentOffset, fullOffset)
}
