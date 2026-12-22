#!/usr/bin/env python3
"""JVM behavioral checks for the real ThemeClub row runtime source.

The script compiles the production v8080 WechatThemeClubRowRuntime.kt and
WechatThemeSnapshot.kt, then invokes the runtime's private applyRow/restoreRow
methods through reflection. Android, Xposed, and ChatMessageAccess are small
self-written JVM substitutes: this is not a real-device test, a WeChat hook
test, or Android drawable/rendering verification.
"""
from pathlib import Path
import argparse
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_CACHE = Path('/root/workspace/blackearstud-build-env/gradle-user-home/caches/modules-2/files-2.1')

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--cache', type=Path, default=DEFAULT_CACHE,
                    help='Gradle modules-2/files-2.1 cache used by the sibling ThemeClub verifier')
args = parser.parse_args()

STUBS = {
    'android/graphics/Bitmap.java': r'''package android.graphics;
public class Bitmap {
    public final String label;
    private final byte[] chunk;
    public Bitmap(String label) { this(label, null); }
    public Bitmap(String label, byte[] chunk) { this.label = label; this.chunk = chunk; }
    public byte[] getNinePatchChunk() { return chunk == null ? null : chunk.clone(); }
}''',
    'android/graphics/ColorFilter.java': r'''package android.graphics;
public class ColorFilter {
    public final String label;
    public ColorFilter(String label) { this.label = label; }
}''',
    'android/graphics/Rect.java': r'''package android.graphics;
public class Rect {
    public int left, top, right, bottom;
    public Rect() {}
    public Rect(int left, int top, int right, int bottom) {
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
    }
}''',
    'android/graphics/NinePatch.java': r'''package android.graphics;
public class NinePatch {
    public static boolean isNinePatchChunk(byte[] chunk) {
        return chunk != null && chunk.length > 0 && chunk[0] != 0;
    }
}''',
    'android/content/res/ColorStateList.java': r'''package android.content.res;
public class ColorStateList {
    private final int color;
    private ColorStateList(int color) { this.color = color; }
    public static ColorStateList valueOf(int color) { return new ColorStateList(color); }
    public int getDefaultColor() { return color; }
}''',
    'android/content/res/Configuration.java': r'''package android.content.res;
public class Configuration { public int uiMode; }''',
    'android/content/res/Resources.java': r'''package android.content.res;
import java.util.HashMap;
import java.util.Map;
public class Resources {
    public final Configuration configuration = new Configuration();
    private final Map<String, Integer> ids = new HashMap<>();
    public void setIdentifier(String name, int id) { ids.put(name, id); }
    public int getIdentifier(String name, String type, String packageName) {
        return "id".equals(type) && "com.tencent.mm".equals(packageName) ? ids.getOrDefault(name, 0) : 0;
    }
}''',
    'android/graphics/drawable/Drawable.java': r'''package android.graphics.drawable;
import android.content.res.Resources;
import android.graphics.Rect;
public class Drawable {
    private final int left, top, right, bottom;
    private final ConstantState state;
    public Drawable() { this(0, 0, 0, 0); }
    public Drawable(int left, int top, int right, int bottom) {
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        this.state = new ConstantState(left, top, right, bottom);
    }
    public ConstantState getConstantState() { return state; }
    public boolean getPadding(Rect out) {
        out.left = left; out.top = top; out.right = right; out.bottom = bottom;
        return true;
    }
    public static class ConstantState {
        private final int left, top, right, bottom;
        public ConstantState(int left, int top, int right, int bottom) {
            this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        }
        public Drawable newDrawable(Resources resources) { return new Drawable(left, top, right, bottom); }
    }
}''',
    'android/graphics/drawable/BitmapDrawable.java': r'''package android.graphics.drawable;
import android.content.res.Resources;
import android.graphics.Bitmap;
public class BitmapDrawable extends Drawable {
    public final Bitmap bitmap;
    public BitmapDrawable(Resources resources, Bitmap bitmap) { this.bitmap = bitmap; }
}''',
    'android/graphics/drawable/NinePatchDrawable.java': r'''package android.graphics.drawable;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Rect;
public class NinePatchDrawable extends Drawable {
    public final Bitmap bitmap;
    public final String sourceName;
    public NinePatchDrawable(Resources resources, Bitmap bitmap, byte[] chunk, Rect padding, String sourceName) {
        super(padding.left, padding.top, padding.right, padding.bottom);
        this.bitmap = bitmap; this.sourceName = sourceName;
    }
}''',
    'android/view/ViewParent.java': r'''package android.view;
public interface ViewParent {}''',
    'android/view/View.java': r'''package android.view;
import android.content.res.Resources;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
public class View {
    private final Resources resources;
    private Drawable background;
    private int id, left, top, right, bottom;
    private ViewParent parent;
    private Object tag;
    private boolean attached = true;
    private ViewGroup.LayoutParams layoutParams;
    public View(Resources resources) { this.resources = resources; }
    public Resources getResources() { return resources; }
    public Drawable getBackground() { return background; }
    public void setBackground(Drawable value) {
        background = value;
        if (value != null) {
            Rect p = new Rect();
            if (value.getPadding(p)) setPadding(p.left, p.top, p.right, p.bottom);
        }
    }
    public int getPaddingLeft() { return left; }
    public int getPaddingTop() { return top; }
    public int getPaddingRight() { return right; }
    public int getPaddingBottom() { return bottom; }
    public void setPadding(int left, int top, int right, int bottom) {
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
    }
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public ViewParent getParent() { return parent; }
    void setParent(ViewParent parent) { this.parent = parent; }
    public Object getTag() { return tag; }
    public void setTag(Object tag) { this.tag = tag; }
    public boolean isAttachedToWindow() { return attached; }
    public void setAttachedToWindow(boolean attached) { this.attached = attached; }
    public ViewGroup.LayoutParams getLayoutParams() { return layoutParams; }
    public void setLayoutParams(ViewGroup.LayoutParams params) { layoutParams = params; }
    @SuppressWarnings("unchecked") public <T extends View> T findViewById(int wanted) {
        return id == wanted ? (T) this : null;
    }
}''',
    'android/view/ViewGroup.java': r'''package android.view;
import android.content.res.Resources;
import java.util.ArrayList;
import java.util.List;
public class ViewGroup extends View implements ViewParent {
    private final List<View> children = new ArrayList<>();
    public ViewGroup(Resources resources) { super(resources); }
    public void addView(View child) { children.add(child); child.setParent(this); }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int index) { return children.get(index); }
    @Override @SuppressWarnings("unchecked") public <T extends View> T findViewById(int wanted) {
        T own = super.findViewById(wanted);
        if (own != null) return own;
        for (View child : children) {
            T match = child.findViewById(wanted);
            if (match != null) return match;
        }
        return null;
    }
    public static class LayoutParams {
        public int width, height;
        public LayoutParams(int width, int height) { this.width = width; this.height = height; }
    }
}''',
    'android/widget/ImageView.java': r'''package android.widget;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.view.View;
public class ImageView extends View {
    private Drawable drawable;
    private ColorStateList imageTintList;
    private ColorFilter colorFilter;
    public ImageView(Resources resources) { super(resources); }
    public Drawable getDrawable() { return drawable; }
    public void setImageDrawable(Drawable drawable) { this.drawable = drawable; }
    public ColorStateList getImageTintList() { return imageTintList; }
    public void setImageTintList(ColorStateList tint) { imageTintList = tint; }
    public ColorFilter getColorFilter() { return colorFilter; }
    public void clearColorFilter() { colorFilter = null; }
    public void setColorFilter(ColorFilter filter) { colorFilter = filter; }
}''',
    'android/widget/TextView.java': r'''package android.widget;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.view.View;
public class TextView extends View {
    private ColorStateList textColors = ColorStateList.valueOf(0xff000000);
    public TextView(Resources resources) { super(resources); }
    public ColorStateList getTextColors() { return textColors; }
    public void setTextColor(ColorStateList colors) { textColors = colors; }
}''',
    'android/os/Looper.java': r'''package android.os;
public class Looper {
    private static final Looper MAIN = new Looper();
    public static Looper getMainLooper() { return MAIN; }
    public static Looper myLooper() { return MAIN; }
}''',
    'android/os/Handler.java': r'''package android.os;
public class Handler {
    public Handler(Looper looper) {}
    public boolean post(Runnable runnable) { runnable.run(); return true; }
}''',
    'io/github/libxposed/api/XposedInterface.java': r'''package io.github.libxposed.api;
import java.lang.reflect.Executable;
import java.util.List;
public interface XposedInterface {
    HookBuilder hook(Executable method);
    interface HookBuilder { HookBuilder setId(String id); HookHandle intercept(Hooker hooker); }
    interface HookHandle { void unhook(); }
    interface Hooker { Object intercept(Chain chain) throws Throwable; }
    interface Chain { List<Object> getArgs(); Object proceed() throws Throwable; }
}''',
    'com/luckycry/blackearstud/xposed/ChatMessageAccess.kt': r'''package com.luckycry.blackearstud.xposed
internal class ChatMessageAccess(loader: ClassLoader) {
    data class Snapshot(val direction: Int, val type: Int)
    fun snapshot(message: Any): Snapshot? = null
}''',
}

