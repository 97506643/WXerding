import h.Hchat.hooks.items.payment.fake.RedPacketFakePacketCompat;

/** Runs the exact readable MIT reference utility against made-up strings and ContentValues.
 * No outgoing request, Hook, Android/WeChat API, actual group or financial operation exists here.
 */
class HchatFakeCompatReferenceTest {
    private static int count=0;
    private static void check(boolean value,String label) {
        if(!value)throw new AssertionError("Reference compatibility case "+count+": "+label);
        count++;
    }
    public static void main(String[] args) {
        check(RedPacketFakePacketCompat.duplicateAt(null)==null,"null preserved");
        check(RedPacketFakePacketCompat.duplicateAt("").equals(""),"empty preserved");
        check(RedPacketFakePacketCompat.duplicateAt("42@chatroom").equals("42@@chatroom"),"literal @ doubled");
        check(RedPacketFakePacketCompat.duplicateAt("42%40chatroom").equals("42%40%40chatroom"),"encoded @ doubled");
        check(RedPacketFakePacketCompat.duplicateAt("42@@chatroom").equals("42@@@@chatroom"),"not an idempotent normalization");
        check(RedPacketFakePacketCompat.duplicateAt("42%40%40chatroom").equals("42%40%40%40%40chatroom"),"encoded repeated application compounds");
        for(String group:new String[]{"0@chatroom","42@chatroom","42%40chatroom"})
            check(RedPacketFakePacketCompat.isNormalChatroomUsername(group),"normal numeric synthetic chatroom");
        for(String group:new String[]{"","person","person@chatroom","42@@chatroom","42@im.chatroom","42@chatroom/extra"})
            check(!RedPacketFakePacketCompat.isNormalChatroomUsername(group),"nonmatching context rejected by normal-group predicate");
        String normal="wxpay://c2cbizmessagehandler/hongbao/receivehongbao?sendid=sample-id&chatroom=42@chatroom";
        check(RedPacketFakePacketCompat.normalizeNativeUrl(normal,"42@chatroom").equals(normal),"matching group unchanged");
        check(RedPacketFakePacketCompat.normalizeNativeUrl(normal,"private-user").equals(normal),"private context unchanged");
        check(RedPacketFakePacketCompat.normalizeNativeUrl(normal.replace("42@chatroom","42@@chatroom"),"42@chatroom").equals(normal),"duplicated group becomes current talker");
        String encoded="wxpay://c2cbizmessagehandler/hongbao/receivehongbao?sendid=sample-id&chatroom=42%40%40chatroom";
        check(RedPacketFakePacketCompat.normalizeNativeUrl(encoded,"42@chatroom").endsWith("chatroom=42%40chatroom"),"encoded style retained while rewriting");
        // The actual source scans all query VALUES, not just a documented group key.
        String unrelated="wxpay://c2cbizmessagehandler/hongbao/receivehongbao?sendid=not-a-group-chatroom-token&memo=containsCHATROOM&v=1";
        String rewritten=RedPacketFakePacketCompat.normalizeNativeUrl(unrelated,"42@chatroom");
        check(rewritten.contains("sendid=42@chatroom"),"reference also rewrites a synthetic non-group-key value");
        check(rewritten.contains("memo=42@chatroom"),"substring and lowercase comparison can rewrite arbitrary metadata");
        check(rewritten.endsWith("&v=1"),"other values preserved");
        check(RedPacketFakePacketCompat.normalizeNativeUrl("chatroom=other@@chatroom","42@chatroom").equals("chatroom=42@chatroom"),"utility does not require URI/scheme at all");
        check(!RedPacketFakePacketCompat.hasGroupFix(),"fresh JVM has no remembered response repair");
        RedPacketFakePacketCompat.rememberGroupFix("synthetic@chatroom","synthetic@@chatroom");
        check(RedPacketFakePacketCompat.hasGroupFix(),"explicit remembered mapping exists");
        check(RedPacketFakePacketCompat.restoreGroupIds("synthetic@@chatroom").equals("synthetic@chatroom"),"literal response repair");
        check(RedPacketFakePacketCompat.restoreGroupIds("synthetic%40%40chatroom").equals("synthetic%40chatroom"),"encoded response repair");
        check(RedPacketFakePacketCompat.restoreGroupIds("prefix-synthetic@@chatroom-suffix").equals("prefix-synthetic@chatroom-suffix"),"repair is global substring replacement, not schema-aware");
        android.content.ContentValues values=new android.content.ContentValues();
        values.put("content","synthetic@@chatroom");values.put("unrelated_column","prefix-synthetic@@chatroom-suffix");values.put("number",17);
        RedPacketFakePacketCompat.fixContentValues(values);
        check(values.get("content").equals("synthetic@chatroom"),"synthetic content repaired");
        check(values.get("unrelated_column").equals("prefix-synthetic@chatroom-suffix"),"reference scans all string-valued columns");
        check(values.get("number").equals(17),"non-string column unchanged");
        System.out.println("PASS "+count+" exact Hchat compatibility-utility reference cases; made-up strings only, NOT a port or Android/host/request/financial execution");
    }
}
