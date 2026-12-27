package com.luckycry.blackearstud.ui

import android.content.Context
import android.content.SharedPreferences
import java.util.WeakHashMap
import java.util.concurrent.CancellationException

/** Native interpretations of five design languages, not official or pixel-identical implementations. */
object ModuleUiStyle {
    enum class Kind(val id: String, val label: String, val summary: String) {
        WEUI("weui", "WeUI", "简洁近方卡片、清晰行分隔"),
        MATERIAL3("material3", "Material 3 Expressive", "主题浅表面、不对称圆角与胶囊"),
        COUI("coui", "COUI", "柔和蓝调、轻盈圆角"),
        MIUIX("miuix", "Miuix", "原有灰白底色与大圆角"),
        SHADCN("shadcn", "shadcn", "黑白边框、紧凑小圆角")
    }

    enum class PageTransition(val id: String, val label: String) {
        AOSP("aosp", "AOSP"),
        FADE("fade", "淡入淡出"),
        NONE("none", "无动画")
    }

    val DEFAULT: Kind = Kind.MATERIAL3

    private const val PREFS_NAME = "blackearstud_module_ui"
    private const val KEY_INTERFACE_STYLE = "interface_style"
    const val KEY_PAGE_TRANSITION = "page_transition_animation"
    private val confirmedStyles = WeakHashMap<SharedPreferences, Kind>()
    private val confirmedPageTransitions = WeakHashMap<SharedPreferences, PageTransition>()
    private val confirmedStylesLock = Any()
    private val saveLock = Any()