HARNESS = r'''package com.luckycry.blackearstud.xposed

import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.ColorFilter
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.NinePatchDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable

private var checks = 0
private fun ck(condition: Boolean, message: String) {
    if (!condition) error("Assertion ${checks + 1} failed: $message")
    checks++
}

private class NoopXposed : XposedInterface {
    override fun hook(method: Executable): XposedInterface.HookBuilder = object : XposedInterface.HookBuilder {
        override fun setId(id: String) = this
        override fun intercept(hooker: XposedInterface.Hooker): XposedInterface.HookHandle =
            object : XposedInterface.HookHandle { override fun unhook() = Unit }
    }
}

private data class Scene(
    val resources: Resources, val root: ViewGroup, val scope: ViewGroup,
    val bkg: View, val red: ImageView, val transfer: ImageView,
    val titleA: TextView, val titleB: TextView, val detailA: TextView, val detailB: TextView,
    val brp: View, val brl: View, val extra: TextView, val outside: ViewGroup
)

private fun scene(): Scene {
    val resources = Resources()
    val names = listOf("bkg", "a3o", "a45", "a3y", "a3m", "a46", "a44", "brp", "brl", "extra")
    names.forEachIndexed { index, name -> resources.setIdentifier(name, index + 1) }
    val scope = ViewGroup(resources)
    val root = ViewGroup(resources)
    val bkg = View(resources).apply { id = 1; background = Drawable(3, 4, 5, 6) }
    val red = ImageView(resources).apply {
        id = 2; setImageDrawable(Drawable()); imageTintList = ColorStateList.valueOf(0xff111111.toInt())
        setColorFilter(ColorFilter("red-before"))
    }
    val transfer = ImageView(resources).apply {
        id = 3; setImageDrawable(Drawable()); imageTintList = ColorStateList.valueOf(0xff222222.toInt())
        setColorFilter(ColorFilter("transfer-before"))
    }
    val titleA = TextView(resources).apply { id = 4; setPadding(2, 3, 4, 5) }
    val titleB = TextView(resources).apply { id = 5; setPadding(1, 2, 3, 4) }
    val detailA = TextView(resources).apply { id = 6; setPadding(6, 5, 4, 3) }
    val detailB = TextView(resources).apply { id = 7; setPadding(7, 6, 5, 4) }
    val brp = View(resources).apply { id = 8; background = Drawable(8, 7, 6, 5); layoutParams = ViewGroup.LayoutParams(81, 34) }
    val brl = View(resources).apply { id = 9; background = Drawable(4, 3, 2, 1); layoutParams = ViewGroup.LayoutParams(82, 40) }
    val extra = TextView(resources).apply { id = 10; setPadding(9, 8, 7, 6) }
    listOf(bkg, red, transfer, titleA, titleB, detailA, detailB, brp, brl, extra).forEach(root::addView)
    val outside = ViewGroup(resources).apply {
        addView(View(resources).apply { id = 1; background = Drawable(9, 9, 9, 9) })
        addView(ImageView(resources).apply { id = 2; setImageDrawable(Drawable()) })
    }
    scope.addView(root)
    scope.addView(outside)
    return Scene(resources, root, scope, bkg, red, transfer, titleA, titleB, detailA, detailB,
        brp, brl, extra, outside)
}

private class Calls {
    private val runtime = WechatThemeClubRowRuntime(NoopXposed(), { null }, { _, _ -> },
        "unused.wrapper", "unused.payload", "unused.converter", "unused.first", "unused.second")
    private val rowClass = runtime.javaClass.declaredClasses.single { it.simpleName == "Row" }
    private val rowConstructor = rowClass.getDeclaredConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        .apply { isAccessible = true }
    private val applyMethod = runtime.javaClass.getDeclaredMethod("applyRow", ViewGroup::class.java,
        rowClass, WechatThemeSnapshot::class.java).apply { isAccessible = true }
    private val restoreMethod = runtime.javaClass.getDeclaredMethod("restoreRow", ViewGroup::class.java)
        .apply { isAccessible = true }

    fun apply(root: ViewGroup, direction: Int, type: Int, snapshot: WechatThemeSnapshot) {
        applyMethod.invoke(runtime, root, rowConstructor.newInstance(direction, type), snapshot)
    }
    fun restore(root: ViewGroup) { restoreMethod.invoke(runtime, root) }
}

private fun color(view: TextView): Int = view.textColors.defaultColor
private fun bitmapOf(drawable: Drawable?): Bitmap? = when (drawable) {
    is BitmapDrawable -> drawable.bitmap
    is NinePatchDrawable -> drawable.bitmap
    else -> null
}
private fun snapshot(
    assets: Map<String, Bitmap> = emptyMap(),
    left: Bitmap = Bitmap("left-bubble", byteArrayOf(1)),
    right: Bitmap = Bitmap("right-bubble", byteArrayOf(1)),
    leftDark: Bitmap? = null,
    rightDark: Bitmap? = null,
    colors: Map<String, Int> = mapOf(
        "RED_TITLE_COLOR" to 0xffaa0001.toInt(), "RED_DETAIL_COLOR" to 0xffbb0002.toInt(),
        "RED_TITLE_COLOR_DARK" to 0xffcc0003.toInt(), "RED_DETAIL_COLOR_DARK" to 0xffdd0004.toInt()
    )
) = WechatThemeSnapshot(1L, "jvm-row", emptyMap(), left, right, null, null,
    leftBubbleDark = leftDark, rightBubbleDark = rightDark, clubColors = colors, chatAssets = assets)

private fun assets(
    left: Bitmap = Bitmap("hongbao-left-light", byteArrayOf(1)),
    right: Bitmap = Bitmap("hongbao-right-light", byteArrayOf(1)),
    leftDark: Bitmap? = Bitmap("hongbao-left-dark", byteArrayOf(1)),
    rightDark: Bitmap? = Bitmap("hongbao-right-dark", byteArrayOf(1)),
    red: Bitmap = Bitmap("red-icon-light"), transfer: Bitmap = Bitmap("transfer-icon-light"),
    redDark: Bitmap? = Bitmap("red-icon-dark"), transferDark: Bitmap? = Bitmap("transfer-icon-dark")
): Map<String, Bitmap> = buildMap {
    put("chat_hongbao_left.9.png", left)
    put("chat_hongbao_right.9.png", right)
    if (leftDark != null) put("chat_hongbao_left_dark.9.png", leftDark)
    if (rightDark != null) put("chat_hongbao_right_dark.9.png", rightDark)
    put("chat_red_small.png", red)
    put("chat_trans_small.png", transfer)
    if (redDark != null) put("chat_red_small_dark.png", redDark)
    if (transferDark != null) put("chat_trans_small_dark.png", transferDark)
}

private fun paymentTargetsOnlyAndRestore(calls: Calls) {
    val s = scene()
    val theme = snapshot(assets = assets())
    val oldBkg = s.bkg.background
    val oldBkgPadding = listOf(s.bkg.paddingLeft, s.bkg.paddingTop, s.bkg.paddingRight, s.bkg.paddingBottom)
    val oldRed = s.red.drawable
    val oldRedBackground = s.red.background
    val oldRedTint = s.red.imageTintList
    val oldRedFilter = s.red.colorFilter
    val oldTransfer = s.transfer.drawable
    val oldTransferBackground = s.transfer.background
    val oldTransferTint = s.transfer.imageTintList
    val oldTransferFilter = s.transfer.colorFilter
    val oldColors = listOf(s.titleA.textColors, s.titleB.textColors, s.detailA.textColors, s.detailB.textColors)
    val textPaddings = listOf(s.titleA, s.titleB, s.detailA, s.detailB).map {
        listOf(it.paddingLeft, it.paddingTop, it.paddingRight, it.paddingBottom)
    }
    val beforeBrp = s.brp.background
    val beforeBrl = s.brl.background
    val beforeExtra = s.extra.textColors
    val extraPadding = listOf(s.extra.paddingLeft, s.extra.paddingTop, s.extra.paddingRight, s.extra.paddingBottom)
    val outsideBkg = (s.outside.getChildAt(0) as View).background
    val outsideIcon = (s.outside.getChildAt(1) as ImageView).drawable

    calls.apply(s.root, 0, 419430449, theme)
    ck(bitmapOf(s.bkg.background) === theme.chatAssets["chat_hongbao_left.9.png"], "transfer uses left light nine-patch asset")
    ck(s.bkg.background is NinePatchDrawable, "nine-patch chunk reaches NinePatchDrawable construction")
    ck(bitmapOf(s.red.drawable) === theme.chatAssets["chat_red_small.png"], "a3o uses the light red icon asset")
    ck(s.transfer.drawable.let { bitmapOf(it) } === theme.chatAssets["chat_trans_small.png"], "a45 uses the light transfer icon asset")
    ck(color(s.titleA) == theme.clubColors["RED_TITLE_COLOR"] && color(s.titleB) == theme.clubColors["RED_TITLE_COLOR"],
        "a3y and a3m receive RED_TITLE_COLOR")
    ck(color(s.detailA) == theme.clubColors["RED_DETAIL_COLOR"] && color(s.detailB) == theme.clubColors["RED_DETAIL_COLOR"],
        "a46 and a44 receive RED_DETAIL_COLOR")
    ck(s.brp.background === beforeBrp && s.brl.background === beforeBrl && s.extra.textColors === beforeExtra,
        "payment row leaves voice IDs and unrelated descendants untouched")
    ck(s.red.background === oldRedBackground && s.transfer.background === oldTransferBackground &&
        listOf(s.titleA, s.titleB, s.detailA, s.detailB).map { listOf(it.paddingLeft, it.paddingTop, it.paddingRight, it.paddingBottom) } == textPaddings &&
        listOf(s.extra.paddingLeft, s.extra.paddingTop, s.extra.paddingRight, s.extra.paddingBottom) == extraPadding,
        "payment row changes no icon/text/other padding or icon backgrounds")
    ck((s.outside.getChildAt(0) as View).background === outsideBkg &&
        (s.outside.getChildAt(1) as ImageView).drawable === outsideIcon, "payment row does not cross root boundary")
    ck(s.red.imageTintList == null && s.red.colorFilter == null && s.transfer.imageTintList == null && s.transfer.colorFilter == null,
        "payment icon replacement clears prior tint and filter")

    calls.restore(s.root)
    ck(s.bkg.background === oldBkg && listOf(s.bkg.paddingLeft, s.bkg.paddingTop, s.bkg.paddingRight, s.bkg.paddingBottom) == oldBkgPadding,
        "restoreRow restores original bkg object and padding")
    ck(s.red.drawable === oldRed && s.red.imageTintList === oldRedTint && s.red.colorFilter === oldRedFilter,
        "restoreRow restores red icon drawable, tint, and filter")
    ck(s.transfer.drawable === oldTransfer && s.transfer.imageTintList === oldTransferTint && s.transfer.colorFilter === oldTransferFilter,
        "restoreRow restores transfer icon drawable, tint, and filter")
    ck(listOf(s.titleA.textColors, s.titleB.textColors, s.detailA.textColors, s.detailB.textColors)
        .zip(oldColors).all { (after, before) -> after === before }, "restoreRow restores all four textColors objects")
    calls.restore(s.root)
    ck(s.bkg.background === oldBkg && s.red.drawable === oldRed, "restoreRow is idempotent after cleanup")
}

private fun darkAndFallback(calls: Calls) {
    val rightDark = Bitmap("packet-right-dark", byteArrayOf(1))
    val rightLight = Bitmap("packet-right-light", byteArrayOf(1))
    val redDark = Bitmap("red-dark")
    val transDark = Bitmap("transfer-dark")
    val darkTheme = snapshot(assets = assets(right = rightLight, rightDark = rightDark,
        redDark = redDark, transferDark = transDark))
    val night = scene().apply { resources.configuration.uiMode = 0x20 }
    calls.apply(night.root, 1, 436207665, darkTheme)
    ck(bitmapOf(night.bkg.background) === rightDark, "red packet uses direction-specific dark right asset")
    ck(bitmapOf(night.red.drawable) === redDark && bitmapOf(night.transfer.drawable) === transDark,
        "dark icons are preferred when available")
    ck(color(night.titleA) == darkTheme.clubColors["RED_TITLE_COLOR_DARK"] &&
        color(night.detailB) == darkTheme.clubColors["RED_DETAIL_COLOR_DARK"], "dark title/detail colors are selected")
    calls.restore(night.root)

    val fallbackTheme = snapshot(assets = assets(leftDark = null, rightDark = null, redDark = null, transferDark = null),
        colors = mapOf("RED_TITLE_COLOR" to 0xff123456.toInt(), "RED_DETAIL_COLOR" to 0xff654321.toInt()))
    val fallback = scene().apply { resources.configuration.uiMode = 0x20 }
    calls.apply(fallback.root, 0, 419430449, fallbackTheme)
    ck(bitmapOf(fallback.bkg.background) === fallbackTheme.chatAssets["chat_hongbao_left.9.png"],
        "night falls back to light left payment asset")
    ck(bitmapOf(fallback.red.drawable) === fallbackTheme.chatAssets["chat_red_small.png"] &&
        bitmapOf(fallback.transfer.drawable) === fallbackTheme.chatAssets["chat_trans_small.png"],
        "night falls back to light icons")
    ck(color(fallback.titleA) == fallbackTheme.clubColors["RED_TITLE_COLOR"] &&
        color(fallback.detailA) == fallbackTheme.clubColors["RED_DETAIL_COLOR"], "night colors fall back to light RED colors")
    calls.restore(fallback.root)

    val darkOnlyLeft = Bitmap("dark-only-left", byteArrayOf(1))
    val reverseFallbackTheme = snapshot(assets = mapOf("chat_hongbao_left_dark.9.png" to darkOnlyLeft), colors = emptyMap())
    val day = scene()
    calls.apply(day.root, 0, 436207665, reverseFallbackTheme)
    ck(bitmapOf(day.bkg.background) === darkOnlyLeft,
        "day falls back to dark asset when light asset is absent")
    ck(color(day.titleA) == 0xff000000.toInt() && color(day.detailA) == 0xff000000.toInt(),
        "day does not use dark-only RED colors")
    calls.restore(day.root)
}

private fun voiceOnlyAndGeometry(calls: Calls) {
    val leftDark = Bitmap("voice-left-dark", byteArrayOf(1))
    val theme = snapshot(left = Bitmap("voice-left-light", byteArrayOf(1)),
        right = Bitmap("voice-right-light", byteArrayOf(1)), leftDark = leftDark,
        rightDark = Bitmap("voice-right-dark", byteArrayOf(1)), assets = assets())
    val s = scene().apply { resources.configuration.uiMode = 0x20 }
    val oldBrp = s.brp.background
    val oldBrl = s.brl.background
    val brpParams = s.brp.layoutParams
    val brlParams = s.brl.layoutParams
    val bkg = s.bkg.background
    val red = s.red.drawable
    val transfer = s.transfer.drawable
    val colors = listOf(s.titleA.textColors, s.titleB.textColors, s.detailA.textColors, s.detailB.textColors)
    calls.apply(s.root, 0, 34, theme)
    ck(bitmapOf(s.brp.background) === leftDark && bitmapOf(s.brl.background) === leftDark,
        "voice34 changes brp and brl to direction-matched dark left bubble")
    ck(s.brp.layoutParams === brpParams && s.brp.layoutParams.height == 34 &&
        s.brl.layoutParams === brlParams && s.brl.layoutParams.height == 40,
        "voice34 leaves native layout parameter objects and heights unchanged")
    ck(s.bkg.background === bkg && s.red.drawable === red && s.transfer.drawable === transfer &&
        listOf(s.titleA.textColors, s.titleB.textColors, s.detailA.textColors, s.detailB.textColors)
            .zip(colors).all { (after, before) -> after === before },
        "voice34 does not modify payment backgrounds, icons, or text colors")
    calls.restore(s.root)
    ck(s.brp.background === oldBrp && s.brl.background === oldBrl &&
        s.brp.layoutParams === brpParams && s.brl.layoutParams === brlParams,
        "voice restore returns both original backgrounds without changing geometry")

    val right = scene()
    calls.apply(right.root, 1, 34, theme)
    ck(bitmapOf(right.brp.background) === theme.rightBubble && bitmapOf(right.brl.background) === theme.rightBubble,
        "voice34 direction one selects right bubble")
    calls.restore(right.root)
}

private fun unsupportedAndRootIsolation(calls: Calls) {
    for (type in listOf(49, 1, 777)) {
        val s = scene()
        val bkg = s.bkg.background
        val red = s.red.drawable
        val transfer = s.transfer.drawable
        val texts = listOf(s.titleA.textColors, s.titleB.textColors, s.detailA.textColors, s.detailB.textColors)
        val voice = listOf(s.brp.background, s.brl.background)
        calls.apply(s.root, 0, type, snapshot(assets = assets()))
        ck(s.bkg.background === bkg && s.red.drawable === red && s.transfer.drawable === transfer,
            "unsupported message type $type leaves payment nodes unchanged")
        ck(listOf(s.titleA.textColors, s.titleB.textColors, s.detailA.textColors, s.detailB.textColors)
            .zip(texts).all { (after, before) -> after === before } && listOf(s.brp.background, s.brl.background)
            .zip(voice).all { (after, before) -> after === before }, "unsupported message type $type has no color/voice side effects")
        calls.restore(s.root)
    }

    val first = scene()
    val second = scene()
    val firstTheme = snapshot(assets = assets(left = Bitmap("first-left")))
    val secondTheme = snapshot(assets = assets(left = Bitmap("second-left")))
    calls.apply(first.root, 0, 419430449, firstTheme)
    calls.apply(second.root, 0, 419430449, secondTheme)
    val secondApplied = second.bkg.background
    calls.restore(first.root)
    ck(bitmapOf(first.bkg.background) == null &&
        second.bkg.background === secondApplied && bitmapOf(second.bkg.background) === secondTheme.chatAssets["chat_hongbao_left.9.png"],
        "restoreRow is scoped to its own root and preserves another active row")
    calls.restore(second.root)
}

fun main() {
    val calls = Calls()
    paymentTargetsOnlyAndRestore(calls)
    darkAndFallback(calls)
    voiceOnlyAndGeometry(calls)
    unsupportedAndRootIsolation(calls)
    println("PASS $checks ThemeClub row runtime assertions (production Kotlin + JVM substitutes; not real-device/WeChat-hook/Android-draw verification)")
}
'''


