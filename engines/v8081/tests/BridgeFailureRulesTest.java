import com.luckycry.blackearstud.core.BridgeFailureRules;

public final class BridgeFailureRulesTest {
    private static int checks;
    private static void check(Throwable error, String expected) {
        if (!expected.equals(BridgeFailureRules.codeFor(error))) throw new AssertionError("Bridge error case " + checks);
        checks++;
    }
    public static void main(String[] args) {
        check(null, "BRIDGE_EMPTY_REPLY");
        check(new SecurityException("hidden"), "BRIDGE_ACCESS_DENIED");
        check(new IllegalArgumentException("Unknown authority com.luckycry.blackearstud.SettingsBridge"), "BRIDGE_PROVIDER_NOT_FOUND");
        check(new IllegalArgumentException("Unexpected snapshot parameters"), "BRIDGE_AUTHORITY_OR_ARGUMENT");
        check(new IllegalArgumentException("Unsupported settings operation"), "BRIDGE_AUTHORITY_OR_ARGUMENT");
        check(new IllegalArgumentException("Unknown authority another.app"), "BRIDGE_AUTHORITY_OR_ARGUMENT");
        check(new IllegalArgumentException("Unknown authority com.luckycry.blackearstud.SettingsBridge.evil"), "BRIDGE_AUTHORITY_OR_ARGUMENT");
        check(new IllegalArgumentException(), "BRIDGE_AUTHORITY_OR_ARGUMENT");
        check(new IllegalStateException("unavailable"), "BRIDGE_CALL_FAILED");
        check(new RuntimeException("Unknown authority com.luckycry.blackearstud.SettingsBridge"), "BRIDGE_CALL_FAILED");
        System.out.println("PASS " + checks + " bridge failure classification assertions");
    }
}