    /** UI-only storage: reading an unknown/corrupt value never rewrites business settings. */
    fun read(context: Context): Kind = try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(confirmedStylesLock) {
            if (confirmedStyles.containsKey(prefs)) {
                confirmedStyles[prefs] ?: DEFAULT
            } else {
                readFromPreferences(prefs).also { confirmedStyles[prefs] = it }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        DEFAULT
    }

    /** Call on an IO thread. A false/failed commit must not update the displayed selection. */
    fun save(context: Context, kind: Kind): Boolean = try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(saveLock) {
            // Seed before commit: Android can expose a failed candidate through its in-memory map.
            synchronized(confirmedStylesLock) {
                if (!confirmedStyles.containsKey(prefs)) {
                    confirmedStyles[prefs] = readFromPreferences(prefs)
                }
            }
            val committed = prefs.edit().putString(KEY_INTERFACE_STYLE, kind.id).commit()
            if (committed) {
                synchronized(confirmedStylesLock) { confirmedStyles[prefs] = kind }
            }
            committed
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private fun readFromPreferences(prefs: SharedPreferences): Kind {
        val id = prefs.getString(KEY_INTERFACE_STYLE, DEFAULT.id)
        return Kind.values().firstOrNull { it.id == id } ?: DEFAULT
    }

    fun readPageTransition(context: Context): PageTransition = try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(confirmedStylesLock) {
            confirmedPageTransitions[prefs] ?: readPageTransitionFromPreferences(prefs).also {
                confirmedPageTransitions[prefs] = it
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        PageTransition.AOSP
    }

    /** Call on an IO thread; a failed commit must not become the visible selection. */
    fun savePageTransition(context: Context, transition: PageTransition): Boolean = try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(saveLock) {
            synchronized(confirmedStylesLock) {
                if (!confirmedPageTransitions.containsKey(prefs)) {
                    confirmedPageTransitions[prefs] = readPageTransitionFromPreferences(prefs)
                }
            }
            val committed = prefs.edit().putString(KEY_PAGE_TRANSITION, transition.id).commit()
            if (committed) {
                synchronized(confirmedStylesLock) { confirmedPageTransitions[prefs] = transition }
            }
            committed
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private fun readPageTransitionFromPreferences(prefs: SharedPreferences): PageTransition {
        val id = prefs.getString(KEY_PAGE_TRANSITION, PageTransition.AOSP.id)
        return PageTransition.values().firstOrNull { it.id == id } ?: PageTransition.AOSP
    }

    data class Tokens(
        val background: Int,
        val surface: Int,
        val ink: Int,
        val secondary: Int,
        val search: Int,
        val selected: Int,
        val border: Int,
        val cardRadiusDp: Int,
        val searchRadiusDp: Int,
        val navRadiusDp: Int,
        val cardGapDp: Int,
        val titleSp: Int,
        val rowTitleSp: Int,
        val rowHeightDp: Int,
        val rowVerticalDp: Int,
        val divider: Boolean,
        val switchWidthDp: Int,
        val switchHeightDp: Int,
        val switchThumbDp: Int,
        val switchOutline: Boolean
    )

    private val lightTokens = mapOf(
        Kind.WEUI to Tokens(
            background = 0xffededed.toInt(), surface = 0xffffffff.toInt(),
            ink = 0xff191919.toInt(), secondary = 0xff656565.toInt(),
            search = 0xffe4e4e4.toInt(), selected = 0xffe2f2e5.toInt(), border = 0xffe0e0e0.toInt(),
            cardRadiusDp = 4, searchRadiusDp = 8, navRadiusDp = 0, cardGapDp = 0,
            titleSp = 28, rowTitleSp = 17, rowHeightDp = 58, rowVerticalDp = 12,
            divider = true, switchWidthDp = 50, switchHeightDp = 30, switchThumbDp = 26,
            switchOutline = false
        ),
        Kind.MATERIAL3 to Tokens(
            background = 0xffe9f1e6.toInt(), surface = 0xfff8fbf4.toInt(),
            ink = 0xff181d18.toInt(), secondary = 0xff414941.toInt(),
            search = 0xffebefe7.toInt(), selected = 0xffd3e8d2.toInt(), border = 0xffc1c9be.toInt(),
            cardRadiusDp = 16, searchRadiusDp = 28, navRadiusDp = 32, cardGapDp = 4,
            titleSp = 36, rowTitleSp = 17, rowHeightDp = 72, rowVerticalDp = 12,
            divider = false, switchWidthDp = 52, switchHeightDp = 32, switchThumbDp = 24,
            switchOutline = true
        ),
        Kind.COUI to Tokens(
            background = 0xfff3f6fc.toInt(), surface = 0xffffffff.toInt(),
            ink = 0xff182238.toInt(), secondary = 0xff5d6a80.toInt(),
            search = 0xffe8eef9.toInt(), selected = 0xffdce9fc.toInt(), border = 0xffdfe6f2.toInt(),
            cardRadiusDp = 20, searchRadiusDp = 18, navRadiusDp = 26, cardGapDp = 4,
            titleSp = 30, rowTitleSp = 18, rowHeightDp = 68, rowVerticalDp = 13,
            divider = false, switchWidthDp = 46, switchHeightDp = 26, switchThumbDp = 22,
            switchOutline = false
        ),
        Kind.MIUIX to Tokens(
            background = 0xfff7f7f7.toInt(), surface = 0xffffffff.toInt(),
            ink = 0xff101010.toInt(), secondary = 0xff686868.toInt(),
            search = 0xffefefef.toInt(), selected = 0xffe5e5e5.toInt(), border = 0xffe6e6e9.toInt(),
            cardRadiusDp = 24, searchRadiusDp = 25, navRadiusDp = 32, cardGapDp = 0,
            titleSp = 30, rowTitleSp = 20, rowHeightDp = 64, rowVerticalDp = 10,
            divider = false, switchWidthDp = 50, switchHeightDp = 28, switchThumbDp = 20,
            switchOutline = false
        ),
        Kind.SHADCN to Tokens(
            background = 0xfffafafa.toInt(), surface = 0xffffffff.toInt(),
            ink = 0xff09090b.toInt(), secondary = 0xff71717a.toInt(),
            search = 0xffffffff.toInt(), selected = 0xfff4f4f5.toInt(), border = 0xffd4d4d8.toInt(),
            cardRadiusDp = 8, searchRadiusDp = 8, navRadiusDp = 10, cardGapDp = 0,
            titleSp = 28, rowTitleSp = 16, rowHeightDp = 60, rowVerticalDp = 12,
            divider = true, switchWidthDp = 40, switchHeightDp = 22, switchThumbDp = 18,
            switchOutline = true
        )
    )

    private val darkTokens = mapOf(
        Kind.WEUI to lightTokens.getValue(Kind.WEUI).copy(
            background = 0xff111111.toInt(), surface = 0xff1d1d1d.toInt(),
            ink = 0xffeeeeee.toInt(), secondary = 0xff9c9c9c.toInt(),
            search = 0xff252525.toInt(), selected = 0xff1b3b2a.toInt(), border = 0xff343434.toInt()
        ),
        Kind.MATERIAL3 to lightTokens.getValue(Kind.MATERIAL3).copy(
            background = 0xff101510.toInt(), surface = 0xff353a35.toInt(),
            ink = 0xffdfe4dc.toInt(), secondary = 0xffc1c9be.toInt(),
            search = 0xff1c211c.toInt(), selected = 0xff394b3b.toInt(), border = 0xff414941.toInt()
        ),
        Kind.COUI to lightTokens.getValue(Kind.COUI).copy(
            background = 0xff101722.toInt(), surface = 0xff1c2635.toInt(),
            ink = 0xffedf3ff.toInt(), secondary = 0xffa5b5cc.toInt(),
            search = 0xff253247.toInt(), selected = 0xff263e60.toInt(), border = 0xff34465f.toInt()
        ),
        Kind.MIUIX to lightTokens.getValue(Kind.MIUIX).copy(
            background = 0xff171719.toInt(), surface = 0xff242426.toInt(),
            ink = 0xfff3f3f3.toInt(), secondary = 0xffababae.toInt(),
            search = 0xff2b2b2e.toInt(), selected = 0xff424246.toInt(), border = 0xff3a3a3e.toInt()
        ),
        Kind.SHADCN to lightTokens.getValue(Kind.SHADCN).copy(
            background = 0xff09090b.toInt(), surface = 0xff111113.toInt(),
            ink = 0xfffafafa.toInt(), secondary = 0xffa1a1aa.toInt(),
            search = 0xff18181b.toInt(), selected = 0xff27272a.toInt(), border = 0xff3f3f46.toInt()
        )
    )

    /** Cached immutable palettes also keep switch drawing free of color parsing/allocation. */
    fun tokens(kind: Kind, night: Boolean): Tokens =
        (if (night) darkTokens else lightTokens).getValue(kind)
}
