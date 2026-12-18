package com.luckycry.blackearstud.core;

/** Conservative decisions for the verified 8.0.80 live recall command only. */
public final class RecallNoticeRules {
    private RecallNoticeRules() {}

    /** Metadata check only. It does not prove that a media file was downloaded. */
    public static boolean canPreserve(String eventTalker, long eventServerId,
            long localId, long messageServerId, String messageTalker,
            int direction, int type, String localBody, boolean historyFetch,
            String replacementNotice) {
        if (historyFetch || eventTalker == null || eventTalker.trim().isEmpty()
                || eventServerId <= 0 || localId <= 0 || messageServerId != eventServerId
                || !eventTalker.equals(messageTalker) || direction != 0
                || localBody == null || localBody.isEmpty() || type <= 0) return false;
        // Native notices/recalled tombstones must never be mistaken for an original.
        if (type == 10000 || type == 10002 || type == 268445456
                || type == 268445458 || type == 285222674 || type == 0x37000031) return false;
        String text = plain(replacementNotice);
        int action = text.lastIndexOf("撤回");
        if (action <= 0 || action > 160) return false;
        String actor = unquote(text.substring(0, action).trim());
        return !isSelfActor(actor);
    }

    /** Use the system replacement notice, never the original group's sender. */
    public static String actor(String replacementNotice) {
        String text = plain(replacementNotice);
        int action = text.lastIndexOf("撤回");
        if (action <= 0 || action > 160) return "有人";
        String value = unquote(text.substring(0, action).trim());
        if (value.isEmpty() || value.length() > 80 || isSelfActor(value)
                || value.equals("对方") || value.equals("對方") || value.equals("有人")) return "有人";
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (Character.isISOControl(c) || c == '<' || c == '>' || c == '\u202e'
                    || c == '\u202d' || (c >= '\u2066' && c <= '\u2069')) return "有人";
        }
        return value;
    }

    private static boolean isSelfActor(String value) {
        return value.equals("你") || value.equals("您") || value.equals("你自己")
                || value.equalsIgnoreCase("you");
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char a = value.charAt(0), b = value.charAt(value.length() - 1);
            if ((a == '"' && b == '"') || (a == '“' && b == '”')
                    || (a == '「' && b == '」') || (a == '『' && b == '』')) {
                return value.substring(1, value.length() - 1).trim();
            }
        }
        return value;
    }

    private static String plain(String value) {
        if (value == null || value.length() > 2048) return "";
        String text = value.trim();
        if (text.startsWith("<![CDATA[") && text.endsWith("]]>")) {
            text = text.substring(9, text.length() - 3);
        }
        // Only remove simple display markup; no XML parser or entity expansion.
        return text.replaceAll("<[^>]{0,256}>", "")
                .replace("&quot;", "\"").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&amp;", "&").trim();
    }
}
