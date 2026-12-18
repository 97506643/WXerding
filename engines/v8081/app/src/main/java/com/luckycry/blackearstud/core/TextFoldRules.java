package com.luckycry.blackearstud.core;

/** No Android dependency; decide whether the verified chat helper truncated text. */
public final class TextFoldRules {
    private TextFoldRules() { }

    public static boolean shouldRestore(CharSequence original, CharSequence visible, String expandLabel) {
        if (original == null || visible == null || expandLabel == null || expandLabel.isEmpty()) return false;
        String full = original.toString();
        String displayed = visible.toString();
        if (full.equals(displayed)) return false;
        String suffix = "..." + expandLabel;
        if (!displayed.endsWith(suffix)) return false;
        int cut = displayed.length() - suffix.length();
        return cut > 0 && cut < full.length() && full.startsWith(displayed.substring(0, cut));
    }
}
