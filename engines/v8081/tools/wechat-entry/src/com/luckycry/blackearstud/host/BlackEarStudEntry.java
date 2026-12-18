package com.luckycry.blackearstud.host;

import android.content.Context;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import java.util.function.Consumer;

/**
 * Loaded ONLY under WeChat's ClassLoader from the single-class packaged DEX.
 * No module implementation, Compose, Xposed or third-party runtime dependency.
 */
public final class BlackEarStudEntry extends lf4.f {
    public static Class<?> parentGroup;
    public static Class<?> frontItem;
    public static Consumer<Context> onOpen;

    public BlackEarStudEntry(AppCompatActivity activity) { super(activity); }
    @Override public String Z7() { return "BlackEarStud_Main_Entry_v1"; }
    @Override public te4.u a8() { return new te4.u(parentGroup, frontItem); }
    @Override public int c8() { return 0x7f105242; } // Verified Settings title fallback; b8 supplies our own label.
    @Override public String b8() { return "黑耳钉"; }
    @Override public Class<?> d8() { return parentGroup; }
    @Override public int k8() { return 1; }
    @Override public void p8(Context context, View view, int position) {
        Consumer<Context> action = onOpen;
        if (action != null) action.accept(context);
    }
}
