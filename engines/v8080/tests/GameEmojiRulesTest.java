import com.luckycry.blackearstud.core.GameEmojiRules;
import com.luckycry.blackearstud.core.GameEmojiRules.Game;
import com.luckycry.blackearstud.core.GameEmojiRules.Result;

import java.util.Arrays;
import java.util.Map;

/** Dependency-free executable regression tests for GameEmojiRules. */
public final class GameEmojiRulesTest {
    private static int checks;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    private static void expectInvalid(Runnable action, String message) {
        try {
            action.run();
            throw new AssertionError(message + " should fail");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void checkResult(Game game, int value, String md5, int size,
                                    String fileName, String content) {
        Result result = GameEmojiRules.result(game, value);
        check(result.game == game, "game " + game + " " + value);
        check(result.value == value, "value " + game + " " + value);
        check(result.md5.equals(md5), "md5 " + game + " " + value);
        check(result.size == size, "size " + game + " " + value);
        check(result.fileName.equals(fileName), "fileName " + game + " " + value);
        check(result.content.equals(content), "content " + game + " " + value);

        Map<String, Object> fields = GameEmojiRules.fields(result);
        String[] required = GameEmojiRules.requiredFields();
        check(required.length == 12, "required field count");
        check(fields.size() == 12, "field map count");
        check(fields.keySet().containsAll(Arrays.asList(required)), "all required field names present");
        check(result.md5.equals(fields.get("field_md5")), "field_md5");
        check(Integer.valueOf(size).equals(fields.get("field_size")), "field_size Integer");
        check(fields.get("field_size") instanceof Integer, "field_size exact Integer type");
        check(fileName.equals(fields.get("field_name")), "field_name");
        check(content.equals(fields.get("field_content")), "field_content");
        check("".equals(fields.get("field_svrid")), "field_svrid");
        check(Integer.valueOf(50).equals(fields.get("field_catalog")), "field_catalog Integer");
        check(Integer.valueOf(0).equals(fields.get("field_reserved3")), "field_reserved3 Integer");
        check(Integer.valueOf(0).equals(fields.get("field_reserved4")), "field_reserved4 Integer");
        check("50".equals(fields.get("field_groupId")), "field_groupId String");
        check(Integer.valueOf(0).equals(fields.get("field_source")), "field_source Integer");
        check(fields.containsKey("field_designerID") && fields.get("field_designerID") == null,
            "field_designerID null");
        check(fields.containsKey("field_thumbUrl") && fields.get("field_thumbUrl") == null,
            "field_thumbUrl null");
        try {
            fields.put("field_name", "mutation");
            throw new AssertionError("field map must be immutable");
        } catch (UnsupportedOperationException expected) {
            checks++;
        }
    }

    private static void expectDetection(String name, String md5, String content,
                                        Game expected, String label) {
        check(GameEmojiRules.detect(name, md5, content) == expected, label);
    }

    public static void main(String[] args) {
        String[] diceMd5 = {
            "da1c289d4e363f3ce1ff36538903b92f",
            "9e3f303561566dc9342a3ea41e6552a6",
            "dbcc51db2765c1d0106290bae6326fc4",
            "9a21c57defc4974ab5b7c842e3232671",
            "3a8e16d650f7e66ba5516b2780512830",
            "5ba8e9694b853df10b9f2a77b312cc09"
        };
        int[] diceSizes = {2342, 2278, 2404, 2422, 2538, 2536};
        String[] rpsMd5 = {
            "514914788fc461e7205bf0b6ba496c49",
            "f790e342a02e0f99d34b316547f9aeab",
            "091577322c40c05aa3dd701da29d6423"
        };
        int[] rpsSizes = {2782, 2278, 3612};
        String[] rpsFiles = {"jsb_j.png", "jsb_s.png", "jsb_b.png"};

        for (int value = 1; value <= 6; value++) {
            checkResult(Game.DICE, value, diceMd5[value - 1], diceSizes[value - 1],
                "dice_" + value + ".png",
                "<gameext type=\"2\" content=\"" + (value + 3) + "\" ></gameext>");
        }
        for (int value = 1; value <= 3; value++) {
            checkResult(Game.RPS, value, rpsMd5[value - 1], rpsSizes[value - 1],
                rpsFiles[value - 1],
                "<gameext type=\"1\" content=\"" + value + "\" ></gameext>");
        }

        for (int value = 1; value <= 6; value++) {
            expectDetection("dice_" + value + ".png", null, null, Game.DICE, "dice name " + value);
            expectDetection(null, diceMd5[value - 1], null, Game.DICE, "dice MD5 " + value);
            expectDetection(null, null,
                "<gameext type=\"2\" content=\"" + (value + 3) + "\" ></gameext>",
                Game.DICE, "dice XML " + value);
        }
        for (int value = 1; value <= 3; value++) {
            expectDetection(rpsFiles[value - 1], null, null, Game.RPS, "rps name " + value);
            expectDetection(null, rpsMd5[value - 1].toUpperCase(), null, Game.RPS,
                "case-insensitive exact rps MD5 " + value);
            expectDetection(null, null,
                "<gameext type=\"1\" content=\"" + value + "\" ></gameext>",
                Game.RPS, "rps XML " + value);
        }
        expectDetection("dice_1.png", rpsMd5[0], null, null, "conflicting identifiers rejected");
        expectDetection("unknown.png", "unknown", "<gameext type=\"1\" content=\"1\" ></gameext>",
            Game.RPS, "an exact known protocol is recognized despite unrelated identifiers");
        expectDetection("ordinary.png", "0123456789abcdef0123456789abcdef", "<emoji/>", null,
            "ordinary emoji has no game marker");
        expectDetection("dice_1.png.extra", null, null, null, "filename must match exactly");
        expectDetection(null, "da1c289d4e363f3ce1ff36538903b9200", null, null,
            "unknown MD5 rejected");

        String[] falseXml = {
            "<gameext type=\"1\" content=\"4\" ></gameext>",
            "<gameext type=\"2\" content=\"3\" ></gameext>",
            "<gameext type=\"2\" content=\"10\" ></gameext>",
            "<gameext type=\"1\" content=\"1\"></gameext>",
            "<gameext type='1' content='1' ></gameext>",
            "<gameext type=\"1\" content=\"1\" extra=\"x\" ></gameext>",
            "prefix<gameext type=\"1\" content=\"1\" ></gameext>",
            "<gameext type=\"3\" content=\"1\" ></gameext>"
        };
        for (String xml : falseXml) {
            expectDetection(null, null, xml, null, "non-protocol XML must not misdetect: " + xml);
        }

        check(GameEmojiRules.validSequence(Game.DICE, "1"), "dice singleton sequence");
        check(GameEmojiRules.validSequence(Game.DICE, "123456"), "full dice sequence");
        check(GameEmojiRules.validSequence(Game.DICE, "666111"), "repeated valid dice sequence");
        check(GameEmojiRules.validSequence(Game.RPS, "123"), "full rps sequence");
        check(GameEmojiRules.validSequence(Game.RPS, "333111"), "repeated valid rps sequence");
        check(!GameEmojiRules.validSequence(Game.DICE, null), "null dice sequence rejected");
        check(!GameEmojiRules.validSequence(Game.RPS, ""), "empty rps sequence rejected");
        check(!GameEmojiRules.validSequence(null, "1"), "null game sequence rejected");
        check(!GameEmojiRules.validSequence(Game.DICE, "0"), "dice zero rejected");
        check(!GameEmojiRules.validSequence(Game.DICE, "7"), "dice seven rejected");
        check(!GameEmojiRules.validSequence(Game.RPS, "4"), "rps four rejected");
        check(!GameEmojiRules.validSequence(Game.DICE, "12a"), "non-digit rejected");
        check(!GameEmojiRules.validSequence(Game.DICE, " 1"), "whitespace rejected");

        check("1点".equals(GameEmojiRules.label(Game.DICE, 1)), "dice label");
        check("6点".equals(GameEmojiRules.label(Game.DICE, 6)), "dice max label");
        check("剪刀".equals(GameEmojiRules.label(Game.RPS, 1)), "scissors label");
        check("石头".equals(GameEmojiRules.label(Game.RPS, 2)), "rock label");
        check("布".equals(GameEmojiRules.label(Game.RPS, 3)), "paper label");

        expectInvalid(new Runnable() { public void run() { GameEmojiRules.result(Game.DICE, 0); } },
            "dice zero result");
        expectInvalid(new Runnable() { public void run() { GameEmojiRules.result(Game.DICE, 7); } },
            "dice seven result");
        expectInvalid(new Runnable() { public void run() { GameEmojiRules.result(Game.RPS, 0); } },
            "rps zero result");
        expectInvalid(new Runnable() { public void run() { GameEmojiRules.result(Game.RPS, 4); } },
            "rps four result");
        expectInvalid(new Runnable() { public void run() { GameEmojiRules.result(null, 1); } },
            "null game result");
        expectInvalid(new Runnable() { public void run() { GameEmojiRules.fields(null); } },
            "null result fields");

        String[] required = GameEmojiRules.requiredFields();
        required[0] = "changed";
        check("field_md5".equals(GameEmojiRules.requiredFields()[0]), "required field array is defensive");

        System.out.println("PASS " + checks + " GameEmojiRules assertions");
    }
}
