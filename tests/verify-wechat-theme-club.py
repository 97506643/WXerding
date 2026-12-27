#!/usr/bin/env python3
"""JVM checks for ThemeClub archive/package/resource runtime with lightweight Android substitutes.

All 23 delivered ThemeClub ZIPs are decoded for metadata/assets/chunks. The substitute
BitmapFactory emulates the documented Android npTc -> device-order conversion; it is
NOT Android/ART rendering and no device/WeChat/network is exercised.
"""
from pathlib import Path
import argparse
import json
import os
import re
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_CACHE = Path(os.environ.get('GRADLE_USER_HOME', Path.home() / '.gradle')) / 'caches/modules-2/files-2.1'
DEFAULT_THEMES = Path(os.environ.get('THEMECLUB_SAMPLES', ROOT.parent / 'ThemeClub'))
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--cache', type=Path, default=DEFAULT_CACHE)
parser.add_argument('--themes', type=Path, default=DEFAULT_THEMES)
parser.add_argument('--report', type=Path)
args = parser.parse_args()

MAPPED_FILES = sorted(set([
    'home_top_add_group.png', 'home_top_add_friend.png', 'home_top_add_scan.png', 'home_top_add_pay.png',
    'chat_open_photo.png', 'chat_open_camera.png', 'chat_open_mutiltalk.png', 'chat_open_video.png',
    'chat_open_location.png', 'chat_open_redbag.png', 'chat_open_transfer.png', 'chat_open_voiceinput.png',
    'chat_open_fav.png', 'chat_open_grouptool.png', 'chat_open_jielong.png', 'chat_open_live.png',
    'chat_open_card.png', 'chat_open_folder.png', 'chat_open_music.png', 'my_shop.png',
    'find_shop.png', 'find_pyq.png', 'find_video.png', 'find_live.png', 'find_scan.png',
    'find_listen.png', 'find_look.png', 'find_search.png', 'find_nearby.png', 'find_game.png',
    'find_miniprogram.png', 'my_wechatpay.png', 'my_favorites.png', 'my_pyq.png', 'my_video.png',
    'my_sticker.png', 'my_setting.png', 'common_more.png',
    'my_qrcode.png', 'common_arrow.png', 'home_belloff.png', 'common_male.png', 'common_female.png',
    'pyq_top_refresh.png', 'pyq_top_camera.png', 'pyq_like.png', 'pyq_comment.png', 'pyq_comment_dot.png',
    'common_back.png', 'chat_voice_play_img1.png', 'chat_voice_play_img2.png', 'chat_voice_play_img3.png',
    'chat_voice_play_right_img1.png', 'chat_voice_play_right_img2.png', 'chat_voice_play_right_img3.png',
    'chat_pop_icon_share.png', 'chat_pop_icon_volume_off.png', 'chat_pop_icon_otherapp.png',
    'chat_pop_icon_allselect.png', 'chat_pop_icon_copy.png', 'chat_pop_icon_ear.png', 'chat_pop_icon_favorites.png',
    'chat_pop_icon_quote.png', 'chat_pop_icon_delete.png', 'chat_pop_icon_mu_choice.png',
    'chat_pop_icon_transfer.png', 'chat_pop_icon_ring_on.png', 'chat_pop_icon_translate.png',
    'chat_pop_icon_search_logo.png', 'chat_pop_icon_pencil.png', 'chat_pop_icon_addsticker.png',
    'chat_pop_icon_othersticker.png', 'chat_pop_icon_makesticker.png', 'chat_pop_icon_sticker_album.png',
    'chat_pop_icon_previous.png', 'chat_pop_icon_eyes_off.png', 'chat_pop_icon_stick.png',
    'chat_pop_icon_continued_form.png', 'contact_group.png', 'contact_tag.png',
    'contact_new_friend.png', 'contact_public.png',
]))
SURFACE_FILES = [
    'home_top_bg.png', 'home_top_search.png', 'home_top_add.png', 'home_bottom_bg.png',
    'home_bottom_first.png', 'home_bottom_first_select.png',
    'home_bottom_second.png', 'home_bottom_second_select.png',
    'home_bottom_third.png', 'home_bottom_third_select.png',
    'home_bottom_four.png', 'home_bottom_four_select.png',
    'chat_bottom_left_voice.png', 'chat_bottom_right_emoji.png', 'chat_bottom_right_add.png',
    'chat_text_big_bg.png', 'chat_text_small_bg.9.png', 'chat_voice_small.png',
    'chat_bottom_small_bg.png',
]

def png_chunk(kind, data):
    return struct.pack('>I', len(data)) + kind + data + struct.pack('>I', zlib.crc32(kind + data) & 0xffffffff)

def np_tc(xs=(2, 4), ys=(2, 4), pad=(1, 1, 1, 1), colors=None):
    colors = [1] * 9 if colors is None else list(colors)
    nx, ny, nc = len(xs), len(ys), len(colors)
    data = bytearray()
    data += bytes([0, nx, ny, nc])
    data += struct.pack('<II', 32, 32 + 4 * nx)
    data += struct.pack('>iiii', *pad)
    data += struct.pack('<I', 32 + 4 * (nx + ny))
    data += b''.join(struct.pack('>i', value) for value in xs)
    data += b''.join(struct.pack('>i', value) for value in ys)
    data += b''.join(struct.pack('>I', value) for value in colors)
    return bytes(data)

def png(width, height, chunk_data=None):
    raw = b''.join(b'\x00' + bytes([255, 0, 0, 255]) * width for _ in range(height))
    data = b'\x89PNG\r\n\x1a\n'
    data += png_chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 6, 0, 0, 0))
    if chunk_data is not None:
        data += png_chunk(b'npTc', chunk_data)
    data += png_chunk(b'IDAT', zlib.compress(raw))
    data += png_chunk(b'IEND', b'')
    return data

def info_text(theme='测试主题', extra=None, ascii_only=False):
    value = {
        'themeId': theme, 'name': '测试工作室', 'author': '测试',
        'Bubble_Horizontal': '15', 'Bubble_Vertical': '10', 'iconName': 'icon',
        'RED_TITLE_COLOR': '#000000', 'RED_TITLE_COLOR_DARK': '#000000',
        'RED_DETAIL_COLOR': '#000000', 'RED_DETAIL_COLOR_DARK': '#000000',
        'BADGE_TEXT_COLOR': '#000000', 'BADGE_TEXT_COLOR_DARK': '#000000',
    }
    if extra:
        value.update(extra)
    text = json.dumps(value, ensure_ascii=ascii_only, indent=2)
    return text[:-1].rstrip() + ',\n}\n'

def write_zip(path, entries):
    with zipfile.ZipFile(path, 'w') as archive:
        for name, data in entries:
            archive.writestr(name, data)

