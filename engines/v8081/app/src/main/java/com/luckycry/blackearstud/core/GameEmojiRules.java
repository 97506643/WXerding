package com.luckycry.blackearstud.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure Java rules and resource metadata for WeChat game emojis. */
public final class GameEmojiRules {
    public enum Game { DICE, RPS }

    /** Immutable description of one supported game emoji result. */
    public static final class Result {
        public final Game game;
        public final int value;
        public final String md5;
        public final int size;
        public final String fileName;
        public final String content;

        private Result(Game game, int value, String md5, int size,
                       String fileName, String content) {
            this.game = game;
            this.value = value;
            this.md5 = md5;
            this.size = size;
            this.fileName = fileName;
            this.content = content;
        }
    }

    private static final String[] DICE_MD5 = {
        "da1c289d4e363f3ce1ff36538903b92f",
        "9e3f303561566dc9342a3ea41e6552a6",
        "dbcc51db2765c1d0106290bae6326fc4",
        "9a21c57defc4974ab5b7c842e3232671",
        "3a8e16d650f7e66ba5516b2780512830",
        "5ba8e9694b853df10b9f2a77b312cc09"
    };
    private static final int[] DICE_SIZE = {2342, 2278, 2404, 2422, 2538, 2536};
    private static final String[] RPS_MD5 = {
        "514914788fc461e7205bf0b6ba496c49",
        "f790e342a02e0f99d34b316547f9aeab",
        "091577322c40c05aa3dd701da29d6423"
    };
    private static final int[] RPS_SIZE = {2782, 2278, 3612};
    private static final String[] FIELD_NAMES = {
        "field_md5", "field_size", "field_name", "field_content",
        "field_svrid", "field_catalog", "field_reserved3", "field_reserved4",
        "field_groupId", "field_source", "field_designerID", "field_thumbUrl"
    };

    // Intentionally accept only the exact XML strings emitted by the source plugin.
    private static final Pattern GAME_CONTENT = Pattern.compile(
        "<gameext type=\"([12])\" content=\"([1-9])\" ></gameext>");

    private GameEmojiRules() { }

    public static Result result(Game game, int value) {
        if (game == null) throw new IllegalArgumentException("game must not be null");
        if (game == Game.DICE) {
            if (value < 1 || value > DICE_MD5.length) {
                throw new IllegalArgumentException("dice value must be 1..6");
            }
            int index = value - 1;
            return new Result(game, value, DICE_MD5[index], DICE_SIZE[index],
                "dice_" + value + ".png",
                "<gameext type=\"2\" content=\"" + (value + 3) + "\" ></gameext>");
        }
        if (value < 1 || value > RPS_MD5.length) {
            throw new IllegalArgumentException("rps value must be 1..3");
        }
        int index = value - 1;
        String fileName = value == 1 ? "jsb_j.png" : value == 2 ? "jsb_s.png" : "jsb_b.png";
        return new Result(game, value, RPS_MD5[index], RPS_SIZE[index], fileName,
            "<gameext type=\"1\" content=\"" + value + "\" ></gameext>");
    }

    /**
     * Detects only exact resource identifiers or the exact gameext protocol.
     * If supplied identifiers disagree, the input is treated as unknown.
     */
    public static Game detect(String name, String md5, String content) {
        Result byName = resultForName(name);
        Result byMd5 = resultForMd5(md5);
        Result byContent = resultForContent(content);

        Game detected = null;
        int value = 0;
        Result[] evidence = {byName, byMd5, byContent};
        for (Result item : evidence) {
            if (item == null) continue;
            if (detected != null && (detected != item.game || value != item.value)) return null;
            detected = item.game;
            value = item.value;
        }
        return detected;
    }

    private static Result resultForName(String name) {
        if (name == null) return null;
        for (int i = 1; i <= 6; i++) {
            Result candidate = result(Game.DICE, i);
            if (candidate.fileName.equals(name)) return candidate;
        }
        for (int i = 1; i <= 3; i++) {
            Result candidate = result(Game.RPS, i);
            if (candidate.fileName.equals(name)) return candidate;
        }
        return null;
    }

    private static Result resultForMd5(String md5) {
        if (md5 == null) return null;
        for (int i = 1; i <= 6; i++) {
            Result candidate = result(Game.DICE, i);
            if (candidate.md5.equalsIgnoreCase(md5)) return candidate;
        }
        for (int i = 1; i <= 3; i++) {
            Result candidate = result(Game.RPS, i);
            if (candidate.md5.equalsIgnoreCase(md5)) return candidate;
        }
        return null;
    }

    private static Result resultForContent(String content) {
        if (content == null) return null;
        Matcher matcher = GAME_CONTENT.matcher(content);
        if (!matcher.matches()) return null;
        int type = matcher.group(1).charAt(0) - '0';
        int encodedValue = matcher.group(2).charAt(0) - '0';
        if (type == 2) {
            if (encodedValue < 4 || encodedValue > 9) return null;
            return result(Game.DICE, encodedValue - 3);
        }
        if (encodedValue < 1 || encodedValue > 3) return null;
        return result(Game.RPS, encodedValue);
    }

    public static boolean validSequence(Game game, String sequence) {
        if (game == null || sequence == null || sequence.length() == 0) return false;
        char max = game == Game.DICE ? '6' : '3';
        for (int i = 0; i < sequence.length(); i++) {
            char value = sequence.charAt(i);
            if (value < '1' || value > max) return false;
        }
        return true;
    }

    public static String label(Game game, int value) {
        result(game, value); // Validate before returning a human-readable label.
        if (game == Game.DICE) return value + "点";
        if (value == 1) return "剪刀";
        if (value == 2) return "石头";
        return "布";
    }

    public static String[] requiredFields() {
        return FIELD_NAMES.clone();
    }

    /** Returns immutable, correctly typed EmojiInfo field values. */
    public static Map<String, Object> fields(Result result) {
        if (result == null) throw new IllegalArgumentException("result must not be null");
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        fields.put("field_md5", result.md5);
        fields.put("field_size", Integer.valueOf(result.size));
        fields.put("field_name", result.fileName);
        fields.put("field_content", result.content);
        fields.put("field_svrid", "");
        fields.put("field_catalog", Integer.valueOf(50));
        fields.put("field_reserved3", Integer.valueOf(0));
        fields.put("field_reserved4", Integer.valueOf(0));
        fields.put("field_groupId", "50");
        fields.put("field_source", Integer.valueOf(0));
        fields.put("field_designerID", null);
        fields.put("field_thumbUrl", null);
        return Collections.unmodifiableMap(fields);
    }
}
