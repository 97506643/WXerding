import com.luckycry.blackearstud.core.RecallNoticeRules;

/** Pure rule tests: not Android, Xposed, storage, or message delivery tests. */
public final class RecallNoticeRulesTest {
    private static int checks;
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
    private static boolean eligible(String notice) {
        return RecallNoticeRules.canPreserve("room@chatroom", 91L, 22L, 91L,
            "room@chatroom", 0, 1, "locally present body", false, notice);
    }
    private static void actor(String input, String expected) {
        check(expected.equals(RecallNoticeRules.actor(input)), "actor: " + expected);
    }
    public static void main(String[] args) {
        check(eligible("“张三”撤回了一条消息"), "live incoming local text");
        check(eligible("管理员撤回了成员的一条消息"), "actor is admin not original sender");
        check(!eligible("你撤回了一条消息"), "own recall passes");
        check(!eligible("“你”撤回了一条消息"), "quoted own recall passes");
        check(!eligible("您撤回了一条消息"), "polite own recall passes");
        check(!eligible("You撤回了一条消息"), "English self token passes");
        check(!eligible("message deleted"), "unknown action template passes");
        check(!eligible(null), "missing notice passes");
        check(!eligible("撤回了一条消息"), "missing actor template passes");
        check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 91L, "r", 1, 1, "body", false, "张三撤回了消息"), "own sent original passes");
        check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 91L, "r", -1, 1, "body", false, "张三撤回了消息"), "unknown direction passes");
        check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 91L, "r", 0, 1, "body", true, "张三撤回了消息"), "history fetch passes");
        check(!RecallNoticeRules.canPreserve("r", 91L, 0L, 91L, "r", 0, 1, "body", false, "张三撤回了消息"), "empty f9 not treated as found");
        check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 92L, "r", 0, 1, "body", false, "张三撤回了消息"), "server id mismatch");
        check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 91L, "x", 0, 1, "body", false, "张三撤回了消息"), "talker mismatch");
        check(!RecallNoticeRules.canPreserve("r", 0L, 22L, 0L, "r", 0, 1, "body", false, "张三撤回了消息"), "invalid server id");
        check(!RecallNoticeRules.canPreserve("", 91L, 22L, 91L, "", 0, 1, "body", false, "张三撤回了消息"), "empty talker");
        check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 91L, "r", 0, 1, null, false, "张三撤回了消息"), "missing local body");
        check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 91L, "r", 0, 1, "", false, "张三撤回了消息"), "empty local body");
        int[] rejectedTypes = {0, -1, 10000, 10002, 268445456, 268445458, 285222674, 0x37000031};
        for (int type : rejectedTypes) {
            check(!RecallNoticeRules.canPreserve("r", 91L, 22L, 91L, "r", 0, type, "body", false, "张三撤回了消息"), "not original type " + type);
        }
        actor("“张三”撤回了一条消息", "张三");
        actor("“撤回大师”撤回了一条消息", "撤回大师");
        check(eligible("“撤回大师”撤回了一条消息"), "actor can contain action word");
        actor("\"管理员\"撤回了成员的一条消息", "管理员");
        actor("「群管理员」撤回了一条消息", "群管理员");
        actor("<![CDATA[“张三”撤回了一条消息]]>", "张三");
        actor("<a href=\"x\">“张三”</a>撤回了一条消息", "张三");
        actor("&quot;A&amp;B&quot;撤回了一条消息", "A&B");
        actor("对方撤回了一条消息", "有人");
        actor("你撤回了一条消息", "有人");
        actor(null, "有人");
        actor("not a recognized localized notice", "有人");
        actor("A\nB撤回了一条消息", "有人");
        actor("A\u202eB撤回了一条消息", "有人");
        actor("x".repeat(81) + "撤回了一条消息", "有人");
        check(!eligible("x".repeat(2049)), "oversized notice passes");
        System.out.println("PASS " + checks + " RecallNoticeRules assertions");
    }
}
