import com.luckycry.blackearstud.core.TextFoldRules;

public final class TextFoldRulesTest {
    private static int checks;
    private static void test(boolean expected, CharSequence full, CharSequence shown, String label) {
        if (TextFoldRules.shouldRestore(full, shown, label) != expected) throw new AssertionError("text fold case " + checks);
        checks++;
    }
    public static void main(String[] args) {
        test(true, "这是一条完整的聊天长消息", "这是一条...全文", "全文");
        test(false, "这是一条完整的聊天长消息", "这是一条完整的聊天长消息", "全文");
        test(false, "这是一条完整的聊天长消息", "不匹配...全文", "全文");
        test(false, "这是一条完整的聊天长消息", "这是一条...更多", "全文");
        test(false, "这是一条完整的聊天长消息", "这是一条全文", "全文");
        test(false, "这是一条完整的聊天长消息", "...全文", "全文");
        test(true, "原文中...也有三个点，后面还有更多内容", "原文中...也有...全文", "全文");
        test(true, "a longer original English message", "a longer...Read more", "Read more");
        test(true, "abcdef", "a...Read more", "Read more");
        test(false, "a...Read more", "a...Read more", "Read more");
        test(false, null, "a...全文", "全文");
        test(false, "abcdef", null, "全文");
        test(false, "abcdef", "a...全文", null);
        test(false, "abcdef", "a...全文", "");
        test(true, new StringBuilder("完整原文后续内容"), new StringBuilder("完整原文...全文"), "全文");
        System.out.println("PASS " + checks + " TextFoldRules assertions");
    }
}