def jar(cache: Path, group: str, name: str, version: str) -> str:
    matches = sorted((cache / group / name / version).glob(f'*/{name}-{version}.jar'))
    if len(matches) != 1:
        raise SystemExit(f'Expected one cached {group}:{name}:{version}; found {matches}')
    return str(matches[0])


row_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeClubRowRuntime.kt'
snapshot_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeSnapshot.kt'
for source in (row_path, snapshot_path):
    if not source.is_file():
        raise SystemExit(f'Missing production Kotlin source: {source}')

stdlib = jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
annotations = jar(args.cache, 'org.jetbrains', 'annotations', '13.0')
compiler_cp = os.pathsep.join([
    jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'),
    stdlib,
    annotations,
    jar(args.cache, 'org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
    jar(args.cache, 'org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
])

with tempfile.TemporaryDirectory(prefix='blackear-themeclub-row-') as temp:
    work = Path(temp)
    stub_root = work / 'src'
    for relative, content in STUBS.items():
        target = stub_root / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding='utf-8')
    harness_path = stub_root / 'ThemeClubRowTest.kt'
    harness_path.write_text(HARNESS, encoding='utf-8')
    classes = work / 'classes'
    classes.mkdir()
    java_sources = sorted(str(path) for path in stub_root.rglob('*.java'))
    kotlin_sources = sorted(str(path) for path in stub_root.rglob('*.kt')) + [str(snapshot_path), str(row_path)]

    subprocess.run(['javac', '-d', str(classes)] + java_sources, check=True)
    subprocess.run([
        'java', '-cp', compiler_cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
        '-no-stdlib', '-no-reflect', '-jvm-target', '21',
        '-classpath', os.pathsep.join([str(classes), stdlib, annotations]),
        '-d', str(classes),
    ] + kotlin_sources, check=True)
    run = subprocess.run(['java', '-cp', os.pathsep.join([str(classes), stdlib, annotations]),
                          'com.luckycry.blackearstud.xposed.ThemeClubRowTestKt'],
                         check=False, text=True, capture_output=True)
    print(run.stdout, end='')
    if run.stderr:
        print(run.stderr, end='', file=__import__('sys').stderr)
    if run.returncode:
        raise SystemExit(f'ThemeClub row JVM assertions failed (exit {run.returncode})')
    if not run.stdout.startswith('PASS ') or 'production Kotlin + JVM substitutes;' not in run.stdout:
        raise SystemExit('Expected production-source JVM assertion summary')
