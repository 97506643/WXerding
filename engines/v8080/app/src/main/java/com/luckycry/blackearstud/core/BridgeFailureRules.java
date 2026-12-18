package com.luckycry.blackearstud.core;

/** Content-free error classification; Android-independent for regression tests. */
public final class BridgeFailureRules {
    private static final String AUTHORITY = "com.luckycry.blackearstud.SettingsBridge";
    private BridgeFailureRules() {}

    public static String codeFor(Throwable error) {
        if (error == null) return "BRIDGE_EMPTY_REPLY";
        if (error instanceof SecurityException) return "BRIDGE_ACCESS_DENIED";
        if (error instanceof IllegalArgumentException) {
            // Match only the platform's exact acquisition failure. A provider's
            // validation exception must not be called a missing authority.
            if (("Unknown authority " + AUTHORITY).equals(error.getMessage())) {
                return "BRIDGE_PROVIDER_NOT_FOUND";
            }
            return "BRIDGE_AUTHORITY_OR_ARGUMENT";
        }
        if ("android.os.DeadObjectException".equals(error.getClass().getName())) {
            return "BRIDGE_PROCESS_DIED";
        }
        return "BRIDGE_CALL_FAILED";
    }
}
