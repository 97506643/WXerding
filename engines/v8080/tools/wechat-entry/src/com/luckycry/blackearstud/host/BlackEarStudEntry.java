package com.luckycry.blackearstud.host;

import android.content.Context;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import java.util.function.Consumer;

/**
 * Loaded ONLY under WeChat's ClassLoader from the single-class packaged DEX.
 * No module implementation, Compose, Xposed or third-party runtime dependency.
 */
public final class BlackEarStudEntry extends fb4.f {
    public static Class<?> parentGroup;
    public static Class<?> frontItem;
    public static Consumer<Context> onOpen;

    public BlackEarStudEntry(AppCompatActivity activity) { super(activity); }
    @Override public String Q7() { return "BlackEarStud_Main_Entry_v1"; }
    @Override public na4.u R7() { return new na4.u(parentGroup, frontItem); }
    @Override public int T7() { return 0x7f105242; } // Verified Settings title fallback; S7 supplies our own label.
    @Override public String S7() { return "黑耳钉"; }
    @Override public Class<?> U7() { return parentGroup; }
    @Override public int b8() { return 1; }
    @Override public void g8(Context context, View view, int position) {
        Consumer<Context> action = onOpen;
        if (action != null) action.accept(context);
    }
}