def base_entries(info, dark=True, left_chunk=None, gif=False, skip_mapped=None):
    entries = [('info.json', info.encode('utf-8')), ('.DS_Store', b'junk')]
    for name in ('full_chat_bg.png', 'full_common_bg.png'):
        entries.append((name, png(16, 16)))
        if dark:
            entries.append((name[:-4] + '_dark.png', png(12, 12)))
    for side in ('left', 'right'):
        for suffix in (('', '_dark') if dark else ('',)):
            name = f'chat_bubble_{side}{suffix}.9.png'
            chunk = left_chunk if side == 'left' and suffix == '' and left_chunk is not None else np_tc()
            entries.append((name, png(8, 8, chunk)))
            row_name = f'chat_hongbao_{side}{suffix}.9.png'
            entries.append((row_name, png(8, 8, np_tc())))
        entries.append((f'chat_{"red" if side == "left" else "trans"}_small.png', png(4, 4)))
        if dark:
            entries.append((f'chat_{"red" if side == "left" else "trans"}_small_dark.png', png(4, 4)))
    for name in SURFACE_FILES:
        image = png(8, 8, np_tc()) if name.endswith('.9.png') else png(8, 8)
        entries.append((name, image))
        if dark:
            dark_name = name[:-4] + '_dark.png' if name.endswith('.png') else name
            if name.endswith('.9.png'):
                dark_name = name[:-6] + '_dark.9.png'
            entries.append((dark_name, image))
    for name in MAPPED_FILES:
        if name == skip_mapped:
            continue
        entries.append((name, png(4, 4)))
    if gif:
        entries.append(('TC_Full_Chat_Gif.png', b'GIF89a' + b'\x00' * 10))
    return entries

with tempfile.TemporaryDirectory(prefix='blackear-theme-club-') as temp:
    work = Path(temp)
    fixtures = work / 'fixtures'
    fixtures.mkdir()
    write_zip(fixtures / 'valid.zip', base_entries(info_text(extra={
        'CHAT_TEXT_COLOR': '#112233', 'CHAT_TEXT_COLOR_DARK': '#445566'}), gif=True))
    write_zip(fixtures / 'nodark.zip', base_entries(info_text(), dark=False))
    write_zip(fixtures / 'badcolor.zip', base_entries(info_text(extra={'CHAT_TEXT_COLOR': 'red'}), dark=False))
    write_zip(fixtures / 'badchunk.zip', base_entries(info_text(), dark=False,
        left_chunk=np_tc(xs=(1000, 1002))))
    write_zip(fixtures / 'escape.zip', base_entries(info_text(theme='A"B中', ascii_only=True), dark=False))
    write_zip(fixtures / 'safe-directories.zip',
              [('assets/', b''), ('unused/nested/', b'')] + base_entries(info_text('目录项主题'), dark=False))
    gif_entries = base_entries(info_text(), dark=False)
    gif_entries = [(name, b'GIF89a' + b'\x00' * 10 if name == 'common_more.png' else data)
                   for name, data in gif_entries]
    write_zip(fixtures / 'gifmapped.zip', gif_entries)
    write_zip(fixtures / 'traversal.zip', [('info.json', info_text().encode()), ('../evil.png', png(4, 4))])
    write_zip(fixtures / 'traversal-directory.zip', [('../', b''), ('info.json', info_text().encode())])
    write_zip(fixtures / 'nested.zip', [('sub/info.json', info_text().encode())])
    with zipfile.ZipFile(fixtures / 'duplicate.zip', 'w') as archive:
        archive.writestr('info.json', info_text())
        archive.writestr('info.json', info_text())
    write_zip(fixtures / 'missinginfo.zip', [('full_chat_bg.png', png(4, 4))])
    write_zip(fixtures / 'legacy.zip', [('settings.json', b'{}'), ('info.json', info_text().encode()),
                                        ('full_chat_bg.png', png(4, 4))])
    write_zip(fixtures / 'overcount.zip', [('info.json', info_text().encode())] +
              [(f'asset-{index}.png', b'x') for index in range(512)])

    def jar(group, name, version):
        matches = list((args.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
        if len(matches) != 1:
            raise RuntimeError(f'Expected one cached {group}:{name}:{version}, found {matches}')
        return str(matches[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    annotations = jar('org.jetbrains', 'annotations', '13.0')
    compiler_cp = os.pathsep.join([
        jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20'), stdlib, annotations,
        jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2'),
        jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10'),
    ])
    stubs = {
        'android/graphics/Bitmap.java': r'''package android.graphics;
public class Bitmap {
    public enum Config { ARGB_8888 }
    public final int width, height;
    public boolean recycled;
    public byte[] chunk;
    public Bitmap(int w, int h) { width = w; height = h; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public boolean isRecycled() { return recycled; }
    public byte[] getNinePatchChunk() { return chunk == null ? null : chunk.clone(); }
}''',
        'android/graphics/BitmapFactory.java': r'''package android.graphics;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
public class BitmapFactory {
    public static class Options {
        public boolean inJustDecodeBounds, inScaled;
        public int outWidth = -1, outHeight = -1, inSampleSize = 1;
        public Bitmap.Config inPreferredConfig;
    }
    private static int be(byte[] b, int p) {
        return ((b[p] & 255) << 24) | ((b[p + 1] & 255) << 16) | ((b[p + 2] & 255) << 8) | (b[p + 3] & 255);
    }
    private static byte[] convert(byte[] raw) {
        if (raw.length < 32) return null;
        int nx = raw[1] & 255, ny = raw[2] & 255, nc = raw[3] & 255;
        int expected = 32 + 4 * (nx + ny + nc);
        if (raw.length != expected) return null;
        ByteBuffer out = ByteBuffer.allocate(expected).order(ByteOrder.nativeOrder());
        out.put((byte) 1); out.put((byte) nx); out.put((byte) ny); out.put((byte) nc);
        out.putInt(32); out.putInt(32 + 4 * nx);
        for (int i = 0; i < 4; i++) out.putInt(be(raw, 12 + i * 4));
        out.putInt(32 + 4 * (nx + ny));
        for (int i = 0; i < nx; i++) out.putInt(be(raw, 32 + i * 4));
        for (int i = 0; i < ny; i++) out.putInt(be(raw, 32 + 4 * nx + i * 4));
        for (int i = 0; i < nc; i++) out.putInt(be(raw, 32 + 4 * (nx + ny) + i * 4));
        return out.array();
    }
    public static Bitmap decodeByteArray(byte[] b, int off, int len, Options o) {
        try {
            if (len >= 8 && b[off] == (byte) 0x89 && b[off + 1] == 0x50 && b[off + 2] == 0x4e && b[off + 3] == 0x47) {
                int p = off + 8, width = -1, height = -1;
                byte[] raw = null;
                while (p + 8 <= off + len) {
                    int clen = be(b, p);
                    String type = new String(b, p + 4, 4, StandardCharsets.US_ASCII);
                    int start = p + 8;
                    if (type.equals("IHDR")) { width = be(b, start); height = be(b, start + 4); }
                    else if (type.equals("npTc")) raw = Arrays.copyOfRange(b, start, start + clen);
                    p = start + clen + 4;
                    if (type.equals("IEND")) break;
                }
                if (width <= 0 || height <= 0) return null;
                o.outWidth = width; o.outHeight = height;
                if (o.inJustDecodeBounds) return null;
                int sample = Math.max(1, o.inSampleSize);
                Bitmap bitmap = new Bitmap(Math.max(1, width / sample), Math.max(1, height / sample));
                if (raw != null) bitmap.chunk = convert(raw);
                return bitmap;
            }
            return null;
        } catch (RuntimeException error) { o.outWidth = -1; o.outHeight = -1; return null; }
    }
}''',
        'android/graphics/Color.java': r'''package android.graphics;
public class Color {
    public static int parseColor(String value) {
        if (value == null || !value.startsWith("#")) throw new IllegalArgumentException();
        String hex = value.substring(1);
        if (!hex.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) throw new IllegalArgumentException();
        long parsed = Long.parseLong(hex, 16);
        if (hex.length() == 6) parsed |= 0xff000000L;
        return (int) parsed;
    }
}''',
        'android/graphics/NinePatch.java': r'''package android.graphics;
public class NinePatch {
    public static boolean isNinePatchChunk(byte[] chunk) {
        return chunk != null && chunk.length >= 32 && chunk[0] != (byte) -1;
    }
}''',
        'android/graphics/ColorFilter.java': r'''package android.graphics;
public class ColorFilter {}''',
        'android/content/res/ColorStateList.java': r'''package android.content.res;
public class ColorStateList {}''',
        'android/util/DisplayMetrics.java': r'''package android.util;
public class DisplayMetrics { public int densityDpi = 160; }''',
        'android/content/Context.java': r'''package android.content;
public class Context {
    public String getPackageName() { return "com.tencent.mm"; }
    public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
}''',
        'android/graphics/drawable/Drawable.java': r'''package android.graphics.drawable;
public class Drawable {
    public static class ConstantState { public Drawable newDrawable(android.content.res.Resources r) { return new Drawable(); } }
    public ConstantState getConstantState() { return new ConstantState(); }
    public Drawable mutate() { return this; }
}''',
        'android/graphics/drawable/BitmapDrawable.java': r'''package android.graphics.drawable;
public class BitmapDrawable extends Drawable {
    public android.graphics.Bitmap bitmap;
    public android.content.res.Resources resources;
    public BitmapDrawable(android.content.res.Resources resources, android.graphics.Bitmap bitmap) {
        this.resources = resources; this.bitmap = bitmap;
    }
    public void setTargetDensity(android.util.DisplayMetrics metrics) {}
}''',
        'android/view/View.java': r'''package android.view;
public class View {
    public static final int VISIBLE = 0;
    private android.content.Context context = new android.content.Context();
    public android.content.Context getContext() { return context; }
    public android.content.res.Resources getResources() { return context.getResources(); }
}''',
        'android/widget/ImageView.java': r'''package android.widget;
public class ImageView extends android.view.View {
    private android.graphics.drawable.Drawable drawable;
    private android.content.res.ColorStateList tint;
    private android.graphics.ColorFilter filter;
    public android.graphics.drawable.Drawable getDrawable() { return drawable; }
    public void setImageDrawable(android.graphics.drawable.Drawable value) { drawable = value; }
    public void setImageBitmap(android.graphics.Bitmap value) { drawable = value == null ? null : new android.graphics.drawable.BitmapDrawable(getResources(), value); }
    public android.content.res.ColorStateList getImageTintList() { return tint; }
    public void setImageTintList(android.content.res.ColorStateList value) { tint = value; }
    public android.graphics.ColorFilter getColorFilter() { return filter; }
    public void setColorFilter(android.graphics.ColorFilter value) { filter = value; }
    public void clearColorFilter() { filter = null; }
}''',
        'android/os/Looper.java': r'''package android.os;
public class Looper { private static final Looper MAIN = new Looper(); public static Looper getMainLooper() { return MAIN; } public static Looper myLooper() { return MAIN; } }''',
        'android/os/Handler.java': r'''package android.os;
public class Handler {
    public Handler(Looper looper) {}
    public boolean post(Runnable action) { action.run(); return true; }
}''',
        'android/content/res/Configuration.java': r'''package android.content.res;
public class Configuration {
    public int uiMode;
    public static final int UI_MODE_NIGHT_MASK = 0x30;
    public static final int UI_MODE_NIGHT_YES = 0x20;
}''',
        'android/content/res/Resources.java': r'''package android.content.res;
import java.util.HashMap;
import java.util.Map;
public class Resources {
    public static class Theme {}
    public Configuration configuration = new Configuration();
    public android.util.DisplayMetrics getDisplayMetrics() { return new android.util.DisplayMetrics(); }
    public Map<Integer, String> packages = new HashMap<>(), entries = new HashMap<>(), types = new HashMap<>();
    public android.graphics.drawable.Drawable nativeDrawable = new android.graphics.drawable.Drawable();
    public void setResource(int id, String pkg, String entry, String type) {
        packages.put(id, pkg); entries.put(id, entry); types.put(id, type);
    }
    public String getResourcePackageName(int id) {
        String value = packages.get(id); if (value == null) throw new IllegalArgumentException("missing package"); return value;
    }
    public String getResourceEntryName(int id) {
        String value = entries.get(id); if (value == null) throw new IllegalArgumentException("missing entry"); return value;
    }
    public String getResourceTypeName(int id) {
        String value = types.get(id); if (value == null) throw new IllegalArgumentException("missing type"); return value;
    }
    public android.graphics.drawable.Drawable getDrawable(int id, Theme theme) { return nativeDrawable; }
}''',
        'io/github/libxposed/api/XposedInterface.java': r'''package io.github.libxposed.api;
import java.lang.reflect.Executable;
import java.util.List;
public interface XposedInterface {
    HookBuilder hook(Executable method);
    interface HookBuilder { HookBuilder setId(String id); HookHandle intercept(Hooker hooker); }
    interface HookHandle { void unhook(); }
    interface Hooker { Object intercept(Chain chain) throws Throwable; }
    interface Chain {
        List<Object> getArgs();
        Object getThisObject();
        Object proceed() throws Throwable;
    }
}''',
        'com/luckycry/blackearstud/xposed/WechatThemePackage.kt': r'''package com.luckycry.blackearstud.xposed
internal object WechatThemePackage {
    data class Decoded(val snapshot: WechatThemeSnapshot, val effects: List<String>, val unsupported: List<String>)
}''',
    }
    harness = r'''package com.luckycry.blackearstud.xposed

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import com.luckycry.blackearstud.core.WechatThemeClubArchive
import io.github.libxposed.api.XposedInterface as X
import java.io.File
import java.lang.reflect.Executable

private var checks = 0
private fun ck(value: Boolean, message: String) { check(value) { "$checks: $message" }; checks++ }
private fun expectReject(message: String, text: String, action: () -> Unit) {
    var failure: Throwable? = null
    try { action() } catch (error: Throwable) { failure = error }
    ck(failure != null && failure.message?.contains(text) == true, "$message rejected with $text: ${failure?.message}")
}

private class Engine : X {
    val hooks = linkedMapOf<Executable, X.Hooker>()
    override fun hook(method: Executable): X.HookBuilder = object : X.HookBuilder {
        override fun setId(id: String): X.HookBuilder = this
        override fun intercept(hooker: X.Hooker): X.HookHandle {
            hooks[method] = hooker
            return object : X.HookHandle { override fun unhook() { hooks.remove(method) } }
        }
    }
    fun invoke(resources: Resources, id: Int): Pair<Any?, Int> {
        var proceeded = 0
        val args = listOf<Any?>(id, null)
        val hook = hooks.entries.single {
            it.key.declaringClass == Resources::class.java && it.key.name == "getDrawable"
        }.value
        val chain = object : X.Chain {
            override fun getArgs() = args
            override fun getThisObject(): Any = resources
            override fun proceed(): Any? { proceeded++; return resources.nativeDrawable }
        }
        return hook.intercept(chain) to proceeded
    }
}

fun main(args: Array<String>) {
    val themes = File(args[0])
    val fixtures = File(args[1])
    ck(WechatThemeClubArchive.MAX_ARCHIVE_BYTES == 64L * 1024 * 1024, "archive limit 64 MiB")
    ck(WechatThemeClubArchive.MAX_TOTAL_BYTES == 40L * 1024 * 1024, "total limit 40 MiB")
    ck(WechatThemeClubArchive.MAX_ENTRY_BYTES == 8L * 1024 * 1024, "entry limit 8 MiB")

    val zips = themes.listFiles()?.filter { it.isFile && it.name.endsWith(".zip") }?.sortedBy { it.name } ?: emptyList()
    ck(zips.size == 23, "all 23 ThemeClub archives present")
    for (file in zips) {
        ck(WechatThemeClubArchive.isClub(file), file.name + " detected as ThemeClub")
        val info = WechatThemeClubArchive.readInfo(file)
        ck(info.name == file.nameWithoutExtension, file.name + " themeId parsed")
        ck(info.fields["themeId"] == file.nameWithoutExtension, file.name + " themeId field")
        ck(info.fields["Bubble_Horizontal"]?.toIntOrNull() != null &&
            info.fields["Bubble_Vertical"]?.toIntOrNull() != null, file.name + " bubble metrics parsed")
        val decoded = WechatThemeClubPackage.decode(file, 7L)
        val s = decoded.snapshot
        ck(s.revision == 7L && s.name == info.name, file.name + " snapshot identity")
        ck(s.backgrounds.keys == setOf("main", "contacts", "discover", "me"), file.name + " four backgrounds")
        ck(s.backgroundsDark.keys == s.backgrounds.keys, file.name + " four dark backgrounds")
        ck(s.leftBubble != null && s.rightBubble != null &&
            s.leftBubbleChunk != null && s.rightBubbleChunk != null, file.name + " day bubbles/chunks")
        ck(s.leftBubbleDark != null && s.rightBubbleDark != null &&
            s.leftBubbleChunkDark != null && s.rightBubbleChunkDark != null, file.name + " dark bubbles/chunks")
        ck(s.backgroundsDark["main"] !== s.backgrounds["main"], file.name + " dark background distinct")
        ck(s.backgrounds["main"] === s.backgrounds["contacts"], file.name + " shared full_common tab background")
        ck(s.bubbleHorizontalDp == info.fields["Bubble_Horizontal"]?.toIntOrNull() &&
            s.bubbleVerticalDp == info.fields["Bubble_Vertical"]?.toIntOrNull(), file.name + " signed integer dp hints")
        ck(s.leftBubbleDark !== s.leftBubble, file.name + " dark bubble distinct")
        ck(s.chatAssets.size == 8 && s.chatAssets.containsKey("chat_hongbao_left.9.png") &&
            s.chatAssets.containsKey("chat_hongbao_right_dark.9.png") && s.chatAssets.containsKey("chat_trans_small_dark.png"),
            file.name + " type-scoped red-packet/transfer assets")
        ck(s.surfaceAssets.size >= 13 && s.surfaceAssets.containsKey("full_chat_bg.png") &&
            s.surfaceAssets.containsKey("home_top_bg.png") && s.surfaceAssets.containsKey("home_bottom_bg.png") &&
            s.surfaceAssets.containsKey("home_bottom_four_select.png") &&
            s.surfaceAssets.containsKey("full_chat_bg_dark.png") &&
            s.surfaceAssets.containsKey("chat_text_small_bg.9.png") &&
            !s.surfaceAssets.containsKey("chat_bottom_left_voice_dark.png"),
            file.name + " static home and chat-surface assets")
        ck(s.resourcesLight.size == 116 && s.resourcesDark.size == 116, file.name + " 116 resource mappings")
        ck(s.resourcesLight["default_chatroom"] != null && s.resourcesLight["default_ipcall"] != null &&
            s.resourcesLight["default_fmessage"] != null &&
            s.resourcesLight["default_brand_contact"] != null && s.resourcesLight["default_servicebrand_contact"] != null,
            file.name + " contact category icons")
        ck(s.resourcesLight["panel_icon_pic"] != null &&
            s.resourcesDark["panel_icon_pic"] === s.resourcesLight["panel_icon_pic"], file.name + " icon fallback")
        ck(decoded.effects.contains("四页背景"), file.name + " background effect")
        ck(decoded.effects.any { it.contains("普通文字消息气泡") }, file.name + " bubble effect")
        ck(decoded.effects.contains("红包和转账气泡"), file.name + " red-packet/transfer effect")
        ck(decoded.effects.contains("红包和转账行图标"), file.name + " red-packet/transfer icon effect")
        ck(decoded.effects.contains("聊天会话页背景") && decoded.effects.contains("输入栏及底部静态素材") &&
            decoded.effects.contains("首页顶部背景") && decoded.effects.contains("首页四项导航底图及选中图标"),
            file.name + " static home and chat-surface effects")
        ck(s.clubColors.containsKey("RED_TITLE_COLOR") && s.clubColors.containsKey("BADGE_TEXT_COLOR"),
            file.name + " RED/BADGE colors parsed and retained")
        ck(decoded.effects.any { it.contains("资源图标替换（116 项映射）") }, file.name + " resource effect")
        ck(decoded.unsupported.any { it.contains("部分原生行和点击底色可能遮挡背景") }, file.name + " unsupported disclosure")
        val hasAnimation = info.names.any { it.startsWith("TC_") || it.startsWith("TP_") }
        ck(if (hasAnimation) decoded.unsupported.any { it.contains("TC/TP") }
            else decoded.unsupported.none { it.contains("TC/TP") }, file.name + " TC/TP disclosure matches archive")
        ck((s.leftBubbleChunk!![0].toInt() and 255) == 1 && (s.rightBubbleChunk!![0].toInt() and 255) == 1,
            file.name + " converted chunk header")
        if (file.name == "Deep演示版.zip") {
            ck(s.leftTextColor == Color.parseColor("#ED230D") &&
                s.rightTextColor == Color.parseColor("#ED230D") &&
                s.leftTextColorDark == Color.parseColor("#ED230D"), file.name + " CHAT_TEXT_COLOR applied")
        } else {
            ck(s.leftTextColor == null && s.rightTextColor == null && s.leftTextColorDark == null,
                file.name + " no CHAT_TEXT_COLOR")
        }
    }

    val valid = WechatThemeClubPackage.decode(File(fixtures, "valid.zip"), 11L)
    val vs = valid.snapshot
    ck(vs.name == "测试主题", "fixture themeId name")
    ck(vs.backgrounds.size == 4 && vs.backgroundsDark.size == 4, "fixture backgrounds")
    ck(vs.leftBubble != null && vs.rightBubble != null &&
        vs.leftBubbleChunk?.get(0)?.toInt() == 1 && vs.rightBubbleChunk?.get(0)?.toInt() == 1, "fixture bubbles")
    ck(vs.leftTextColor == Color.parseColor("#112233") &&
        vs.leftTextColorDark == Color.parseColor("#445566"), "fixture text colors")
    ck(vs.bubbleHorizontalDp == 15 && vs.bubbleVerticalDp == 10, "fixture Bubble_* integer dp fields")
    ck(vs.chatAssets.size == 8 && valid.effects.contains("红包和转账气泡") &&
        valid.effects.contains("红包和转账行图标"), "fixture special row assets")
    ck(vs.surfaceAssets.size == 32 && vs.surfaceAssets.containsKey("full_common_bg.png") &&
        vs.surfaceAssets.containsKey("full_common_bg_dark.png") &&
        vs.surfaceAssets.containsKey("chat_bottom_left_voice_dark.png") &&
        vs.surfaceAssets.containsKey("home_top_bg_dark.png") && vs.surfaceAssets.containsKey("home_bottom_bg_dark.png") &&
        valid.effects.contains("聊天会话页背景") && valid.effects.contains("输入栏及底部静态素材") &&
        valid.effects.contains("首页顶部背景") && valid.effects.contains("首页四项导航底图及选中图标"),
        "fixture static home/chat assets and optional night resources")
    ck(vs.clubColors["RED_TITLE_COLOR"] == Color.parseColor("#000000") &&
        vs.clubColors["BADGE_TEXT_COLOR"] == Color.parseColor("#000000"), "fixture RED/BADGE fields retained")
    ck(vs.resourcesLight.size == 116 && vs.resourcesDark.size == 116, "fixture mapped resources")
    ck(vs.resourcesDark["panel_icon_pic"] === vs.resourcesLight["panel_icon_pic"], "fixture icon dark fallback")
    ck(valid.unsupported.any { it.contains("TC/TP") }, "fixture TC/TP disclosure")
    ck(valid.unsupported.any { it.contains("未列出的资源图标保持微信原生") }, "fixture resource disclosure")

    val nodark = WechatThemeClubPackage.decode(File(fixtures, "nodark.zip"), 12L)
    ck(nodark.snapshot.backgroundsDark["main"] === nodark.snapshot.backgrounds["main"], "missing dark background falls back")
    ck(nodark.snapshot.leftBubbleDark === nodark.snapshot.leftBubble, "missing dark bubble falls back")
    ck(nodark.snapshot.leftBubbleChunkDark!!.contentEquals(nodark.snapshot.leftBubbleChunk), "missing dark chunk falls back")
    ck(!nodark.snapshot.surfaceAssets.containsKey("full_chat_bg_dark.png") &&
        nodark.snapshot.surfaceAssets.containsKey("full_chat_bg.png"), "missing surface dark asset remains explicit fallback")
    ck(nodark.snapshot.resourcesDark["panel_icon_pic"] === nodark.snapshot.resourcesLight["panel_icon_pic"],
        "missing dark icon falls back")

    val badColor = WechatThemeClubPackage.decode(File(fixtures, "badcolor.zip"), 13L)
    ck(badColor.snapshot.leftTextColor == null && badColor.snapshot.leftTextColorDark == null, "invalid color ignored")
    ck(badColor.unsupported.any { it.contains("颜色格式不支持：CHAT_TEXT_COLOR") }, "invalid color disclosed")

    val badChunk = WechatThemeClubPackage.decode(File(fixtures, "badchunk.zip"), 14L)
    ck(badChunk.snapshot.leftBubble == null && badChunk.snapshot.rightBubble != null, "bad left chunk skipped")
    ck(badChunk.unsupported.any { it.contains("接收气泡") }, "bad chunk disclosed")

    val escape = WechatThemeClubPackage.decode(File(fixtures, "escape.zip"), 15L)
    ck(escape.snapshot.name == "A\"B中", "escaped info.json string parsed")

    val explicitDirectories = File(fixtures, "safe-directories.zip")
    ck(WechatThemeClubArchive.isClub(explicitDirectories), "safe directory records do not hide ThemeClub type")
    val directoryInfo = WechatThemeClubArchive.readInfo(explicitDirectories)
    ck(directoryInfo.name == "目录项主题" && directoryInfo.names.contains("info.json") &&
        directoryInfo.names.none { '/' in it }, "safe directory records are ignored as data paths")
    ck(WechatThemeClubArchive.readAssets(explicitDirectories, directoryInfo.names).containsKey("full_chat_bg.png"),
        "ThemeClub assets remain readable with explicit directory records")

    val gifMapped = WechatThemeClubPackage.decode(File(fixtures, "gifmapped.zip"), 16L)
    ck(!gifMapped.snapshot.resourcesLight.containsKey("icons_outlined_more"), "GIF disguised .png skipped")
    ck(gifMapped.unsupported.any { it.contains("common_more.png") }, "GIF disguised .png disclosed")
    ck(gifMapped.snapshot.resourcesLight.size == 111, "remaining mappings kept after shared asset rejection")

    expectReject("traversal archive", "Archive path rejected") {
        WechatThemeClubArchive.readInfo(File(fixtures, "traversal.zip"))
    }
    expectReject("traversal directory record", "Archive path rejected: invalid directory entry name") {
        WechatThemeClubArchive.readInfo(File(fixtures, "traversal-directory.zip"))
    }
    expectReject("nested archive root", "Archive path rejected") {
        WechatThemeClubArchive.readInfo(File(fixtures, "nested.zip"))
    }
    expectReject("duplicate archive entry", "Archive path rejected") {
        WechatThemeClubArchive.readInfo(File(fixtures, "duplicate.zip"))
    }
    expectReject("missing info.json", "Expected one info.json") {
        WechatThemeClubArchive.readInfo(File(fixtures, "missinginfo.zip"))
    }
    expectReject("mixed legacy/ThemeClub archive", "Ambiguous archive type") {
        WechatThemeClubArchive.isClub(File(fixtures, "legacy.zip"))
    }
    ck(!WechatThemeClubArchive.isClub(File(fixtures, "missinginfo.zip")), "missing info not detected as ThemeClub")
    expectReject("central directory count", "Archive entry count rejected") {
        WechatThemeClubArchive.isClub(File(fixtures, "overcount.zip"))
    }
    ck(WechatThemeClubArchive.readAssets(File(fixtures, "valid.zip"), setOf("missing.png")).isEmpty(),
        "missing optional asset returns empty")

    val legacySnapshot = WechatThemeSnapshot(1L, "legacy", emptyMap(), null, null, null, null)
    ck(legacySnapshot.resourcesLight.isEmpty() && legacySnapshot.resourcesDark.isEmpty() &&
        legacySnapshot.backgroundsDark.isEmpty(), "old snapshot constructor remains compatible")

    val light = Bitmap(4, 4)
    val dark = Bitmap(4, 4)
    var current: WechatThemeSnapshot? = WechatThemeSnapshot(
        2L, "runtime", emptyMap(), null, null, null, null,
        resourcesLight = mapOf("panel_icon_pic" to light, "default_ipcall" to light),
        resourcesDark = mapOf("panel_icon_pic" to dark, "default_ipcall" to dark)
    )
    val engine = Engine()
    val logs = mutableListOf<String>()
    val runtime = WechatThemeResourceRuntime(engine, { current }) { stage, error -> logs += stage + ":" + error?.javaClass?.name }
    runtime.install(ClassLoader.getSystemClassLoader())
    runtime.install(ClassLoader.getSystemClassLoader())
    ck(engine.hooks.size == 1, "resource hook install is idempotent")
    val hookMethod = engine.hooks.keys.single()
    ck(hookMethod.declaringClass == Resources::class.java && hookMethod.name == "getDrawable" &&
        hookMethod.parameterTypes.size == 2, "exact Resources.getDrawable(int, Theme) hook")
    val resources = Resources()
    resources.setResource(1, "com.tencent.mm", "panel_icon_pic", "drawable")
    resources.setResource(2, "com.tencent.mm", "not_mapped", "drawable")
    resources.setResource(3, "other.package", "panel_icon_pic", "drawable")
    resources.setResource(4, "com.tencent.mm", "panel_icon_pic", "layout")
    resources.setResource(5, "com.tencent.mm", "default_ipcall", "drawable")
    resources.configuration.uiMode = 0
    val day = engine.invoke(resources, 1)
    val dayDrawable = day.first as? BitmapDrawable
    ck(dayDrawable != null && dayDrawable.bitmap === light && day.second == 0, "day mapped drawable")
    resources.configuration.uiMode = 0x20
    val night = engine.invoke(resources, 1)
    val nightDrawable = night.first as? BitmapDrawable
    ck(nightDrawable != null && nightDrawable.bitmap === dark && night.second == 0, "night mapped drawable")
    resources.configuration.uiMode = 0
    val contact = engine.invoke(resources, 5).first as? BitmapDrawable
    ck(contact != null && contact.bitmap === light, "exact contact-category drawable mapped")
    ck(engine.invoke(resources, 2).first === resources.nativeDrawable, "unmapped resource stays native")
    ck(engine.invoke(resources, 3).first === resources.nativeDrawable, "foreign package stays native")
    ck(engine.invoke(resources, 4).first === resources.nativeDrawable, "non-drawable type stays native")
    ck(engine.invoke(resources, 6).first === resources.nativeDrawable, "lookup failure stays native")
    current = null
    ck(engine.invoke(resources, 1).first === resources.nativeDrawable, "disabled theme stays native")
    current = WechatThemeSnapshot(3L, "night-fallback", emptyMap(), null, null, null, null,
        resourcesLight = mapOf("panel_icon_pic" to light), resourcesDark = emptyMap())
    resources.configuration.uiMode = 0x20
    val fallbackNight = engine.invoke(resources, 1).first as? BitmapDrawable
    ck(fallbackNight != null && fallbackNight.bitmap === light, "night missing dark uses light")
    resources.configuration.uiMode = 0
    current = WechatThemeSnapshot(4L, "day-fallback", emptyMap(), null, null, null, null,
        resourcesLight = emptyMap(), resourcesDark = mapOf("panel_icon_pic" to dark))
    val fallbackDay = engine.invoke(resources, 1).first as? BitmapDrawable
    ck(fallbackDay != null && fallbackDay.bitmap === dark, "day missing light uses dark")
    resources.configuration.uiMode = 0
    current = WechatThemeSnapshot(6L, "collision", emptyMap(), null, null, null, null,
        resourcesLight = mapOf("panel_icon_pic" to light), resourcesDark = mapOf("panel_icon_pic" to dark))
    val foreign = Resources()
    foreign.setResource(7, "other.package", "panel_icon_pic", "drawable")
    val wechat = Resources()
    wechat.setResource(7, "com.tencent.mm", "panel_icon_pic", "drawable")
    ck(engine.invoke(foreign, 7).first === foreign.nativeDrawable, "foreign package id resolved separately")
    val collision = engine.invoke(wechat, 7).first as? BitmapDrawable
    ck(collision != null && collision.bitmap === light, "WeChat same numeric id still maps after foreign resource")
    light.recycled = true
    current = WechatThemeSnapshot(5L, "recycled", emptyMap(), null, null, null, null,
        resourcesLight = mapOf("panel_icon_pic" to light), resourcesDark = emptyMap())
    ck(engine.invoke(resources, 1).first === resources.nativeDrawable, "recycled bitmap stays native")
    println("PASS $checks ThemeClub archive/package/resource runtime assertions (JVM substitutes, not Android rendering)")
}
'''
    package_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeClubPackage.kt'
    resource_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeResourceRuntime.kt'
    module_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/BlackEarStudModule.kt'
    background_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeBackgroundRuntime.kt'
    row_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeClubRowRuntime.kt'
    surface_path = ROOT / 'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/WechatThemeClubSurfaceRuntime.kt'
    package_source = package_path.read_text()
    resource_source = resource_path.read_text()
    module_source = module_path.read_text()
    background_source = background_path.read_text()
    row_source = row_path.read_text()
    surface_source = surface_path.read_text()
    pairs = re.findall(r'^\s*"([^"]+)" to "([^"]+)"', package_source, re.MULTILINE)
    mapping_block = resource_source.split('private val MAPPING_NAMES = setOf(', 1)[1].split(')', 1)[0]
    mapped_resources = set(re.findall(r'"([^"]+)"', mapping_block))
    mapped_assets = {asset for _, asset in pairs}
    if len(pairs) != 116 or {name for name, _ in pairs} != mapped_resources:
        raise SystemExit('ThemeClub package/runtime drawable mapping sets differ')
    if mapped_assets != set(MAPPED_FILES):
        raise SystemExit('ThemeClub package asset set differs from fixture coverage')
    if ('resources.install(host.classLoader)' not in module_source or
        'resources.refreshVisible()' not in module_source):
        raise SystemExit('ThemeClub resource hook is not installed in the WeChat engine')
    if 'backgroundsDark[key]' not in background_source:
        raise SystemExit('ThemeClub dark full backgrounds are not consumed by the runtime')
    if ('436207665' not in row_source or '419430449' not in row_source or 'findById(root, "bkg")' not in row_source
        or 'findById(root, "a3o")' not in row_source or 'findById(root, "a45")' not in row_source):
        raise SystemExit('ThemeClub red-packet/transfer row target is not type- and ID-scoped')
    for expected in ('"qm5.d", "xn5.a", "nm5.g", "qw5.s0", "qw5.c"',
                     '"nr5.d", "us5.a", "kr5.g", "p16.s0", "p16.c"'):
        if expected not in '\n'.join(p.read_text() for p in (
                ROOT/'overlays/v8080/app/src/main/java/com/luckycry/blackearstud/xposed/BlackEarStudModule.kt',
                ROOT/'overlays/v8081/app/src/main/java/com/luckycry/blackearstud/xposed/BlackEarStudModule.kt')):
            raise SystemExit('Missing exact reviewed full-row binder ABI: ' + expected)
    if 'clubRows.refreshVisible()' not in module_source:
        raise SystemExit('ThemeClub row asset cache is not refreshed with theme changes')
    if ('surfaces.install(host.classLoader)' not in module_source or 'surfaces.refreshVisible()' not in module_source or
        'surfaceAssets = surfaceAssets.toMap()' not in package_source or
        'chat_bottom_left_voice_dark.png' not in package_source):
        raise SystemExit('ThemeClub surface assets, dark footer mapping or runtime refresh is not wired')
    if ('structuralRootForFooter(footer)' not in surface_source or
        'com.tencent.mm.ui.chatting.ChattingImageBGView' not in surface_source or
        'verifiedChatScope(image)' not in surface_source or 'setImageBitmap' not in surface_source or
        'chat_bottom_small_bg.png' not in surface_source):
        raise SystemExit('ThemeMuse chat bitmap consumer or verified chat-surface scope is missing')
    avatar_map = resource_source.split('private val AVATAR_ASSETS = mapOf(', 1)[1].split(')', 1)[0]
    expected_avatar_pairs = {
        'default_chatroom': 'contact_group.png', 'default_chatroom_box': 'contact_group.png',
        'default_contactlabel': 'contact_tag.png',
        'default_ipcall': 'contact_tag.png', 'default_fmessage': 'contact_new_friend.png',
        'c09': 'contact_new_friend.png',
        'default_brand_contact': 'contact_public.png', 'default_brand_contact_new': 'contact_public.png',
        'default_servicebrand_contact': 'contact_public.png',
    }
    actual_avatar_pairs = dict(re.findall(r'"([^"]+)" to "([^"]+)"', avatar_map))
    if actual_avatar_pairs != expected_avatar_pairs or 'com.tencent.mm.modelavatar.y' not in resource_source:
        raise SystemExit('ThemeMuse avatar bitmap consumer map differs from reviewed exact ABI')
    if ('type == "raw" && entry in AVATAR_ASSETS' not in resource_source or
        'getResourceTypeName(id)' not in resource_source or
        'entry in MAPPING_NAMES && (type == "drawable"' not in resource_source):
        raise SystemExit('exact raw contact placeholders are not admitted through the reviewed avatar map')
    for host in ('v8080', 'v8081'):
        base = ROOT / 'overlays' / host / 'app/src/main/java/com/luckycry/blackearstud/xposed'
        home_source = (base / 'WechatThemeBackgroundRuntime.kt').read_text()
        chat_source = (base / 'WechatThemeChatRuntime.kt').read_text()
        bottom_source = (base / 'WechatLiquidBottomBarRuntime.kt').read_text()
        runtime_map = (base / 'WechatThemeResourceRuntime.kt').read_text()
        mapping_names = runtime_map.split('private val MAPPING_NAMES = setOf(', 1)[1].split(')', 1)[0]
        mapped = set(re.findall(r'"([^"]+)"', mapping_names))
        if len(mapped) != 116 or not {'default_chatroom', 'default_chatroom_box', 'default_contactlabel',
                                         'default_ipcall', 'default_fmessage', 'default_brand_contact',
                                         'default_brand_contact_new', 'default_servicebrand_contact', 'c09'} <= mapped:
            raise SystemExit(host + ': contact resource names not in exact drawable whitelist')
        if ('applyLauncherChrome(owner, current)' not in home_source or 'findUniqueActionBar' not in home_source or
            'findResourceView(decor, "ef")' not in home_source or
            'findResourceView(decor, "el")' in home_source or
            'getIdentifier("ef", "id", "com.tencent.mm")' not in home_source or
            'exactTopId == 0' not in home_source or
            'getIdentifier(entry, "id", "com.tencent.mm")' not in home_source or
            'root.findViewById<View>(id)' not in home_source or
            'home_top_bg_dark.png' not in home_source or 'restoreStatusBars()' not in home_source or
            'TOP_CHROME_RETRY_DELAYS_MS' not in home_source or 'clearContactOpaqueTree' not in home_source):
            raise SystemExit(host + ': LauncherUI top background/status restoration wiring missing')
        chat_header_class, chat_header_method = (('com.tencent.mm.ui.chatting.component.rg', 'F0') if host == 'v8080' else
                                                 ('com.tencent.mm.ui.chatting.component.sh', 'E0'))
        if (f'loadClass("{chat_header_class}")' not in home_source or
            'getDeclaredField("n")' not in home_source or
            f'getDeclaredMethod("{chat_header_method}")' not in home_source or
            'container.resources.getIdentifier("ef", "id", "com.tencent.mm")' not in home_source or
            'container.findViewById<View>(id)' not in home_source or
            'chatTopChromeTargets[target] = true' not in home_source or
            'applyChatHeaderSurface(target)' not in home_source or
            'for (view in chatTopChromeTargets.keys.toList())' not in home_source or
            'signal("chat_top_surface_applied")' not in home_source):
            raise SystemExit(host + ': exact chat HeaderComponent ef surface hook/refresh missing')
        bounce_method = 'c' if host == 'v8080' else 'b'
        if (f'getDeclaredMethod("{bounce_method}", View::class.java, Int::class.javaPrimitiveType)' not in home_source or
            'bouncePullDownBackground = bounceBase.getDeclaredField("K")' not in home_source or
            'bouncePullDownFallback = bounceBase.getDeclaredField("M")' not in home_source or
            'expectedBackground == null || activeBackground !== expectedBackground' not in home_source or
            'activeBackground is GradientDrawable' not in home_source):
            raise SystemExit(host + ': exact pull-down fill clearing/restoration gate missing')
        chat_binder = ('"n", native.holderBase, loader.loadClass("wk5.d")' if host == 'v8080' else
                       '"p", native.holderBase, loader.loadClass("sp5.d")')
        chat_types = (('"qm5.d"', '"xn5.a"', '"com.tencent.mm.storage.f9"', '"com.tencent.mm.ui.chatting.viewitems.ws"')
                      if host == 'v8080' else
                      ('"nr5.d"', '"us5.a"', '"com.tencent.mm.storage.i9"', '"com.tencent.mm.ui.chatting.viewitems.ct"'))
        chat_identity = (('getMethod("O0")', 'getMethod("A0")', 'loadClass("w41.z1")') if host == 'v8080' else
                         ('getMethod("N0")', 'getMethod("C0")', 'loadClass("o61.z1")'))
        if (chat_binder not in chat_source or any(value not in chat_source for value in chat_types) or
            any(value not in chat_source for value in chat_identity) or
            'getDeclaredField("d").apply { check(type == payload)' not in chat_source or
            'getDeclaredField("b").apply { check(type == record)' not in chat_source or
            'getMethod("getType")' not in chat_source or 'getMethod("getMsgId")' not in chat_source or
            'getDeclaredMethod("c").apply { check(returnType == record)' not in chat_source or
            'getDeclaredMethod("u").apply { check(Modifier.isStatic(modifiers)' not in chat_source):
            raise SystemExit(host + ': type-1 chat bubble binder/accessor ABI differs from reviewed APK')
        for stage in ('hook_installed_ce', 'hook_installed_ne', 'binder_hit_$owner', 'binder_off_main_$owner',
                      'direction_mismatch_$owner', 'theme_snapshot_missing', 'account_mismatch',
                      'binding_waiting_for_theme',
                      'apply_view_tag_mismatch', 'bubble_asset_unavailable_$side',
                      'bubble_native_background_unsupported_$side', 'bubble_assigned_$side'):
            if f'signal("{stage}")' not in chat_source:
                raise SystemExit(host + ': missing privacy-safe chat runtime stage signal: ' + stage)
        if ('private fun signal(stage: String)' not in chat_source or
            'report("wechat_theme.chat.$stage", null)' not in chat_source):
            raise SystemExit(host + ': chat runtime stage signals are not emitted as non-content diagnostics')
        if ('rows[label] = binding\n                        val snapshot = theme() ?: run { signal("theme_snapshot_missing"); signal("binding_waiting_for_theme"); return@safe }' not in chat_source or
            'rows[label] = binding\n                    if (snapshot == null) { signal("binding_waiting_for_theme"); continue }' not in chat_source):
            raise SystemExit(host + ': visible chat rows are not retained across null-snapshot enable/disable refresh')
        if ('applyThemeBottomBar(activity, decor)' not in bottom_source or 'home_bottom_bg' not in bottom_source or
            'home_bottom_${names[slot]}${if' not in bottom_source or 'TAB_ICON_CLASS' not in bottom_source or
            'getDeclaredField(name)' not in bottom_source or 'type == Bitmap::class.java' not in bottom_source or
            'listOf("d", "e", "f")' not in bottom_source or
            'val previous = readNativeTabBitmaps(view)' not in bottom_source or
            'restoreNativeTabBitmaps(view, previous)' not in bottom_source or
            'restoreClearedNativeTabBitmaps(view, saved.nativeBitmaps)' not in bottom_source or
            'old.bitmap === bitmap' not in bottom_source or 'old.night == night' not in bottom_source or
            'clearNativeTabBitmaps(view)' not in bottom_source or
            'view.setImageBitmap(bitmap)' not in bottom_source or 'releaseTheme(activity)' not in bottom_source):
            raise SystemExit(host + ': exact four-tab ThemeClub consumer/restore wiring missing')
        if 'liquidBottomBarRuntime?.refreshVisible()' not in (base / 'BlackEarStudModule.kt').read_text():
            raise SystemExit(host + ': ThemeClub changes do not refresh selected bottom tab assets')

    for name, text in stubs.items():
        target = work / 'src' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text)
    java_sources = [str(p) for p in (work / 'src').rglob('*.java')]
    harness_path = work / 'src' / 'ClubThemeTest.kt'
    harness_path.write_text(harness)
    host_results = {}
    for host in ('v8080', 'v8081'):
        sources = [str(ROOT / f'overlays/{host}/app/src/main/java/com/luckycry/blackearstud' / relative)
                   for relative in ('core/WechatThemeClubArchive.kt', 'xposed/WechatThemeClubPackage.kt',
                                    'xposed/WechatThemeSnapshot.kt', 'xposed/WechatThemeResourceRuntime.kt')]
        classes = work / ('classes-' + host)
        classes.mkdir()
        subprocess.run(['javac', '-d', str(classes)] + java_sources, check=True)
        kotlin_sources = [str(p) for p in (work / 'src').rglob('*.kt')] + sources + [str(harness_path)]
        subprocess.run([
            'java', '-cp', compiler_cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib', '-no-reflect', '-jvm-target', '21',
            '-classpath', os.pathsep.join([str(classes), stdlib, annotations]),
            '-d', str(classes),
        ] + kotlin_sources, check=True)
        run = subprocess.run(['java', '-cp', os.pathsep.join([str(classes), stdlib, annotations]),
                              'com.luckycry.blackearstud.xposed.ClubThemeTestKt',
                              str(args.themes), str(fixtures)], check=False, text=True, capture_output=True)
        sys.stdout.write(f'[{host}]\n' + run.stdout)
        sys.stderr.write(run.stderr)
        if run.returncode:
            raise SystemExit(f'{host} ThemeClub JVM assertions failed (exit {run.returncode})')
        match = re.search(r'PASS (\d+) ThemeClub', run.stdout)
        if not match:
            raise SystemExit(f'{host}: expected PASS assertion summary from ThemeClub test')
        host_results[host] = int(match.group(1))
    if args.report:
        args.report.write_text(json.dumps({
            'passed': True,
            'themeZips': 23,
            'assertionsByHost': host_results,
            'assertions': sum(host_results.values()),
            'scope': 'ThemeClub archive/package/resource runtime compiled from v8080 and v8081 overlays with JVM Android substitutes; npTc conversion emulated, not Android rendering',
            'deviceVerified': False,
        }, indent=2) + '\n')
